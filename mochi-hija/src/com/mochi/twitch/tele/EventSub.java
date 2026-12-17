package com.mochi.twitch.tele;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Avisos de Twitch al instante (EventSub por WebSocket): «empezó» y «terminó»
 * de cada canal de la lista despiertan al automático sin esperar la consulta.
 */
final class EventSub {
    private final Core core;
    final Map<String, long[]> recent = new ConcurrentHashMap<>();   // login → {1 en vivo / 0 terminó, ms}
    volatile boolean connected;
    private final SecureRandom rnd = new SecureRandom();
    private volatile SSLSocket socket;

    /** La lista de canales cambió: se corta la conexión y al reconectar se suscribe a la lista nueva. */
    void restart() {
        SSLSocket s = socket;
        if (s != null) try { s.close(); } catch (Exception ignored) { }
    }

    EventSub(Core core) { this.core = core; }

    void start() {
        Thread t = new Thread(() -> {
            while (true) {
                if (!core.store.cfg.optBoolean("eventsub_enabled") || core.store.secret("eventsub_refresh_token").isEmpty()) { Core.sleep(15_000); continue; }
                try {
                    // session_reconnect: se cierra la conexión vieja y se abre la nueva aquí (bucle, no recursión)
                    String url = "wss://eventsub.wss.twitch.tv/ws?keepalive_timeout_seconds=120";
                    while (url != null) url = session(url);
                }
                catch (Exception e) { Log.w("EVENTSUB", e.getMessage() + "; reconecto"); }
                connected = false;
                Core.sleep(5000);
            }
        }, "eventsub");
        t.setDaemon(true);
        t.start();
    }

    // ── token de usuario (se renueva solo) ──────────────────────────────────
    private String userToken() throws Exception {
        String clientId, clientSecret, refresh;
        synchronized (core.store) {   // solo leer: la consulta a Twitch va fuera del candado (puede tardar 15 s)
            JSONObject s = core.store.secrets;
            if (!s.optString("eventsub_access_token").isEmpty() && System.currentTimeMillis() / 1000 < s.optLong("eventsub_expires_at") - 300)
                return s.optString("eventsub_access_token");
            clientId = s.optString("twitch_client_id");
            clientSecret = s.optString("twitch_client_secret");
            refresh = s.optString("eventsub_refresh_token");
        }
        JSONObject j = Net.json("POST", "https://id.twitch.tv/oauth2/token", null, Net.form("client_id", clientId,
                "client_secret", clientSecret, "grant_type", "refresh_token",
                "refresh_token", refresh).getBytes("UTF-8"), "application/x-www-form-urlencoded", 15000);
        String token = j.getString("access_token");
        synchronized (core.store) {
            JSONObject s = core.store.secrets;
            // si mientras tanto cargaron otra cuenta (vinculación o adb), no se pisa con la renovación de la vieja
            if (refresh.equals(s.optString("eventsub_refresh_token"))) {
                s.put("eventsub_access_token", token);
                s.put("eventsub_refresh_token", j.optString("refresh_token", refresh));
                s.put("eventsub_expires_at", System.currentTimeMillis() / 1000 + j.optLong("expires_in", 3600));
                core.store.saveSecrets();
            }
        }
        return token;
    }

    private void subscribe(String sessionId) throws Exception {
        String token = userToken();
        Map<String, String> h = new HashMap<>();
        h.put("Client-ID", core.store.secret("twitch_client_id"));
        h.put("Authorization", "Bearer " + token);
        StringBuilder q = new StringBuilder();
        java.util.Set<String> logins = new java.util.LinkedHashSet<>();
        for (String c : core.store.channels()) logins.add(c.toLowerCase());
        // también el canal en pantalla (abierto a mano, fuera de la lista): así llega el aviso de que terminó
        String on = core.store.st.optString("confirmed_channel", core.store.st.optString("last_channel", "")).toLowerCase();
        if (on.matches("[a-z0-9_]{2,25}")) logins.add(on);
        for (String c : logins) q.append(q.length() > 0 ? "&" : "").append("login=").append(c);
        JSONArray users = Net.json("GET", "https://api.twitch.tv/helix/users?" + q, h, null, null, 15000).optJSONArray("data");
        for (int i = 0; users != null && i < users.length(); i++) {
            for (String type : new String[]{"stream.online", "stream.offline"}) {
                JSONObject body = new JSONObject().put("type", type).put("version", "1")
                        .put("condition", new JSONObject().put("broadcaster_user_id", users.getJSONObject(i).getString("id")))
                        .put("transport", new JSONObject().put("method", "websocket").put("session_id", sessionId));
                Net.json("POST", "https://api.twitch.tv/helix/eventsub/subscriptions", h, body.toString().getBytes("UTF-8"), "application/json", 15000);
            }
        }
    }

    /** Solo servidores de Twitch por wss (la dirección de session_reconnect la manda el servidor). */
    private static boolean twitchWss(URI u) {
        String h = u.getHost() == null ? "" : u.getHost().toLowerCase(java.util.Locale.US);
        return "wss".equals(u.getScheme()) && (h.equals("eventsub.wss.twitch.tv") || h.endsWith(".twitch.tv"));
    }

