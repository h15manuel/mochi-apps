package com.mochi.player;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import org.json.JSONObject;

/**
 * 4.4: «Verlo en el navegador de Mochi». Para videos que el sitio protege con Cloudflare: el reproductor normal recibe
 * 403, pero un navegador de verdad pasa la revisión (como Chrome con FetchV). Aquí el WebView abre primero el sitio
 * (Cloudflare revisa al navegador como siempre; si pide marcar una casilla, se marca con el control) y después
 * reproduce el video en un &lt;video&gt; de una página mínima en ese mismo sitio.
 * No se hace pasar por nada ni copia cookies a otro lado: es el navegador del sistema haciendo lo de siempre.
 * Sin puente JavaScript, sin archivos, sin contenido mixto; la página completa no puede navegar a otros sitios.
 * Solo la abre el propio reproductor (exported=false).
 */
public class WebVideoActivity extends Activity {
    private WebView web;
    private String video, host, titulo;
    private boolean enVideo, pagina, sinNativo, yaProbado;
    private View pantallaCompleta;
    private WebChromeClient.CustomViewCallback salirCompleta;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        video = getIntent().getStringExtra("url");
        titulo = getIntent().getStringExtra("title");
        pagina = getIntent().getBooleanExtra("pagina", false);   // la página del capítulo, con su propio reproductor
        sinNativo = getIntent().getBooleanExtra("sin_nativo", false);   // ya se probó el reproductor nativo y falló con Cloudflare: quedarse en el navegador
        Uri u = video == null ? null : Uri.parse(video);
        if (u == null || !"https".equals(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null) { finish(); return; }
        host = u.getHost().toLowerCase(java.util.Locale.ROOT);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportZoom(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (!r.isForMainFrame()) return false;   // los iframes del reproductor cargan normal
                Uri x = r.getUrl();   // la página completa solo se queda en el sitio del video
                if (!"https".equals(x.getScheme())) return true;
                String h = x.getHost() == null ? "" : x.getHost().toLowerCase(java.util.Locale.ROOT);
                return !(h.equals(host) || h.endsWith("." + host));
            }
            // 4.4: publicidad y rastreadores fuera (lo que traba la tele); el video y la página cargan normal
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri x = r.getUrl();
                String h = x.getHost();
                if (h != null && esPublicidad(h.toLowerCase(java.util.Locale.ROOT)))
                    return new WebResourceResponse("text/plain", "utf-8", new java.io.ByteArrayInputStream(new byte[0]));
                // 4.4: en modo página, si veo el stream real que carga el reproductor del sitio, lo mando a NUESTRO reproductor
                if (pagina && !sinNativo && !yaProbado && esStream(x)) olfateado(x, r.getRequestHeaders());
                return null;
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (pagina) { agrandarReproductor(); return; }
                if (enVideo) return;
                String t = v.getTitle() == null ? "" : v.getTitle().toLowerCase(java.util.Locale.ROOT);
                // mientras Cloudflare revisa ("Just a moment…", "Attention Required") se espera; si pide casilla, se marca con el control
                if (t.contains("just a moment") || t.contains("un momento") || t.contains("attention") || t.contains("checking")) return;
                mostrarVideo();
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                aviso("El navegador se cerró por falta de memoria");
                finish();
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onReceivedTitle(WebView v, String t) {
                if (enVideo && "MOCHI_ERR".equals(t)) { aviso("Ni el navegador pudo abrir este video"); finish(); }
            }
            // el reproductor de la página pide pantalla completa
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (pantallaCompleta != null) { cb.onCustomViewHidden(); return; }
                pantallaCompleta = view; salirCompleta = cb;
                setContentView(view);
                view.setFocusableInTouchMode(true); view.requestFocus();
            }
            @Override public void onHideCustomView() { salirDeCompleta(); }
        });
        setContentView(web);
        web.requestFocus(View.FOCUS_DOWN);
        aviso(pagina ? "Abriendo la página en el navegador de Mochi (Atrás para salir)…" : "Abriendo en el navegador de Mochi…");
        if (pagina) web.loadUrl(video);   // la página tal cual, como en Chrome
        else web.loadUrl("https://" + host + "/");   // primero el sitio: Cloudflare revisa al navegador
    }

    private void mostrarVideo() {
        enVideo = true;
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>" + esc(titulo == null ? "Mochi" : titulo) + "</title>"
                + "<style>html,body{margin:0;height:100%;background:#000}video{width:100%;height:100%;object-fit:contain}</style></head>"
                + "<body><video id=v autoplay playsinline controls src=" + JSONObject.quote(video).replace("<", "%3C") + "></video>"
                + "<script>var v=document.getElementById('v');v.onerror=function(){document.title='MOCHI_ERR'};v.play().catch(function(){});</script>"
                + "</body></html>";
        web.loadDataWithBaseURL("https://" + host + "/", html, "text/html", "utf-8", null);
        web.requestFocus(View.FOCUS_DOWN);
    }

    /** Dominios de publicidad, ventanas emergentes y rastreo comunes (o un subdominio de ellos). */
    static final String[] PUBLICIDAD = {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com", "googletagmanager.com",
        "googletagservices.com", "adservice.google.com", "amazon-adsystem.com", "adnxs.com", "criteo.com", "criteo.net",
        "taboola.com", "outbrain.com", "popads.net", "popcash.net", "propellerads.com", "adsterra.com", "exoclick.com",
        "juicyads.com", "hilltopads.net", "onclickads.net", "adcash.com", "mgid.com", "revcontent.com", "zedo.com",
        "yandex.ru", "mc.yandex.ru", "hotjar.com", "clarity.ms", "scorecardresearch.com", "quantserve.com",
        "facebook.net", "disqus.com", "disquscdn.com", "histats.com", "statcounter.com", "a-ads.com", "coinzilla.com",
        "bidvertiser.com", "trafficstars.com", "tsyndicate.com", "clickadu.com", "adskeeper.com", "realsrv.com",
        "pemsrv.com", "dtscout.com", "dtscdn.com", "cloudfront-ads.com", "adform.net", "rubiconproject.com", "pubmatic.com",
        "openx.net", "smartadserver.com", "moatads.com", "2mdn.net", "ad.plus", "aclib.net", "acscdn.com"
    };
    static boolean esPublicidad(String h) {
        for (String d : PUBLICIDAD) if (h.equals(d) || h.endsWith("." + d)) return true;
        return false;
    }

    /** ¿La URL parece el video real (lista HLS o archivo)? Mira el path, sin cuenta de las query. */
    static boolean esStream(Uri x) {
        if (!"https".equals(x.getScheme())) return false;
        String p = x.getPath();
        if (p == null) return false;
        p = p.toLowerCase(java.util.Locale.ROOT);
        return p.endsWith(".m3u8") || p.endsWith(".mpd") || p.endsWith(".mp4") || p.contains("/m3u8/") || p.contains("/hls/");
    }

    /**
     * Detecté el stream que carga el reproductor del sitio. Lo paso a NUESTRO reproductor con el Referer/Origin que la
     * misma página ya mandó (información pública de la página, no un pase secreto). Si allá falla con Cloudflare, el
     * reproductor vuelve a esta página con sin_nativo=true y me quedo en el navegador.
     */
    private void olfateado(Uri stream, java.util.Map<String, String> cab) {
        yaProbado = true;
        final String u = stream.toString();
        final JSONObject hd = new JSONObject();
        try {
            if (cab != null) for (java.util.Map.Entry<String, String> e : cab.entrySet()) {
                String k = e.getKey();
                if (k != null && (k.equalsIgnoreCase("Referer") || k.equalsIgnoreCase("Origin"))) hd.put(k, e.getValue());
            }
            if (hd.length() == 0) hd.put("Referer", video);   // al menos la página del capítulo
        } catch (Exception ignored) { }
        runOnUiThread(() -> {
            if (web == null) return;
            Intent i = new Intent(this, PlayerActivity.class)
                    .putExtra("url", u).putExtra("title", titulo)
                    .putExtra("headers", hd.toString())
                    .putExtra("pagina_origen", video)   // la página, por si el stream falla con Cloudflare
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
            finish();
        });
    }

    /**
     * Pantalla completa sin pedir permiso al sitio: el reproductor más grande de la página (iframe o video) se estira a
     * toda la pantalla y lo demás se esconde. Un vigilante (setInterval) lo vuelve a aplicar si la página se rearma
     * (muchos sitios cambian de capítulo sin recargar). Solo cambia estilos de la página de afuera; no lee ni toca el video.
     */
    private void agrandarReproductor() {
        if (web == null) return;
        String js = "(function(){if(window.__mochiFull)return;window.__mochiFull=1;"
            + "function f(){var b=null,m=40000;"
            + "document.querySelectorAll('iframe,video').forEach(function(e){var r=e.getBoundingClientRect();var a=r.width*r.height;if(a>m){m=a;b=e;}});"
            + "var o=document.querySelector('[data-mochi]');if(o){if(o===b||!b)return;o.removeAttribute('data-mochi');}"
            + "if(!b)return;b.setAttribute('data-mochi','1');b.setAttribute('allowfullscreen','');"
            // los ancestros con transform/filter/contain atrapan el position:fixed: se neutralizan
            + "for(var p=b.parentElement;p&&p.tagName!=='BODY';p=p.parentElement){p.style.setProperty('transform','none','important');p.style.setProperty('filter','none','important');p.style.setProperty('contain','none','important');}"
            + "var st=document.getElementById('mochi-full');if(!st){st=document.createElement('style');st.id='mochi-full';document.head.appendChild(st);}"
            + "st.textContent='html,body{overflow:hidden!important;background:#000!important}"
            + "[data-mochi]{position:fixed!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;"
            + "max-width:none!important;max-height:none!important;margin:0!important;border:0!important;z-index:2147483647!important;background:#000!important}';}"
            + "f();setInterval(f,1500);})()";
        web.evaluateJavascript(js, null);
    }

    /** Un toque en la página a una fracción del ancho (0.5 = centro: play; 0.15/0.85: zonas de retroceso/avance de muchos reproductores). */
    private void tocar(float fx) {
        if (web == null) return;
        long t = SystemClock.uptimeMillis();
        float x = web.getWidth() * fx, y = web.getHeight() / 2f;
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        web.dispatchTouchEvent(down); web.dispatchTouchEvent(up);
        down.recycle(); up.recycle();
    }
    private void tocarDoble(float fx) { tocar(fx); if (web != null) web.postDelayed(() -> tocar(fx), 130); }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private void js(String code) { if (web != null && enVideo) web.evaluateJavascript("(function(){var v=document.getElementById('v');if(v){" + code + "}})()", null); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (pagina && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
            switch (e.getKeyCode()) {   // en modo página los toques caen en el reproductor del sitio (no se puede tocar su <video> de otro origen)
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE: tocar(0.5f); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: tocarDoble(0.85f); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_REWIND: tocarDoble(0.15f); return true;
            }
        }
        if (pagina && e.getAction() == KeyEvent.ACTION_UP && e.getRepeatCount() == 0) {
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE
                || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_MEDIA_REWIND) return true;
        }
        if (enVideo && e.getAction() == KeyEvent.ACTION_DOWN) {
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    js("if(v.paused)v.play();else v.pause();"); return true;
                case KeyEvent.KEYCODE_MEDIA_PLAY: js("v.play();"); return true;
                case KeyEvent.KEYCODE_MEDIA_PAUSE: js("v.pause();"); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: js("v.currentTime+=10;"); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_REWIND: js("v.currentTime=Math.max(0,v.currentTime-10);"); return true;
                case KeyEvent.KEYCODE_DPAD_UP: js("v.currentTime+=60;"); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: js("v.currentTime=Math.max(0,v.currentTime-60);"); return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private void salirDeCompleta() {
        if (pantallaCompleta == null) return;
        pantallaCompleta = null;
        if (salirCompleta != null) salirCompleta.onCustomViewHidden();
        salirCompleta = null;
        setContentView(web);
        web.requestFocus(View.FOCUS_DOWN);
    }

    @Override protected void onPause() { super.onPause(); if (web != null) web.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override public void onBackPressed() {
        if (pantallaCompleta != null) { salirDeCompleta(); return; }
        if (pagina && web != null && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    private void aviso(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }

    @Override protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            if (web.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) web.getParent()).removeView(web);
            web.destroy(); web = null;
        }
        super.onDestroy();
    }
}
