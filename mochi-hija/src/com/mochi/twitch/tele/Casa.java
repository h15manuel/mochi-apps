package com.mochi.twitch.tele;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Casa (proto 24): la conexión de esta tele con Mochi TV cuando no están en el mismo Wi‑Fi, por el conector de Cloudflare.
 * Es aparte de la de Claude (PuenteDirecto): otra ruta, otra etiqueta de firma, y apagar a Claude no la corta.
 *
 * La tele entra con su llave del Keystore, y el conector la deja solo si Mochi TV la registró. Todo lo que pasa va en sobres
 * cifrados con la clave del buzón, que Cloudflare no tiene. Las órdenes las revisa y las hace Buzon.
 */
final class Casa {
    static final String RUTA = "/casa/v1";
    private static final String ETIQUETA = "mochi-casa-v1";
    private static final long[] ESPERAS = {3_000, 10_000, 30_000, 60_000, 300_000};
    /** El conector corta con mensajes de más de 1 MiB. */
    static final int MAX = 1000 * 1024;
    private static final int EN_COLA = 30;

    private final Core core;
    private final Object wake = new Object();
    private volatile WsMin ws;
    private volatile boolean conectada;
    private volatile String error = "";
    private final ArrayDeque<String> cola = new ArrayDeque<>();   // avisos que salieron sin conexión

    Casa(Core core) { this.core = core; }

    private String host() { return core.store.st.optString("casa_host"); }
    boolean activa() { return !host().isEmpty() && Pairing.hasKeys(core.store); }

    JSONObject estado() throws Exception { return new JSONObject().put("host", host()).put("conectada", conectada).put("error", error); }

    /** Orden «casa» {host}: solo por el Wi‑Fi de casa (la atiende Lan). Mochi TV ya registró esta tele en el conector. */
    JSONObject poner(JSONObject a) throws Exception {
        String h = a.optString("host");
        if (!h.isEmpty() && !h.matches("[a-z0-9.-]{4,100}")) throw new IllegalArgumentException("Conector inválido");
        boolean cambio = !h.equals(host());
        core.store.setState("casa_host", h);
        if (cambio || h.isEmpty()) cortar();
        Log.i("CASA", h.isEmpty() ? "Mochi TV apagó la conexión fuera de casa" : "Mochi TV activó la conexión fuera de casa");
        despertar();
        return estado();
    }

    void despertar() { synchronized (wake) { wake.notifyAll(); } }
    private void dormir(long ms) { synchronized (wake) { try { wake.wait(ms); } catch (InterruptedException ignored) { } } }
    void cortar() { WsMin w = ws; ws = null; conectada = false; if (w != null) w.close(); }

    void loop() {
        int fallos = 0;
        while (core.running) {
            if (!activa()) { dormir(10 * 60_000); continue; }
            long inicio = System.currentTimeMillis();
            try {
                sesion();
                if (System.currentTimeMillis() - inicio > 3 * 60_000) fallos = 0;
            } catch (WsMin.HttpRefused e) {
                error = e.code == 401 ? "sin registrar" : "rechazada (" + e.code + ")";
                Log.w("CASA", "El conector no dejó entrar a la tele (" + e.code + ")");
                fallos = ESPERAS.length - 1;
            } catch (Exception e) {
                if (core.running && activa()) { error = e.getClass().getSimpleName(); Log.w("CASA", "Conexión: " + e.getMessage()); }
            } finally { cortar(); }
            if (!core.running) break;
            long espera = ESPERAS[Math.min(fallos++, ESPERAS.length - 1)];
            dormir(espera + (long) (Math.random() * espera / 4));
        }
    }

