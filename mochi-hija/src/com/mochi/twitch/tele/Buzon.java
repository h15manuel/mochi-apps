package com.mochi.twitch.tele;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;

/**
 * Lo que llega de Mochi TV cuando no están en el mismo Wi‑Fi, y los avisos que salen hacia ella. Los dos caminos (Casa, en
 * Cloudflare, y Telegram mientras exista) pasan por aquí, así hacen exactamente lo mismo: revisar la firma, abrir el sobre,
 * no repetir una orden, hacerla y cifrar la respuesta.
 */
final class Buzon {
    private final Core core;
    Buzon(Core core) { this.core = core; }

    // ── órdenes ──────────────────────────────────────────────────────────────
    static final class Orden {
        String id, cmd;
        JSONObject a;
        boolean enc;          // vino en sobre: se contesta en sobre
        private String key;
        boolean archivo() { return cmd.equals("shot") || (cmd.equals("log") && a.has("hours")); }
    }

    /**
     * {"o": sobre, "s": hmac(clave, sobre), "to": id de la tele}, o el de antes {"m": json, "s": hmac}. null = no es para esta
     * tele, la firma no vale o ya se hizo.
     */
    Orden leer(JSONObject env) throws Exception {
        String key = core.store.secret("mailbox_key"), inner;
        Orden o = new Orden();
        o.enc = env.has("o");
        o.key = key;
        if (o.enc) {
            String to = env.optString("to");
            if (!to.isEmpty() && !to.equals(core.deviceId())) return null;   // es para otra tele: ni se mira
            String sealed = env.optString("o");
            if (key.length() < 32 || !Lan.same(Lan.hmac(key, sealed.getBytes("UTF-8")), env.optString("s"))) { Log.w("BUZÓN", "firma inválida"); return null; }
            inner = new String(Sobre.open(key, "orden|" + to, sealed), "UTF-8");
        } else {
            inner = env.optString("m");
            // proto 8/9: una orden con «to» es solo para ese aparato; las demás Hijas la dejan pasar sin tocarla ni anotarla
            // (mirar «to» antes de la firma es seguro: lo único que puede pasar es ignorar la orden)
            try { String to = new JSONObject(inner).optString("to"); if (!to.isEmpty() && !to.equals(core.deviceId())) return null; } catch (Exception ignored) { }
            if (key.length() < 32 || !Lan.same(Lan.hmac(key, inner.getBytes("UTF-8")), env.optString("s"))) { Log.w("BUZÓN", "firma inválida"); return null; }
        }
        JSONObject m = new JSONObject(inner);
        o.id = m.optString("id");
        o.cmd = m.optString("cmd");
        o.a = m.optJSONObject("a") == null ? new JSONObject() : m.getJSONObject("a");
        long ts = (long) m.optDouble("ts");
        boolean fresh = o.cmd.equals("install")   // subir la APK puede tardar: 15 min, y el id vale una sola vez
                ? Math.abs(System.currentTimeMillis() / 1000 - ts) <= 900 && Lan.claim(o.id, ts) : Lan.fresh(o.id, ts);
        if (!fresh) { Log.w("BUZÓN", "orden vieja o repetida"); return null; }
        if (!o.cmd.equals("apk")) Log.i("BUZÓN", "orden " + o.cmd);
        return o;
    }

    /** Hace una orden normal y devuelve la respuesta lista para mandar. */
    String hacer(Orden o) throws Exception {
        JSONObject data = core.action(o.cmd, o.a);
        if (o.cmd.equals("state") || o.cmd.equals("toggle") || o.cmd.equals("set") || o.cmd.equals("resume_auto")) data.put("lan", core.lanAddress());
        return bien(o, data);
    }

    /** La captura o el registro, ya cifrados si la orden venía cifrada. */
    byte[] archivo(Orden o) throws Exception {
        byte[] b = o.cmd.equals("shot") ? core.device.screenshotJpeg(Lan.SHOT_W) : Log.lastHours(o.a.optInt("hours", 24));
        return o.enc ? Sobre.sealBytes(o.key, "archivo|" + o.id, b) : b;
    }
    static String leyenda(Orden o) throws Exception {
        JSONObject j = new JSONObject().put("re", o.id).put("ok", true);
        return (o.enc ? j.put("f", "g1") : j).toString();
    }

    static String bien(Orden o, JSONObject data) throws Exception {
        JSONObject b = new JSONObject().put("re", o.id).put("ok", true);
        return (o.enc ? b.put("x", Sobre.seal(o.key, "re|" + o.id, Telegram.zipRaw(data.toString()))) : b.put("z", Telegram.zip(data.toString()))).toString();
    }

    static String mal(Orden o, Exception e) throws Exception {
        String msg = e.getMessage() == null ? "Error en la tele" : e.getMessage();
        if (msg.length() > 300) msg = msg.substring(0, 300);
        JSONObject b = new JSONObject().put("re", o.id).put("ok", false);
        return (o.enc ? b.put("x", Sobre.seal(o.key, "re|" + o.id, Telegram.zipRaw(new JSONObject().put("e", msg).toString()))) : b.put("e", msg)).toString();
    }

    // ── APK por Casa (proto 24): en trozos ───────────────────────────────────
    static final long APK_MAX = 60L << 20;
    private static final int TROZO_MAX = 600 * 1024;
    private String tr;
    private File f;
    private long size, got, tocado;
    private int sigue;
    private String sha;
    private MessageDigest md;

