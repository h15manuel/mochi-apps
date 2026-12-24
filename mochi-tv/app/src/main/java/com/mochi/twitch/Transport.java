package com.mochi.twitch;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.Inflater;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Habla con la tele con el mismo protocolo firmado (HMAC-SHA256) y cifrado por tres caminos, en este orden: Wi‑Fi de casa
 * (HTTP directo, rápido), Casa (Cloudflare, 5.15) y, mientras exista, el canal privado de Telegram.
 */
public final class Transport {
    static final String TAG = "tele";
    private final Context ctx;
    private final SharedPreferences prefs;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Pending> pending = new HashMap<>();
    private volatile boolean polling;
    private Thread poller;
    volatile String lastRoute = "";
    final Casa casa;

    static final class Pending {
        final CountDownLatch done = new CountDownLatch(1);
        /**
         * 5.1: clave con la que la respuesta TIENE que venir en sobre cifrado (tele con protocolo 13 y orden cifrada);
         * null = orden sin cifrar (tele vieja o todavía sin protocolo conocido), se acepta la respuesta de antes.
         */
        final String sealKey;
        /** La respuesta es un archivo (captura, registro). */
        final boolean bin;
        JSONObject reply;   // ya abierta: {"re","ok","z"} o {"re","ok":false,"e"}
        byte[] file;        // ya descifrado
        volatile boolean ausente;   // Casa: la tele no está conectada (la orden no llegó a ninguna parte)
        Pending(String sealKey, boolean bin) { this.sealKey = sealKey; this.bin = bin; }
    }

    static final class Result {
        final String route;
        final JSONObject json;
        final byte[] bytes;
        Result(String route, JSONObject json, byte[] bytes) { this.route = route; this.json = json; this.bytes = bytes; }
    }

    private static Transport instance;

    /** Una sola instancia: la comparten la app abierta y el servicio que escucha avisos. */
    static synchronized Transport get(Context ctx) {
        if (instance == null) instance = new Transport(ctx);
        return instance;
    }

    /** slot: de qué tele vino el aviso (se sabe por la clave que lo firma). */
    interface EventListener { void onEvent(String type, JSONObject data, long ts, String slot); }
    volatile EventListener events;

    /** Claves que se guardan cifradas (Vault): nunca en texto plano en el teléfono. */
    private static final java.util.Set<String> SECRET = new java.util.HashSet<>(java.util.Arrays.asList(
            "token", "key", "twitch_secret", "tw_user_token", "tw_refresh", "tw_device_code", "gh_token", "tele_bundle", "adb_key"));
    private final Map<String, String> plain = new HashMap<>();   // descifradas, solo en memoria

    String pref(String base) {
        String k = sk(base);
        if (!SECRET.contains(base)) return prefs.getString(k, "");
        synchronized (plain) {
            String v = plain.get(k);
            if (v != null) return v;
            String raw = prefs.getString(k, "");
            try {
                v = Vault.open(raw);
            } catch (Exception e) {
                // 5.1: ya no falla en silencio: queda anotado y la app lo avisa una vez (ver takeKeyProblem)
                Bitacora.w(TAG, "clave ilegible: " + k + " (" + e.getClass().getSimpleName() + ")");
                keyProblem = true;
                v = "";
            }
            if (!raw.isEmpty() && !raw.startsWith("v1:")) {   // migra lo viejo (si no se puede, la clave igual se lee)
                try { prefs.edit().putString(k, Vault.seal(raw)).apply(); }
                catch (Exception e) { Bitacora.w(TAG, "no pude cifrar " + k + " al migrarla"); }
            }
            plain.put(k, v);
            return v;
        }
    }

    /** 5.1: ¿alguna clave guardada no se pudo descifrar? Devuelve true una sola vez (para avisarlo en pantalla). */
    private volatile boolean keyProblem;

    boolean takeKeyProblem() {
        if (!keyProblem) return false;
        keyProblem = false;
        return true;
    }

    /** Devuelve false si una clave secreta no se pudo cifrar (y entonces no se guardó). */
    boolean setPref(String base, String v) {
        String k = sk(base);
        if (!SECRET.contains(base)) { prefs.edit().putString(k, v).apply(); return true; }
        synchronized (plain) {
            try { prefs.edit().putString(k, v.isEmpty() ? "" : Vault.seal(v)).apply(); plain.put(k, v); return true; }
            catch (Exception e) { Bitacora.w(TAG, "no pude cifrar " + k + " (" + e.getClass().getSimpleName() + ")"); return false; }
        }
    }

