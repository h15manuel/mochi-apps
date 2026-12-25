package com.mochi.twitch.tele;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.zip.Deflater;

/**
 * Lo que llega de Mochi TV cuando no están en el mismo Wi‑Fi, y los avisos que salen hacia ella. Llegan y salen por
 * Casa; aquí se revisa la firma, se abre el sobre, se evita repetir una orden, se hace y se cifra la respuesta.
 */
final class Buzon {
    private final Core core;
    Buzon(Core core) { this.core = core; }

    // ── órdenes ──────────────────────────────────────────────────────────────
    static final class Orden {
        String id, cmd;
        JSONObject a;
        boolean repetida;     // ya se recibió (por Wi‑Fi o por aquí): no se hace de nuevo, solo se avisa
        private String key;
        boolean archivo() { return cmd.equals("shot") || (cmd.equals("log") && a.has("hours")); }
    }

    /**
     * {"o": sobre, "s": hmac(clave, sobre), "to": id de la tele}, siempre en sobre. null = no es para esta tele, la firma no vale o ya se hizo.
     */
    Orden leer(JSONObject env) throws Exception {
        String key = core.store.secret("mailbox_key"), to = env.optString("to"), sealed = env.optString("o");
        if (sealed.isEmpty() || !to.equals(core.deviceId())) return null;
        if (key.length() < 32 || !Lan.same(Lan.hmac(key, sealed.getBytes("UTF-8")), env.optString("s"))) { Log.w("BUZÓN", "firma inválida"); return null; }
        String inner = new String(Sobre.open(key, "orden|" + to, sealed), "UTF-8");
        Orden o = new Orden();
        o.key = key;
        JSONObject m = new JSONObject(inner);
        o.id = m.optString("id");
        o.cmd = m.optString("cmd");
        o.a = m.optJSONObject("a") == null ? new JSONObject() : m.getJSONObject("a");
        long ts = (long) m.optDouble("ts");
        if (!Lan.fresh(o.id, ts)) {
            Log.w("BUZÓN", "orden vieja o repetida");
            if (Math.abs(System.currentTimeMillis() / 1000 - ts) > 120) return null;
            o.repetida = true;
            return o;
        }
        if (!o.cmd.equals("apk")) Log.i("BUZÓN", "orden " + o.cmd);
        return o;
    }

    /** Hace una orden normal y devuelve la respuesta lista para mandar. */
    String hacer(Orden o) throws Exception {
        JSONObject data = core.action(o.cmd, o.a);
        if (o.cmd.equals("state") || o.cmd.equals("toggle") || o.cmd.equals("set") || o.cmd.equals("resume_auto")) data.put("lan", core.lanAddress());
        return bien(o, data);
    }

    /** La captura o el registro, ya cifrados. */
    byte[] archivo(Orden o) throws Exception {
        byte[] b = o.cmd.equals("shot") ? core.device.screenshotJpeg(Lan.SHOT_W) : Log.lastHours(o.a.optInt("hours", 24));
        return Sobre.sealBytes(o.key, "archivo|" + o.id, b);
    }
    static String leyenda(Orden o) throws Exception {
        return new JSONObject().put("re", o.id).put("ok", true).put("f", "g1").toString();
    }

    static String bien(Orden o, JSONObject data) throws Exception {
        return new JSONObject().put("re", o.id).put("ok", true).put("x", Sobre.seal(o.key, "re|" + o.id, zip(data.toString()))).toString();
    }

    static String mal(Orden o, Exception e) throws Exception {
        String msg = e.getMessage() == null ? "Error en la tele" : e.getMessage();
        if (msg.length() > 300) msg = msg.substring(0, 300);
        return new JSONObject().put("re", o.id).put("ok", false).put("x", Sobre.seal(o.key, "re|" + o.id, zip(new JSONObject().put("e", msg).toString()))).toString();
    }

    private static byte[] zip(String s) throws Exception {
        Deflater d = new Deflater(9);
        d.setInput(s.getBytes("UTF-8"));
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return out.toByteArray();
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
        if (!t.matches("[0-9a-f]{16}") || i < 0 || sellado == null) throw new IllegalArgumentException("Trozo inválido");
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
    void event(String type, JSONObject data) { event(type, data, null); }

    /** foto: JPEG chico (o null). Sin Mochi TV vinculada queda solo en el registro. */
    void event(String type, JSONObject data, byte[] foto) {
        String key = core.store.secret("mailbox_key");
        if (key.length() < 32 || !core.casa.activa()) { Log.i("EVENTO", type + " " + data); return; }
        core.pool.execute(() -> {
            try {
                JSONObject inner = new JSONObject().put("ev", type).put("d", data).put("ts", System.currentTimeMillis() / 1000)
                        .put("id", Long.toHexString(new java.security.SecureRandom().nextLong()))
                        .put("from", core.deviceId());   // proto 8: qué aparato manda el aviso
                if (foto != null) inner.put("foto", Vinculo.b64(foto));
                // lo único que se lee sin la clave: qué directo muestra esta tele (para el reparto)
                JSONObject p = type.equals("watching") ? data : type.equals("pulse") ? data.optJSONObject("showing") : null;
                if (!type.equals("pulse")) Log.i("EVENTO", type);
                core.casa.avisar(type, sobre(key, type, inner).toString(), p);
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
