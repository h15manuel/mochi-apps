package com.mochi.twitch.tele;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.zip.Deflater;

/**
 * Bot de Telegram de la tele:
 *  • recibe las órdenes del buzón (canal privado) que deja la app del celular,
 *  • te manda los avisos al chat (tarjetas con imagen),
 *  • entiende unas pocas órdenes escritas (/estado, /captura).
 * Se activa solo cuando hay token (telegram_enabled vale true si no se apagó con «set»).
 */
final class Telegram {
    private final Core core;
    private volatile boolean running;

    Telegram(Core core) { this.core = core; }

    private String token() { return core.store.secret("telegram_token"); }
    long owner() { return core.store.secrets.optLong("owner_chat", 0); }
    long channel() { return core.store.secrets.optLong("mailbox_channel", 0); }
    boolean enabled() { return core.store.cfg.optBoolean("telegram_enabled", true) && token().length() > 20; }

    // ── API ──────────────────────────────────────────────────────────────────
    JSONObject call(String method, String... kv) throws Exception {
        byte[] body = Net.form(kv).getBytes("UTF-8");
        JSONObject j = null;
        for (int attempt = 0; j == null; attempt++) {
            try {
                j = Net.json("POST", "https://api.telegram.org/bot" + token() + "/" + method, null, body,
                        "application/x-www-form-urlencoded", method.equals("getUpdates") ? 40000 : 20000);
            } catch (Net.HttpError e) {
                // «Too Many Requests»: esperar lo que pide Telegram (máx. 15 s) y probar una vez más; «Bad Gateway»: 2 s
                java.util.regex.Matcher ra = java.util.regex.Pattern.compile("\"retry_after\"\\s*:\\s*(\\d+)").matcher(e.body);
                boolean busy = e.body.contains("\"error_code\":429") || ra.find();
                boolean gateway = e.body.contains("\"error_code\":502") || e.body.contains("Bad Gateway");
                if (attempt == 0 && !method.equals("getUpdates") && (busy || gateway)) {
                    long wait = busy ? Math.min(15, ra.find(0) ? Long.parseLong(ra.group(1)) : 3) * 1000 + 300 : 2000;
                    Core.sleep(wait);
                    continue;
                }
                throw new Exception("Telegram " + method + ": " + e.body.replace(token(), "***"));
            }
        }
        if (!j.optBoolean("ok")) throw new Exception("Telegram " + method + ": " + j.optString("description"));
        return j;
    }