    private Transport(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE);
        Bitacora.init(ctx);
        this.casa = new Casa(this.ctx, this);
    }

    /** Órdenes cuya respuesta es un archivo (captura, registro) y no un JSON. */
    private static boolean binary(String cmd, JSONObject args) { return cmd.equals("shot") || (cmd.equals("log") && args.has("hours")); }

    /** Con la clave del buzón y la dirección de la tele ya funciona en casa; Casa (o el bot, mientras exista) suma el camino desde fuera. */
    boolean configured() {
        return pref("key").length() >= 32 && (casaReady() || telegramReady() || !lanAddress().isEmpty());
    }

    /** ¿Hay bot de Mochi TV y canal? Sin eso, solo Wi‑Fi de casa. */
    boolean telegramReady() { return pref("token").length() > 20 && channel() != 0; }

    /** ¿La tele elegida se puede manejar por Casa? (quedó registrada en el conector que se usa ahora) */
    boolean casaReady() {
        String host = PuenteMama.conector(ctx);
        return !host.isEmpty() && !pref("casa_pub").isEmpty() && host.equals(pref("casa_host")) && !hid().isEmpty();
    }

    private String hid() { JSONObject d = devJson(activeSlot()); return d == null ? "" : d.optString("hid"); }

    String lanAddress() { return prefs.getString(sk("lan"), ""); }
    /** La primera tele conserva la dirección de siempre como respaldo; las demás necesitan la suya. */
    private String lanOrDefault() {
        String a = lanAddress();
        return !a.isEmpty() ? a : MAIN.equals(activeSlot()) ? "192.168.1.7:8767" : "0.0.0.0:8767";
    }
    void setLan(String addr) { prefs.edit().putString(sk("lan"), addr).apply(); lanDown.remove(activeSlot()); }
    long channel() { return prefs.getLong(sk("channel"), 0); }
    void setChannel(long ch) { if (ch != 0) prefs.edit().putLong(sk("channel"), ch).apply(); }

    // ── varias teles (Mochi TV 4.5, protocolo 8) ────────────────────────────
    /**
     * Cada tele es un «lugar» (slot) con su propia clave del buzón, dirección en el Wi‑Fi, canal y copia de claves.
     * La primera ("1") usa las claves de siempre (así una Mochi TV vieja queda igual); las demás, «clave@slot».
     * El bot de Mochi TV (token) y lo de Twitch del celular son uno solo para todas.
     */
    static final String MAIN = "1";
    private static final java.util.Set<String> SCOPED = new java.util.HashSet<>(java.util.Arrays.asList(
            "key", "lan", "channel", "tele_bundle", "last_route", "proto", "casa_pub", "casa_host"));
    /** Mientras dura un pedido, la tele queda fija aunque en la pantalla elijas otra. */
    private final ThreadLocal<String> pinned = new ThreadLocal<>();
    private final Map<String, Long> lanDown = new java.util.concurrent.ConcurrentHashMap<>();

    public static final class Dev {
        public final String slot, name, hid;
        Dev(String slot, String name, String hid) { this.slot = slot; this.name = name; this.hid = hid; }
    }

    String activeSlot() {
        String p = pinned.get();
        if (p != null) return p;
        String a = prefs.getString("active_dev", MAIN);
        return devJson(a) != null ? a : MAIN;
    }

    private String sk(String k) {
        String s = activeSlot();
        return MAIN.equals(s) || !SCOPED.contains(k) ? k : k + "@" + s;
    }

    /** Hace algo con otra tele fija (sin cambiar la que se ve en pantalla). */
    <T> T on(String slot, java.util.concurrent.Callable<T> c) throws Exception {
        String prev = pinned.get();
        pinned.set(slot);
        try { return c.call(); }
        finally { if (prev == null) pinned.remove(); else pinned.set(prev); }
    }

    Result callOn(String slot, String cmd, JSONObject args) throws Exception { return on(slot, () -> call(cmd, args)); }

    private synchronized JSONArray devArray() {
        try {
            JSONArray a = new JSONArray(prefs.getString("devices", "[]"));
            if (a.length() > 0) return a;
        } catch (Exception ignored) { }
        try { return new JSONArray().put(new JSONObject().put("slot", MAIN).put("name", "Tele principal").put("hid", "")); }
        catch (Exception e) { return new JSONArray(); }
    }

    private JSONObject devJson(String slot) {
        JSONArray a = devArray();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && slot.equals(o.optString("slot"))) return o; }
        return null;
    }

    synchronized java.util.List<Dev> devices() {
        java.util.List<Dev> out = new java.util.ArrayList<>();
        JSONArray a = devArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(new Dev(o.optString("slot"), o.optString("name", "Tele"), o.optString("hid")));
        }
        return out;
    }

    String deviceName(String slot) { JSONObject o = devJson(slot); return o == null ? "Tele" : o.optString("name", "Tele"); }

    private synchronized void saveDevices(JSONArray a) { prefs.edit().putString("devices", a.toString()).apply(); }

    synchronized void setActive(String slot) { if (devJson(slot) != null) prefs.edit().putString("active_dev", slot).apply(); }

    /** Agrega una tele (todavía sin claves) y devuelve su lugar. */
    synchronized String addDevice(String name) {
        JSONArray a = devArray();
        int max = 1;
        for (int i = 0; i < a.length(); i++) try { max = Math.max(max, Integer.parseInt(a.getJSONObject(i).optString("slot"))); } catch (Exception ignored) { }
        String slot = String.valueOf(max + 1);
        try { a.put(new JSONObject().put("slot", slot).put("name", name.isEmpty() ? "Tele " + slot : name).put("hid", "")); } catch (Exception ignored) { }
        saveDevices(a);
        return slot;
    }

    synchronized void renameDevice(String slot, String name) {
        JSONArray a = devArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && slot.equals(o.optString("slot"))) try { o.put("name", name); o.put("named", true); } catch (Exception ignored) { }
        }
        saveDevices(a);
    }

    /** La Hija 2.7 dice quién es (state.device): se guarda su id y, si no le pusiste nombre, el suyo. */
    synchronized void noteDevice(String slot, String hid, String name) {
        JSONArray a = devArray();
        boolean changed = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !slot.equals(o.optString("slot"))) continue;
            try {
                if (!hid.isEmpty() && !hid.equals(o.optString("hid"))) { o.put("hid", hid); changed = true; }
                if (!name.isEmpty() && !o.optBoolean("named") && !name.equals(o.optString("name"))) { o.put("name", name); changed = true; }
            } catch (Exception ignored) { }
        }
        if (changed || prefs.getString("devices", "").isEmpty()) saveDevices(a);
    }

    /** Borra una tele agregada (la primera no se borra) con todas sus claves. */
    synchronized void removeDevice(String slot) {
        if (MAIN.equals(slot)) return;
        JSONArray a = devArray(), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && !slot.equals(o.optString("slot"))) out.put(o); }
        saveDevices(out);
        SharedPreferences.Editor e = prefs.edit();
        for (String k : SCOPED) e.remove(k + "@" + slot);
        if (slot.equals(prefs.getString("active_dev", MAIN))) e.putString("active_dev", MAIN);
        e.apply();
        synchronized (plain) { for (String k : SCOPED) plain.remove(k + "@" + slot); }
        casa.avisarTeles();   // 5.15: el conector también la olvida y la corta
        PuenteMama.olvidar(ctx, slot);   // 5.11: sus permisos de Claude no los hereda la próxima tele que use este número
    }

    /** Clave del buzón de cada tele: para saber de cuál viene un aviso. */
    private Map<String, String> allKeys() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (Dev d : devices()) {
            try { String k = on(d.slot, () -> pref("key")); if (k.length() >= 32) m.put(d.slot, k); } catch (Exception ignored) { }
        }
        return m;
    }

    private java.util.Set<Long> allChannels() {
        java.util.Set<Long> s = new java.util.HashSet<>();
        for (Dev d : devices()) try { long c = on(d.slot, this::channel); if (c != 0) s.add(c); } catch (Exception ignored) { }
        return s;
    }

    /** Orden solo por Wi‑Fi (nunca por Casa ni Telegram), por ejemplo para cambiar la clave. */
    JSONObject lanOnly(String cmd, JSONObject args) throws Exception {
        if (!onWifi()) throw new Exception("Conéctate al Wi‑Fi de casa");
        return lan(cmd, args).json;
    }

    void configureTwitch(String id, String secret) {
        if (id != null && secret != null) { setPref("twitch_id", id); setPref("twitch_secret", secret); }
    }

    /** Devuelve false si alguna clave no se pudo guardar cifrada. */
    boolean configure(String token, String key, long channel, String lan) {
        boolean ok = true;
        if (token != null) ok &= setPref("token", token);
        if (key != null) ok &= setPref("key", key);
        if (!ok) return false;   // 5.4: si una clave no se pudo cifrar, no se cambia nada más
        if (channel != 0) prefs.edit().putLong(sk("channel"), channel).apply();
        if (lan != null) prefs.edit().putString(sk("lan"), lan).apply();
        return true;
    }

    // ── firma ────────────────────────────────────────────────────────────────
    String sign(byte[] data) throws Exception { return hmac(data); }

    private String hmac(byte[] data) throws Exception { return hmacWith(pref("key"), data); }

    private static String hmacWith(String key, byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
        byte[] out = mac.doFinal(data);
        StringBuilder sb = new StringBuilder();
        for (byte b : out) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    private String newId() {
        byte[] b = new byte[8];
        random.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }

    // ── pedido principal ────────────────────────────────────────────────────
    Result call(String cmd, JSONObject args) throws Exception {
        if (pinned.get() == null) return on(activeSlot(), () -> call(cmd, args));
        long t0 = System.currentTimeMillis();
        try {
            Result r = route(cmd, args);
            if (!cmd.equals("state")) Bitacora.i("ORDEN", cmd + " por " + r.route + " en " + (System.currentTimeMillis() - t0) + " ms");
            return r;
        } catch (Exception e) {
            Bitacora.w("ORDEN", cmd + " falló" + (cmd.equals("state") ? "" : " tras " + (System.currentTimeMillis() - t0) + " ms") + ": " + e.getMessage());
            throw e;
        }
    }

    private Result route(String cmd, JSONObject args) throws Exception {
        if (!configured()) throw new Exception("Falta configurar la app");
        Long down = lanDown.get(activeSlot());
        // Si el Wi‑Fi falló hace poco (p. ej. la Hija se estaba reiniciando), antes de irse a Telegram se prueba
        // /health: si la tele ya contesta, la orden vuelve a ir por Wi‑Fi (más rápida y sin depender del bot).
        if (onWifi() && down != null && System.currentTimeMillis() <= down && lanReachable()) { lanDown.remove(activeSlot()); down = null; }
        if (onWifi() && (down == null || System.currentTimeMillis() > down)) {
            try {
                Result r = lan(cmd, args);
                lastRoute = "wifi";
                return r;
            } catch (java.io.IOException e) {
                Bitacora.w(TAG, "wifi no responde: " + e + " causa=" + e.getCause(), e);
                lanDown.put(activeSlot(), System.currentTimeMillis() + 20_000);
            }
        }
        // 5.15: de Casa a Telegram se pasa solo si la orden seguro no llegó; si llegó y no hubo respuesta, repetirla la haría dos veces
        if (casaReady()) {
            try { Result r = porCasa(cmd, args, null, binary(cmd, args) ? 45 : 25); lastRoute = "casa"; return r; }
            catch (NoLlego e) { if (!telegramReady()) throw new Exception(e.getMessage()); }
        }
        if (!telegramReady()) throw new Exception(onWifi() ? "La tele no responde por Wi‑Fi" : "Abre Mochi TV una vez en casa, con la tele encendida, para poder usarla desde fuera");
        Result r = telegram(cmd, args);
        lastRoute = "telegram";
        return r;
    }

    private boolean onWifi() {
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network n = cm.getActiveNetwork();
        NetworkCapabilities c = n == null ? null : cm.getNetworkCapabilities(n);
        return c != null && (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
    }

    private Result lan(String cmd, JSONObject args) throws Exception { return lan(cmd, args, newId()); }

    /** Como lanOnly, pero con el id del pedido fijado (la orden rotate_key lo usa como dato asociado del cifrado). */
    JSONObject lanOnlyWithId(String cmd, JSONObject args, String id) throws Exception {
        if (!onWifi()) throw new Exception("Conéctate al Wi‑Fi de casa");
        return lan(cmd, args, id).json;
    }

    private Result lan(String cmd, JSONObject args, String id) throws Exception {
        String addr = lanOrDefault();
        byte[] body = args.toString().getBytes("UTF-8");
        // 4.13: orden y respuesta cifradas. 5.1: con protocolo 13 todo va en sobre, también rotate_key (así su respuesta
        // no se puede falsificar). twitch_session sigue afuera: ya viaja cifrada con su propia clave y en sobre podía pasar
        // el límite de 8 KB que acepta la tele; su respuesta solo dice «ok» y un texto.
        final boolean seal = sealOk() && !cmd.equals("twitch_session");
        if (seal) body = Sobre.seal(pref("key"), "lan-orden|" + id + "|" + cmd, body).getBytes("UTF-8");
        long ts = System.currentTimeMillis() / 1000;
        ByteArrayOutputStream signed = new ByteArrayOutputStream();
        signed.write((id + "\n" + ts + "\n" + cmd + "\n").getBytes("UTF-8"));
        signed.write(body);
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network net = cm.getActiveNetwork();
        URL url = new URL("http://" + addr + "/api/" + cmd);
        HttpURLConnection c = (HttpURLConnection) (net != null ? net.openConnection(url) : url.openConnection());
        c.setConnectTimeout(4000);
        c.setReadTimeout(binary(cmd, args) ? 30000 : 20000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("X-Tele-Id", id);
        c.setRequestProperty("X-Tele-Ts", String.valueOf(ts));
        c.setRequestProperty("X-Tele-Sig", hmac(signed.toByteArray()));
        if (seal) c.setRequestProperty("X-Tele-Enc", "g1");
        try (OutputStream o = c.getOutputStream()) { o.write(body); }
        int code = c.getResponseCode();
        InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
        byte[] data = readAll(in);
        c.disconnect();
        if (code >= 400) {
            String msg = "Error " + code;
            try { msg = new JSONObject(new String(data, "UTF-8")).optString("error", msg); } catch (Exception ignored) { }
            throw new Exception(msg);
        }
        // 5.1: con sobre, una respuesta sin cifrar (o alterada) no abre: se rechaza y queda anotado
        if (seal) {
            try { data = Sobre.openBytes(pref("key"), "lan|" + id + "|" + cmd, data); }
            catch (Exception e) {
                Bitacora.w(TAG, "respuesta por Wi‑Fi sin cifrar o alterada (" + cmd + "): rechazada");
                throw new Exception("La tele respondió sin cifrar: no usé esa respuesta");
            }
        }
        if (binary(cmd, args)) return new Result("wifi", null, data);
        JSONObject j = new JSONObject(new String(data, "UTF-8"));
        rememberLan(j, seal);
        if (seal && cmd.equals("state")) registrarEnCasa(j);
        return new Result("wifi", j, null);
    }

    /** 4.13: ¿la tele elegida entiende el sobre cifrado? (protocolo 13, Hija 2.26) */
    private boolean sealOk() { return prefs.getInt(sk("proto"), 0) >= SEAL_PROTO; }

    static final int SEAL_PROTO = 13;

    /** 5.13: protocolo conocido de una tele (0 = todavía no se sabe). */
    int protoOf(String slot) throws Exception { return on(slot, () -> prefs.getInt(sk("proto"), 0)); }

    /**
     * 5.1: anota el protocolo de la tele elegida. Con una tele todavía desconocida (primer contacto, sin sobre) la
     * respuesta no viene autenticada: ahí solo puede SUBIR el número, nunca bajarlo. Así nadie en la red puede hacer
     * creer que una tele con protocolo 13 es vieja para que las órdenes vuelvan a ir sin cifrar.
     * trusted = vino en sobre cifrado, firmada (aviso) o de la vinculación con código.
     */
    void noteProto(int pr, boolean trusted) {
        if (pr <= 0) return;
        int cur = prefs.getInt(sk("proto"), 0);
        if (pr == cur || (!trusted && pr < cur)) return;
        prefs.edit().putInt(sk("proto"), pr).apply();
    }

    private void rememberLan(JSONObject j, boolean trusted) {
        noteProto(j.optInt("proto", 0), trusted);
        String lan = j.optString("lan", "");
        if (lan.matches("\\d+\\.\\d+\\.\\d+\\.\\d+:\\d+") && !lan.equals(lanAddress())) {
            Bitacora.i(TAG, deviceName(activeSlot()) + " cambió de dirección: " + lan);
            prefs.edit().putString(sk("lan"), lan).apply();
            lanDown.remove(activeSlot());
        }
    }

    // ── instalar una APK en la tele ─────────────────────────────────────────
    interface Progress { void on(int percent); }

    /** Por Casa la APK va en trozos (5.15). */
    static final long CASA_MAX = 60L << 20;
    /** Telegram solo deja que un bot baje archivos de hasta 20 MB. */
    static final long TELEGRAM_MAX = 20L << 20;

    /**
     * Manda la APK: por Wi-Fi va directa (firmada igual que las órdenes, la firma cubre el archivo entero);
     * por Telegram va como archivo adjunto a una orden firmada que incluye su SHA-256 y su tamaño.
     */
    Result install(java.io.File apk, Progress progress) throws Exception {
        if (pinned.get() == null) return on(activeSlot(), () -> install(apk, progress));
        if (!configured()) throw new Exception("Falta configurar la app");
        if (onWifi() && lanReachable()) {
            Result r = lanInstall(apk, progress);
            lastRoute = "wifi";
            return r;
        }
        if (casaReady() && apk.length() <= CASA_MAX) {
            try { Result r = casaInstall(apk, progress); lastRoute = "casa"; return r; }
            catch (NoLlego e) { if (!telegramReady() || apk.length() > TELEGRAM_MAX) throw new Exception(e.getMessage()); }
        }
        if (!telegramReady() && !casaReady()) throw new Exception("La tele no responde por Wi‑Fi");
        if (apk.length() > TELEGRAM_MAX)
            throw new Exception("Fuera de casa se pueden mandar APK de hasta " + (casaReady() ? 60 : 20) + " MB (esta pesa " + (apk.length() >> 20) + " MB). Conéctate al Wi‑Fi de casa.");
        Result r = telegramInstall(apk, progress);
        lastRoute = "telegram";
        return r;
    }

    /** ¿La tele contesta por Wi-Fi? (antes de subir nada, para no mandar la APK dos veces) */
    private boolean lanReachable() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network net = cm.getActiveNetwork();
            URL url = new URL("http://" + lanOrDefault() + "/health");
            HttpURLConnection c = (HttpURLConnection) (net != null ? net.openConnection(url) : url.openConnection());
            c.setConnectTimeout(3000);
            c.setReadTimeout(4000);
            boolean ok = c.getResponseCode() == 200;
            c.disconnect();
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    private static void copy(InputStream in, OutputStream out, long total, Progress p) throws Exception {
        byte[] buf = new byte[65536];
        long sent = 0;
        int n, last = -1;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            sent += n;
            int pct = (int) (sent * 100 / Math.max(1, total));
            if (pct != last && p != null) { last = pct; p.on(pct); }
        }
    }

    private Result lanInstall(java.io.File apk, Progress progress) throws Exception {
        String id = newId();
        long ts = System.currentTimeMillis() / 1000;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(pref("key").getBytes("UTF-8"), "HmacSHA256"));
        mac.update((id + "\n" + ts + "\ninstall\n").getBytes("UTF-8"));
        try (InputStream in = new java.io.FileInputStream(apk)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) mac.update(buf, 0, n);
        }
        StringBuilder sig = new StringBuilder();
        for (byte b : mac.doFinal()) sig.append(String.format("%02x", b & 0xff));
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network net = cm.getActiveNetwork();
        URL url = new URL("http://" + lanOrDefault() + "/api/install");
        HttpURLConnection c = (HttpURLConnection) (net != null ? net.openConnection(url) : url.openConnection());
        c.setConnectTimeout(4000);
        c.setReadTimeout(330_000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(apk.length());
        c.setRequestProperty("Content-Type", "application/vnd.android.package-archive");
        c.setRequestProperty("X-Tele-Id", id);
        c.setRequestProperty("X-Tele-Ts", String.valueOf(ts));
        c.setRequestProperty("X-Tele-Sig", sig.toString());
        try (OutputStream o = c.getOutputStream(); InputStream in = new java.io.FileInputStream(apk)) { copy(in, o, apk.length(), progress); }
        int code = c.getResponseCode();
        byte[] data = readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
        c.disconnect();
        if (code >= 400) {
            String msg = "Error " + code;
            try { msg = new JSONObject(new String(data, "UTF-8")).optString("error", msg); } catch (Exception ignored) { }
            throw new Exception(msg);
        }
        return new Result("wifi", new JSONObject(new String(data, "UTF-8")), null);
    }

    private Result telegramInstall(java.io.File apk, Progress progress) throws Exception {
        startPolling();
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(apk)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sha = new StringBuilder();
        for (byte b : md.digest()) sha.append(String.format("%02x", b & 0xff));
        String id = newId();
        JSONObject inner = new JSONObject().put("id", id).put("cmd", "install")
                .put("a", new JSONObject().put("size", apk.length()).put("sha256", sha.toString()))
                .put("ts", System.currentTimeMillis() / 1000.0);
        addTo(inner);
        // 5.1: con protocolo 13 la orden va en sobre (como las demás) y la respuesta tiene que volver cifrada
        final boolean seal = sealOk();
        String caption = envelope(inner, seal).toString();
        Pending p = new Pending(seal ? pref("key") : null, false);
        synchronized (pending) { pending.put(id, p); }
        try {
            String boundary = "mochi" + newId() + newId();
            ByteArrayOutputStream head = new ByteArrayOutputStream();
            String[][] fields = {{"chat_id", String.valueOf(channel())}, {"caption", caption}, {"disable_notification", "true"}};
            for (String[] f : fields)
                head.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + f[0] + "\"\r\n\r\n" + f[1] + "\r\n").getBytes("UTF-8"));
            head.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"document\"; filename=\"app.apk\"\r\n"
                    + "Content-Type: application/vnd.android.package-archive\r\n\r\n").getBytes("UTF-8"));
            byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes("UTF-8");
            HttpURLConnection c = (HttpURLConnection) new URL("https://api.telegram.org/bot" + pref("token") + "/sendDocument").openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(120_000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(head.size() + apk.length() + tail.length);
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            try (OutputStream o = c.getOutputStream(); InputStream in = new java.io.FileInputStream(apk)) {
                o.write(head.toByteArray());
                copy(in, o, apk.length(), progress);
                o.write(tail);
            }
            int code = c.getResponseCode();
            byte[] data = readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
            c.disconnect();
            JSONObject j = new JSONObject(new String(data, "UTF-8"));
            if (!j.optBoolean("ok")) throw new Exception("Telegram: " + j.optString("description", "error " + code));
            if (!p.done.await(360, TimeUnit.SECONDS)) throw new Exception("La tele no respondió por Telegram");
        } finally {
            synchronized (pending) { pending.remove(id); }
        }
        if (!p.reply.optBoolean("ok")) throw new Exception(p.reply.optString("e", "La tele dio un error"));
        return new Result("telegram", unzip(p.reply.getString("z")), null);
    }

    /**
     * Sobre de una orden por Telegram. Con sello (proto 13): {"o": sobre, "s": hmac(sobre), "to"}; si no, el de
     * siempre {"m": json, "s": hmac(json)}. Mismo formato que ya usaba telegram() (protocolo sin cambios).
     */
    private JSONObject envelope(JSONObject inner, boolean seal) throws Exception {
        String innerText = inner.toString();
        JSONObject env = new JSONObject();
        if (seal) {
            // 4.13: orden cifrada; afuera solo la firma y a qué tele va
            String to = inner.optString("to");
            String sealed = Sobre.seal(pref("key"), "orden|" + to, innerText.getBytes("UTF-8"));
            env.put("o", sealed);
            env.put("s", hmac(sealed.getBytes("UTF-8")));
            if (!to.isEmpty()) env.put("to", to);
        } else {
            env.put("m", innerText);
            env.put("s", hmac(innerText.getBytes("UTF-8")));
        }
        return env;
    }

    /** 4.13: respuesta cifrada {"re","ok","x"} → la misma forma de siempre ({"ok","z"} o {"ok":false,"e"}). */
    private static JSONObject openReply(JSONObject reply, String id, String key) throws Exception {
        byte[] raw = Sobre.open(key, "re|" + id, reply.getString("x"));
        JSONObject out = new JSONObject().put("re", id).put("ok", reply.optBoolean("ok"));
        if (reply.optBoolean("ok")) out.put("z", Base64.encodeToString(raw, Base64.NO_WRAP));
        else out.put("e", unzip(Base64.encodeToString(raw, Base64.NO_WRAP)).optString("e", "La tele dio un error"));
        return out;
    }

    /** 5.1: tope de lo que puede ocupar una respuesta descomprimida (una respuesta normal pesa unos pocos KB). */
    static final int UNZIP_MAX = 8 << 20;

    private static JSONObject unzip(String b64) throws Exception {
        return new JSONObject(new String(inflate(Base64.decode(b64, Base64.DEFAULT)), "UTF-8"));
    }

    /** zlib → bytes, con tope de [UNZIP_MAX]: un archivo «bomba» da error en vez de llenar la memoria. */
    private static byte[] inflate(byte[] z) throws Exception {
        Inflater inf = new Inflater();
        try {
            inf.setInput(z);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                if (out.size() + n > UNZIP_MAX) throw new Exception("Respuesta de la tele demasiado grande");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            inf.end();
        }
    }

    // ── lista compartida entre teles ─────────────────────────────────────────
    /**
     * Fija en el canal del buzón un mensaje con la lista compartida, firmado con la clave de CADA tele de ese canal:
     * {"lista": payload, "s": {id de la tele: hmac(su clave, payload)}}. Cada Hija lo verifica con su propia clave y
     * copia la lista si es más nueva (así se pone al día aunque estuviera apagada). Reemplaza el fijado anterior.
     */
    // 4.12: candado propio. Antes era «synchronized» sobre Transport: si Telegram pedía esperar (hasta 15 s) mientras se
    // fijaba la lista, la pantalla quedaba trabada esperando el mismo candado y Android cerraba la app («no responde»).
    private final Object listLock = new Object();

    void pinLists(String payload) throws Exception {
        prefs.edit().putString("casa_lista", payload).apply();
        listaPendiente();
        synchronized (listLock) { pinLists0(payload); }
    }

    /** 5.15: la lista por Casa, un sobre para cada tele (el conector guarda el último y se lo da a la que estaba apagada). */
    void listaPendiente() {
        String payload = prefs.getString("casa_lista", "");
        if (payload.isEmpty() || !casa.conectada()) return;   // al conectar se intenta de nuevo
        for (Dev d : devices()) try {
            boolean salio = on(d.slot, () -> {
                String key = pref("key");
                if (!casaReady() || key.length() < 32) return true;
                String texto = new JSONObject().put("lista", payload).put("s", new JSONObject().put(d.hid, hmacWith(key, payload.getBytes("UTF-8")))).toString();
                return casa.mandar(new JSONObject().put("t", "lista").put("to", d.hid).put("m", Sobre.seal(key, "lista|" + d.hid, texto.getBytes("UTF-8"))));
            });
            if (!salio) return;
        } catch (Exception e) { Bitacora.w("CASA", "lista: " + e.getClass().getSimpleName()); }
        if (payload.equals(prefs.getString("casa_lista", ""))) prefs.edit().remove("casa_lista").apply();
    }

    private void pinLists0(String payload) throws Exception {
        java.util.Map<Long, JSONObject> sigs = new java.util.HashMap<>();
        java.util.Map<Long, String> slotFor = new java.util.HashMap<>();
        for (Dev d : devices()) {
            if (d.hid == null || d.hid.isEmpty()) continue;
            long ch = on(d.slot, this::channel);
            String key = on(d.slot, () -> pref("key"));
            if (ch == 0 || key.length() < 32 || on(d.slot, () -> pref("token")).length() < 20) continue;
            if (!sigs.containsKey(ch)) sigs.put(ch, new JSONObject());
            sigs.get(ch).put(d.hid, hmacWith(key, payload.getBytes("UTF-8")));
            if (!slotFor.containsKey(ch)) slotFor.put(ch, d.slot);
        }
        for (java.util.Map.Entry<Long, JSONObject> e : sigs.entrySet()) {
            final long ch = e.getKey();
            final String text = new JSONObject().put("lista", payload).put("s", e.getValue()).toString();
            on(slotFor.get(ch), () -> {
                JSONObject r = api("sendMessage", "chat_id=" + ch + "&disable_notification=true&text=" + enc(text), 15000);
                long mid = r.getJSONObject("result").getLong("message_id");
                api("pinChatMessage", "chat_id=" + ch + "&message_id=" + mid + "&disable_notification=true", 15000);
                long old = prefs.getLong("lista_msg_" + ch, 0);
                if (old > 0 && old != mid) try { api("deleteMessage", "chat_id=" + ch + "&message_id=" + old, 15000); } catch (Exception ignored) { }
                prefs.edit().putLong("lista_msg_" + ch, mid).apply();
                return null;
            });
        }
    }

    // ── Casa (Cloudflare, protocolo 24) ──────────────────────────────────────
    /** La orden seguro no le llegó a la tele: se puede probar por otro camino. */
    private static final class NoLlego extends Exception { NoLlego(String m) { super(m); } }

    /** Las teles que el conector tiene que dejar entrar: id y llave pública de cada una. */
    JSONArray telesDeCasa() {
        JSONArray a = new JSONArray();
        for (Dev d : devices()) try {
            on(d.slot, () -> casaReady() ? a.put(new JSONObject().put("id", d.hid).put("pub", pref("casa_pub"))) : null);
        } catch (Exception ignored) { }
        return a;
    }

    private Result porCasa(String cmd, JSONObject args, byte[] trozo, int seg) throws Exception {
        if (!casa.esperar(8000)) throw new NoLlego(casa.error().isEmpty() ? "Sin conexión con la tele" : casa.error());
        String id = newId(), key = pref("key");
        JSONObject inner = new JSONObject().put("id", id).put("cmd", cmd).put("a", args).put("ts", System.currentTimeMillis() / 1000.0);
        addTo(inner);
        JSONObject m = new JSONObject().put("t", "orden").put("to", hid()).put("id", id).put("m", envelope(inner, true).toString());
        if (trozo != null) m.put("b", Base64.encodeToString(Sobre.sealBytes(key, "trozo|" + id, trozo), Base64.NO_WRAP));
        Pending p = new Pending(key, binary(cmd, args));
        synchronized (pending) { pending.put(id, p); }
        try {
            if (!casa.mandar(m)) throw new NoLlego("Sin conexión con la tele");
            if (!p.done.await(seg, TimeUnit.SECONDS)) throw new Exception("La tele no respondió");
        } finally {
            synchronized (pending) { pending.remove(id); }
        }
        if (p.ausente) throw new NoLlego(deviceName(activeSlot()) + " está apagada o sin internet");
        if (!p.reply.optBoolean("ok")) throw new Exception(p.reply.optString("e", "La tele dio un error"));
        if (binary(cmd, args)) return new Result("casa", null, p.file);
        JSONObject j = unzip(p.reply.getString("z"));
        rememberLan(j, true);
        return new Result("casa", j, null);
    }

    /** La APK en trozos cifrados; con el último, la tele compara el SHA‑256 de la orden firmada e instala. */
    private Result casaInstall(java.io.File apk, Progress progress) throws Exception {
        String tr = newId(), sha = ApkTools.INSTANCE.sha256(apk);
        long size = apk.length(), sent = 0;
        byte[] buf = new byte[512 * 1024];
        try (InputStream in = new java.io.FileInputStream(apk)) {
            for (int i = 0; ; i++) {
                int n = 0, r;
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
                if (n == 0) throw new Exception("La APK cambió mientras se mandaba");
                boolean ultimo = sent + n >= size;
                JSONObject a = new JSONObject().put("tr", tr).put("i", i);
                if (i == 0) a.put("size", size).put("sha256", sha);
                Result res;
                try { res = porCasa("apk", a, java.util.Arrays.copyOf(buf, n), ultimo ? 360 : 60); }
                catch (NoLlego e) { if (i == 0) throw e; throw new Exception("Se cortó la conexión con la tele. Prueba de nuevo"); }
                sent += n;
                if (progress != null) progress.on((int) (sent * 100 / size));
                if (ultimo) return res;
            }
        }
    }

    void resCasa(JSONObject j) {
        try { respuesta(j.optString("m"), true, () -> j.has("b") ? Base64.decode(j.getString("b"), Base64.DEFAULT) : null); }
        catch (Exception e) { Bitacora.w("CASA", "respuesta: " + e.getClass().getSimpleName()); }
    }

    void noCasa(String id) {
        Pending p;
        synchronized (pending) { p = pending.get(id); }
        if (p == null) return;
        p.ausente = true;
        p.done.countDown();
    }

    private final java.util.concurrent.ExecutorService avisos = java.util.concurrent.Executors.newSingleThreadExecutor();
    void avisoCasa(String texto) { avisos.execute(() -> handleEvent(texto)); }

    private final Map<String, Long> registroAt = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Al ver una tele por el Wi‑Fi de casa (con su respuesta cifrada): si todavía no usa Casa, se registra en el conector y se le
     * dice a cuál conectarse. Así las teles ya vinculadas pasan solas, sin volver a vincular.
     */
    private void registrarEnCasa(JSONObject st) {
        final String host = PuenteMama.conector(ctx), slot = activeSlot();
        JSONObject c = st.optJSONObject("casa"), dev = st.optJSONObject("device");
        if (host.isEmpty() || c == null || dev == null || dev.optString("id").isEmpty()) return;
        if (casaReady() && dev.optString("id").equals(hid()) && host.equals(c.optString("host")) && !"sin registrar".equals(c.optString("error"))) return;
        Long antes = registroAt.get(slot);
        if (antes != null && System.currentTimeMillis() - antes < 60_000) return;
        registroAt.put(slot, System.currentTimeMillis());
        noteDevice(slot, dev.optString("id"), dev.optString("name"));
        new Thread(() -> {
            try {
                on(slot, () -> {
                    String pub = lanOnly("puente_pub", new JSONObject()).optString("pub");
                    if (!pub.matches("[A-Za-z0-9_-]{100,200}")) throw new Exception("la tele no dio su llave");
                    setPref("casa_pub", pub);
                    setPref("casa_host", host);
                    if (!casa.esperar(12_000)) throw new Exception(casa.error().isEmpty() ? "sin conexión con el conector" : casa.error());
                    casa.avisarTeles();
                    Thread.sleep(1500);   // que el conector ya la conozca cuando la tele toque la puerta
                    lanOnly("casa", new JSONObject().put("host", host));
                    Bitacora.i("CASA", deviceName(slot) + " ya se puede manejar desde fuera de casa");
                    return null;
                });
            } catch (Exception e) { Bitacora.w("CASA", "No pude registrar " + deviceName(slot) + ": " + e.getMessage()); }
        }, "casa-registrar").start();
    }

    // ── Telegram ────────────────────────────────────────────────────────────
    /** 5.4: un canal cualquiera de las teles (todas usan el canal privado del buzón). */
    long anyChannel() {
        long c = channel();
        if (c != 0) return c;
        for (Dev d : devices()) try { long x = on(d.slot, this::channel); if (x != 0) return x; } catch (Exception ignored) { }
        return 0;
    }

    /**
     * 5.4: prueba un bot ANTES de guardarlo: el token tiene que valer y el bot tiene que ser administrador del canal.
     * Devuelve «@nombre · canal «título»». El token nunca se escribe en el registro.
     */
    String checkBot(String token, long channel) throws Exception {
        if (!token.matches("\\d{5,15}:[A-Za-z0-9_-]{30,60}")) throw new Exception("Ese token no parece de un bot (es como 123456:ABC…, de @BotFather)");
        if (channel >= 0) throw new Exception("El canal privado es un número negativo, como -100…");
        JSONObject me = apiWith(token, "getMe", "").getJSONObject("result");
        long id = me.getLong("id");
        JSONObject chat;
        try { chat = apiWith(token, "getChat", "chat_id=" + channel).getJSONObject("result"); }
        catch (Exception e) { throw new Exception("El bot @" + me.optString("username") + " no ve el canal: agrégalo como administrador del canal privado"); }
        for (Dev d : devices()) {
            // Ningún bot de tele (se compara el id del bot, así sirve aunque el token se haya renovado)
            String tb;
            try { tb = new JSONObject(on(d.slot, () -> pref("tele_bundle")).isEmpty() ? "{}" : on(d.slot, () -> pref("tele_bundle"))).optString("telegram_token"); }
            catch (Exception e) { tb = ""; }
            if (!tb.isEmpty() && tb.substring(0, Math.max(0, tb.indexOf(':'))).equals(String.valueOf(id)))
                throw new Exception("Ese es el bot de la tele «" + d.name + "»: Mochi TV necesita su propio bot");
        }
        java.util.LinkedHashSet<Long> chans = new java.util.LinkedHashSet<>();
        chans.add(channel);
        for (Dev d : devices()) try { long x = on(d.slot, this::channel); if (x != 0) chans.add(x); } catch (Exception ignored) { }
        for (long ch : chans) {
            String st;
            try { st = apiWith(token, "getChatMember", "chat_id=" + ch + "&user_id=" + id).getJSONObject("result").optString("status"); }
            catch (Exception e) { st = ""; }
            if (!st.equals("administrator") && !st.equals("creator"))
                throw new Exception("El bot @" + me.optString("username") + (ch == channel ? "" : " (canal de otra tele, " + ch + ")") + " no es administrador del canal");
        }
        return "@" + me.optString("username") + " · canal «" + chat.optString("title") + "»";
    }

    private JSONObject apiWith(String token, String method, String params) throws Exception {
        try { return apiWithRaw(token, method, params); }
        catch (java.io.IOException e) { throw new Exception("Sin conexión con Telegram (" + e.getClass().getSimpleName() + ")"); }
    }

    private JSONObject apiWithRaw(String token, String method, String params) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.telegram.org/bot" + token + "/" + method).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream o = c.getOutputStream()) { o.write(params.getBytes("UTF-8")); }
        int code = c.getResponseCode();
        byte[] data = readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
        c.disconnect();
        JSONObject j;
        try { j = new JSONObject(new String(data, "UTF-8")); } catch (Exception e) { j = new JSONObject().put("ok", false).put("description", "error " + code); }
        if (code == 401 || code == 404) throw new Exception("Telegram no reconoce ese token");
        if (!j.optBoolean("ok")) throw new Exception("Telegram: " + j.optString("description", "error " + code));
        return j;
    }

    private JSONObject api(String method, String params, int timeoutMs) throws Exception {
        for (int attempt = 0; ; attempt++) {
            HttpURLConnection c = (HttpURLConnection) new URL("https://api.telegram.org/bot" + pref("token") + "/" + method).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(timeoutMs);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (OutputStream o = c.getOutputStream()) { o.write(params.getBytes("UTF-8")); }
            int code = c.getResponseCode();
            byte[] data = readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
            c.disconnect();
            JSONObject j;
            try { j = new JSONObject(new String(data, "UTF-8")); }
            catch (Exception e) { j = new JSONObject().put("ok", false).put("error_code", code).put("description", code == 502 ? "Bad Gateway" : "error " + code); }
            if (j.optBoolean("ok")) return j;
            // «Too Many Requests»: se espera lo que pide Telegram (máx. 15 s) y se prueba una vez más; «Bad Gateway»: 2 s.
            int err = j.optInt("error_code", code);
            if (attempt == 0 && !method.equals("getUpdates") && (err == 429 || err == 502)) {
                JSONObject par = j.optJSONObject("parameters");
                long wait = err == 429 ? Math.min(15, par == null ? 3 : par.optLong("retry_after", 3)) * 1000L + 300 : 2000;
                Bitacora.i(TAG, "Telegram pide esperar " + wait / 1000 + " s (" + j.optString("description") + ")");
                Thread.sleep(wait);
                continue;
            }
            throw new Exception("Telegram: " + j.optString("description", "error " + code));
        }
    }

    /**
     * 4.12: toda orden por Telegram dice a qué tele va (proto 8, «to» = id de la tele). Las teles comparten el canal:
     * sin esto la otra Hija también la leía y anotaba «firma inválida» (no podía hacer nada, pero llenaba el registro).
     */
    private void addTo(JSONObject inner) throws Exception {
        JSONObject d = devJson(activeSlot());
        String hid = d == null ? "" : d.optString("hid");
        if (!hid.isEmpty()) inner.put("to", hid);
    }

    private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

    private Result telegram(String cmd, JSONObject args) throws Exception {
        startPolling();
        String id = newId();
        JSONObject inner = new JSONObject();
        inner.put("id", id);
        inner.put("cmd", cmd);
        inner.put("a", args);
        inner.put("ts", System.currentTimeMillis() / 1000.0);
        addTo(inner);
        final boolean seal = sealOk();
        JSONObject env = envelope(inner, seal);
        // 5.1: con sobre, handlePost solo acepta la respuesta cifrada (y ya la deja abierta en p.reply / p.file)
        Pending p = new Pending(seal ? pref("key") : null, binary(cmd, args));
        synchronized (pending) { pending.put(id, p); }
        try {
            api("sendMessage", "chat_id=" + channel() + "&disable_notification=true&text=" + enc(env.toString()), 15000);
            if (!p.done.await(binary(cmd, args) ? 45 : 25, TimeUnit.SECONDS)) {
                throw new Exception("La tele no respondió por Telegram");
            }
        } finally {
            synchronized (pending) { pending.remove(id); }
        }
        JSONObject rep = p.reply;
        if (!rep.optBoolean("ok")) throw new Exception(rep.optString("e", "La tele dio un error"));
        if (binary(cmd, args)) return new Result("telegram", null, p.file);
        JSONObject j = unzip(rep.getString("z"));
        rememberLan(j, seal);
        return new Result("telegram", j, null);
    }

    synchronized void startPolling() {
        if (polling) return;
        polling = true;
        poller = new Thread(this::pollLoop, "tg-poll");
        poller.setDaemon(true);
        poller.start();
    }

    synchronized void stopPolling() {
        polling = false;
        if (poller != null) poller.interrupt();
        poller = null;
    }

    private void pollLoop() {
        long offset = prefs.getLong("offset", -1);
        while (polling) {
            if (!telegramReady()) { try { Thread.sleep(30_000); } catch (InterruptedException ie) { break; } continue; }   // sin bot: solo Wi‑Fi
            try {
                if (offset < 0) {   // primera vez: saltar lo viejo
                    JSONArray r = api("getUpdates", "offset=-1&timeout=0", 15000).getJSONArray("result");
                    offset = r.length() > 0 ? r.getJSONObject(r.length() - 1).getLong("update_id") + 1 : 0;
                }
                JSONArray r = api("getUpdates", "timeout=20&offset=" + offset + "&allowed_updates=" + enc("[\"channel_post\"]"), 30000).getJSONArray("result");
                for (int i = 0; i < r.length(); i++) {
                    JSONObject u = r.getJSONObject(i);
                    offset = u.getLong("update_id") + 1;
                    JSONObject post = u.optJSONObject("channel_post");
                    if (post != null) handlePost(post);
                }
                prefs.edit().putLong("offset", offset).apply();
            } catch (Exception e) {
                if (!polling) break;
                Bitacora.w(TAG, "poll: " + e);
                try { Thread.sleep(3000); } catch (InterruptedException ie) { break; }
            }
        }
    }

    private void handlePost(JSONObject post) {
        // Solo vale lo que llega del canal privado: cualquiera puede agregar el bot a otro canal y escribirle.
        JSONObject chat = post.optJSONObject("chat");
        if (chat == null || !allChannels().contains(chat.optLong("id"))) { Bitacora.w(TAG, "mensaje de otro canal, ignorado"); return; }
        String text = post.optString("text", post.optString("caption", ""));
        if (text.startsWith("{\"e\"") || text.startsWith("{\"v\"")) { handleEvent(text); return; }
        if (!text.startsWith("{\"re\"")) return;
        respuesta(text, false, () -> {
            JSONObject doc = post.optJSONObject("document");
            return doc != null ? download(doc.getString("file_id")) : null;
        });
    }

    /** Una respuesta de la tele, por Casa o por Telegram. Las dos pasan por la misma revisión. */
    private void respuesta(String text, boolean porCasa, java.util.concurrent.Callable<byte[]> archivo) {
        try {
            JSONObject reply = new JSONObject(text);
            String id = reply.optString("re");
            Pending p;
            synchronized (pending) { p = pending.get(id); }
            if (p == null || p.done.getCount() == 0) return;
            byte[] file = archivo.call();
            if (p.sealKey != null) {
                // 5.1: la orden fue cifrada, así que la tele (proto 13) contesta cifrado. Lo que no venga en sobre, o no
                // abra con la clave de ESA tele, se descarta (no completa el pedido: la respuesta verdadera puede llegar igual).
                // El protocolo no tiene HMAC en las respuestas: lo que las autentica es el AES‑GCM del sobre ("re|id",
                // "archivo|id").
                if (reply.has("x")) {
                    reply = openReply(reply, id, p.sealKey);
                } else if (p.bin && reply.optBoolean("ok") && "g1".equals(reply.optString("f")) && file != null) {
                    file = Sobre.openBytes(p.sealKey, "archivo|" + id, file);
                } else if (!porCasa && !reply.optBoolean("ok") && PLAIN_TOO_BIG.equals(reply.optString("e"))) {
                    // la Hija manda este único error sin cifrar (la respuesta no cabía en un mensaje): se muestra un texto
                    // fijo, así un mensaje falso no puede poner nada propio en pantalla
                    reply = new JSONObject().put("re", id).put("ok", false).put("e", PLAIN_TOO_BIG);
                    file = null;
                } else {
                    Bitacora.w(TAG, "respuesta sin cifrar de una tele que cifra: ignorada");
                    return;
                }
            } else if (reply.has("x")) {
                Bitacora.w(TAG, "respuesta cifrada a una orden sin cifrar: ignorada");
                return;
            }
            p.file = file;
            p.reply = reply;
            p.done.countDown();
        } catch (Exception e) {
            Bitacora.w(TAG, "respuesta: " + e);
        }
    }

    /** Único error que la Hija manda sin sobre aunque la orden venga cifrada (Telegram.java, mensaje de más de 4000). */
    private static final String PLAIN_TOO_BIG = "Respuesta demasiado grande";

    /** Aviso de la tele: {"e": "<json>", "s": hmac}. Se verifica la firma y no se repite. */
    private void handleEvent(String text) {
        try {
            JSONObject env = new JSONObject(text);
            // 4.13: aviso cifrado {"v": sobre, "s": hmac(sobre), "from"} o el de antes {"e": json, "s": hmac(json)}
            final boolean sealed = env.has("v");
            String signedPart = sealed ? env.getString("v") : env.getString("e");
            String slot = null, slotKey = null;
            byte[] given = env.optString("s").getBytes("UTF-8");
            for (Map.Entry<String, String> k : allKeys().entrySet())   // 5.1: comparación en tiempo constante
                if (java.security.MessageDigest.isEqual(hmacWith(k.getValue(), signedPart.getBytes("UTF-8")).getBytes("UTF-8"), given)) { slot = k.getKey(); slotKey = k.getValue(); break; }
            if (slot == null) {
                // un aviso cifrado de una tele que no es de este teléfono (o de la otra con su clave) no es un error
                if (!sealed) Bitacora.w(TAG, "aviso con firma inválida");
                return;
            }
            String inner = sealed ? new String(Sobre.open(slotKey, "aviso|" + env.optString("from"), signedPart), "UTF-8") : signedPart;
            JSONObject ev = new JSONObject(inner);
            String id = ev.optString("id");
            long ts = ev.optLong("ts");
            if (System.currentTimeMillis() / 1000 - ts > 24 * 3600) return;
            if (!firstTime(id)) return;
            if (!"watching".equals(ev.optString("ev"))) Bitacora.i("AVISO", "de " + deviceName(slot) + ": " + ev.optString("ev"));
            // 4.12: el pulso (cada 10 min, firmado) trae la dirección Wi‑Fi de la tele; si el router le dio otra, se aprende sola
            final JSONObject pd = ev.optJSONObject("d");
            if ("pulse".equals(ev.optString("ev")) && pd != null && !pd.optString("lan").isEmpty())
                try { on(slot, () -> { rememberLan(pd, true); return null; }); } catch (Exception ignored) { }
            // 5.5: el pulso trae el estado del Puente directo; si al boleto le queda poco, se renueva
            if ("pulse".equals(ev.optString("ev")) && pd != null && pd.has("puente")) PuenteMama.alPulso(ctx, slot, pd.optJSONObject("puente"));
            EventListener l = events;
            JSONObject datos = ev.optJSONObject("d") == null ? new JSONObject() : ev.getJSONObject("d");
            if (ev.has("foto")) datos.put("foto", ev.optString("foto"));   // 5.15: lo que muestra la tele, en el aviso de directo
            if (l != null) l.onEvent(ev.optString("ev"), datos, ts, slot);
        } catch (Exception e) {
            Bitacora.w(TAG, "aviso: " + e);
        }
    }

    // ── avisos ya vistos (5.1: conjunto con tope en vez de buscar «|id|» dentro de un texto) ─────────────
    private static final int SEEN_MAX = 300;
    private final java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
    private boolean seenLoaded;

    /** true la primera vez que llega este id de aviso; se recuerdan los últimos [SEEN_MAX] (también entre reinicios). */
    private boolean firstTime(String id) {
        if (id == null || id.isEmpty()) return true;
        synchronized (seen) {
            if (!seenLoaded) {
                seenLoaded = true;
                // formato guardado de siempre: «|id|id|…» con el más nuevo primero
                String[] old = prefs.getString("seen_events", "").split("\\|");
                for (int i = old.length - 1; i >= 0; i--) if (!old[i].isEmpty()) seen.add(old[i]);
            }
            if (seen.contains(id)) return false;
            seen.add(id);
            java.util.Iterator<String> it = seen.iterator();
            while (seen.size() > SEEN_MAX && it.hasNext()) { it.next(); it.remove(); }
            StringBuilder sb = new StringBuilder("|");
            java.util.List<String> all = new java.util.ArrayList<>(seen);
            for (int i = all.size() - 1; i >= 0; i--) sb.append(all.get(i)).append('|');
            prefs.edit().putString("seen_events", sb.toString()).apply();
            return true;
        }
    }

    boolean polling() { return polling; }

    private byte[] download(String fileId) throws Exception {
        String path = api("getFile", "file_id=" + enc(fileId), 15000).getJSONObject("result").getString("file_path");
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.telegram.org/file/bot" + pref("token") + "/" + path).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        byte[] data = readAll(c.getInputStream());
        c.disconnect();
        return data;
    }

    static byte[] readAll(InputStream in) throws Exception {
        if (in == null) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    /** PNG de 1920×1080 → JPEG liviano para mostrar en la app. */
    static String toJpegDataUrl(byte[] png) {
        Bitmap bmp = BitmapFactory.decodeByteArray(png, 0, png.length);
        if (bmp == null) return null;
        int w = Math.min(1280, bmp.getWidth());
        Bitmap scaled = Bitmap.createScaledBitmap(bmp, w, Math.round(bmp.getHeight() * (w / (float) bmp.getWidth())), true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out);
        if (scaled != bmp) scaled.recycle();
        bmp.recycle();
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }
}
