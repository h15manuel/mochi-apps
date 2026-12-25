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
 * En esta pantalla, sin puente JavaScript (el de 5.0 vive aparte, en PuenteWeb, solo en una página propia), sin archivos, sin contenido mixto; la página completa no puede navegar a otros sitios.
 * Solo la abre el propio reproductor (exported=false).
 */
public class WebVideoActivity extends Activity {
    private WebView web;
    private String video, host, titulo;
    private volatile boolean enVideo, pagina, sinNativo;
    // 4.5: «directo»: el .m3u8 que pidió la página se ve en nuestra página mínima, dentro del mismo navegador. Si falla, se vuelve a la página.
    private volatile boolean yaDirecto;
    private String paginaUrl;
    private boolean avanzo, monitor;
    private int esperas;
    private android.widget.TextView fps;
    private long cuadrosAntes = -1, horaAntes;
    private volatile boolean yaProbado;   // se lee y escribe fuera del hilo principal (shouldInterceptRequest)
    private boolean extraer = true;    // 4.5: ¿intentar sacar el stream de la página para el reproductor nativo? (apagable)
    private boolean videoAlcanzable;   // en modo página: ¿hay un <video> del mismo origen que puedo controlar por JS?
    // 4.5: puntero (como en EmbedActivity) y «modo control»; mantener OK cambia entre los dos
    private android.widget.FrameLayout raiz;
    private EmbedActivity.Pointer puntero;
    private float px, py;
    private boolean modoPuntero = true, eligio, okLargo;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    // 4.5: el reproductor de AnimeAV1 (JW Player, en un iframe de zilla) se maneja con el teclado: TAB le da el foco,
    // ESPACIO parte o pausa y las flechas adelantan o atrasan. Un toque no sirve: lo recibe una capa de publicidad.
    private boolean teclado, conFoco, partio, okBajo;
    private View tapa;                 // «Cargando el capítulo…», hasta que el video parte
    private final Runnable partir = () -> { if (!partio) { partio = true; alternar(); } h.postDelayed(this::quitarTapa, 3000); };
    private final Runnable cansado = () -> { if (tapa != null) { quitarTapa(); aviso("Si no parte solo, presiona OK"); } };
    private final Runnable okSostenido = () -> { okLargo = true; eligio = true; ponerModo(!modoPuntero); };
    private View pantallaCompleta;
    private WebChromeClient.CustomViewCallback salirCompleta;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);   // corre en su propio proceso: sin esto, el panel salía sin la letra ni la escala de la app
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        video = getIntent().getStringExtra("url");
        titulo = getIntent().getStringExtra("title");
        pagina = getIntent().getBooleanExtra("pagina", false);   // la página del capítulo, con su propio reproductor
        desde = getIntent().getLongExtra("pos", 0) / 1000.0;
        sinNativo = getIntent().getBooleanExtra("sin_nativo", false);   // ya se probó el reproductor nativo y falló con Cloudflare: quedarse en el navegador
        extraer = getIntent().getBooleanExtra("extraer", true);   // 4.5: el interruptor de «extraer el video de la página» (lo decide el reproductor)
        Uri u = video == null ? null : Uri.parse(video);
        if (u == null || !"https".equals(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null) { finish(); return; }
        host = u.getHost().toLowerCase(java.util.Locale.ROOT);

        long dormir = getIntent().getLongExtra("dormir_ms", 0);   // el temporizador para dormir también vale aquí
        if (dormir > 0) h.postDelayed(this::finish, dormir);
        web = new WebView(this);
        if (android.os.Build.VERSION.SDK_INT >= 26) web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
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
                if (pagina && h != null && esReproductorConTeclado(h.toLowerCase(java.util.Locale.ROOT))) {
                    String ruta = x.getPath() == null ? "" : x.getPath();
                    final boolean nuevo = ruta.startsWith("/play/"), video = ruta.startsWith("/segs/");   // reproductor de otro capítulo / trozos del video
                    runOnUiThread(() -> pidioReproductor(nuevo, video));
                }
                // 4.5: en modo página, si veo el stream real que carga el reproductor del sitio, lo mando a NUESTRO reproductor.
                // Pero NO en sitios que protegen los segmentos con Cloudflare (p. ej. AnimeAV1): ahí el nativo da 403 y solo
                // provoca rebotes; mejor quedarse en el navegador. Se puede apagar del todo con el interruptor «extraer».
                if (sinOlfato(h)) return null;
                if (pagina && !yaDirecto && esStream(x) && (!extraer || sinNativo || soloNavegador(host) || soloNavegador(h))) {
                    yaDirecto = true;
                    runOnUiThread(() -> directo(x));
                    return null;
                }
                if (pagina && extraer && !soloNavegador(h) && !soloNavegador(host) && !sinNativo && !yaProbado && esStream(x)) olfateado(x, r.getRequestHeaders());
                return null;
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (pagina) {
                    String tp = v.getTitle() == null ? "" : v.getTitle().toLowerCase(java.util.Locale.ROOT);
                    if (tp.contains("just a moment") || tp.contains("un momento") || tp.contains("attention")) { quitarTapa(); return; }   // la casilla la marca la persona, con el puntero
                    agrandarReproductor();
                    if (!soloNavegador(host)) h.postDelayed(WebVideoActivity.this::quitarTapa, 3000);   // una página cualquiera: que se vea (y que el puntero sirva) aunque el video no parta
                    return;
                }
                if (enVideo || buscando) return;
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
                if (enVideo && "MOCHI_ERR".equals(t)) fallo();
            }
            // el reproductor de la página pide pantalla completa
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (pantallaCompleta != null) { cb.onCustomViewHidden(); return; }
                pantallaCompleta = view; salirCompleta = cb;
                raiz.addView(view, 1, new android.widget.FrameLayout.LayoutParams(-1, -1));   // encima de la página, debajo del puntero
                view.setFocusableInTouchMode(true); view.requestFocus();
            }
            @Override public void onHideCustomView() { salirDeCompleta(); }
            // Canal de vuelta del controlador (sin puente JavaScript): la página avisa si hay un <video> alcanzable.
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage m) {
                String t = m == null ? null : m.message();
                if (t != null && t.startsWith("MOCHIVID:")) {
                    videoAlcanzable = t.startsWith("MOCHIVID:1");
                    if (pagina && modoPuntero && !eligio && t.endsWith(" listo")) { modoPuntero = false; puntero.setVisibility(View.GONE); }   // ya está el reproductor
                }
                return true;
            }
        });
        raiz = new android.widget.FrameLayout(this);
        raiz.setBackgroundColor(Color.BLACK);
        raiz.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        puntero = new EmbedActivity.Pointer(this);
        raiz.addView(puntero, new android.widget.FrameLayout.LayoutParams(dp(26), dp(26)));
        puntero.setVisibility(pagina ? View.VISIBLE : View.GONE);
        monitor = Preferencias.monitor(this);
        ponerTapa();
        setContentView(raiz);
        raiz.post(() -> { px = raiz.getWidth() / 2f; py = raiz.getHeight() / 2f; moverPuntero(0, 0, 0); });
        web.requestFocus(View.FOCUS_DOWN);
        if (pagina) web.loadUrl(video);   // la página tal cual, como en Chrome
        else web.loadUrl("https://" + host + "/");   // primero el sitio: Cloudflare revisa al navegador
    }

    /** La página pidió su lista HLS: se ve en nuestra página mínima, sin la web, su publicidad ni su reproductor detrás. */
    private void directo(Uri x) {
        if (web == null || !pagina) return;
        paginaUrl = video;
        pagina = false; teclado = false; videoAlcanzable = false;
        h.removeCallbacks(partir);
        puntero.setVisibility(View.GONE);
        salirDeCompleta();
        video = x.toString();
        host = x.getHost().toLowerCase(java.util.Locale.ROOT);
        audios.clear(); audio = null; inicio = desde; ultima = desde; desde = 0;
        if (!esReproductorConTeclado(host)) { mostrarVideo(); return; }
        // AnimeAV1 publica en la misma página el capítulo subtitulado (SUB) y, si existe, doblado (DUB)
        buscando = true;
        final Runnable espera = () -> { if (buscando && web != null) { buscando = false; mostrarVideo(); } };
        h.postDelayed(espera, 3000);
        web.evaluateJavascript("(function(){var r={},s=document.scripts;for(var i=0;i<s.length;i++){var t=s[i].textContent,k=t.indexOf('embeds:{');if(k<0)continue;"
                + "var f=t.indexOf('downloads:',k);t=t.substring(k,f<0?t.length:f);['SUB','DUB'].forEach(function(n){var m=new RegExp(n+':\\\\[([^\\\\]]*)').exec(t);"
                + "var u=m&&/player\\.zilla-networks\\.com\\/play\\/([0-9a-f]{32})/.exec(m[1]);if(u)r[n]=u[1];});}return r})()", r -> {
            if (web == null || !buscando) return;
            buscando = false; h.removeCallbacks(espera);
            try {
                JSONObject o = new JSONObject(r);
                for (String k : new String[] { "SUB", "DUB" }) {
                    String id = o.optString(k);
                    if (!id.matches("[0-9a-f]{32}")) continue;
                    audios.put(k, "https://player.zilla-networks.com/m3u8/" + id);
                    if (video.contains(id)) audio = k;
                }
            } catch (Exception ignored) { }
            if (audio == null) audios.clear();   // la página ya va en otro capítulo: esos enlaces no son de este
            String quiero = Preferencias.audio(this, "av1_audio"); if (quiero.isEmpty()) quiero = Preferencias.SUB;
            if (audio != null && audios.containsKey(quiero)) { audio = quiero; video = audios.get(quiero); }
            mostrarVideo();
            if (audios.size() > 1) aviso(nombreAudio(audio) + " · ↓ para cambiar");
            else if ("DUB".equals(quiero) && "SUB".equals(audio)) aviso("Este capítulo no está doblado: va subtitulado");
        });
    }

    // ---------------------------------------------------------------- 4.6: audio y opciones

    private final java.util.LinkedHashMap<String, String> audios = new java.util.LinkedHashMap<>();
    private String audio;          // SUB o DUB: lo que se está viendo
    private boolean buscando;      // leyendo los audios de la página, antes de abrir el video
    private double ultima;         // último punto visto
    private double inicio, desde;  // desde: segundos donde iba el reproductor nativo al rendirse.
    // al cambiar de audio, se sigue en el mismo punto
    private android.widget.LinearLayout opciones;

    static String nombreAudio(String a) { return "DUB".equals(a) ? "Doblado al español" : "Japonés con subtítulos"; }

    /** Cambia entre subtitulado y doblado en el mismo punto, y lo recuerda para los próximos capítulos. */
    private void cambiarAudio(String a) {
        String u = audios.get(a);
        if (u == null || a.equals(audio) || web == null) return;
        web.evaluateJavascript("(function(){var v=document.getElementById('v');return v?v.currentTime:0})()", r -> {
            if (web == null || !enVideo) return;
            double t = 0;
            try { t = Double.parseDouble(r); } catch (Exception ignored) { }
            inicio = Math.max(0, avanzo && t > 1 ? t : ultima);   // aún cargando: vale el punto de antes
            Preferencias.ponerAudio(this, "av1_audio", a);
            audio = a; video = u;
            ponerTapa();
            mostrarVideo();
            aviso(nombreAudio(a));
        });
    }

    private void abrirOpciones() {
        cerrarOpciones();
        opciones = new android.widget.LinearLayout(this);
        opciones.setOrientation(android.widget.LinearLayout.VERTICAL);
        opciones.setPadding(dp(14), dp(16), dp(14), dp(14));
        opciones.setBackground(Ui.panel(Ui.R_XL));
        android.widget.TextView t = Ui.title(this, "Opciones", Ui.TITLE);
        t.setPadding(dp(10), 0, 0, dp(10));
        opciones.addView(t);
        for (final String a : audios.keySet()) opcion((a.equals(audio) ? "✓  " : "") + nombreAudio(a), () -> cambiarAudio(a));
        opcion((monitor ? "✓  " : "") + "Ver datos sobre el video", () -> { if (Preferencias.ponerMonitor(this, !monitor)) monitor = Preferencias.monitor(this); });
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(dp(360), -2, android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        lp.rightMargin = dp(28);
        raiz.addView(opciones, lp);
        opciones.getChildAt(1).requestFocus();
    }
    private void opcion(String s, final Runnable r) {
        final boolean on = s.startsWith("✓  ");
        final int color = Ui.ON_SURFACE, fondo = on ? Ui.ELEGIDO : Ui.FILA;
        final android.widget.TextView b = Ui.label(this, on ? s.substring(3) : s, Ui.BODY, color);
        b.setTypeface(Ui.medium); b.setIncludeFontPadding(false);
        b.setGravity(android.view.Gravity.CENTER_VERTICAL);
        b.setPadding(dp(16), dp(13), dp(16), dp(13));
        if (on) Ui.lead(b, Ui.Icon.CHECK, 18);
        final android.graphics.drawable.GradientDrawable g = Ui.box(fondo, Ui.R_L);
        b.setBackground(g);
        Ui.focus(b, g, fondo, Ui.R_L, Ui.R_L, Ui.SCALE_ROW, new android.widget.TextView[] { b }, new int[] { color });
        b.setOnClickListener(v -> { cerrarOpciones(); r.run(); });
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(3), 0, dp(3));
        opciones.addView(b, lp);
    }
    private boolean cerrarOpciones() {
        if (opciones == null) return false;
        raiz.removeView(opciones); opciones = null;
        if (web != null) web.requestFocus(View.FOCUS_DOWN);
        return true;
    }

    /** El título que venía, o el de la página. */
    private String nombre() {
        if (titulo != null && !titulo.isEmpty()) return titulo;
        String t = web == null || web.getTitle() == null ? "" : web.getTitle().trim();
        return t.isEmpty() || t.contains("://") ? titulo : t.length() > 110 ? t.substring(0, 109).trim() + "…" : t;
    }
    /** 5.6: viendo en la página del sitio: por dónde va, para «Seguir viendo» (si el video se alcanza a leer). */
    private final Runnable anotar = new Runnable() { @Override public void run() {
        if (web == null || !pagina) return;
        web.evaluateJavascript("(function(){var v=window.__mochiFind&&window.__mochiFind();if(v&&v.paused&&!window.__mochiPartio){window.__mochiPartio=1;v.play().catch(function(){})}return v?[v.currentTime,isFinite(v.duration)?v.duration:0]:null})()", r -> {
            if (web == null || !pagina) return;
            try {
                org.json.JSONArray a = new org.json.JSONArray(r);
                if (a.getDouble(0) > 1) { quitarTapa(); setResult(RESULT_OK, new Intent().putExtra("titulo", nombre()).putExtra("pos", (long) (a.getDouble(0) * 1000)).putExtra("dur", (long) (a.getDouble(1) * 1000))); }
            } catch (Exception ignored) { }
            h.removeCallbacks(this); h.postDelayed(this, 3000);
        });
    } };

    /** El video directo no anduvo: si venía de una página, se vuelve a ella (con su propio reproductor). */
    private void fallo() {
        h.removeCallbacks(vigilar);
        cerrarOpciones();
        if ("DUB".equals(audio) && audios.containsKey("SUB")) {   // el doblado de este capítulo no anda: subtitulado, en el mismo punto
            audio = "SUB"; video = audios.get("SUB"); inicio = ultima;
            aviso("El doblado no abrió: va subtitulado");
            ponerTapa(); mostrarVideo();
            return;
        }
        if (paginaUrl == null) { aviso("Ni el navegador pudo abrir este video"); finish(); return; }
        video = paginaUrl; paginaUrl = null;
        host = Uri.parse(video).getHost().toLowerCase(java.util.Locale.ROOT);
        enVideo = false; pagina = true; conFoco = false; partio = false;
        if (fps != null) fps.setVisibility(View.GONE);
        ponerTapa();
        web.loadUrl(video);
    }

    /** Cada segundo: ¿ya parte? (quita la carga), ¿quedó pegado al empezar? (vuelve a la página), y el monitor de FPS. */
    private final Runnable vigilar = new Runnable() { @Override public void run() {
        if (web == null || !enVideo) return;
        web.evaluateJavascript("(function(){var v=document.getElementById('v');if(!v)return null;var q=v.getVideoPlaybackQuality(),b=v.buffered,e=0;"
                + "for(var i=0;i<b.length;i++)if(b.start(i)<=v.currentTime+0.5)e=b.end(i);"
                + "return [v.currentTime,q.totalVideoFrames,q.droppedVideoFrames,v.videoWidth,v.videoHeight,(v.duration&&e>=v.duration-1?-1:Math.max(0,e-v.currentTime)),v.paused?1:0,window.mc?mc.n:0,window.mc?(mc.s+(mc.t?Date.now()-mc.t:0))/1000:0,isFinite(v.duration)?v.duration:0]})()", r -> {
            if (web == null || !enVideo) return;
            try {
                org.json.JSONArray a = new org.json.JSONArray(r);
                if (avanzo && a.getDouble(0) > 1) {
                    ultima = a.getDouble(0);   // al cerrar, el reproductor lo guarda en «Seguir viendo»
                    setResult(RESULT_OK, new Intent().putExtra("titulo", nombre()).putExtra("pos", (long) (ultima * 1000)).putExtra("dur", (long) (a.optDouble(9, 0) * 1000)));
                }
                if (a.getDouble(0) > 0 && !avanzo) { avanzo = true; quitarTapa(); }
                pintarMonitor(a);
            } catch (Exception ignored) { }
            if (!avanzo && ++esperas > 20) { fallo(); return; }
            h.removeCallbacks(this); h.postDelayed(this, 1000);
        });
    } };

    private void pintarMonitor(org.json.JSONArray a) throws org.json.JSONException {
        long ahora = android.os.SystemClock.uptimeMillis(), total = a.getLong(1), perdidos = a.getLong(2), vistos = total - perdidos;
        double f = cuadrosAntes < 0 || ahora <= horaAntes ? 0 : (vistos - cuadrosAntes) * 1000.0 / (ahora - horaAntes);
        cuadrosAntes = vistos; horaAntes = ahora;
        if (!monitor) { if (fps != null) fps.setVisibility(View.GONE); return; }
        if (fps == null) { fps = PlayerActivity.vistaMonitor(this); raiz.addView(fps); }
        fps.setVisibility(View.VISIBLE);
        fps.setText(PlayerActivity.textoMonitor(f, total, perdidos, a.getInt(3), a.getInt(4), a.getDouble(5), a.getInt(6) == 1, Cortes.texto(a.optInt(7), a.optDouble(8, 0))));
    }

    private void mostrarVideo() {
        enVideo = true; avanzo = false; esperas = 0; cuadrosAntes = -1;
        h.removeCallbacks(vigilar); h.postDelayed(vigilar, 1000);
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>" + esc(titulo == null ? "Mochi" : titulo) + "</title>"
                + "<style>html,body{margin:0;height:100%;background:#000}video{width:100%;height:100%;object-fit:contain}</style></head>"
                + "<body><video id=v autoplay playsinline controls src=\"" + esc(video).replace("\"", "%22") + "\"></video>"
                + "<script>var v=document.getElementById('v');v.onerror=function(){document.title='MOCHI_ERR'};"
                // cortes: se queda esperando datos cuando ya venía avanzando (partir y adelantar no cuentan)
                + "var mc={n:0,s:0,t:0,p:0};v.onseeking=function(){mc.p=Date.now()+4000};"
                + "v.onwaiting=function(){if(!mc.t&&v.currentTime>1&&Date.now()>mc.p){mc.t=Date.now();mc.n++}};"
                + "v.onplaying=function(){if(!mc.p)mc.p=Date.now()+4000;if(mc.t){mc.s+=Date.now()-mc.t;mc.t=0}};"
                + (inicio > 5 ? "v.addEventListener('loadedmetadata',function(){v.currentTime=" + Math.floor(inicio) + "},{once:true});" : "")
                + "v.play().catch(function(){});</script>"
                + "</body></html>";
        inicio = 0;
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

    /**
     * Sitios que protegen los segmentos del video con Cloudflare: el reproductor nativo siempre recibe 403, así que no se
     * intenta extraer el stream (evita rebotes) y se ve directo en el navegador de Mochi, que sí pasa la revisión.
     */
    static final String[] SOLO_NAVEGADOR = { "animeav1.com", "zilla-networks.com" };
    static boolean soloNavegador(String h) {
        if (h == null) return false;
        for (String d : SOLO_NAVEGADOR) if (h.equals(d) || h.endsWith("." + d)) return true;
        return false;
    }

    /** 5.6: Facebook e Instagram piden la imagen y el sonido por separado: sacarles un solo mp4 deja el video mudo. Se ven en su página. */
    private boolean sinOlfato(String h) {
        return Enlace.red(host) != null || h != null && Enlace.enDominio(h.toLowerCase(java.util.Locale.ROOT), "fbcdn.net", "cdninstagram.com");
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
                    .putExtra("url", u).putExtra("title", nombre()).putExtra("position_ms", (long) (desde * 1000))
                    .putExtra("headers", hd.toString())
                    .putExtra("pagina_origen", video)   // la página, por si el stream falla con Cloudflare
                    .putExtra("no_history", getIntent().getBooleanExtra("no_history", false))   // un pedido sin rastro sigue sin rastro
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
        h.removeCallbacks(anotar); h.postDelayed(anotar, 3000);
        String js = "(function(){if(window.__mochiFull)return;window.__mochiFull=1;"
            // Busca el <video> más grande alcanzable: en el documento y en los iframes del MISMO origen (los de otro origen no se pueden leer).
            + "window.__mochiFind=function(){function all(d){var r=[];try{var vs=d.querySelectorAll('video');for(var i=0;i<vs.length;i++)r.push(vs[i]);}catch(e){}"
            + "try{var fr=d.querySelectorAll('iframe');for(var j=0;j<fr.length;j++){try{var cd=fr[j].contentDocument;if(cd)r=r.concat(all(cd));}catch(e){}}}catch(e){}return r;}"
            + "var vs=all(document),b=null,m=40000;for(var i=0;i<vs.length;i++){var r=vs[i].getBoundingClientRect();var a=r.width*r.height;if(a>m){m=a;b=vs[i];}}return b;};"
            // Controla ese video (play/pausa/avanzar/retroceder). Lo llama el control desde Java.
            + "window.__mochiDo=function(c){var v=window.__mochiFind();if(!v)return 'none';try{"
            + "if(c=='pp'){if(v.paused)v.play();else v.pause();}else if(c=='ff')v.currentTime+=10;else if(c=='rw')v.currentTime=Math.max(0,v.currentTime-10);"
            + "else if(c=='ff60')v.currentTime+=60;else if(c=='rw60')v.currentTime=Math.max(0,v.currentTime-60);}catch(e){}return 'ok';};"
            // Oculta lo que rodea al reproductor (hermanos de cada ancestro) para que la tele no lo dibuje; el iframe no se mueve ni se recarga
            + "var cur=null;function aislar(b){for(var p=b;p&&p!==document.body&&p.parentElement;p=p.parentElement){var s=p.parentElement.children;"
            + "for(var i=0;i<s.length;i++){var c=s[i];if(c!==p&&!/^(SCRIPT|STYLE|LINK)$/.test(c.tagName)&&!c.hasAttribute('data-mochi-off'))c.setAttribute('data-mochi-off','');}}}"
            + "function f(){if(cur&&cur.isConnected&&cur.hasAttribute('data-mochi')){if(cur.tagName==='IFRAME'){aislar(cur);if(document.activeElement!==cur)cur.focus();}return;}"
            + "document.querySelectorAll('[data-mochi-off]').forEach(function(e){e.removeAttribute('data-mochi-off');});"
            + "var b=null,m=40000;"
            + "document.querySelectorAll('iframe,video').forEach(function(e){var r=e.getBoundingClientRect();var a=r.width*r.height;if(a>m){m=a;b=e;}});"
            + "var o=document.querySelector('[data-mochi]');if(o&&o!==b&&b)o.removeAttribute('data-mochi');"
            + "if(b){b.setAttribute('data-mochi','1');b.setAttribute('allowfullscreen','');"
            // los ancestros con transform/filter/contain atrapan el position:fixed: se neutralizan
            + "for(var p=b.parentElement;p&&p.tagName!=='BODY';p=p.parentElement){p.style.setProperty('transform','none','important');p.style.setProperty('filter','none','important');p.style.setProperty('contain','none','important');}"
            + "var st=document.getElementById('mochi-full');if(!st){st=document.createElement('style');st.id='mochi-full';document.head.appendChild(st);}"
            + "st.textContent='html,body{overflow:hidden!important;background:#000!important}"
            + "[data-mochi-off]{display:none!important}[data-mochi]{position:fixed!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;"
            + "max-width:none!important;max-height:none!important;margin:0!important;border:0!important;z-index:2147483647!important;background:#000!important}';}"
            // Avisa a Java si hay <video> controlable por JS. Si no (reproductor de otro dominio), enfoca su iframe para que el control le llegue.
            + "var hasv=!!window.__mochiFind();"
            + "if(b&&(b.tagName!=='IFRAME'||/(^|\\.)zilla-networks\\.com$/.test((b.src.split('/')[2]||''))))cur=b;"
            + "console.log('MOCHIVID:'+(hasv?1:0)+(b?' listo':' espera'));"
            + "if(!hasv&&b&&b.tagName==='IFRAME'&&document.activeElement!==b){try{b.focus();}catch(e){}}}"   // cierra f()
            + "setInterval(f,1500);f();})()";
        web.evaluateJavascript(js, null);
    }

    /** Comando del controlador JS para una tecla del D-pad en modo página; null si la tecla no controla el video. */
    private static String comando(int k) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return "pp";
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: return "ff";
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_REWIND: return "rw";
            case KeyEvent.KEYCODE_DPAD_UP: return "ff60";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "rw60";
            default: return null;
        }
    }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private void js(String code) { if (web != null && enVideo) web.evaluateJavascript("(function(){var v=document.getElementById('v');if(v){" + code + "}})()", null); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private View destino() { return pantallaCompleta != null ? pantallaCompleta : web; }

    /** Puntero: las flechas lo mueven y OK hace clic. Control: OK pausa y ←/→ atrasan o adelantan. */
    private void ponerModo(boolean p) {
        modoPuntero = p;
        puntero.setVisibility(p ? View.VISIBLE : View.GONE);
        aviso(p ? "Puntero: las flechas lo mueven, OK hace clic (mantén OK para volver)" : "Control: OK pausa, ←/→ adelanta o atrasa (mantén OK para el puntero)");
    }

    private void moverPuntero(int dx, int dy, int rep) {
        float paso = dp(rep < 3 ? 14 : rep < 10 ? 28 : 48);
        px = Math.max(0, Math.min(raiz.getWidth() - 1, px + dx * paso));
        py = Math.max(0, Math.min(raiz.getHeight() - 1, py + dy * paso));
        puntero.setTranslationX(px - dp(13)); puntero.setTranslationY(py - dp(13));
    }

    /** Un toque de verdad en la pantalla: también llega a un reproductor de otro dominio, sin leerlo. */
    private void tocar(float x, float y) {
        View d = destino();
        if (d == null) return;
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent a = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent b = android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, x, y, 0);
        a.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN); b.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        d.dispatchTouchEvent(a); d.dispatchTouchEvent(b);
        a.recycle(); b.recycle();
    }

    private void enviarTecla(int code) {
        View d = destino();
        if (d == null) return;
        long t = android.os.SystemClock.uptimeMillis();
        d.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        d.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
    }

    static boolean esReproductorConTeclado(String h) { return h.equals("zilla-networks.com") || h.endsWith(".zilla-networks.com"); }

    /** Da el foco al reproductor (una vez por capítulo) y parte o pausa. */
    private void alternar() {
        darFoco();
        h.postDelayed(() -> enviarTecla(KeyEvent.KEYCODE_SPACE), 150);
    }
    private void darFoco() {
        if (conFoco) return;
        conFoco = true;   // sin web.requestFocus(): sacaría el foco del iframe y el TAB se perdería
        enviarTecla(KeyEvent.KEYCODE_TAB);
    }

    /** El reproductor pidió algo a su sitio. Parte solo cuando ya está bajando el video, no antes (perdería la tecla). */
    private void pidioReproductor(boolean nuevo, boolean video) {
        if (web == null) return;
        teclado = true;
        if (nuevo) { conFoco = false; partio = false; h.removeCallbacks(partir); }
        if (!video || partio) return;
        h.removeCallbacks(partir);
        h.postDelayed(partir, 1200);
    }

    private void ponerTapa() {
        if (tapa != null) return;
        android.widget.LinearLayout l = new android.widget.LinearLayout(this);
        l.setOrientation(android.widget.LinearLayout.VERTICAL);
        l.setGravity(android.view.Gravity.CENTER);
        l.setBackgroundColor(Color.BLACK);
        l.addView(new android.widget.ProgressBar(this), dp(48), dp(48));
        android.widget.TextView t = new android.widget.TextView(this);
        t.setText((titulo == null || titulo.isEmpty() ? "" : titulo + "\n") + "Cargando el video…");
        t.setTextColor(Color.WHITE); t.setTextSize(16); t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(dp(24), dp(16), dp(24), 0);
        l.addView(t);
        tapa = l;
        raiz.addView(l, new android.widget.FrameLayout.LayoutParams(-1, -1));
        h.postDelayed(cansado, 30000);
    }
    private void quitarTapa() {
        h.removeCallbacks(cansado);
        if (tapa != null) { raiz.removeView(tapa); tapa = null; }
    }

    private void orden(String c) {
        if (teclado) darFoco();
        if (videoAlcanzable) { web.evaluateJavascript("window.__mochiDo&&window.__mochiDo('" + c + "')", null); return; }
        switch (c) {
            case "pp":
                if (teclado) { h.removeCallbacks(partir); partio = true; alternar(); break; }
                tocar(raiz.getWidth() / 2f, raiz.getHeight() / 2f); break;
            case "ff": enviarTecla(KeyEvent.KEYCODE_DPAD_RIGHT); break;
            case "rw": enviarTecla(KeyEvent.KEYCODE_DPAD_LEFT); break;
            case "ff60": enviarTecla(KeyEvent.KEYCODE_DPAD_UP); break;
            default: enviarTecla(KeyEvent.KEYCODE_DPAD_DOWN);
        }
    }

    private boolean teclaPagina(KeyEvent e) {
        int k = e.getKeyCode();
        boolean baja = e.getAction() == KeyEvent.ACTION_DOWN;
        if (tapa != null && (comando(k) != null || k == KeyEvent.KEYCODE_NUMPAD_ENTER)) return true;   // todavía carga: parte solo
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (baja) { if (e.getRepeatCount() == 0) { okBajo = true; okLargo = false; h.removeCallbacks(okSostenido); h.postDelayed(okSostenido, 600); } }
            else {
                h.removeCallbacks(okSostenido);
                if (okBajo && !okLargo) { if (modoPuntero) tocar(px, py); else orden("pp"); }
                okLargo = false; okBajo = false;
            }
            return true;
        }
        String c = comando(k);
        if (c == null && (k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE)) c = "pp";
        if (c == null) return false;
        int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (!baja) return true;
        if (modoPuntero && (dx != 0 || dy != 0)) moverPuntero(dx, dy, e.getRepeatCount());
        else if (e.getRepeatCount() == 0 || c.equals("ff") || c.equals("rw")) orden(c);
        return true;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (pagina && web != null && teclaPagina(e)) return true;
        if (opciones != null) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_MENU) { if (e.getAction() == KeyEvent.ACTION_UP) cerrarOpciones(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (enVideo && (e.getKeyCode() == KeyEvent.KEYCODE_MENU || e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN)) {
            // al soltar: si se abriera al bajar la tecla, el mismo toque movería la selección
            if (e.getAction() == KeyEvent.ACTION_UP) abrirOpciones();
            return true;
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
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private void salirDeCompleta() {
        if (pantallaCompleta == null) return;
        raiz.removeView(pantallaCompleta);
        pantallaCompleta = null;
        if (salirCompleta != null) salirCompleta.onCustomViewHidden();
        salirCompleta = null;
        web.requestFocus(View.FOCUS_DOWN);
    }

    @Override protected void onPause() { super.onPause(); if (web != null) web.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    /** Al salir de la app se cierra, para que no quede sonando atrás (igual que EmbedActivity). */
    @Override protected void onStop() { super.onStop(); h.removeCallbacksAndMessages(null); if (!isFinishing()) finish(); }

    @Override public void onBackPressed() {
        if (cerrarOpciones()) return;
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
