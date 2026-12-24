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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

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
    /** Conexiones atendidas a la vez; las de más se cierran al llegar. */
    private static final int MAX_CONN = 8;
    /** Encabezados: líneas, bytes en total y segundos para mandarlos completos. */
    private static final int MAX_HEADERS = 64, MAX_HEAD_BYTES = 16384, HEAD_MS = 10_000;
    /** APK por Wi-Fi: la firma cubre la APK entera, así que se guarda antes de poder revisarla; por eso el tope. */
    private static final long MAX_APK = 300L << 20;
    private final AtomicInteger active = new AtomicInteger();
    private final AtomicBoolean receiving = new AtomicBoolean();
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
                        if (active.incrementAndGet() > MAX_CONN) {
                            active.decrementAndGet();
                            try { s.close(); } catch (Exception ignored) { }
                            continue;
                        }
                        try {
                            core.pool.execute(() -> {
                                try { handle(s); } finally { active.decrementAndGet(); }
                            });
                        } catch (RuntimeException e) {   // el grupo de hilos ya se cerró (la Hija se está apagando)
                            active.decrementAndGet();
                            try { s.close(); } catch (Exception ignored) { }
                        }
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
            // encabezados con tope de líneas, de bytes y de tiempo total (no se renueva con cada byte)
            long deadline = System.currentTimeMillis() + HEAD_MS;
            String requestLine = line(sock, in, deadline, 8192);
            if (requestLine == null) return;
            Map<String, String> h = new HashMap<>();
            int count = 0, budget = MAX_HEAD_BYTES - requestLine.length();
            String l;
            while ((l = line(sock, in, deadline, Math.max(budget, 0))) != null && !l.isEmpty()) {
                budget -= l.length() + 2;
                if (++count > MAX_HEADERS || budget < 0) { err(out, 431, "Encabezados demasiado grandes"); return; }
                int c = l.indexOf(':');
                if (c > 0) h.put(l.substring(0, c).trim().toLowerCase(Locale.US), l.substring(c + 1).trim());
            }
            sock.setSoTimeout(15000);
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            if (parts[0].equals("GET") && parts[1].equals("/health")) { send(out, 200, "application/json", "{\"ok\":true}".getBytes()); return; }
            if (parts[0].equals("POST") && parts[1].startsWith("/pair/")) { pair(parts[1].substring(6), peer, sock, in, out, h); return; }
            if (!(peer.isSiteLocalAddress() || peer.isLoopbackAddress() || peer.isLinkLocalAddress())) { err(out, 403, "solo red de casa"); return; }
            if (!parts[0].equals("POST") || !parts[1].startsWith("/api/")) { err(out, 404, "no existe"); return; }
            String name = parts[1].substring(5);
            if (!name.matches("[a-z_]{2,20}")) { err(out, 404, "no existe"); return; }
            if (name.equals("install")) { install(sock, in, out, h); return; }
            int len = Integer.parseInt(h.containsKey("content-length") ? h.get("content-length") : "0");
            if (len < 0 || len > 8192) { err(out, 413, "demasiado grande"); return; }
            byte[] body = new byte[len];
            readBody(sock, in, body, System.currentTimeMillis() + 15_000);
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
                if (name.equals("casa")) { ok(out, enc, key, sobre, "application/json", core.casa.poner(args).toString().getBytes("UTF-8")); return; }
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
        String sigHex = h.get("x-tele-sig");
        if (key.length() < 32 || id == null || !id.matches("[A-Za-z0-9_-]{6,40}") || Math.abs(System.currentTimeMillis() / 1000 - ts) > 120
                || sigHex == null || !sigHex.matches("[0-9a-f]{64}")) { err(out, 401, "firma inválida"); return; }
        if (len <= 0 || len > MAX_APK) { err(out, 413, len > MAX_APK ? "APK demasiado grande (máximo " + (MAX_APK >> 20) + " MB)" : "Tamaño inválido"); return; }
        if (core.apps.busy()) { err(out, 409, "Ya hay otra instalación en curso"); return; }
        // de a una APK llegando a la vez: la firma solo se puede revisar al final
        if (!receiving.compareAndSet(false, true)) { err(out, 409, "Ya hay otra APK llegando"); return; }
        java.io.File f;
        long got = 0;
        Mac mac;
        try {
            String space = Apps.spaceProblem(len);
            if (space != null) { err(out, 507, space); return; }
            f = core.apps.incoming(id.replaceAll("[^A-Za-z0-9]", ""));
            mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
            mac.update((id + "\n" + ts + "\ninstall\n").getBytes("UTF-8"));
            // tiempo total: 2 min + lo que tarda a 256 kB/s (una subida lentísima no deja el puerto tomado para siempre)
            long deadline = System.currentTimeMillis() + 120_000 + len / 256;
            try (java.io.FileOutputStream fo = new java.io.FileOutputStream(f)) {
                byte[] buf = new byte[65536];
                int n;
                while (got < len) {
                    waitLeft(sock, in, deadline);
                    n = in.read(buf, 0, (int) Math.min(buf.length, len - got));
                    if (n <= 0) break;
                    mac.update(buf, 0, n);
                    fo.write(buf, 0, n);
                    got += n;
                }
            } catch (Exception e) {
                f.delete();
                throw e;
            }
        } finally {
            receiving.set(false);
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

    /** Vinculación (ver Pairing). Sin firma: solo existe mientras la tele tiene abierta la pantalla de vincular. */
    private void pair(String step, InetAddress peer, Socket sock, InputStream in, OutputStream out, Map<String, String> h) throws Exception {
        if (!Pairing.privatePeer(peer)) { err(out, 403, "solo red de casa"); return; }
        if (!step.matches("[a-z0-9]{2,6}")) { err(out, 404, "no existe"); return; }
        int len;
        try { len = Integer.parseInt(h.containsKey("content-length") ? h.get("content-length") : "0"); } catch (Exception e) { len = -1; }
        if (len < 0 || len > 16384) { err(out, 413, "demasiado grande"); return; }
        byte[] body = new byte[len];
        readBody(sock, in, body, System.currentTimeMillis() + 15_000);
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

    /** Antes de cada lectura que espera a la red, el plazo de lectura es lo que queda hasta la hora límite. */
    private static void waitLeft(Socket sock, InputStream in, long deadline) throws Exception {
        if (in.available() > 0) return;
        long left = deadline - System.currentTimeMillis();
        if (left <= 0) throw new java.net.SocketTimeoutException("conexión demasiado lenta");
        sock.setSoTimeout((int) Math.min(left, 30000));
    }

    /** Una línea de hasta [max] bytes que tiene que llegar antes de [deadline]. null si la conexión se cerró. */
    private static String line(Socket sock, InputStream in, long deadline, int max) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while (true) {
            waitLeft(sock, in, deadline);
            c = in.read();
            if (c < 0 || c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > max) throw new java.io.IOException("línea demasiado larga");
        }
        if (c < 0 && b.size() == 0) return null;
        return b.toString("UTF-8");
    }

    /** Cuerpo chico (órdenes y vinculación) con hora límite total. Si llega incompleto, la firma no calza. */
    private static void readBody(Socket sock, InputStream in, byte[] body, long deadline) throws Exception {
        int off = 0, n;
        while (off < body.length) {
            waitLeft(sock, in, deadline);
            n = in.read(body, off, body.length - off);
            if (n <= 0) break;
            off += n;
        }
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
