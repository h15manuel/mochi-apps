package com.mochi.twitch.tele;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 3.5: Puente directo (docs/PUENTE-DIRECTO.md). La tele se conecta sola al conector de Mochi Puente en
 * Cloudflare y Claude le manda comandos sin pasar por el celular.
 *
 * Para entrar presenta un boleto que firmó Mochi TV (Mamá) y firma un desafío con su propia llave ECDSA,
 * que vive en el Android Keystore de la tele y no se puede sacar. Mochi TV manda: sin boleto vigente o con
 * el ajuste «claude» apagado, no se conecta; con «puente_off» corta al tiro.
 * Por aquí solo entran comandos (Core.PUENTE_DIRECTO_OK): nada de teclas ni capturas.
 */
final class PuenteDirecto {
    private static final String ALIAS = "mochi_puente_tele";
    private static final String ETIQUETA = "mochi-puente-tele-v1";
    private static final long[] ESPERAS = {5_000, 10_000, 30_000, 60_000, 300_000};
    private static final SecureRandom RND = new SecureRandom();

    private final Core core;
    private final Object wake = new Object();
    private volatile WsMin ws;
    private volatile boolean conectada;
    private volatile String ultimoError = "";
    private long lastSeq;
    private final ArrayDeque<Long> ordenes = new ArrayDeque<>(), busquedas = new ArrayDeque<>();

    PuenteDirecto(Core core) { this.core = core; }

    // ── llave de la tele (Android Keystore) ─────────────────────────────────
    private static KeyStore ks() throws Exception {
        KeyStore k = KeyStore.getInstance("AndroidKeyStore");
        k.load(null);
        return k;
    }

    /** Llave pública (SPKI, base64url sin relleno). La crea la primera vez. Sin respaldo en archivo. */
    static synchronized String publicKey() throws Exception {
        KeyStore k = ks();
        if (!k.containsAlias(ALIAS)) {
            KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
            g.initialize(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256).build());
            g.generateKeyPair();
            Log.i("PUENTE", "Llave nueva del Puente directo creada en el Keystore");
        }
        return Base64.encodeToString(k.getCertificate(ALIAS).getPublicKey().getEncoded(), Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
    }

