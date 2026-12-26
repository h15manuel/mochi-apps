package com.mochi.player;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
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
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.util.Locale;
import org.json.JSONArray;

/**
 * 5.6: un video de Facebook, TikTok, Instagram… (ver {@link Enlace}) en el reproductor OFICIAL que cada red ofrece para insertar,
 * abierto en el navegador del sistema. Si el dueño del video no deja insertarlo, se abre la página pública del video, igual que en
 * cualquier navegador sin cuenta. Aquí solo se estira el video a toda la pantalla con estilos, se le da play con sonido y se
 * maneja con el control. No hay cuentas, ni cookies copiadas, ni otro navegador fingido, ni puente JavaScript: si la red pide
 * iniciar sesión, se dice y listo.
 * No se pasa al reproductor nativo: Facebook e Instagram piden la imagen y el sonido por separado y quedaría mudo.
 * Solo la abre el propio reproductor (exported=false).
 */
public class VideoRed extends Activity {
    private static final String TAG = "VideoRed";
    private static final long SIN_VIDEO_MS = 25000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout raiz;
    private WebView web;
    private Enlace enlace;
    private String titulo, imagen = "";
    private boolean tituloPropio, movil;
    private ResultReceiver aviso;

    private boolean partio, pausado, termino, listaPagina, cayo;
    // Los caminos para ver el video, en orden: el reproductor para insertar y, si no deja, la página del video
    private static final int INSERTADO = 0, MARCO = 1, PAGINA = 2, OTRA_PAGINA = 3;
    private int[] caminos; private int paso, saltos;
    private double pos, dur, inicio;
    private long desde, ultimoEnvio;
    private int ancho, alto;

    private View tapa, barra, avance, pausa;
    private LinearLayout panel;
    private TextView nombre, tiempo;
    private EmbedActivity.Pointer puntero;
    private float px, py;
    private boolean modoPuntero, okBajo, okLargo;
    private final Runnable okSostenido = () -> { okLargo = true; ponerPuntero(!modoPuntero); };
    private final Runnable esconder = () -> { if (barra != null && !pausado && !termino) barra.animate().alpha(0f).setDuration(Ui.MEDIUM).start(); };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        enlace = Enlace.de(i.getStringExtra("url"));
        if (enlace == null) { finish(); return; }
        Ui.init(this);
        movil = PlayerActivity.esMovil(this);
        titulo = i.getStringExtra("title"); tituloPropio = titulo != null && !titulo.isEmpty();
        if (!tituloPropio) titulo = enlace.titulo();
        imagen = i.getStringExtra("im") == null ? "" : i.getStringExtra("im");
        inicio = i.getLongExtra("pos", 0) / 1000.0;
        aviso = i.getParcelableExtra("aviso");
        long dormir = i.getLongExtra("dormir_ms", 0);
        if (dormir > 0) h.postDelayed(this::finish, dormir);

