package com.mochi.twitch;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Casa (5.15, protocolo 24): el camino entre este celular y sus teles cuando no están en el mismo Wi‑Fi, por el conector de
 * Cloudflare. No depende del permiso de Claude: es otra ruta y otra etiqueta de firma.
 *
 * El celular entra con la llave de PuenteMama (Android Keystore) y le dice al conector cuáles son sus teles. Todo lo que
 * pasa va en sobres cifrados con la clave de cada tele, que Cloudflare no tiene (Transport los arma y los abre).
 */
final class Casa {
    static final String RUTA = "/casa/v1";
    private static final String ETIQUETA = "mochi-casa-v1";
    private static final long[] ESPERAS = {2_000, 5_000, 15_000, 60_000, 300_000};
    /** El conector corta con mensajes de más de 1 MiB. */
    static final int MAX = 1000 * 1024;

    private final Context ctx;
    private final Transport t;
    private final Object aviso = new Object();
    private Thread hilo;
    private volatile WsMin ws;
    private volatile String error = "";
    private volatile Network red;
    private int fallos, malos, fines;
    // 5.17: cuándo vale la pena estar conectada. siempre = la conexión fija; visible = la app abierta; hasta = un rato más
    private volatile boolean siempre, visible, alDia;
    private volatile long hasta;

    Casa(Context ctx, Transport t) { this.ctx = ctx; this.t = t; }

    boolean hayConector() { return !PuenteMama.conector(ctx).isEmpty(); }
    boolean conectada() { return ws != null; }
    /** Por qué no conecta, en palabras simples; vacío si está bien. */
    String error() { return ws != null ? "" : error; }

    /** ¿Hay conector y alguna tele registrada (o por registrar)? */
    private boolean activa() { return hayConector() && (hayTele() || pendiente()); }
    /** ¿El conector todavía no confirma la última lista de teles? Al quitar la única tele hay que conectarse igual para contárselo. */
    private boolean pendiente() { return prefs().getBoolean("casa_pendiente", false); }
    private android.content.SharedPreferences prefs() { return ctx.getSharedPreferences("tele", Context.MODE_PRIVATE); }

    /** «estado»: las teles que el conector tiene registradas. Si son las mismas de aquí, la lista llegó. */
    private void confirmar(org.json.JSONArray suyas) {
        if (suyas == null || !pendiente()) return;
        java.util.Set<String> a = new java.util.HashSet<>(), b = new java.util.HashSet<>();
        for (int i = 0; i < suyas.length(); i++) a.add(suyas.optJSONObject(i).optString("id"));
        org.json.JSONArray mias = t.telesDeCasa();
        for (int i = 0; i < mias.length(); i++) b.add(mias.optJSONObject(i).optString("id"));
        if (a.equals(b)) prefs().edit().remove("casa_pendiente").apply();
    }
    private boolean hayTele() { return t.telesDeCasa().length() > 0; }

