package com.casita.player;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * La portada de muvix.cl arma la lista de películas con JavaScript después de cargar: el HTML que manda el servidor
 * viene sin películas. Esto la abre en un WebView invisible (sin imágenes, solo muvix.cl), espera a que aparezcan
 * las películas y entrega el HTML ya armado, igual al que guarda el navegador. Se destruye al terminar.
 */
final class MuvixRender {
    private MuvixRender() { }

    private static boolean suffixDone;

    static final String HOME_COUNT = "(function(){return document.querySelectorAll('#home-now-showing .movie-container').length+','+"
            + "document.querySelectorAll('#home-coming-soon .movie-container').length;})()";
    static final String DETAIL_COUNT = "(function(){return document.querySelectorAll('a.session-time').length+',0';})()";

    /** Espera (fuera del hilo principal) el HTML armado de la portada. Lanza una excepción con el motivo si no se pudo. */
    static String homeHtml(final Context c, long timeoutMs) throws Exception { return html(c, MuvixParse.BASE + "/Browsing", HOME_COUNT, timeoutMs); }

    /** Igual, para cualquier página de muvix.cl; countJs devuelve «n,m» (n: lo que tiene que aparecer). */
    static String html(final Context c, final String url, final String countJs, long timeoutMs) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("no en el hilo principal");
        final CountDownLatch done = new CountDownLatch(1);
        final String[] out = new String[2];
        final Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> render(c.getApplicationContext(), url, countJs, timeoutMs - 3000, (html, err) -> { out[0] = html; out[1] = err; done.countDown(); }));
        if (!done.await(timeoutMs, TimeUnit.MILLISECONDS)) throw new Exception("muvix.cl tardó demasiado");
        if (out[0] == null) throw new Exception(out[1] == null ? "muvix.cl no armó la cartelera" : out[1]);
        return out[0];
    }

    interface Cb { void done(String html, String err); }

    @SuppressLint("SetJavaScriptEnabled")
    private static void render(Context c, final String url, final String countJs, final long budget, final Cb cb) {
        // El reproductor de BingeAPI usa WebView en otro proceso (:web); este proceso usa su propia carpeta de datos.
        if (Build.VERSION.SDK_INT >= 28 && !suffixDone) {
            try { WebView.setDataDirectorySuffix("cine"); } catch (Exception ignored) { }
            suffixDone = true;
        }
        final WebView w;
        try { w = new WebView(c); } catch (Throwable e) { cb.done(null, "No hay WebView en este equipo"); return; }
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] finished = { false };
        final Runnable[] poll = new Runnable[1];
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadsImagesAutomatically(false);
        s.setBlockNetworkImage(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        final long start = System.currentTimeMillis();
        final int[] last = { -1 }, stable = { 0 };
        final boolean[] started = { false }, picked = { false };
        final Runnable startPoll = () -> { if (!started[0]) { started[0] = true; h.postDelayed(poll[0], 600); } };
        poll[0] = () -> {
            if (finished[0]) return;
            w.evaluateJavascript(countJs, v -> {
                if (finished[0]) return;
                String r = v == null ? "" : v.replace("\"", "");
                int now = 0, soon = 0;
                try { String[] p = r.split(","); now = Integer.parseInt(p[0]); soon = Integer.parseInt(p[1]); } catch (Exception ignored) { }
                int total = now + soon;
                // si a los 6 s no hay nada, puede que pida elegir cine: se elige Talca, como haría una persona
                if (now == 0 && !picked[0] && System.currentTimeMillis() - start > 6000) {
                    picked[0] = true;
                    w.evaluateJavascript("(function(){var l=document.querySelectorAll('.dropdown-item');for(var i=0;i<l.length;i++){"
                            + "if(l[i].textContent.indexOf('Talca')>=0){l[i].click();break;}}var b=document.getElementById('btnSelectCinema');if(b)b.click();})()", null);
                }
                stable[0] = total > 0 && total == last[0] ? stable[0] + 1 : 0;
                last[0] = total;
                boolean timeUp = System.currentTimeMillis() - start > Math.min(25000, budget);
                if ((now > 0 && stable[0] >= 2) || (timeUp && total > 0)) {
                    w.evaluateJavascript("document.documentElement.outerHTML", html -> {
                        if (finished[0]) return;
                        finished[0] = true;
                        String text = null;
                        try { text = new org.json.JSONArray("[" + html + "]").getString(0); } catch (Exception ignored) { }
                        destroy(w);
                        cb.done(text, text == null ? "No pude copiar la página" : null);
                    });
                } else if (timeUp) {
                    finished[0] = true;
                    destroy(w);
                    cb.done(null, "muvix.cl no mostró películas");
                } else h.postDelayed(poll[0], 800);
            });
        };
        w.setWebViewClient(new WebViewClient() {
            /** Solo se queda en muvix.cl. */
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !"muvix.cl".equals(r.getUrl().getHost()); }
            @Override public void onPageFinished(WebView v, String u) { startPoll.run(); }
        });
        w.loadUrl(url);
        // por si la página nunca termina de cargar
        h.postDelayed(startPoll, 8000);
    }

    private static void destroy(WebView w) {
        try { w.stopLoading(); w.loadUrl("about:blank"); w.destroy(); } catch (Throwable ignored) { }
    }
}