    /** Sube una imagen (sendPhoto) o archivo (sendDocument) con texto y botones opcionales. */
    JSONObject upload(String method, String field, long chat, byte[] data, String filename, String mime, String caption, JSONObject markup) throws Exception {
        String boundary = "mochi" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        String[][] fields = {{"chat_id", String.valueOf(chat)}, {"caption", caption}, {"reply_markup", markup == null ? null : markup.toString()},
                {"disable_notification", chat == channel() ? "true" : null}};
        for (String[] f : fields) {
            if (f[1] == null) continue;
            b.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + f[0] + "\"\r\n\r\n").getBytes("UTF-8"));
            b.write(f[1].getBytes("UTF-8"));
            b.write("\r\n".getBytes());
        }
        b.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + field + "\"; filename=\"" + filename
                + "\"\r\nContent-Type: " + mime + "\r\n\r\n").getBytes("UTF-8"));
        b.write(data);
        b.write(("\r\n--" + boundary + "--\r\n").getBytes());
        JSONObject j;
        try {
            j = Net.json("POST", "https://api.telegram.org/bot" + token() + "/" + method, null, b.toByteArray(),
                    "multipart/form-data; boundary=" + boundary, 60000);
        } catch (Net.HttpError e) {
            throw new Exception("Telegram " + method + ": " + e.body.replace(token(), "***"));
        }
        if (!j.optBoolean("ok")) throw new Exception("Telegram " + method + ": " + j.optString("description"));
        return j;
    }

    // ── eventos para la app del celular (datos cortos y firmados) ───────────
    /** Publica {"e": "<json>", "s": hmac} en el buzón; el celular lo convierte en notificación. */
    void event(String type, JSONObject data) { event(type, data, 6 * 3600_000L); }

    /** ttlMs: cuánto queda en el buzón antes de borrarse (el «pulso» dura poco). */
    void event(String type, JSONObject data, long ttlMs) {
        if (!enabled() || channel() == 0) { Log.i("EVENTO", type + " " + data); return; }
        core.pool.execute(() -> {
            try {
                JSONObject inner = new JSONObject().put("ev", type).put("d", data).put("ts", System.currentTimeMillis() / 1000)
                        .put("id", Long.toHexString(Double.doubleToLongBits(Math.random())))
                        .put("from", core.deviceId());   // proto 8: qué aparato manda el aviso
                String text = inner.toString();
                // proto 13: el aviso va cifrado; afuera solo queda lo que la OTRA tele necesita para el reparto (no tiene
                // esta clave): qué tele es, el tipo y, en «watching»/«pulse», qué canal muestra («p»)
                String key = core.store.secret("mailbox_key");
                String sealed = Sobre.seal(key, "aviso|" + core.deviceId(), text.getBytes("UTF-8"));
                JSONObject envj = new JSONObject().put("v", sealed).put("s", Lan.hmac(key, sealed.getBytes("UTF-8")))
                        .put("from", core.deviceId()).put("ev", type);
                if (type.equals("watching")) envj.put("p", data);
                else if (type.equals("pulse") && data.has("showing")) envj.put("p", new JSONObject().put("showing", data.get("showing")));
                String env = envj.toString();
                long mid = call("sendMessage", "chat_id", String.valueOf(channel()), "text", env, "disable_notification", "true")
                        .getJSONObject("result").optLong("message_id");
                if (!type.equals("pulse")) Log.i("EVENTO", type);
                Core.sleep(ttlMs);   // queda un tiempo por si el celular estaba apagado; después se borra
                call("deleteMessage", "chat_id", String.valueOf(channel()), "message_id", String.valueOf(mid));
            } catch (Exception e) {
                Log.w("EVENTO", type + ": " + e.getMessage());
            }
        });
    }

    boolean chatNotices() { return core.store.cfg.optBoolean("chat_notify", true); }

    // ── avisos al dueño ─────────────────────────────────────────────────────
    void text(String msg) {
        if (!enabled() || owner() == 0 || !chatNotices()) { Log.i("AVISO", msg); return; }
        core.pool.execute(() -> {
            try { call("sendMessage", "chat_id", String.valueOf(owner()), "text", msg); }
            catch (Exception e) { Log.w("TELEGRAM", "aviso: " + e.getMessage()); }
        });
    }

    void card(byte[] jpeg, String caption, JSONObject markup) {
        if (!enabled() || owner() == 0 || !chatNotices()) { Log.i("AVISO", "(tarjeta) " + caption); return; }
        core.pool.execute(() -> {
            try { upload("sendPhoto", "photo", owner(), jpeg, "aviso.jpg", "image/jpeg", caption, markup); }
            catch (Exception e) {
                Log.w("TELEGRAM", "tarjeta: " + e.getMessage());
                text(caption);
            }
        });
    }

    static JSONObject buttons(String[]... rows) {
        try {
            JSONArray kb = new JSONArray();
            for (String[] row : rows) {
                JSONArray r = new JSONArray();
                for (int i = 0; i + 1 < row.length; i += 2) r.put(new JSONObject().put("text", row[i]).put("callback_data", row[i + 1]));
                kb.put(r);
            }
            return new JSONObject().put("inline_keyboard", kb);
        } catch (Exception e) {
            return null;
        }
    }

    // ── recepción ───────────────────────────────────────────────────────────
    void start() {
        if (running) return;
        running = true;
        core.pool.execute(this::publishCommands);
        Thread t = new Thread(this::loop, "telegram");
        t.setDaemon(true);
        t.start();
    }

    private void loop() {
        while (running) {
            if (!enabled()) { Core.sleep(10_000); continue; }
            try {
                long offset = core.store.st.optLong("tg_offset", 0);
                JSONArray r = call("getUpdates", "offset", String.valueOf(offset), "timeout", "25",
                        "allowed_updates", "[\"message\",\"channel_post\",\"callback_query\"]").getJSONArray("result");
                for (int i = 0; i < r.length(); i++) {
                    JSONObject u = r.getJSONObject(i);
                    offset = u.getLong("update_id") + 1;
                    final JSONObject upd = u;
                    core.pool.execute(() -> dispatch(upd));
                }
                if (r.length() > 0) core.store.setState("tg_offset", offset);
                core.store.st.put("last_telegram_ok", System.currentTimeMillis() / 1000);
            } catch (Exception e) {
                String msg = String.valueOf(e.getMessage());
                if (msg.contains("Conflict") || msg.contains("409")) {
                    // Otro aparato está leyendo con el mismo bot: cada tele necesita su propio token
                    if (System.currentTimeMillis() / 1000 - core.store.st.optLong("tg_conflict") > 3600)
                        Log.w("TELEGRAM", "Otro aparato usa este mismo bot. Cargá en esta tele el token de un bot propio (SetupReceiver).");
                    core.store.setState("tg_conflict", System.currentTimeMillis() / 1000);
                    Core.sleep(30_000);
                } else {
                    Log.w("TELEGRAM", msg);
                    Core.sleep(5000);
                }
            }
        }
    }

    private void dispatch(JSONObject u) {
        try {
            if (!u.has("channel_post")) Log.i("TELEGRAM", "llegó " + (u.has("callback_query") ? "un botón" : "un mensaje"));
            if (u.has("channel_post")) mailbox(u.getJSONObject("channel_post"));
            else if (u.has("callback_query")) callback(u.getJSONObject("callback_query"));
            else if (u.has("message")) message(u.getJSONObject("message"));
        } catch (Throwable e) {
            Log.w("TELEGRAM", "orden: " + e);
        }
    }

    // ── buzón (app del celular fuera de casa) ───────────────────────────────
    private void mailbox(JSONObject post) throws Exception {
        if (post.getJSONObject("chat").optLong("id") != channel()) { Log.w("BUZÓN", "mensaje de otro canal: " + post.getJSONObject("chat").optLong("id")); return; }
        String text = post.optString("text", post.optString("caption", ""));
        // En el canal también escriben Mamá (respuestas que esperan) y las otras teles (sus avisos y respuestas).
        if (text.startsWith("{\"e\"") || text.startsWith("{\"v\"")) { core.peers.onEvent(text); return; }   // aviso: solo interesa qué muestra otra tele
        if (text.startsWith("{\"re\"")) return;                                // respuesta de otra tele a Mamá
        if (text.startsWith("{\"lista\"")) { core.pool.execute(() -> core.adoptList(text)); return; }   // lista compartida (firmada)
        if (!text.startsWith("{\"m\"") && !text.startsWith("{\"o\"")) { Log.i("BUZÓN", "mensaje que no es una orden: " + (text.length() > 40 ? text.substring(0, 40) : text)); return; }
        JSONObject env = new JSONObject(text);
        String key = core.store.secret("mailbox_key");
        String inner;
        final boolean enc = env.has("o");
        if (enc) {
            // proto 13: orden cifrada {"o": sobre, "s": hmac(clave, sobre), "to": id de la tele}
            String to = env.optString("to");
            if (!to.isEmpty() && !to.equals(core.deviceId())) return;   // es para otra tele: ni se mira
            String sealed = env.optString("o");
            if (key.length() < 32 || !Lan.same(Lan.hmac(key, sealed.getBytes("UTF-8")), env.optString("s"))) { Log.w("BUZÓN", "firma inválida"); return; }
            inner = new String(Sobre.open(key, "orden|" + to, sealed), "UTF-8");
        } else {
            inner = env.optString("m");
            // proto 8/9: una orden con «to» es solo para ese aparato; las demás Hijas la dejan pasar sin tocarla ni anotarla
            // (mirar «to» antes de la firma es seguro: lo único que puede pasar es ignorar la orden)
            try { String to = new JSONObject(inner).optString("to"); if (!to.isEmpty() && !to.equals(core.deviceId())) return; } catch (Exception ignored) { }
            if (key.length() < 32 || !Lan.same(Lan.hmac(key, inner.getBytes("UTF-8")), env.optString("s"))) { Log.w("BUZÓN", "firma inválida"); return; }
        }
        JSONObject m = new JSONObject(inner);
        String id = m.optString("id");
        long mts = (long) m.optDouble("ts");
        boolean fresh = "install".equals(m.optString("cmd"))   // subir la APK puede tardar: 15 min, y el id vale una sola vez
                ? Math.abs(System.currentTimeMillis() / 1000 - mts) <= 900 && Lan.claim(id, mts) : Lan.fresh(id, mts);
        if (!fresh) { Log.w("BUZÓN", "orden vieja o repetida"); return; }
        String cmd = m.optString("cmd");
        Log.i("BUZÓN", "orden " + cmd);
        long ch = channel();
        long[] toDelete = {post.optLong("message_id"), 0};
        try {
            if (cmd.equals("install")) {
                JSONObject data = installFromPost(post, m.optJSONObject("a") == null ? new JSONObject() : m.getJSONObject("a"), id);
                String body = replyBody(id, enc, key, data);
                toDelete[1] = call("sendMessage", "chat_id", String.valueOf(ch), "text", body, "disable_notification", "true")
                        .getJSONObject("result").optLong("message_id");
            } else if (cmd.equals("log") && m.optJSONObject("a") != null && m.getJSONObject("a").has("hours")) {
                byte[] gz = Log.lastHours(m.getJSONObject("a").optInt("hours", 24));
                JSONObject r = enc
                        ? upload("sendDocument", "document", ch, Sobre.sealBytes(key, "archivo|" + id, gz), "hija.bin", "application/octet-stream",
                                new JSONObject().put("re", id).put("ok", true).put("f", "g1").toString(), null)
                        : upload("sendDocument", "document", ch, gz, "hija-registro.txt.gz", "application/gzip",
                                new JSONObject().put("re", id).put("ok", true).toString(), null);
                toDelete[1] = r.getJSONObject("result").optLong("message_id");
            } else if (cmd.equals("shot")) {
                byte[] jpeg = core.device.screenshotJpeg(Lan.SHOT_W);
                JSONObject r = enc
                        ? upload("sendDocument", "document", ch, Sobre.sealBytes(key, "archivo|" + id, jpeg), "tele.bin", "application/octet-stream",
                                new JSONObject().put("re", id).put("ok", true).put("f", "g1").toString(), null)
                        : upload("sendDocument", "document", ch, jpeg, "tele.jpg", "image/jpeg",
                                new JSONObject().put("re", id).put("ok", true).toString(), null);
                toDelete[1] = r.getJSONObject("result").optLong("message_id");
            } else {
                JSONObject data = core.action(cmd, m.optJSONObject("a") == null ? new JSONObject() : m.getJSONObject("a"));
                if (cmd.equals("state") || cmd.equals("toggle") || cmd.equals("set") || cmd.equals("resume_auto")) data.put("lan", core.lanAddress());
                String body = replyBody(id, enc, key, data);
                if (body.length() > 4000) body = new JSONObject().put("re", id).put("ok", false).put("e", "Respuesta demasiado grande").toString();
                toDelete[1] = call("sendMessage", "chat_id", String.valueOf(ch), "text", body, "disable_notification", "true")
                        .getJSONObject("result").optLong("message_id");
            }
        } catch (Exception e) {
            String msg = e.getMessage() == null ? "Error en la tele" : e.getMessage();
            msg = msg.length() > 300 ? msg.substring(0, 300) : msg;
            JSONObject bad = new JSONObject().put("re", id).put("ok", false);
            if (enc) bad.put("x", Sobre.seal(key, "re|" + id, zipRaw(new JSONObject().put("e", msg).toString())));
            else bad.put("e", msg);
            toDelete[1] = call("sendMessage", "chat_id", String.valueOf(ch), "text", bad.toString(),
                    "disable_notification", "true").getJSONObject("result").optLong("message_id");
        }
        core.pool.execute(() -> {   // el buzón queda limpio a los 2 minutos
            Core.sleep(120_000);
            for (long mid : toDelete) if (mid > 0) try { call("deleteMessage", "chat_id", String.valueOf(ch), "message_id", String.valueOf(mid)); } catch (Exception ignored) { }
        });
    }

    /** La APK viene como archivo adjunto a la orden; la firma cubre su SHA-256 y su tamaño. Telegram deja bajar hasta 20 MB. */
    private JSONObject installFromPost(JSONObject post, JSONObject a, String id) throws Exception {
        JSONObject doc = post.optJSONObject("document");
        if (doc == null) throw new IllegalArgumentException("Falta el archivo");
        long size = a.optLong("size");
        String sha = a.optString("sha256").toLowerCase();
        if (size <= 0 || size > 20L << 20 || doc.optLong("file_size") != size || !sha.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("Por Telegram solo se pueden mandar APK de hasta 20 MB");
        if (core.apps.busy()) throw new IllegalStateException("Ya hay otra instalación en curso");
        String space = Apps.spaceProblem(size);
        if (space != null) throw new IllegalStateException(space);
        String path = call("getFile", "file_id", doc.getString("file_id")).getJSONObject("result").getString("file_path");
        java.io.File f = core.apps.incoming(id.replaceAll("[^A-Za-z0-9]", ""));
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://api.telegram.org/file/bot" + token() + "/" + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        long got = 0;
        try (java.io.InputStream in = c.getInputStream(); java.io.FileOutputStream fo = new java.io.FileOutputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                got += n;
                if (got > size) break;
                md.update(buf, 0, n);
                fo.write(buf, 0, n);
            }
        } catch (Exception e) {
            f.delete();
            throw new Exception("No pude bajar la APK de Telegram");
        } finally { c.disconnect(); }
        StringBuilder hex = new StringBuilder();
        for (byte b : md.digest()) hex.append(String.format("%02x", b & 0xff));
        if (got != size || !Lan.same(hex.toString(), sha)) { f.delete(); throw new IllegalArgumentException("La APK llegó distinta a la que mandaste"); }
        Log.i("BUZÓN", "APK recibida (" + (size >> 10) + " kB)");
        return core.apps.install(f, "telegram");
    }

    /** Respuesta a una orden: cifrada («x», proto 13) si la orden vino cifrada; si no, comprimida («z») como antes. */
    private static String replyBody(String id, boolean enc, String key, JSONObject data) throws Exception {
        JSONObject b = new JSONObject().put("re", id).put("ok", true);
        if (enc) b.put("x", Sobre.seal(key, "re|" + id, zipRaw(data.toString())));
        else b.put("z", zip(data.toString()));
        return b.toString();
    }

    static byte[] zipRaw(String s) throws Exception { return Base64.decode(zip(s), Base64.NO_WRAP); }

    static String zip(String s) throws Exception {
        Deflater d = new Deflater(9);
        d.setInput(s.getBytes("UTF-8"));
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    // ── chat con el dueño ───────────────────────────────────────────────────
    private volatile long lastNoOrders;
    private void message(JSONObject msg) throws Exception {
        long chat = msg.getJSONObject("chat").optLong("id");
        if (chat != owner()) return;
        String text = msg.optString("text").trim();
        if (text.isEmpty()) return;
        String reply;
        // 3.3: Nacho maneja todo desde Mochi TV (y Claude por Mochi Puente); Telegram es solo un transporte.
        // Las órdenes escritas quedan apagadas salvo que se active «bot_orders».
        if (!core.store.cfg.optBoolean("bot_orders", false)) {
            if (System.currentTimeMillis() - lastNoOrders < 10 * 60_000L) return;   // un aviso cada 10 min, no uno por mensaje
            lastNoOrders = System.currentTimeMillis();
            call("sendMessage", "chat_id", String.valueOf(chat), "text", "Las órdenes se dan desde Mochi TV (o con Claude por Mochi Puente). Por aquí solo llegan los avisos de la tele.");
            return;
        }
        try { reply = Bot.handle(core, text); }
        catch (Exception e) { reply = "❌ " + (e.getMessage() == null ? "No pude hacerlo" : e.getMessage()); }
        if (reply != null) call("sendMessage", "chat_id", String.valueOf(chat), "text", reply.length() > 4000 ? reply.substring(0, 4000) : reply);
    }

    /** Menú «/» del bot (una vez por versión). */
    private void publishCommands() {
        try {
            boolean on = core.store.cfg.optBoolean("bot_orders", false);
            String mark = Core.VERSION + (on ? "" : "-sin");
            if (!enabled() || mark.equals(core.store.st.optString("bot_cmds"))) return;
            JSONArray cmds = new JSONArray();   // sin órdenes escritas: menú vacío
            if (on) for (String[] c : Bot.COMMANDS) cmds.put(new JSONObject().put("command", c[0]).put("description", c[1]));
            call("setMyCommands", "commands", cmds.toString());
            core.store.setState("bot_cmds", mark);
        } catch (Exception e) { Log.w("TELEGRAM", "menú: " + e.getMessage()); }
    }

    private void callback(JSONObject q) throws Exception {
        if (q.getJSONObject("from").optLong("id") != owner()) return;
        String data = q.optString("data");
        call("answerCallbackQuery", "callback_query_id", q.optString("id"));
        if (data.equals("shot")) sendShot();
        else if (data.equals("auto_off")) { core.action("set", new JSONObject().put("auto_enabled", false)); text("🤖 Automático desactivado."); }
        else if (data.equals("alarm_off")) { core.action("set", new JSONObject().put("pluto_alarm_enabled", false)); text("⏰ Despertador desactivado."); }
    }

    void sendShot() {
        core.pool.execute(() -> {
            try {
                byte[] jpeg = core.device.screenshotJpeg(Lan.SHOT_W);
                upload("sendPhoto", "photo", owner(), jpeg, "tele.jpg", "image/jpeg", "📸 La tele ahora",
                        buttons(new String[]{"📸 Otra captura", "shot"}));
            } catch (Exception e) {
                text("❌ No pude capturar la pantalla: " + e.getMessage());
            }
        });
    }
}
