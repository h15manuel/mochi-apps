package com.mochi.player;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.HttpDataSource;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 5.0: el navegador solo BAJA los datos; el video lo ve ExoPlayer. Hay sitios que entregan los trozos del video
 * únicamente a un navegador. Aquí un WebView sin ventana (el navegador del sistema, tal cual, sin hacerse pasar por
 * nada ni copiar cookies a otro lado) los pide con fetch() desde una página propia vacía en ese mismo sitio, y pasa los
 * bytes a la fuente de datos {@link Fuente}. Así no hay &lt;video&gt; web que se pegue, y sirven la caché en disco, la
 * descarga completa, la reconexión y el monitor.
 * La página es nuestra (nunca se carga la del sitio aquí), no puede navegar y solo puede conectarse por https.
 */
final class PuenteWeb {
    private static final String TAG = "PuenteWeb";
    /** Sitios que se sabe que solo atienden a un navegador; los demás se descubren solos (ver Media.Dispatch). */
    private static final Set<String> SITIOS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Set<String> NO_SIRVE = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Map<String, PuenteWeb> VIVOS = new HashMap<>();
    /** Con más de esto sin leer, el navegador espera (los trozos pesan entre 1 y 12 MB). */
    private static final long FRENO = 12 * Media.MB;
    /** Sin noticias por este rato: se da por colgado. ARRANQUE: además, lo que puede tardar en abrirse el navegador (la TCL es lenta). */
    private static final long ESPERA_MS = 12000, RESPUESTA_MS = 7000, ARRANQUE_MS = 15000, OCIO_MS = 90000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static volatile Context app;

    static { SITIOS.add("player.zilla-networks.com"); }

