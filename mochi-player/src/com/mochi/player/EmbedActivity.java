package com.mochi.player;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;
import android.util.Rational;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * Abre un embed público de BingeAPI en un WebView a pantalla completa, manejable con el control.
 *
 * Como indica la documentación (bingeapi.com/docs), el embed va en un iframe con
 * allow="autoplay; fullscreen; picture-in-picture; encrypted-media", allowfullscreen y sin sandbox, dentro de una
 * página mínima propia. Esa página habla con el reproductor por su API de postMessage (play, pause, toggle, seek,
 * volume…) y recibe sus eventos (play, pause, time, buffering, serverchange, error); se los pasa a la app por un
 * canal de mensajes privado (WebMessagePort), que los iframes no ven.
 *
 * Qué hace y qué NO hace:
 * - Carga solo el URL de embed que arma {@link BingeApi} (dominio fijo bingeapi.st). Si llega otro, no abre nada.
 * - No lee, intercepta, copia ni guarda las direcciones de video (m3u8, MP4, DASH, segmentos) ni claves: el sitio
 *   reproduce como en un navegador. No hay shouldInterceptRequest, ni puente JavaScript, ni proxy.
 * - Una navegación de la página completa a otro dominio (redirecciones de publicidad, intent://) se bloquea, y las
 *   ventanas emergentes no se abren. Los iframes del propio embed cargan normalmente.
 *
 * Control: al empezar el video queda el «modo control» (OK pausa, ←/→ atrasa/adelanta 10 s, ↑ info, ↓ opciones);
 * MANTENER OK (o MENÚ) cambia al puntero (la cruceta lo mueve y OK hace clic, para los menús del reproductor:
 * subtítulos, calidad, servidor). Mantener OK funciona también con el control del teléfono (Google Home).
 * ↓ en modo control abre «Opciones» (servidor y subtítulos): recarga el embed con la nueva preferencia y el
 * reproductor retoma donde ibas. ▶❚❚ y ⏩/⏪ funcionan siempre. Atrás vuelve al catálogo. INICIO con un video puesto: imagen en imagen (PiP).
 *
 * Corre en su propio proceso (:web) para que el WebView no le quite memoria al reproductor.
 */
public final class EmbedActivity extends Activity {
    static final String TAG = "MochiEmbed";
    /** Contenido mixto HTTP en una página HTTPS: apagado. Encenderlo solo si el sitio lo necesita de verdad. */
    static final boolean ALLOW_MIXED_CONTENT = false;
    /** Origen de la página propia que contiene el iframe (no es un sitio real; solo identifica la página). */
    static final String HOST_PAGE = "https://mochi-player.casita/";

    static final String BINGE = "binge", LATIN = "latin";

    /**
     * src: «binge» o «latin». id/imdb/season/episode sirven para cambiar de fuente sin salir (episode 0 = película).
     */
    static void start(Context c, String src, String url, String title, String id, String imdb, int season, int episode, boolean subs, String server, String lang) {
        Intent i = new Intent(c, EmbedActivity.class).putExtra("url", url).putExtra("title", title).putExtra("src", src)
                .putExtra("id", id).putExtra("imdb", imdb).putExtra("season", season).putExtra("episode", episode)
                .putExtra("subs", subs).putExtra("server", server).putExtra("lang", lang)
                .putExtra("monitor", c.getSharedPreferences("p", 0).getBoolean("monitor", false));   // se lee en el proceso de la app
        c.startActivity(i);
    }

    String src = BINGE, mediaId, imdbId;
    boolean prefSubs = true;   // preferencias del catálogo: llegan en el Intent (este proceso no debe tocar el archivo «p»)
    String prefServer = BingeApi.HD, prefLang = "latino";
    int season, episode;

    boolean latin() { return LATIN.equals(src); }

    /** El URL es del sitio de la fuente en uso. */
    boolean own(Uri u) { return latin() ? PlayLatin.isOwn(u) : BingeApi.isOwn(u); }

    String nombre() { return latin() ? "PlayLatin" : "BingeAPI"; }

    String host() { return latin() ? PlayLatin.HOST : BingeApi.HOST; }

    final Handler h = new Handler(Looper.getMainLooper());
    FrameLayout root, fullHolder;
    WebView web;
    View customView;
    WebChromeClient.CustomViewCallback customCb;
    Pointer pointer;
    LinearLayout loadingBox, errorBox;
    TextView loadingText, errorText, hint, titleChip;
    String url, title;
    float cx, cy;
    boolean pointerMode = true, pageLoaded, playerReady, playing, userPicked;
    long lastMove;
    double posSec, durSec, vol = 1;
    android.webkit.WebMessagePort port;
    boolean okHeld;
    String serverNow;
    /** Mantener OK ~0,6 s: cambia de modo (por tiempo, así sirve aunque el control no mande repeticiones). */
    final Runnable okHold = () -> { okHeld = true; toggleMode(); };
    LinearLayout optsBox, optsList;
    long bufSince;

    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        url = getIntent().getStringExtra("url");
        title = getIntent().getStringExtra("title");
        String s0 = getIntent().getStringExtra("src");
        src = LATIN.equals(s0) ? LATIN : BINGE;
        mediaId = getIntent().getStringExtra("id");
        imdbId = getIntent().getStringExtra("imdb");
        prefSubs = getIntent().getBooleanExtra("subs", true);
        monitor = getIntent().getBooleanExtra("monitor", false);
        if (getIntent().hasExtra("server")) prefServer = getIntent().getStringExtra("server");
        if (getIntent().hasExtra("lang")) prefLang = getIntent().getStringExtra("lang");
        season = getIntent().getIntExtra("season", 0);
        episode = getIntent().getIntExtra("episode", 0);
        if (url == null || !own(Uri.parse(url))) { Log.w(TAG, "URL no permitido"); finish(); return; }
        if (latin()) url = PlayLatin.withControls(url, latinControls());
        buildUi();
        immersive();
        loadHost();
        h.postDelayed(stallCheck, 2000);
        h.post(medir);
    }

    // ---------------------------------------------------------------- interfaz

    TextView label(String s, float sp, int color) { return Ui.label(this, s, sp, color); }

    /** Botón tonal del sistema de diseño (mismo foco que en el resto de la app). */
    TextView button(String s, Runnable r) { return button(null, s, r, Ui.SECONDARY_CONTAINER, Ui.ON_SECONDARY_CONTAINER); }

    TextView button(String icon, String s, final Runnable r, int bgc, int fg) {
        final TextView t = label(s, Ui.BODY + 1, fg);
        t.setTypeface(Ui.medium); t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(icon != null ? 18 : 22), dp(12), dp(22), dp(12));
        t.setMinHeight(dp(44));
        if (icon != null) Ui.lead(t, icon, 20);
        GradientDrawable bg = Ui.box(bgc, 22);
        t.setBackground(bg);
        Ui.focus(t, bg, bgc, 22, 14, Ui.SCALE_BUTTON, new TextView[] { t }, new int[] { fg });
        t.setOnClickListener(v -> r.run());
        return t;
    }

    void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);       // autoplay
        s.setMixedContentMode(ALLOW_MIXED_CONTENT ? WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE : WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(true);                  // con onCreateWindow = false, las emergentes no se abren
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(true);
        // El de Android de siempre, sin la marca «wv» de WebView (algunos reproductores no cargan con ella).
        s.setUserAgentString(WebSettings.getDefaultUserAgent(this).replace("; wv)", ")"));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        // el motor de la página no se baja de prioridad cuando la tele necesita memoria
        if (Build.VERSION.SDK_INT >= 26) web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        fullHolder = new FrameLayout(this);
        fullHolder.setBackgroundColor(Color.BLACK);
        fullHolder.setVisibility(View.GONE);
        root.addView(fullHolder, new FrameLayout.LayoutParams(-1, -1));

        // cargando
        loadingBox = new LinearLayout(this);
        loadingBox.setGravity(Gravity.CENTER_VERTICAL);
        loadingBox.setPadding(dp(18), dp(10), dp(22), dp(10));
        GradientDrawable lb = new GradientDrawable(); lb.setColor(Ui.alpha(Ui.SURFACE_HIGH, 0xE6)); lb.setCornerRadius(dp(24));
        loadingBox.setBackground(lb);
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        loadingBox.addView(pb, new LinearLayout.LayoutParams(dp(26), dp(26)));
        loadingText = label("Cargando…", 14, PlayerActivity.TEXT);
        loadingText.setPadding(dp(12), 0, 0, 0);
        loadingBox.addView(loadingText);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        llp.setMargins(0, dp(22), dp(28), 0);
        root.addView(loadingBox, llp);

        titleChip = label(title == null ? "" : title, 14, PlayerActivity.TEXT);
        titleChip.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable tb = new GradientDrawable(); tb.setColor(Ui.alpha(Ui.BG, 0xCC)); tb.setCornerRadius(dp(20));
        titleChip.setBackground(tb);
        titleChip.setSingleLine(true);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tlp.setMargins(dp(28), dp(22), 0, 0);
        root.addView(titleChip, tlp);

        // error
        errorBox = new LinearLayout(this);
        errorBox.setOrientation(LinearLayout.VERTICAL);
        errorBox.setGravity(Gravity.CENTER_HORIZONTAL);
        errorBox.setPadding(dp(28), dp(24), dp(28), dp(22));
        GradientDrawable eb = Ui.panel(Ui.R_XL);
        errorBox.setBackground(eb);
        TextView et = Ui.title(this, "No se pudo abrir", Ui.TITLE_L);
        errorBox.addView(et);
        errorText = label("", 14, PlayerActivity.SUB);
        errorText.setGravity(Gravity.CENTER);
        errorText.setPadding(0, dp(8), 0, dp(16));
        errorText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        errorBox.addView(errorText);
        LinearLayout er = new LinearLayout(this);
        er.addView(button(Ui.Icon.REFRESH, "Reintentar", () -> { errorBox.setVisibility(View.GONE); loadHost(); }, Ui.PRIMARY, Ui.ON_PRIMARY));
        er.addView(button(null, "Otra fuente", () -> {
            String antes = src;
            switchTo(latin() ? BINGE : LATIN, prefLang);
            if (!antes.equals(src)) errorBox.setVisibility(View.GONE);
        }, Ui.SURFACE_HIGHEST, Ui.ON_SURFACE), conMargen());
        er.addView(button(null, "Ver la página", () -> { errorBox.setVisibility(View.GONE); web.requestFocus(); }, Ui.SURFACE_HIGHEST, Ui.ON_SURFACE), conMargen());
        TextView back = button(Ui.Icon.BACK, "Volver", this::finish, Ui.SECONDARY_CONTAINER, Ui.ON_SECONDARY_CONTAINER);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2); bp.leftMargin = dp(12);
        er.addView(back, bp);
        errorBox.addView(er);
        errorBox.setVisibility(View.GONE);
        root.addView(errorBox, new FrameLayout.LayoutParams(dp(720), -2, Gravity.CENTER));

        // ayuda breve y puntero
        hint = label("Cruceta: mover el puntero · OK: clic · mantén OK: modo control (↓ opciones) · Atrás: volver", 12, PlayerActivity.SUB);
        hint.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable hb = new GradientDrawable(); hb.setColor(Ui.alpha(Ui.BG, 0xCC)); hb.setCornerRadius(dp(18));
        hint.setBackground(hb);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hlp.bottomMargin = dp(20);
        root.addView(hint, hlp);
        h.postDelayed(() -> hint.animate().alpha(0f).setDuration(600).start(), 7000);

        buildOptions();

        pointer = new Pointer(this);
        root.addView(pointer, new FrameLayout.LayoutParams(dp(26), dp(26)));
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (cx == 0 && cy == 0) { cx = (r - l) / 2f; cy = (bt - t) / 2f; placePointer(); }
        });
        setContentView(root);
    }

    LinearLayout.LayoutParams conMargen() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.leftMargin = dp(12); return p;
    }

    /** La página propia: el iframe con el embed y el puente de postMessage (solo órdenes y eventos del reproductor). */
    void loadHost() {
        cortes.reiniciar();
        partioCarga = false; ultimoAvance = 0;
        h.removeCallbacks(noParte); h.postDelayed(noParte, 25000);
        h.removeCallbacks(kick1); h.removeCallbacks(kick2);   // eran del video anterior
        pageLoaded = false; playerReady = false;
        lastAdvance = 0; stallTries = 0; userPaused = false;
        if (port != null) { try { port.close(); } catch (Exception ignored) { } port = null; }
        String src = android.text.Html.escapeHtml(url);
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}"
                + "iframe{position:fixed;top:0;left:0;width:100%;height:100%;border:0}</style></head><body>"
                + "<iframe id=p src=\"" + src + "\" width='100%' height='100%' frameborder=0"
                + " allow='autoplay; fullscreen; picture-in-picture; encrypted-media' allowfullscreen></iframe>"
                + "<script>(function(){var f=document.getElementById('p'),port=null,ready=false,L=" + latin() + ";"
                // órdenes de la app al reproductor, con el formato de cada fuente
                + "window.addEventListener('message',function(e){"
                + "if(!port&&e.source===null&&e.data==='mochi'&&e.ports&&e.ports.length){port=e.ports[0];port.onmessage=function(m){"
                + "try{var c=JSON.parse(m.data);if(!ready)return;var o;"
                + "if(L){o={type:'playlatinsrc:command',command:String(c.c),args:(c.v!==undefined&&c.v!==null)?[c.v]:[]};}"
                + "else{o={source:'bingeapi_player_command',command:String(c.c)};if(c.v!==undefined&&c.v!==null)o.value=c.v;}"
                + "f.contentWindow.postMessage(o,'*');}catch(x){}};return;}"
                // eventos del reproductor: solo los que vienen del iframe del embed
                + "if(e.source!==f.contentWindow)return;var d=e.data,ev=null,info=null;"
                + "if(d&&d.source==='bingeapi_player'){ev=d.event;info=d.info;}"
                + "else if(d&&typeof d.type==='string'&&d.type.indexOf('playlatinsrc:')===0){ev=d.type.substring(13);"
                + "info=d.data!==undefined?d.data:(d.detail!==undefined?d.detail:(d.currentTime!==undefined?{currentTime:d.currentTime,duration:d.duration}:null));"
                + "if(info!==null&&typeof info==='object')info=JSON.stringify(info);}"
                + "if(ev===null)return;ready=true;"
                + "if(port)port.postMessage(JSON.stringify({e:String(ev),i:info==null?null:String(info).slice(0,300)}));"
                + "});})();</script></body></html>";
        web.loadDataWithBaseURL(HOST_PAGE, html, "text/html", "utf-8", null);
    }

    /** Canal privado con la página propia: la app manda órdenes y recibe eventos. */
    void openChannel() {
        if (Build.VERSION.SDK_INT < 23 || web == null || port != null) return;
        android.webkit.WebMessagePort[] ch = web.createWebMessageChannel();
        port = ch[0];
        port.setWebMessageCallback(new android.webkit.WebMessagePort.WebMessageCallback() {
            @Override public void onMessage(android.webkit.WebMessagePort p, android.webkit.WebMessage m) { onPlayerEvent(m.getData()); }
        }, h);
        web.postWebMessage(new android.webkit.WebMessage("mochi", new android.webkit.WebMessagePort[] { ch[1] }), Uri.parse(HOST_PAGE));
    }

    /** Orden al reproductor (play, pause, toggle, seek, volume, mute, unmute…). false si todavía no está listo. */
    boolean command(String c, Double v) {
        if (port == null || !playerReady) return false;
        if (latin()) {
            if (c.equals("toggle")) c = playing ? "pause" : "play";
            if (c.equals("pause")) userPaused = true; else if (c.equals("play")) userPaused = false;
            else if (!c.equals("play") && !c.equals("pause") && !c.equals("seek")) return false;
        }
        try {
            org.json.JSONObject o = new org.json.JSONObject().put("c", c);
            if (v != null) o.put("v", v);
            port.postMessage(new android.webkit.WebMessage(o.toString()));
            return true;
        } catch (Exception e) { return false; }
    }

    void onPlayerEvent(String json) {
        String ev, info;
        try { org.json.JSONObject o = new org.json.JSONObject(json); ev = o.optString("e"); info = o.isNull("i") ? null : o.optString("i"); }
        catch (Exception e) { return; }
        playerReady = true;
        if (latin()) {   // nombres de PlayLatin → los mismos de siempre
            switch (ev) {
                case "timeupdate": {
                    double np = field(info, "currentTime", posSec);
                    if (np > posSec + 0.05 || np < posSec - 2) { lastAdvance = SystemClock.uptimeMillis(); stallTries = 0; if (np > posSec + 0.05) avanza(); }
                    posSec = np; double du = field(info, "duration", 0); if (du > 0) durSec = du;
                    if (!playing && np > 0.5) { playing = true; loadingBox.setVisibility(View.GONE); }
                    return;
                }
                case "loadedmetadata": double dd = field(info, "duration", 0); if (dd > 0) durSec = dd; loadingBox.setVisibility(View.GONE); kickPlay(); return;
                case "seeked": posSec = field(info, "currentTime", posSec); return;
                case "seeking": cortes.salto(); return;
                case "ready": loadingBox.setVisibility(View.GONE); kickPlay(); return;
                case "sourceused": ev = "serverchange"; info = shortInfo(info); break;
                case "volumechange": case "ratechange": case "response": case "close": return;
                default: break;
            }
        }
        switch (ev) {
            case "play":
                playing = true; userPaused = false; loadingBox.setVisibility(View.GONE);
                avanza();
                lastAdvance = SystemClock.uptimeMillis();
                if (pointerMode && !userPicked) setPointerMode(false, "Modo control: OK pausa · ←/→ 10 s · ↓ opciones · ↑ info · mantén OK: puntero");
                h.removeCallbacks(hideInfo); h.postDelayed(hideInfo, 3000);
                break;
            case "pause": playing = false; showInfo(0); break;
            case "ended": playing = false; break;
            case "time": double nt = num(info, posSec); if (nt > posSec + 0.05) avanza(); posSec = nt; break;
            case "duration": durSec = num(info, durSec); break;
            case "seek": posSec = num(info, posSec); cortes.salto(); break;
            case "volume": vol = num(info, vol); break;
            case "buffering":
                boolean b = "true".equals(info);
                loadingText.setText("Cargando…");
                loadingBox.setVisibility(b ? View.VISIBLE : View.GONE);
                if (b && playing) cortes.corta(); else cortes.sigue();
                if (b) { bufSince = SystemClock.uptimeMillis(); h.removeCallbacks(slowHint); h.postDelayed(slowHint, 8000); }
                else h.removeCallbacks(slowHint);
                break;
            case "serverchange": if (info != null && !info.isEmpty()) { serverNow = info; showInfo(6000); } break;
            case "error": flash(info == null || info.isEmpty() ? "El reproductor avisó un error" : "Reproductor: " + info); break;
            default: break;
        }
    }

    /** Si se queda cargando, sugiere cambiar de servidor. */
    final Runnable slowHint = () -> { if (!pointerMode) flash(latin() ? "¿Se traba? ↓ Opciones: prueba la otra fuente (BingeAPI)" : "¿Se traba? ↓ Opciones: prueba «HD primero», otro servidor o PlayLatin"); };

    /** Un número de un evento: el texto tal cual o un campo de su JSON. */
    static double field(String info, String key, double def) {
        if (info == null) return def;
        try { return Double.parseDouble(info); } catch (Exception ignored) { }
        try { org.json.JSONObject o = new org.json.JSONObject(info); return o.has(key) ? o.optDouble(key, def) : o.optDouble("time", def); } catch (Exception e) { return def; }
    }

    /** Nombre corto de la fuente que usa PlayLatin (de su JSON, si viene así). */
    static String shortInfo(String info) {
        if (info == null) return null;
        try { org.json.JSONObject o = new org.json.JSONObject(info); for (String k : new String[] { "name", "server", "source", "host", "version" }) if (o.has(k)) return o.optString(k); } catch (Exception ignored) { }
        return info.length() > 40 ? info.substring(0, 40) : info;
    }

    static double num(String s, double def) { try { return Double.parseDouble(s); } catch (Exception e) { return def; } }

    void seekBy(double sec) {
        double to = Math.max(0, posSec + sec);
        if (durSec > 0) to = Math.min(durSec - 1, to);
        if (command("seek", to)) { cortes.salto(); lastAdvance = SystemClock.uptimeMillis(); posSec = to; flash((sec > 0 ? "⏩ " : "⏪ ") + clock(to) + (durSec > 0 ? " / " + clock(durSec) : "")); }
    }

    static String clock(double s) {
        int t = (int) s, hh = t / 3600, mm = t / 60 % 60, ss = t % 60;
        return hh > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hh, mm, ss) : String.format(java.util.Locale.ROOT, "%d:%02d", mm, ss);
    }

    void toggleMode() {
        userPicked = true;
        setPointerMode(!pointerMode, !pointerMode ? "Puntero: la cruceta lo mueve, OK hace clic · mantén OK para volver"
                : playerReady ? "Modo control: OK pausa · ←/→ 10 s · ↓ opciones · ↑ info · mantén OK: puntero" : "Flechas directas a la página");
    }

    /** Qué servidor suena y su calidad según la documentación; se ve al pausar y al cambiar de servidor. */
    void showInfo(long ms) {
        String q = latin() ? null : BingeApi.qualityOfName(serverNow);
        String t = (title == null ? "" : title) + (durSec > 0 ? "   ·   " + clock(posSec) + " / " + clock(durSec) : "")
                + (serverNow == null ? "" : "   ·   Servidor " + serverNow + (q == null ? "" : " (" + q + ")"));
        titleChip.setText(t);
        titleChip.animate().cancel();
        titleChip.setAlpha(1f);
        h.removeCallbacks(hideInfo);
        if (ms > 0) h.postDelayed(hideInfo, ms);
    }

    final Runnable hideInfo = () -> { if (playing) titleChip.setAlpha(0f); else titleChip.animate().alpha(0f).setDuration(600).start(); };

    void setPointerMode(boolean on, String msg) {
        pointerMode = on;
        pointer.setVisibility(on ? View.VISIBLE : View.GONE);
        if (msg != null) flash(msg);
    }

    // ---------------------------------------------------------------- opciones dentro del video

    void buildOptions() {
        optsBox = new LinearLayout(this);
        optsBox.setOrientation(LinearLayout.VERTICAL);
        optsBox.setPadding(dp(14), dp(16), dp(14), dp(14));
        GradientDrawable ob = Ui.panel(Ui.R_XL);
        optsBox.setBackground(ob);
        TextView t = Ui.title(this, "Opciones", Ui.TITLE_L - 2);
        t.setPadding(dp(10), 0, 0, dp(10));
        optsBox.addView(t);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        optsList = new LinearLayout(this);
        optsList.setOrientation(LinearLayout.VERTICAL);
        sv.addView(optsList);
        optsBox.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        optsBox.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(400), -2, Gravity.END | Gravity.CENTER_VERTICAL);
        lp.setMargins(0, dp(30), dp(28), dp(30));
        root.addView(optsBox, lp);
    }

    // ---------------------------------------------------------------- PlayLatin: arranque, controles y trabas

    /** Controles propios de PlayLatin en pantalla (por defecto ocultos: la imagen queda limpia). */
    /** Archivo propio de este proceso (:web): escribir en «p» desde aquí podía pisar historial y listas de la app. */
    boolean latinControls() { return getSharedPreferences("web", 0).getBoolean("latin_ctl", false); }

    /** Donde ibas al recargar (cambiar controles): se retoma al quedar listo. */
    double resumeAt;
    boolean userPaused;
    long lastAdvance;
    int stallTries;

    /** Al quedar listo, si no arrancó solo, se le pide «play» (orden documentada); se reintenta una vez. */
    void kickPlay() {
        h.removeCallbacks(kick1); h.removeCallbacks(kick2);
        h.postDelayed(kick1, 700); h.postDelayed(kick2, 2800);
    }

    final Runnable kick1 = () -> { if (latin() && !playing && !userPaused) command("play", null); };
    final Runnable kick2 = () -> {
        if (resumeAt > 5 && (posSec >= resumeAt - 5 || command("seek", resumeAt))) { resumeAt = 0; this.cortes.salto(); }   // aunque ya haya partido solo
        if (latin() && !playing && !userPaused) command("play", null);
    };

    /**
     * Vigía de trabas: si el tiempo no avanza 8 s mientras debería estar reproduciendo, le manda «seek» al mismo
     * punto y «play» (las dos órdenes documentadas); a la tercera vez sugiere la otra fuente.
     */
    final Runnable stallCheck = new Runnable() {
        @Override public void run() {
            h.postDelayed(this, 2000);
            if (!latin() || !playing || optsBox.getVisibility() == View.VISIBLE || lastAdvance == 0) return;
            if (SystemClock.uptimeMillis() - lastAdvance < 8000) return;
            lastAdvance = SystemClock.uptimeMillis();
            stallTries++;
            if (stallTries <= 2) {
                command("seek", posSec); command("play", null);
                flash("Se trabó: lo retomo en " + clock(posSec) + "…");
            } else {
                flash("Sigue trabándose. ↓ Opciones: prueba otro audio o BingeAPI");
                stallTries = 0;
            }
        }
    };

    // ---------------------------------------------------------------- monitor de calidad y «no parte»

    final Cortes cortes = new Cortes();
    boolean monitor, partioCarga, avisoNoParte;
    long ultimoAvance;   // aparte de lastAdvance, que el vigía de trabas reinicia

    /** El video avanza: si estaba el aviso de «no partió», sobra. */
    void avanza() {
        partioCarga = true; ultimoAvance = SystemClock.uptimeMillis();
        if (avisoNoParte) { avisoNoParte = false; errorBox.setVisibility(View.GONE); web.requestFocus(); }
    }
    TextView vistaMon;

    /** Cada segundo. El video está dentro de otro sitio, que no deja leer los FPS: aquí se miden los cortes. */
    final Runnable medir = new Runnable() {
        @Override public void run() {
            h.postDelayed(this, 1000);
            if (latin() && ultimoAvance > 0) {   // PlayLatin no avisa que carga: se nota porque el tiempo no avanza
                if (playing && !userPaused && SystemClock.uptimeMillis() - ultimoAvance > 2000) cortes.corta(); else cortes.sigue();
            }
            boolean ver = monitor && playing && (Build.VERSION.SDK_INT < 24 || !isInPictureInPictureMode());
            if (!ver) { if (vistaMon != null) vistaMon.setVisibility(View.GONE); return; }
            if (vistaMon == null) {
                vistaMon = PlayerActivity.vistaMonitor(EmbedActivity.this);
                ((FrameLayout.LayoutParams) vistaMon.getLayoutParams()).topMargin = dp(66);   // debajo del título
                root.addView(vistaMon);
            }
            vistaMon.setVisibility(View.VISIBLE);
            String q = latin() ? null : BingeApi.qualityOfName(serverNow);
            vistaMon.setText(nombre() + (serverNow == null ? "" : " · " + serverNow) + (q == null ? "" : " (" + q + ")") + "\n" + cortes.texto() + "\nFPS: el sitio no los muestra");
        }
    };

    /** Pasaron 25 s y no hay video: se explica y se ofrece la otra fuente, en vez de dejar la pantalla del sitio. */
    final Runnable noParte = () -> {
        if (web == null || partioCarga || userPaused || errorBox.getVisibility() == View.VISIBLE || optsBox.getVisibility() == View.VISIBLE) return;
        if (!latin() && !playerReady) { flash("¿No parte? Mantén OK y ↓ para otras opciones"); return; }   // sin eventos no se sabe si el video anda: no se tapa
        avisoNoParte = true;
        showError(latin() ? "PlayLatin no partió. Suele pasar cuando la tele o la red bloquean anuncios (por ejemplo, con el DNS de AdGuard): el sitio lo detecta y no muestra el video."
                : "BingeAPI no partió. Puede que el servidor esté lento o no tenga este título.");
    };

    void openOptions() {
        Uri u = Uri.parse(url);
        optsList.removeAllViews();
        if (latin()) {
            final String lang = u.getQueryParameter("lang") == null ? "latino" : u.getQueryParameter("lang");
            for (final String l : PlayLatin.LANGS) addOpt((l.equals(lang) ? "✓ " : "") + "Audio: " + PlayLatin.langName(l), () -> switchTo(LATIN, l));
            final boolean ctl = latinControls();
            addOpt((ctl ? "✓ " : "") + "Controles de PlayLatin: " + (ctl ? "visibles" : "ocultos"), () -> {
                getSharedPreferences("web", 0).edit().putBoolean("latin_ctl", !ctl).apply();
                if (posSec > 5) resumeAt = posSec;
                url = PlayLatin.withControls(url, !ctl);
                serverNow = null; playing = false; playerReady = false;
                flash(!ctl ? "Controles del sitio visibles" : "Controles del sitio ocultos · ↑ info · ↓ opciones");
                loadHost();
            });
            addOpt("Ver en BingeAPI (4K / HD, más calidad)", () -> switchTo(BINGE, null));
            optMonitor();
            optsBox.setVisibility(View.VISIBLE);
            optsBox.bringToFront();
            pointer.setVisibility(View.GONE);
            optsList.getChildAt(0).requestFocus();
            return;
        }
        final String cur = u.getQueryParameter("servers") == null ? "" : u.getQueryParameter("servers");
        final boolean subs = u.getQueryParameter("sub_lang") != null;
        addOpt("Ver en PlayLatin (audio latino)", () -> switchTo(LATIN, prefLang));
        addOpt((subs ? "✓ " : "") + "Subtítulos en español: " + (subs ? "activado" : "desactivado"), () -> reloadWith(cur, !subs));
        optMonitor();
        addOpt((BingeApi.HD.equals(cur) ? "✓ " : "") + "HD primero · más fluido", () -> reloadWith(BingeApi.HD, subs));
        addOpt((BingeApi.FOUR_K.equals(cur) ? "✓ " : "") + "4K primero", () -> reloadWith(BingeApi.FOUR_K, subs));
        addOpt((cur.isEmpty() ? "✓ " : "") + "Orden del sitio", () -> reloadWith("", subs));
        for (final String[] x : BingeApi.SERVERS)
            addOpt((x[0].equals(cur) ? "✓ " : "") + x[0] + " · " + x[1] + " · " + x[2], () -> reloadWith(x[0], subs));
        optsBox.setVisibility(View.VISIBLE);
        optsBox.bringToFront();
        pointer.setVisibility(View.GONE);
        optsList.getChildAt(0).requestFocus();
    }

    /** Fila de opción; la elegida (prefijo «✓ ») lleva el ícono de marca y el color primario. */
    void addOpt(String text, final Runnable r) {
        boolean on = text.startsWith("✓ ");
        TextView b = button(on ? Ui.Icon.CHECK : null, on ? text.substring(2) : text, () -> { closeOptions(); r.run(); },
                Ui.SURFACE_HIGHEST, on ? Ui.PRIMARY : Ui.ON_SURFACE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(3), 0, dp(3));
        optsList.addView(b, lp);
    }

    void optMonitor() { addOpt((monitor ? "✓ " : "") + "Monitor de cortes: " + (monitor ? "activado" : "apagado"), () -> monitor = !monitor); }

    void closeOptions() {
        optsBox.setVisibility(View.GONE);
        pointer.setVisibility(pointerMode ? View.VISIBLE : View.GONE);
        web.requestFocus();
    }

    /**
     * Vuelve a abrir el mismo embed con otra preferencia (los parámetros documentados «servers», «sub_lang» y
     * «sub_os»); el resto del enlace queda igual. El reproductor retoma solo donde ibas.
     */
    /** Cambia de fuente (o de audio en PlayLatin) con el mismo título, temporada y capítulo. */
    void switchTo(String to, String lang) {
        String nu;
        if (LATIN.equals(to)) {
            // un número de TMDB en PlayLatin puede abrir otro título: sin el ID de IMDb no se cambia
            String id = imdbId != null ? imdbId : mediaId != null && mediaId.startsWith("tt") ? mediaId : null;
            if (id == null) { flash("No tengo el ID de IMDb de este título: PlayLatin podría abrir otro"); return; }
            nu = episode > 0 ? PlayLatin.episode(id, season, episode, lang) : PlayLatin.movie(id, lang);
        } else {
            nu = episode > 0 ? BingeApi.episode(mediaId, season, episode, prefSubs, prefServer) : BingeApi.movie(mediaId, prefSubs, prefServer);
        }
        if (nu == null) { flash("No pude armar el enlace de esa fuente"); return; }
        if (LATIN.equals(to)) nu = PlayLatin.withControls(nu, latinControls());
        if (posSec > 5) resumeAt = posSec;   // si aún no partía, vale la posición que ya se traía
        src = to;
        url = nu;
        serverNow = null; playing = false; posSec = 0; durSec = 0; playerReady = false;
        flash(LATIN.equals(to) ? "PlayLatin · audio " + PlayLatin.langName(lang).toLowerCase(java.util.Locale.ROOT) : "BingeAPI · " + BingeApi.prefName(prefServer) + (prefSubs ? " · subtítulos en español" : ""));
        loadHost();
    }

    void reloadWith(String servers, boolean subs) {
        Uri u = Uri.parse(url);
        Uri.Builder b = u.buildUpon().clearQuery();
        for (String n : u.getQueryParameterNames())
            if (!n.equals("servers") && !n.equals("sub_lang") && !n.equals("sub_os")) for (String v : u.getQueryParameters(n)) b.appendQueryParameter(n, v);
        if (subs) { b.appendQueryParameter("sub_lang", "spa"); b.appendQueryParameter("sub_os", "1"); }
        if (BingeApi.validServers(servers)) b.appendQueryParameter("servers", servers);
        String nu = b.build().toString();
        if (!BingeApi.isOwn(Uri.parse(nu))) return;
        url = nu;
        if (posSec > 5) resumeAt = posSec;
        serverNow = null; playing = false; posSec = 0;
        flash("Cambiando: " + (subs ? "con" : "sin") + " subtítulos · " + BingeApi.prefName(servers));
        loadHost();
    }

    void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    void showError(String msg) {
        loadingBox.setVisibility(View.GONE);
        errorText.setText(msg);
        errorBox.setVisibility(View.VISIBLE);
        errorBox.bringToFront();
        ((ViewGroup) errorBox.getChildAt(2)).getChildAt(0).requestFocus();
    }

    // ---------------------------------------------------------------- navegador

    final class Client extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            return Build.VERSION.SDK_INT >= 24 && !r.isForMainFrame() ? false : block(r.getUrl());
        }
        @SuppressWarnings("deprecation")
        @Override public boolean shouldOverrideUrlLoading(WebView v, String u) { return block(Uri.parse(u)); }

        /** La página completa solo puede quedarse en BingeAPI: lo demás (publicidad, intent://, otras apps) no se abre. */
        boolean block(Uri u) {
            if (own(u)) return false;
            Log.i(TAG, "Navegación bloqueada a " + u.getScheme() + "://" + u.getHost());
            if (!pageLoaded && customView == null) showError("El embed quiso llevarte a otro sitio (" + u.getHost() + ").\nNo lo abro: solo se carga " + host() + ".");
            else flash("Bloqueé un enlace fuera de " + nombre());
            return true;
        }

        @Override public void onPageStarted(WebView v, String u, Bitmap f) {
            pageLoaded = false;
            loadingText.setText("Cargando…");
            loadingBox.setVisibility(View.VISIBLE);
        }
        @Override public void onPageFinished(WebView v, String u) {
            pageLoaded = true;
            if (u != null && u.startsWith(HOST_PAGE)) openChannel();
            loadingBox.setVisibility(View.GONE);
            h.postDelayed(() -> titleChip.animate().alpha(0f).setDuration(600).start(), 4000);
        }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (Build.VERSION.SDK_INT >= 23 && (r.isForMainFrame() || url.equals(r.getUrl().toString()))) showError("Sin conexión o el sitio no respondió.\n(" + e.getDescription() + ")");
        }
        @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse res) {
            if (r.isForMainFrame() || url.equals(r.getUrl().toString())) showError(res.getStatusCode() == 404 ? nombre() + " no tiene ese título o episodio." : "El sitio respondió con error " + res.getStatusCode() + ".");
        }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            // el motor de la página se cerró (memoria): se sale sin arrastrar al resto
            Log.w(TAG, "WebView cerrado por el sistema");
            root.removeView(web);
            web.destroy();
            web = null;
            finish();
            return true;
        }
    }

    final class Chrome extends WebChromeClient {
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean user, Message m) { flash("Bloqueé una ventana emergente"); return false; }
        @Override public void onProgressChanged(WebView v, int p) { if (!pageLoaded) loadingText.setText("Cargando… " + p + "%"); }
        @Override public void onShowCustomView(View v, CustomViewCallback cb) {
            if (customView != null) { cb.onCustomViewHidden(); return; }
            customView = v; customCb = cb;
            fullHolder.addView(v, new FrameLayout.LayoutParams(-1, -1));
            fullHolder.setVisibility(View.VISIBLE);
            fullHolder.bringToFront();
            pointer.bringToFront();
            immersive();
        }
        @Override public void onHideCustomView() { exitFullscreen(false); }
        /** Solo se permite el contenido protegido (DRM) que el reproductor del sitio pida; cámara y micrófono no. */
        @Override public void onPermissionRequest(PermissionRequest r) {
            for (String res : r.getResources()) if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res)) { r.grant(new String[] { res }); return; }
            r.deny();
        }
        /** Sin el ícono gris de «play» del WebView antes de que empiece el video. */
        @Override public Bitmap getDefaultVideoPoster() { return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); }
    }

    void exitFullscreen(boolean tellPage) {
        if (customView == null) return;
        fullHolder.removeView(customView);
        fullHolder.setVisibility(View.GONE);
        customView = null;
        if (tellPage && customCb != null) customCb.onCustomViewHidden();
        customCb = null;
        immersive();
    }

    Runnable hideFlash;
    void flash(String s) {
        hint.setText(s); hint.setAlpha(1f);
        if (hideFlash != null) h.removeCallbacks(hideFlash);
        // con el video andando, sin animaciones: menos trabajo para la tele
        hideFlash = () -> { if (playing) hint.setAlpha(0f); else hint.animate().alpha(0f).setDuration(500).start(); };
        h.postDelayed(hideFlash, 2500);
    }

    // ---------------------------------------------------------------- control remoto

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (k == KeyEvent.KEYCODE_BACK) {
            if (!down) { if (optsBox != null && optsBox.getVisibility() == View.VISIBLE) closeOptions(); else if (customView != null) exitFullscreen(true); else finish(); }
            return true;
        }
        if (web == null || errorBox.getVisibility() == View.VISIBLE) return super.dispatchKeyEvent(e);
        if (optsBox.getVisibility() == View.VISIBLE) return super.dispatchKeyEvent(e);
        View target = customView != null ? customView : web;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (ok) {
            if (down) { if (e.getRepeatCount() == 0) { okHeld = false; h.removeCallbacks(okHold); h.postDelayed(okHold, 600); } }
            else {
                h.removeCallbacks(okHold);
                if (!okHeld) {   // OK corto
                    if (pointerMode) tap(target);
                    else if (playerReady) command("toggle", null);
                    else sendKey(target, KeyEvent.KEYCODE_ENTER);
                }
                okHeld = false;
            }
            return true;
        }
        switch (k) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_HEADSETHOOK:
                if (down && e.getRepeatCount() == 0 && !command("toggle", null)) sendKey(target, KeyEvent.KEYCODE_SPACE);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (down && !command("play", null)) sendKey(target, KeyEvent.KEYCODE_SPACE);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (down && !command("pause", null)) sendKey(target, KeyEvent.KEYCODE_SPACE);
                return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (down) { if (playerReady) seekBy(30); else sendKey(target, KeyEvent.KEYCODE_DPAD_RIGHT); }
                return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (down) { if (playerReady) seekBy(-30); else sendKey(target, KeyEvent.KEYCODE_DPAD_LEFT); }
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (down && e.getRepeatCount() == 0) toggleMode();
                return true;
            default: break;
        }
        if (!pointerMode) {
            if (!playerReady) return super.dispatchKeyEvent(e);   // sin la API: las flechas van a la página
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (down) seekBy((k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1) * (e.getRepeatCount() < 5 ? 10 : 30));
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) { if (down && e.getRepeatCount() == 0) openOptions(); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_UP) { if (down && e.getRepeatCount() == 0) showInfo(4000); return true; }
            return super.dispatchKeyEvent(e);
        }
        int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (dx != 0 || dy != 0) { if (down) move(dx, dy, e.getRepeatCount()); return true; }
        return super.dispatchKeyEvent(e);
    }

    void move(int dx, int dy, int repeat) {
        float step = dp(repeat < 3 ? 14 : repeat < 10 ? 28 : 48);
        int w = root.getWidth(), hgt = root.getHeight(), edge = dp(8);
        float nx = cx + dx * step, ny = cy + dy * step;
        // en el borde de arriba o abajo, desplaza la página en vez del puntero
        if (customView == null && web != null) {
            if (ny < edge && web.canScrollVertically(-1)) { web.scrollBy(0, -Math.round(step * 2)); ny = edge; }
            else if (ny > hgt - edge && web.canScrollVertically(1)) { web.scrollBy(0, Math.round(step * 2)); ny = hgt - edge; }
        }
        cx = Math.max(0, Math.min(w - 1, nx));
        cy = Math.max(0, Math.min(hgt - 1, ny));
        placePointer();
    }

    void placePointer() {
        pointer.setTranslationX(cx - pointer.getWidth() / 2f);
        pointer.setTranslationY(cy - pointer.getHeight() / 2f);
        pointer.setAlpha(1f);
        lastMove = SystemClock.uptimeMillis();
        h.removeCallbacks(dimPointer);
        h.postDelayed(dimPointer, 3000);
    }

    final Runnable dimPointer = () -> pointer.setAlpha(0.35f);

    /** Un toque de pantalla donde está el puntero (como tocar con el dedo). */
    void tap(View target) {
        int[] o = new int[2], r = new int[2];
        target.getLocationOnScreen(o); root.getLocationOnScreen(r);
        float x = cx + r[0] - o[0], y = cy + r[1] - o[1];
        long t = SystemClock.uptimeMillis();
        MotionEvent d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent u = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        d.setSource(InputDevice.SOURCE_TOUCHSCREEN); u.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        target.dispatchTouchEvent(d); target.dispatchTouchEvent(u);
        d.recycle(); u.recycle();
        pointer.animate().scaleX(0.7f).scaleY(0.7f).setDuration(80).withEndAction(() -> pointer.animate().scaleX(1f).scaleY(1f).setDuration(120).start()).start();
        placePointer();
    }

    void sendKey(View target, int code) {
        long t = SystemClock.uptimeMillis();
        target.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        target.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
    }

    /** Puntero: círculo claro con borde, visible sobre cualquier fondo. */
    static final class Pointer extends View {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        Pointer(Context c) {
            super(c);
            fill.setColor(Ui.alpha(Ui.INVERSE_SURFACE, 0xE6));
            ring.setColor(Ui.INVERSE_ON); ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(c.getResources().getDisplayMetrics().density * 2.5f);
        }
        @Override protected void onDraw(Canvas c) {
            float r = Math.min(getWidth(), getHeight()) / 2f - ring.getStrokeWidth();
            c.drawCircle(getWidth() / 2f, getHeight() / 2f, r, fill);
            c.drawCircle(getWidth() / 2f, getHeight() / 2f, r, ring);
        }
    }

    // ---------------------------------------------------------------- imagen en imagen y ciclo de vida

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= 26 && pageLoaded && getPackageManager().hasSystemFeature("android.software.picture_in_picture")) {
            try { enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new Rational(16, 9)).build()); }
            catch (Exception e) { Log.w(TAG, "PiP no disponible: " + e.getClass().getSimpleName()); }
        }
    }

    @Override public void onPictureInPictureModeChanged(boolean pip, Configuration c) {
        super.onPictureInPictureModeChanged(pip, c);
        int v = pip ? View.GONE : View.VISIBLE;
        pointer.setVisibility(pip || !pointerMode ? View.GONE : View.VISIBLE);
        hint.setVisibility(v); titleChip.setVisibility(v);
        if (pip) loadingBox.setVisibility(View.GONE);
    }

    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); immersive(); }

    @Override protected void onPause() {
        super.onPause();
        boolean pip = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        if (web != null && !pip) web.onPause();
    }

    @Override protected void onStop() {
        super.onStop();
        // cerrado el PiP o la app en segundo plano: no queda sonando escondido
        if (!isFinishing()) finish();
    }

    @Override protected void onDestroy() {
        h.removeCallbacks(stallCheck); h.removeCallbacks(kick1); h.removeCallbacks(kick2);
        h.removeCallbacksAndMessages(null);
        if (port != null) { try { port.close(); } catch (Exception ignored) { } port = null; }
        if (web != null) {
            root.removeView(web);
            web.stopLoading();
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
