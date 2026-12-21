package com.mochi.twitch.tele;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.util.Base64;

import org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant;
import org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups;
import org.bouncycastle.crypto.agreement.jpake.JPAKERound1Payload;
import org.bouncycastle.crypto.agreement.jpake.JPAKERound2Payload;
import org.bouncycastle.crypto.agreement.jpake.JPAKERound3Payload;
import org.bouncycastle.crypto.digests.SHA256Digest;
import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigInteger;
import java.net.InetAddress;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Vincular con Mochi TV usando un código de 6 dígitos que se ve en la pantalla de la tele.
 *
 * El código NO es la clave: es la contraseña de un J-PAKE (BouncyCastle). Quien escuche el Wi-Fi no puede
 * probar códigos sin conexión; cada intento real gasta uno de los 3 permitidos. Con la clave que sale del
 * J-PAKE se cifran las claves con AES-256-GCM. Solo por la red de casa, nunca por Telegram.
 *
 *  • modo «recibir»:  la tele no tiene claves → Mochi TV se las manda.
 *  • modo «entregar»: se pidió en la pantalla de la tele → la tele le pasa sus claves a un celular nuevo.
 *
 * Nunca se entra en este modo por una orden remota: solo sin claves o desde la pantalla de la tele.
 * El código y las claves no se escriben en el registro.
 */
final class Pairing {
    static final String SERVICE = "_mochihija._tcp";
    private static final long CODE_TTL = 5 * 60_000L;
    private static final long HANDSHAKE_TTL = 90_000L;
    private static final int MAX_FAILS = 3;
    /** Lo que se puede recibir o entregar: las claves de la tele (no hay otras). */
    static final String[] KEYS_TEXT = {"telegram_token", "mailbox_key", "twitch_client_id", "twitch_client_secret", "eventsub_refresh_token",
            "kick_client_id", "kick_client_secret"};
    static final String[] KEYS_NUM = {"mailbox_channel", "owner_chat"};

    private final Core core;
    private final SecureRandom rnd = new SecureRandom();

    // estado (todo bajo «this»)
    private String mode;            // null = apagado, "recibir" o "entregar"
    private String code;
    private long codeUntil;
    private int fails;
    private String sid;             // sesión del J-PAKE en curso
    private String peer;            // IP del celular de esa sesión
    private long sidUntil;
    private JPAKEParticipant jpake;
    private BigInteger keying;
    private boolean confirmed;
    private volatile String lastResult;
    private NsdManager.RegistrationListener nsdListener;

    Pairing(Core core) { this.core = core; }

    /** Nombre del aparato como lo muestra Android TV (Ajustes → Acerca de → Nombre), para que Mochi TV lo reconozca. */
    static String deviceName(Context ctx) {
        String n = null;
        try { n = android.provider.Settings.Global.getString(ctx.getContentResolver(), "device_name"); } catch (Exception ignored) { }
        if (n == null || n.trim().isEmpty()) n = android.os.Build.MODEL;
        n = n.replaceAll("[\\p{Cntrl}]", "").trim();
        return n.length() > 40 ? n.substring(0, 40) : n;
    }

    static boolean hasKeys(Store s) { return s.secret("mailbox_key").length() >= 32; }

    // ── encender / apagar ────────────────────────────────────────────────────
    /** Sin claves: siempre en modo «recibir» (se llama al arrancar y cuando se abre la pantalla). */
    synchronized void ensureIfNoKeys() {
        if (!hasKeys(core.store) && mode == null) start("recibir");
    }

    /** Desde la pantalla de la tele (botón «Vincular un celular»). */
    synchronized void startGive() {
        if (!hasKeys(core.store)) { start("recibir"); return; }
        start("entregar");
    }

    synchronized void cancel() {
        if (!hasKeys(core.store)) return;   // sin claves la tele se queda esperando
        stop("Vinculación cancelada");
    }

    private void start(String m) {
        mode = m;
        newCode();
        lastResult = null;
        advertise(true);
        Log.i("VINCULAR", m.equals("recibir") ? "Esperando a Mochi TV para recibir las claves" : "Listo para pasarle las claves a un celular");
    }