    static String host(Uri u) { return u == null || u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT); }

    /** ¿Este enlace se baja con el navegador? Las listas no: el sitio las entrega a cualquiera. */
    static boolean usa(Uri u) { return app != null && "https".equals(u.getScheme()) && SITIOS.contains(host(u)) && !Media.isPlaylist(u); }
    /** El reproductor recibió 403: vale la pena probar con el navegador (una vez por sitio). */
    static boolean probar(Uri u) { return app != null && "https".equals(u.getScheme()) && !NO_SIRVE.contains(host(u)); }
    static void sirvio(Uri u) { SITIOS.add(host(u)); }
    static void noSirvio(Uri u) { if (!SITIOS.contains(host(u))) NO_SIRVE.add(host(u)); }

    // ---------------------------------------------------------------- un WebView por sitio

    private final String host;
    private final Map<Integer, Pedido> pedidos = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger();
    private volatile WebView web;                 // solo en el hilo principal
    private volatile boolean lista;               // la página ya puede recibir pedidos
    private final java.util.ArrayDeque<String> porHacer = new java.util.ArrayDeque<>();

    private PuenteWeb(String host) { this.host = host; }

    private static PuenteWeb de(String host) {
        synchronized (VIVOS) {
            PuenteWeb p = VIVOS.get(host);
            if (p == null) { p = new PuenteWeb(host); VIVOS.put(host, p); }
            return p;
        }
    }

    /** Abre el navegador antes de necesitarlo (partir es lo lento). */
    static void calentar(String host) {
        if (app == null) return;
        final PuenteWeb p = de(host.toLowerCase(Locale.ROOT));
        MAIN.post(() -> { p.crear(); p.ocioso(); });
    }

    private static final String PAGINA = "<!doctype html><html><head><meta charset=utf-8>"
            + "<meta http-equiv=Content-Security-Policy content=\"default-src 'none'; script-src 'unsafe-inline'; connect-src https:\">"
            + "</head><body><script>var P={};"
            + "function b64(u){if(u.toBase64)return u.toBase64();var s='',k=32768;for(var i=0;i<u.length;i+=k)s+=String.fromCharCode.apply(null,u.subarray(i,i+k));return btoa(s)}"
            + "async function pedir(id,url,rango){var c=new AbortController(),e=P[id]={c:c,s:null};try{"
            + "var r=await fetch(url,{signal:c.signal,headers:rango?{Range:rango}:{},credentials:'same-origin',cache:'no-store'}),h=r.headers;"
            + "M.cabecera(id,r.status,h.get('content-encoding')?'':(h.get('content-length')||''),h.get('content-type')||'',h.get('server')||'');"
            + "if(!r.ok){c.abort();M.fin(id,'');return}"
            + "var l=r.body.getReader(),T=196608;for(;;){var x=await l.read();if(x.done)break;"
            + "for(var i=0;i<x.value.length;i+=T){if(!M.dato(id,b64(x.value.subarray(i,i+T))))await new Promise(function(f){e.s=f;if(M.seguir(id)){e.s=null;f()}})}}"
            + "M.fin(id,'')}catch(x){M.fin(id,String(x&&x.message||x)||'error')}finally{delete P[id]}}"
            + "function cortar(id){var e=P[id];if(e){e.c.abort();if(e.s)e.s()}}"
            + "function seguir(id){var e=P[id];if(e&&e.s){var f=e.s;e.s=null;f()}}"
            + "M.lista();</script></body></html>";

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void crear() {
        MAIN.removeCallbacks(cerrar);
        if (web != null) return;
        synchronized (VIVOS) {   // a lo más dos abiertos: se cierra el que no esté bajando nada
            int n = 0; for (PuenteWeb p : VIVOS.values()) if (p.web != null) n++;
            if (n >= 2) for (PuenteWeb p : VIVOS.values()) if (p != this && p.web != null && p.pedidos.isEmpty()) p.cerrarSiSobra();
        }
        MuvixRender.carpetaPropia();
        try { web = new WebView(app); }
        catch (Throwable e) { Log.w(TAG, "sin WebView", e); fallarTodo("No hay WebView en este equipo"); return; }
        lista = false;
        if (android.os.Build.VERSION.SDK_INT >= 26) web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false);
        web.addJavascriptInterface(new Oido(), "M");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }   // esta página no va a ninguna parte
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                Log.w(TAG, "el navegador se cerró");
                if (v == web) { web = null; lista = false; }
                try { v.destroy(); } catch (Throwable ignored) { }
                fallarTodo("El navegador se cerró por falta de memoria");
                return true;
            }
        });
        web.loadDataWithBaseURL("https://" + host + "/", PAGINA, "text/html", "utf-8", null);
        web.resumeTimers();
    }

    /** Cierra este navegador y corta lo que tuviera pendiente: el próximo pedido abre uno nuevo. */
    private volatile boolean paciente;
    private void renovar(WebView malo) {
        if (web == null || web != malo) return;   // otro pedido ya lo renovó
        long t = android.os.SystemClock.uptimeMillis();
        for (Pedido p : pedidos.values()) if (p.estado != 0 && (p.frenado || t - p.ultimo < 3000)) return;   // otro pedido sí está recibiendo: anda bien
        Log.i(TAG, "abro otro navegador");
        paciente = true;
        WebView v = web; web = null; lista = false;
        fallarTodo("Se reinició la conexión");
        try { v.destroy(); } catch (Throwable ignored) { }
    }

    private void fallarTodo(String why) {
        porHacer.clear();
        for (Pedido p : pedidos.values()) p.terminar(why);
        pedidos.clear();
    }

    private void js(final String code) {
        MAIN.post(() -> {
            crear();
            if (web == null) return;
            if (lista) web.evaluateJavascript(code, null); else porHacer.add(code);
        });
    }

    private final Runnable cerrar = this::cerrarSiSobra;
    private void cerrarSiSobra() {
        if (!pedidos.isEmpty()) { ocioso(); return; }
        if (web != null) { try { web.destroy(); } catch (Throwable ignored) { } web = null; lista = false; }
        // sigue anotado en VIVOS: si alguien lo pide justo ahora, crear() lo abre de nuevo
    }
    private void ocioso() { MAIN.removeCallbacks(cerrar); MAIN.postDelayed(cerrar, OCIO_MS); }

    /** Lo que avisa nuestra página. Llega en un hilo de WebView, nunca en el principal. */
    private final class Oido {
        @JavascriptInterface public void lista() {
            MAIN.post(() -> { lista = true; while (web != null && !porHacer.isEmpty()) web.evaluateJavascript(porHacer.poll(), null); });
        }
        @JavascriptInterface public void cabecera(int id, int estado, String largo, String tipo, String servidor) {
            Pedido p = pedidos.get(id);
            if (p == null) return;
            try { p.largo = largo == null || largo.isEmpty() ? -1 : Long.parseLong(largo); } catch (NumberFormatException e) { p.largo = -1; }
            p.tipo = tipo; p.servidor = servidor; p.ultimo = android.os.SystemClock.uptimeMillis(); p.estado = estado;
            p.cola.add(CABECERA);
        }
        /** false = hay mucho sin leer: la página espera a que la llamen con seguir(). */
        @JavascriptInterface public boolean dato(int id, String b64) {
            Pedido p = pedidos.get(id);
            if (p == null) return true;
            byte[] b = Base64.decode(b64, Base64.DEFAULT);
            p.pendiente.addAndGet(b.length); p.ultimo = android.os.SystemClock.uptimeMillis();
            if (b.length > 0) p.cola.add(b);
            return p.pendiente.get() < FRENO;
        }
        /** ¿Ya se puede seguir? Si no, queda anotado que la página espera. */
        @JavascriptInterface public boolean seguir(int id) {
            Pedido p = pedidos.get(id);
            if (p == null) return true;
            p.frenado = true;
            if (p.pendiente.get() >= FRENO / 2) return false;
            p.frenado = false;
            return true;
        }
        @JavascriptInterface public void fin(int id, String error) {
            Pedido p = pedidos.remove(id);
            if (p != null) p.terminar(error == null || error.isEmpty() ? null : error);
        }
    }

    private static final byte[] CABECERA = new byte[0], FIN = new byte[0];

    private static final class Pedido {
        final LinkedBlockingQueue<byte[]> cola = new LinkedBlockingQueue<>();
        final AtomicLong pendiente = new AtomicLong();
        volatile int estado;
        volatile long largo = -1;
        volatile String tipo = "", servidor = "", error;
        volatile boolean frenado;
        volatile long ultimo;   // hora del último dato que llegó
        void terminar(String e) { error = e; cola.add(FIN); }
    }

    // ---------------------------------------------------------------- la fuente de datos para ExoPlayer

    /** Igual que la fuente HTTP normal, pero los bytes los trae el navegador. */
    static final class Fuente extends BaseDataSource implements HttpDataSource {
        private DataSpec spec;
        private PuenteWeb pw;
        private Pedido p;
        private int id, usado;
        private byte[] trozo;
        private long quedan;
        private boolean abierto;

        Fuente() { super(true); }

        @Override public long open(DataSpec s) throws HttpDataSourceException {
            spec = s;
            transferInitializing(s);
            pw = de(host(s.uri));
            p = new Pedido(); id = pw.ids.incrementAndGet();
            pw.pedidos.put(id, p);
            String rango = s.position == 0 && s.length == C.LENGTH_UNSET ? "" : "bytes=" + s.position + "-" + (s.length == C.LENGTH_UNSET ? "" : String.valueOf(s.position + s.length - 1));
            pw.js("pedir(" + id + "," + org.json.JSONObject.quote(s.uri.toString()) + ",'" + rango + "')");
            try {
                byte[] c = respuesta();
                if (c != CABECERA) throw new IOException(p.error == null ? "El navegador no respondió" : p.error);
                if (p.estado < 200 || p.estado > 299) {
                    Map<String, List<String>> hd = new HashMap<>();
                    hd.put("server", Collections.singletonList(p.servidor));
                    throw new InvalidResponseCodeException(p.estado, null, null, hd, s, new byte[0]);
                }
                long total = p.largo;
                if (p.estado == 200 && s.position > 0) {   // no hizo caso al rango: se salta lo que sobra
                    saltar(s.position);
                    if (total >= 0) total = Math.max(0, total - s.position);
                }
                quedan = s.length != C.LENGTH_UNSET ? s.length : total >= 0 ? total : C.LENGTH_UNSET;
            } catch (HttpDataSourceException e) { soltar(); throw e; }
            catch (IOException e) { soltar(); throw falla(e, HttpDataSourceException.TYPE_OPEN); }
            abierto = true;
            transferStarted(s);
            return quedan;
        }

        private HttpDataSourceException falla(IOException e, int tipo) {
            return new HttpDataSourceException(e, spec, e instanceof java.net.SocketTimeoutException
                    ? PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT : PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, tipo);
        }

        /** La primera respuesta del sitio. Si el navegador ya estaba abierto y no contesta, quedó con una conexión muerta (pasa al volver la red): se abre otro. */
        private byte[] respuesta() throws IOException {
            long t0 = android.os.SystemClock.uptimeMillis(), desde = pw.lista ? t0 : -1;
            for (;;) {
                byte[] b;
                try { b = p.cola.poll(500, TimeUnit.MILLISECONDS); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new InterruptedIOException(); }
                long t = android.os.SystemClock.uptimeMillis();
                if (b != null) { if (t - t0 > 3000) Log.i(TAG, "respuesta lenta: " + (t - t0) + " ms"); if (b == CABECERA) pw.paciente = false; return b; }
                if (desde < 0 && pw.lista) desde = t;
                // recién renovado se le da más tiempo: puede ser que el sitio sea lento y no que esté muerto
                if (desde < 0 ? t - t0 < ARRANQUE_MS : t - desde < (pw.paciente ? ESPERA_MS : RESPUESTA_MS)) continue;
                if (desde < 0) throw new java.net.SocketTimeoutException("El navegador todavía no abre");   // sigue abriendo: sirve para el próximo intento
                Log.w(TAG, "sin respuesta en " + (t - t0) + " ms");
                final PuenteWeb x = pw; final WebView malo = pw.web; MAIN.post(() -> x.renovar(malo));
                throw new java.net.SocketTimeoutException("El sitio no contesta");
            }
        }

        private byte[] sacar() throws IOException {
            byte[] b;
            try { b = p.cola.poll(ESPERA_MS, TimeUnit.MILLISECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new InterruptedIOException(); }
            if (b == null) throw new java.net.SocketTimeoutException("El sitio dejó de mandar datos");
            if (b.length > 0) {
                long q = p.pendiente.addAndGet(-b.length);
                if (p.frenado && q < FRENO / 2) { p.frenado = false; pw.js("seguir(" + id + ")"); }
            }
            return b;
        }

        /** Deja un trozo con datos en «trozo»; false si terminó. */
        private boolean llenar() throws IOException {
            while (trozo == null || usado >= trozo.length) {
                byte[] b = sacar();
                if (b == FIN) {
                    p.cola.add(FIN);
                    if (p.error != null) throw new IOException(p.error);
                    return false;
                }
                trozo = b; usado = 0;
            }
            return true;
        }

        private void saltar(long n) throws IOException {
            while (n > 0) {
                if (!llenar()) throw new IOException("El archivo es más corto de lo esperado");
                int k = (int) Math.min(n, trozo.length - usado);
                usado += k; n -= k;
            }
        }

        @Override public int read(byte[] out, int off, int len) throws HttpDataSourceException {
            if (len == 0) return 0;
            if (quedan == 0) return C.RESULT_END_OF_INPUT;
            try {
                if (!llenar()) {
                    if (quedan != C.LENGTH_UNSET) throw new java.io.EOFException("Llegó incompleto");
                    return C.RESULT_END_OF_INPUT;
                }
            } catch (IOException e) { throw falla(e, HttpDataSourceException.TYPE_READ); }
            int k = Math.min(len, trozo.length - usado);
            if (quedan != C.LENGTH_UNSET) k = (int) Math.min(k, quedan);
            System.arraycopy(trozo, usado, out, off, k);
            usado += k;
            if (quedan != C.LENGTH_UNSET) quedan -= k;
            bytesTransferred(k);
            return k;
        }

        private void soltar() {
            if (p == null) return;
            if (pw.pedidos.remove(id) != null) pw.js("cortar(" + id + ")");
            p = null; trozo = null; usado = 0;
            MAIN.post(pw::ocioso);
        }

        @Override public void close() {
            soltar();
            if (abierto) { abierto = false; transferEnded(); }
        }

        @Override public Uri getUri() { return spec == null ? null : spec.uri; }
        @Override public int getResponseCode() { return p == null || p.estado == 0 ? -1 : p.estado; }
        @Override public Map<String, List<String>> getResponseHeaders() {
            if (p == null || p.tipo == null || p.tipo.isEmpty()) return Collections.emptyMap();
            return Collections.singletonMap("Content-Type", Collections.singletonList(p.tipo));
        }
        @Override public void setRequestProperty(String n, String v) { }
        @Override public void clearRequestProperty(String n) { }
        @Override public void clearAllRequestProperties() { }
    }
}
