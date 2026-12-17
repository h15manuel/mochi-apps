package com.mochi.twitch.tele;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Wi-Fi de casa: POST /api/<orden> firmado con HMAC (misma clave que el buzón).
 * Encabezados X-Tele-Id, X-Tele-Ts, X-Tele-Sig = hmac(clave, id\nts\norden\n + cuerpo).
 */
final class Lan {
    /** Ancho de la captura que se manda a Mochi TV (la app la muestra a ~1000 px). */
    static final int SHOT_W = 1280;
    private final Core core;
    private final int port;
    private ServerSocket server;
    private static final Map<String, Long> seen = new LinkedHashMap<String, Long>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Long> e) { return size() > 500; }
    };

    Lan(Core core, int port) { this.core = core; this.port = port; }

    void start() {
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    server = new ServerSocket(port, 16);
                    Log.i("WIFI", "Escuchando en el puerto " + port);
                    while (true) {
                        Socket s = server.accept();
                        core.pool.execute(() -> handle(s));
                    }
                } catch (Exception e) {
                    Log.w("WIFI", "servidor: " + e);
                    Core.sleep(10_000);
                }
            }
        }, "lan");
        t.setDaemon(true);
        t.start();
    }

    static synchronized boolean fresh(String id, long ts) {
        if (Math.abs(System.currentTimeMillis() / 1000 - ts) > 120) return false;
        return claim(id, ts);
    }

    /** Solo el id: que tenga forma válida y no se haya usado (la hora se revisa aparte). */
    static synchronized boolean claim(String id, long ts) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{6,40}")) return false;
        if (seen.containsKey(id)) return false;
        seen.put(id, ts);
        return true;
    }

    static String hmac(String key, byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
        StringBuilder sb = new StringBuilder();
        for (byte b : mac.doFinal(data)) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    static boolean same(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) r |= a.charAt(i) ^ b.charAt(i);
        return r == 0;
    }

    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(15000);
            InetAddress peer = sock.getInetAddress();
            InputStream in = new BufferedInputStream(sock.getInputStream());
            OutputStream out = sock.getOutputStream();
            String requestLine = line(in);
            if (requestLine == null) return;
            Map<String, String> h = new HashMap<>();
            String l;
            while ((l = line(in)) != null && !l.isEmpty()) {
                int c = l.indexOf(':');
                if (c > 0) h.put(l.substring(0, c).trim().toLowerCase(Locale.US), l.substring(c + 1).trim());
            }
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            if (parts[0].equals("GET") && parts[1].equals("/health")) { send(out, 200, "application/json", "{\"ok\":true}".getBytes()); return; }
            if (parts[0].equals("POST") && parts[1].startsWith("/pair/")) { pair(parts[1].substring(6), peer, in, out, h); return; }
            if (!(peer.isSiteLocalAddress() || peer.isLoopbackAddress() || peer.isLinkLocalAddress())) { err(out, 403, "solo red de casa"); return; }
            if (!parts[0].equals("POST") || !parts[1].startsWith("/api/")) { err(out, 404, "no existe"); return; }
            String name = parts[1].substring(5);
            if (!name.matches("[a-z_]{2,20}")) { err(out, 404, "no existe"); return; }
            if (name.equals("install")) { install(sock, in, out, h); return; }
            int len = Integer.parseInt(h.containsKey("content-length") ? h.get("content-length") : "0");
            if (len > 8192) { err(out, 413, "demasiado grande"); return; }
            byte[] body = new byte[len];
            int off = 0, n;
            while (off < len && (n = in.read(body, off, len - off)) > 0) off += n;
            String key = core.store.secret("mailbox_key");
            String id = h.get("x-tele-id");
            long ts;
            try { ts = (long) Double.parseDouble(h.get("x-tele-ts")); } catch (Exception e) { ts = 0; }
            ByteArrayOutputStream signed = new ByteArrayOutputStream();
            signed.write((id + "\n" + ts + "\n" + name + "\n").getBytes("UTF-8"));
            signed.write(body);
            if (key.length() < 32 || !same(hmac(key, signed.toByteArray()), h.get("x-tele-sig")) || !fresh(id, ts)) { err(out, 401, "firma inválida"); return; }
            // proto 13: con «X-Tele-Enc: g1» la orden y la respuesta van cifradas (la firma cubre la orden cifrada)
            final boolean enc = "g1".equals(h.get("x-tele-enc"));
            final String sobre = "lan|" + id + "|" + name;
            if (enc && len > 0) body = Sobre.open(key, "lan-orden|" + id + "|" + name, new String(body, "UTF-8"));
            JSONObject args = body.length == 0 ? new JSONObject() : new JSONObject(new String(body, "UTF-8"));
            try {
                if (!name.equals("state")) Log.i("WIFI", "orden " + name);
                if (name.equals("log") && args.has("hours")) { ok(out, enc, key, sobre, "application/gzip", Log.lastHours(args.optInt("hours", 24))); return; }
                if (name.equals("shot")) { ok(out, enc, key, sobre, "image/jpeg", core.device.screenshotJpeg(SHOT_W)); return; }
                if (name.equals("card")) { ok(out, enc, key, sobre, "image/jpeg", core.cardPreview(args.optString("kind"))); return; }
                if (name.equals("rotate_key")) { ok(out, enc, key, sobre, "application/json", rotateKey(key, id, args).toString().getBytes("UTF-8")); return; }
                if (name.equals("twitch_session")) { ok(out, enc, key, sobre, "application/json", twitchSession(key, id, args).toString().getBytes("UTF-8")); return; }
                JSONObject r = core.action(name, args);
                if (name.equals("state") || name.equals("toggle") || name.equals("set") || name.equals("resume_auto")) r.put("lan", core.lanAddress());
                ok(out, enc, key, sobre, "application/json", r.toString().getBytes("UTF-8"));
            } catch (IllegalArgumentException | IllegalStateException e) {
                err(out, 400, e.getMessage());
            } catch (Exception e) {
                Log.w("WIFI", name + ": " + e);
                err(out, e.getMessage() != null && e.getMessage().contains("captura") ? 503 : 500, e.getMessage() == null ? "Error interno en la tele" : e.getMessage());
            }
        } catch (Exception e) {
            Log.w("WIFI", "conexión: " + e);
        }
    }

    /** Respuesta 200: cifrada (proto 13) si la orden vino cifrada. */
    private static void ok(OutputStream out, boolean enc, String key, String aad, String type, byte[] data) throws Exception {
        if (enc) send(out, 200, "application/octet-stream", Sobre.sealBytes(key, aad, data));
        else send(out, 200, type, data);
    }

    /**
     * POST /api/install: el cuerpo es la APK. Misma firma que el resto, hmac(clave, id\nts\ninstall\n + cuerpo),
     * calculada mientras se guarda. La hora se revisa al llegar los encabezados (subir puede tardar más de 2 minutos).
     */
    private void install(Socket sock, InputStream in, OutputStream out, Map<String, String> h) throws Exception {
        String key = core.store.secret("mailbox_key");
        String id = h.get("x-tele-id");
        long ts;
        try { ts = (long) Double.parseDouble(h.get("x-tele-ts")); } catch (Exception e) { ts = 0; }
        long len;
        try { len = Long.parseLong(h.get("content-length")); } catch (Exception e) { len = -1; }
        if (key.length() < 32 || id == null || !id.matches("[A-Za-z0-9_-]{6,40}") || Math.abs(System.currentTimeMillis() / 1000 - ts) > 120 || h.get("x-tele-sig") == null) { err(out, 401, "firma inválida"); return; }
        if (len <= 0 || len > (1L << 30)) { err(out, 413, "Tamaño inválido"); return; }
        if (core.apps.busy()) { err(out, 409, "Ya hay otra instalación en curso"); return; }
        String space = Apps.spaceProblem(len);
        if (space != null) { err(out, 507, space); return; }
        java.io.File f = core.apps.incoming(id.replaceAll("[^A-Za-z0-9]", ""));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
        mac.update((id + "\n" + ts + "\ninstall\n").getBytes("UTF-8"));
        long got = 0;
        sock.setSoTimeout(30000);
        try (java.io.FileOutputStream fo = new java.io.FileOutputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while (got < len && (n = in.read(buf, 0, (int) Math.min(buf.length, len - got))) > 0) {
                mac.update(buf, 0, n);
                fo.write(buf, 0, n);
                got += n;
            }
        } catch (Exception e) {
            f.delete();
            throw e;
        }
        StringBuilder sig = new StringBuilder();
        for (byte b : mac.doFinal()) sig.append(String.format("%02x", b & 0xff));
        if (got != len || !same(sig.toString(), h.get("x-tele-sig")) || !claim(id, ts)) {
            f.delete();
            err(out, got != len ? 400 : 401, got != len ? "La APK llegó incompleta" : "firma inválida");
            return;
        }
        Log.i("WIFI", "APK recibida (" + (len >> 10) + " kB)");
        try {
            send(out, 200, "application/json", core.apps.install(f, "wifi").toString().getBytes("UTF-8"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            err(out, 400, e.getMessage());
        } catch (Exception e) {
            err(out, 500, e.getMessage() == null ? "No se pudo instalar" : e.getMessage());
        }
    }

    /** Vinculación con código (ver Pairing). Sin firma: solo existe mientras la tele muestra un código. */
    private void pair(String step, InetAddress peer, InputStream in, OutputStream out, Map<String, String> h) throws Exception {
        if (!Pairing.privatePeer(peer)) { err(out, 403, "solo red de casa"); return; }
        if (!step.matches("[a-z0-9]{2,6}")) { err(out, 404, "no existe"); return; }
        int len;
        try { len = Integer.parseInt(h.containsKey("content-length") ? h.get("content-length") : "0"); } catch (Exception e) { len = -1; }
        if (len < 0 || len > 16384) { err(out, 413, "demasiado grande"); return; }
        byte[] body = new byte[len];
        int off = 0, n;
        while (off < len && (n = in.read(body, off, len - off)) > 0) off += n;
        try {
            JSONObject args = len == 0 ? new JSONObject() : new JSONObject(new String(body, "UTF-8"));
            send(out, 200, "application/json", core.pairing.handle(step, args, peer).toString().getBytes("UTF-8"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            err(out, 400, e.getMessage());
        } catch (Exception e) {
            Log.w("VINCULAR", step + ": " + e.getClass().getSimpleName());   // sin detalles: nunca el código ni claves
            err(out, 400, "No se pudo vincular");
        }
    }

    /**
     * Cambiar la clave del buzón. Llega firmada con la clave actual y la nueva viene cifrada con AES-GCM
     * usando SHA-256("mochi-rotar-v1|" + clave actual): quien escuche el Wi-Fi no la ve. Solo por Wi-Fi.
     */
    private JSONObject rotateKey(String oldKey, String id, JSONObject a) throws Exception {
        byte[] k = java.security.MessageDigest.getInstance("SHA-256").digest(("mochi-rotar-v1|" + oldKey).getBytes("UTF-8"));
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.DECRYPT_MODE, new SecretKeySpec(k, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, android.util.Base64.decode(a.getString("iv"), android.util.Base64.NO_WRAP)));
        c.updateAAD(("rotar|" + id).getBytes("UTF-8"));
        String nk = new JSONObject(new String(c.doFinal(android.util.Base64.decode(a.getString("ct"), android.util.Base64.NO_WRAP)), "UTF-8")).getString("new_key");
        if (nk.length() < 32 || nk.equals(oldKey)) throw new IllegalArgumentException("Clave nueva inválida");
        synchronized (core.store) {
            core.store.secrets.put("mailbox_key", nk);
            core.store.saveSecrets();
        }
        Log.i("CLAVES", "Clave del buzón cambiada desde Mochi TV");
        return new JSONObject().put("ok", true).put("message", "Clave del buzón cambiada");
    }

    /**
     * Sesión de Twitch desde Mochi TV (solo Wi-Fi, nunca por Telegram). Viene cifrada con AES-GCM: clave =
     * SHA-256("mochi-twitch-sesion-v1|" + clave del buzón), dato asociado "twsesion|" + id del pedido (no se puede
     * reenviar con otro id). Adentro: {cookies: «exportación de Cookie-Editor»} o {clear: true}. Se guarda cifrada con
     * el almacén de llaves de Android (Vault) en un archivo que el navegador importa y borra; nunca va al registro.
     */
    private JSONObject twitchSession(String key, String id, JSONObject a) throws Exception {
        byte[] k = java.security.MessageDigest.getInstance("SHA-256").digest(("mochi-twitch-sesion-v1|" + key).getBytes("UTF-8"));
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.DECRYPT_MODE, new SecretKeySpec(k, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, android.util.Base64.decode(a.getString("iv"), android.util.Base64.NO_WRAP)));
        c.updateAAD(("twsesion|" + id).getBytes("UTF-8"));
        JSONObject in = new JSONObject(new String(c.doFinal(android.util.Base64.decode(a.getString("ct"), android.util.Base64.NO_WRAP)), "UTF-8"));
        boolean clear = in.optBoolean("clear");
        String cookies = in.optString("cookies");
        if (!clear && (cookies.length() < 20 || cookies.length() > 60000)) throw new IllegalArgumentException("Sesión inválida");
        core.twitchSessionPending(clear ? "{\"clear\":true}" : new JSONObject().put("cookies", cookies).toString());
        Log.i("TWITCH WEB", clear ? "Mochi TV pidió cerrar la sesión de Twitch" : "Sesión de Twitch recibida de Mochi TV (cifrada)");
        return new JSONObject().put("ok", true).put("message", clear ? "Cerré la sesión de Twitch en la tele" : "Sesión de Twitch guardada en la tele");
    }

    private String lanAddress(Socket s) { return s.getLocalAddress().getHostAddress() + ":" + port; }

    private static String line(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) return null;
        }
        if (c < 0 && b.size() == 0) return null;
        return b.toString("UTF-8");
    }

    private static void err(OutputStream out, int code, String msg) throws Exception {
        send(out, code, "application/json", new JSONObject().put("error", msg == null ? "error" : msg).toString().getBytes("UTF-8"));
    }

    private static void send(OutputStream out, int code, String type, byte[] body) throws Exception {
        String head = "HTTP/1.1 " + code + " X\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes("UTF-8"));
        out.write(body);
        out.flush();
    }
}
