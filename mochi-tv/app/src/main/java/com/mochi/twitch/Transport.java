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
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.Inflater;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Habla con la tele con el mismo protocolo firmado (HMAC-SHA256) y cifrado por dos caminos, en este orden: Wi‑Fi de casa
 * (HTTP directo, rápido) y Casa (Cloudflare, 5.15).
 */
public final class Transport {
    static final String TAG = "tele";
    private final Context ctx;
    private final SharedPreferences prefs;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Pending> pending = new HashMap<>();
    volatile String lastRoute = "";
    final Casa casa;

    static final class Pending {
        final CountDownLatch done = new CountDownLatch(1);
        /** 5.1: clave con la que la respuesta TIENE que venir en sobre cifrado. */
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
    interface EventListener {
        void onEvent(String type, JSONObject data, long ts, String slot);
        /** Ya llegó todo lo que esperaba en el conector. */
        default void alDia() { }
    }
    volatile EventListener events;

    /** Claves que se guardan cifradas (Vault): nunca en texto plano en el teléfono. */
    private static final java.util.Set<String> SECRET = new java.util.HashSet<>(java.util.Arrays.asList(
            "key", "twitch_secret", "tw_user_token", "tw_refresh", "tw_device_code", "gh_token", "tele_bundle", "adb_key"));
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
        sinTelegram();
    }

    /** 5.16: los bots ya no existen; su token, el canal y lo que había en la copia de claves de cada tele se borran una vez. */
    private void sinTelegram() {
        if (prefs.getBoolean("sin_telegram", false)) return;
        try {
            for (Dev d : devices()) on(d.slot, () -> {
                String b = pref("tele_bundle");
                if (!b.isEmpty() && !setPref("tele_bundle", sinBots(b))) throw new Exception("tele_bundle");
                return null;
            });
            SharedPreferences.Editor e = prefs.edit();
            for (String k : prefs.getAll().keySet())
                if (k.equals("token") || k.equals("offset") || k.equals("channel") || k.startsWith("channel@") || k.startsWith("lista_msg_")) e.remove(k);
            e.putBoolean("sin_telegram", true).apply();
        } catch (Exception e) { Bitacora.w(TAG, "borrar lo de los bots: " + e.getClass().getSimpleName()); }   // se intenta de nuevo al abrir
    }

    /** Copia de claves de una tele, sin lo que era de los bots (las copias viejas todavía lo traen). */
    static String sinBots(String bundle) {
        try {
            JSONObject o = new JSONObject(bundle);
            for (String k : new String[]{"telegram_token", "mailbox_channel", "owner_chat"}) o.remove(k);
            return o.toString();
        } catch (Exception e) { return bundle; }
    }

    /** Órdenes cuya respuesta es un archivo (captura, registro) y no un JSON. */
    private static boolean binary(String cmd, JSONObject args) { return cmd.equals("shot") || (cmd.equals("log") && args.has("hours")); }

    /** Con la clave del buzón y la dirección de la tele ya funciona en casa; Casa suma el camino desde fuera. */
    boolean configured() {
        return pref("key").length() >= 32 && (casaReady() || !lanAddress().isEmpty());
    }

    /** ¿La tele elegida se puede manejar por Casa? (quedó registrada en el conector que se usa ahora) */
    boolean casaReady() {
        String host = PuenteMama.conector(ctx);
        return !host.isEmpty() && !pref("casa_pub").isEmpty() && host.equals(pref("casa_host")) && !hid().isEmpty();
    }

    private String hid() { JSONObject d = devJson(activeSlot()); return d == null ? "" : d.optString("hid"); }

    String lanAddress() { return prefs.getString(sk("lan"), ""); }
    /** Sin dirección guardada no hay camino por Wi‑Fi (queda Casa). */
    private String lanOrDefault() {
        String a = lanAddress();
        return !a.isEmpty() ? a : "0.0.0.0:8767";
    }
    void setLan(String addr) { prefs.edit().putString(sk("lan"), addr).apply(); lanDown.remove(activeSlot()); }

    // ── varias teles (Mochi TV 4.5, protocolo 8) ────────────────────────────
    /**
     * Cada tele es un «lugar» (slot) con su propia clave del buzón, dirección en el Wi‑Fi y copia de claves.
     * La primera ("1") usa las claves de siempre (así una Mochi TV vieja queda igual); las demás, «clave@slot».
     * Lo de Twitch del celular es uno solo para todas.
     */
    static final String MAIN = "1";
    private static final java.util.Set<String> SCOPED = new java.util.HashSet<>(java.util.Arrays.asList(
            "key", "lan", "tele_bundle", "last_route", "proto", "casa_pub", "casa_host"));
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