        raiz = new FrameLayout(this);
        raiz.setBackgroundColor(Color.BLACK);
        setContentView(raiz);
        crearBarra();
        puntero = new EmbedActivity.Pointer(this);
        puntero.setVisibility(View.GONE);
        raiz.addView(puntero, new FrameLayout.LayoutParams(Ui.dp(26), Ui.dp(26)));
        abrir();
    }

    // ---------------------------------------------------------------- la página

    private void abrir() {
        switch (enlace.red) {
            case FACEBOOK: caminos = new int[] { INSERTADO, PAGINA, OTRA_PAGINA }; break;
            case INSTAGRAM: caminos = new int[] { INSERTADO, PAGINA }; break;
            case TIKTOK: caminos = new int[] { MARCO, PAGINA }; break;   // su reproductor solo anda dentro de otra página
            default: caminos = new int[] { INSERTADO };
        }
        noInsertable = false;
        if (enlace.falta()) caminos = new int[] { PAGINA };   // el enlace corto no quiso decir qué video es: que lo diga la página
        paso = 0;
        cargar();
    }
    private boolean enPagina() { return camino() >= PAGINA; }
    /** Lo que se dice cuando la red manda a iniciar sesión: no es lo mismo un video privado que un enlace corto que no quiso abrir. */
    private String pidioSesion() {
        return noInsertable ? noSale() : enlace.falta() ? "No se pudo abrir este enlace: " + enlace.red.nombre + " pidió iniciar sesión\nantes de decir qué video es. Prueba de nuevo en un rato"
                : enlace.red.nombre + " pide iniciar sesión para ver este video.\nPuede ser privado, o no lo muestra sin cuenta en esta red";
    }
    private String noSale() { return enlace.red.nombre + " no deja ver este video fuera de " + enlace.red.nombre + "\nsin iniciar sesión"; }
    private int camino() { return caminos[Math.min(paso, caminos.length - 1)]; }
    /** Igual que siguiente(), pero fuera del aviso del WebView: cambiar de camino lo destruye y no puede ser desde adentro. */
    private void despues(final WebView v, final String que) { h.post(() -> { if (v == web && !isFinishing()) siguiente(que); }); }
    /** Por este camino no se pudo: el que sigue, o contar qué pasó. */
    private void siguiente(String que) {
        if (cayo) return;
        Log.i(TAG, enlace.red + " no anduvo por el camino " + camino() + ": " + que.replace('\n', ' '));
        if (paso + 1 < caminos.length) { paso++; cargar(); } else fallo(que);
    }
    /** El enlace corto ya dijo qué video es: se empieza de nuevo con ese. */
    private boolean encontrado(String u) {
        if (!enlace.falta() || u == null) return false;
        final Enlace n = Enlace.seguir(enlace.red, u);
        if (n == null || n.falta()) return false;
        enlace = n;
        h.post(() -> { if (!isFinishing()) abrir(); });
        return true;
    }
    private static boolean pideSesion(Uri x) { return x.getPath() != null && x.getPath().matches("(?i)/(login|accounts/login|checkpoint|i/flow/login)\\b.*"); }

    private void cargar() {
        cerrarPanel(); cerrarWeb();
        saltos = 0; partio = false; pausado = false; termino = false; listaPagina = false; cayo = false; pos = dur = 0;
        desde = SystemClock.uptimeMillis();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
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
        s.setGeolocationEnabled(false);
        s.setSupportZoom(false);
        web.setWebViewClient(new WebViewClient() {
            // El reproductor no sale de su red, y una vez cargado no se va a ninguna otra página
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri x = r.getUrl();
                if (!r.isForMainFrame()) return !"https".equals(x.getScheme()) && !"about".equals(x.getScheme()) && !"data".equals(x.getScheme()) && !"blob".equals(x.getScheme());
                if (partio || !"https".equals(x.getScheme()) || !enlace.red.es(Enlace.host(x.toString())) || Enlace.salida(x.toString())) return true;
                if (encontrado(x.toString())) return true;
                if (pideSesion(x)) { Log.i(TAG, "manda a iniciar sesión: " + x.getHost() + x.getPath()); despues(v, pidioSesion()); return true; }
                Log.i(TAG, "sigue a " + x.getHost() + x.getPath());
                return enPagina() ? ++saltos > 6 : listaPagina;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String d = r.getUrl().getHost();
                if (d != null && WebVideoActivity.esPublicidad(d.toLowerCase(Locale.ROOT))) return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                return null;
            }
            @Override public void onPageFinished(WebView v, String u) { if (v == web) { listaPagina = true; h.removeCallbacks(vigilar); h.post(vigilar); } }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (v != web || !r.isForMainFrame() || partio) return;
                Log.w(TAG, "no abrió: " + e.getErrorCode());
                fallo("No hay internet o " + enlace.red.nombre + " no responde");   // no es cosa del camino
            }
            @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) {
                if (v != web || !r.isForMainFrame() || partio) return;
                int k = e.getStatusCode();
                Log.w(TAG, "respuesta " + k);
                despues(v, k == 429 || k >= 500 ? enlace.red.nombre + " no respondió bien (" + k + "). Prueba de nuevo en un rato" : k == 404 || k == 410 ? "Ese video ya no está en " + enlace.red.nombre : privado());
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                if (v == web) { cerrarWeb(); fallo("El navegador se cerró por falta de memoria"); }
                return true;
            }
        });
        // el WebView nunca toma el foco ni los toques: todo pasa por esta pantalla (y por el puntero, si se pide)
        web.setFocusable(false); web.setFocusableInTouchMode(false);
        raiz.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
        ponerTapa();
        if (camino() == MARCO) web.loadDataWithBaseURL("https://mochi-player.invalid/", marco(enlace.reproductor), "text/html", "utf-8", null);
        else web.loadUrl(camino() == OTRA_PAGINA ? enlace.otraPagina() : enPagina() ? enlace.pagina : enlace.reproductor);
        h.removeCallbacks(vigilar); h.postDelayed(vigilar, 1500);
    }

    /**
     * TikTok: su reproductor va en un marco dentro de una página nuestra y se maneja con los mensajes que documenta
     * (developers.tiktok.com/doc/embed-player). Responde lo mismo que JS.
     */
    private static String marco(String u) {
        return "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{position:fixed;left:0;top:0;width:100%;height:100%;border:0}</style></head><body>"
                + "<iframe id=f allow='autoplay; encrypted-media; fullscreen' src=\"" + u.replace("&", "&amp;") + "\"></iframe><script>"
                + "var O='https://www.tiktok.com',S={listo:0,t:0,d:0,e:-1,err:0},quiere=1,n=0;function di(t,v){document.getElementById('f').contentWindow.postMessage({type:t,value:v,'x-tiktok-player':true},O)}"
                + "addEventListener('message',function(ev){if(ev.origin!==O)return;var m=ev.data;try{if(typeof m=='string')m=JSON.parse(m)}catch(x){return}if(!m||!m['x-tiktok-player'])return;var v=m.value;"
                + "if(m.type=='onPlayerReady'){S.listo=1;di('unMute');di('play')}else if(m.type=='onStateChange'){S.e=v;if(v==1){if(quiere)di('unMute');else di('pause')}if(v==0)quiere=0}"
                + "else if(m.type=='onCurrentTime'&&v){S.t=v.currentTime||0;S.d=v.duration||0;S.listo=1}else if(m.type=='onMute'&&v===true)di('unMute');"
                + "else if(m.type=='onPlayerError'||m.type=='onError'){var c=v&&v.errorCode||v||1;if(c!=3002)S.err=c}});"
                + "window.__mochi={leer:function(){if(S.listo&&quiere&&(S.e==2||S.e==-1)&&++n%4==1)di('play');return [S.listo,S.t,S.d,S.e==2?1:0,S.e===0?1:0,0,0,S.err,'','','','']},"
                + "orden:function(c,x){if(c=='pausa'){quiere=0;di('pause')}else if(c=='sigue'){quiere=1;if(S.e===0)di('seekTo',0);di('play')}else if(c=='a')di('seekTo',x)}}</script></body></html>";
    }

    /**
     * Vive dentro de la página del reproductor. Solo cambia estilos y usa el &lt;video&gt;; el único botón que llega a apretar es
     * el de reproducir (nunca un enlace, un aviso o algo que acepte por la persona).
     */
    private static final String JS = "(function(){var M=window.__mochi;if(!M){M=window.__mochi={quiere:1,libre:0,n:0,t:0};"
        + "M.video=function(){if(M.v&&M.v.isConnected&&M.v.readyState>0)return M.v;var b=null,m=-1;[].forEach.call(document.querySelectorAll('video'),function(v){"
        + "var r=v.getBoundingClientRect(),a=r.width*r.height+(v.currentSrc||v.srcObject?1:0);if(a>m){m=a;b=v}});return M.v=b};"
        + "M.css='html,body{background:#000!important;overflow:hidden!important}[data-mochi-off]{opacity:0!important;pointer-events:none!important}'"
        + "+'[data-mochi-p]{transform:none!important;translate:none!important;scale:none!important;filter:none!important;backdrop-filter:none!important;perspective:none!important;contain:none!important;container-type:normal!important;'"
        + "+'will-change:auto!important;clip-path:none!important;overflow:visible!important;opacity:1!important;visibility:visible!important;animation:none!important}'"
        + "+'[data-mochi-v]{position:fixed!important;inset:0!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;min-width:0!important;min-height:0!important;'"
        + "+'margin:0!important;padding:0!important;border:0!important;border-radius:0!important;object-fit:contain!important;transform:none!important;filter:none!important;opacity:1!important;visibility:visible!important;display:block!important;background:#000!important;z-index:2147483647!important}';"
        + "M.solo=function(v){var s=document.getElementById('mochi-solo');if(M.libre){if(s)s.remove();return}"
        + "if(!s){s=document.createElement('style');s.id='mochi-solo';s.textContent=M.css;(document.head||document.documentElement).appendChild(s)}"
        + "[].forEach.call(document.querySelectorAll('[data-mochi-v]'),function(o){if(o!==v)o.removeAttribute('data-mochi-v')});v.setAttribute('data-mochi-v','');v.removeAttribute('data-mochi-off');"
        + "for(var p=v;p&&p.parentElement&&p!==document.body;p=p.parentElement){if(p!==v){p.setAttribute('data-mochi-p','');p.removeAttribute('data-mochi-off')}"
        + "[].forEach.call(p.parentElement.children,function(c){if(c!==p&&!/^(SCRIPT|STYLE|LINK)$/.test(c.tagName))c.setAttribute('data-mochi-off','')})}};"
        + "M.boton=function(){var l=document.querySelectorAll('button,[role=button],[aria-label]');for(var i=0;i<l.length;i++){var e=l[i],t=(e.getAttribute('aria-label')||e.getAttribute('data-testid')||e.title||'').trim();"
        + "if(/^(play( video)?|playbutton|reproducir( v[ií]deo)?)$/i.test(t)&&!e.closest('a[href]')){e.click();return 1}}return 0};"
        + "M.img=function(v){var e=document.querySelector('.EmbeddedMediaImage'),o=document.querySelector('meta[property=\"og:image\"]'),u=v&&v.poster||e&&(e.currentSrc||e.src)||o&&o.content||'';return /^https:/.test(u)?u:''};"
        + "M.nombre=function(){var q=function(s){var e=document.querySelector(s);return e?(e.innerText||e.content||'').trim():''},h=location.hostname,n='';"
        + "if(/instagram/.test(h)&&(n=q('.UsernameText')))return n+' · Instagram';if(/platform\\.twitter/.test(h)){[].some.call(document.querySelectorAll('a'),function(a){var t=(a.innerText||'').trim();if(t&&t[0]!='@'&&t.length<60){n=t;return 1}});return n?n+' · X':''}"
        + "if(/plugins\\/video/.test(location.pathname)&&(n=q('a[href*=\"ref=embed_video\"][href*=\"v=\"]')))return n;return q('meta[property=\"og:title\"]')||document.title||''};"
        + "M.orden=function(c,x){var v=M.video();if(!v)return;if(c=='pausa'){M.quiere=0;v.pause()}else if(c=='sigue'){M.quiere=1;if(v.ended)v.currentTime=0;v.play().catch(function(){})}"
        + "else if(c=='a'){var d=isFinite(v.duration)?v.duration:1e9;v.currentTime=Math.max(0,Math.min(d-0.3,x));}};}"
        + "var v=M.video();M.n++;"
        + "if(v){if(v.ended)M.quiere=0;M.solo(v);if(v.muted)v.muted=false;if(v.volume<0.05)v.volume=1;if(v.loop)v.loop=false;var g=v.buffered.length?v.buffered.start(0):0;if(!v.currentTime&&v.readyState==1&&g>0&&g<2)v.currentTime=g+0.01;if(M.quiere&&v.paused&&!v.ended){var q=v.play();if(q)q.catch(function(){})}}"
        + "if(M.quiere&&!M.libre&&M.n%2==0&&M.t<5&&(!v||v.paused&&!v.ended&&v.readyState==0)&&M.boton())M.t++;"
        + "return [v?1:0,v?v.currentTime:0,v&&isFinite(v.duration)?v.duration:0,v&&v.paused?1:0,v&&v.ended?1:0,v?v.videoWidth:0,v?v.videoHeight:0,v&&v.error?v.error.code:0,"
        + "v&&v.currentTime>0?M.img(v):'',v&&v.currentTime>0?'':(document.body?document.body.innerText:'').slice(0,600),"
        + "v&&v.currentTime>0?M.nombre():'',(document.querySelector('link[rel=canonical]')||location).href,v?v.readyState:0,v?v.networkState:0,v&&v.buffered.length?v.buffered.end(0):0,v&&v.buffered.length?v.buffered.start(0):0]})()";

    private final Runnable vigilar = new Runnable() { @Override public void run() {
        if (web == null || cayo) return;
        final WebView w = web;
        w.evaluateJavascript(camino() == MARCO ? "window.__mochi&&__mochi.leer()" : JS, r -> {
            if (w != web || cayo) return;
            try { mirar(new JSONArray(r)); } catch (Exception ignored) { }   // la página todavía no está
            if (cayo) return;
            if (w != web) return;   // ya va por otro camino
            if (!partio && SystemClock.uptimeMillis() - desde > espera()) { Log.w(TAG, "esperé de más. " + ultimo); siguiente(enlace.falta() ? "No se pudo abrir este enlace de " + enlace.red.nombre : hayVideo ? "El video de " + enlace.red.nombre + " no terminó de cargar" : enlace.red.nombre + " no dejó ver este video aquí.\nPuede ser privado o pedir iniciar sesión"); return; }
            h.removeCallbacks(this); h.postDelayed(this, partio ? 500 : 700);
        });
    } };

    /** Cuánto se espera antes de probar por el camino que sigue. El marco de TikTok a veces dice que está listo y no parte nunca. */
    private long espera() { return paso + 1 >= caminos.length ? SIN_VIDEO_MS : camino() == MARCO ? 11000 : hayVideo ? SIN_VIDEO_MS : 14000; }

    private String ultimo = "";   // para el registro cuando algo falla: estado del video y lo primero que dice la página
    private int vueltas; private boolean hayVideo;
    private void mirar(JSONArray a) throws Exception {
        if (!BuildKeys.FUENTE_QA.isEmpty() && vueltas++ % 6 == 0) {
            Log.i(TAG, enlace.red + " " + a.toString().replace("\\n", " ¶ "));
            web.evaluateJavascript("(function(){return [location.href,document.title,document.querySelectorAll('video').length,document.querySelectorAll('iframe').length,[].map.call(document.querySelectorAll('[aria-label],a[href]'),function(e){return e.tagName+':'+(e.getAttribute('aria-label')||'')+':'+(e.innerText||'').slice(0,40)}).slice(0,25)]})()", r -> Log.i(TAG, "página " + r));
        }
        boolean hay = a.getInt(0) == 1;
        hayVideo = hay;
        if (!partio) ultimo = "video=" + a.optInt(0) + " t=" + a.optDouble(1) + " pausa=" + a.optInt(3) + " error=" + a.optInt(7) + " listo=" + a.optInt(12) + " red=" + a.optInt(13) + " cargado=" + a.optDouble(15) + "-" + a.optDouble(14)
                + " dice: " + a.optString(9).replaceAll("\\s+", " ").replaceAll("(.{160}).*", "$1");
        if (encontrado(a.optString(11))) return;
        if (!hay || a.getDouble(1) <= 0) {
            long va = SystemClock.uptimeMillis() - desde;
            if (!partio && a.getInt(7) != 0 && va > (camino() == MARCO ? 2500 : 6000)) { siguiente(a.getInt(7) == 1001 ? privado() : "Este equipo no pudo mostrar ese video"); return; }
            if (!partio && listaPagina && camino() == INSERTADO && va > 4000 && !hay && NO_ESTA.matcher(a.optString(9)).find()) { noInsertable = true; siguiente(privado()); return; }
            if (!partio) return;
        }
        pos = a.getDouble(1); dur = a.getDouble(2);
        boolean p = a.getInt(3) == 1;
        if (a.getInt(5) > 0 && (a.getInt(5) != ancho || a.getInt(6) != alto)) {
            ancho = a.getInt(5); alto = a.getInt(6);
            if (movil) setRequestedOrientation(ancho > alto ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        if (!partio) {
            partio = true; quitarTapa();
            Log.i(TAG, "partió " + enlace.red + " en " + (SystemClock.uptimeMillis() - desde) + " ms, " + ancho + "x" + alto + ", dura " + Math.round(dur));
            if (inicio > 5 && dur > inicio + 5) { orden("a", inicio); }
            inicio = 0;
            mostrarBarra();
        }
        if (imagen.isEmpty()) imagen = a.optString(8);
        if (!tituloPropio && !termino) ponerNombre(a.optString(10));
        boolean fin = a.getInt(4) == 1;
        if (fin && !termino) { termino = true; getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); nombre.setText(movil ? "Terminó · toca para verlo de nuevo" : "Terminó · OK para verlo de nuevo · Atrás para salir"); mostrarBarra(); guardar(); }
        else if (!fin && termino) { termino = false; getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); nombre.setText(titulo); mostrarBarra(); }
        pausa.setVisibility(p && pausado && !termino && !modoPuntero ? View.VISIBLE : View.GONE);
        pintar();
        if (SystemClock.uptimeMillis() - ultimoEnvio > 10000) guardar();
    }

    /** Sin título propio: el que dice la página, si es de verdad (y no «Facebook» a secas). */
    private void ponerNombre(String n) {
        n = n.replaceAll("\\s+", " ").replaceFirst("^\\(\\d+\\) ", "").replaceFirst("(?i)( [|•-] (facebook|instagram|tiktok|embed))+$", "").trim();
        n = n.replaceFirst("(?i)^(TikTok|Instagram|Facebook) · (.+)$", "$2 · $1");
        if (n.length() < 3 || n.matches("(?i)(facebook|instagram|tiktok|x|twitter embed|reels?|watch|video|log ?in.*|inicia.*sesi.n.*|iniciar sesi.n.*)") || n.equals(titulo)) return;
        if (n.length() > 110) n = n.substring(0, 109).trim() + "…";
        titulo = n; tituloPropio = true; nombre.setText(n);
    }

    /** Lo que dicen las redes, en español o inglés, cuando el video no se puede ver sin cuenta o ya no está. */
    private static final java.util.regex.Pattern NO_ESTA = java.util.regex.Pattern.compile("(?i)no longer available|isn.t available|not available|unavailable|no (?:est[áa] |se encuentra )?disponible|ya no est[áa]|"
            + "may be broken|podr[íi]a no funcionar|removed|eliminad|private|privad|log ?in to|inicia(r)? sesi[óo]n|couldn.t (load|find)|not found|no se pudo");
    private boolean noInsertable;   // su reproductor oficial dijo que no está disponible fuera de la red
    private String privado() { return noInsertable ? noSale() : "Este video es privado, ya no está o pide iniciar sesión en " + enlace.red.nombre; }

    /** Le cuenta al reproductor por dónde va, para «Seguir viendo». */
    private void guardar() {
        if (aviso == null || !partio) return;
        ultimoEnvio = SystemClock.uptimeMillis();
        Bundle b = new Bundle();
        b.putString("u", enlace.pagina); b.putString("t", titulo); b.putString("im", imagen);
        b.putLong("p", (long) (pos * 1000)); b.putLong("d", (long) (dur * 1000)); b.putBoolean("fin", termino);
        try { aviso.send(0, b); } catch (Exception ignored) { }
    }

    private void orden(String c, double x) { if (web != null) web.evaluateJavascript("window.__mochi&&__mochi.orden('" + c + "'," + x + ")", null); }

    private void alternar() {
        if (!partio) return;
        boolean sigue = pausado || termino;
        pausado = !sigue;
        orden(sigue ? "sigue" : "pausa", 0);
        if (sigue) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); guardar(); }
        pausa.setVisibility(pausado ? View.VISIBLE : View.GONE);
        mostrarBarra();
    }
    private void saltar(double s) {
        if (!partio) return;
        if (dur > 0 && dur < 60) s /= 2;   // en un video corto, de a 5 s
        pos = Math.max(0, dur > 0 ? Math.min(dur - 0.3, pos + s) : pos + s);
        orden("a", pos);
        pintar(); mostrarBarra();
    }

    // ---------------------------------------------------------------- lo que se dibuja encima

    private void crearBarra() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int m = Ui.dp(movil ? 20 : Ui.SAFE_H);
        l.setPadding(m, Ui.dp(56), m, Ui.dp(movil ? 28 : Ui.SAFE_V));
        l.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { 0xB3000000, 0x00000000 }));
        nombre = Ui.title(this, titulo, Ui.TITLE); nombre.setMaxLines(2); nombre.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l.addView(nombre);
        LinearLayout f = new LinearLayout(this); f.setGravity(Gravity.CENTER_VERTICAL); f.setPadding(0, Ui.dp(12), 0, 0);
        avance = new View(this) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                float y = getHeight() / 2f, r = Ui.dp(2), w = getWidth(), k = dur > 0 ? (float) Math.min(1, pos / dur) : 0;
                p.setColor(0x4DFFFFFF); c.drawRoundRect(0, y - r, w, y + r, r, r, p);
                p.setColor(Ui.ACCENT); c.drawRoundRect(0, y - r, w * k, y + r, r, r, p);
                if (movil) c.drawCircle(w * k, y, Ui.dp(6), p);
            }
        };
        if (movil) avance.setOnTouchListener((v, e) -> {
            if (dur > 0 && v.getWidth() > 0) {
                pos = Math.max(0, Math.min(dur - 0.3, dur * e.getX() / v.getWidth())); pintar(); mostrarBarra();
                if (e.getActionMasked() == MotionEvent.ACTION_UP) orden("a", pos);
            }
            return true;
        });
        f.addView(avance, new LinearLayout.LayoutParams(0, Ui.dp(movil ? 40 : 14), 1));
        tiempo = Ui.label(this, "", Ui.LABEL, Ui.ON_IMAGE); tiempo.setPadding(Ui.dp(14), 0, 0, 0);
        f.addView(tiempo);
        l.addView(f, new LinearLayout.LayoutParams(-1, -2));
        barra = l; barra.setAlpha(0f);
        View toques = new View(this);   // celular: un toque pausa o sigue; dos a un lado, adelantan o atrasan
        if (movil) {
            final android.view.GestureDetector g = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) { alternar(); return true; }
                @Override public boolean onDoubleTap(MotionEvent e) { saltar(e.getX() < raiz.getWidth() / 2f ? -10 : 10); return true; }
            });
            final boolean[] aLaPagina = { false };   // se decide al apoyar el dedo y vale hasta soltarlo
            toques.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) aLaPagina[0] = modoPuntero || !partio && web != null && !cayo;
                return aLaPagina[0] ? tocarWeb(e) : g.onTouchEvent(e);
            });
        }
        raiz.addView(toques, new FrameLayout.LayoutParams(-1, -1));
        pausa = Ui.icon(this, Ui.Icon.PLAY, Color.WHITE, 34); pausa.setBackground(Ui.panel(Ui.R_FULL)); pausa.setVisibility(View.GONE);
        raiz.addView(pausa, new FrameLayout.LayoutParams(Ui.dp(76), Ui.dp(76), Gravity.CENTER));
        raiz.addView(barra, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }
    private void pintar() {
        if (avance == null) return;
        avance.invalidate();
        tiempo.setText(PlayerActivity.time((long) (pos * 1000)) + (dur > 0 ? " / " + PlayerActivity.time((long) (dur * 1000)) : ""));
    }
    private void mostrarBarra() {
        if (!partio || modoPuntero) return;
        barra.animate().cancel(); barra.setAlpha(1f);
        h.removeCallbacks(esconder); h.postDelayed(esconder, 3500);
    }

    private void ponerTapa() {
        quitarTapa();
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER); l.setBackgroundColor(Color.BLACK);
        l.addView(new ProgressBar(this), Ui.dp(48), Ui.dp(48));
        TextView t = Ui.label(this, (tituloPropio ? titulo + "\n" : "") + "Abriendo en " + enlace.red.nombre + "…", Ui.TITLE, Ui.ON_SURFACE);
        t.setGravity(Gravity.CENTER); t.setMaxLines(4); t.setPadding(Ui.dp(32), Ui.dp(16), Ui.dp(32), 0);
        l.addView(t);
        tapa = l;
        raiz.addView(l, raiz.getChildCount(), new FrameLayout.LayoutParams(-1, -1));
    }
    private void quitarTapa() { if (tapa != null) { raiz.removeView(tapa); tapa = null; } }

    /** No se pudo: qué pasó, y qué se puede hacer. Nunca una pantalla negra. */
    private void fallo(String que) {
        if (cayo) return;
        cayo = true;
        Log.w(TAG, "fallo " + enlace.red + ": " + que.replace('\n', ' '));
        h.removeCallbacks(vigilar);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (modoPuntero) { modoPuntero = false; puntero.setVisibility(View.GONE); }
        quitarTapa(); cerrarWeb(); barra.setAlpha(0f); pausa.setVisibility(View.GONE);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL); panel.setGravity(Gravity.CENTER); panel.setBackgroundColor(Color.BLACK); panel.setPadding(Ui.dp(32), 0, Ui.dp(32), 0);
        panel.addView(Ui.icon(this, Ui.Icon.INFO, Ui.ON_SURFACE_VARIANT, 44), new LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(48)));
        TextView t = Ui.label(this, que, Ui.TITLE, Ui.ON_SURFACE);
        t.setGravity(Gravity.CENTER); t.setPadding(0, Ui.dp(14), 0, Ui.dp(18));
        panel.addView(t, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(movil ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL); f.setGravity(Gravity.CENTER); f.setClipChildren(false); panel.setClipChildren(false);
        boton(f, "Reintentar", true, this::abrir);
        boton(f, "Abrir la página", false, () -> {
            startActivity(new Intent(this, WebVideoActivity.class).putExtra("url", enlace.pagina).putExtra("title", titulo).putExtra("pagina", true).putExtra("sin_nativo", true));
            finish();
        });
        boton(f, "Volver", false, this::finish);
        panel.addView(f, new LinearLayout.LayoutParams(-1, -2));
        raiz.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        f.getChildAt(0).requestFocus();
    }
    private void boton(LinearLayout f, String s, boolean principal, Runnable r) {
        final int letra = principal ? Ui.ON_PRIMARY : Ui.ON_SURFACE;
        TextView b = Ui.label(this, s, Ui.BODY, letra);
        b.setTypeface(Ui.medium); b.setGravity(Gravity.CENTER); b.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
        int color = principal ? Ui.PRIMARY : Ui.SECONDARY_CONTAINER;
        if (movil) Ui.presion(b, color, Ui.R_FULL);
        else { GradientDrawable g = Ui.box(color, Ui.R_FULL); b.setBackground(g); Ui.focus(b, g, color, Ui.R_FULL, Ui.R_FULL, Ui.SCALE_BUTTON, new TextView[] { b }, new int[] { letra }); }
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(movil ? Ui.TOQUE : Ui.BOTON));
        lp.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        f.addView(b, lp);
    }
    private void cerrarPanel() { if (panel != null) { raiz.removeView(panel); panel = null; } }

    // ---------------------------------------------------------------- control remoto

    /** Respaldo: la página tal como es y un puntero, por si la red pide algo que solo puede decidir la persona. */
    private void ponerPuntero(boolean si) {
        if (web == null) return;
        modoPuntero = si;
        web.evaluateJavascript("if(window.__mochi){__mochi.libre=" + (si ? 1 : 0) + ";var s=document.getElementById('mochi-solo');if(s&&__mochi.libre)s.remove()}", null);
        if (si) quitarTapa(); else if (!partio) ponerTapa();
        puntero.setVisibility(si && !movil ? View.VISIBLE : View.GONE);
        pausa.setVisibility(View.GONE);
        if (si) { barra.setAlpha(0f); desde = SystemClock.uptimeMillis() + 180000; px = raiz.getWidth() / 2f; py = raiz.getHeight() / 2f; mover(0, 0, 0); } else desde = SystemClock.uptimeMillis();
        Toast.makeText(this, si ? "Puntero: las flechas lo mueven y OK hace clic. Mantén OK para volver" : "Control: OK pausa, ← → adelantan o atrasan", Toast.LENGTH_LONG).show();
    }
    private void mover(int dx, int dy, int rep) {
        float paso = Ui.dp(rep < 3 ? 14 : rep < 10 ? 28 : 48);
        px = Math.max(0, Math.min(raiz.getWidth() - 1, px + dx * paso)); py = Math.max(0, Math.min(raiz.getHeight() - 1, py + dy * paso));
        puntero.setTranslationX(px - Ui.dp(13)); puntero.setTranslationY(py - Ui.dp(13));
    }
    private boolean tocarWeb(MotionEvent e) { return web != null && web.dispatchTouchEvent(e); }
    private void clic() {
        long t = SystemClock.uptimeMillis();
        MotionEvent a = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, px, py, 0), b = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, px, py, 0);
        a.setSource(InputDevice.SOURCE_TOUCHSCREEN); b.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        tocarWeb(a); tocarWeb(b); a.recycle(); b.recycle();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode(), rep = e.getRepeatCount();
        boolean baja = e.getAction() == KeyEvent.ACTION_DOWN;
        if (panel != null) return super.dispatchKeyEvent(e);
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (baja) { if (rep == 0) { okBajo = true; okLargo = false; h.removeCallbacks(okSostenido); h.postDelayed(okSostenido, 700); } }
                else {
                    h.removeCallbacks(okSostenido);
                    if (okBajo && !okLargo) { if (modoPuntero) clic(); else alternar(); }
                    okBajo = okLargo = false;
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: {
                int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0, dy = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
                if (!baja) return true;
                if (modoPuntero) mover(dx, dy, rep); else if (dx != 0) saltar(dx * 10); else mostrarBarra();
                return true;
            }
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: if (baja) saltar(10); return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND: if (baja) saltar(-10); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_SPACE: if (baja && rep == 0) alternar(); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY: if (baja && (pausado || termino)) alternar(); return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: if (baja && !pausado && !termino) alternar(); return true;
            case KeyEvent.KEYCODE_MEDIA_STOP: if (baja) finish(); return true;
            case KeyEvent.KEYCODE_MENU: if (!baja) ponerPuntero(!modoPuntero); return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed() { if (modoPuntero && partio) ponerPuntero(false); else super.onBackPressed(); }

    // ---------------------------------------------------------------- ciclo de vida

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    @Override protected void onPause() { super.onPause(); guardar(); if (web != null) web.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
    /** Al salir de la app se cierra, para que no quede sonando atrás. */
    @Override protected void onStop() { super.onStop(); h.removeCallbacksAndMessages(null); if (!isFinishing()) finish(); }

    private void cerrarWeb() {
        if (web == null) return;
        WebView w = web; web = null;
        w.stopLoading();
        raiz.removeView(w);
        w.destroy();
    }
    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); cerrarWeb(); super.onDestroy(); }
}