    private void sesion() throws Exception {
        String host = host(), id = core.deviceId(), nonce = PuenteDirecto.pedirNonce(host, RUTA);
        Map<String, String> h = new LinkedHashMap<>();
        h.put("X-Mochi-Rol", "tele");
        h.put("X-Mochi-Id", id);
        h.put("X-Mochi-Pub", PuenteDirecto.publicKey());
        h.put("X-Mochi-Nonce", nonce);
        h.put("X-Mochi-Firma", PuenteDirecto.sign(nonce + "|tele|" + id + "|" + host + "|" + ETIQUETA));
        WsMin w = WsMin.connect(host, RUTA, h, 150_000);
        ws = w;
        conectada = true;
        error = "";
        Log.i("CASA", "Conectada: Mochi TV puede manejar esta tele desde fuera de casa");
        Thread latido = new Thread(() -> {
            try { while (core.running && ws == w) { Thread.sleep(60_000 + (long) (Math.random() * 60_000)); w.sendText("ping"); } }
            catch (InterruptedException ignored) { }
            catch (Exception e) { if (ws == w) cortar(); }
        }, "casa-ping");
        latido.start();
        try {
            vaciarCola(w);
            while (core.running && ws == w) {
                String m = w.read();
                if (m == null) break;
                if (m.equals("pong")) continue;
                JSONObject j;
                try { j = new JSONObject(m); } catch (Exception e) { continue; }
                switch (j.optString("t")) {
                    case "orden": core.pool.execute(() -> orden(w, j)); break;
                    case "muestra": core.peers.deCasa(j.optString("de"), j.optJSONObject("p")); break;
                    case "lista": core.pool.execute(() -> lista(j.optString("m"))); break;
                    default:
                }
            }
        } finally { latido.interrupt(); }
    }

    private void orden(WsMin w, JSONObject j) {
        try {
            JSONObject env = new JSONObject(j.optString("m"));
            // por aquí todo va en sobre y con el nombre de esta tele
            if (!env.has("o") || !env.optString("to").equals(core.deviceId())) { Log.w("CASA", "orden sin sobre: ignorada"); return; }
            Buzon.Orden o = core.buzon.leer(env);
            if (o == null) return;
            JSONObject r = new JSONObject().put("t", "res").put("id", o.id);
            try {
                if (o.archivo()) {
                    byte[] b = core.buzon.archivo(o);
                    if (b.length > MAX / 4 * 3 - 1024) throw new IllegalStateException("Pesa demasiado para mandarlo fuera de casa. Pide menos horas o hazlo en casa");
                    r.put("m", Buzon.leyenda(o)).put("b", Vinculo.b64(b));
                } else if (o.cmd.equals("apk")) r.put("m", core.buzon.apk(o, Vinculo.deB64(j.optString("b"))));
                else r.put("m", core.buzon.hacer(o));
                if (r.toString().length() > MAX) throw new IllegalStateException("Respuesta demasiado grande");
            } catch (Exception e) { r.remove("b"); r.put("m", Buzon.mal(o, e)); }
            w.sendText(r.toString());
        } catch (Exception e) { Log.w("CASA", "orden: " + e.getClass().getSimpleName()); }
    }

    /** La lista de canales compartida, en un sobre para esta tele; adentro va firmada y con fecha como siempre. */
    private void lista(String m) {
        try { core.adoptList(new String(Sobre.open(core.store.secret("mailbox_key"), "lista|" + core.deviceId(), m), "UTF-8")); }
        catch (Exception e) { Log.w("CASA", "lista: " + e.getClass().getSimpleName()); }
    }

    /** Un aviso. p: qué muestra esta tele (o null). ultimo: solo interesa el más nuevo (el pulso). Sin conexión, espera en la cola. */
    boolean avisar(String env, JSONObject p, boolean ultimo) {
        try {
            JSONObject a = new JSONObject().put("t", "aviso").put("m", env);
            if (ultimo) a.put("u", true);
            if (p != null) {
                JSONObject q = new JSONObject();
                if (!p.optString("ch").isEmpty()) q.put("pf", p.optString("pf")).put("ch", p.optString("ch")).put("since", p.optLong("since")).put("manual", p.optBoolean("manual"));
                a.put("p", q);
            }
            WsMin w = ws;
            if (w != null) try { w.sendText(a.toString()); return true; } catch (Exception e) { if (ws == w) cortar(); }
            if (!ultimo) synchronized (cola) { cola.addLast(a.toString()); while (cola.size() > EN_COLA) cola.pollFirst(); }
        } catch (Exception e) { Log.w("CASA", "aviso: " + e.getClass().getSimpleName()); }
        return false;
    }

    private void vaciarCola(WsMin w) throws Exception {
        while (true) {
            String a;
            synchronized (cola) { a = cola.peekFirst(); }
            if (a == null) return;
            w.sendText(a);
            synchronized (cola) { cola.remove(a); }
        }
    }
}