    private void stop(String why) {
        mode = null;
        code = null;
        resetSession();
        advertise(false);
        lastResult = why;
        Log.i("VINCULAR", why);
    }

    private void newCode() {
        code = String.format(java.util.Locale.US, "%06d", rnd.nextInt(1_000_000));
        codeUntil = System.currentTimeMillis() + CODE_TTL;
        fails = 0;
        resetSession();
    }

    private void resetSession() { sid = null; peer = null; jpake = null; keying = null; confirmed = false; }

    /** Para la pantalla: null si no hay vinculación activa. */
    synchronized JSONObject screen() {
        if ("recibir".equals(mode) && hasKeys(core.store)) stop("Claves cargadas ✓");   // llegaron por adb
        if (mode != null && System.currentTimeMillis() > codeUntil) {
            if (mode.equals("recibir")) newCode(); else stop("El código venció");
        }
        if (mode == null) return null;
        try {
            return new JSONObject().put("mode", mode).put("code", code)
                    .put("seconds", Math.max(0, (codeUntil - System.currentTimeMillis()) / 1000))
                    .put("address", core.lanAddress()).put("device", deviceName(core.ctx));
        } catch (Exception e) { return null; }
    }

    String lastResult() { return lastResult; }

    // ── anuncio en el Wi-Fi (NSD / mDNS) ─────────────────────────────────────
    private void advertise(boolean on) {
        try {
            NsdManager nsd = (NsdManager) core.ctx.getSystemService(Context.NSD_SERVICE);
            if (nsdListener != null) { try { nsd.unregisterService(nsdListener); } catch (Exception ignored) { } nsdListener = null; }
            if (!on) return;
            NsdServiceInfo si = new NsdServiceInfo();
            String name = deviceName(core.ctx);
            si.setServiceName("Mochi Hija " + name);
            si.setServiceType(SERVICE);
            si.setPort(core.store.cfg.optInt("lan_port", 8767));
            si.setAttribute("modo", mode);
            si.setAttribute("v", "1");
            si.setAttribute("nombre", name);
            nsdListener = new NsdManager.RegistrationListener() {
                @Override public void onServiceRegistered(NsdServiceInfo s) { Log.i("VINCULAR", "Anunciada en el Wi-Fi"); }
                @Override public void onRegistrationFailed(NsdServiceInfo s, int e) { Log.w("VINCULAR", "No pude anunciarme en el Wi-Fi (" + e + ")"); }
                @Override public void onServiceUnregistered(NsdServiceInfo s) { }
                @Override public void onUnregistrationFailed(NsdServiceInfo s, int e) { }
            };
            nsd.registerService(si, NsdManager.PROTOCOL_DNS_SD, nsdListener);
        } catch (Exception e) {
            Log.w("VINCULAR", "NSD: " + e.getClass().getSimpleName());
        }
    }

    // ── pedidos del celular: POST /pair/<paso> ───────────────────────────────
    /** Solo IPs privadas (192.168/16, 10/8, 172.16/12 o de enlace local); nunca la propia tele. */
    static boolean privatePeer(InetAddress a) {
        return (a.isSiteLocalAddress() || a.isLinkLocalAddress()) && !a.isLoopbackAddress();
    }