    /** Orden solo por Wi‑Fi (nunca por Casa), por ejemplo para cambiar la clave. */
    JSONObject lanOnly(String cmd, JSONObject args) throws Exception {
        if (!onWifi()) throw new Exception("Conéctate al Wi‑Fi de casa");
        return lan(cmd, args).json;
    }

    void configureTwitch(String id, String secret) {
        if (id != null && secret != null) { setPref("twitch_id", id); setPref("twitch_secret", secret); }
    }

    /** Devuelve false si alguna clave no se pudo guardar cifrada. */
    boolean configure(String key, String lan) {
        if (key != null && !setPref("key", key)) return false;   // 5.4: si la clave no se pudo cifrar, no se cambia nada más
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
        // 5.16: el mismo id por los dos caminos. Si por Wi‑Fi la orden llegó y solo se perdió la respuesta, la tele la reconoce y no
        // la hace dos veces. Las que solo preguntan llevan uno nuevo, para que igual contesten.
        String id = newId();
        // Si el Wi‑Fi falló hace poco (p. ej. la Hija se estaba reiniciando), antes de irse a Casa se prueba
        // /health: si la tele ya contesta, la orden vuelve a ir por Wi‑Fi (más rápida).
        if (onWifi() && down != null && System.currentTimeMillis() <= down && lanReachable()) { lanDown.remove(activeSlot()); down = null; }
        if (onWifi() && (down == null || System.currentTimeMillis() > down)) {
            try {
                Result r = lan(cmd, args, id);
                lastRoute = "wifi";
                return r;
            } catch (java.io.IOException e) {
                Bitacora.w(TAG, "wifi no responde: " + e + " causa=" + e.getCause(), e);
                lanDown.put(activeSlot(), System.currentTimeMillis() + 20_000);
            } catch (Ajena e) {
                // la orden no se hizo (la firma no era para esa tele): se puede mandar por Casa, y su respuesta trae la dirección nueva
                Bitacora.w(TAG, deviceName(activeSlot()) + ": en " + lanAddress() + " contesta otra tele; voy por Casa");
                if (!casaReady()) throw e;
                try {
                    Result r = porCasa(cmd, args, null, binary(cmd, args) ? 45 : 25, SOLO_PREGUNTAN.contains(cmd) ? newId() : id);
                    lastRoute = "casa";
                    return r;
                } catch (NoLlego x) { throw e; }
            }
        }
        if (!casaReady()) throw new Exception(onWifi() ? "La tele no responde por Wi‑Fi" : "Abre Mochi TV una vez en casa, con la tele encendida, para poder usarla desde fuera");
        Result r = porCasa(cmd, args, null, binary(cmd, args) ? 45 : 25, SOLO_PREGUNTAN.contains(cmd) ? newId() : id);
        lastRoute = "casa";
        return r;
    }

    /** 5.17: en la dirección guardada contesta una tele que no reconoce la clave (tras reiniciar el router, las direcciones se reparten de nuevo). */
    private static final class Ajena extends Exception { Ajena() { super(SIN_RASTRO); } }
    private static final String SIN_RASTRO = "La tele no reconoció la orden. Si se reinició el router o la tele, espera unos minutos; si sigue igual, revisa la hora de la tele o vincúlala de nuevo";

    /** ¿La que contesta en la dirección guardada es la tele elegida? Se pregunta antes de subirle un archivo entero. */
    private boolean esElla() {
        try { lan("state", new JSONObject()); return true; }
        catch (Exception e) { return !(e instanceof Ajena); }
    }