    // ── WebSocket mínimo (texto, ping/pong, cierre) ─────────────────────────
    /** Atiende una conexión. Devuelve la dirección nueva si Twitch pide mudarse (session_reconnect); si no, termina con error. */
    private String session(String url) throws Exception {
        URI u = new URI(url);
        if (!twitchWss(u)) throw new Exception("dirección de EventSub inválida");
        try (SSLSocket s = (SSLSocket) SSLSocketFactory.getDefault().createSocket(u.getHost(), 443)) {
            socket = s;
            s.setSoTimeout(180_000);
            s.startHandshake();
            // SSLSocketFactory no revisa que el certificado sea del servidor pedido: se revisa a mano
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(u.getHost(), s.getSession()))
                throw new Exception("el certificado no es de " + u.getHost());
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            byte[] k = new byte[16];
            rnd.nextBytes(k);
            String path = u.getRawPath() + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery());
            out.write(("GET " + path + " HTTP/1.1\r\nHost: " + u.getHost() + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + Base64.encodeToString(k, Base64.NO_WRAP) + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes("UTF-8"));
            out.flush();
            String head = readHead(in);
            if (!head.startsWith("HTTP/1.1 101")) throw new Exception("Twitch no aceptó la conexión: " + head.split("\r\n")[0]);
            while (true) {
                String msg = readMessage(in, out);
                if (msg == null) throw new Exception("Twitch cerró la conexión");
                JSONObject j = new JSONObject(msg);
                JSONObject meta = j.optJSONObject("metadata");
                String type = meta == null ? "" : meta.optString("message_type");
                if (type.equals("session_welcome")) {
                    subscribe(j.getJSONObject("payload").getJSONObject("session").getString("id"));
                    connected = true;
                    Log.i("EVENTSUB", "Conectado; avisos de Twitch al instante");
                    core.wakeUp();   // se pudo perder un aviso al reconectar
                } else if (type.equals("notification")) {
                    String sub = meta.optString("subscription_type");
                    String login = j.getJSONObject("payload").getJSONObject("event").optString("broadcaster_user_login").toLowerCase();
                    recent.put(login, new long[]{sub.equals("stream.online") ? 1 : 0, System.currentTimeMillis()});
                    core.markChannel(login, sub.equals("stream.online"), 0);
                    Log.i("EVENTSUB", login + ": " + sub);
                    if (sub.equals("stream.offline")) core.onStreamEnded(login);
                    core.wakeUp();
                } else if (type.equals("session_reconnect")) {
                    String next = j.getJSONObject("payload").getJSONObject("session").getString("reconnect_url");
                    if (!twitchWss(new URI(next))) throw new Exception("Twitch mandó una dirección de reconexión inválida");
                    Log.i("EVENTSUB", "Twitch pide mudar la conexión");
                    return next;   // al salir se cierra esta conexión y start() abre la nueva
                } else if (type.equals("revocation")) {
                    throw new Exception("Twitch revocó una suscripción");
                }
            }
        }
    }

    private static String readHead(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c, state = 0;
        while ((c = in.read()) >= 0) {
            b.write(c);
            state = (c == '\r' && (state == 0 || state == 2)) ? state + 1 : (c == '\n' && (state == 1 || state == 3)) ? state + 1 : 0;
            if (state == 4) break;
            if (b.size() > 16384) break;
        }
        return b.toString("UTF-8");
    }

    private static byte[] readN(InputStream in, int n) throws Exception {
        byte[] buf = new byte[n];
        int off = 0, r;
        while (off < n && (r = in.read(buf, off, n - off)) > 0) off += r;
        if (off < n) throw new Exception("conexión cortada");
        return buf;
    }

    private String readMessage(InputStream in, OutputStream out) throws Exception {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        while (true) {
            int b0 = in.read(), b1 = in.read();
            if (b0 < 0 || b1 < 0) return null;
            int op = b0 & 0x0f;
            long len = b1 & 0x7f;
            if (len == 126) { byte[] l = readN(in, 2); len = ((l[0] & 0xff) << 8) | (l[1] & 0xff); }
            else if (len == 127) { byte[] l = readN(in, 8); len = 0; for (byte x : l) len = (len << 8) | (x & 0xff); }
            if (len > 4_000_000) throw new Exception("mensaje enorme");
            byte[] payload = readN(in, (int) len);   // el servidor no enmascara
            if (op == 9) { frame(out, 10, payload); continue; }
            if (op == 8) return null;
            if (op == 10) continue;
            msg.write(payload);
            if ((b0 & 0x80) != 0) return msg.toString("UTF-8");
        }
    }

    private void frame(OutputStream out, int op, byte[] payload) throws Exception {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x80 | op);
        f.write(0x80 | payload.length);   // pongs cortos (<126)
        byte[] mask = new byte[4];
        rnd.nextBytes(mask);
        f.write(mask);
        for (int i = 0; i < payload.length; i++) f.write(payload[i] ^ mask[i % 4]);
        synchronized (this) { out.write(f.toByteArray()); out.flush(); }
    }
}