    synchronized void iniciar() {
        if (hilo != null) return;
        if (t.events == null) t.events = new Avisos(ctx, t);   // también si el proceso lo levantó el Puente: un aviso nunca llega sin quien lo muestre
        hilo = new Thread(this::loop, "casa");
        hilo.setDaemon(true);
        hilo.start();
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) {
                    boolean otra = !n.equals(red);
                    red = n;
                    if (otra && ws != null) cortar();   // el socket quedó en la red anterior: mejor uno nuevo que esperar a que venza
                    despertar();
                }
            });
        } catch (Exception e) { Bitacora.w("CASA", "sin avisos de red: " + e.getClass().getSimpleName()); }
    }

    // ── 5.17: conectada solo cuando hace falta ──
    private static long reloj() { return android.os.SystemClock.elapsedRealtime(); }
    private boolean querida() { return siempre || visible || reloj() < hasta; }
    void siempre(boolean si) { siempre = si; if (si) { iniciar(); despertar(); } }
    void visible(boolean si) { visible = si; if (si) { iniciar(); despertar(); } else mantener(3_000); }
    void mantener(long ms) { synchronized (aviso) { hasta = Math.max(hasta, reloj() + ms); } }
    /** ¿Ya llegó todo lo que esperaba en el conector? Antes de eso, lo que dicen las teles puede venir desordenado. */
    boolean alDia() { return alDia; }

    /** Los avisos que esperaban ya se mostraron (Transport lo llama después del último). */
    boolean fin(WsMin w) {
        synchronized (aviso) {
            if (ws != w) return false;
            alDia = true;
            fines++;
            aviso.notifyAll();
            return true;
        }
    }

    /** «Este aviso ya se mostró»: el conector lo borra. Si no sale, lo manda de nuevo al conectar y se descarta por repetido. */
    void acuse(String n) {
        WsMin w = ws;
        if (w != null) try { w.sendText(new JSONObject().put("t", "ok").put("n", n).toString()); } catch (Exception e) { if (ws == w) cortar(); }
    }

    /** ¿Contesta? Lo que el conector mandó antes del «pong» ya llegó. */
    private static boolean contesta(WsMin w, long ms) {
        long desde = reloj();
        try {
            w.sendText("ping");
            while (reloj() - desde < ms) {
                Thread.sleep(100);
                if (w.callada() < reloj() - desde) return true;
            }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (Exception ignored) { }
        return false;
    }

    /** Se conecta, espera a que lleguen y se muestren los avisos guardados y vuelve. false = hay que intentarlo de nuevo. */
    boolean recoger(long ms) {
        if (!activa()) return true;
        long limite = reloj() + ms;
        mantener(ms);
        int antes;
        synchronized (aviso) { antes = fines; }
        WsMin w = ws;
        if (w != null && (alDia || w.callada() > 5_000)) {   // si recién conectó, basta con esperar su «fin»
            if (contesta(w, 4_000)) { if (alDia) return t.mostrados(limite - reloj()); }   // viva: el aviso llegó por ahí mismo
            else if (Thread.currentThread().isInterrupted()) return false;   // cancelaron el trabajo: no dice nada de la conexión
            else if (t.ocupada()) return false;   // puede ser una subida lenta: no se corta una orden a medias
            else if (ws == w) cortar();   // muerta sin saberlo: una nueva trae todo lo guardado
        }
        if (!esperar(Math.max(1, limite - reloj()))) return false;
        synchronized (aviso) {
            while (fines == antes) {
                long queda = limite - reloj();
                if (queda <= 0) return false;
                try { aviso.wait(queda); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
            }
        }
        return true;
    }

    /** Le cuenta al conector cómo despertar a esta app (al conectar, y si Google cambia el token). */
    void mandarEmpuje() {
        new Thread(() -> {
            WsMin w = ws;
            if (w == null) { iniciar(); mantener(20_000); despertar(); return; }   // al conectar se manda solo
            try { empuje(w); } catch (Exception e) { if (ws == w) cortar(); }
        }, "casa-empuje").start();
    }
    private void empuje(WsMin w) throws Exception {
        JSONObject m = Empuje.saludo(ctx);
        if (m == null) return;
        try { w.sendText(m.toString()); }
        catch (Exception e) { Empuje.noSalio(ctx, m.optString("p")); throw e; }
    }

    void despertar() { synchronized (aviso) { fallos = 0; aviso.notifyAll(); } }
    private void cortar() { WsMin w = ws; ws = null; if (w != null) w.close(); }

    /** Espera a que haya conexión (al abrir la app o al cambiar de red tarda un par de segundos). */
    boolean esperar(long ms) {
        iniciar();
        WsMin w = ws;
        if (w != null && w.callada() > 65_000) { cortar(); w = null; }   // el celular estuvo dormido: esa conexión ya no sirve
        if (w != null) return true;
        despertar();
        long fin = System.currentTimeMillis() + ms;
        synchronized (aviso) {
            int antes = malos;
            while (ws == null && malos - antes < 2) {   // rechazado, o dos intentos sin llegar: no hace falta esperar más
                long queda = fin - System.currentTimeMillis();
                if (queda <= 0) return false;
                try { aviso.wait(queda); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
            }
        }
        return ws != null;
    }

    private void loop() {
        while (true) {
            long inicio = System.currentTimeMillis();
            if (activa() && querida()) {
                try { sesion(); }
                catch (WsMin.HttpRefused e) {
                    error = e.code == 401 ? "El conector no reconoce a este celular" : e.code == 429 ? "Muchos intentos, espera un poco" : "El conector no está disponible (" + e.code + ")";
                    Bitacora.w("CASA", error);
                    synchronized (aviso) { fallos = Math.max(fallos, 3); malos += 2; aviso.notifyAll(); }
                } catch (Exception e) {
                    if (querida()) {
                    error = "Sin conexión con el conector";
                    Bitacora.w("CASA", "Conexión: " + e.getClass().getSimpleName());
                    synchronized (aviso) { malos++; aviso.notifyAll(); }
                    }
                } finally { cortar(); }
            }
            synchronized (aviso) {
                if (System.currentTimeMillis() - inicio > 3 * 60_000) fallos = 0;
                long espera = activa() && querida() ? ESPERAS[Math.min(fallos++, ESPERAS.length - 1)] : 10 * 60_000;
                try { aviso.wait(espera + (long) (Math.random() * espera / 4)); } catch (InterruptedException e) { return; }
            }
        }
    }

    private void sesion() throws Exception {
        String host = PuenteMama.conector(ctx), nonce = pedirNonce(host);
        Map<String, String> h = new LinkedHashMap<>();
        h.put("X-Mochi-Rol", "mama");
        h.put("X-Mochi-Id", "mama");
        h.put("X-Mochi-Nonce", nonce);
        h.put("X-Mochi-Firma", PuenteMama.firmar(nonce + "|mama|mama|" + host + "|" + ETIQUETA));
        WsMin w = WsMin.connect(host, RUTA, h, 150_000);
        w.sendText(teles().toString());
        error = "";
        synchronized (aviso) { alDia = false; ws = w; aviso.notifyAll(); }
        Bitacora.i("CASA", "Conectada: las teles se pueden manejar desde fuera de casa");
        Thread latido = new Thread(() -> {
            try { w.latir(() -> ws == w && querida()); if (ws == w) cortar(); }   // ya nadie la necesita
            catch (InterruptedException ignored) { }
            catch (Exception e) { if (ws == w) cortar(); }
        }, "casa-ping");
        latido.setDaemon(true);
        latido.start();
        t.listaPendiente();
        if (siempre || visible) t.registrarPendientes();
        empuje(w);
        try {
            while (ws == w) {
                String m = w.read();
                if (m == null) break;
                if (m.equals("pong")) continue;
                JSONObject j;
                try { j = new JSONObject(m); } catch (Exception e) { continue; }
                switch (j.optString("t")) {
                    case "res": t.resCasa(j); break;
                    case "estado": confirmar(j.optJSONArray("teles")); break;
                    case "fin": t.finCasa(w); break;
                    case "no": t.noCasa(j.optString("id")); break;
                    case "aviso":
                        t.avisoCasa(j.optString("m"), j.optString("n"));   // mostrar puede tardar: Transport lo hace en orden, en otro hilo
                        break;
                    default:
                }
            }
        } finally { latido.interrupt(); }
    }

    private JSONObject teles() throws Exception { return new JSONObject().put("t", "teles").put("teles", t.telesDeCasa()); }

    /** Vuelve a mandar la lista de teles (se agregó o se quitó una). */
    void avisarTeles() {
        prefs().edit().putBoolean("casa_pendiente", true).commit();
        new Thread(() -> {
            iniciar();
            WsMin w = ws;
            try { if (w != null) w.sendText(teles().toString()); else despertar(); }   // al conectar se manda sola
            catch (Exception e) { cortar(); }
        }, "casa-teles").start();
    }

    /** false = no salió (no hay conexión). Un error después de mandar no se sabe: ahí responde el tiempo de espera. */
    boolean mandar(JSONObject m) {
        WsMin w = ws;
        if (w == null) return false;
        String s = m.toString();
        if (s.length() > MAX) throw new IllegalArgumentException("Pesa demasiado para mandarlo fuera de casa");
        try { w.sendText(s); return true; }
        catch (Exception e) { if (ws == w) cortar(); return false; }
    }

    private static String pedirNonce(String host) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https", host, 443, RUTA + "/nonce").openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(10_000);
            c.setReadTimeout(10_000);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(0);
            c.setRequestProperty("Connection", "close");   // una conexión guardada puede estar ya cerrada al otro lado («Connection reset»)
            c.getOutputStream().close();
            int code = c.getResponseCode();
            if (code != 200) throw new WsMin.HttpRefused("HTTP/1.1 " + code);
            try (InputStream in = c.getInputStream()) {
                String nonce = new JSONObject(new String(Transport.readAll(in), "UTF-8")).getString("nonce");
                if (!nonce.matches("[A-Za-z0-9_.-]{10,120}")) throw new Exception("nonce raro");
                return nonce;
            }
        } finally { c.disconnect(); }
    }
}
