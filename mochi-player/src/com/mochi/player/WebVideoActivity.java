package com.mochi.player;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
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
    private boolean enVideo, pagina;
    private View pantallaCompleta;
    private WebChromeClient.CustomViewCallback salirCompleta;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        video = getIntent().getStringExtra("url");
        titulo = getIntent().getStringExtra("title");
        pagina = getIntent().getBooleanExtra("pagina", false);   // la página del capítulo, con su propio reproductor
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
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri x = r.getUrl();   // la página completa solo se queda en el sitio del video
                String h = x.getHost() == null ? "" : x.getHost().toLowerCase(java.util.Locale.ROOT);
                return !("https".equals(x.getScheme()) && (h.equals(host) || h.endsWith("." + host)));
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (enVideo || pagina) return;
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
            }
            @Override public void onHideCustomView() { salirDeCompleta(); }
        });
        setContentView(web);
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

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private void js(String code) { if (web != null && enVideo) web.evaluateJavascript("(function(){var v=document.getElementById('v');if(v){" + code + "}})()", null); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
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
    }

    @Override public void onBackPressed() {
        if (pantallaCompleta != null) { salirDeCompleta(); return; }
        if (pagina && web != null && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    private void aviso(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }

    @Override protected void onDestroy() {
        if (web != null) { web.stopLoading(); web.destroy(); web = null; }
        super.onDestroy();
    }
}