    private static final java.util.Set<String> SOLO_PREGUNTAN = new java.util.HashSet<>(java.util.Arrays.asList("state", "shot", "log", "apps", "app_info", "cfg_export",
            "search", "pluto_find", "cec_info", "shizuku"));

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
        if (code == 401) throw new Ajena();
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
    /**
     * Manda la APK: por Wi-Fi va directa (firmada igual que las órdenes, la firma cubre el archivo entero);
     * por Casa va en trozos cifrados, con su SHA-256 y su tamaño en la orden firmada.
     */
    Result install(java.io.File apk, Progress progress) throws Exception {
        if (pinned.get() == null) return on(activeSlot(), () -> install(apk, progress));
        if (!configured()) throw new Exception("Falta configurar la app");
        if (onWifi() && lanReachable() && esElla()) {
            Result r = lanInstall(apk, progress);
            lastRoute = "wifi";
            return r;
        }
        if (!casaReady()) throw new Exception("La tele no responde por Wi‑Fi");
        if (apk.length() > CASA_MAX)
            throw new Exception("Fuera de casa se pueden mandar APK de hasta " + (CASA_MAX >> 20) + " MB (esta pesa " + (apk.length() >> 20) + " MB). Conéctate al Wi‑Fi de casa.");
        Result r = casaInstall(apk, progress);
        lastRoute = "casa";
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

    /** Sobre de una orden: {"o": sobre, "s": hmac(sobre), "to"}. Afuera solo la firma y a qué tele va. */
    private JSONObject envelope(JSONObject inner) throws Exception {
        String to = inner.optString("to");
        String sealed = Sobre.seal(pref("key"), "orden|" + to, inner.toString().getBytes("UTF-8"));
        return new JSONObject().put("o", sealed).put("s", hmac(sealed.getBytes("UTF-8"))).put("to", to);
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
    void pinLists(String payload) {
        prefs.edit().putString("casa_lista", payload).apply();
        listaPendiente();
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

    // ── Casa (Cloudflare, protocolo 24) ──────────────────────────────────────
    /** La orden seguro no le llegó a la tele: se puede decir sin dudas. */
    private static final class NoLlego extends Exception { NoLlego(String m) { super(m); } }

    /** Las teles que el conector tiene que dejar entrar: id y llave pública de cada una. */
    JSONArray telesDeCasa() {
        JSONArray a = new JSONArray();
        for (Dev d : devices()) try {
            on(d.slot, () -> casaReady() ? a.put(new JSONObject().put("id", d.hid).put("pub", pref("casa_pub"))) : null);
        } catch (Exception ignored) { }
        return a;
    }

    private Result porCasa(String cmd, JSONObject args, byte[] trozo, int seg, String id) throws Exception {
        casa.mantener((seg + 20) * 1000L);   // también con la app cerrada (botones de los avisos, Mochi Puente)
        if (!casa.esperar(8000)) throw new NoLlego(casa.error().isEmpty() ? "Sin conexión con la tele" : casa.error());
        String key = pref("key");
        JSONObject inner = new JSONObject().put("id", id).put("cmd", cmd).put("a", args).put("ts", System.currentTimeMillis() / 1000.0);
        inner.put("to", hid());
        JSONObject m = new JSONObject().put("t", "orden").put("to", hid()).put("id", id).put("m", envelope(inner).toString());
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
                try { res = porCasa("apk", a, java.util.Arrays.copyOf(buf, n), ultimo ? 360 : 60, newId()); }
                catch (NoLlego e) { if (i == 0) throw e; throw new Exception("Se cortó la conexión con la tele. Prueba de nuevo"); }
                sent += n;
                if (progress != null) progress.on((int) (sent * 100 / size));
                if (ultimo) return res;
            }
        }
    }

    void resCasa(JSONObject j) {
        try { respuesta(j.optString("m"), j.has("b") ? Base64.decode(j.getString("b"), Base64.DEFAULT) : null); }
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
    /** 5.17: el acuse va después de mostrarlo. Si Android cierra la app a medio camino, el conector lo manda de nuevo. */
    void avisoCasa(String texto, String n) { avisos.execute(() -> { handleEvent(texto); casa.acuse(n); }); }

    /** 5.17: el conector ya mandó todo lo que esperaba. Va en la misma fila: corre cuando el último aviso ya se mostró. */
    void finCasa(WsMin w) {
        avisos.execute(() -> {
            if (!casa.fin(w)) return;   // el de una conexión anterior no dice nada de esta
            EventListener l = events;
            if (l != null) try { l.alDia(); } catch (Exception e) { Bitacora.w("CASA", "al día: " + e.getClass().getSimpleName()); }
        });
    }

    /** Espera a que se muestren los avisos que ya llegaron. */
    boolean mostrados(long ms) {
        try { avisos.submit(() -> { }).get(Math.max(1, ms), TimeUnit.MILLISECONDS); return true; }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        catch (Exception e) { return false; }
    }

    /** ¿Hay alguna orden esperando respuesta? */
    boolean ocupada() { synchronized (pending) { return !pending.isEmpty(); } }

    private final Map<String, Long> registroAt = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Al conectarse con Casa en el Wi‑Fi: se le pregunta el estado a cada tele, no solo a la elegida, y la que todavía no usa Casa
     * se registra sola (registrarEnCasa). Sirve sobre todo tras reinstalar Mochi TV: el primer intento pudo fallar por la llave.
     */
    void registrarPendientes() {
        if (!onWifi()) return;
        registroAt.clear();
        Thread h = new Thread(() -> {
            for (Dev d : devices()) try { on(d.slot, () -> lanAddress().isEmpty() ? null : lanOnly("state", new JSONObject())); }
            catch (Exception e) { Bitacora.w("CASA", "sin estado de " + deviceName(d.slot) + ": " + e.getMessage()); }   // apagada o fuera de casa: se intentará en la próxima conexión o al elegirla
        }, "casa-pendientes");
        h.setDaemon(true);
        h.start();
    }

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
                    casa.mantener(30_000);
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

    // ── respuestas y avisos ─────────────────────────────────────────────────
    private void respuesta(String text, byte[] file) throws Exception {
        JSONObject reply = new JSONObject(text);
        String id = reply.optString("re");
        Pending p;
        synchronized (pending) { p = pending.get(id); }
        if (p == null || p.done.getCount() == 0) return;
        // 5.1: lo que no venga en sobre, o no abra con la clave de ESA tele, se descarta (no completa el pedido: la respuesta
        // verdadera puede llegar igual). Lo que las autentica es el AES‑GCM del sobre ("re|id", "archivo|id").
        if (reply.has("x")) { reply = openReply(reply, id, p.sealKey); file = null; }
        else if (p.bin && reply.optBoolean("ok") && "g1".equals(reply.optString("f")) && file != null) file = Sobre.openBytes(p.sealKey, "archivo|" + id, file);
        else { Bitacora.w(TAG, "respuesta sin cifrar: ignorada"); return; }
        p.file = file;
        p.reply = reply;
        p.done.countDown();
    }

    /** Aviso de la tele: {"v": sobre, "s": hmac(sobre), "from"}. Se verifica la firma y no se repite. */
    private void handleEvent(String text) {
        try {
            JSONObject env = new JSONObject(text);
            String signedPart = env.getString("v");
            String slot = null, slotKey = null;
            byte[] given = env.optString("s").getBytes("UTF-8");
            for (Map.Entry<String, String> k : allKeys().entrySet())   // 5.1: comparación en tiempo constante
                if (java.security.MessageDigest.isEqual(hmacWith(k.getValue(), signedPart.getBytes("UTF-8")).getBytes("UTF-8"), given)) { slot = k.getKey(); slotKey = k.getValue(); break; }
            if (slot == null) return;   // de una tele que ya no es de este teléfono
            String inner = new String(Sobre.open(slotKey, "aviso|" + env.optString("from"), signedPart), "UTF-8");
            JSONObject ev = new JSONObject(inner);
            String id = ev.optString("id");
            long ts = ev.optLong("ts");
            if (System.currentTimeMillis() / 1000 - ts > 24 * 3600) return;
            if (yaVisto(id)) return;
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
            anotarVisto(id);   // recién ahora: uno a medio mostrar tiene que poder repetirse
        } catch (Throwable e) {   // también falta de memoria con una foto: un aviso malo no puede botar la app cada vez que llega
            Bitacora.w(TAG, "aviso: " + e);
        }
    }

    // ── avisos ya vistos (5.1: conjunto con tope en vez de buscar «|id|» dentro de un texto) ─────────────
    private static final int SEEN_MAX = 300;
    private final java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
    private boolean seenLoaded;

    /** Los últimos [SEEN_MAX] avisos mostrados se recuerdan también entre reinicios. */
    private boolean yaVisto(String id) {
        synchronized (seen) {
            if (!seenLoaded) {
                seenLoaded = true;
                // formato guardado de siempre: «|id|id|…» con el más nuevo primero
                String[] old = prefs.getString("seen_events", "").split("\\|");
                for (int i = old.length - 1; i >= 0; i--) if (!old[i].isEmpty()) seen.add(old[i]);
            }
            return id != null && !id.isEmpty() && seen.contains(id);
        }
    }

    private void anotarVisto(String id) {
        if (id == null || id.isEmpty()) return;
        synchronized (seen) {
            seen.add(id);
            java.util.Iterator<String> it = seen.iterator();
            while (seen.size() > SEEN_MAX && it.hasNext()) { it.next(); it.remove(); }
            StringBuilder sb = new StringBuilder("|");
            java.util.List<String> all = new java.util.ArrayList<>(seen);
            for (int i = all.size() - 1; i >= 0; i--) sb.append(all.get(i)).append('|');
            prefs.edit().putString("seen_events", sb.toString()).commit();   // antes del acuse
        }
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