    synchronized JSONObject handle(String step, JSONObject in, InetAddress from) throws Exception {
        long now = System.currentTimeMillis();
        if ("recibir".equals(mode) && hasKeys(core.store)) stop("Claves cargadas ✓");
        if (mode == null) throw new IllegalStateException("La tele no está en modo vincular");
        if (now > codeUntil) { if (mode.equals("recibir")) newCode(); else stop("El código venció"); throw new IllegalStateException("El código venció: mirá el nuevo en la tele"); }
        String ip = from.getHostAddress();
        switch (step) {
            case "hola":
                return new JSONObject().put("mode", mode).put("v", 1).put("name", "Mochi Hija " + Core.VERSION).put("device", deviceName(core.ctx));
            case "r1": {
                if (sid != null && now < sidUntil && !ip.equals(peer)) throw new IllegalStateException("Otro celular se está vinculando; prueba en un minuto");
                String s = in.getString("sid");
                if (!s.matches("[A-Za-z0-9_-]{16,64}")) throw new IllegalArgumentException("sesión inválida");
                resetSession();
                sid = s; peer = ip; sidUntil = now + HANDSHAKE_TTL;
                jpake = new JPAKEParticipant("mochi-hija", code.toCharArray(), JPAKEPrimeOrderGroups.NIST_2048, new SHA256Digest(), rnd);
                // BouncyCastle exige este orden en cada ronda: primero crear la propia, después validar la del celular
                JSONObject out = new JSONObject().put("r1", r1To(jpake.createRound1PayloadToSend()));
                jpake.validateRound1PayloadReceived(r1From(in.getJSONObject("r1")));
                return out;
            }
            case "r2": {
                session(in, ip, now);
                JSONObject out = new JSONObject().put("r2", r2To(jpake.createRound2PayloadToSend()));
                jpake.validateRound2PayloadReceived(r2From(in.getJSONObject("r2")));
                keying = jpake.calculateKeyingMaterial();
                return out;
            }
            case "r3": {
                session(in, ip, now);
                if (keying == null) throw new IllegalStateException("fuera de orden");
                JSONObject r3 = in.getJSONObject("r3");
                JPAKERound3Payload mine = jpake.createRound3PayloadToSend(keying);   // antes de validar (orden de BouncyCastle)
                try {
                    jpake.validateRound3PayloadReceived(new JPAKERound3Payload(r3.getString("id"), new BigInteger(r3.getString("mac"), 16)), keying);
                } catch (Exception wrong) {
                    fails++;
                    resetSession();
                    if (fails >= MAX_FAILS) {
                        if (mode.equals("recibir")) newCode(); else stop("Demasiados intentos");
                        Log.w("VINCULAR", "3 intentos fallidos: código nuevo");
                        throw new IllegalStateException("Código incorrecto 3 veces: mira el código nuevo en la tele");
                    }
                    Log.w("VINCULAR", "Código incorrecto (" + fails + "/" + MAX_FAILS + ")");
                    throw new IllegalStateException("Código incorrecto (" + fails + " de " + MAX_FAILS + ")");
                }
                confirmed = true;
                return new JSONObject().put("r3", new JSONObject().put("id", mine.getParticipantId()).put("mac", mine.getMacTag().toString(16)));
            }
            case "fin": {
                session(in, ip, now);
                if (!confirmed) throw new IllegalStateException("fuera de orden");
                byte[] key = sessionKey(sid, keying);
                JSONObject msg = new JSONObject(new String(open(key, sid, "tv>hija", in.getString("iv"), in.getString("ct")), "UTF-8"));
                JSONObject reply = new JSONObject().put("ok", true).put("address", core.lanAddress());
                if (mode.equals("recibir")) {
                    receive(msg.getJSONObject("claves"));
                    reply.put("version", Core.VERSION);
                } else {
                    if (!msg.optBoolean("pedir")) throw new IllegalArgumentException("pedido inválido");
                    reply.put("claves", export());
                }
                JSONObject sealed = seal(key, sid, "hija>tv", reply.toString().getBytes("UTF-8"));
                stop(mode.equals("recibir") ? "Claves recibidas de Mochi TV ✓" : "Claves entregadas al celular ✓");
                return sealed;
            }
            default:
                throw new IllegalArgumentException("paso desconocido");
        }
    }

    private void session(JSONObject in, String ip, long now) throws Exception {
        if (sid == null || now > sidUntil || !in.optString("sid").equals(sid) || !ip.equals(peer)) {
            resetSession();
            throw new IllegalStateException("La vinculación se cortó: empezá de nuevo");
        }
    }