    /**
     * Orden «apk» {tr, i, size, sha256} con un trozo cifrado al lado (dato asociado «trozo|id»). Los trozos llegan en orden; con
     * el último se compara el tamaño y el SHA‑256 que venían en la orden firmada, y recién ahí se instala.
     */
    synchronized String apk(Orden o, byte[] sellado) throws Exception {
        String t = o.a.optString("tr");
        int i = o.a.optInt("i", -1);
        if (!o.enc || !t.matches("[0-9a-f]{16}") || i < 0 || sellado == null) throw new IllegalArgumentException("Trozo inválido");
        if (i == 0) {
            if (tr != null && !tr.equals(t) && System.currentTimeMillis() - tocado < 60_000) throw new IllegalStateException("Ya hay otra APK llegando");
            soltar();
            long s = o.a.optLong("size");
            String h = o.a.optString("sha256");
            if (s <= 0 || s > APK_MAX || !h.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Fuera de casa se pueden mandar APK de hasta " + (APK_MAX >> 20) + " MB");
            if (core.apps.busy()) throw new IllegalStateException("Ya hay otra instalación en curso");
            String space = Apps.spaceProblem(s);
            if (space != null) throw new IllegalStateException(space);
            tr = t; size = s; sha = h; md = MessageDigest.getInstance("SHA-256");
            f = core.apps.incoming(t);
            f.delete();
        } else if (!t.equals(tr) || i != sigue) throw new IllegalStateException("La APK se cortó a medio camino. Mándala de nuevo");
        tocado = System.currentTimeMillis();
        byte[] b = Sobre.openBytes(o.key, "trozo|" + o.id, sellado);
        if (b.length == 0 || b.length > TROZO_MAX || got + b.length > size) { soltar(); throw new IllegalArgumentException("Trozo inválido"); }
        try (FileOutputStream fo = new FileOutputStream(f, true)) { fo.write(b); }
        catch (Exception e) { soltar(); throw e; }
        md.update(b);
        got += b.length;
        sigue = i + 1;
        if (got < size) return bien(o, new JSONObject().put("sigue", sigue));
        boolean igual = Lan.same(Vinculo.hex(md.digest()), sha);
        File lista = f;
        f = null;   // ya no se borra al soltar: ahora es de la instalación
        soltar();
        if (!igual) { lista.delete(); throw new IllegalArgumentException("La APK llegó distinta a la que mandaste"); }
        Log.i("BUZÓN", "APK recibida (" + (size >> 10) + " kB)");
        return bien(o, core.apps.install(lista, "casa"));
    }

    private void soltar() {
        if (f != null) f.delete();
        f = null; tr = null; md = null; got = 0; sigue = 0;
    }

    // ── avisos (datos cortos, cifrados y firmados) ───────────────────────────
    void event(String type, JSONObject data) { event(type, data, 6 * 3600_000L, null); }
    void event(String type, JSONObject data, long ttlMs) { event(type, data, ttlMs, null); }

    /** ttlMs: cuánto queda en Telegram antes de borrarse. foto: JPEG chico, solo por Casa (en Telegram no cabe). */
    void event(String type, JSONObject data, long ttlMs, byte[] foto) {
        String key = core.store.secret("mailbox_key");
        boolean casa = core.casa.activa(), tg = core.telegram.enabled() && core.telegram.channel() != 0;
        if (key.length() < 32 || (!casa && !tg)) { Log.i("EVENTO", type + " " + data); return; }
        core.pool.execute(() -> {
            try {
                JSONObject inner = new JSONObject().put("ev", type).put("d", data).put("ts", System.currentTimeMillis() / 1000)
                        .put("id", Long.toHexString(Double.doubleToLongBits(Math.random())))
                        .put("from", core.deviceId());   // proto 8: qué aparato manda el aviso
                JSONObject env = sobre(key, type, inner);
                // lo único que se lee sin la clave: qué directo muestra esta tele (para el reparto)
                JSONObject p = type.equals("watching") ? data : type.equals("pulse") ? data.optJSONObject("showing") : null;
                if (!type.equals("pulse")) Log.i("EVENTO", type);
                boolean salio = false;
                if (casa) {
                    JSONObject conFoto = foto == null ? env : sobre(key, type, new JSONObject(inner.toString()).put("foto", Vinculo.b64(foto)));
                    salio = core.casa.avisar(conFoto.toString(), p, type.equals("pulse"));
                }
                if (!tg) return;
                // por Telegram va igual mientras exista; un poco después, para que el celular muestre primero el que trae la foto
                if (salio) Core.sleep(5000);
                if (p != null) env.put("p", type.equals("watching") ? data : new JSONObject().put("showing", p));
                core.telegram.publicar(env.toString(), ttlMs);
            } catch (Exception e) {
                Log.w("EVENTO", type + ": " + e.getMessage());
            }
        });
    }

    private JSONObject sobre(String key, String type, JSONObject inner) throws Exception {
        String sealed = Sobre.seal(key, "aviso|" + core.deviceId(), inner.toString().getBytes("UTF-8"));
        return new JSONObject().put("v", sealed).put("s", Lan.hmac(key, sealed.getBytes("UTF-8"))).put("from", core.deviceId()).put("ev", type);
    }
}