    /** Firma ECDSA P-256/SHA-256 en formato P1363 (r‖s, 64 bytes), como lo pide WebCrypto. */
    static String sign(String text) throws Exception {
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign((PrivateKey) ks().getKey(ALIAS, null));
        s.update(text.getBytes("UTF-8"));
        return Base64.encodeToString(derToP1363(s.sign()), Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
    }

    /** DER (SEQUENCE{INTEGER r, INTEGER s}) → r‖s de 32 bytes cada uno. */
    static byte[] derToP1363(byte[] der) {
        int i = 0;
        if (der[i++] != 0x30) throw new IllegalArgumentException("firma DER inválida");
        int len = der[i++] & 0xff;
        if (len == 0x81) i++;
        byte[] out = new byte[64];
        for (int part = 0; part < 2; part++) {
            if (der[i++] != 0x02) throw new IllegalArgumentException("firma DER inválida");
            int n = der[i++] & 0xff;
            int start = i, count = n;
            while (count > 32 && der[start] == 0) { start++; count--; }   // ceros de signo
            if (count > 32) throw new IllegalArgumentException("firma DER inválida");
            System.arraycopy(der, start, out, part * 32 + (32 - count), count);
            i += n;
        }
        return out;
    }

    // ── boleto (lo manda Mamá por el canal firmado de siempre) ──────────────
    /** Orden de Mamá `puente_boleto {boleto, firma}`: guarda el boleto si es para esta tele y es nuevo. */
    JSONObject guardarBoleto(JSONObject a) throws Exception {
        String b64 = a.optString("boleto"), firma = a.optString("firma");
        if (!b64.matches("[A-Za-z0-9_-]{20,4096}") || !firma.matches("[A-Za-z0-9_-]{80,90}")) throw new IllegalArgumentException("Boleto inválido");
        JSONObject b = new JSONObject(new String(Base64.decode(b64, Base64.URL_SAFE | Base64.NO_WRAP), "UTF-8"));
        if (b.optInt("v") != 1) throw new IllegalArgumentException("Versión de boleto desconocida");
        if (!b.optString("pub").equals(publicKey())) throw new IllegalArgumentException("El boleto es para otra llave (pide puente_pub de nuevo)");
        if (!b.optString("tele").matches("[a-z0-9-]{1,32}")) throw new IllegalArgumentException("Id de tele inválido");
        if (!b.optString("host").matches("[a-z0-9.-]{4,100}")) throw new IllegalArgumentException("Conector inválido");
        long n = b.optLong("n", -1), ahora = System.currentTimeMillis() / 1000;
        boolean cambioConector;
        if (n < 0) throw new IllegalArgumentException("Boleto sin número");
        synchronized (core.store) {
            long nmax = core.store.st.optLong("puente_nmax", -1);
            if (n < nmax) throw new IllegalArgumentException("Ese boleto es más viejo que el que tengo");
            if (b.optLong("hasta") <= ahora) throw new IllegalArgumentException("Ese boleto ya venció");
            cambioConector = !b.optString("host").equals(boleto().optString("host")) || !b.optString("tele").equals(boleto().optString("tele"));
            core.store.st.put("puente_boleto", new JSONObject().put("b64", b64).put("firma", firma));
            core.store.st.put("puente_nmax", n);
            core.store.saveState();
        }
        if (cambioConector) cortar();   // fuera del candado del store: cerrar puede tardar
        Log.i("PUENTE", "Boleto del Puente directo recibido (vale hasta " + new java.util.Date(b.optLong("hasta") * 1000) + ")");
        despertar();
        return estado();
    }

    /** Orden de Mamá `puente_off`: borra el boleto y corta la conexión. Con {reset:true} olvida también el último n
     *  (por si Mochi TV se reinstaló y su contador partió de nuevo). */
    JSONObject apagar(JSONObject a) throws Exception {
        synchronized (core.store) {
            core.store.st.remove("puente_boleto");
            if (a.optBoolean("reset")) core.store.st.remove("puente_nmax");
            core.store.saveState();
        }
        cortar();
        Log.i("PUENTE", "Mochi TV quitó el permiso del Puente directo: conexión cortada");
        return estado();
    }

    /** El contenido del boleto guardado ({} si no hay). */
    JSONObject boleto() {
        try {
            JSONObject g = core.store.st.optJSONObject("puente_boleto");
            if (g == null) return new JSONObject();
            return new JSONObject(new String(Base64.decode(g.optString("b64"), Base64.URL_SAFE | Base64.NO_WRAP), "UTF-8"));
        } catch (Exception e) { return new JSONObject(); }
    }

    boolean permitido() {
        JSONObject b = boleto();
        return core.store.cfg.optBoolean("claude", true) && b.optLong("hasta") > System.currentTimeMillis() / 1000;
    }

    /** Lo que ve Mamá en `state.puente` y en el pulso. */
    JSONObject estado() throws Exception {
        JSONObject b = boleto();
        return new JSONObject().put("on", permitido()).put("conectada", conectada).put("hasta", b.optLong("hasta"))
                .put("n", b.optLong("n", -1)).put("claude", core.store.cfg.optBoolean("claude", true))
                .put("error", ultimoError);
    }

    /** ¿Puede abrir esta app? (lista blanca del boleto) */
    boolean appPermitida(String pkg) {
        JSONArray apps = boleto().optJSONArray("apps_ok");
        if (apps == null) return false;
        for (int i = 0; i < apps.length(); i++) if (apps.optString(i).equals(pkg)) return true;
        return false;
    }

    /** Topes: 30 órdenes por minuto en total y 5 búsquedas por minuto. */
    synchronized void tope(String cmd) {
        long ahora = System.currentTimeMillis();
        if (!cuenta(ordenes, ahora, 30)) throw new SecurityException("Demasiadas órdenes seguidas: espera un minuto");
        if ((cmd.equals("search") || cmd.equals("pluto_find")) && !cuenta(busquedas, ahora, 5)) throw new SecurityException("Demasiadas búsquedas seguidas: espera un minuto");
    }

    private static boolean cuenta(ArrayDeque<Long> q, long ahora, int max) {
        while (!q.isEmpty() && ahora - q.peekFirst() > 60_000) q.pollFirst();
        if (q.size() >= max) return false;
        q.addLast(ahora);
        return true;
    }

    // ── conexión ────────────────────────────────────────────────────────────
    void despertar() { synchronized (wake) { wake.notifyAll(); } }

    /** true = volvió la red. */
    private boolean dormir(long ms) {
        synchronized (wake) {
            if (!otraRed) try { wake.wait(ms); } catch (InterruptedException ignored) { }
            boolean si = otraRed;
            otraRed = false;
            return si;
        }
    }

    void cortar() {
        WsMin w = ws;
        ws = null;
        conectada = false;
        if (w != null) w.close();
    }

    /** Volvió la red (igual que en Casa). */
    void redNueva(boolean cambio) { synchronized (wake) { otraRed = true; } if (cambio) cortar(); despertar(); }
    private boolean otraRed;   // con «wake»

    /** Hilo principal: se conecta mientras haya permiso; se reconecta con espera creciente. */
    void loop() {
        int fallos = 0;
        while (core.running) {
            if (!permitido()) { conectada = false; dormir(10 * 60_000); continue; }
            long inicio = System.currentTimeMillis();
            try {
                sesion();
                if (System.currentTimeMillis() - inicio > 3 * 60_000) fallos = 0;   // una sesión de segundos no cuenta como buena
            } catch (WsMin.HttpRefused e) {
                ultimoError = "rechazada (" + e.code + ")";
                Log.w("PUENTE", "El conector no dejó entrar a la tele (" + e.code + ")");
                fallos = Math.max(fallos, e.code == 401 || e.code == 429 || e.code == 503 ? ESPERAS.length - 1 : fallos);
            } catch (Exception e) {
                if (core.running && permitido()) {
                    ultimoError = e.getClass().getSimpleName();
                    Log.w("PUENTE", "Conexión directa: " + e.getMessage());
                }
            } finally {
                cortar();
            }
            if (!core.running) break;
            long espera = ESPERAS[Math.min(fallos++, ESPERAS.length - 1)];
            if (dormir(espera + RND.nextInt((int) (espera / 4) + 1))) fallos = 0;   // con variación: no todas las teles a la vez
        }
    }

    private void sesion() throws Exception {
        JSONObject b = boleto();
        JSONObject g = core.store.st.optJSONObject("puente_boleto");
        if (g == null) return;
        String host = b.getString("host"), tele = b.getString("tele");
        String nonce = pedirNonce(host, "/tele/v1");
        Map<String, String> h = new LinkedHashMap<>();
        h.put("X-Mochi-Boleto", g.getString("b64"));
        h.put("X-Mochi-Firma-Mama", g.getString("firma"));
        h.put("X-Mochi-Nonce", nonce);
        h.put("X-Mochi-Firma-Tele", sign(nonce + "|" + tele + "|" + host + "|" + ETIQUETA));
        WsMin w = WsMin.connect(host, "/tele/v1", h, 150_000);
        ws = w;
        if (!permitido()) { cortar(); return; }   // puente_off llegó mientras se conectaba
        conectada = true;
        ultimoError = "";
        synchronized (this) { lastSeq = 0; }
        Log.i("PUENTE", "Conectada directo a Mochi Puente");
        Thread latido = new Thread(() -> latir(w), "puente-ping");
        latido.start();
        try {
            while (core.running && ws == w) {
                String m = w.read();
                if (m == null) break;
                if (m.equals("pong")) continue;
                JSONObject j;
                try { j = new JSONObject(m); } catch (Exception e) { continue; }
                if ("cmd".equals(j.optString("t"))) atender(w, j);
            }
        } finally {
            latido.interrupt();
        }
    }

    /** Mantiene viva la conexión (WsMin.latir); corta si vence el boleto. */
    private void latir(WsMin w) {
        try {
            w.latir(() -> core.running && ws == w && permitido());
            if (core.running && ws == w) { Log.i("PUENTE", "Boleto vencido o permiso apagado: corto"); cortar(); }
        } catch (InterruptedException ignored) {
        } catch (Exception e) {
            if (ws == w) cortar();
        }
    }

    private void atender(WsMin w, JSONObject j) {
        String id = j.optString("id");
        long seq = j.optLong("seq");
        synchronized (this) {
            if (seq <= lastSeq) return;   // repetida o vieja: se descarta
            lastSeq = seq;
        }
        if (j.optLong("hasta") > 0 && j.optLong("hasta") < System.currentTimeMillis()) return;   // Claude ya no la espera
        String cmd = j.optString("cmd");
        JSONObject args = j.optJSONObject("args") == null ? new JSONObject() : j.optJSONObject("args");
        core.pool.execute(() -> {
            JSONObject res = new JSONObject();
            try {
                res.put("t", "res").put("id", id);
                try {
                    JSONObject data = core.actionDirecto(cmd, args);
                    res.put("ok", true).put("data", data);
                } catch (Exception e) {
                    String m = e.getMessage() == null ? "Error en la tele" : e.getMessage();
                    res.put("ok", false).put("error", m.length() > 200 ? m.substring(0, 200) : m);
                }
                String txt = res.toString();
                if (txt.length() > WsMin.MAX_MSG / 2)
                    txt = new JSONObject().put("t", "res").put("id", id).put("ok", false).put("error", "Respuesta demasiado grande").toString();
                if (ws == w) w.sendText(txt);
            } catch (Exception e) {
                Log.w("PUENTE", "No pude responder: " + e.getClass().getSimpleName());
            }
        });
    }

    static String pedirNonce(String host, String ruta) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https", host, 443, ruta + "/nonce").openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(15_000);
            c.setReadTimeout(15_000);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(0);
            c.setRequestProperty("Connection", "close");   // una conexión guardada puede estar ya cerrada al otro lado («Connection reset»)
            c.getOutputStream().close();
            if (c.getResponseCode() == 401 || c.getResponseCode() == 503 || c.getResponseCode() == 429) throw new WsMin.HttpRefused("HTTP/1.1 " + c.getResponseCode());
            if (c.getResponseCode() != 200) throw new Exception("nonce: " + c.getResponseCode());
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[1024];
                int r;
                while ((r = in.read(buf)) > 0 && b.size() < 4096) b.write(buf, 0, r);
            }
            String nonce = new JSONObject(b.toString("UTF-8")).getString("nonce");
            if (!nonce.matches("[A-Za-z0-9_.-]{10,120}")) throw new Exception("nonce raro");
            return nonce;
        } finally {
            c.disconnect();
        }
    }
}