    // ── guardar / exportar claves ────────────────────────────────────────────
    private void receive(JSONObject k) throws Exception {
        if (k.optString("mailbox_key").length() < 32) throw new IllegalArgumentException("Falta la clave del buzón");
        Store s = core.store;
        synchronized (s) {
            for (String n : KEYS_TEXT) if (k.has(n) && !k.isNull(n)) s.secrets.put(n, k.getString(n));
            for (String n : KEYS_NUM) if (k.has(n) && !k.isNull(n)) s.secrets.put(n, k.getLong(n));
            s.saveSecrets();
        }
        // Telegram queda encendido si llegó el token; EventSub si llegó su llave. Todo toma las claves sin reiniciar.
        if (s.secret("telegram_token").length() > 20) s.setCfg("telegram_enabled", true);
        if (!s.secret("eventsub_refresh_token").isEmpty()) s.setCfg("eventsub_enabled", true);
        Log.i("VINCULAR", "Claves guardadas (cifradas)");
    }

    private JSONObject export() throws Exception {
        JSONObject k = new JSONObject();
        Store s = core.store;
        synchronized (s) {
            for (String n : KEYS_TEXT) if (!s.secret(n).isEmpty()) k.put(n, s.secret(n));
            for (String n : KEYS_NUM) if (s.secrets.optLong(n, 0) != 0) k.put(n, s.secrets.optLong(n));
        }
        return k;
    }

    // ── cifrado de la sesión ─────────────────────────────────────────────────
    static byte[] sessionKey(String sid, BigInteger keying) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update(("mochi-vincular-v1|" + sid + "|").getBytes("UTF-8"));
        d.update(keying.toByteArray());
        return d.digest();
    }

    static JSONObject seal(byte[] key, String sid, String dir, byte[] plain) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        c.updateAAD((sid + "|" + dir).getBytes("UTF-8"));
        return new JSONObject().put("iv", b64(iv)).put("ct", b64(c.doFinal(plain)));
    }

    static byte[] open(byte[] key, String sid, String dir, String iv, String ct) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, unb64(iv)));
        c.updateAAD((sid + "|" + dir).getBytes("UTF-8"));
        return c.doFinal(unb64(ct));
    }

    private static String b64(byte[] b) { return Base64.encodeToString(b, Base64.NO_WRAP); }
    private static byte[] unb64(String s) { return Base64.decode(s, Base64.NO_WRAP); }

    // ── J-PAKE ⇄ JSON (números en hexadecimal) ───────────────────────────────
    private static String hx(BigInteger b) { return b.toString(16); }
    private static BigInteger bi(JSONObject o, String k) throws Exception { return new BigInteger(o.getString(k), 16); }
    private static JSONArray zkp(BigInteger[] p) { JSONArray a = new JSONArray(); for (BigInteger b : p) a.put(hx(b)); return a; }
    private static BigInteger[] zkp(JSONArray a) throws Exception {
        if (a.length() != 2) throw new IllegalArgumentException("prueba inválida");
        return new BigInteger[]{new BigInteger(a.getString(0), 16), new BigInteger(a.getString(1), 16)};
    }

    static JSONObject r1To(JPAKERound1Payload p) throws Exception {
        return new JSONObject().put("id", p.getParticipantId()).put("gx1", hx(p.getGx1())).put("gx2", hx(p.getGx2()))
                .put("zkp1", zkp(p.getKnowledgeProofForX1())).put("zkp2", zkp(p.getKnowledgeProofForX2()));
    }

    static JPAKERound1Payload r1From(JSONObject o) throws Exception {
        return new JPAKERound1Payload(o.getString("id"), bi(o, "gx1"), bi(o, "gx2"), zkp(o.getJSONArray("zkp1")), zkp(o.getJSONArray("zkp2")));
    }

    static JSONObject r2To(JPAKERound2Payload p) throws Exception {
        return new JSONObject().put("id", p.getParticipantId()).put("a", hx(p.getA())).put("zkp", zkp(p.getKnowledgeProofForX2s()));
    }

    static JPAKERound2Payload r2From(JSONObject o) throws Exception {
        return new JPAKERound2Payload(o.getString("id"), bi(o, "a"), zkp(o.getJSONArray("zkp")));
    }
}
