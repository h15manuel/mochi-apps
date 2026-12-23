package com.mochi.player;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.view.TextureView;
import android.view.inputmethod.InputMethodManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.File;
import java.io.FileOutputStream;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.CueGroup;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.ui.SubtitleView;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Mochi Player: reproductor de streams web para la tele (HLS, HTTP, DASH, RTSP). */
public class PlayerActivity extends Activity implements Player.Listener {
    static final String TAG = "MochiPlayer";
    static final int PROG = 0, HLS = 1, DASH = 2, RTSP = 3, IPTV = 4, PAGINA = 5;
    // Colores y movimiento: alias de los tokens del sistema de diseño (Ui.java)
    static final int ACCENT = Ui.ACCENT, PINK = Ui.PINK, BASE = Ui.BG, CRUST = Ui.INVERSE_ON, SURFACE = Ui.SURFACE_HIGHEST,
            OVER = Ui.OUTLINE, TEXT = Ui.ON_SURFACE, SUB = Ui.ON_SURFACE_VARIANT, GREEN = Ui.GREEN, RED = Ui.RED, PEACH = Ui.PEACH, BLUE = Ui.BLUE;
    static final int SURFACE_A = Ui.alpha(Ui.SURFACE_HIGH, 0xF2), SURFACE_B = Ui.alpha(Ui.SURFACE, 0xF0), OUTLINE = Ui.OUTLINE_VARIANT,
            CARD = Ui.FILA, FOCUS = Ui.INVERSE_SURFACE;
    static final android.animation.TimeInterpolator SPRING = Ui.SPRING, EMPHASIZED = Ui.EMPHASIZED;
    Airi airi;
    AiriGuia guia;   // qué sabe Airi y cuándo habla
    long airiHold;
    boolean airiBusy, greeted, dlCheered;
    Typeface mono, monoB;
    static final long[] CAPS = { 256 * Media.MB, 512 * Media.MB, 1024 * Media.MB, 2048 * Media.MB, 4096 * Media.MB };
    static final String[] FIT_NAMES = { "Ajustar", "Rellenar", "Estirar" };

    final Handler h = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;

    // Lo que se está reproduciendo
    String url, title, mode = "auto";
    Map<String, String> headers = new LinkedHashMap<>();
    int kind;
    boolean live, rtspTcp, triedHls, triedList;

    // Listas IPTV
    View browser;
    TextView browserTitle;

    String listUrl, loadedUrl;
    List<Iptv.Ch> chAll = new ArrayList<>(), chShown = new ArrayList<>(), chPlaying;
    final List<String> groupNames = new ArrayList<>();
    int chIdx = -1;
    boolean viaIptv;
    /** Pedidos por el Panel Casita para la cámara: RTSP por TCP de entrada y sin dejar rastro en recientes. */
    boolean nextTcp, nextPrivate, privateNow, nextExternal, external;
    /** Películas y series (CatalogScreen): busca y abre el embed de BingeAPI en EmbedActivity. */
    CatalogScreen catalog;
    /** Ficha de cine (Muvix Talca) y datos del inicio (TMDB + cartelera). */
    CineScreen cine;
    HomeFeed feed;
    long resumePos;
    boolean puenteConfiable; long puenteGen;
    private String paginaProxima;   // la del enlace que se está por abrir
    /** Con qué dirección queda en el historial: la página si el video salió de una (el enlace del video vence). */
    private String claveHistorial() { return paginaOrigen != null && !live ? paginaOrigen : url; }
    String paginaOrigen;    // 4.4: la página desde la que el navegador detectó este stream (para volver si falla con Cloudflare)
    Iptv.Ch playingCh;      // 4.3: el canal que suena (para guardarlo bien aunque ya se haya elegido otro)
    JSONObject retomar;     // 4.3: lo que sonaba al salir con Inicio/standby, para seguir al volver
    int session;
    /** 5.0: si «url» es la página de un capítulo, aquí va lo que se leyó de ella; null en los demás videos. */
    FuenteWeb fuente; FuenteWeb.Video webVideo;
    /** Mochi Play: cuánto de este capítulo se vio de verdad (adelantar no cuenta) y si ya se avisó a la Biblioteca. */
    com.mochi.guide.domain.Reproducido visto = new com.mochi.guide.domain.Reproducido(null); boolean vistoListo;
    /** Lo último que se marcó solo, para «Deshacer» en «Más» durante unos minutos. */
    com.mochi.guide.data.Biblioteca.Marca ultimaMarca; String ultimaMarcaTexto; long ultimaMarcaHasta;
    String webAudio, medio;   // audio elegido y enlace real del video (null = es la misma «url»)
    boolean audioCambiado;    // ya se pasó solo del doblado al subtitulado
    /** Lo que baja el reproductor: el video de la página, o el enlace mismo. */
    String enlaceVideo() { return medio != null ? medio : url; }

    ExoPlayer player;
    Prefetcher pf, nextPf;

    // Lista de capítulos
    final ArrayList<JSONObject> queue = new ArrayList<>();
    int qi;
    boolean fromQueue;
    ExoPlayer thumbPlayer;
    TextureView thumbView;
    View addBox;
    EditText addInput;
    boolean qualityLocked, userQuality;

    // Recuperación
    int attempts, bufSecs, stableSecs, stuckSecs;
    long lastPos = -1;
    boolean recovering, failed;

    // Vistas
    FrameLayout root;
    SurfaceView surface;
    SubtitleView subs;
    View overlay, panel, home;
    LinearLayout panelList, panelCabeza, buttons;
    TextView detalleView;                      // «Temporada · Capítulo 5 · Nombre», bajo el título
    View panelSombra;                          // oscurece un poco el video detrás del panel: se lee también en escenas claras
    final PanelCapitulos panelCaps = new PanelCapitulos(this);
    TextView titleView, timeView, infoView, panelTitle, toast, liveBadge, homeInfo;
    Bar bar;
    TextView bFirst, bLive, bSpeed, bCache, lastBtn, mState, mRes, mBuf, mDl, mClock;
    EditText urlBox;
    int vw, vh; float par = 1f;
    int fit;
    boolean infoOn;
    long hideAt;

    // 5.0: el mismo APK en el celular. movil = se maneja con el dedo; en la tele nada de esto se crea
    boolean movil, visible;
    static volatile java.lang.ref.WeakReference<PlayerActivity> viva;   // para la IA (ProveedorIA)
    Tactil tactil;
    Sesion sesion;
    String arte, arteProximo;            // imagen del video que se abre, para la pantalla de carga
    int bL, bT, bR, bB, teclado;   // bordes ocupados por la cámara y las barras del sistema
    private boolean parado = true; // girar a mano: el video queda en vertical

    static boolean esMovil(Context c) {
        android.app.UiModeManager m = (android.app.UiModeManager) c.getSystemService(UI_MODE_SERVICE);
        PackageManager pm = c.getPackageManager();
        return (m == null || m.getCurrentModeType() != android.content.res.Configuration.UI_MODE_TYPE_TELEVISION)
                && !pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) && pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }

    // ---------------------------------------------------------------- ciclo de vida

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("p", 0);
        fit = prefs.getInt("fit", 0);
        movil = esMovil(this);
        viva = new java.lang.ref.WeakReference<>(this);
        Ui.init(this);
        mono = Ui.regular; monoB = Ui.medium;
        Media.init(this);
        guia = new AiriGuia(this);   // antes que las pantallas: la de carga ya pregunta si va Airi
        buildUi();
        if (movil) { Movil.ventana(this); sesion = new Sesion(this); }
        limpiarFotos();
        volverAInicio = getIntent().getBooleanExtra(DESDE_INICIO, false);
        cancelarAviso(getIntent());
        handleIntent(getIntent());
        h.post(tick);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        retomar = null;   // lo nuevo que llega manda
        setIntent(i);
        volverAInicio = i.getBooleanExtra(DESDE_INICIO, false);   // lo nuevo que llega decide adónde se vuelve
        inicioAlVolver = false;
        cancelarAviso(i);
        handleIntent(i);
    }

    @Override protected void onStart() {
        super.onStart();
        if (inicioAlVolver) { inicioAlVolver = false; if (irAInicio()) return; }
        visible = true;
        if (portadaVieja) { portadaVieja = false; if (home.getVisibility() == View.VISIBLE) fillHome(false); }
        if (redPendiente != null) { Runnable r = redPendiente; redPendiente = null; r.run(); }
        if (movil && player != null && url != null) {
            if (live) player.seekToDefaultPosition();
            if (player.getPlaybackState() == Player.STATE_IDLE && !failed) player.prepare();
            if (seguirAlVolver) player.setPlayWhenReady(true);
        }
        seguirAlVolver = false;
    }

    @Override protected void onStop() {
        super.onStop();
        visible = false;
        if (movil) {   // en el celular queda en pausa donde iba: al volver está ahí mismo
            h.removeCallbacks(recoverRun);
            if (player != null && player.getPlayWhenReady() && !greeted) seguirAlVolver = true;   // salió antes de la primera imagen: parte al volver
            if (player != null) { savePosition(); player.setPlayWhenReady(false); if (live || recovering) player.stop(); }
            recovering = false;
            if (pf != null) { pf.shutdown(); pf = null; }
            if (nextPf != null) { nextPf.shutdown(); nextPf = null; }
            return;
        }
        if (url != null) {
            if (!privateNow && !live && playingCh == null) try {   // 4.3: al volver sigue el video donde estaba
                retomar = new JSONObject().put("u", url).put("t", title == null ? "" : title)
                        .put("p", !live && player != null ? Math.max(0, player.getCurrentPosition()) : 0);
                if (!headers.isEmpty()) retomar.put("h", new JSONObject(headers));
                retomar.put("cat", volverACatalogo);
                if (paginaOrigen != null) retomar.put("pagina", paginaOrigen);
            } catch (Exception e) { retomar = null; }
            stopPlayback(false); showHome();
        }
    }

    @Override protected void onRestart() {
        super.onRestart();
        final JSONObject r = retomar; retomar = null;
        if (r == null || url != null) return;
        h.post(() -> {
            if (url != null) return;
            Map<String, String> hd = new LinkedHashMap<>();
            JSONObject hj = r.optJSONObject("h");
            if (hj != null) for (Iterator<String> it = hj.keys(); it.hasNext();) { String k = it.next(); hd.put(k, hj.optString(k)); }
            fromQueue = qi >= 0 && qi < queue.size() && r.optString("u").equals(queue.get(qi).optString("u"));   // la lista sigue igual
            if (r.has("pagina")) paginaProxima = r.optString("pagina");   // 5.7: si no, «Seguir viendo» guardaba el stream, que vence
            open(r.optString("u"), r.optString("t", null), hd, "auto", r.optLong("p"), null);
            volverACatalogo = r.optBoolean("cat");
        });
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        Checker.cancel(); // que la revisión de señal no siga andando sin nadie mirando
        stopPlayback();
        if (sesion != null) sesion.cerrar();
        guia.cerrar();
        super.onDestroy();
    }

    /** «Ver ahora» de un aviso: se quita ese aviso al abrir (los botones no lo quitan solos). Solo avisos de esta app. */
    static final String CANCELAR_AVISO = "cancelar_aviso";
    private void cancelarAviso(Intent i) {
        int n = i.getIntExtra(CANCELAR_AVISO, 0);
        if (n != 0) try { ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(n); } catch (Exception ignored) { }
    }

    /** Extra de Mochi Play: al salir del video o de la ficha de cine, volver a sus pantallas. */
    static final String DESDE_INICIO = "desde_inicio";
    /** Se decide con cada intent que llega de afuera (onCreate, onNewIntent), no con los que arma esta actividad. */
    boolean volverAInicio;
    /** Se abrió otra pantalla (navegador de Mochi, video de redes) desde algo de Inicio: al volver aquí, ir a Inicio. */
    private boolean inicioAlVolver;

    /** La ficha de cine de esa película; Atrás vuelve a Inicio. */
    private void abrirPeliculaDeInicio(String clave) {
        MuvixParse.Movie m = null;
        if (clave.length() <= 300 && feed != null) {
            // Inicio pudo leer una cartelera más nueva que la de esta pantalla (ya abierta): se usa la misma, compartida
            Muvix.Home h = Muvix.cached();
            if (h != null && h != feed.muvix) { feed.muvix = h; MuvixTmdb.apply(this, h); feed.regroup(); }
            for (MuvixParse.Movie x : feed.nowMovies) if (clave.equals(x.key)) { m = x; break; }
            if (m == null) for (MuvixParse.Movie x : feed.soonMovies) if (clave.equals(x.key)) { m = x; break; }
        }
        if (m == null) { toast("Esa película ya no está en la cartelera"); if (url == null) showHome(); return; }
        cine.alCerrar = () -> { if (!irAInicio()) showHome(); };
        cine.open(m, feed.merged.get(m.key));
    }

    /** Biblioteca › Canales: abre esa lista (o los favoritos) en el navegador de canales; Atrás vuelve a Mochi Play. */
    /** La lista a la vista se abrió desde Biblioteca: Atrás vuelve allá aunque haya un video pausado debajo (regla 4). */
    private boolean listaDeBiblioteca;

    private void abrirListaDeInicio(Intent i, String id) {
        if (!trustedCaller(i)) { if (url == null) showHome(); return; }
        listaDeBiblioteca = true;
        if ("fav".equals(id)) { openCol(FAV); return; }
        String u = null;
        if (id.matches("l[0-9a-f]{16}")) for (String l : PuenteProvider.listas(this)) if (id.equals(PuenteProvider.id("l", l))) { u = l; break; }
        if (u == null) { toast("Ya no encuentro esa lista"); if (url == null && !irAInicio()) showHome(); return; }
        openList(u, null, false);
    }

    void handleIntent(Intent i) {
        // Mochi Play: una película de la cartelera tocada en Inicio. Solo una clave de la cartelera guardada: nada se abre con ella.
        final String cineClave = i.getStringExtra("cine_clave");
        if (cineClave != null) { abrirPeliculaDeInicio(cineClave); return; }
        // 6.0: una lista IPTV (o tus favoritos) tocada en Biblioteca › Canales. Solo un id opaco de una lista guardada.
        final String listaId = i.getStringExtra("lista_id");
        listaDeBiblioteca = false;
        if (listaId != null) { abrirListaDeInicio(i, listaId); return; }
        // 4.3: la IA (Mochi Hija por shell) pide un canal o un «seguir viendo» por id opaco: nunca manda enlaces
        final String pid = i.getStringExtra("puente_id");
        if (pid != null) {
            if (!trustedCaller(i) || !pid.matches("[acr][0-9a-f]{16}")) { if (url == null) showHome(); return; }
            final int s0 = session; final long g0 = ++puenteGen;
            new Thread(() -> {
                JSONObject r = null;
                try { r = PuenteProvider.resolver(this, pid); } catch (Exception e) { Log.w(TAG, "puente_id", e); }
                final JSONObject fr = r;
                h.post(() -> {
                    if (g0 != puenteGen || s0 != session) return;   // llegó otra cosa mientras buscaba
                    if (fr == null) { toast("Ya no encuentro ese canal o video"); if (url == null) showHome(); return; }
                    Intent n = new Intent().putExtra("url", fr.optString("url")).putExtra("title", fr.optString("title"));
                    if (fr.has("iptv_list")) n.putExtra("iptv_list", fr.optString("iptv_list")).putExtra("iptv_group", fr.optString("iptv_group", ""));
                    if (fr.optJSONObject("headers") != null) n.putExtra("headers", fr.optJSONObject("headers").toString());
                    if (!fr.optString("arte").isEmpty()) arteProximo = fr.optString("arte");
                    if (fr.optLong("position_ms") > 0) n.putExtra("position_ms", fr.optLong("position_ms"));
                    puenteConfiable = true;
                    try { handleIntent(n); } finally { puenteConfiable = false; }
                });
            }, "puente").start();
            return;
        }
        if (!BuildKeys.FUENTE_QA.isEmpty()) FuenteWeb.sinAntes = i.getBooleanExtra("qa_sin_antes", false);
        String u = null;
        if (Intent.ACTION_SEND.equals(i.getAction())) u = firstUrl(i.getStringExtra(Intent.EXTRA_TEXT));
        else if (i.getData() != null) u = i.getDataString();
        else if (i.hasExtra("url")) u = i.getStringExtra("url");
        if (u == null || u.trim().isEmpty()) { if (url == null) showHome(); return; }
        u = Enlace.limpiar(u);
        // Cualquier app puede mandar enlaces: solo las Mochi (misma llave) o adb pueden pasar cabeceras, lista o cola
        final boolean trusted = trustedCaller(i);
        if (!allowedLink(u, trusted)) {
            Log.w(TAG, "Enlace rechazado (esquema no permitido)");
            if (url == null) showHome();
            toast("Ese tipo de enlace no se puede abrir");
            return;
        }
        if (!trusted) {
            int bar = u.indexOf('|'); // «url|Cabecera=valor»: cabeceras escondidas en el enlace
            if (bar > 0) u = u.substring(0, bar);
        }
        if (trusted && url != null && (i.getBooleanExtra("enqueue", false) || "1".equals(i.getStringExtra("enqueue")))) {
            int n = addLinks(u);
            toast(n > 0 ? "Añadido a la lista" : "Eso no parece un enlace");
            return;
        }
        Map<String, String> hd = new LinkedHashMap<>();
        try {
            String js = trusted ? i.getStringExtra("headers") : null;
            if (js != null && !js.isEmpty()) {
                JSONObject o = new JSONObject(js);
                for (Iterator<String> it = o.keys(); it.hasNext();) { String k = it.next(); hd.put(k, o.getString(k)); }
            }
        } catch (Exception e) { Log.w(TAG, "headers", e); }
        String m = i.getStringExtra("mode");
        long pos = i.getLongExtra("position_ms", i.getIntExtra("position_ms", 0));
        String hint = i.getType();
        nextExternal = true;
        nextTcp = i.getBooleanExtra("rtsp_tcp", false);
        nextPrivate = i.getBooleanExtra("no_history", false);
        // 4.4: si este stream lo detectó el navegador de Mochi en una página, guardo la página por si el stream falla con Cloudflare
        paginaProxima = trusted ? i.getStringExtra("pagina_origen") : null;
        // Canal elegido desde el Panel Casita: se carga su lista para poder cambiar de canal con CH+ / CH−
        final String il = trusted ? i.getStringExtra("iptv_list") : null;
        if (il != null) {
            final String ig = i.getStringExtra("iptv_group"), fu = u.trim(), ft = i.getStringExtra("title");
            final Map<String, String> fhd = hd;
            new Thread(() -> {
                final List<Iptv.Ch> all = Iptv.load(this, il);
                h.post(() -> {
                    List<Iptv.Ch> sel = new ArrayList<>();
                    int ix = -1;
                    Iptv.Ch me = null;
                    for (Iptv.Ch c : all) if (ig == null || ig.isEmpty() || ig.equals(c.group)) { if (ix < 0 && fu.equals(c.url)) { ix = sel.size(); me = c; } sel.add(c); }
                    if (me != null && me.headers != null) fhd.putAll(me.headers);
                    if (ix >= 0) { listUrl = il; loadedUrl = null; chAll = all; chPlaying = sel; chIdx = ix; viaIptv = true; markSeen(fu); }
                    open(fu, ft, fhd, "auto", 0, null);
                });
            }, "iptv-panel").start();
            return;
        }
        open(u.trim(), i.getStringExtra("title"), hd, m == null ? "auto" : m, pos, hint);
    }

    /** Esquemas que acepta de cualquier app: los de los intent-filter (http, https, rtsp, ftp) y rtmp. */
    static boolean allowedLink(String u, boolean trusted) {
        String l = u.trim().toLowerCase(Locale.ROOT);
        if (l.startsWith("http://") || l.startsWith("https://") || l.startsWith("rtsp://") || l.startsWith("rtmp://")
                || l.startsWith("ftp://") || l.startsWith("www.")) return true;
        // Las apps Mochi pueden mandar otros canales de una lista IPTV (udp://, rtp://…), pero nunca archivos del equipo
        if (!trusted) return false;
        return !(l.startsWith("file:") || l.startsWith("content:") || l.startsWith("android.resource:")
                || l.startsWith("javascript:") || l.startsWith("data:"));
    }

    /** ¿Lo abrió el propio reproductor, adb (shell) o una app com.mochi.* firmada con nuestra misma llave? */
    boolean trustedCaller(Intent i) {
        if (puenteConfiable) return true;   // 4.3: el pedido de la IA ya se revisó al llegar (puente_id)
        try {
            // getReferrer() devuelve primero estos extras, que cualquier app puede inventar: si vienen, no se confía
            if (i.hasExtra(Intent.EXTRA_REFERRER) || i.hasExtra(Intent.EXTRA_REFERRER_NAME)) return false;
            Uri ref = getReferrer(); // lo pone el sistema con el paquete que lanzó la actividad
            String pkg = ref != null && "android-app".equals(ref.getScheme()) ? ref.getHost() : null;
            if (pkg == null) return false;
            if (pkg.equals(getPackageName()) || pkg.equals("com.android.shell")) return true;
            if (!pkg.startsWith("com.mochi.")) return false;
            return getPackageManager().checkSignatures(getPackageName(), pkg) == PackageManager.SIGNATURE_MATCH;
        } catch (Exception e) {
            return false;
        }
    }

    static String firstUrl(String text) {
        if (text == null) return null;
        return Enlace.primero(text);   // 5.6: sin lo que venga pegado antes o después
    }

    // ---------------------------------------------------------------- abrir un video

    /** Abre un enlace. Acepta también "url|Header=valor&Otro=valor". */
    void open(String u, String t, Map<String, String> hd, String m, long pos, String mimeHint) {
        final boolean inQueue = fromQueue; fromQueue = false;
        stopPlayback(!inQueue);
        paginaOrigen = paginaProxima; paginaProxima = null; redPendiente = null;
        int bar = u.indexOf('|');
        if (bar > 0 && u.startsWith("http")) {
            for (String kv : u.substring(bar + 1).split("&")) {
                int eq = kv.indexOf('=');
                if (eq > 0) hd.put(Uri.decode(kv.substring(0, eq)), Uri.decode(kv.substring(eq + 1)));
            }
            u = u.substring(0, bar);
        }
        { final String fu = u.trim(); playingCh = chPlaying != null && chIdx >= 0 && chIdx < chPlaying.size() && fu.equals(chPlaying.get(chIdx).url) ? chPlaying.get(chIdx) : null; }
        if (u.toLowerCase().startsWith("www.")) u = "http://" + u;
        url = u; headers = hd; mode = m;
        arte = arteProximo; arteProximo = null; volverACatalogo = false; abiertoA = android.os.SystemClock.uptimeMillis(); leidoAntes = false; zoom.quitar(); saltos.reiniciar(); fuente = null; webVideo = null; webAudio = null; medio = null; panelCaps.limpiar(); audioCambiado = false;
        title = t != null && !t.isEmpty() ? t : nombreLimpio(niceName(u));
        live = "live".equals(m);
        rtspTcp = nextTcp; nextTcp = false; privateNow = nextPrivate; nextPrivate = false;
        external = nextExternal; nextExternal = false;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        triedHls = false; triedList = false; failed = false; recovering = false;
        if (!viaIptv) chPlaying = null;
        viaIptv = false;
        attempts = 0; bufSecs = 0; stableSecs = 0; stuckSecs = 0; lastPos = -1;
        qualityLocked = false; userQuality = false; vw = vh = 0;
        JSONObject rec = recent(u);
        resumePos = pos > 0 ? pos : (rec == null ? 0 : rec.optLong("p", 0));
        visto = new com.mochi.guide.domain.Reproducido(rec == null ? null : rec.optString("vt", null)); vistoListo = false;   // al retomar, suma lo ya visto
        final FuenteWeb.Video leido = proximo != null && u.equals(proximo.pagina) ? proximo : null;
        proximo = null; leyendoProximo = false;
        boolean conservar = conservarCache; conservarCache = false;   // el comienzo de este capítulo ya se bajó
        if (!inQueue && !conservar && !prefs.getBoolean("keep", false) && !u.equals(prefs.getString("cached_url", ""))) Media.clear();
        if (!inQueue && privateNow) { queue.clear(); qi = 0; saveQueue(); }
        else if (!inQueue) {
            queue.clear(); qi = 0;
            try { JSONObject e = new JSONObject().put("u", u); if (t != null && !t.isEmpty()) e.put("t", t); if (!hd.isEmpty()) e.put("h", new JSONObject(hd)); queue.add(e); } catch (Exception ignored) {}
            saveQueue();
        }
        if (t == null || t.isEmpty()) title = entryTitle(qi);
        prefs.edit().putString("cached_url", privateNow ? "" : u).apply();
        final int s = ++session;
        home.setVisibility(View.GONE);
        if (catalog != null) catalog.hide();
        if (cine != null) cine.hide();
        hideOverlay();
        greeted = false; dlCheered = false; airiHold = 0; sinRed = false;
        if (chPlaying == null && !privateNow && Enlace.de(u) == null) {
            try {
                JSONObject m0 = meta(u);
                if (m0.optString("s", "").isEmpty()) {
                    JSONObject g0 = Ident.fromName(u);
                    if (g0 != null) { m0.put("s", g0.optString("s")).put("e", g0.optInt("e")).put("src", "nombre"); putMeta(u, m0); }
                }
            } catch (Exception ignored) { }
            if (t == null || t.isEmpty()) title = videoName(u, title);
        }
        ponerTitulo();
        if (movil) { Movil.modoVideo(this, true); tactil.taparse(false); }
        // 5.0: páginas que sabemos leer: el video se ve aquí, no en el navegador
        final FuenteWeb fw = "no".equals(prefs.getString("extraer", "auto")) ? null : FuenteWeb.de(u);
        if (fw != null) { abrirFuente(fw, u, t == null || t.isEmpty(), s, leido != null ? leido : FuenteWeb.tomar(u)); return; }
        // 4.5: sitios que solo abren en un navegador: directo ahí, sin el intento que siempre falla
        if (u.startsWith("https://") && WebVideoActivity.soloNavegador(Uri.parse(u).getHost())) { abrirEnNavegador(!WebVideoActivity.esStream(Uri.parse(u))); return; }
        // 5.6: videos de redes sociales: en su reproductor oficial, a toda la pantalla
        final Enlace en = Enlace.de(u);
        if (en != null) { abrirRed(en, t, s); return; }
        if (Enlace.salida(u)) { fail("Ese enlace es una salida a otra página, no un video"); return; }
        status("Abriendo…", true);
        final String u0 = u, hint = mimeHint;
        final Map<String, String> h0 = new HashMap<>(hd);
        // 5.6: si resulta ser una página web, al navegador de una vez (antes se intentaba dos veces como video)
        final String[] web = playingCh == null && !live && hd.isEmpty() ? new String[1] : null;
        new Thread(() -> {
            final int k = detectar(u0, hint, h0, web);
            if (k == IPTV) { loadList(u0, h0, s); return; }
            if (k == PAGINA) {
                h.post(() -> {
                    if (s != session) return;
                    Enlace e2 = Enlace.de(web[0]);   // un acortador que llevaba a una red
                    if (e2 != null) abrirRed(e2, t, s); else if (Enlace.salida(web[0])) fail("Ese enlace no lleva a un video"); else cuandoSeVea(() -> { String t0 = t == null || t.isEmpty() ? null : t; webPrivado = privateNow; abrirPagina(web[0], t0, false); });
                });
                return;
            }
            h.post(() -> { if (s == session) { kind = k; startPlayer(); } });
        }, "detect").start();
    }

    private boolean portadaVieja;   // el historial cambió con otra pantalla encima: se redibuja al volver, no cada vez
    private Runnable redPendiente;
    /** Android no deja abrir pantallas con la app atrás: si se salió mientras cargaba, se abre al volver. */
    private void cuandoSeVea(Runnable r) { if (visible) r.run(); else redPendiente = r; }

    /** 5.6: averigua qué video es (enlaces cortos o de compartir) y cómo se llama, y lo abre en {@link VideoRed}. */
    private void abrirRed(final Enlace e0, final String t, final int s) {
        final boolean conTitulo = t != null && !t.trim().isEmpty() && !t.matches("(?is)https?://.*") && !t.equals(e0.titulo());
        final boolean privado = privateNow;
        title = conTitulo ? t : e0.titulo(); ponerTitulo();
        status("Abriendo en " + e0.red.nombre + "…", true);
        new Thread(() -> {
            Enlace e = null; boolean red = false;
            for (int i = 0; i < 2 && e == null; i++) {
                try { e = Enlace.resolver(e0); red = false; break; }
                catch (java.io.IOException x) { red = true; Log.w(TAG, "enlace de " + e0.red.nombre + ": " + x.getClass().getSimpleName()); try { Thread.sleep(1000); } catch (InterruptedException y) { return; } }
                if (s != session) return;
            }
            if (e0.falta()) Log.i(TAG, "enlace corto de " + e0.red.nombre + ": " + Enlace.rastro + (e == null ? " (no dice qué video es)" : ""));
            final Enlace fe = e != null || red ? e : e0;   // si no quiso decir qué video es, que lo diga la página en el navegador
            final String[] ti = { null, null };   // título e imagen, si la red los publica
            if (fe != null && !fe.falta()) try {
                JSONObject ya = recent(fe.pagina);
                if (ya != null) { ti[0] = ya.optString("t"); ti[1] = ya.optString("im"); }
                if ((ti[0] == null || ti[0].isEmpty() || ti[0].equals(fe.titulo())) && fe.oembed() != null) {
                    JSONObject o = new JSONObject(Enlace.bajar(fe.oembed()));
                    String n = o.optString("title").replaceAll("\\s+", " ").trim(), a = o.optString("author_name").trim();
                    ti[0] = n.isEmpty() ? (a.isEmpty() ? null : a + " · " + fe.red.nombre) : n.length() > 110 ? n.substring(0, 109).trim() + "…" : n;
                    if (o.optString("thumbnail_url").startsWith("https://")) ti[1] = o.optString("thumbnail_url");
                }
            } catch (Exception x) { Log.i(TAG, "sin título de " + e0.red.nombre + ": " + x.getClass().getSimpleName()); }
            h.post(() -> {
                if (s != session) return;
                if (fe == null) { fail("No pude preguntarle a " + e0.red.nombre + ".\nRevisa el internet"); return; }
                cuandoSeVea(() -> {
                    JSONObject r = recent(fe.pagina);
                    Intent i = new Intent(this, VideoRed.class).putExtra("url", fe.pagina).putExtra("title", conTitulo ? t : ti[0]).putExtra("im", arte != null ? arte : ti[1])
                            .putExtra("pos", r == null ? 0 : r.optLong("p"));
                    if (!privado) i.putExtra("aviso", avisoRed());
                    if (dormirA > 0) i.putExtra("dormir_ms", Math.max(1000, dormirA - System.currentTimeMillis()));
                    stopPlayback(false); showHome();
                    inicioAlVolver = volverAInicio;
                    startActivity(i);
                });
            });
        }, "red").start();
    }
    /** Por aquí {@link VideoRed} (que corre en otro proceso) cuenta por dónde va. Sirve aunque la cierre otro enlace que llegue. */
    private android.os.ResultReceiver avisoRed() {
        android.os.ResultReceiver r = new android.os.ResultReceiver(h) {
            @Override protected void onReceiveResult(int k, Bundle b) {
                if (b == null || b.getString("u") == null || isDestroyed()) return;
                long d = b.getLong("d"), p = b.getLong("p"); boolean fin = b.getBoolean("fin");
                guardarWeb(b.getString("u"), b.getString("t"), b.getString("im"), fin || d < 120000 || p < 30000 || p > d - 30000 ? 0 : p, d, fin || d > 0 && p > d - 30000);
            }
        };
        android.os.Parcel q = android.os.Parcel.obtain();   // al otro proceso solo viaja el canal, no esta clase
        try { r.writeToParcel(q, 0); q.setDataPosition(0); return android.os.ResultReceiver.CREATOR.createFromParcel(q); } finally { q.recycle(); }
    }

    /** Lee la página del capítulo y parte el video en este reproductor. Si no se puede, queda el navegador de Mochi. */
    private void abrirFuente(final FuenteWeb fw, final String u, final boolean sinTitulo, final int s, final FuenteWeb.Video leido) {
        fuente = fw;
        status("Abriendo en " + fw.nombre() + "…", true);
        if (fw.sitioDelVideo() != null) PuenteWeb.calentar(fw.sitioDelVideo());
        new Thread(() -> {
            FuenteWeb.Video v = leido; Exception err = null;
            leidoAntes = leido != null;
            for (int i = 0; i < 2 && v == null; i++) {
                try { v = fw.leer(u); }
                catch (FuenteWeb.SinVideo e) { err = e; break; }
                catch (Exception e) { err = e; try { Thread.sleep(1200); } catch (InterruptedException x) { return; } }
                if (s != session) return;
            }
            // el audio que prefieres en este sitio, y qué tipo de video es (puede preguntar a la red: aquí, no en la pantalla)
            final String quiero = Preferencias.audio(this, fw.prefAudio());   // también la cambia el navegador (:web)
            final String fAudio = v == null || v.audios.isEmpty() ? null : v.audios.containsKey(quiero) ? quiero : v.audios.keySet().iterator().next();
            final int fKind = fAudio == null ? HLS : detect(v.audios.get(fAudio), v.mime, v.headers);
            final FuenteWeb.Video fv = v; final Exception fe = err;
            h.post(() -> {
                if (s != session) return;
                if (fv == null || fAudio == null) {
                    Log.w(TAG, "fuente " + fw.nombre() + ": " + fe);
                    if (fe instanceof FuenteWeb.SinVideo && (!movil || visible)) { toast(fe.getMessage() + ": lo abro en el navegador"); alNavegador(); }
                    else fail(fe == null || fe.getMessage() == null ? "No pude leer la página" : fe.getMessage());
                    return;
                }
                webVideo = fv;
                if (!privateNow && fv.id != null && fv.mal > 0) biblioteca().recordarMal(fv.id, fv.mal);   // para unir con tu biblioteca por MyAnimeList
                if (arte == null && fv.imagen != null) { arte = fv.imagen; if (tactil != null) tactil.imagenCarga(arte); }
                headers.putAll(fv.headers);
                if (sinTitulo && fv.titulo != null) { title = fv.titulo; ponerTituloEnLista(title); if (tactil != null) tactil.tituloCarga(title); }
                webAudio = fAudio;
                panelCaps.alPartir(); ponerTitulo();
                medio = fv.audios.get(webAudio);
                kind = fKind;
                startPlayer();
                if ("DUB".equals(quiero) && !"DUB".equals(webAudio)) toast("Este capítulo no está doblado: va subtitulado");
            });
        }, "fuente").start();
    }

    private long abiertoA; private volatile boolean leidoAntes;
    @Override public void onRenderedFirstFrame() {
        if (abiertoA > 0) Log.i(TAG, "primera imagen en " + (android.os.SystemClock.uptimeMillis() - abiertoA) + " ms" + (leidoAntes ? " (página leída antes)" : ""));
        abiertoA = 0;
    }

    private void ponerTituloEnLista(String t) {
        try { if (qi >= 0 && qi < queue.size() && url.equals(queue.get(qi).optString("u"))) { queue.get(qi).put("t", t); saveQueue(); } } catch (Exception ignored) { }
    }

    /** Cambia de audio cuando cada uno es un video distinto: sigue en el mismo punto y se recuerda. */
    void cambiarAudioWeb(String k, boolean recordar) {
        if (webVideo == null || player == null || !webVideo.audios.containsKey(k) || k.equals(webAudio)) return;
        long pos = resumePos > 0 ? resumePos : player.getCurrentPosition();   // aún cargando: vale el punto de antes
        if (recordar) Preferencias.ponerAudio(this, fuente.prefAudio(), k);
        webAudio = k; medio = webVideo.audios.get(k);
        if (pf != null) { pf.shutdown(); pf = null; }
        h.removeCallbacks(recoverRun); recovering = false; failed = false; attempts = 0; bufSecs = 0; stuckSecs = 0; stableSecs = 0;
        qualityLocked = false; userQuality = false; resumePos = 0;
        boolean sigue = player.getPlayWhenReady();
        cortes.salto();
        player.stop();
        setSource();
        player.seekTo(Math.max(0, pos));
        player.setPlayWhenReady(sigue);
        player.prepare();
        status(fuente.nombreAudio(k) + "…", true);
    }

    /** El reproductor no pudo con el video de la página: se ve en el navegador de Mochi, en el mismo punto. */
    private void alNavegador() {
        String p = url, t0 = title;
        webPrivado = privateNow;
        long pos = resumePos > 0 ? resumePos : player == null ? 0 : player.getCurrentPosition();
        boolean cat = volverACatalogo;
        stopPlayback(false);
        if (cat) { volverACatalogo = false; if (movil) Movil.modoVideo(this, false); volverAFicha(); } else showHome();
        aWeb(p, t0, new Intent(this, WebVideoActivity.class).putExtra("url", p).putExtra("title", t0).putExtra("pagina", true)
                .putExtra("sin_nativo", true).putExtra("pos", pos).putExtra("extraer", extraerOn()));
    }

    // ---- 5.2: saltar opening y ending, siguiente con cuenta, deshacer un salto, velocidad por serie
    final Saltos saltos = new Saltos();
    /** «boton» (lo normal), «auto» (salta solo) o «no» (tampoco pregunta los tiempos). */
    String modoSaltar() { return prefs.getString("saltar", "boton"); }
    Saltos.Oferta oferta(boolean conControles) {
        if (player == null || live || url == null) return null;
        boolean no = "no".equals(modoSaltar());
        if (no && !saltos.tramos.isEmpty()) saltos.tramos = new ArrayList<>();
        Saltos.Oferta o = saltos.ahora(player.getCurrentPosition(), Math.max(0, player.getDuration()), hayEnLista(1), conControles && webVideo != null && !no);
        if (o != null && o.que == Saltos.SIGUIENTE && dormirAlFinal) return new Saltos.Oferta(o.que, o.clave, "Se pausa al terminar · pasar ya", 0);   // no hay cuenta: no va a pasar solo
        return o;
    }
    /** Va a un punto elegido por la persona; si fue lejos, por unos segundos se puede volver. */
    void irA(long p) {
        if (player == null) return;
        saltos.saltoDesde(player.getCurrentPosition(), p, android.os.SystemClock.uptimeMillis());
        player.seekTo(Math.max(0, p));
    }
    void usarOferta(Saltos.Oferta o) {
        if (player == null) return;
        if (o.que == Saltos.SIGUIENTE) { saltoLista(1); return; }
        if (o.que == Saltos.DESHACER) { saltos.volverA = -1; player.seekTo(o.a); return; }
        saltos.ocultas.add(o.clave);
        irA(o.a);
    }
    void ocultarOferta(Saltos.Oferta o) {
        if (o.que == Saltos.DESHACER) saltos.volverA = -1; else saltos.ocultas.add(o.clave);
        if (o.que == Saltos.SIGUIENTE) toast("Al terminar no paso al siguiente");
        if (tactil != null) tactil.ofrecerSiguiente(); else ofrecerEnTele();
    }
    /** Una vez por capítulo, cuando se sabe cuánto dura. */
    private void pedirTiempos() {
        if (saltos.pedido || webVideo == null || webVideo.mal <= 0 || live || player == null || player.getDuration() <= 0 || "no".equals(modoSaltar())) return;
        saltos.pedido = true;
        final int s = session; final long mal = webVideo.mal, d = player.getDuration(); final double n = webVideo.numero;
        new Thread(() -> {
            try { final List<Saltos.Tramo> t = Saltos.pedir(mal, n, d); h.post(() -> { if (s == session) saltos.tramos = t; }); }
            catch (Exception e) { Log.i(TAG, "sin tiempos de AniSkip: " + e.getClass().getSimpleName()); }
        }, "aniskip").start();
    }
    /** Cada segundo: en «auto» salta solo el opening y el ending que no es el final. */
    private void saltarSolo() {
        if (!"auto".equals(modoSaltar()) || player == null || !player.isPlaying()) return;
        Saltos.Oferta o = oferta(false);
        if (o == null || o.que != Saltos.SALTAR || o.clave.equals("recap")) return;
        toast(o.clave.contains("op") ? "Opening saltado" : "Ending saltado");
        usarOferta(o);
    }
    void menuSaltar() {
        List<Item> it = new ArrayList<>();
        String[][] m = { { "boton", "Mostrar el botón" }, { "auto", "Saltar solo" }, { "no", "No ofrecer" } };
        for (final String[] x : m) it.add(new Item(x[1], x[0].equals(modoSaltar()), () -> { prefs.edit().putString("saltar", x[0]).apply(); saltos.pedido = false; closePanel(); }));
        showPanel("Opening y ending", it);
    }
    private JSONObject velocidades() { try { return new JSONObject(prefs.getString("veloc", "{}")); } catch (Exception e) { return new JSONObject(); } }
    /** La velocidad que elegiste para esta serie; los demás videos parten normal. */
    private float velocidadGuardada() { return webVideo == null || webVideo.id == null ? 1f : (float) velocidades().optDouble(webVideo.id, 1); }
    void ponerVelocidad(float v) { if (player != null) { player.setPlaybackParameters(new PlaybackParameters(v)); recordarVelocidad(v); refreshButtons(); } }
    private void recordarVelocidad(float v) {
        if (webVideo == null || webVideo.id == null) return;
        JSONObject o = velocidades();
        try { if (Math.abs(v - 1f) < 0.01f) o.remove(webVideo.id); else o.put(webVideo.id, v); } catch (Exception ignored) { }
        prefs.edit().putString("veloc", o.toString()).apply();
    }

    TextView proximoTele; Saltos.Oferta ofertaTele;
    /** Tele: OK usa lo que se ofrece y Atrás lo oculta (▶❚❚ sigue pausando y ↑ abre el menú). */
    private void ofrecerEnTele() {
        Saltos.Oferta o = null;
        if (player != null && !live && overlay.getVisibility() != View.VISIBLE && player.getPlayWhenReady()) {
            if (webVideo != null) o = oferta(false);
            if (o == null) o = saltos.deshacer(android.os.SystemClock.uptimeMillis());   // se usa con ↑: OK siempre pausa
        }
        if (o != null && proximoTele == null) {
            proximoTele = label("", 16, Ui.INVERSE_ON); proximoTele.setTypeface(monoB); proximoTele.setIncludeFontPadding(false);
            proximoTele.setPadding(dp(22), dp(14), dp(22), dp(14)); proximoTele.setBackground(box(Ui.INVERSE_SURFACE, 24));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END); lp.setMargins(0, 0, dp(Ui.SAFE_H), dp(Ui.SAFE_V + 12));
            root.addView(proximoTele, lp);
        }
        ofertaTele = o;
        if (proximoTele == null) return;
        if (o != null) proximoTele.setText((o.que == Saltos.DESHACER ? "↑   " : "OK   ") + o.texto + (o.que == Saltos.DESHACER ? "" : "      Atrás: ocultar"));
        proximoTele.setVisibility(o != null ? View.VISIBLE : View.GONE);
    }

    private int seguidos;   // capítulos que pasaron solos, sin que nadie toque nada
    private void sigueSolo() {
        if (++seguidos <= 3) { toast("Siguiente capítulo"); otroCapitulo(1); return; }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);   // nadie contesta: la pantalla se puede apagar
        List<Item> it = new ArrayList<>();
        it.add(new Item("Sí, el siguiente capítulo", false, () -> otroCapitulo(1)));
        it.add(new Item("No, salir", false, this::atrasVideo));
        sheet("¿Sigues ahí?", it);
    }
    @Override public void onUserInteraction() { super.onUserInteraction(); seguidos = 0; if (airi != null && airi.despierta()) guia.desperto(); }

    /** Abre otro capítulo del mismo sitio (los que publica la página). */
    void otroCapitulo(int d) {
        String p = webVideo == null ? null : d > 0 ? webVideo.siguiente : webVideo.anterior;
        if (p == null) { toast(d > 0 ? "No hay un capítulo después de este" : "Este es el primero"); return; }
        boolean cat = volverACatalogo; arteProximo = arte; nextPrivate = privateNow;   // en privado, el que sigue también
        conservarCache = proximo != null && p.equals(proximo.pagina);
        open(p, null, new LinkedHashMap<>(), "auto", 0, null);
        volverACatalogo = cat;
    }

    // ---- Mochi Play, etapa 3: marcar solo en tu biblioteca al terminar un capítulo (por MyAnimeList, nunca por nombre)
    void seguirVisto() {
        FuenteWeb.Video v = webVideo;
        if (privateNow || v == null || v.mal <= 0 || v.numero < 1 || vistoListo || visto == null) return;   // en privado no queda rastro
        long dur = player.getDuration();
        if (dur == C.TIME_UNSET || dur <= 0) return;
        long pos = player.getCurrentPosition();
        visto.avance(pos, android.os.SystemClock.uptimeMillis(), player.isPlaying(), player.getPlaybackParameters().speed);
        Long ending = null;
        for (Saltos.Tramo t : saltos.tramos) if (t.ed()) { ending = t.ini; break; }
        if (!com.mochi.guide.domain.Visto.INSTANCE.terminado(pos, dur, ending, visto.getVistoMs())) return;
        vistoListo = true;
        visto = new com.mochi.guide.domain.Reproducido(null);   // así al reabrirlo (o tras «Deshacer») no se vuelve a marcar solo
        final String u = url;
        biblioteca().alTerminarLuego((int) v.mal, v.numero, r -> h.post(() -> { if (!isDestroyed()) alTerminar(r, u); }));
    }

    void alTerminar(com.mochi.guide.data.Biblioteca.AlTerminar r, String u) {
        if (r instanceof com.mochi.guide.data.Biblioteca.AlTerminar.Marcado) {
            com.mochi.guide.data.Biblioteca.AlTerminar.Marcado m = (com.mochi.guide.data.Biblioteca.AlTerminar.Marcado) r;
            ultimaMarca = m.getMarca(); ultimaMarcaHasta = System.currentTimeMillis() + 10 * 60000;
            ultimaMarcaTexto = m.getTitulo() + ": ep. " + m.getEpisodio();
            toast("✓ " + ultimaMarcaTexto + " marcado en tu biblioteca · Deshacer en «Más»");
        } else if (r instanceof com.mochi.guide.data.Biblioteca.AlTerminar.Preguntar) {
            com.mochi.guide.data.Biblioteca.AlTerminar.Preguntar q = (com.mochi.guide.data.Biblioteca.AlTerminar.Preguntar) r;
            toast(q.getTitulo() + ": ibas en el " + q.getIbas() + ". No marqué el " + q.getEpisodio() + " porque te saltaste capítulos");
        } else if (r instanceof com.mochi.guide.data.Biblioteca.AlTerminar.NoLaSigues) {
            com.mochi.guide.data.Biblioteca.AlTerminar.NoLaSigues n = (com.mochi.guide.data.Biblioteca.AlTerminar.NoLaSigues) r;
            toast(n.getTitulo() + " no está en tu biblioteca: agrégala desde su ficha para llevar la cuenta");
        }
    }

    void deshacerMarca() {
        final com.mochi.guide.data.Biblioteca.Marca m = ultimaMarca; final String txt = ultimaMarcaTexto;
        ultimaMarca = null;
        if (m == null) return;
        biblioteca().deshacerLuego(m, ok -> h.post(() -> toast(ok ? "Listo: " + txt + " ya no está marcado" : "No pude deshacerlo: cambió después. Corrígelo en su ficha")));
    }

    /** Vuelve a la ficha del catálogo desde donde se abrió el video. */
    void volverAFicha() { catalog.volver(); }

    // ---- Capítulos vistos en cada sitio, por serie (no se borran al limpiar el historial). Su dueño es la Biblioteca:
    // desde Mochi Play viven en su base, junto a tu seguimiento. Los de la 5.x los pasa VistosViejos una vez.
    private com.mochi.guide.data.Biblioteca biblioteca() { return com.mochi.guide.data.AppGraph.Companion.get(this).getBiblioteca(); }
    java.util.Set<String> vistos(String slug) { return new java.util.HashSet<>(biblioteca().vistosEnSitio(slug)); }
    void marcarVisto(String slug, double n, boolean si) { biblioteca().marcarEnSitio(slug, FuenteWeb.numero(n), si); }

    // ---- 5.1: temporizador para dormir
    private boolean dormirAlFinal; private long dormirA;
    private final Runnable dormir = new Runnable() { @Override public void run() {
        if (player == null && url != null) { h.postDelayed(this, 5000); return; }   // justo cargando otro capítulo
        dormirA = 0;
        if (player == null || !player.getPlayWhenReady()) return;
        final float v0 = player.getVolume();
        for (int i = 1; i <= 10; i++) { final int k = i; h.postDelayed(() -> { if (player != null) player.setVolume(v0 * (10 - k) / 10f); }, i * 700L); }   // baja de a poco
        h.postDelayed(() -> { if (player != null) { player.setPlayWhenReady(false); player.setVolume(v0); savePosition(); } if (!movil) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }, 7600);
    } };
    /** min: minutos; 0 = apagado; -1 = al terminar lo que se ve. */
    void ponerDormir(int min) {
        h.removeCallbacks(dormir); dormirAlFinal = min < 0; dormirA = 0;
        if (min > 0) { dormirA = System.currentTimeMillis() + min * 60000L; h.postDelayed(dormir, min * 60000L); }
        toast(min > 0 ? "Se pausa en " + min + " minutos" : min < 0 ? "Se pausa al terminar" : "Temporizador apagado");
    }
    String textoDormir() { return dormirAlFinal ? "al terminar" : dormirA > 0 ? "en " + Math.max(1, Math.round((dormirA - System.currentTimeMillis()) / 60000.0)) + " min" : "apagado"; }
    void menuDormir() {
        List<Item> it = new ArrayList<>();
        for (final int m : new int[] { 15, 30, 45, 60, 90 }) it.add(new Item("En " + m + " minutos", false, () -> { closePanel(); ponerDormir(m); }));
        if (!live) it.add(new Item("Al terminar " + (webVideo != null ? "el capítulo" : "el video"), dormirAlFinal, () -> { closePanel(); ponerDormir(-1); }));
        if (dormirAlFinal || dormirA > 0) it.add(new Item("Apagar el temporizador (" + textoDormir() + ")", false, () -> { closePanel(); ponerDormir(0); }));
        showPanel("Temporizador para dormir", it);
    }

    /** true = se abrió desde la ficha del catálogo: Atrás vuelve ahí y no a la portada. */
    boolean volverACatalogo;

    /** «Mi.video_01.mp4» → «Mi video 01». */
    static String nombreLimpio(String n) {
        String s = n.replaceFirst("(?i)\\.(m3u8|mpd|mp4|mkv|webm|mov|m4v|avi|ts|m3u)$", "");
        return s.equals(n) || s.isEmpty() ? n : s.replaceAll("[._+]+", " ").trim();
    }
    static String niceName(String u) {
        try {
            Uri x = Uri.parse(u);
            String seg = x.getLastPathSegment();
            if (seg != null && seg.length() > 2 && !seg.toLowerCase().matches("(index|master|playlist|chunklist|manifest)\\..*")) return seg;
            return x.getHost() == null ? u : x.getHost();
        } catch (Exception e) { return u; }
    }

    /** HLS por extensión o Content-Type; RTSP por esquema; el resto, progresivo. */
    static int detect(String u, String hint, Map<String, String> hd) { return detectar(u, hint, hd, null); }
    /** Con «pagina» también responde PAGINA si es una página web: ahí queda su dirección final (https). */
    static int detectar(String u, String hint, Map<String, String> hd, String[] pagina) {
        String l = u.toLowerCase();
        if (l.startsWith("rtsp:")) return RTSP;
        String path = l.split("[?#]")[0];
        if (l.startsWith("ftp:") || l.startsWith("smb:")) return path.endsWith(".m3u8") ? HLS : PROG;
        if (path.endsWith(".m3u8")) return HLS;
        if (path.endsWith(".mpd")) return DASH;
        if (path.matches(".*\\.(mp4|mkv|webm|mov|m4v|avi|flv|mp3|aac|m4a|ogg|flac|wav)$")) return PROG;
        if (hint != null) {
            String t = hint.toLowerCase();
            if (t.contains("mpegurl")) return HLS;
            if (t.contains("dash")) return DASH;
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(7000); c.setReadTimeout(7000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Media.UA);
            for (Map.Entry<String, String> e : hd.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
            String ct = String.valueOf(c.getContentType()).toLowerCase();
            String fin = c.getURL().getPath().toLowerCase();
            boolean html = pagina != null && (ct.startsWith("text/html") || ct.startsWith("application/xhtml")) && c.getURL().getPort() == -1 && Enlace.host(c.getURL().toString()) != null && !c.getURL().getHost().matches("[0-9.]+");
            if (html) pagina[0] = c.getURL().toString().replaceFirst("^(?i)http:", "https:");
            int codigo = html ? c.getResponseCode() : 200;   // algunos sitios solo le responden a un navegador
            if ((codigo == 400 || codigo == 401 || codigo == 403 || codigo == 429 || codigo == 503) && !WebVideoActivity.esStream(Uri.parse(pagina[0]))) return PAGINA;
            if (ct.contains("dash+xml") || fin.endsWith(".mpd")) return DASH;
            if (ct.contains("mpegurl") || ct.startsWith("text/") || ct.contains("octet-stream") || ct.equals("null") || fin.endsWith(".m3u") || fin.endsWith(".m3u8")) {
                byte[] buf = new byte[8192];
                int n = 0, r;
                java.io.InputStream in = c.getInputStream();
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
                String head = new String(buf, 0, n, "ISO-8859-1");
                if (head.replace("\uFEFF", "").trim().startsWith("#EXTM3U") || head.contains("#EXTINF"))
                    return Iptv.looksLikeList(head) ? IPTV : HLS;
                if (html && head.contains("<")) return PAGINA;
            }
            if (ct.contains("mpegurl") || fin.endsWith(".m3u8")) return HLS;
        } catch (Exception e) {
            Log.w(TAG, "detect " + e);
        } finally {
            if (c != null) c.disconnect();
        }
        return l.contains("m3u8") ? HLS : PROG;
    }

    void startPlayer() {
        if (player == null) {
            DefaultLoadControl lc = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30000, 90000, 2000, 4000)
                    .setTargetBufferBytes(56 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build();
            DefaultRenderersFactory rf = new DefaultRenderersFactory(this).setEnableDecoderFallback(true);
            player = new ExoPlayer.Builder(this, rf).setLoadControl(lc)
                    .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build();
            player.setVideoSurfaceView(surface);
            player.addListener(this);
            if (movil) {   // una llamada u otra app con sonido lo pausa, y sacar los audífonos también
                player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
                player.setHandleAudioBecomingNoisy(true);
            }
        }
        Media.noCache = live || kind == RTSP;
        player.setPlaybackParameters(new PlaybackParameters(velocidadGuardada()));
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
        setSource();
        player.setPlayWhenReady(puedeSonar());
        player.prepare();
    }

    private boolean seguirAlVolver;
    /** En el celular nada parte con la app atrás o la pantalla apagada: queda listo, y parte al volver. */
    private boolean puedeSonar() {
        if (!movil || visible) return true;
        seguirAlVolver = true;
        return false;
    }

    void setSource() {
        MediaItem.Builder mb = new MediaItem.Builder().setUri(enlaceVideo());
        if (kind == HLS) mb.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (kind == DASH) mb.setMimeType(MimeTypes.APPLICATION_MPD);
        // En vivo: un poco más atrás del borde para absorber cortes.
        mb.setLiveConfiguration(new MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(20000).build());
        MediaItem item = mb.build();
        MediaSource src;
        if (kind == RTSP) {
            src = new RtspMediaSource.Factory().setForceUseRtpTcp(rtspTcp).setTimeoutMs(8000).createMediaSource(item);
        } else {
            DataSource.Factory f = Media.routing(this, headers);
            src = new DefaultMediaSourceFactory(this).setDataSourceFactory(f)
                    .setLoadErrorHandlingPolicy(policy).createMediaSource(item);
        }
        player.setMediaSource(src, true);
    }

    /** Reintentos con espera creciente; los 4xx se rinden pronto. */
    final LoadErrorHandlingPolicy policy = new DefaultLoadErrorHandlingPolicy() {
        @Override public long getRetryDelayMsFor(LoadErrorInfo i) {
            if (super.getRetryDelayMsFor(i) == C.TIME_UNSET) return C.TIME_UNSET;
            if (i.exception instanceof HttpDataSource.InvalidResponseCodeException) {
                int c = ((HttpDataSource.InvalidResponseCodeException) i.exception).responseCode;
                if (c >= 400 && c < 500 && c != 408 && c != 429 && i.errorCount > 2) return C.TIME_UNSET;
            }
            return Math.min(1000L << Math.min(i.errorCount - 1, 3), 8000);
        }
        @Override public int getMinimumLoadableRetryCount(int dataType) { return webVideo != null ? 2 : 6; }
    };

    void stopPlayback() { stopPlayback(true); }

    void stopPlayback(boolean clear) {
        session++;
        if (nextPf != null) { nextPf.shutdown(); nextPf = null; }
        h.removeCallbacks(recoverRun);
        if (pf != null) { pf.shutdown(); pf = null; }
        if (player != null) {
            guia.alTerminar();   // salió en los créditos del último capítulo: Airi lo celebra al volver
            savePosition();
            player.removeListener(this);
            player.release();
            player = null;
        }
        if (clear && url != null && !conservarCache && !prefs.getBoolean("keep", false)) Media.clear();
        url = null;
        if (tactil != null) tactil.fin();
        if (proximoTele != null) proximoTele.setVisibility(View.GONE);
        if (sesion != null) sesion.actualizar();
        subs.setCues(new ArrayList<>());
    }

    /** Guarda lo que se estaba viendo: los videos en «recents» (con dónde quedaste) y los canales en «chrecents». */
    void savePosition() {
        if (player == null || url == null || privateNow) return;
        long pos = 0;
        long dur = player.getDuration();
        if (!live && dur != C.TIME_UNSET && dur > 120000) {
            pos = player.getCurrentPosition();
            if (pos < 30000 || pos > dur - 30000 || player.getPlaybackState() == Player.STATE_ENDED) pos = 0;
        }
        try {
            Iptv.Ch ch = playingCh != null && url.equals(playingCh.url) ? playingCh : null;
            boolean channel = ch != null || live;
            String key = channel ? "chrecents" : "recents";
            final String cu = channel ? url : claveHistorial();
            JSONObject me = new JSONObject().put("u", cu).put("t", title);
            if (!headers.isEmpty() && cu.equals(url)) me.put("h", new JSONObject(headers));
            if (channel) { me.put("lv", true); if (ch != null) { me.put("ch", ch.logo); if (ch.list != null) me.put("l", ch.list); } }
            else {
                JSONObject old0 = recent(cu);
                boolean sinDato = dur == C.TIME_UNSET || resumePos > 0;   // falló o salió antes de llegar a donde quedó
                if (sinDato && old0 != null && old0.optLong("p") > 0) { me.put("p", old0.optLong("p")); if (old0.optLong("d") > 0) me.put("d", old0.optLong("d")); }
                else { me.put("p", pos); if (dur != C.TIME_UNSET && dur > 0) me.put("d", dur); }
                if (webVideo != null && visto != null) me.put("vt", visto.texto());
                if (pos == 0 && dur != C.TIME_UNSET && dur > 0) me.put("fin", player.getPlaybackState() == Player.STATE_ENDED || player.getCurrentPosition() > dur - 30000);
                me.put("w", System.currentTimeMillis());
            }
            // 5.0: cada capítulo guarda su minuto; en pantalla se agrupan por serie. Al terminar uno, primero queda el siguiente
            JSONArray old = new JSONArray(prefs.getString(key, "[]")), neu = new JSONArray();
            String sigU = null;
            if (webVideo != null && webVideo.id != null && !channel && dur != C.TIME_UNSET && dur > 300000 && player.getCurrentPosition() > dur - 120000) marcarVisto(webVideo.id, webVideo.numero, true);
            if (webVideo != null && !channel && webVideo.siguiente != null && dur != C.TIME_UNSET && dur > 300000 && player.getCurrentPosition() > dur - 90000) {
                sigU = webVideo.siguiente;
                JSONObject ya = recent(sigU);
                double n = -1;
                for (double d : webVideo.capitulos) if (d > webVideo.numero && (n < 0 || d < n)) n = d;
                neu.put(ya != null && ya.optLong("p") > 0 ? ya : new JSONObject().put("u", sigU).put("t", (webVideo.serie == null ? "" : webVideo.serie + " · ") + FuenteWeb.numero(n))
                        .put("p", 0).put("sig", true).put("w", System.currentTimeMillis()));
            }
            if (webVideo != null && webVideo.captura != null) { me.put("im", webVideo.captura); if (sigU != null && neu.length() > 0 && !neu.getJSONObject(0).has("im")) neu.getJSONObject(0).put("im", webVideo.captura); }
            else if (!channel && arte != null && arte.startsWith("https://")) me.put("im", arte);   // sin foto propia, el afiche
            else if (!channel) { JSONObject ya = recent(cu); if (ya != null && !ya.optString("im").isEmpty()) me.put("im", ya.optString("im")); }
            neu.put(me);
            for (int i = 0; i < old.length() && neu.length() < (channel ? 30 : 80); i++) {
                String ou = old.getJSONObject(i).optString("u");
                if (!cu.equals(ou) && !ou.equals(sigU)) neu.put(old.getJSONObject(i));
            }
            prefs.edit().putString(key, neu.toString()).apply();
        } catch (Exception e) { Log.w(TAG, "recents", e); }
    }

    /** Todo lo reciente por enlace, leído una vez: para listas largas. */
    java.util.Map<String, JSONObject> recientes() {
        java.util.Map<String, JSONObject> m = new java.util.HashMap<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) { JSONObject x = a.getJSONObject(i); m.putIfAbsent(x.optString("u"), x); }
        } catch (Exception ignored) {}
        return m;
    }
    JSONObject recent(String u) {
        try {
            JSONArray a = new JSONArray(prefs.getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) if (u.equals(a.getJSONObject(i).optString("u"))) return a.getJSONObject(i);
        } catch (Exception ignored) {}
        return null;
    }

    // ---------------------------------------------------------------- eventos del reproductor

    final Cortes cortes = new Cortes();
    String cortesDe;

    @Override public void onPositionDiscontinuity(Player.PositionInfo a, Player.PositionInfo b, int motivo) {
        if (motivo != Player.DISCONTINUITY_REASON_INTERNAL && !recovering) cortes.salto();
    }

    @Override public void onPlaybackStateChanged(int st) {
        if (url != null && !url.equals(cortesDe)) { cortesDe = url; cortes.reiniciar(); }
        if (st == Player.STATE_BUFFERING && player != null && player.getPlayWhenReady() && player.getCurrentPosition() > 1000) cortes.corta();
        else if (st == Player.STATE_READY || st == Player.STATE_ENDED) cortes.sigue();
        if (st == Player.STATE_READY) {
            final long desde = live ? 0 : resumePos;
            if (resumePos > 0) {
                long p = resumePos; resumePos = 0;
                if (!live && player.isCurrentMediaItemSeekable()) player.seekTo(p);
            }
            if (!recovering) status(null, false);
            if (!greeted) { greeted = true; String t = guia.alPartir(desde); airiCharla(Airi.WAVE, t, t.length() > 42 ? 4000 : 2600); }
            else if (sinRed) airiCharla(Airi.JUMP, AiriSabe.VOLVIO, 1800);
            sinRed = false;
        } else if (st == Player.STATE_BUFFERING) {
            if (!recovering && !failed) status(null, true);
        } else if (st == Player.STATE_ENDED && dormirAlFinal) {
            dormirAlFinal = false; status(null, false); savePosition(); player.setPlayWhenReady(false);
            if (!movil) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else if (st == Player.STATE_ENDED) {
            status(null, false);
            if (live || kind == RTSP) recover("terminó el directo");
            else if (qi + 1 < queue.size() && !saltos.ocultas.contains("sig")) { toast("Siguiente: " + entryTitle(qi + 1)); playIndex(qi + 1); }
            else if (webVideo != null && webVideo.siguiente != null && !saltos.ocultas.contains("sig")) sigueSolo();
            else { String t = guia.alTerminar(); if (t == null || movil) toast(t == null ? "Fin del video" : t.replace('\n', ' ')); else airiCharla(Airi.JUMP, t, 9000); h.postDelayed(() -> { if (player != null && player.getPlaybackState() == Player.STATE_ENDED) { boolean cat = volverACatalogo; stopPlayback(); if (cat) { volverACatalogo = false; if (movil) Movil.modoVideo(this, false); volverAFicha(); } else if (!irAInicio()) showHome(); } }, 2500); }
        }
        pantalla();
        refreshButtons();
    }

    @Override public void onPlayWhenReadyChanged(boolean p, int motivo) { pantalla(); }
    /** Encendida solo mientras se ve algo: ni en pausa, ni con un error, ni al terminar (te puedes haber quedado dormido). */
    void pantalla() {
        if (url == null || player == null) return;
        if (!movil) { if (player.isPlaying()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); return; }
        int st = player.getPlaybackState();
        Movil.pantallaEncendida(this, !failed && player.getPlayWhenReady() && (st == Player.STATE_READY || st == Player.STATE_BUFFERING));
    }
    @Override public void onIsPlayingChanged(boolean p) { pantalla(); refreshButtons(); if (sesion != null) { sesion.actualizar(); Movil.pipAuto(this); } }

    /** Si el propio video trae su título (mp4/mkv con metadatos), se guarda para el historial. */
    @Override public void onMediaMetadataChanged(androidx.media3.common.MediaMetadata md) {
        if (md.title == null || url == null || live || chPlaying != null || privateNow) return;
        String t = md.title.toString().trim();
        if (t.length() < 3 || t.equalsIgnoreCase(niceName(url))) return;
        try { JSONObject m = meta(url); if (!t.equals(m.optString("t"))) { m.put("t", t); putMeta(url, m); } } catch (Exception ignored) { }
    }

    @Override public void onTimelineChanged(Timeline t, int reason) {
        if (player == null || t.isEmpty()) return;
        boolean was = live;
        if ("live".equals(mode)) live = true;
        else if ("vod".equals(mode)) live = false;
        else live = player.isCurrentMediaItemLive() || (kind == RTSP);
        if (live != was) Log.i(TAG, "en vivo = " + live);
        Media.noCache = live || kind == RTSP;
        refreshButtons();
    }

    /** El video de la página viene en un formato que este equipo no sabe mostrar (se oiría sin imagen): al navegador, que trae el suyo. */
    @Override public void onTracksChanged(Tracks t) {
        if (webVideo == null || player == null || t.isEmpty() || !t.containsType(C.TRACK_TYPE_VIDEO) || t.isTypeSupported(C.TRACK_TYPE_VIDEO, true)) return;
        Log.w(TAG, "sin decodificador para el video de " + fuente.nombre());
        final int s = session;
        h.post(() -> {
            if (s != session || webVideo == null) return;
            if (movil && !visible) { fail("Este equipo no puede mostrar este video"); return; }
            toast("Este equipo no trae el decodificador de este video: sigo en el navegador"); alNavegador();
        });
    }

    @Override public void onVideoSizeChanged(VideoSize v) {
        if (v.width == 0 || v.height == 0) return;
        vw = v.width; vh = v.height; par = v.pixelWidthHeightRatio <= 0 ? 1f : v.pixelWidthHeightRatio;
        applyFit();
        if (movil) Movil.pipAuto(this);
    }

    @Override public void onCues(CueGroup g) { subs.setCues(g.cues); }

    @Override public void onPlayerError(PlaybackException e) {
        Log.w(TAG, "error " + e.getErrorCodeName(), e);
        int c = e.errorCode;
        if (webVideo != null) {
            fallaWeb(describe(e), e.getCause() instanceof HttpDataSource.InvalidResponseCodeException);
            return;
        }
        // Un .m3u8 que no era un video sino una lista de canales
        if (kind == HLS && !triedList && c >= 3000 && c < 4000) {
            triedList = true;
            final String u0 = url; final Map<String, String> h0 = new HashMap<>(headers); final int s0 = session;
            status("Revisando si es una lista de canales…", true);
            new Thread(() -> loadList(u0, h0, s0), "iptv").start();
            return;
        }
        // Enlace sin extensión que resultó ser una lista HLS
        if (kind == PROG && !triedHls && (c == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || c == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)) {
            triedHls = true; kind = HLS; setSource(); player.prepare(); return;
        }
        // 4.4: el sitio protege el video con Cloudflare → abrirlo en el navegador de Mochi (pasa la revisión como Chrome)
        if (esCloudflare(e) && url != null && url.startsWith("https://")) {
            // si el stream lo había detectado el navegador en una página, vuelvo a esa página y me quedo ahí (sin reintentar el nativo)
            if (paginaOrigen != null) { String p0 = paginaOrigen; paginaOrigen = null; webPrivado = privateNow; abrirPagina(p0, title, true); return; }
            abrirEnNavegador(false);
            return;
        }
        // 4.4: no era un video sino una página web (p. ej. la página del capítulo): se muestra en el navegador de Mochi
        if ((triedHls || triedList) && url != null && url.startsWith("https://") && (c == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || c == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED || c == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED)) {
            abrirEnNavegador(true);
            return;
        }
        boolean net = c == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW || (c >= 2000 && c < 3000) || c == PlaybackException.ERROR_CODE_TIMEOUT
                || kind == RTSP || live;
        boolean http4 = c == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS || c == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND;
        int limit = http4 ? 3 : (net ? 40 : 2);
        if (attempts >= limit) { fail(describe(e)); return; }
        recover(describe(e));
    }

    /** El video de una página no anduvo: se reintenta un par de veces; después el otro audio, y al final el navegador. Nunca en círculos. */
    private void fallaWeb(String why, boolean elSitioDijoNo) {
        if (!elSitioDijoNo && !hayRed()) { recover(why); attempts = 0; return; }   // sin internet, cambiar de reproductor no sirve ni cuenta como intento
        if (!elSitioDijoNo && attempts < 2) { recover(why); return; }
        String otro = fuente.audioDeRespaldo(webAudio);
        if (otro != null && webVideo.audios.containsKey(otro) && !audioCambiado) {
            audioCambiado = true; toast("Ese audio no abrió: va en " + fuente.nombreAudio(otro).toLowerCase(Locale.ROOT)); cambiarAudioWeb(otro, false); return;
        }
        if (movil && !visible) { fail(why); return; }   // con la app atrás no se abre nada
        toast("Aquí no abrió: sigo en el navegador"); alNavegador();
    }

    boolean redMedida() {
        try { return ((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).isActiveNetworkMetered(); } catch (Exception e) { return false; }
    }
    boolean hayRed() {
        try {   // con internet de verdad, no solo conectado al router
            android.net.ConnectivityManager c = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkCapabilities n = c.getNetworkCapabilities(c.getActiveNetwork());
            return n != null && n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) { return true; }
    }

    /** 4.5: ¿sacar el video de las páginas para verlo en este reproductor? «auto»: sí, salvo en una red de uso medido. */
    boolean extraerOn() {
        String m = prefs.getString("extraer", "auto");
        if (!"auto".equals(m)) return "si".equals(m);
        try { return !((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).isActiveNetworkMetered(); }
        catch (Exception e) { return true; }
    }

    // ---- 4.5: monitor de FPS (Películas y series → Ajustes; en el navegador también con MENÚ)
    private TextView fpsView;
    private long fpsAntes, fpsHora;
    private androidx.media3.exoplayer.DecoderCounters fpsDe;
    final Runnable fpsTick = new Runnable() { @Override public void run() {
        h.removeCallbacks(this);
        if (isFinishing() || isDestroyed()) return;
        boolean on = prefs.getBoolean("monitor", false);
        androidx.media3.exoplayer.DecoderCounters c = on && player != null && url != null ? player.getVideoDecoderCounters() : null;
        Format v = c == null ? null : player.getVideoFormat();
        if (v == null) { if (fpsView != null) fpsView.setVisibility(View.GONE); fpsDe = null; }
        else {
            c.ensureUpdated();
            long t = android.os.SystemClock.uptimeMillis();
            double f = c != fpsDe || t <= fpsHora ? 0 : (c.renderedOutputBufferCount - fpsAntes) * 1000.0 / (t - fpsHora);
            fpsDe = c; fpsAntes = c.renderedOutputBufferCount; fpsHora = t;
            if (fpsView == null) { fpsView = vistaMonitor(PlayerActivity.this); root.addView(fpsView); }
            fpsView.setVisibility(View.VISIBLE);
            fpsView.setText(textoMonitor(f, (long) c.renderedOutputBufferCount + c.droppedBufferCount, c.droppedBufferCount, v.width, v.height,
                    player.getTotalBufferedDuration() / 1000.0, !player.getPlayWhenReady(), cortes.texto()));
        }
        if (on) h.postDelayed(this, 1000);
    } };

    static TextView vistaMonitor(android.content.Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        TextView t = new TextView(c);
        t.setTextColor(0xFFFFFFFF); t.setTextSize(13); t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setBackgroundColor(0xB0000000);
        t.setPadding(Math.round(8 * d), Math.round(5 * d), Math.round(8 * d), Math.round(5 * d));
        t.setFocusable(false);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP | android.view.Gravity.START);
        lp.setMargins(Math.round(24 * d), Math.round(16 * d), 0, 0);
        t.setLayoutParams(lp);
        return t;
    }

    static String textoMonitor(double fps, long total, long perdidos, int w, int alto, double buffer, boolean pausa, String cortes) {
        return String.format(Locale.US, "%s · %d×%d\nCuadros perdidos: %d de %d (%.1f%%)%s\n%s",
                pausa ? "En pausa" : String.format(Locale.US, "%.0f FPS", fps), w, alto, perdidos, total, total == 0 ? 0 : perdidos * 100.0 / total,
                buffer < 0 ? "" : String.format(Locale.US, "\nBuffer: %.0f s", buffer), cortes);
    }

    void abrirEnNavegador(boolean pagina) {
        final String u0 = url, t0 = title;
        stopPlayback(false); showHome();
        startActivity(new Intent(this, WebVideoActivity.class).putExtra("url", u0).putExtra("title", t0).putExtra("pagina", pagina).putExtra("extraer", extraerOn()));
    }

    /** Abre una página en el navegador de Mochi. sinNativo: no volver a probar el reproductor nativo (ya falló con Cloudflare). */
    void abrirPagina(String pag, String t0, boolean sinNativo) {
        stopPlayback(false); showHome();
        verPagina(pag, t0, sinNativo);
    }

    /** Igual, pero sin tocar lo que hay debajo: al volver se sigue en la misma pantalla (el catálogo). */
    void verPagina(String pag, String t0, boolean sinNativo) {
        JSONObject r = recent(pag);
        aWeb(pag, t0, new Intent(this, WebVideoActivity.class).putExtra("no_history", webPrivado).putExtra("url", pag).putExtra("title", t0).putExtra("pos", r == null ? 0 : r.optLong("p"))
                .putExtra("pagina", true).putExtra("sin_nativo", sinNativo).putExtra("extraer", extraerOn()));
    }

    private String webUrl, webTitulo;
    private boolean webPrivado;   // pedido sin dejar rastro: tampoco si termina en el navegador
    private void aWeb(String u, String t, Intent i) {
        webUrl = webPrivado ? null : u; webPrivado = false; webTitulo = t;
        if (dormirA > 0) i.putExtra("dormir_ms", Math.max(1000, dormirA - System.currentTimeMillis()));
        inicioAlVolver = volverAInicio;
        startActivityForResult(i, 7);
    }

    /** Lo que se alcanzó a ver en el navegador de Mochi también queda en «Seguir viendo». */
    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        if (req != 7 || d == null || webUrl == null) return;
        long p = d.getLongExtra("pos", 0), dur = d.getLongExtra("dur", 0);
        if (p < 30000) return;
        boolean fin = dur > 120000 && p > dur - 30000;
        String t = webTitulo != null ? webTitulo : d.getStringExtra("titulo");
        guardarWeb(webUrl, t, null, fin ? 0 : p, dur, fin);
    }
    /** Deja en «Seguir viendo» lo que se vio en otra pantalla. p: por dónde va (0 = desde el comienzo). */
    private void guardarWeb(String webUrl, String t, String im, long p, long dur, boolean fin) {
        try {
            JSONArray old = new JSONArray(prefs.getString("recents", "[]")), neu = new JSONArray();
            JSONObject me = new JSONObject().put("u", webUrl).put("t", t == null || t.isEmpty() ? niceName(webUrl) : t).put("p", p).put("fin", fin).put("w", System.currentTimeMillis());
            if (dur > 0) me.put("d", dur);
            JSONObject ya = recent(webUrl);
            if (im == null || !im.startsWith("https://")) im = ya == null ? "" : ya.optString("im");
            if (!im.isEmpty()) me.put("im", im);
            neu.put(me);
            for (int i = 0; i < old.length() && neu.length() < 80; i++) if (!webUrl.equals(old.getJSONObject(i).optString("u"))) neu.put(old.getJSONObject(i));
            prefs.edit().putString("recents", neu.toString()).apply();
            FuenteWeb fw = FuenteWeb.de(webUrl);
            if (fin && fw != null) marcarVisto(FuenteWeb.serieDe(webUrl), fw.capituloDelEnlace(webUrl), true);
            if (!visible) portadaVieja = true; else if (home.getVisibility() == View.VISIBLE) fillHome(false);
        } catch (Exception e) { Log.w(TAG, "recents web", e); }
    }

    static boolean esCloudflare(PlaybackException e) {
        Throwable t = e.getCause();
        return t instanceof HttpDataSource.InvalidResponseCodeException && esCloudflare((HttpDataSource.InvalidResponseCodeException) t);
    }
    static boolean esCloudflare(HttpDataSource.InvalidResponseCodeException x) {
        if (x.responseCode != 403 || x.headerFields == null) return false;
        java.util.List<String> sv = x.headerFields.get("server");
        if (sv == null) sv = x.headerFields.get("Server");
        return sv != null && sv.toString().toLowerCase(Locale.ROOT).contains("cloudflare");
    }

    static String describe(PlaybackException e) {
        Throwable t = e.getCause();
        if (t instanceof HttpDataSource.InvalidResponseCodeException) {
            HttpDataSource.InvalidResponseCodeException x = (HttpDataSource.InvalidResponseCodeException) t;
            java.util.List<String> sv = x.headerFields == null ? null : x.headerFields.get("server");
            if (sv == null && x.headerFields != null) sv = x.headerFields.get("Server");
            if (x.responseCode == 403 && sv != null && sv.toString().toLowerCase(Locale.ROOT).contains("cloudflare"))
                return "El sitio protege el video con Cloudflare: solo se ve en su página, en un navegador";
            return "El servidor respondió " + x.responseCode;
        }
        switch (e.errorCode) {
            case PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW: return "Se quedó atrás del directo";
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED: return "Sin conexión";
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT: return "La red no responde";
            case PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND: return "No se encontró el video";
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED: return "Formato no reconocido";
            case PlaybackException.ERROR_CODE_DECODER_INIT_FAILED:
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED: return "La tele no puede decodificar este video";
            default: return e.getErrorCodeName().replace("ERROR_CODE_", "").replace('_', ' ').toLowerCase();
        }
    }

    // ---------------------------------------------------------------- recuperación y vigilante

    private boolean sinRed;   // se cayó el internet: al volver la imagen, Airi avisa
    void recover(String why) {
        cortes.corta();   // se cayó: cuenta como corte hasta que vuelva la imagen
        if (player == null || recovering) return;
        recovering = true;
        attempts++;
        long delay = Math.min(1000L << Math.min(attempts - 1, 4), 15000);
        Log.i(TAG, "recuperar #" + attempts + " en " + delay + " ms: " + why);
        if (!live && !hayRed()) { sinRed = true; status(AiriSabe.SIN_RED, true); }
        else status(why + "\nReconectando… (intento " + attempts + ")", true);
        h.removeCallbacks(recoverRun);
        h.postDelayed(recoverRun, delay);
    }

    final Runnable recoverRun = new Runnable() {
        @Override public void run() {
            recovering = false;
            if (player == null) return;
            bufSecs = 0; stuckSecs = 0;
            long pos = player.getCurrentPosition();
            player.stop();
            if (kind == RTSP) { rtspTcp = true; setSource(); }
            else if (live) player.seekToDefaultPosition();
            else if (pos > 0) player.seekTo(pos);
            player.setPlayWhenReady(puedeSonar());
            player.prepare();
        }
    };

    void fail(String msg) {
        failed = true;
        if (movil) Movil.pantallaEncendida(this, false);
        status(msg + "\n\nOK para reintentar · Atrás para salir", false);
    }

    void retryNow() {
        if (player == null && url != null) {   // falló antes de tener reproductor (leyendo la página): se abre de nuevo
            String u = url, t = title; long p = resumePos; boolean cat = volverACatalogo; Map<String, String> hd = new LinkedHashMap<>(headers);
            arteProximo = arte; nextPrivate = privateNow; nextExternal = external;
            fromQueue = qi >= 0 && qi < queue.size() && u.equals(queue.get(qi).optString("u"));
            paginaProxima = paginaOrigen;
            open(u, t, hd, mode, p, null);
            volverACatalogo = cat;
            return;
        }
        failed = false; attempts = 0; recovering = false;
        status("Reintentando…", true);
        h.post(recoverRun);
    }

    /** Cada segundo: vigila atascos, alimenta la precarga y refresca la pantalla. */
    final Runnable tick = new Runnable() {
        @Override public void run() {
            h.postDelayed(this, 1000);
            if (player == null && home.getVisibility() == View.VISIBLE && feed != null && System.currentTimeMillis() / 1000 % 600 == 0) feed.refresh(false, onFeed);
            if (player == null) { if (home.getVisibility() == View.VISIBLE && System.currentTimeMillis() / 1000 % 30 == 0) clockView.setText(new java.text.SimpleDateFormat("EEEE d · HH:mm", new Locale("es")).format(new java.util.Date())); return; }
            try { seguirVisto(); } catch (Exception e) { Log.w(TAG, "visto: " + e.getClass().getSimpleName()); }   // nunca debe molestar al video
            int st = player.getPlaybackState();
            // una llamada quita el sonido por un momento: eso no es una imagen congelada
            boolean want = player.getPlayWhenReady() && !failed && !recovering && player.getPlaybackSuppressionReason() == Player.PLAYBACK_SUPPRESSION_REASON_NONE;
            long pos = player.getCurrentPosition();
            if (want && st == Player.STATE_BUFFERING) {
                bufSecs++;
                if (bufSecs >= (live || kind == RTSP ? 15 : webVideo != null ? 20 : 35)) { bufSecs = 0; if (webVideo != null) fallaWeb("Se quedó cargando", false); else recover("Se quedó cargando"); }
            } else bufSecs = 0;
            if (want && st == Player.STATE_READY) {
                if (pos == lastPos) { if (++stuckSecs >= 12) { stuckSecs = 0; if (webVideo != null) fallaWeb("La imagen se congeló", false); else recover("La imagen se congeló"); } }
                else {
                    stuckSecs = 0;
                    if (++stableSecs >= 20) attempts = 0;
                    if (stableSecs == 10 || stableSecs % 90 == 0) grabShot();
                }
            } else { stableSecs = 0; stuckSecs = 0; }
            lastPos = pos;
            pedirTiempos(); saltarSolo();
            if (tactil != null) tactil.ofrecerSiguiente(); else ofrecerEnTele();
            if (visible) { feedPrefetch(st, pos); feedNext(); }
            if (want && st == Player.STATE_READY && stableSecs > 0 && stableSecs % 20 == 0) savePosition();   // si la app se cae, no se pierde dónde ibas
            if (sesion != null && stableSecs % 5 == 0) sesion.actualizar();
            if (overlay.getVisibility() == View.VISIBLE) {
                refreshProgress();
                if (System.currentTimeMillis() > hideAt && panel.getVisibility() != View.VISIBLE && player.isPlaying()) hideOverlay();
            }
            if (infoOn) infoView.setText(infoText());
            if (pf != null && pf.complete && !dlCheered) { dlCheered = true; if (pf.fullActive) airiCharla(Airi.JUMP, "¡Ya lo tengo guardado entero!\nAhora no se corta aunque falle el internet.", 4000); }
            if (!airiBusy && airi.getVisibility() == View.VISIBLE && System.currentTimeMillis() > airiHold && overlay.getVisibility() != View.VISIBLE) updateAiri();
        }
    };

    void feedPrefetch(int st, long pos) {
        boolean vod = !live && (kind == PROG || kind == HLS) && player.getDuration() != C.TIME_UNSET && player.getDuration() > 0;
        if (!vod) { if (pf != null) { pf.shutdown(); pf = null; } return; }
        if (pf == null) {
            if (stableSecs < 6) return;
            pf = new Prefetcher(Media.cache, Media.cached(this, headers), Media.direct(this, headers), Uri.parse(enlaceVideo()), kind == HLS);
            pf.wantFull = prefs.getBoolean("full", true) && !redMedida();
            pf.start();
        }
        if (stableSecs % 10 == 0) pf.wantFull = prefs.getBoolean("full", true) && !redMedida();   // de Wi-Fi a datos: ya no baja todo
        pf.posMs = pos; pf.durMs = player.getDuration();
        long ahead = player.getTotalBufferedDuration();
        pf.gate = st == Player.STATE_READY && (kind == HLS ? ahead > 12000 : !player.isLoading());
        if (kind == HLS) {
            Object man = player.getCurrentManifest();
            if (man instanceof HlsManifest) {
                HlsMultivariantPlaylist mv = ((HlsManifest) man).multivariantPlaylist;
                pf.mv = mv;
                Format vf = player.getVideoFormat(), af = player.getAudioFormat();
                int idx = mv.variants.size() == 1 ? 0 : -1;
                // La variante que se está viendo: se reconoce por bitrate y tamaño.
                for (int i = 0; idx < 0 && vf != null && i < mv.variants.size(); i++) {
                    Format f = mv.variants.get(i).format;
                    if (f.bitrate == vf.bitrate && (f.height == vf.height || f.height <= 0 || vf.height <= 0)) idx = i;
                }
                for (int i = 0; idx < 0 && vf != null && vf.bitrate <= 0 && i < mv.variants.size(); i++)
                    if (mv.variants.get(i).format.height == vf.height) idx = i;
                if (idx < 0 && stableSecs == 8) Log.i(TAG, "variante sin identificar: " + vf);
                if (idx >= 0 && idx < mv.variants.size()) {
                    HlsMultivariantPlaylist.Variant v = mv.variants.get(idx);
                    pf.variantUrl = v.url.toString();
                    long br = v.format.averageBitrate > 0 ? v.format.averageBitrate : v.format.bitrate;
                    pf.bitrate = br > 0 ? br : 0;
                    String a = null;
                    if (af != null && af.id != null) for (HlsMultivariantPlaylist.Rendition r : mv.audios)
                        if (r.url != null && af.id.equals(r.format.id)) { a = r.url.toString(); break; }
                    pf.audioUrl = a;
                }
            }
            // Mientras se descarga entero, la calidad queda fija para no bajar dos versiones.
            if (pf.wantFull && !pf.complete && !qualityLocked && !userQuality) lockCurrentVideo();
        }
    }

    /** Fija la mejor calidad que quepa entera en la caché (la precarga hace que la red no sea problema). */
    void lockCurrentVideo() {
        qualityLocked = true;
        long durS = Math.max(1, player.getDuration() / 1000), max = Media.evictor.max();
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_VIDEO || g.length < 2) continue;
            int best = -1, low = -1;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Format f = g.getTrackFormat(i);
                if (low < 0 || f.bitrate < g.getTrackFormat(low).bitrate) low = i;
                if (f.bitrate > 0 && f.bitrate / 8L * durS > max * 9 / 10) continue;
                if (best < 0 || f.bitrate > g.getTrackFormat(best).bitrate
                        || (f.bitrate == g.getTrackFormat(best).bitrate && f.height > g.getTrackFormat(best).height)) best = i;
            }
            if (best < 0) best = low;
            if (best < 0) continue;
            Log.i(TAG, "calidad fijada: " + g.getTrackFormat(best).height + "p");
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), best)).build());
            return;
        }
    }

    // ---------------------------------------------------------------- acciones

    void togglePlay() {
        if (player == null) return;
        if (failed) { retryNow(); return; }
        if (!airiBusy) airiCharla(player.getPlayWhenReady() ? Airi.WAITING : Airi.WAVE, player.getPlayWhenReady() ? guia.enPausa() : "¡Seguimos!", 2500);
        if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0);
        player.setPlayWhenReady(!player.getPlayWhenReady());
    }

    void seekBy(long ms) {
        if (player == null || !player.isCurrentMediaItemSeekable()) { toast(live ? "En vivo: no se puede mover" : "Este video no permite moverse"); return; }
        long dur = player.getDuration();
        long p = Math.max(0, player.getCurrentPosition() + ms);
        if (dur != C.TIME_UNSET) p = Math.min(p, Math.max(0, dur - 1000));
        irA(p);
        refreshProgress();
    }

    void goLive() {
        if (player == null) return;
        player.seekToDefaultPosition();
        player.setPlayWhenReady(true);
        if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
        toast("En el directo");
    }

    void volume(int dir) {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
    }

    /** Celular: ampliación con dos dedos (no se guarda: cada video parte normal). */
    final Zoom zoom = new Zoom();
    int baseW, baseH;   // tamaño del video en pantalla, sin ampliar
    void applyFit() {
        int W = root.getWidth(), H = root.getHeight();
        if (W == 0 || H == 0) return;
        int w = W, hh = H;
        if (vw > 0 && vh > 0 && fit != 2) {
            float va = vw * par / vh, sa = W / (float) H;
            if (fit == 0) { if (va > sa) hh = Math.round(W / va); else w = Math.round(H * va); }
            else { if (va > sa) w = Math.round(H * va); else hh = Math.round(W / va); }
        }
        baseW = w; baseH = hh;
        if (movil && !Movil.enVentana(this) && zoom.activo()) {
            zoom.limitar(w, hh, W, H);
            w = Math.round(w * zoom.z); hh = Math.round(hh * zoom.z);
            surface.setTranslationX(zoom.x); surface.setTranslationY(zoom.y);
        } else { surface.setTranslationX(0); surface.setTranslationY(0); }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (lp.width != w || lp.height != hh) { lp.width = w; lp.height = hh; lp.gravity = Gravity.CENTER; surface.setLayoutParams(lp); }
    }

    // ---------------------------------------------------------------- menús

    static final class Item {
        final String label; final boolean on; final Runnable run;
        Item(String l, boolean on, Runnable r) { label = l; this.on = on; run = r; }
    }

    void menuQuality() {
        List<Item> it = new ArrayList<>();
        boolean auto = true;
        final List<Object[]> rows = new ArrayList<>();
        for (final Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_VIDEO) continue;
            if (player.getTrackSelectionParameters().overrides.containsKey(g.getMediaTrackGroup())) auto = false;
            for (int i = 0; i < g.length; i++) if (g.isTrackSupported(i)) rows.add(new Object[] { g, i, g.getTrackFormat(i) });
        }
        rows.sort((a, b) -> ((Format) b[2]).height * 10000 + ((Format) b[2]).bitrate / 1000 - ((Format) a[2]).height * 10000 - ((Format) a[2]).bitrate / 1000);
        final boolean isAuto = auto;
        it.add(new Item("Automática", isAuto, () -> {
            userQuality = true;
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build());
            closePanel();
        }));
        for (final Object[] r : rows) {
            final Tracks.Group g = (Tracks.Group) r[0]; final int i = (Integer) r[1]; Format f = (Format) r[2];
            String l = (f.height > 0 ? f.height + "p" : "Video") + (f.frameRate > 30.5 ? Math.round(f.frameRate) : "")
                    + (f.bitrate > 0 ? String.format(Locale.US, " · %.1f Mbps", f.bitrate / 1e6) : "");
            it.add(new Item(l, !isAuto && g.isTrackSelected(i), () -> {
                userQuality = true;
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                        .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), i)).build());
                closePanel();
            }));
        }
        if (rows.size() <= 1) it.add(new Item("Este video trae una sola calidad", false, null));
        showPanel("Calidad", it);
    }

    /** Audio y subtítulos en un solo panel. */
    void menuLang() {
        List<Item> it = new ArrayList<>();
        it.add(new Item("AUDIO", false, null));
        int n0 = it.size();
        if (webVideo != null) for (final String k : webVideo.audios.keySet())
            it.add(new Item(fuente.nombreAudio(k), k.equals(webAudio), () -> { closePanel(); cambiarAudioWeb(k, true); }));
        if (webVideo == null || webVideo.audios.size() < 2) addTracks(it, C.TRACK_TYPE_AUDIO);
        if (it.size() == n0) it.add(new Item("  una sola pista", false, null));
        it.add(new Item("SUBTÍTULOS", false, null));
        int n1 = it.size();
        addTracks(it, C.TRACK_TYPE_TEXT);
        if (it.size() == n1 + 1) { it.remove(n1); it.add(new Item(webVideo != null && "SUB".equals(webAudio) ? "  vienen dentro de la imagen" : "  este video no trae", false, null)); }
        showPanel("Idioma", it);
    }

    void addTracks(List<Item> it, final int type) {
        final boolean text = type == C.TRACK_TYPE_TEXT;
        boolean anySel = false;
        int at = it.size(), num = 0;
        for (final Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != type) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i) && !text) continue;
                final int ix = i; Format f = g.getTrackFormat(i);
                String l = f.label != null ? f.label : "";
                if (f.language != null && !"und".equals(f.language)) {
                    String ln = new Locale(f.language).getDisplayLanguage(new Locale("es"));
                    l = l.isEmpty() ? ln : l + " (" + ln + ")";
                }
                num++;
                if (l.isEmpty()) l = (text ? "Subtítulo " : "Audio ") + num;
                if (!text && f.channelCount > 0) l += f.channelCount >= 6 ? " · 5.1" : f.channelCount == 2 ? " · estéreo" : "";
                boolean sel = g.isTrackSelected(i);
                anySel |= sel;
                it.add(new Item(l, sel, () -> {
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                            .setTrackTypeDisabled(type, false)
                            .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), ix)).build());
                    h.postDelayed(() -> { if (panel.getVisibility() == View.VISIBLE) menuLang(); }, 400);
                }));
            }
        }
        if (!text && num < 2) { while (it.size() > at) it.remove(it.size() - 1); return; }
        if (text) it.add(at, new Item("Desactivados", !anySel, () -> {
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .clearOverridesOfType(type).setTrackTypeDisabled(type, true).build());
            subs.setCues(new ArrayList<>());
            h.postDelayed(() -> { if (panel.getVisibility() == View.VISIBLE) menuLang(); }, 400);
        }));
    }

    void menuSpeed() {
        List<Item> it = new ArrayList<>();
        float cur = player.getPlaybackParameters().speed;
        for (final float s : new float[] { 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f })
            it.add(new Item(s == 1f ? "Normal" : (s + "x").replace(".0x", "x"), Math.abs(cur - s) < 0.01f, () -> {
                player.setPlaybackParameters(new PlaybackParameters(s)); recordarVelocidad(s); refreshButtons(); closePanel();
            }));
        showPanel("Velocidad", it);
    }

    void menuFit() {
        List<Item> it = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            final int m = i;
            it.add(new Item(FIT_NAMES[i], fit == i, () -> { fijarImagen(m); closePanel(); }));
        }
        showPanel("Imagen", it);
    }

    void menuCache() {
        List<Item> it = new ArrayList<>();
        final boolean vod = pf != null || (!live && player != null && (kind == PROG || kind == HLS));
        final boolean full = prefs.getBoolean("full", true), keep = prefs.getBoolean("keep", false);
        if (vod) {
            String st = pf == null ? "" : pf.complete ? " · listo" : pf.percent >= 0 ? " · " + pf.percent + " %" : "";
            it.add(new Item("Descargar completo" + st, full, () -> {
                prefs.edit().putBoolean("full", !full).apply();
                if (pf != null) pf.wantFull = !full;
                if (full && qualityLocked && !userQuality) {
                    qualityLocked = false;
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build());
                }
                menuCache();
            }));
        } else it.add(new Item(live ? "En vivo: no se descarga" : "Descargar completo: no disponible", false, null));
        it.add(new Item("Conservar lo descargado al salir", keep, () -> { prefs.edit().putBoolean("keep", !keep).apply(); menuCache(); }));
        long cap = Media.evictor.cap;
        int ci = 0;
        for (int i = 0; i < CAPS.length; i++) if (CAPS[i] == cap) ci = i;
        final int next = (ci + 1) % CAPS.length;
        it.add(new Item("Tope de caché: " + size(cap), false, () -> {
            Media.evictor.cap = CAPS[next]; prefs.edit().putLong("cap", CAPS[next]).apply(); menuCache();
        }));
        // 6.0: «Borrar caché ahora» se va de aquí: se borra en un solo lugar, Ajustes › Respaldo › Liberar espacio
        it.add(new Item(cacheLine(), false, null));
        showPanel("Caché y descarga", it);
    }

    String cacheLine() {
        long max = Media.evictor.max();
        return "Caché: " + size(Media.used()) + " de " + size(max) + " · Libre en la tele: " + size(Media.free());
    }

    String infoText() {
        if (player == null) return "";
        StringBuilder s = new StringBuilder();
        Format v = player.getVideoFormat(), a = player.getAudioFormat();
        String[] kinds = { url != null && url.toLowerCase().startsWith("ftp") ? "Archivo FTP" : "Archivo HTTP", "HLS", "DASH", "RTSP" + (rtspTcp ? " (TCP)" : ""), "Lista" };
        s.append(kinds[kind]).append(live ? " · en vivo" : " · bajo demanda").append('\n');
        if (v != null) {
            s.append(v.width).append('×').append(v.height);
            if (v.frameRate > 0) s.append(String.format(Locale.US, " · %.0f fps", v.frameRate));
            if (v.bitrate > 0) s.append(String.format(Locale.US, " · %.1f Mbps", v.bitrate / 1e6));
            s.append(" · ").append(codec(v)).append('\n');
        }
        if (a != null) {
            s.append("Audio ").append(codec(a));
            if (a.channelCount > 0) s.append(" · ").append(a.channelCount).append(" canales");
            if (a.bitrate > 0) s.append(" · ").append(a.bitrate / 1000).append(" kbps");
            s.append('\n');
        }
        s.append("En buffer: ").append(player.getTotalBufferedDuration() / 1000).append(" s\n");
        if (live) {
            long off = player.getCurrentLiveOffset();
            if (off != C.TIME_UNSET) s.append("Retraso del directo: ").append(off / 1000).append(" s\n");
        }
        if (pf != null) {
            s.append(pf.fullActive ? "Descarga completa: " : "Precarga por delante: ");
            s.append(pf.complete ? "lista" : pf.percent >= 0 ? pf.percent + " %" : "esperando");
            if (pf.error != null) s.append(" (reintentando)");
            s.append('\n');
        }
        s.append(cacheLine().replace(" · ", "\n"));
        if (attempts > 0) s.append("\nReconexiones: ").append(attempts);
        return s.toString();
    }

    static String codec(Format f) {
        String m = f.codecs != null ? f.codecs : f.sampleMimeType;
        if (m == null) return "?";
        m = m.replace("video/", "").replace("audio/", "");
        if (m.startsWith("avc")) return "H.264";
        if (m.startsWith("hvc") || m.startsWith("hev")) return "H.265";
        if (m.startsWith("mp4a")) return "AAC";
        return m;
    }

    static String size(long b) {
        if (b >= 1000 * Media.MB) return String.format(Locale.US, "%.1f GB", b / (1024.0 * Media.MB));
        return (b / Media.MB) + " MB";
    }

    static String time(long ms) { return Saltos.reloj(ms); }

    // ---------------------------------------------------------------- listas IPTV

    /** Baja una lista M3U de canales, la guarda y abre el navegador de canales. Corre fuera del hilo principal. */
    void loadList(final String u, Map<String, String> hd, final int s) {
        String err = null;
        int count = 0;
        try {
            String text = Iptv.download(u, hd);
            // 4.2: si no es una lista de canales (por ejemplo, un HLS que falló o una página web), no se guarda como lista
            if (!text.contains("#EXTINF") || text.contains("#EXT-X-TARGETDURATION") || text.contains("#EXT-X-STREAM-INF"))
                throw new Exception("el enlace no es un video que se pueda reproducir ni una lista de canales");
            List<Iptv.Ch> chs = Iptv.parse(text);
            count = chs.size();
            if (count == 0) err = "Ese enlace no trae canales ni video";
            else {
                Uri x = Uri.parse(u);
                String name = x.getLastPathSegment() != null && x.getLastPathSegment().toLowerCase().contains(".m3u") ? x.getLastPathSegment().replaceAll("(?i)\\.m3u8?$", "") : String.valueOf(x.getHost());
                Iptv.save(this, prefs, u, name, text, count);
            }
        } catch (Exception e) { err = "No pude bajar la lista: " + e.getMessage(); }
        final String ferr = err; final int n = count;
        h.post(() -> {
            if (s != session) return;
            if (ferr != null) {   // 4.3: no era una lista: era el video con un tropiezo. Reintentar sin borrar la cola
                if (player != null) { recover("El video no respondió bien"); return; }
                stopPlayback(false); toast(ferr); if (!irAInicio()) showHome(); return;
            }
            stopPlayback(false);
            queue.clear(); saveQueue();
            listUrl = null; loadedUrl = null;
            showBrowser(u);
            toast("Lista guardada: " + n + " canales");
        });
    }

    // ---------------------------------------------------------------- datos de canales: listas, señal, favoritos y grupos propios

    static final String FAV = "★";
    final Map<String, List<Iptv.Ch>> listCache = new HashMap<>();
    final Map<String, Long> listStamp = new HashMap<>();
    final Map<String, Map<String, Iptv.Ch>> listIndex = new HashMap<>();
    final Map<String, Checker.Result> chkCache = new HashMap<>();
    final Map<String, Long> chkStamp = new HashMap<>();

    List<String> listUrls() {
        List<String> out = new ArrayList<>();
        JSONArray a = Iptv.saved(prefs);
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) out.add(o.optString("u")); }
        return out;
    }

    void putList(String u, List<Iptv.Ch> l, long st) {
        Map<String, Iptv.Ch> ix = new HashMap<>();
        for (Iptv.Ch c : l) ix.put(c.url, c);
        listCache.put(u, l); listStamp.put(u, st); listIndex.put(u, ix);
    }

    /** La lista leída del disco; queda en memoria mientras el archivo no cambie. */
    List<Iptv.Ch> cachedList(String u) {
        long st = Iptv.file(this, u).lastModified();
        Long had = listStamp.get(u);
        if (had == null || had != st) putList(u, Iptv.load(this, u), st);
        return listCache.get(u);
    }

    /** Lee (fuera del hilo principal) las listas que falten y después sigue. */
    void ensureLists(final Runnable then) {
        final List<String> need = new ArrayList<>();
        for (String u : listUrls()) { Long had = listStamp.get(u); if (had == null || had != Iptv.file(this, u).lastModified()) need.add(u); }
        if (need.isEmpty()) { then.run(); return; }
        new Thread(() -> {
            final List<List<Iptv.Ch>> got = new ArrayList<>();
            final List<Long> st = new ArrayList<>();
            for (String u : need) { st.add(Iptv.file(this, u).lastModified()); got.add(Iptv.load(this, u)); }
            h.post(() -> { for (int i = 0; i < need.size(); i++) putList(need.get(i), got.get(i), st.get(i)); then.run(); });
        }, "iptv-lists").start();
    }

    Checker.Result chkOf(String u) {
        long st = Checker.file(this, u).lastModified();
        Long had = chkStamp.get(u);
        if (had == null || had != st) { chkCache.put(u, Checker.load(this, u)); chkStamp.put(u, st); }
        return chkCache.get(u);
    }

    boolean dead(Iptv.Ch c) { return c.list != null && chkOf(c.list).dead(c.url); }

    int alive(List<Iptv.Ch> l) { int n = 0; for (Iptv.Ch c : l) if (!dead(c)) n++; return n; }

    String listName(String u) {
        try { JSONArray a = Iptv.saved(prefs); for (int i = 0; i < a.length(); i++) if (u.equals(a.getJSONObject(i).optString("u"))) return a.getJSONObject(i).optString("n", u); } catch (Exception ignored) { }
        return niceName(u);
    }

    // Colecciones: "★" (favoritos) y los grupos que arma el usuario. prefs "cols" = {nombre: [{l: lista, u: canal}]}

    JSONObject cols() { try { return new JSONObject(prefs.getString("cols", "{}")); } catch (Exception e) { return new JSONObject(); } }

    void saveCols(JSONObject o) { prefs.edit().putString("cols", o.toString()).apply(); }

    List<String> myGroups() {
        List<String> out = new ArrayList<>();
        for (Iterator<String> it = cols().keys(); it.hasNext();) { String k = it.next(); if (!FAV.equals(k)) out.add(k); }
        return out;
    }

    int colIndex(JSONArray a, Iptv.Ch c) {
        for (int i = 0; i < a.length(); i++) { JSONObject e = a.optJSONObject(i); if (e != null && c.url.equals(e.optString("u")) && String.valueOf(c.list).equals(e.optString("l"))) return i; }
        return -1;
    }

    boolean inCol(String name, Iptv.Ch c) { JSONArray a = cols().optJSONArray(name); return a != null && colIndex(a, c) >= 0; }

    /** Pone o quita el canal de la colección. Devuelve true si quedó dentro. */
    boolean toggleCol(String name, Iptv.Ch c) {
        try {
            JSONObject o = cols();
            JSONArray a = o.optJSONArray(name);
            if (a == null) a = new JSONArray();
            int i = colIndex(a, c);
            if (i >= 0) a.remove(i); else a.put(new JSONObject().put("l", c.list).put("u", c.url));
            o.put(name, a);
            saveCols(o);
            return i < 0;
        } catch (Exception e) { return false; }
    }

    void colToFront(String name, Iptv.Ch c) {
        try {
            JSONObject o = cols();
            JSONArray a = o.optJSONArray(name), n = new JSONArray();
            if (a == null) return;
            int i = colIndex(a, c);
            if (i < 0) return;
            n.put(a.get(i));
            for (int k = 0; k < a.length(); k++) if (k != i) n.put(a.get(k));
            o.put(name, n);
            saveCols(o);
        } catch (Exception ignored) { }
    }

    /** Canales de una colección (solo de una lista si onlyList no es null). Necesita las listas ya leídas. */
    List<Iptv.Ch> colList(String name, String onlyList) {
        List<Iptv.Ch> out = new ArrayList<>();
        JSONArray a = cols().optJSONArray(name);
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e == null) continue;
            String l = e.optString("l");
            if (onlyList != null && !onlyList.equals(l)) continue;
            Map<String, Iptv.Ch> ix = listIndex.get(l);
            Iptv.Ch c = ix == null ? null : ix.get(e.optString("u"));
            if (c != null) out.add(c);
        }
        return out;
    }

    // ---------------------------------------------------------------- navegador de canales

    /** Lista de grupos (columna izquierda del navegador de canales). */
    final class Rows extends android.widget.BaseAdapter {
        final List<String> items = new ArrayList<>();
        int marked = -1;
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup parent) {
            TextView t = v instanceof TextView ? (TextView) v : null;
            if (t == null) {
                t = label("", 13, TEXT);
                t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); t.setIncludeFontPadding(false);
                t.setPadding(dp(14), dp(11), dp(14), dp(11));
            }
            t.setText(items.get(i));
            // la elegida: píldora tonal, como en la barra lateral
            t.setTextColor(i == marked ? Ui.ON_SECONDARY_CONTAINER : SUB);
            t.setTypeface(i == marked ? monoB : mono);
            t.setBackground(i == marked ? box(Ui.SECONDARY_CONTAINER, 14) : null);
            return t;
        }
    }

    Rows groupRows;
    View groupsPane;
    android.widget.ListView groupsLv;
    android.widget.GridView grid;
    ChanAdapter chanAdapter;
    EditText searchBox;
    TextView browserSub, deadBtn;
    boolean showDead, fromBrowser;
    /** Qué muestra el navegador: una lista guardada (bList) o una colección (bCol: favoritos o un grupo propio). */
    String bList, bCol;
    java.util.HashSet<String> favNow = new java.util.HashSet<>();

    android.widget.ListView listView() {
        android.widget.ListView lv = new android.widget.ListView(this);
        lv.setDivider(null); lv.setVerticalScrollBarEnabled(false);
        lv.setVerticalFadingEdgeEnabled(true); lv.setFadingEdgeLength(dp(Ui.XL)); lv.setCacheColorHint(0);   // grupos y temporadas: sin corte a plomo
        lv.setSelector(box(Ui.alpha(Ui.PRIMARY, 0x30), 14));
        lv.setItemsCanFocus(false);
        return lv;
    }

    /** Nombre limpio para mostrar: sin estrellitas ni el «| CL» del final. */
    static String cleanName(String n) {
        String s = n.replaceAll("[✪★☆✦✧]", " ").replaceAll("\\s*\\|\\s*[A-Z]{2,3}\\s*$", "").replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? n : s;
    }

    static String norm(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    static String groupIcon(String g) {
        String n = norm(g);
        return n.contains("deport") || n.contains("sport") ? "⚽" : n.contains("notic") || n.contains("news") ? "📰" : n.contains("infantil") || n.contains("kids") || n.contains("anime") ? "🧸"
                : n.contains("cine") || n.contains("serie") || n.contains("movie") || n.contains("pelicul") ? "🎬" : n.contains("relig") ? "⛪" : n.contains("radio") ? "📻"
                : n.contains("music") ? "🎵" : n.contains("cultur") || n.contains("document") ? "🎓" : "📺";
    }

    static final class Tile { ImageView iv; TextView name, sub; }

    /** Grilla de canales con su logotipo. */
    final class ChanAdapter extends android.widget.BaseAdapter {
        @Override public int getCount() { return chShown.size(); }
        @Override public Object getItem(int i) { return chShown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup parent) {
            Tile t;
            if (v == null) {
                LinearLayout c = new LinearLayout(PlayerActivity.this);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.setPadding(dp(6), dp(8), dp(6), dp(6));
                c.setBackground(box(CARD, Ui.R_CARD));
                t = new Tile();
                t.iv = new ImageView(PlayerActivity.this);
                t.iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                c.addView(t.iv, new LinearLayout.LayoutParams(-1, dp(40)));
                t.name = label("", Ui.LABEL, TEXT);
                t.name.setTypeface(monoB);
                t.name.setSingleLine(true); t.name.setEllipsize(TextUtils.TruncateAt.END); t.name.setGravity(Gravity.CENTER);
                t.name.setPadding(0, dp(5), 0, 0);
                c.addView(t.name, new LinearLayout.LayoutParams(-1, -2));
                t.sub = label("", Ui.CAPTION, SUB);
                t.sub.setSingleLine(true); t.sub.setEllipsize(TextUtils.TruncateAt.END); t.sub.setGravity(Gravity.CENTER);
                c.addView(t.sub, new LinearLayout.LayoutParams(-1, -2));
                c.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, dp(98)));
                c.setTag(t);
                v = c;
            } else t = (Tile) v.getTag();
            Iptv.Ch ch = chShown.get(i);
            Logos.into(t.iv, ch.logo);
            boolean fav = favNow.contains(ch.list + "\n" + ch.url);
            t.name.setText((fav ? "★ " : "") + cleanName(ch.name));
            boolean dd = dead(ch), now = url != null && url.equals(ch.url);
            String ago = seenAgo(ch.url);
            t.sub.setText(now ? "▶ viendo ahora" : dd ? "sin señal" : !ago.isEmpty() ? "visto " + ago : bCol != null && ch.list != null ? listName(ch.list) : ch.group);
            t.sub.setTextColor(now || !ago.isEmpty() ? ACCENT : dd ? RED : OVER);
            v.setAlpha(dd ? 0.45f : 1f);
            return v;
        }
    }

    void buildBrowser() {
        FrameLayout b = new FrameLayout(this);
        b.setBackgroundColor(Ui.alpha(Ui.BG, 0xF7));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setGravity(Gravity.END);
        browserTitle = label("", Ui.HEADLINE, TEXT);
        Ui.pagina(browserTitle, movil);
        head.addView(browserTitle);
        browserSub = label("", Ui.CAPTION + 1, SUB); browserSub.setSingleLine(true); browserSub.setEllipsize(TextUtils.TruncateAt.END); browserSub.setPadding(0, dp(Ui.XS), 0, 0);
        head.addView(browserSub);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        hp.setMargins(0, dp(Ui.SAFE_V - 6), dp(Ui.SAFE_H), 0);
        b.addView(head, hp);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(Ui.SAFE_H), dp(86), dp(Ui.SAFE_H), dp(STRIP));
        body.setClipChildren(false); body.setClipToPadding(false);
        LinearLayout tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(0, 0, 0, 0);
        tools.setClipChildren(false);
        searchBox = new EditText(this);
        Ui.campo(searchBox, movil);
        searchBox.setHint("Buscar canal…"); Ui.lead(searchBox, Ui.Icon.SEARCH, 20);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        final View.OnFocusChangeListener borde = searchBox.getOnFocusChangeListener();
        searchBox.setOnFocusChangeListener((v, has) -> {
            borde.onFocusChange(v, has);
            if (has && !adminBusy()) { airi.play(Airi.REVIEW, false, Airi.IDLE); airiNote("Dime parte del nombre\ny te lo encuentro"); }
        });
        searchBox.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                applyFilter();
                if (s.length() > 0 && !adminBusy()) { airi.play(Airi.REVIEW, false, Airi.IDLE); airiNote(chShown.isEmpty() ? "No encuentro ninguno con «" + s + "»…" : "Encontré " + chShown.size() + " con «" + s + "»"); }
            }
        });
        searchBox.setOnEditorActionListener((v, a, e) -> {
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
            if (!chShown.isEmpty()) { grid.requestFocus(); grid.setSelection(0); }
            return true;
        });
        tools.addView(searchBox, new LinearLayout.LayoutParams(0, -2, 1));
        deadBtn = button("", () -> { showDead = !showDead; applyFilter(); });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
        dlp.leftMargin = dp(Ui.S);
        tools.addView(deadBtn, dlp);
        body.addView(tools, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout cols = new LinearLayout(this);
        cols.setClipChildren(false);
        groupsLv = listView();
        groupRows = new Rows();
        groupsLv.setAdapter(groupRows);
        FrameLayout g = new FrameLayout(this); g.setBackground(surface(Ui.R_XL)); g.setPadding(dp(6), dp(8), dp(6), dp(8)); g.addView(groupsLv);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(190), -1);
        glp.rightMargin = dp(Ui.M);
        cols.addView(g, glp);
        groupsPane = g;
        grid = new android.widget.GridView(this);
        grid.setColumnWidth(dp(112));
        grid.setNumColumns(android.widget.GridView.AUTO_FIT);
        grid.setStretchMode(android.widget.GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(dp(8)); grid.setVerticalSpacing(dp(8));
        grid.setVerticalScrollBarEnabled(false);
        grid.setClipToPadding(false);
        grid.setPadding(dp(4), dp(6), dp(4), dp(40));
        Ui.grilla(grid, true);
        Ui.aro(grid, Ui.R_CARD);
        chanAdapter = new ChanAdapter();
        grid.setAdapter(chanAdapter);
        grid.setOnItemClickListener((p, v, i, id) -> playChannel(i));
        grid.setOnItemLongClickListener((p, v, i, id) -> { if (i >= 0 && i < chShown.size()) channelSheet(chShown.get(i)); return true; });
        grid.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) {
                if (i < 0 || i >= chShown.size() || adminBusy() || !grid.hasFocus()) return;
                Iptv.Ch c = chShown.get(i);
                String ago = seenAgo(c.url);
                airiNote(cleanName(c.name) + (dead(c) ? "\nLa última vez no tenía señal" : !ago.isEmpty() ? "\nLo viste " + ago : "\nMantén OK: favorito o grupo"));
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        cols.addView(grid, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, 0, 1);
        clp.topMargin = dp(30);
        body.addView(cols, clp);
        b.addView(body, new FrameLayout.LayoutParams(-1, -1));

        groupsLv.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) { if (groupsLv.hasFocus()) pickGroup(i); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        groupsLv.setOnItemClickListener((p, v, i, id) -> { pickGroup(i); if (!chShown.isEmpty()) grid.requestFocus(); });
        browserHead = head; browserBody = body; browserTools = tools;
        browser = b;
        b.setVisibility(View.GONE);
        root.addView(b, new FrameLayout.LayoutParams(-1, -1));
    }

    int groupSel = 0;
    LinearLayout browserHead, browserBody, browserTools;
    TextView grupoBtn;

    /** Celular: los grupos no caben al costado, van en un botón que abre la lista. */
    void canalesMovil() {
        if (grupoBtn == null) {
            grupoBtn = button(null, "Todos", () -> {
                List<Item> it = new ArrayList<>();
                for (int i = 0; i < groupRows.items.size(); i++) { final int ix = i; it.add(new Item(groupRows.items.get(i), i == groupSel, () -> pickGroup(ix))); }
                sheet("Grupos", it);
            });
            browserTools.removeView(deadBtn);
            LinearLayout f = new LinearLayout(this); f.setGravity(Gravity.CENTER_VERTICAL); f.setPadding(0, dp(10), 0, 0);
            f.addView(grupoBtn);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2); dl.leftMargin = dp(8); f.addView(deadBtn, dl);
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(f);
            browserBody.addView(hs, 1, new LinearLayout.LayoutParams(-1, -2));
            browserHead.setGravity(Gravity.START);
            grid.setColumnWidth(dp(100));
            ((LinearLayout.LayoutParams) ((View) grid.getParent()).getLayoutParams()).topMargin = dp(Ui.M);
        }
        groupsPane.setVisibility(View.GONE);
        FrameLayout.LayoutParams hp = (FrameLayout.LayoutParams) browserHead.getLayoutParams();
        hp.gravity = Gravity.TOP | Gravity.START; hp.setMargins(bL + dp(22), bT + dp(14), dp(22), 0); browserHead.setLayoutParams(hp);
        browserBody.setPadding(bL + dp(Ui.L), bT + dp(14) + Movil.alto(browserHead) + dp(Ui.M), bR + dp(Ui.L), Math.max(0, teclado));
        grid.setPadding(dp(2), dp(6), dp(2), bB + dp(24));
    }

    void pickGroup(int i) {
        if (i == groupSel || i < 0 || i >= groupNames.size()) return;
        groupSel = i;
        groupRows.marked = i; groupRows.notifyDataSetChanged();
        applyFilter();
        if (!adminBusy()) { airi.play(Airi.JUMP, true, Airi.IDLE); airiNote((i == 0 ? "Todos los canales" : i == 1 ? "Tus favoritos de esta lista" : groupNames.get(i)) + "\n" + chShown.size() + " canales"); }
    }

    /** Aplica grupo, búsqueda y «esconder sin señal». */
    void applyFilter() {
        if (chanAdapter == null) return;
        favNow.clear();
        JSONArray fa = cols().optJSONArray(FAV);
        if (fa != null) for (int i = 0; i < fa.length(); i++) { JSONObject e = fa.optJSONObject(i); if (e != null) favNow.add(e.optString("l") + "\n" + e.optString("u")); }
        String q = norm(searchBox.getText().toString().trim());
        String g = bList != null && groupSel > 1 && groupSel < groupNames.size() ? groupNames.get(groupSel) : null;
        boolean onlyFav = bList != null && groupSel == 1;
        List<Iptv.Ch> out = new ArrayList<>();
        int deadAll = 0, total = 0;
        for (Iptv.Ch c : chAll) {
            if (g != null && !g.equals(c.group)) continue;
            if (onlyFav && !favNow.contains(c.list + "\n" + c.url)) continue;
            total++;
            boolean dd = dead(c);
            if (dd) deadAll++;
            if (!q.isEmpty()) {
                if (c.key == null) c.key = norm(cleanName(c.name));
                if (!c.key.contains(q)) continue;
            }
            if (dd && !showDead) continue;
            out.add(c);
        }
        chShown = out;
        chanAdapter.notifyDataSetChanged();
        boolean unchecked = bList != null && chkOf(bList).time == 0;
        String checking = Checker.running != null ? " · revisando señal…" : unchecked ? " · señal sin revisar" : "";
        browserSub.setText((q.isEmpty() ? "" : out.size() + " encontrados · ") + (total - deadAll) + " de " + total + " canales con señal" + checking);
        deadBtn.setText(showDead ? "Esconder sin señal" : "Ver sin señal (" + deadAll + ")");
        if (grupoBtn != null && groupSel < groupNames.size()) grupoBtn.setText(groupSel < groupRows.items.size() ? groupRows.items.get(groupSel) : "Todos");
        deadBtn.setVisibility(deadAll > 0 ? View.VISIBLE : View.GONE);
    }

    void showBrowser(String u) { openList(u, null, false); }

    /** Abre una lista guardada; group: nombre de un grupo, FAV para sus favoritos, o null para todos. */
    void openList(String u, String group, boolean search) {
        if (u == null) return;
        bList = u; bCol = null; listUrl = u;
        openBrowser(group, search);
    }

    /** Abre los favoritos (FAV) o un grupo propio, con canales de todas las listas. */
    void openCol(String name) { bCol = name; bList = null; openBrowser(null, false); }

    /** Vuelve a lo último que se estaba mirando en el navegador. */
    void reopenBrowser() {
        if (bList == null && bCol == null) { if (listUrl != null) bList = listUrl; else { showHome(); return; } }
        openBrowser(groupSel > 0 && groupSel < groupNames.size() ? (groupSel == 1 ? FAV : groupNames.get(groupSel)) : null, false);
    }

    void openBrowser(final String group, final boolean search) {
        hideOverlay();
        home.setVisibility(View.GONE);
        closeAsk(); closeSheet();
        browserTitle.setText(bCol != null ? (FAV.equals(bCol) ? "★ Favoritos" : "📁 " + bCol) : listName(bList));
        browserSub.setText("Cargando canales…");
        browser.setVisibility(View.VISIBLE);
        if (movil) { Movil.modoVideo(this, false); if (tactil != null) tactil.taparse(true); }
        airiBusy = false; airiHold = Long.MAX_VALUE / 2; updateAiri();
        final String wantL = bList, wantC = bCol;
        ensureLists(() -> {
            if (browser.getVisibility() != View.VISIBLE || !String.valueOf(wantL).equals(String.valueOf(bList)) || !String.valueOf(wantC).equals(String.valueOf(bCol))) return;
            groupNames.clear(); groupRows.items.clear();
            if (bCol != null) {
                chAll = colList(bCol, null);
                groupsPane.setVisibility(View.GONE);
                if (grupoBtn != null) grupoBtn.setVisibility(View.GONE);
                groupNames.add("");
                groupSel = 0;
            } else {
                chAll = cachedList(bList);
                Map<String, Integer> gc = new LinkedHashMap<>();
                for (Iptv.Ch c : chAll) { Integer n = gc.get(c.group); gc.put(c.group, n == null ? 1 : n + 1); }
                groupNames.add(""); groupRows.items.add("☰  Todos · " + chAll.size());
                groupNames.add(FAV); groupRows.items.add("★  Favoritos · " + colList(FAV, bList).size());
                for (Map.Entry<String, Integer> e : gc.entrySet()) { groupNames.add(e.getKey()); groupRows.items.add(groupIcon(e.getKey()) + "  " + e.getKey() + " · " + e.getValue()); }
                groupsPane.setVisibility(movil ? View.GONE : View.VISIBLE);
                if (grupoBtn != null) grupoBtn.setVisibility(View.VISIBLE);
                groupSel = 0;
                if (group != null) for (int i = 1; i < groupNames.size(); i++) if (group.equals(groupNames.get(i))) groupSel = i;
            }
            groupRows.marked = groupSel; groupRows.notifyDataSetChanged();
            if (groupsLv.getCount() > groupSel) groupsLv.setSelection(groupSel);
            if (searchBox.length() > 0) searchBox.setText("");
            applyFilter();
            focusBrowser(search);
            adminAll();
            if (!adminBusy()) { airi.play(Airi.WAVE, true, Airi.IDLE); airiNote(adminSummary()); }
        });
    }

    void focusBrowser(boolean search) {
        if (search || chShown.isEmpty()) {
            if (!search && bList != null) { groupsLv.requestFocus(); return; }
            searchBox.requestFocus();
            if (search) ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(searchBox, 0);
            return;
        }
        int sel = 0;
        for (int k = 0; k < chShown.size(); k++) if (url != null && url.equals(chShown.get(k).url)) sel = k;
        grid.requestFocus();
        grid.setSelection(sel);
    }

    void closeBrowser() {
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
        browser.setVisibility(View.GONE);
        if (listaDeBiblioteca) { listaDeBiblioteca = false; if (irAInicio()) return; }
        if (url == null) { if (!irAInicio()) showHome(); } else { if (movil) { Movil.modoVideo(this, true); tactil.taparse(false); } updateAiri(); }
    }

    void playChannel(int i) {
        if (i < 0 || i >= chShown.size()) return;
        listaDeBiblioteca = false;   // ya hay un canal: Atrás desde «Canales» vuelve a él, no a Biblioteca
        chPlaying = new ArrayList<>(chShown); chIdx = i;
        fromBrowser = true;
        tune();
    }

    /** Abre un canal desde la portada; CH+ / CH− recorren su mismo conjunto (favoritos, recientes, su lista…). */
    void playSet(List<Iptv.Ch> set, Iptv.Ch c) {
        List<Iptv.Ch> sel = new ArrayList<>();
        int ix = -1;
        for (Iptv.Ch x : set) { if (x == c) ix = sel.size(); if (x == c || !dead(x)) sel.add(x); }
        if (ix < 0) { sel.add(0, c); ix = 0; }
        chPlaying = sel; chIdx = ix;
        fromBrowser = false;
        tune();
    }

    void zap(int d) {
        if (chPlaying == null || chPlaying.isEmpty()) return;
        chIdx = ((chIdx + d) % chPlaying.size() + chPlaying.size()) % chPlaying.size();
        tune();
    }

    void tune() {
        Iptv.Ch c = chPlaying.get(chIdx);
        browser.setVisibility(View.GONE);
        viaIptv = true;
        if (c.list != null) listUrl = c.list;
        markSeen(c.url);
        Map<String, String> hd = new LinkedHashMap<>();
        if (c.headers != null) hd.putAll(c.headers);
        open(c.url, cleanName(c.name), hd, "auto", 0, null);
        toast((chIdx + 1) + " · " + cleanName(c.name));
    }

    /** Opciones de un canal (mantener OK): favorito y grupos propios. */
    void channelSheet(final Iptv.Ch c) {
        List<Item> it = new ArrayList<>();
        final boolean fav = inCol(FAV, c);
        it.add(new Item(fav ? "★  Quitar de favoritos" : "☆  Añadir a favoritos", fav, () -> {
            boolean in = toggleCol(FAV, c);
            airiSay(in ? Airi.JUMP : Airi.IDLE, in ? "¡Guardado! «" + cleanName(c.name) + "»\nya está en tus favoritos ★" : "Listo, lo saqué de favoritos.", 3500);
            refreshChannels();
        }));
        if (fav && FAV.equals(bCol)) it.add(new Item("⬆  Poner primero", false, () -> { colToFront(FAV, c); refreshChannels(); }));
        for (final String g : myGroups()) {
            final boolean in = inCol(g, c);
            it.add(new Item((in ? "✓  Quitar de «" : "＋  Añadir a «") + g + "»", in, () -> {
                boolean now = toggleCol(g, c);
                airiSay(Airi.JUMP, now ? "«" + cleanName(c.name) + "» ahora está\nen tu grupo " + g + "." : "Lo saqué de " + g + ".", 3500);
                refreshChannels();
            }));
            if (in && g.equals(bCol)) it.add(new Item("⬆  Poner primero en «" + g + "»", false, () -> { colToFront(g, c); refreshChannels(); }));
        }
        it.add(new Item("📁  Nuevo grupo con este canal…", false, () -> ask("Nuevo grupo", "Ponle un nombre: Deportes, Noticias, Para la noche…", "Nombre del grupo", false, name -> {
            if (FAV.equals(name) || cols().has(name)) { toast("Ya existe un grupo con ese nombre"); return; }
            toggleCol(name, c);
            airiSay(Airi.JUMP, "¡Grupo «" + name + "» creado!\nLo encuentras en la pestaña IPTV.", 4500);
            refreshChannels();
        })));
        sheet(cleanName(c.name), it);
    }

    /** Después de cambiar favoritos o grupos: refresca lo que esté a la vista. */
    void refreshChannels() {
        if (browser.getVisibility() == View.VISIBLE) {
            if (bCol != null) chAll = colList(bCol, null);
            else if (groupRows.items.size() > 1) { groupRows.items.set(1, "★  Favoritos · " + colList(FAV, bList).size()); groupRows.notifyDataSetChanged(); }
            int keep = grid.getSelectedItemPosition();
            applyFilter();
            if (!chShown.isEmpty()) { grid.requestFocus(); grid.setSelection(Math.max(0, Math.min(keep, chShown.size() - 1))); }
        } else if (home.getVisibility() == View.VISIBLE) fillHome(false);
    }

    // ---------------------------------------------------------------- canales vistos

    void markSeen(String u) {
        try { JSONObject o = new JSONObject(prefs.getString("seen", "{}")); o.put(u, System.currentTimeMillis()); prefs.edit().putString("seen", o.toString()).apply(); } catch (Exception ignored) { }
    }

    String seenAgo(String u) {
        try {
            long t = new JSONObject(prefs.getString("seen", "{}")).optLong(u, 0);
            if (t == 0) return "";
            long m = (System.currentTimeMillis() - t) / 60000;
            if (m < 1) return "recién";
            if (m < 60) return "hace " + m + " min";
            if (m < 24 * 60) return "hace " + (m / 60) + " h";
            if (m < 48 * 60) return "ayer";
            return "hace " + (m / 1440) + " días";
        } catch (Exception e) { return ""; }
    }

    // ---------------------------------------------------------------- Airi administra: señal y logotipos

    int chkDone, chkTotal, chkAlive, logoDone, logoTotal;
    boolean logosRunning;
    final java.util.HashSet<String> logosDone = new java.util.HashSet<>();

    boolean adminBusy() { return Checker.running != null || logosRunning; }

    /** Revisa, lista por lista, lo que falte: señal de los canales y logotipos guardados. */
    void adminAll() {
        for (String u : listUrls()) {
            List<Iptv.Ch> chs = listCache.get(u);
            if (chs != null) adminWork(u, chs);
        }
    }

    void adminWork(final String u, final List<Iptv.Ch> chs) {
        if (chs.isEmpty()) return;
        if (!logosRunning && !logosDone.contains(u)) {
            List<String> logos = new ArrayList<>();
            for (Iptv.Ch c : chs) if (!dead(c) && logos.size() < 2000) logos.add(c.logo);
            boolean missing = false;
            for (String l : logos) if (!Logos.has(this, l)) { missing = true; break; }
            if (!missing) logosDone.add(u);
            else {
                logosRunning = true; logoDone = 0; logoTotal = 0;
                Logos.preload(this, logos, (d, t, bad) -> {
                    logoDone = d; logoTotal = t;
                    if (d >= t) {
                        logosRunning = false; logosDone.add(u);
                        if (browser.getVisibility() == View.VISIBLE) chanAdapter.notifyDataSetChanged();
                        if (!adminBusy() && guia.conversa()) adminDone("¡Guardé los logotipos de «" + listName(u) + "»!\nAhora aparecen al instante.");
                        adminAll();
                    } else adminProgress();
                });
            }
        }
        if (Checker.running == null && Checker.stale(this, u)) {
            chkDone = 0; chkTotal = chs.size(); chkAlive = 0;
            final String name = listName(u);
            Checker.run(this, u, chs, new Checker.Listener() {
                @Override public void progress(int d, int t, int a) { chkDone = d; chkTotal = t; chkAlive = a; adminProgress(); }
                @Override public void finished(Checker.Result r) {
                    chkStamp.remove(u);
                    int dd = 0;
                    for (Iptv.Ch c : chs) if (r.dead(c.url)) dd++;
                    adminDone("¡Listo con «" + name + "»! " + (chs.size() - dd) + " de " + chs.size() + " canales tienen señal."
                            + (dd > 0 ? "\nEscondí los " + dd + " que no responden." : ""));
                    if (browser.getVisibility() == View.VISIBLE) applyFilter();
                    else if (home.getVisibility() == View.VISIBLE) fillHome(false);
                    adminAll();
                }
            });
        }
        adminProgress();
    }

    void adminProgress() {
        if (!adminBusy() || !guia.conversa()) return;
        StringBuilder sb = new StringBuilder();
        if (Checker.running != null) sb.append("Revisando la señal de «").append(listName(Checker.running)).append("»… ").append(chkDone).append("/").append(chkTotal);
        if (logosRunning && logoTotal > 0) { if (sb.length() > 0) sb.append("\n"); sb.append("Guardando logotipos… ").append(logoDone).append("/").append(logoTotal); }
        if (sb.length() == 0) sb.append("Ordenando tus canales…");
        if (browser.getVisibility() == View.VISIBLE && Checker.running != null && chkDone % 40 == 0) applyFilter();
        if (home.getVisibility() != View.VISIBLE && browser.getVisibility() != View.VISIBLE) return;
        if (airi.moving() || System.currentTimeMillis() < airiQuiet) return;
        airi.play(Checker.running != null ? Airi.WORK : Airi.REVIEW, false, Airi.IDLE);
        airi.say(sb.toString(), 0);
        airiHold = Long.MAX_VALUE / 2;
        updateAiri();
    }

    void adminDone(String msg) {
        if (home.getVisibility() != View.VISIBLE && browser.getVisibility() != View.VISIBLE) { toast(msg.replace("\n", " ")); return; }
        airiSay(Airi.JUMP, msg, 7000);
        airiHold = Long.MAX_VALUE / 2;
    }

    /** Lo que Airi cuenta de lo que hay a la vista en el navegador. */
    String adminSummary() {
        if (chAll.isEmpty()) return bCol != null ? "Este grupo está vacío.\nMantén OK sobre un canal para añadirlo." : "Esta lista no trae canales.";
        int dd = 0, seen = 0;
        try {
            JSONObject s = new JSONObject(prefs.getString("seen", "{}"));
            for (Iptv.Ch c : chAll) { if (dead(c)) dd++; if (s.has(c.url)) seen++; }
        } catch (Exception ignored) { }
        long t = bList != null ? chkOf(bList).time : 0;
        return (chAll.size() - dd) + " canales con señal" + (dd > 0 ? " (escondí " + dd + ")" : "") + "."
                + (seen + t == 0 ? "" : "\n" + (seen > 0 ? "Ya viste " + seen : "") + (t == 0 ? "" : (seen > 0 ? " · señal revisada " : "Revisé la señal ") + agoText(t)) + ".");
    }

    static String agoText(long t) {
        long m = (System.currentTimeMillis() - t) / 60000;
        return m < 1 ? "recién" : m < 60 ? "hace " + m + " min" : m < 1440 ? "hace " + (m / 60) + " h" : "hace " + (m / 1440) + " días";
    }

    long airiQuiet;

    /** Comentario corto de Airi (no interrumpe cuando está contando algo importante). */
    void airiNote(String s) {
        if (airi == null || s == null || movil || !guia.conversa() || System.currentTimeMillis() < airiQuiet) return;
        airi.note(s);   // espera a que el foco se quede quieto
    }

    // ---------------------------------------------------------------- lista de capítulos

    String entryTitle(int i) {
        if (i < 0 || i >= queue.size()) return "";
        JSONObject e = queue.get(i);
        String t = e.optString("t", "");
        if (!t.isEmpty()) return t;
        String deSitio = FuenteWeb.tituloDe(e.optString("u"));
        if (deSitio != null) return deSitio;
        String n = niceName(e.optString("u"));
        return queue.size() > 1 || !n.contains(".") || n.matches("[a-z0-9.-]+\\.[a-z]{2,}") ? "Capítulo " + (i + 1) : nombreLimpio(n);
    }

    File thumbFile(String u) {
        File d = new File(getCacheDir(), "thumbs");
        d.mkdirs();
        return new File(d, Integer.toHexString(u.hashCode()) + ".jpg");
    }

    void saveQueue() {
        JSONArray a = new JSONArray();
        for (JSONObject e : queue) a.put(e);
        prefs.edit().putString("queue", a.toString()).putInt("qi", qi).apply();
    }

    void loadQueue() {
        try {
            JSONArray a = new JSONArray(prefs.getString("queue", "[]"));
            for (int i = 0; i < a.length(); i++) queue.add(a.getJSONObject(i));
            qi = Math.max(0, Math.min(prefs.getInt("qi", 0), queue.size() - 1));
        } catch (Exception ignored) {}
    }

    /** Añade todos los enlaces que haya en el texto. Devuelve cuántos. */
    int addLinks(String text) {
        int n = 0;
        Matcher m = Pattern.compile("(?i)\\b(https?|rtsp|ftp)://\\S+").matcher(text == null ? "" : text);
        while (m.find()) {
            String u = m.group();
            boolean dup = false;
            for (JSONObject e : queue) if (u.equals(e.optString("u"))) dup = true;
            if (dup) continue;
            try { queue.add(new JSONObject().put("u", u)); n++; } catch (Exception ignored) {}
        }
        if (n > 0) { saveQueue(); nextThumb(); if (panel.getVisibility() == View.VISIBLE) menuQueue(); }
        return n;
    }

    void playIndex(int i) {
        if (i < 0 || i >= queue.size()) return;
        qi = i;
        saveQueue();
        JSONObject e = queue.get(i);
        Map<String, String> hd = new LinkedHashMap<>();
        JSONObject hj = e.optJSONObject("h");
        if (hj != null) for (Iterator<String> it = hj.keys(); it.hasNext();) { String k = it.next(); hd.put(k, hj.optString(k)); }
        fromQueue = true;
        open(e.optString("u"), entryTitle(i), hd, "auto", 0, null);
    }

    void removeIndex(int i) {
        if (i < 0 || i >= queue.size()) return;
        if (i == qi && url != null) { toast("Ese es el que estás viendo"); return; }
        thumbFile(queue.get(i).optString("u")).delete();
        queue.remove(i);
        if (i < qi) qi--;
        if (nextPf != null) { nextPf.shutdown(); nextPf = null; }
        saveQueue();
        toast("Quitado de la lista");
        menuQueue();
    }

    void openAdd() {
        addInput.setText("");
        addBox.setVisibility(View.VISIBLE);
        addInput.requestFocus();
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(addInput, 0);
    }

    void closeAdd() {
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(addInput.getWindowToken(), 0);
        addBox.setVisibility(View.GONE);
        if (url != null) { if (overlay.getVisibility() != View.VISIBLE) showOverlay(false); menuQueue(); }
        else showHome();
    }

    void menuQueue() {
        List<Item> it = new ArrayList<>();
        it.add(new Item("+ añadir enlace", false, this::openAdd));
        it.add(new Item("OK: ver  ·  mantener OK: quitar", false, null));
        boolean fresh = panel.getVisibility() != View.VISIBLE || !"Lista".contentEquals(panelTitle.getText());
        int keepIx = fresh ? -1 : panelList.indexOfChild(panelList.getFocusedChild());
        showPanel("Lista", it);
        View cur = null;
        for (int i = 0; i < queue.size(); i++) {
            final int ix = i;
            JSONObject e = queue.get(i);
            final LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(8), dp(8), dp(8), dp(8));
            final GradientDrawable rbg = box(CARD, 18);
            r.setBackground(rbg);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(box(SURFACE, 12)); iv.setClipToOutline(true);
            File tf = thumbFile(e.optString("u"));
            if (tf.exists()) { Bitmap b = BitmapFactory.decodeFile(tf.getPath()); if (b != null) iv.setImageBitmap(b); }
            r.addView(iv, new LinearLayout.LayoutParams(dp(120), dp(68)));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(12), 0, 0, 0);
            final boolean now = i == qi && url != null;
            final TextView t1 = label((now ? "▶ " : "") + entryTitle(i), 14, now ? ACCENT : TEXT);
            t1.setTypeface(monoB); t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            long d = e.optLong("d", 0);
            int th = e.optInt("th", 0);
            final TextView t2 = label((d > 0 ? time(d) + " · " : "") + (now ? "viendo ahora" : th == 0 && !tf.exists() ? "preparando miniatura…" : niceName(e.optString("u"))), 12, SUB);
            t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(t1); col.addView(t2);
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            expressive(r, rbg, CARD, 18, 12, Ui.SCALE_ROW, new TextView[] { t1, t2 }, new int[] { now ? ACCENT : TEXT, SUB });
            r.setOnClickListener(v -> { bump(); if (ix == qi && url != null) closePanel(); else playIndex(ix); });
            r.setOnLongClickListener(v -> { bump(); removeIndex(ix); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(3), 0, dp(3));
            panelList.addView(r, lp);
            if (i == qi) cur = r;
        }
        if (fresh && cur != null && queue.size() > 1) cur.requestFocus();
        else if (keepIx >= 0) panelList.getChildAt(Math.min(keepIx, panelList.getChildCount() - 1)).requestFocus();
        nextThumb();
    }

    /** Saca la miniatura del primer capítulo que todavía no tenga. */
    void nextThumb() {
        if (thumbPlayer != null) return;
        JSONObject pick = null;
        for (JSONObject e : queue) if (e.optInt("th", 0) == 0 && FuenteWeb.de(e.optString("u")) == null && !thumbFile(e.optString("u")).exists()) { pick = e; break; }
        if (pick == null) return;
        final JSONObject e = pick;
        final String u = e.optString("u");
        Map<String, String> hd = new LinkedHashMap<>();
        JSONObject hj = e.optJSONObject("h");
        if (hj != null) for (Iterator<String> it = hj.keys(); it.hasNext();) { String k = it.next(); hd.put(k, hj.optString(k)); }
        DefaultRenderersFactory rf = new DefaultRenderersFactory(this).setEnableDecoderFallback(true);
        if (Media.FOTO_PELIGROSA) rf.setMediaCodecSelector(Media.POR_SOFTWARE);
        final ExoPlayer tp = new ExoPlayer.Builder(this, rf).build();
        thumbPlayer = tp;
        tp.setVolume(0f);
        tp.setTrackSelectionParameters(tp.getTrackSelectionParameters().buildUpon().setForceLowestBitrate(true)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
        tp.setVideoTextureView(thumbView);
        final boolean[] st = new boolean[2]; // [0] ya saltó, [1] terminado
        final Runnable done = () -> {
            if (st[1]) return;
            st[1] = true;
            tp.release();
            if (thumbPlayer == tp) thumbPlayer = null;
            try { if (!thumbFile(u).exists()) e.put("th", -1); } catch (Exception ignored) {}
            saveQueue();
            if (panel.getVisibility() == View.VISIBLE && "Lista".contentEquals(panelTitle.getText())) menuQueue(); else nextThumb();
        };
        tp.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int s) {
                if (s != Player.STATE_READY || st[0]) return;
                st[0] = true;
                long d = tp.getDuration();
                try { if (d != C.TIME_UNSET && d > 0 && !tp.isCurrentMediaItemLive()) e.put("d", d); } catch (Exception ignored) {}
                if (d != C.TIME_UNSET && d > 60000 && tp.isCurrentMediaItemSeekable() && !tp.isCurrentMediaItemLive()) tp.seekTo(Math.min(d / 8, 120000));
                tp.setPlayWhenReady(true);
                h.postDelayed(() -> {
                    if (st[1]) return;
                    try {
                        Bitmap b = thumbView.getBitmap(320, 180);
                        if (b != null) { try (FileOutputStream o = new FileOutputStream(thumbFile(u))) { b.compress(Bitmap.CompressFormat.JPEG, 82, o); } e.put("th", 1); }
                    } catch (Exception x) { Log.w(TAG, "miniatura", x); }
                    done.run();
                }, 2500);
            }
            @Override public void onPlayerError(PlaybackException x) { Log.w(TAG, "miniatura: " + x.getErrorCodeName()); done.run(); }
        });
        h.postDelayed(done, 25000);
        final Map<String, String> h0 = hd;
        new Thread(() -> {
            final int k = detect(u, null, h0);
            h.post(() -> {
                if (st[1]) return;
                MediaItem.Builder mb = new MediaItem.Builder().setUri(u);
                if (k == HLS) mb.setMimeType(MimeTypes.APPLICATION_M3U8); else if (k == DASH) mb.setMimeType(MimeTypes.APPLICATION_MPD);
                MediaSource src = k == RTSP ? new RtspMediaSource.Factory().setForceUseRtpTcp(true).createMediaSource(mb.build())
                        : new DefaultMediaSourceFactory(this).setDataSourceFactory(Media.direct(this, h0)).createMediaSource(mb.build());
                tp.setMediaSource(src);
                tp.prepare();
            });
        }, "thumb-detect").start();
    }

    private FuenteWeb.Video proximo;      // página del siguiente capítulo, ya leída
    private boolean leyendoProximo, conservarCache;
    /** 5.0: con este capítulo entero en el equipo, se lee la página del siguiente y se baja su comienzo: así parte al tiro. */
    private void prepararSiguiente() {
        if (leyendoProximo || proximo != null || live || webVideo.siguiente == null || pf == null || !pf.complete || redMedida()) return;
        leyendoProximo = true;
        final int s = session; final FuenteWeb f = fuente; final String p = webVideo.siguiente, k = webAudio;
        new Thread(() -> {
            FuenteWeb.Video v = null;
            try { v = f.leer(p); } catch (Exception e) { Log.i(TAG, "el siguiente todavía no se puede preparar"); }
            final FuenteWeb.Video fv = v;
            h.post(() -> {
                if (s != session) return;
                if (fv == null) { h.postDelayed(() -> { if (s == session) leyendoProximo = false; }, 120000); return; }
                proximo = fv;
                String m = fv.audios.containsKey(k) ? fv.audios.get(k) : fv.audios.values().iterator().next();
                nextPf = new Prefetcher(Media.cache, Media.cached(this, fv.headers), Media.direct(this, fv.headers), Uri.parse(m), true);
                nextPf.resolve = true; nextPf.wantFull = false; nextPf.gate = true; nextPf.windowUs = 120_000_000L;
                nextPf.start();
            });
        }, "siguiente").start();
    }

    /** Cuando el capítulo actual ya está descargado, adelanta el comienzo del siguiente. */
    void feedNext() {
        if (nextPf == null && webVideo != null && qi + 1 >= queue.size()) { prepararSiguiente(); return; }
        if (nextPf != null || qi + 1 >= queue.size() || player == null) return;
        boolean ready = pf != null ? pf.complete : (live && stableSecs >= 15);
        if (!ready || live) return;
        JSONObject e = queue.get(qi + 1);
        String u = e.optString("u");
        if (!u.toLowerCase().split("[?#]")[0].endsWith(".m3u8")) return;
        Map<String, String> hd = new LinkedHashMap<>();
        JSONObject hj = e.optJSONObject("h");
        if (hj != null) for (Iterator<String> it = hj.keys(); it.hasNext();) { String k = it.next(); hd.put(k, hj.optString(k)); }
        nextPf = new Prefetcher(Media.cache, Media.cached(this, hd), Media.direct(this, hd), Uri.parse(u), true);
        nextPf.resolve = true; nextPf.wantFull = false; nextPf.gate = true; nextPf.windowUs = 180_000_000L;
        nextPf.start();
        Log.i(TAG, "precargando el siguiente capítulo");
    }

    // ---------------------------------------------------------------- teclas

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && airi.despierta()) guia.desperto();   // aquí: varias teclas no llegan a onUserInteraction
        if (e.getAction() == KeyEvent.ACTION_UP && e.getKeyCode() >= KeyEvent.KEYCODE_DPAD_UP && e.getKeyCode() <= KeyEvent.KEYCODE_DPAD_RIGHT) {
            h.removeCallbacks(airiTrack); h.postDelayed(airiTrack, 220);
        }
        if (sheetBox.getVisibility() == View.VISIBLE) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) closeSheet(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (askBox.getVisibility() == View.VISIBLE) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) closeAsk(); return true; }
            return super.dispatchKeyEvent(e);
        }
        // barra lateral de la portada: ↑ ↓ dentro de la barra, → al contenido
        if (home.getVisibility() == View.VISIBLE && !catalog.isOpen() && !cine.isOpen() && (railKey(e) || homeVKey(e))) return true;
        // filas horizontales en las pantallas (no en el video sin menú, donde ←/→ adelantan)
        if ((home.getVisibility() == View.VISIBLE || cine.isOpen() || catalog.isOpen() || browser.getVisibility() == View.VISIBLE
                || overlay.getVisibility() == View.VISIBLE) && rowKey(e)) return true;
        if (cine.isOpen()) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) cine.back(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (catalog.isOpen()) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) catalog.back(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (browser.getVisibility() == View.VISIBLE) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_UP) {
                    if (searchBox.length() > 0) { searchBox.setText(""); grid.requestFocus(); }
                    else closeBrowser();
                }
                return true;
            }
            if ((e.getKeyCode() == KeyEvent.KEYCODE_CHANNEL_UP || e.getKeyCode() == KeyEvent.KEYCODE_PAGE_UP) && e.getAction() == KeyEvent.ACTION_DOWN && grid.hasFocus()) {
                grid.setSelection(Math.max(0, grid.getSelectedItemPosition() - 18)); return true;
            }
            if ((e.getKeyCode() == KeyEvent.KEYCODE_CHANNEL_DOWN || e.getKeyCode() == KeyEvent.KEYCODE_PAGE_DOWN) && e.getAction() == KeyEvent.ACTION_DOWN && grid.hasFocus()) {
                grid.setSelection(Math.min(chShown.size() - 1, grid.getSelectedItemPosition() + 18)); return true;
            }
            return super.dispatchKeyEvent(e);
        }
        if (addBox.getVisibility() == View.VISIBLE) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) closeAdd(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (home.getVisibility() == View.VISIBLE && e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            // Atrás en la portada: primero a las pestañas, después a Inicio, y recién ahí se sale
            if (movil) { if (e.getAction() == KeyEvent.ACTION_UP) { if (tab != 0) selectTab(0, false); else finish(); } return true; }
            if (e.getAction() == KeyEvent.ACTION_UP) {
                View f = getCurrentFocus();
                if (f == null || f.getParent() != rail) railItems[railOf(tab)].requestFocus();
                else if (tab != 0) railItems[0].requestFocus();
                else finish();
            }
            return true;
        }
        if (home.getVisibility() != View.VISIBLE && player == null && url != null) {   // abriendo, o no se pudo abrir
            int c = e.getKeyCode();
            if (c == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) atrasVideo(); return true; }
            if (failed && (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_NUMPAD_ENTER || c == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || c == KeyEvent.KEYCODE_MEDIA_PLAY)) {
                if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) retryNow();
                return true;
            }
        }
        if (home.getVisibility() == View.VISIBLE || player == null) return super.dispatchKeyEvent(e);
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (k) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_HEADSETHOOK: if (down && e.getRepeatCount() == 0) { togglePlay(); peek(); } return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY: if (down) { if (failed) retryNow(); else player.setPlayWhenReady(true); peek(); } return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: if (down) { player.setPlayWhenReady(false); peek(); } return true;
            case KeyEvent.KEYCODE_MEDIA_STOP: if (down) { stopPlayback(); finish(); } return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: if (down) { seekBy(30000); peek(); } return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND: if (down) { seekBy(-30000); peek(); } return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT: if (down) { if (chPlaying != null) zap(1); else if (qi + 1 < queue.size()) playIndex(qi + 1); else if (webVideo != null && webVideo.siguiente != null) otroCapitulo(1); else if (live) goLive(); else seekBy(60000); peek(); } return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: if (down) { if (chPlaying != null) zap(-1); else if (qi > 0 && player.getCurrentPosition() < 5000) playIndex(qi - 1); else if (webVideo != null && webVideo.anterior != null && player.getCurrentPosition() < 5000) otroCapitulo(-1); else seekBy(-60000); peek(); } return true;
            case KeyEvent.KEYCODE_INFO: if (down) toggleInfo(); return true;
            case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_PAGE_UP: if (chPlaying != null) { if (down) zap(1); return true; } break;
            case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_PAGE_DOWN: if (chPlaying != null) { if (down) zap(-1); return true; } break;
            default: break;
        }
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (panel.getVisibility() == View.VISIBLE) {
            bump();
            if (k == KeyEvent.KEYCODE_BACK) { if (!down) { if (panelDesdeMas) menuMas(); else closePanel(); } return true; }
            return super.dispatchKeyEvent(e);
        }
        if (overlay.getVisibility() != View.VISIBLE) {
            if (k == KeyEvent.KEYCODE_BACK && proximoTele != null && proximoTele.getVisibility() == View.VISIBLE && ofertaTele != null && ofertaTele.que != Saltos.DESHACER) { if (!down) ocultarOferta(ofertaTele); return true; }
            if (k == KeyEvent.KEYCODE_BACK) {
                if (!down) {
                    atrasVideo();
                }
                return true;
            }
            if (failed && ok) { if (down) retryNow(); return true; }
            boolean ofrece = proximoTele != null && proximoTele.getVisibility() == View.VISIBLE && ofertaTele != null, vuelve = ofrece && ofertaTele.que == Saltos.DESHACER;
            if (vuelve && k == KeyEvent.KEYCODE_DPAD_UP) { if (down && e.getRepeatCount() == 0) { proximoTele.setVisibility(View.GONE); usarOferta(ofertaTele); } return true; }
            if (ok && ofrece && !vuelve) { if (down && e.getRepeatCount() == 0) { proximoTele.setVisibility(View.GONE); if (ofertaTele != null) usarOferta(ofertaTele); } return true; }
            if (ok) { if (down && e.getRepeatCount() == 0) { togglePlay(); showOverlay(false); bar.requestFocus(); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_MENU) {
                if (down && e.getRepeatCount() == 0) showOverlay(true);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (down) { seekBy(step(e) * (k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1)); showOverlay(false); bar.requestFocus(); }
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        bump();
        if (k == KeyEvent.KEYCODE_BACK) { if (!down) hideOverlay(); return true; }
        if (bar.isFocused() && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (down) seekBy(step(e) * (k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1));
            return true;
        }
        if (bar.isFocused() && ok) { if (down && e.getRepeatCount() == 0) togglePlay(); return true; }
        return super.dispatchKeyEvent(e);
    }

    /** Sale del video: abierto desde la ficha, la portada o los canales, vuelve ahí; desde afuera, se cierra. */
    void atrasVideo() {
        boolean ch = chPlaying != null && listUrl != null, cat = volverACatalogo;
        dormirAlFinal = false;   // «al terminar» era para este video
        grabShot();
        stopPlayback();
        if (cat) { volverACatalogo = false; if (movil) Movil.modoVideo(this, false); volverAFicha(); }
        else if (external && !movil) { if (!irAInicio()) finish(); }
        else if (ch && fromBrowser) { if (movil) Movil.modoVideo(this, false); reopenBrowser(); }
        else if (!irAInicio()) showHome();
    }

    /**
     * Mochi Play: si esto se abrió desde sus pantallas (Inicio, la ficha, un aviso), salir vuelve allá y no a la portada
     * vieja. Se abre MainActivity a propósito: puede haber quedado cerrada (esta actividad es singleTask).
     */
    private boolean irAInicio() {
        if (!volverAInicio) return false;
        volverAInicio = false;
        inicioAlVolver = false;
        // En ventana flotante no se abre Inicio encima de lo que estás usando: solo se cierra la ventana
        if (Movil.enVentana(this)) { finish(); return true; }
        try {
            startActivity(new Intent().setClassName(this, "com.mochi.guide.MainActivity").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (Exception e) { return false; }
        finish();
        return true;
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (movil && url != null && home.getVisibility() != View.VISIBLE && !catalog.isOpen() && !cine.isOpen() && browser.getVisibility() != View.VISIBLE
                && addBox.getVisibility() != View.VISIBLE && !isSheetOpen()) {
            if (panel.getVisibility() == View.VISIBLE) {
                android.graphics.Rect r = new android.graphics.Rect(); panel.getGlobalVisibleRect(r);
                bump();
                if (e.getActionMasked() != android.view.MotionEvent.ACTION_DOWN || r.contains(Math.round(e.getX()), Math.round(e.getY()))) return super.dispatchTouchEvent(e);
                ajenoPanel = true; closePanel();
                return true;
            }
            if (ajenoPanel) { int m = e.getActionMasked(); if (m == android.view.MotionEvent.ACTION_UP || m == android.view.MotionEvent.ACTION_CANCEL) ajenoPanel = false; return true; }
            if (tactil.toque(e)) return true;
        }
        return super.dispatchTouchEvent(e);
    }
    private boolean ajenoPanel;   // el toque que cerró el panel no hace nada más

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (movil) Movil.medidas(this);
    }
    @Override public void onPictureInPictureModeChanged(boolean en, android.content.res.Configuration c) {
        super.onPictureInPictureModeChanged(en, c);
        applyFit();   // la ampliación no vale en la ventana flotante
        if (en) { savePosition(); hideOverlay(); infoView.setVisibility(View.GONE); infoOn = false; }
    }
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        int v = android.os.Build.VERSION.SDK_INT;
        if (movil && v >= 26 && v < 31 && player != null && player.isPlaying()) ventana(false);
    }
    void ventana(boolean pedida) { if (!Movil.aVentana(this) && pedida) toast("Este celular no deja usar la ventana flotante ahora"); }
    void girar() { parado = !parado; Movil.orientar(this, parado); }
    boolean acostado() { return parado; }

    void fijarImagen(int m) { zoom.quitar(); fit = m; prefs.edit().putInt("fit", m).apply(); applyFit(); }

    /** ¿Hay algo antes (−1) o después (+1)? Canales, la lista de capítulos o los del sitio. */
    boolean hayEnLista(int d) {
        if (chPlaying != null) return chPlaying.size() > 1;
        if (qi + d >= 0 && qi + d < queue.size()) return true;
        return webVideo != null && (d > 0 ? webVideo.siguiente : webVideo.anterior) != null;
    }
    void saltoLista(int d) {
        if (chPlaying != null) zap(d);
        else if (qi + d >= 0 && qi + d < queue.size()) playIndex(qi + d);
        else if (webVideo != null) otroCapitulo(d);
    }

    /** Los capítulos que publica el sitio (o la lista de enlaces, si el video no es de un sitio). */
    void menuCapitulos() {
        if (webVideo == null || webVideo.id == null || webVideo.capitulos.isEmpty() || queue.size() > 1) menuQueue(); else panelCaps.abrir();
    }
    void irACapitulo(double n) {
        String p = webVideo == null || !webVideo.capitulos.contains(n) ? null : FuenteWeb.enlace(webVideo.id, n);
        if (p == null) { toast("Ese capítulo no está en " + (fuente == null ? "el sitio" : fuente.nombre())); return; }
        abrirPagina(p, arte);
    }
    /** Un capítulo de otra temporada o parte: se ubica por su número de MyAnimeList, como el ▶ de la ficha. El video sigue mientras busca. */
    void abrirDeSerie(final long mal, final int n) {
        final int s = session;
        toast("Buscando el capítulo…");
        new Thread(() -> {
            String p = null, e = null;
            try { p = AnimeAv1.enlacePorMal(mal, n, () -> { }); }
            catch (Catalog.CatalogException x) { e = x.getMessage(); }
            catch (Exception x) { Log.w(TAG, "otra temporada: " + x.getClass().getSimpleName()); }
            final String fp = p, fe = e;
            h.post(() -> { if (s != session) return; if (fp != null) abrirPagina(fp, null); else toast(fe != null ? fe : "No pude abrirlo en AnimeAV1"); });
        }, "otra-temporada").start();
    }
    /** Pasa a la página de otro capítulo sin perder a dónde se vuelve al salir. */
    void abrirPagina(String p, String imagen) {
        boolean cat = volverACatalogo; arteProximo = imagen; nextPrivate = privateNow;
        conservarCache = proximo != null && p.equals(proximo.pagina);
        open(p, null, new LinkedHashMap<>(), "auto", 0, null);
        volverACatalogo = cat;
    }

    private void ajustesAvisos() {
        List<Item> it = new ArrayList<>();
        for (final String[] s : Avisos.lista(this)) it.add(new Item("Quitar «" + s[1] + "»", false, () -> { Avisos.seguir(this, s[0], s[1], 0, false); toast("Ya no te aviso de " + s[1]); }));
        sheet("Avisos de capítulos nuevos", it);
    }

    /** Celular: los ajustes de toda la app, desde el engranaje de la portada. */
    void ajustes() {
        List<Item> it = new ArrayList<>();
        // 6.0: «Permitir que la IA controle esta app» pasó a Ajustes › IA de Mochi Play (un solo interruptor)
        it.add(new Item("Fuente de películas y series", false, () -> { catalog.open(false); catalog.settings(); }));
        int av = Avisos.cuantas(this);
        if (av > 0) it.add(new Item("Avisos de capítulos nuevos: " + av + (av == 1 ? " serie" : " series"), false, this::ajustesAvisos));
        // 6.0: el monitor de FPS se cambia en un solo lugar del reproductor: Más › Información
        it.add(new Item(guia.resumenAjuste(), false, () -> guia.menu(false)));
        sheet("Ajustes", it);
    }

    /** Celular: cambiar de canal sin salir del video. */
    void panelCanales() {
        if (chPlaying == null) return;
        List<Item> it = new ArrayList<>();
        it.add(new Item("Ver la lista completa", false, () -> { closePanel(); reopenBrowser(); }));
        List<Iptv.Ch> favs = colList(FAV, null);
        if (!favs.isEmpty()) {
            it.add(new Item("FAVORITOS", false, null));
            for (int i = 0; i < favs.size() && i < 15; i++) canalItem(it, favs, favs.get(i));
        }
        it.add(new Item(chPlaying.size() == 1 ? "AHORA" : chPlaying.size() + " CANALES", false, null));
        int de = Math.max(0, chIdx - 40), a = Math.min(chPlaying.size(), chIdx + 80);
        final List<Iptv.Ch> set = chPlaying;
        for (int i = de; i < a; i++) canalItem(it, set, set.get(i));
        final Iptv.Ch yo = playingCh;
        if (set.size() < 12 && yo != null && yo.list != null) {   // abierto desde «Recientes» o favoritos: también los de su grupo
            final List<Iptv.Ch> gr = new ArrayList<>();
            for (Iptv.Ch c : cachedList(yo.list)) if (String.valueOf(c.group).equals(String.valueOf(yo.group)) && !dead(c)) gr.add(c);
            if (gr.size() > 1) {
                it.add(new Item(String.valueOf(yo.group).toUpperCase(new Locale("es")), false, null));
                for (int i = 0; i < gr.size() && i < 80; i++) if (!gr.get(i).url.equals(url)) canalItem(it, gr, gr.get(i));
            }
        }
        showPanel("Canales", it);
    }
    private void canalItem(List<Item> it, final List<Iptv.Ch> set, final Iptv.Ch c) {
        if (dead(c)) return;
        it.add(new Item(cleanName(c.name), url != null && url.equals(c.url), () -> { closePanel(); playSet(set, c); }));
    }

    /** Lo que se usa menos. La barra es la misma en los dos: Capítulos · Idioma · Velocidad · Imagen · Más. */
    void menuMas() {
        List<Item> it = new ArrayList<>();
        it.add(new Item("Temporizador para dormir: " + textoDormir(), dormirAlFinal || dormirA > 0, this::menuDormir));
        if (webVideo != null) it.add(new Item("Opening y ending: " + ("auto".equals(modoSaltar()) ? "saltar solo" : "no".equals(modoSaltar()) ? "no ofrecer" : "mostrar botón"), false, this::menuSaltar));
        it.add(new Item("Calidad", false, this::menuQuality));
        it.add(new Item("Caché y descarga", false, this::menuCache));
        it.add(new Item("Lista de enlaces", false, this::menuQueue));
        if (!movil) it.add(new Item("Buscar películas y series", false, () -> { closePanel(); catalog.open(true); }));
        if (ultimaMarca != null && System.currentTimeMillis() < ultimaMarcaHasta) it.add(new Item("Deshacer: " + ultimaMarcaTexto, false, () -> { closePanel(); deshacerMarca(); }));
        it.add(new Item("Información", infoOn || prefs.getBoolean("monitor", false), this::menuInfo));
        if (webVideo != null) it.add(new Item("Ver en el navegador de Mochi", false, this::alNavegador));
        it.add(new Item(guia.resumenAjuste(), false, () -> guia.menu(true)));
        showPanel("Más", it);
    }

    /** 6.0: «Información» reúne los datos del video y el monitor de FPS y cortes, que es su único control en el reproductor. */
    void menuInfo() {
        List<Item> it = new ArrayList<>();
        it.add(new Item("Datos del video: " + (infoOn ? "a la vista" : "ocultos"), infoOn, () -> { closePanel(); toggleInfo(); }));
        final boolean mon = Preferencias.monitor(this);   // lo guardado de verdad, no lo que se tocó antes
        it.add(new Item("Monitor de FPS y cortes: " + (mon ? "activado" : "apagado"), mon, () -> {
            if (!Preferencias.ponerMonitor(this, !mon)) toast("No pude cambiar el monitor");
            h.post(fpsTick);
            menuInfo();
        }));
        showPanel("Información", it);
    }

    /** Mientras más tiempo se mantiene la tecla, más grande el salto. */
    static long step(KeyEvent e) {
        int r = e.getRepeatCount();
        return r < 5 ? 10000 : r < 15 ? 30000 : r < 40 ? 60000 : 180000;
    }

    // ---------------------------------------------------------------- interfaz

    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    GradientDrawable box(int color, float radius) { return Ui.box(color, radius); }

    /** Superficie de paneles y ventanas: contenedor tonal elevado con borde sutil (Ui.panel). */
    GradientDrawable surface(float radius) { return Ui.panel(radius); }

    /** Foco expresivo del sistema de diseño (Ui.focus): rebote, vidrio claro con aro y forma que se cierra. */
    void expressive(final View v, final GradientDrawable bg, final int normal, final float r1, final float r2, final float scale,
                    final TextView[] texts, final int[] colors) {
        Ui.focus(v, bg, normal, r1, r2, scale, texts, colors);
    }

    /** Chip de estado de la barra superior. */
    TextView module(int color) {
        TextView t = label("", 13, CRUST);
        t.setTypeface(monoB); t.setSingleLine(true); t.setIncludeFontPadding(false);
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        t.setBackground(box(color, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(4), 0, dp(4), 0);
        t.setLayoutParams(lp);
        return t;
    }

    /** Los textos hablan del control remoto y de la tele; en el celular, del dedo y del celular. */
    String dedo(String s) {
        if (!movil || s == null) return s;
        return s.replace("OK: ver  ·  mantener OK: quitar", "Toca para ver  ·  mantén apretado para quitar").replace("OK: funciones y compra", "toca para ver funciones")
                .replace("mantén OK", "mantén apretado").replace("Mantén OK", "Mantén apretado").replace("pulsa Enter", "toca buscar").replace("Pulsa Enter", "Toca buscar")
                .replace("Libre en la tele", "Libre en el celular").replace("de la tele", "del celular").replace("esta tele", "este celular").replace("La tele", "El celular");
    }
    TextView label(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(dedo(s)); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color); t.setTypeface(mono);
        t.setLetterSpacing(-0.01f);
        return t;
    }

    /** Botón píldora: blanco translúcido (vidrio) y, al enfocarlo, más claro y con aro. */
    TextView button(String s, final Runnable r) { return button(null, s, r, false); }

    TextView button(String icon, String s, final Runnable r) { return button(icon, s, r, false); }

    /**
     * Botón grande para la cruceta. icon: ícono vectorial a la izquierda (Ui.Icon) o null; filled: acción principal
     * (blanco al 30 %) o tonal (blanco al 14 %). La forma sigue siendo píldora con foco.
     */
    TextView button(String icon, String s, final Runnable r, boolean filled) {
        int fg = Ui.ON_SECONDARY_CONTAINER, bgc = filled ? Ui.BRIGHT : Ui.SECONDARY_CONTAINER;
        final TextView t = label(s, Ui.BODY, fg);
        t.setTypeface(monoB); t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(icon != null ? 18 : 22), dp(12), dp(22), dp(12));
        t.setMinHeight(dp(movil ? Ui.TOQUE : Ui.BOTON));
        t.setSingleLine(true);
        if (icon != null) Ui.lead(t, icon, 20);
        GradientDrawable bg = box(bgc, Ui.R_FULL);
        t.setBackground(bg);
        expressive(t, bg, bgc, Ui.R_FULL, Ui.R_FULL, Ui.SCALE_BUTTON, new TextView[] { t }, new int[] { fg });
        t.setOnClickListener(v -> { bump(); lastBtn = t; if (r != null) r.run(); });
        return t;
    }

    void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        subs = new SubtitleView(this);
        root.addView(subs, new FrameLayout.LayoutParams(-1, -1));
        root.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, i) -> applyFit());

        // Estado: lo cuenta Airi con su globo (ver status())
        panelSombra = new View(this); panelSombra.setVisibility(View.GONE);
        sombraDelPanel(true);
        root.addView(panelSombra, new FrameLayout.LayoutParams(-1, -1));

        // Controles
        FrameLayout ov = new FrameLayout(this);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { 0xB3000000, 0x00000000 });
        View sh = new View(this); sh.setBackground(shade);
        ov.addView(sh, new FrameLayout.LayoutParams(-1, dp(260), Gravity.BOTTOM));
        GradientDrawable shadeTop = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { 0x8C000000, 0x00000000 });
        View st = new View(this); st.setBackground(shadeTop);
        ov.addView(st, new FrameLayout.LayoutParams(-1, dp(110), Gravity.TOP));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tcard = new LinearLayout(this);
        tcard.setGravity(Gravity.CENTER_VERTICAL);
        tcard.setPadding(dp(8), dp(8), dp(18), dp(8));
        tcard.setBackground(surface(26));
        mState = module(GREEN); tcard.addView(mState);
        liveBadge = mState;
        LinearLayout tt = new LinearLayout(this); tt.setOrientation(LinearLayout.VERTICAL); tt.setPadding(dp(8), 0, 0, 0);
        titleView = label("", 16, TEXT);
        titleView.setTypeface(monoB); titleView.setIncludeFontPadding(false);
        titleView.setSingleLine(true); titleView.setEllipsize(TextUtils.TruncateAt.END); titleView.setMaxWidth(dp(520));
        detalleView = label("", Ui.LABEL, SUB); detalleView.setIncludeFontPadding(false); detalleView.setPadding(0, dp(4), 0, 0);
        detalleView.setSingleLine(true); detalleView.setEllipsize(TextUtils.TruncateAt.END); detalleView.setMaxWidth(dp(520));
        tt.addView(titleView); tt.addView(detalleView);
        tcard.addView(tt);
        top.addView(tcard);
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.setPadding(dp(6), dp(8), dp(6), dp(8));
        chips.setBackground(surface(26));
        mRes = module(BLUE); chips.addView(mRes);
        mBuf = module(PEACH); chips.addView(mBuf);
        mDl = module(PINK); chips.addView(mDl);
        mClock = module(0x00000000); mClock.setTextColor(TEXT); chips.addView(mClock);
        top.addView(chips);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        tlp.setMargins(dp(28), dp(22), dp(28), 0);
        ov.addView(top, tlp);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(22), dp(12), dp(22), dp(12));
        bottom.setBackground(surface(Ui.R_XL));
        bottom.setClipChildren(false); bottom.setClipToPadding(false);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        bar = new Bar(this);
        row.addView(bar, new LinearLayout.LayoutParams(0, dp(34), 1));
        timeView = label("", 14, TEXT);
        timeView.setPadding(dp(16), 0, 0, 0);
        row.addView(timeView);
        bottom.addView(row);

        buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(dp(6), dp(10), dp(6), dp(8));
        bFirst = button(Ui.Icon.LIST, "Capítulos", () -> { if (chPlaying != null) reopenBrowser(); else menuCapitulos(); }); addBtn(bFirst);
        addBtn(button(Ui.Icon.SUBS, "Idioma", this::menuLang));
        bSpeed = button(Ui.Icon.SPEED, "Velocidad", this::menuSpeed); addBtn(bSpeed);
        addBtn(button(Ui.Icon.FIT, "Imagen", this::menuFit));
        addBtn(button(Ui.Icon.MORE, "Más", this::menuMas));   // lo demás: opening, calidad, dormir, caché, enlaces, buscar e información
        bLive = button(Ui.Icon.LIVE, "Ir al directo", this::goLive); addBtn(bLive);
        // 6.0: sin el segundo «Canales» (siempre oculto): con un canal puesto, el primer botón ya dice «Canales»
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false); hs.setClipChildren(false); hs.setClipToPadding(false);
        hs.addView(buttons);
        bottom.addView(hs);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        blp.setMargins(dp(28), 0, dp(28), dp(24));
        ov.addView(bottom, blp);
        overlay = ov;
        ov.setVisibility(View.GONE);
        if (movil) { tactil = new Tactil(this); tactil.poner(root); overlay = tactil.controles; }
        else root.addView(ov, new FrameLayout.LayoutParams(-1, -1));

        // Información
        infoView = label("", 13, TEXT);
        infoView.setBackground(surface(Ui.R_XL));
        infoView.setPadding(dp(20), dp(16), dp(20), dp(16));
        infoView.setLineSpacing(dp(3), 1f);
        infoView.setVisibility(View.GONE);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        ip.setMargins(0, dp(96), dp(28), 0);
        root.addView(infoView, ip);

        // Panel lateral de opciones
        LinearLayout pn = new LinearLayout(this) {
            @Override public void setVisibility(int v) { super.setVisibility(v); panelSombra.setVisibility(v); if (v != View.VISIBLE) taparBarra(false); }
        };
        pn.setOrientation(LinearLayout.VERTICAL);
        pn.setBackground(surface(Ui.R_XL));
        pn.setPadding(dp(14), dp(16), dp(14), dp(12));
        panelTitle = label("", Ui.TITLE_L, TEXT);
        panelTitle.setTypeface(monoB);
        panelTitle.setPadding(dp(10), 0, 0, dp(14));
        pn.addView(panelTitle);
        panelCabeza = new LinearLayout(this); panelCabeza.setOrientation(LinearLayout.VERTICAL); panelCabeza.setPadding(0, 0, 0, dp(8)); panelCabeza.setVisibility(View.GONE);
        pn.addView(panelCabeza, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this);
        panelList = new LinearLayout(this);
        Ui.opciones(sv, panelList);
        sv.addView(panelList);
        pn.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        panel = pn;
        pn.setVisibility(View.GONE);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(430), -1, Gravity.END);
        plp.setMargins(0, dp(96), dp(28), dp(168));
        root.addView(pn, plp);

        // Aviso breve
        // aviso breve (snackbar M3: superficie inversa, texto oscuro)
        toast = label("", Ui.BODY, Ui.INVERSE_ON);
        toast.setTypeface(monoB);
        toast.setBackground(box(FOCUS, Ui.R_M));
        toast.setPadding(dp(Ui.L + 4), dp(Ui.M), dp(Ui.L + 4), dp(Ui.M));
        toast.setMaxWidth(dp(560));
        toast.setVisibility(View.GONE);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tp.topMargin = dp(90);
        root.addView(toast, tp);

        airi = new Airi(this, mono);
        if (guia.modo() == AiriGuia.SIN) airi.soloGlobo(true);
        else if (!movil) airi.cargar(guia.look());   // en el celular va chica (AiriMini) y no lee la hoja entera
        // Airi mira lo seleccionado y se aparta si lo tapa (después de que la lista termina de desplazarse)
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((o, n) -> {
            h.removeCallbacks(airiTrack); h.postDelayed(airiTrack, 180);
            h.removeCallbacks(artFollow); h.postDelayed(artFollow, 350);
            if (n != null && homeRows != null && inside(n, homeRows)) lastHomeFocus = n;
        });
        airi.setVisibility(View.INVISIBLE);
        airi.ideas = guia::idea;
        airi.pantalla = () -> cine != null && cine.isOpen() ? cine.view()
                : catalog != null && catalog.isOpen() ? catalog.view() : browser != null && browser.getVisibility() == View.VISIBLE ? browser : home;
        root.addView(airi, new FrameLayout.LayoutParams(-1, -1));

        // Miniaturas: un segundo reproductor mudo dibuja aquí y se le saca una foto
        thumbView = new TextureView(this);
        thumbView.setAlpha(0.02f);
        root.addView(thumbView, 0, new FrameLayout.LayoutParams(32, 18, Gravity.TOP | Gravity.START));

        // Ventana para añadir enlaces a la lista
        LinearLayout ab = new LinearLayout(this);
        ab.setOrientation(LinearLayout.VERTICAL);
        ab.setBackground(surface(Ui.R_XL));
        ab.setPadding(dp(22), dp(18), dp(22), dp(18));
        TextView at = label("Añadir a la lista", Ui.TITLE_L, TEXT); at.setTypeface(monoB);
        ab.addView(at);
        ab.addView(label("Pega uno o varios enlaces y pulsa Enter.", 13, SUB));
        addInput = new EditText(this);
        Ui.campo(addInput, movil); addInput.setHint("https://…");
        addInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        addInput.setOnEditorActionListener((v, a, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            int n = addLinks(addInput.getText().toString());
            closeAdd();
            toast(n == 0 ? "Eso no parece un enlace" : n == 1 ? "Añadido a la lista" : n + " enlaces añadidos");
            return true;
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = dp(12);
        ab.addView(addInput, alp);
        addBox = ab;
        ab.setVisibility(View.GONE);
        root.addView(ab, new FrameLayout.LayoutParams(dp(640), -2, Gravity.CENTER));

        buildHome();
        buildBrowser();
        catalog = new CatalogScreen(this);
        root.addView(catalog.view(), new FrameLayout.LayoutParams(-1, -1));
        cine = new CineScreen(this);
        root.addView(cine.view(), new FrameLayout.LayoutParams(-1, -1));
        feed = new HomeFeed(this);
        feed.onSummary = this::refreshSummaries;
        airi.bringToFront();
        toast.bringToFront();
        if (movil) Movil.pantallas(this);
        loadQueue();
        setContentView(root);
        h.post(fpsTick);
    }

    void addBtn(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(3), 0, dp(3), 0);
        buttons.addView(v, lp);
    }

    // ---------------------------------------------------------------- portada: barra lateral (Inicio · Buscar · IPTV · Videos)

    /** Margen de abajo del contenido (Airi camina encima del contenido, no se le reserva franja). */
    static final int STRIP = 24;
    static final String[] TABS = { "Inicio", "IPTV", "Videos" };
    /** Destinos de la barra lateral: pestaña de la portada (0..2) o -1 = Buscar (abre Películas y series). */
    static final int[] RAIL_TAB = { 0, -1, 1, 2 };
    static final String[] RAIL_NAME = { "Inicio", "Buscar", "IPTV", "Videos" };
    static final String[] RAIL_ICON = { Ui.Icon.HOME, Ui.Icon.SEARCH, Ui.Icon.TV, Ui.Icon.VIDEOS };
    /** Alto de la cabecera de la portada: ahí se alinea la fila elegida al bajar o subir. */
    static final int HEAD = 76;
    LinearLayout homeRows, rail;
    View engranaje;  // ajustes, arriba a la derecha (solo en el celular)
    View veloInicio, veloCine;   // sombra bajo la barra de estado (solo en el celular)
    View homeCard;   // la hora y la marca, arriba a la derecha (solo en la tele)
    AlignScroll homeScroll;
    TextView clockView, pageTitle;
    final View[] railItems = new View[RAIL_TAB.length];
    final Ui.Icon[] railIcons = new Ui.Icon[RAIL_TAB.length];
    int tab;
    boolean homeGreeted;
    /** Último elemento con foco dentro del contenido: → desde la barra vuelve ahí. */
    View lastHomeFocus;

    /**
     * ScrollView que, al moverse el foco hacia arriba o abajo, deja la fila elegida entera y alineada bajo la
     * cabecera (título de la fila + tarjetas), en vez de mostrar solo lo justo y dejarla cortada.
     */
    static final class AlignScroll extends ScrollView {
        int inset;
        AlignScroll(Context c) { super(c); }

        @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) { return 0; }

        @Override public void requestChildFocus(View child, View focused) {
            super.requestChildFocus(child, focused);
            align(focused, true);
        }

        void align(View focused, boolean smooth) {
            if (getChildCount() == 0 || !(getChildAt(0) instanceof ViewGroup)) return;
            ViewGroup rows = (ViewGroup) getChildAt(0);
            // recién armadas, las filas todavía no tienen posición: se alinea después del próximo dibujo
            if (rows.isLayoutRequested() || isLayoutRequested()) { post(() -> { View cf = findFocus(); if (cf != null) align(cf, false); }); return; }
            View row = focused;
            while (row != null && row.getParent() != rows) row = row.getParent() instanceof View ? (View) row.getParent() : null;
            if (row == null) return;
            int i = rows.indexOfChild(row);
            // el título de la sección va justo antes de su fila
            View anchor = row instanceof android.widget.HorizontalScrollView && i > 0 && !(rows.getChildAt(i - 1) instanceof android.widget.HorizontalScrollView)
                    ? rows.getChildAt(i - 1) : row;
            int max = Math.max(0, rows.getHeight() - getHeight());
            int y = Math.max(0, Math.min(max, anchor.getTop() - inset));
            if (i == 0) y = 0;
            if (y == getScrollY()) return;
            if (smooth) smoothScrollTo(0, y); else scrollTo(0, y);
        }
    }

    /** Fondo grande del inicio (imagen de lo elegido + brillo desenfocado), detrás de las filas. */
    Backdrop backdrop;
    /** Nombre del destino de la barra, en una píldora al lado de la barra mientras está elegido. */
    TextView railTip;

    void buildHome() {
        FrameLayout hr = new FrameLayout(this);
        hr.setBackgroundColor(BASE);
        backdrop = new Backdrop(this);
        hr.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        // contenido: a todo el ancho (lo que corre hacia la izquierda sale por el borde de la pantalla, detrás de la barra).
        // OJO: tiene que recortar a sus hijos. Con setClipChildren(false) las filas se dibujaban también por encima del
        // borde de homeScroll, enteras, y el difuminado empezaba recién en ese borde: esa era la franja oscura de la tele.
        FrameLayout content = new FrameLayout(this);
        homeScroll = new AlignScroll(this);
        homeScroll.setFillViewport(true);
        homeScroll.setVerticalScrollBarEnabled(false);
        homeScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // las filas se desvanecen al pasar bajo la cabecera (borde transparente: el fondo sigue viéndose) y ahí terminan
        homeScroll.setVerticalFadingEdgeEnabled(true);
        homeScroll.setFadingEdgeLength(dp(Ui.FADE_EDGE));
        homeScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            backdrop.setScrolled(y);
            if (movil) { float al = Math.max(0f, 1f - y / (float) dp(44)); pageTitle.setAlpha(al); pageTitle.setTranslationY(-y * 0.5f); if (engranaje != null) { engranaje.setAlpha(al); engranaje.setVisibility(al < 0.05f ? View.INVISIBLE : View.VISIBLE); } }
        });
        homeRows = new LinearLayout(this);
        homeRows.setOrientation(LinearLayout.VERTICAL);
        homeRows.setPadding(dp(Ui.RAIL + Ui.XL), dp(TOP_PAD), dp(Ui.SAFE_H), dp(Ui.SAFE_V + 40));
        homeRows.setClipChildren(false); homeRows.setClipToPadding(false);
        homeScroll.addView(homeRows);
        homeScroll.inset = dp(TOP_PAD);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -1);
        slp.topMargin = dp(HEAD - TOP_PAD);
        content.addView(homeScroll, slp);

        // cabecera: nombre de la sección a la izquierda; hora y marca a la derecha
        pageTitle = label("Inicio", Ui.HEADLINE, TEXT);
        Ui.pagina(pageTitle, movil);
        FrameLayout.LayoutParams pt = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        pt.setMargins(dp(Ui.RAIL + Ui.XL + 4), dp(Ui.SAFE_V), 0, 0);
        content.addView(pageTitle, pt);
        // sin título de sección: la barra lateral ya marca dónde estás
        pageTitle.setVisibility(View.GONE);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackground(Ui.panel(Ui.R_FULL));
        head.setPadding(dp(Ui.L), dp(7), dp(Ui.L), dp(7));
        clockView = label("", Ui.LABEL, SUB);
        clockView.setPadding(0, 0, dp(Ui.M), 0);
        head.addView(clockView);
        TextView brand = label("Mochi Play", Ui.LABEL, TEXT);
        brand.setTypeface(monoB);
        head.addView(brand);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        hp.setMargins(0, dp(Ui.SAFE_V - 2), dp(Ui.SAFE_H), 0);
        homeCard = head;
        content.addView(head, hp);
        hr.addView(content, new FrameLayout.LayoutParams(-1, -1));

        // barra lateral: una píldora de vidrio flotante, centrada, solo con íconos
        rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setBackground(Ui.panel(27));
        rail.setPadding(dp(5), dp(5), dp(5), dp(5));
        rail.setClipChildren(false); rail.setClipToPadding(false);
        for (int i = 0; i < RAIL_TAB.length; i++) rail.addView(railItem(i), railLp(i));
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START);
        rlp.leftMargin = dp(RAIL_X);
        hr.addView(rail, rlp);
        railTip = label("", Ui.LABEL, TEXT);
        railTip.setTypeface(monoB); railTip.setIncludeFontPadding(false);
        railTip.setPadding(dp(Ui.M + 2), dp(7), dp(Ui.M + 2), dp(7));
        railTip.setBackground(Ui.panel(Ui.R_FULL));
        railTip.setAlpha(0f);
        railTip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hr.addView(railTip, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));

        homeInfo = label("", 12, Ui.OUTLINE);
        buildDialogs();

        home = hr;
        hr.setVisibility(View.GONE);
        root.addView(hr, new FrameLayout.LayoutParams(-1, -1));
    }

    /** Margen izquierdo de la píldora de la barra y lo que el contenido deja arriba sobre la primera fila (dp). */
    static final int RAIL_X = 22, TOP_PAD = 14;

    LinearLayout.LayoutParams railLp(int i) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(48));
        if (i > 0) lp.topMargin = dp(6);
        return lp;
    }

    /** Destino de la barra: solo el ícono (su nombre aparece al lado mientras está elegido). */
    View railItem(final int i) {
        final FrameLayout it = new FrameLayout(this);
        it.setBackground(box(0, 18));
        it.setFocusable(true); it.setClickable(true);
        View ic = Ui.icon(this, RAIL_ICON[i], SUB, 20);
        it.addView(ic, new FrameLayout.LayoutParams(-1, -1));
        it.setContentDescription(RAIL_NAME[i]);
        railItems[i] = it; railIcons[i] = (Ui.Icon) ic.getTag();
        it.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? Ui.SCALE_BUTTON : 1f).scaleY(has ? Ui.SCALE_BUTTON : 1f)
                    .setDuration(has ? Ui.LONG : Ui.MEDIUM).setInterpolator(has ? Ui.SPRING : Ui.EASE).start();
            railStyle(i);
            railTip(has ? i : -1);
            if (!has) return;
            if (RAIL_TAB[i] >= 0) selectTab(RAIL_TAB[i], true);
            else if (!adminBusy()) airiNote("Busca películas y series\npor título o ID 🔎");
        });
        it.setOnClickListener(v -> {
            bump();
            if (RAIL_TAB[i] < 0) { catalog.open(false); return; }
            View f = firstCard(); if (f != null) f.requestFocus();
        });
        railStyle(i);
        return it;
    }

    /** Muestra el nombre del destino i al lado de la barra (o lo esconde con -1). */
    void railTip(int i) {
        if (railTip == null) return;
        if (i < 0) {
            // si el foco pasa a otro destino, ese lo vuelve a mostrar
            rail.post(() -> { View f = getCurrentFocus(); if (f == null || f.getParent() != rail) railTip.animate().alpha(0f).translationX(-dp(8)).setDuration(Ui.SHORT).setInterpolator(Ui.EASE).start(); });
            return;
        }
        View it = railItems[i];
        railTip.setText(RAIL_NAME[i]);
        railTip.measure(0, 0);
        // a la derecha de la píldora (margen fijo) y a la altura del destino (solo se anima el desplazamiento)
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) railTip.getLayoutParams();
        int left = rail.getRight() + dp(10);
        if (lp.leftMargin != left) { lp.leftMargin = left; railTip.setLayoutParams(lp); }
        float y = rail.getTop() + it.getTop() + (it.getHeight() - railTip.getMeasuredHeight()) / 2f;
        boolean was = railTip.getAlpha() > 0.5f;
        railTip.animate().cancel();
        if (was) railTip.animate().translationY(y).alpha(1f).translationX(0).setDuration(Ui.MEDIUM).setInterpolator(Ui.EASE).start();
        else {
            railTip.setTranslationY(y); railTip.setTranslationX(-dp(8));
            railTip.animate().alpha(1f).translationX(0).setDuration(Ui.MEDIUM).setInterpolator(Ui.EASE).start();
        }
    }

    int railOf(int t) { for (int i = 0; i < RAIL_TAB.length; i++) if (RAIL_TAB[i] == t) return i; return 0; }

    /** Colores del destino según su estado real: con foco (blanco, ícono negro), elegido (gris) o normal. */
    void railStyle(int i) {
        View it = railItems[i];
        if (it == null) return;
        if (movil) { if (it.getTag() instanceof TextView) Movil.marcar(this, i); return; }
        boolean f = it.isFocused(), sel = RAIL_TAB[i] == tab && RAIL_TAB[i] >= 0;
        ((GradientDrawable) it.getBackground()).setColor(f ? Ui.FOCO : sel ? Ui.FILA : 0);
        railIcons[i].setColor(f || sel ? TEXT : SUB);
    }

    /** Posición de Airi al llegar a cada sección (camina por abajo, a la derecha de la barra). */
    float tabX(int i) { return dp(Ui.RAIL) + dp(90) + i * dp(160); }

    void markTabs() {
        for (int i = 0; i < RAIL_TAB.length; i++) railStyle(i);
        if (pageTitle != null) pageTitle.setText(TABS[tab]);
    }

    /** Cambia de pestaña: Airi corre hasta ella, busca el contenido y cuenta lo que encontró. */
    void selectTab(int i, boolean animate) {
        if (i == tab && homeRows.getChildCount() > 0) return;
        tab = i;
        markTabs();
        homeScroll.scrollTo(0, 0);
        revealNext = true;
        if (backdrop != null) backdrop.show(i == 0 && heroNow() != null ? heroArt(heroNow()) : null, Images.BACKDROP);
        fillHome(false);
        if (!animate || !guia.conversa()) { airi.placeAt(tabX(i)); return; }
        airi.moveTo(tabX(i));
        airi.play(Airi.WORK, false, Airi.IDLE);
        airi.say(i == 0 ? "A ver qué tenemos hoy…" : i == 1 ? "Voy por tus canales…" : "Busco lo que estabas viendo…", 0);
        airiQuiet = System.currentTimeMillis() + 1000;
        airiHold = Long.MAX_VALUE / 2;
        updateAiri();
        final int want = i;
        h.removeCallbacks(tabReport);
        tabReport = () -> { if (tab == want && home.getVisibility() == View.VISIBLE && !isSheetOpen()) { if (adminBusy()) { airiQuiet = 0; adminProgress(); } else airiCharla(Airi.JUMP, tabSummary(want), 6000); } };
        h.postDelayed(tabReport, 950);
    }

    Runnable tabReport = () -> { };

    View firstCard() {
        if (tab == 0 && heroPlay != null && heroPlay.isShown()) return heroPlay;
        for (int i = 0; i < homeRows.getChildCount(); i++) {
            View v = homeRows.getChildAt(i);
            if (v instanceof HorizontalScrollView) { ViewGroup r = (ViewGroup) ((ViewGroup) v).getChildAt(0); if (r.getChildCount() > 0) return r.getChildAt(0); }
        }
        return null;
    }

    /**
     * Cruceta en la barra lateral: ↑ ↓ recorren solo la barra (no se escapa al contenido), → entra al contenido
     * donde estaba el foco la última vez (o a lo primero) y ← no hace nada.
     */
    /**
     * ↑ ↓ en el contenido de la portada: el foco pasa solo a la fila de arriba o de abajo (nunca salta a la barra ni
     * se pierde); en la primera y en la última fila se queda donde está.
     */
    boolean homeVKey(KeyEvent e) {
        int k = e.getKeyCode();
        if (k != KeyEvent.KEYCODE_DPAD_UP && k != KeyEvent.KEYCODE_DPAD_DOWN) return false;
        View f = getCurrentFocus();
        if (f == null || !inside(f, homeRows)) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        View n = android.view.FocusFinder.getInstance().findNextFocus(homeRows, f, k == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN);
        if (n != null) n.requestFocus(k == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN);
        return true;
    }

    boolean railKey(KeyEvent e) {
        View f = getCurrentFocus();
        if (f == null || f.getParent() != rail || home.getVisibility() != View.VISIBLE) return false;
        int k = e.getKeyCode();
        if (k != KeyEvent.KEYCODE_DPAD_UP && k != KeyEvent.KEYCODE_DPAD_DOWN && k != KeyEvent.KEYCODE_DPAD_LEFT && k != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        int i = -1;
        for (int j = 0; j < railItems.length; j++) if (railItems[j] == f) i = j;
        if (k == KeyEvent.KEYCODE_DPAD_UP && i > 0) railItems[i - 1].requestFocus();
        else if (k == KeyEvent.KEYCODE_DPAD_DOWN && i >= 0 && i < railItems.length - 1) railItems[i + 1].requestFocus();
        else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
            View t = lastHomeFocus != null && lastHomeFocus.isShown() && inside(lastHomeFocus, homeRows) ? lastHomeFocus : firstCard();
            if (t != null) t.requestFocus();
        }
        return true;
    }

    static boolean inside(View v, View parent) {
        for (android.view.ViewParent p = v == null ? null : v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    // ---------- ventanas: escribir un texto y elegir una opción

    interface TextCb { void got(String s); }

    View askBox, sheetBox, sheetReturn;
    TextView askTitle, askSub, sheetTitle;
    LinearLayout sheetList;
    TextCb askCb;
    boolean askUrl;

    /** Velo detrás de las ventanas: oscurece lo de atrás para que la ventana sea lo único importante. */
    View scrim;

    void buildDialogs() {
        scrim = new View(this);
        scrim.setBackgroundColor(Ui.SCRIM);
        scrim.setVisibility(View.GONE);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout ub = new LinearLayout(this);
        ub.setOrientation(LinearLayout.VERTICAL);
        ub.setBackground(surface(Ui.R_XL));
        ub.setPadding(dp(22), dp(18), dp(22), dp(18));
        askTitle = label("", Ui.TITLE_L, TEXT); askTitle.setTypeface(monoB);
        ub.addView(askTitle);
        askSub = label("", 13, SUB);
        ub.addView(askSub);
        urlBox = new EditText(this);
        Ui.campo(urlBox, movil);
        urlBox.setImeOptions(EditorInfo.IME_ACTION_DONE);
        urlBox.setOnEditorActionListener((v, a, e) -> { askDone(); return true; });
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(-1, -2);
        up.setMargins(0, dp(14), 0, dp(12));
        ub.addView(urlBox, up);
        LinearLayout r = new LinearLayout(this);
        r.addView(button(Ui.Icon.CHECK, "Aceptar", this::askDone, true));
        // 6.0: sin «Pegar del portapapeles»: en el celular se pega manteniendo apretado el campo; la tele no tiene portapapeles
        ub.addView(r);
        askBox = ub;
        ub.setVisibility(View.GONE);
        root.addView(ub, new FrameLayout.LayoutParams(dp(620), -2, Gravity.CENTER));

        LinearLayout sb = new LinearLayout(this);
        sb.setOrientation(LinearLayout.VERTICAL);
        sb.setBackground(surface(Ui.R_XL));
        sb.setPadding(dp(14), dp(16), dp(14), dp(12));
        sheetTitle = label("", Ui.TITLE_L, TEXT); sheetTitle.setTypeface(monoB);
        sheetTitle.setPadding(dp(10), 0, dp(10), dp(10));
        sheetTitle.setSingleLine(true); sheetTitle.setEllipsize(TextUtils.TruncateAt.END);
        sb.addView(sheetTitle);
        ScrollView sv = new ScrollView(this);
        sheetList = new LinearLayout(this);
        Ui.opciones(sv, sheetList);
        sv.addView(sheetList);
        sb.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        sheetBox = sb;
        sb.setVisibility(View.GONE);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(420), -2, Gravity.CENTER);
        sp.setMargins(0, dp(40), 0, dp(40));
        root.addView(sb, sp);
    }

    /** Mientras hay una ventana abierta, la cruceta no puede escaparse a lo de atrás. */
    void modal(boolean on) {
        int m = on ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS;
        ((ViewGroup) home).setDescendantFocusability(m);
        ((ViewGroup) browser).setDescendantFocusability(m);
        if (catalog != null) ((ViewGroup) catalog.view()).setDescendantFocusability(m);
        if (cine != null) ((ViewGroup) cine.view()).setDescendantFocusability(m);
    }

    void ask(String title, String sub, String hint, boolean isUrl, TextCb cb) {
        closeSheet();
        sheetReturn = getCurrentFocus();
        askCb = cb; askUrl = isUrl;
        askTitle.setText(title); askSub.setText(dedo(sub));
        urlBox.setHint(hint); urlBox.setText("");
        urlBox.setInputType(InputType.TYPE_CLASS_TEXT | (isUrl ? InputType.TYPE_TEXT_VARIATION_URI : InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));
        showDialog(askBox);
        urlBox.requestFocus();
        modal(true);
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(urlBox, 0);
    }

    void askDone() {
        String s = urlBox.getText().toString().trim();
        if (askUrl) {
            String u = firstUrl(s);
            if (u == null && s.toLowerCase().startsWith("www.")) u = s;
            if (u == null) { toast("Eso no parece un enlace"); return; }
            s = u;
        } else if (s.isEmpty()) { toast("Escribe un nombre"); return; }
        TextCb cb = askCb;
        closeAsk();
        if (cb != null) cb.got(s);
    }

    /** Abre una ventana con velo y una entrada con muelle (crece desde 92 %). */
    void showDialog(View box) {
        boolean was = scrim.getVisibility() == View.VISIBLE;
        if (!was) frost();
        scrim.setVisibility(View.VISIBLE);
        scrim.bringToFront();
        if (!was) { scrim.setAlpha(0f); scrim.animate().alpha(1f).setDuration(Ui.MEDIUM).start(); }
        box.bringToFront();
        box.setVisibility(View.VISIBLE);
        box.setAlpha(0f); box.setScaleX(0.92f); box.setScaleY(0.92f);
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Ui.LONG).setInterpolator(Ui.SPRING).start();
    }

    /**
     * Velo esmerilado: lo de atrás, desenfocado y oscurecido. Solo sobre la portada, el buscador o la cartelera (sobre
     * un video la foto saldría negra: ahí queda el velo oscuro de siempre).
     */
    void frost() {
        boolean menus = home.getVisibility() == View.VISIBLE || (catalog != null && catalog.isOpen()) || (cine != null && cine.isOpen());
        Bitmap b = menus ? Ui.frosted(root) : null;
        if (b == null) { scrim.setBackgroundColor(Ui.SCRIM); return; }
        android.graphics.drawable.BitmapDrawable bd = new android.graphics.drawable.BitmapDrawable(getResources(), b);
        bd.setFilterBitmap(true);
        scrim.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                bd, new android.graphics.drawable.ColorDrawable(0x8C000000) }));
    }

    void closeAsk() {
        if (askBox == null || askBox.getVisibility() != View.VISIBLE) return;
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(urlBox.getWindowToken(), 0);
        askBox.setVisibility(View.GONE);
        if (!isSheetOpen()) scrim.setVisibility(View.GONE);
        modal(false);
        if (sheetReturn != null && sheetReturn.isShown()) sheetReturn.requestFocus();
    }

    boolean isSheetOpen() { return (sheetBox != null && sheetBox.getVisibility() == View.VISIBLE) || (askBox != null && askBox.getVisibility() == View.VISIBLE); }

    /** Ventanita de opciones (mantener OK sobre algo). */
    void sheet(String title, List<Item> items) {
        sheetReturn = getCurrentFocus();
        sheetTitle.setText(title);
        sheetList.removeAllViews();
        View first = null;
        for (final Item it : items) {
            final TextView r = label(it.label, 14, it.on ? ACCENT : TEXT);
            r.setIncludeFontPadding(false); r.setSingleLine(true); r.setEllipsize(TextUtils.TruncateAt.END);
            r.setPadding(dp(16), dp(12), dp(16), dp(12));
            r.setGravity(Gravity.CENTER_VERTICAL); if (movil) r.setMinHeight(dp(Ui.TOQUE));
            r.setTypeface(monoB);
            GradientDrawable bg = box(CARD, 18);
            r.setBackground(bg);
            if (it.on) Ui.lead(r, Ui.Icon.CHECK, 18);
            expressive(r, bg, CARD, 18, 12, Ui.SCALE_ROW, new TextView[] { r }, new int[] { it.on ? ACCENT : TEXT });
            r.setOnClickListener(v -> { closeSheet(); if (it.run != null) it.run.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(3), 0, dp(3));
            sheetList.addView(r, lp);
            if (first == null) first = r;
        }
        showDialog(sheetBox);
        if (first != null) first.requestFocus();
        modal(true);
    }

    void closeSheet() {
        if (sheetBox == null || sheetBox.getVisibility() != View.VISIBLE) return;
        sheetBox.setVisibility(View.GONE);
        if (!isSheetOpen()) scrim.setVisibility(View.GONE);
        modal(false);
        if (sheetReturn != null && sheetReturn.isShown()) sheetReturn.requestFocus();
    }

    // ---------- piezas de la portada

    /** Fila con título y desplazamiento horizontal. */
    LinearLayout section(String title, String hint) {
        LinearLayout tl = new LinearLayout(this);
        tl.setGravity(Gravity.CENTER_VERTICAL);
        tl.setPadding(dp(movil ? 10 : Ui.XS), dp(movil ? 26 : Ui.L), 0, dp(movil ? 6 : 2));   // celular: aire y tamaño como en Mochy Music
        // título chico, gris claro y con su flechita, como las filas de la tele de Mochy
        TextView t = label(title, Ui.TITLE, TEXT);
        Ui.fila(t, movil);
        tl.addView(t);
        tl.addView(Ui.icon(this, Ui.Icon.CHEVRON, SUB, 14), new LinearLayout.LayoutParams(dp(18), dp(18)));
        if (hint != null && !(movil && hint.length() > 22)) { TextView hv = label(hint, Ui.CAPTION + 1, Ui.ON_IMAGE); hv.setPadding(dp(Ui.S), 0, 0, 0); hv.setSingleLine(true); hv.setEllipsize(TextUtils.TruncateAt.END); tl.addView(hv); }
        homeRows.addView(tl);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipChildren(false); hs.setClipToPadding(false);
        hs.setPadding(dp(Ui.XS), dp(Ui.S + 2), dp(40), dp(Ui.M));
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(this);
        row.setClipChildren(false);
        row.setGravity(Gravity.TOP);
        hs.addView(row);
        homeRows.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    /**
     * Tarjeta de la portada. img: miniatura (llena el recuadro); logo: logotipo (centrado);
     * sym: símbolo si no hay imagen. progress 0..1 dibuja la barrita de «seguir viendo».
     */
    View card(LinearLayout row, int w, int ih, Bitmap img, String logo, String sym, String t1, String t2, int t2color,
              float progress, final Runnable click, final Runnable longClick, final String note) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(0.5f), 0, dp(0.5f), dp(6));
        c.setClipChildren(false); c.setClipToPadding(false);
        // sin caja: la imagen con su anillo de foco y el nombre debajo (estilo Mochy)
        Ui.Ring ring = new Ui.Ring(Ui.R_CARD);
        FrameLayout rf = Ui.ringFrame(this, ring);
        FrameLayout pic = new FrameLayout(this);
        pic.setBackground(box(SURFACE, Ui.R_CARD));
        pic.setClipToOutline(true);
        rf.addView(pic, new FrameLayout.LayoutParams(w - dp(12), ih));
        if (img != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(img);
            pic.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else if (logo != null && !logo.isEmpty()) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setPadding(dp(10), dp(8), dp(10), dp(8));
            Logos.into(iv, logo);
            pic.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else if (sym != null && Ui.Icon.has(sym)) {
            pic.addView(Ui.icon(this, sym, ACCENT, 28), new FrameLayout.LayoutParams(-1, -1));
        } else if (sym != null) {
            TextView s = label(sym, 22, ACCENT);
            s.setGravity(Gravity.CENTER);
            pic.addView(s, new FrameLayout.LayoutParams(-1, -1));
        }
        if (progress > 0) {
            View track = new View(this); track.setBackgroundColor(0x66000000);
            pic.addView(track, new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM));
            View fill = new View(this); fill.setBackgroundColor(ACCENT);
            pic.addView(fill, new FrameLayout.LayoutParams(Math.max(dp(6), Math.round((w - dp(12)) * Math.min(1f, progress))), dp(4), Gravity.BOTTOM | Gravity.START));
        }
        c.addView(rf, new LinearLayout.LayoutParams(-2, -2));
        TextView a = label(t1, 13, TEXT);
        a.setTypeface(monoB); a.setSingleLine(true); a.setEllipsize(TextUtils.TruncateAt.END);
        a.setPadding(dp(Ui.RING_PAD + 1), dp(2), 0, 0);
        c.addView(a, new LinearLayout.LayoutParams(w - dp(1), -2));
        TextView b = label(t2 == null ? "" : t2, 11, t2color);
        b.setSingleLine(true); b.setEllipsize(TextUtils.TruncateAt.END);
        b.setPadding(dp(Ui.RING_PAD + 1), dp(1), 0, 0);
        c.addView(b, new LinearLayout.LayoutParams(w - dp(1), -2));
        Ui.cardFocus(c, ring, Ui.SCALE_CARD);
        final View.OnFocusChangeListener base = c.getOnFocusChangeListener();
        c.setOnFocusChangeListener((v, has) -> {
            base.onFocusChange(v, has);
            if (has && note != null && !adminBusy()) airiNote(note);
        });
        c.setOnClickListener(v -> click.run());
        if (longClick != null) c.setOnLongClickListener(v -> { longClick.run(); return true; });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, -2);
        lp.rightMargin = dp(4);
        row.addView(c, lp);
        return c;
    }

    View action(LinearLayout row, String sym, String t1, String t2, Runnable click, Runnable longClick, String note) {
        return card(row, dp(140), dp(58), null, null, sym, t1, t2, SUB, 0, click, longClick, note);
    }

    /** Tarjeta de un canal (logotipo). set: el conjunto que recorren CH+ / CH−. */
    View chCard(LinearLayout row, final Iptv.Ch c, final List<Iptv.Ch> set, String sub, int subColor) {
        final String name = cleanName(c.name);
        String ago = seenAgo(c.url);
        return card(row, dp(112), dp(58), null, c.logo, "📺", (inCol(FAV, c) ? "★ " : "") + name, sub, subColor, 0,
                () -> playSet(set, c), () -> channelSheet(c),
                name + (dead(c) ? "\nLa última vez no tenía señal" : ago.isEmpty() ? "\nTodavía no lo ves" : "\nLo viste " + ago));
    }

    // ---------- videos: historial, miniaturas y qué serie es

    File shotFile(String u) {
        File d = new File(getFilesDir(), "shots");
        d.mkdirs();
        return new File(d, Integer.toHexString(u.hashCode()) + ".jpg");
    }

    /** Una vez: borra las fotos con ruido que dejaron las versiones anteriores en la tele. */
    void limpiarFotos() {
        if (prefs.getBoolean("fotos54", false)) return;
        final File d = new File(getFilesDir(), "shots");
        new Thread(() -> {
            File[] l = d.listFiles();
            if (l != null) for (File f : l) { Bitmap b = BitmapFactory.decodeFile(f.getPath()); if (b != null && Images.ruido(b)) f.delete(); }
            prefs.edit().putBoolean("fotos54", true).apply();
            h.post(() -> { if (home != null && home.getVisibility() == View.VISIBLE && tab == 2) fillHome(false); });
        }, "limpiar-fotos").start();
    }

    Bitmap shot(String u) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        for (File f : new File[] { shotFile(u), thumbFile(u) }) {
            Bitmap b = f.exists() ? BitmapFactory.decodeFile(f.getPath(), o) : null;
            if (b != null && !Images.oscura(b)) return b;
        }
        return null;
    }

    JSONObject metaAll() { try { return new JSONObject(prefs.getString("meta", "{}")); } catch (Exception e) { return new JSONObject(); } }

    JSONObject meta(String u) { JSONObject m = metaAll().optJSONObject(u); return m == null ? new JSONObject() : m; }

    void putMeta(String u, JSONObject m) {
        try { JSONObject all = metaAll(); all.put(u, m); prefs.edit().putString("meta", all.toString()).apply(); } catch (Exception ignored) { }
    }

    /** Nombre para mostrar de un video: serie y capítulo si se sabe; si no, su título. */
    String videoName(String u, String fallback) {
        if (FuenteWeb.de(u) != null && fallback != null && !fallback.isEmpty()) return FuenteWeb.titulo(u, fallback);   // 5.0: el sitio ya dice serie y capítulo
        JSONObject m = meta(u);
        String s = m.optString("s", "");
        if (!s.isEmpty()) return s + (m.optInt("e", 0) > 0 ? " · Cap. " + m.optInt("e") : "");
        String t = m.optString("t", "");
        if (!t.isEmpty()) return t;
        return fallback == null || fallback.isEmpty() ? niceName(u) : fallback;
    }

    /** Saca una foto del video que se está viendo: es su miniatura y sirve para reconocer la serie. */
    void grabShot() {
        if (Media.FOTO_PELIGROSA) return;
        if (player == null || url == null || privateNow || live || kind == RTSP || vw == 0 || vh == 0 || android.os.Build.VERSION.SDK_INT < 24) return;
        if (chPlaying != null || !surface.getHolder().getSurface().isValid()) return;
        final String u = claveHistorial();
        final Bitmap b = Bitmap.createBitmap(384, 216, Bitmap.Config.ARGB_8888);
        try {
            android.view.PixelCopy.request(surface, b, res -> {
                if (res != android.view.PixelCopy.SUCCESS) return;
                new Thread(() -> {
                    File f = shotFile(u);
                    if (Images.ruido(b)) { f.delete(); return; }   // la TCL entrega revueltos los cuadros AV1: queda la imagen del sitio
                    if (Images.oscura(b)) return;   // un fundido a negro: se queda la foto anterior
                    try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 82, o); } catch (Exception e) { return; }
                    identify(u, f, false);
                }, "shot").start();
            }, h);
        } catch (Throwable ignored) { }
    }

    /** Pregunta a trace.moe qué anime es (hasta 3 intentos por video). Corre fuera del hilo principal. */
    void identify(final String u, File f, final boolean asked) {
        if (!asked && FuenteWeb.de(u) != null) return;   // ya se sabe qué es: no se le pregunta a nadie
        JSONObject m = meta(u);
        if (!asked && (!m.optString("s", "").isEmpty() || m.optInt("tries", 0) >= 3)) return;
        final JSONObject r = Ident.fromShot(f);
        h.post(() -> {
            try {
                JSONObject mm = meta(u);
                mm.put("tries", mm.optInt("tries", 0) + 1);
                if (r != null) { mm.put("s", r.optString("s")).put("src", "trace.moe"); if (r.has("e")) mm.put("e", r.optInt("e")); else mm.remove("e"); }
                putMeta(u, mm);
            } catch (Exception ignored) { }
            if (r != null) {
                String name = videoName(u, null);
                Log.i(TAG, "reconocido: " + name);
                if (u.equals(url)) { title = name; ponerTitulo(); airiSay(Airi.JUMP, "¡Lo reconocí!\n" + name, 4500); }
                else if (home.getVisibility() == View.VISIBLE) { fillHome(false); airiSay(Airi.JUMP, "¡Lo reconocí!\n" + name, 4500); }
            } else if (asked) airiSay(Airi.FAILED, "No logré reconocerlo…\nSolo me sé los anime.", 4500);
        });
    }

    List<JSONObject> recentsOf(String key) {
        List<JSONObject> out = new ArrayList<>();
        try { JSONArray a = new JSONArray(prefs.getString(key, "[]")); for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i)); } catch (Exception ignored) { }
        return out;
    }

    void saveRecents(String key, List<JSONObject> l) {
        JSONArray a = new JSONArray();
        for (JSONObject o : l) a.put(o);
        prefs.edit().putString(key, a.toString()).apply();
    }

    /** Una vez: lo que antes estaba todo junto en «recientes» se reparte entre videos y canales. */
    void migrateRecents() {
        if (prefs.getBoolean("mig2", false)) return;
        List<JSONObject> vids = new ArrayList<>(), chs = recentsOf("chrecents");
        for (JSONObject o : recentsOf("recents")) {
            Iptv.Ch kc = null;
            for (Map<String, Iptv.Ch> ix : listIndex.values()) if (kc == null) kc = ix.get(o.optString("u"));
            try {
                if (kc != null) chs.add(new JSONObject().put("u", kc.url).put("l", kc.list).put("t", cleanName(kc.name)).put("ch", kc.logo));
                else if (o.optBoolean("lv")) chs.add(o);
                else vids.add(o);
            } catch (Exception ignored) { }
        }
        saveRecents("recents", vids); saveRecents("chrecents", chs);
        prefs.edit().putBoolean("mig2", true).apply();
    }

    View videoCard(LinearLayout row, final JSONObject o) {
        final String u = o.optString("u");
        long p = o.optLong("p", 0), d = o.optLong("d", 0);
        final String name = videoName(u, o.optString("t", ""));
        String sub = p > 0 ? "Seguir desde " + time(p) + (d > 0 ? " de " + time(d) : "") : o.optBoolean("sig") ? "Siguiente capítulo"
                : d > 0 ? (o.optBoolean("fin", true) ? "Completo · " : "Desde el comienzo · ") + time(d) : "Ver otra vez";
        final Bitmap foto = shot(u); final String im = o.optString("im");
        View vc = card(row, dp(176), dp(98), foto, null, foto == null && !im.isEmpty() ? null : "▶", name, sub, p > 0 ? ACCENT : SUB, d > 0 && p > 0 ? p / (float) d : 0,
                () -> openRecent(o), () -> videoSheet(o),
                name + (p > 0 ? "\nTe quedaste en " + time(p) + ". OK para seguir." : "\nMantén OK para más opciones"));
        if (foto == null && !im.isEmpty()) {   // todavía sin foto propia: la que publica el sitio
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); Images.into(iv, im, Images.POSTER);
            ((ViewGroup) ((ViewGroup) ((ViewGroup) vc).getChildAt(0)).getChildAt(0)).addView(iv, 0, new FrameLayout.LayoutParams(-1, -1));
        }
        return vc;
    }

    void videoSheet(final JSONObject o) {
        final String u = o.optString("u");
        List<Item> it = new ArrayList<>();
        it.add(new Item("▶  Seguir viendo", false, () -> openRecent(o)));
        if (o.optLong("p", 0) > 0) it.add(new Item("⏮  Ver desde el principio", false, () -> {
            List<JSONObject> l = recentsOf("recents");
            for (JSONObject x : l) if (u.equals(x.optString("u"))) { try { x.put("p", 0); } catch (Exception ignored) { } }
            saveRecents("recents", l);
            try { o.put("p", 0); } catch (Exception ignored) { }
            openRecent(o);
        }));
        it.add(new Item("🔎  Averiguar qué anime es", false, () -> {
            final File f = shotFile(u).exists() ? shotFile(u) : thumbFile(u);
            if (!f.exists()) { airiSay(Airi.FAILED, "Todavía no tengo una foto de ese video.\nMíralo un ratito y lo intento.", 4500); return; }
            airi.play(Airi.REVIEW, false, Airi.IDLE); airi.say("Déjame mirar bien esa imagen…", 0);
            new Thread(() -> identify(u, f, true), "ident").start();
        }));
        it.add(new Item("✏  Ponerle nombre", false, () -> ask("Nombre del video", "Así aparecerá en tu historial", "Serie · capítulo", false, name -> {
            try { JSONObject m = meta(u); m.put("s", name).remove("e"); m.put("src", "tú"); putMeta(u, m); } catch (Exception ignored) { }
            fillHome(false);
        })));
        it.add(new Item("🗑  Quitar del historial", false, () -> {
            List<JSONObject> l = recentsOf("recents"), n = new ArrayList<>();
            for (JSONObject x : l) if (!FuenteWeb.serieDe(u).equals(FuenteWeb.serieDe(x.optString("u")))) n.add(x);   // la tarjeta es la serie: se van todos sus capítulos
            saveRecents("recents", n);
            shotFile(u).delete();
            fillHome(false);
        }));
        sheet(videoName(u, o.optString("t", "")), it);
    }

    void openRecent(JSONObject o) {
        String u = o.optString("u");
        Map<String, String> hd = new LinkedHashMap<>();
        JSONObject hj = o.optJSONObject("h");
        if (hj != null) for (Iterator<String> it = hj.keys(); it.hasNext();) { String k = it.next(); hd.put(k, hj.optString(k)); }
        open(u, o.optString("t", null), hd, "auto", 0, null);
    }

    // ---------- llenar la portada

    void showHome() {
        hideOverlay();
        panel.setVisibility(View.GONE);
        infoView.setVisibility(View.GONE); infoOn = false;
        status(null, false);
        browser.setVisibility(View.GONE);
        if (catalog != null && catalog.isOpen()) catalog.hide();
        if (cine != null && cine.isOpen()) cine.hide();
        boolean wasHome = home.getVisibility() == View.VISIBLE;
        if (movil) Movil.modoVideo(this, false);
        home.setVisibility(View.VISIBLE);
        if (!wasHome) Ui.pageIn(home);
        if (tab != 0 && backdrop != null) backdrop.show(null, Images.BACKDROP);
        if (feed != null) feed.refresh(false, onFeed);
        h.removeCallbacks(heroTick); h.postDelayed(heroTick, 9000);
        airiBusy = false;
        airiHold = Long.MAX_VALUE / 2;
        updateAiri();
        markTabs();
        rail.post(() -> airi.placeAt(tabX(tab)));
        homeGreeted = false;
        fillHome(true);
    }

    void fillHome(final boolean focus) {
        ensureLists(() -> { if (home.getVisibility() == View.VISIBLE) fillHomeNow(focus); });
    }

    /** La próxima vez que se llene la portada, las filas entran con su animación. */
    boolean revealNext;

    void fillHomeNow(boolean focus) {
        migrateRecents();
        View had = getCurrentFocus();
        boolean inRows = had != null && inside(had, homeRows);
        int keepRow = -1, keepIx = -1, keepScroll = homeScroll.getScrollY();
        if (inRows && !focus) {
            ViewGroup r = (ViewGroup) had.getParent();
            keepIx = r.indexOfChild(had);
            keepRow = homeRows.indexOfChild((View) r.getParent());
        }
        homeRows.removeAllViews();
        clockView.setText(new java.text.SimpleDateFormat("EEEE d · HH:mm", new Locale("es")).format(new java.util.Date()));

        final List<JSONObject> vids = FuenteWeb.porSerie(recentsOf("recents")), chrec = recentsOf("chrecents");
        final List<String> lists = listUrls();
        final List<Iptv.Ch> favs = colList(FAV, null);
        guia.favoritos = favs.size();
        final List<Iptv.Ch> recCh = new ArrayList<>();
        for (JSONObject o : chrec) {
            Map<String, Iptv.Ch> ix = listIndex.get(o.optString("l"));
            Iptv.Ch c = ix == null ? null : ix.get(o.optString("u"));
            if (c != null && !recCh.contains(c)) recCh.add(c);
        }

        if (tab == 0) {
            heroPlay = null;
            fillInicio(vids, favs, recCh, lists);
        } else if (tab == 1) {
            if (!favs.isEmpty()) {
                LinearLayout row = section("★ Favoritos", "de todas tus listas · mantén OK para quitar u ordenar");
                action(row, "★", "Ver todos", favs.size() + " favoritos", () -> openCol(FAV), null, "Todos tus favoritos juntos");
                for (int i = 0; i < favs.size() && i < 20; i++) { Iptv.Ch c = favs.get(i); chCard(row, c, favs, dead(c) ? "sin señal" : listName(c.list), dead(c) ? RED : SUB); }
            }
            if (!recCh.isEmpty()) {
                LinearLayout row = section("Recientes", "los últimos canales que viste");
                for (int i = 0; i < recCh.size() && i < 14; i++) { Iptv.Ch c = recCh.get(i); String ago = seenAgo(c.url); chCard(row, c, recCh, ago.isEmpty() ? "En vivo" : "visto " + ago, ACCENT); }
            }
            if (!lists.isEmpty()) {
                LinearLayout row = section("Mis grupos", "arma los tuyos: mantén OK sobre cualquier canal");
                for (final String g : myGroups()) {
                    final int n = colList(g, null).size();
                    action(row, groupIcon(g).equals("📺") ? "📁" : groupIcon(g), g, n + (n == 1 ? " canal" : " canales"), () -> openCol(g), () -> groupSheet(g), "Tu grupo «" + g + "»\nMantén OK para renombrar o borrar");
                }
                action(row, "＋", "Nuevo grupo", "Deportes, Noticias…", () -> ask("Nuevo grupo", "Después mantén OK sobre un canal para añadirlo", "Nombre del grupo", false, name -> {
                    if (FAV.equals(name) || cols().has(name)) { toast("Ya existe un grupo con ese nombre"); return; }
                    try { JSONObject o = cols(); o.put(name, new JSONArray()); saveCols(o); } catch (Exception ignored) { }
                    airiSay(Airi.JUMP, "¡Grupo «" + name + "» creado!\nAhora mantén OK sobre un canal para añadirlo.", 5000);
                    fillHome(false);
                }), null, "Un grupo tuyo, con canales\nde cualquier lista");
            }
            for (final String u : lists) {
                final List<Iptv.Ch> all = cachedList(u);
                Checker.Result r = chkOf(u);
                LinearLayout row = section("📡 " + listName(u), r.time == 0 ? all.size() + " canales · señal sin revisar" : alive(all) + " de " + all.size() + " con señal · revisada " + agoText(r.time));
                // 6.0: sin «Buscar» en cada lista: el buscador de Explorar encuentra canales en todas tus listas
                action(row, "☰", "Todos", alive(all) + " canales", () -> openList(u, null, false), () -> listSheet(u), "Toda la lista «" + listName(u) + "»");
                final int nf = colList(FAV, u).size();
                if (nf > 0) action(row, "★", "Favoritos", nf + " de esta lista", () -> openList(u, FAV, false), null, "Tus favoritos de «" + listName(u) + "»");
                Map<String, Integer> gc = new LinkedHashMap<>();
                for (Iptv.Ch c : all) if (!dead(c)) { Integer n = gc.get(c.group); gc.put(c.group, n == null ? 1 : n + 1); }
                int shown = 0;
                for (final Map.Entry<String, Integer> e : gc.entrySet()) {
                    if (++shown > 40) break;
                    action(row, groupIcon(e.getKey()), e.getKey(), e.getValue() + " canales", () -> openList(u, e.getKey(), false), null, e.getKey() + "\n" + e.getValue() + " canales con señal");
                }
                action(row, "⚙", "Opciones", "señal, nombre, borrar", () -> listSheet(u), null, "Revisar señal, actualizar,\nrenombrar o borrar la lista");
            }
            if (movil && lists.isEmpty() && guia.modo() != AiriGuia.SIN) homeRows.addView(guia.fila("Todavía no tienes listas de canales.\nAñade una y yo la ordeno.", Airi.WAITING), new LinearLayout.LayoutParams(-1, -2));
            LinearLayout row = section(lists.isEmpty() ? "Empieza aquí" : "Más listas", null);
            action(row, "＋", "Añadir lista", "enlace .m3u", () -> ask("Añadir lista IPTV", "Pega el enlace de la lista (.m3u). Puedes tener varias.", "https://…", true, u -> open(u, null, new LinkedHashMap<>(), "auto", 0, null)),
                    null, "Puedes tener varias listas:\nChile, internacional, deportes…");
        } else {
            if (!vids.isEmpty()) {
                LinearLayout row = section("Seguir viendo", "mantén OK para más opciones");
                for (int i = 0; i < vids.size() && i < 6; i++) videoCard(row, vids.get(i));
                if (vids.size() > 6) {
                    LinearLayout row2 = section("Historial", "lo que viste antes");
                    for (int i = 6; i < vids.size() && i < 30; i++) videoCard(row2, vids.get(i));
                }
            } else if (movil && guia.modo() != AiriGuia.SIN) homeRows.addView(guia.fila("Todavía no has visto nada.\nAbre un video y aquí queda dónde vas.", Airi.WAITING), new LinearLayout.LayoutParams(-1, -2));
            else {
                TextView e = label("Todavía no has visto ningún video.\nAbre un enlace y aquí quedará con su miniatura, su nombre y dónde te quedaste.", 14, SUB);
                e.setPadding(dp(4), dp(10), 0, dp(10));
                homeRows.addView(e);
            }
            if (queue.size() > 1) {
                LinearLayout row = section("Tu lista de capítulos", queue.size() + " en cola");
                for (int i = 0; i < queue.size(); i++) {
                    final int ix = i;
                    String qu = queue.get(i).optString("u");
                    card(row, dp(176), dp(98), shot(qu), null, "▶", videoName(qu, entryTitle(i)), "Capítulo " + (i + 1) + " de la cola", SUB, 0, () -> playIndex(ix), null, "Capítulo " + (ix + 1) + " de tu cola");
                }
            }
            // 6.0: se va la fila «Abrir»: un enlace se pega en el buscador de Explorar o se comparte, y la caché se borra
            // en Ajustes › Respaldo › Liberar espacio
        }

        // filas que suben y aparecen, una tras otra, solo al llegar a la sección (al refrescar no se mueven)
        if (revealNext || focus) {
            revealNext = false;
            for (int i = 0; i < homeRows.getChildCount(); i++) {
                View rv = homeRows.getChildAt(i);
                if (i < 12) Ui.reveal(rv, i * 45); else { rv.setAlpha(1f); rv.setTranslationY(0); }
            }
        }

        // foco: lo primero al llegar; si se refrescó, donde estaba
        View target = null;
        if (focus) target = firstCard();
        else if (inRows) {
            View rv = keepRow >= 0 && keepRow < homeRows.getChildCount() ? homeRows.getChildAt(keepRow) : null;
            if (rv instanceof HorizontalScrollView) { ViewGroup r = (ViewGroup) ((ViewGroup) rv).getChildAt(0); if (r.getChildCount() > 0) target = r.getChildAt(Math.max(0, Math.min(keepIx, r.getChildCount() - 1))); }
            if (target == null) target = firstCard();
        }
        if (target != null) { final View f = target; f.post(f::requestFocus); }
        else if (focus || inRows) railItems[railOf(tab)].requestFocus();
        final int ks = focus ? 0 : keepScroll;
        homeScroll.post(() -> homeScroll.scrollTo(0, ks));

        adminAll();
        if (focus && !homeGreeted) {
            homeGreeted = true;
            guia.llegar();
        }
    }

    // ---------- Inicio: destacado, accesos, cartelera de Muvix Talca y TMDB

    /** Botón «Ver» del destacado (primer foco del inicio). */
    View heroPlay;
    /** Etiqueta (setTag) con la imagen de una carátula que pasa al fondo grande. */
    static final int ART_TAG = 0x7f0a0b02;

    /** Imagen grande de una película o serie de TMDB (fondo si hay; si no, su carátula). */
    static String heroArt(Catalog.Title t) { return t == null ? null : t.backdropUrl != null ? t.backdropUrl : t.imageUrl; }

    /** El fondo grande sigue al foco: espera 350 ms quieto para no cargar cada carátula al recorrer una fila. */
    final Runnable artFollow = () -> {
        if (backdrop == null || home == null || home.getVisibility() != View.VISIBLE) return;
        View f = getCurrentFocus();
        if (f == null) return;
        Object art = f.getTag(ART_TAG);
        if (art instanceof String) backdrop.show((String) art, ((String) art).equals(f.getTag(ART_TAG + 1)) ? Images.BACKDROP : Images.POSTER);
        else if (f == heroPlay && tab == 0) backdrop.show(heroArt(heroNow()), Images.BACKDROP);
    };
    TextView heroTag, heroTitle, heroMeta, heroText;
    Ui.Dots heroDots;
    List<Catalog.Title> heroItems = new ArrayList<>();
    int heroIx;
    View heroBox;

    /** Texto de funciones de cada carátula de Muvix (se actualiza solo cuando llegan los horarios). */
    final Map<String, TextView> movieSubs = new HashMap<>();

    void refreshSummaries() {
        for (MuvixParse.Movie m : feed.nowMovies) {
            TextView t = movieSubs.get(m.key);
            String s = feed.summary(m);
            if (t == null || s == null || s.contentEquals(t.getText())) continue;
            t.setText(s);
            if (!t.isFocused() && !((View) t.getParent()).isFocused()) t.setTextColor(s.startsWith("Hoy") ? GREEN : ACCENT);
        }
    }

    /** Lo que Airi dice al pararse en una película de la cartelera. */
    String movieNote(MuvixParse.Movie m) {
        String s = feed.summary(m);
        if (s == null) return m.title + (m.presale ? "\nEn preventa: ya puedes comprar" : "\nBusco los horarios…");
        return m.title + "\n" + s + (m.presale ? "\nPreventa abierta 🎟" : "");
    }

    final HomeFeed.Listener onFeed = () -> { if (home.getVisibility() == View.VISIBLE && tab == 0 && !isSheetOpen()) fillHome(false); };

    /** El destacado cambia solo cada 9 s, salvo que el foco esté encima. */
    final Runnable heroTick = new Runnable() {
        @Override public void run() {
            if (home.getVisibility() != View.VISIBLE || tab != 0 || heroItems.size() < 2 || heroBox == null || !heroBox.isShown()) return;
            View f = getCurrentFocus();
            if (!(f != null && inside(f, heroBox))) bindHero(heroIx + 1);
            h.postDelayed(this, 9000);
        }
    };

    void fillInicio(List<JSONObject> vids, List<Iptv.Ch> favs, List<Iptv.Ch> recCh, List<String> lists) {
        // 1. Destacado: tendencias de TMDB (o la cartelera de Muvix si no hay TMDB)
        heroItems = new ArrayList<>(feed.list("trend"));
        if (heroItems.size() > 6) heroItems = heroItems.subList(0, 6);
        heroBox = null;
        if (movil && !vids.isEmpty()) seguirGrande(vids.get(0));   // lo que ibas viendo manda sobre las tendencias
        else if (!heroItems.isEmpty()) {
            homeRows.addView(hero(), new LinearLayout.LayoutParams(-1, dp(330)));
            bindHero(Math.min(heroIx, heroItems.size() - 1));
        }

        LinearLayout row;
        if (movil) guia.ponerTira(homeRows);

        // 2. Seguir viendo: en el celular, lo primero que se busca (en la tele está en Videos)
        if (movil && vids.size() > 1) {
            row = section("Seguir viendo", null);
            for (int i = 1; i < vids.size() && i < 9; i++) videoCard(row, vids.get(i));
        }
        // 3. Capítulos nuevos de AnimeAV1: directo al reproductor
        if (!feed.anime.isEmpty()) {
            row = section("Capítulos nuevos", FuenteWeb.TODAS.length == 1 ? FuenteWeb.TODAS[0].nombre() : "anime");
            java.util.Set<String> sigo = new java.util.HashSet<>();
            for (JSONObject o : vids) sigo.add(FuenteWeb.serieDe(o.optString("u")));
            List<FuenteWeb.Serie> orden = new ArrayList<>();
            for (FuenteWeb.Serie x : feed.anime) if (sigo.contains(x.id)) orden.add(x);
            final int mias = orden.size();
            for (FuenteWeb.Serie x : feed.anime) if (!orden.contains(x)) orden.add(x);
            for (int z = 0; z < orden.size(); z++) {
                final FuenteWeb.Serie x = orden.get(z);
                final String cap = (z < mias ? "★ La sigues · " : "Capítulo ") + (z < mias ? "cap. " : "") + FuenteWeb.numero(x.numero);
                View c = card(row, dp(movil ? 200 : 176), dp(movil ? 112 : 98), null, null, null, x.titulo, cap, ACCENT, 0, () -> {
                    arteProximo = x.imagen;
                    open(FuenteWeb.enlace(x.id, x.numero), x.titulo + " · " + FuenteWeb.numero(x.numero), new LinkedHashMap<>(), "auto", 0, null);
                }, () -> Motor.abrirSerie(this, x.id), x.titulo + "\n" + cap);
                ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                Images.into(iv, x.imagen, Images.POSTER);
                ((ViewGroup) ((ViewGroup) ((ViewGroup) c).getChildAt(0)).getChildAt(0)).addView(iv, new FrameLayout.LayoutParams(-1, -1));
            }
        }

        // 4. Cartelera de Muvix Talca
        Muvix.Home mh = feed.muvix;
        movieSubs.clear();
        if (mh != null && !feed.nowMovies.isEmpty()) {
            int pre = 0;
            for (MuvixParse.Movie m : feed.nowMovies) if (m.presale) pre++;
            row = section("En cartelera · Muvix Talca", feed.nowMovies.size() + " películas" + (pre > 0 ? " · " + pre + " en preventa" : "") + " · OK: funciones y compra");
            for (final MuvixParse.Movie m : feed.nowMovies) {
                String sum = feed.summary(m);
                View card = posterCard(row, m.poster(), m.title, sum != null ? sum : m.presale ? "Preventa · cargando horarios…" : "Cargando horarios…",
                        sum != null && sum.startsWith("Hoy") ? GREEN : ACCENT, m.presale ? "PREVENTA" : m.rooms.isEmpty() ? null : TextUtils.join(" · ", m.rooms),
                        m.presale ? PINK : BLUE, 0, () -> cine.open(m, feed.merged.get(m.key)), null);
                movieSubs.put(m.key, (TextView) ((ViewGroup) card).getChildAt(2));
                final MuvixParse.Movie fm = m;
                final View.OnFocusChangeListener base = card.getOnFocusChangeListener();
                card.setOnFocusChangeListener((v, has) -> { base.onFocusChange(v, has); if (has) airiNote(movieNote(fm)); });
            }
        } else {
            row = section("Cartelera · Muvix Talca", feed.muvixError != null ? feed.muvixError : "cargando…");
            // 6.0: sin «Actualizar» (se pide sola al abrir y cada 10 min); «Reintentar» solo si hubo un error
            if (feed.muvixError != null) action(row, "↻", "Reintentar", "cartelera de Talca", () -> { toast("Reintentando…"); feed.refresh(true, onFeed); }, null, "Vuelvo a leer muvix.cl");
        }
        if (mh != null && !feed.soonMovies.isEmpty()) {
            row = section("Próximamente en Muvix", "fecha de estreno en Chile");
            for (final MuvixParse.Movie m : feed.soonMovies) {
                posterCard(row, m.poster(), m.title, "Estreno " + Muvix.shortDate(m.date), PEACH, null, 0, 0, () -> cine.open(m, null), m.title + "\nEstreno: " + m.date);
            }
        }

        // 5. TMDB
        if (feed.hasTmdb()) {
            tmdbRow("Tendencias de la semana", "películas y series", feed.list("trend"), true, false);
            tmdbRow("En cines de Chile", "según TMDB", feed.list("now"), false, false);
            tmdbRow("Próximos estrenos en Chile", "fecha de estreno", feed.list("soon"), false, true);
            tmdbRow("Series en tendencia", "esta semana", feed.list("tv"), true, false);
            if (feed.lists.isEmpty() && feed.tmdbError != null) {
                row = section("Películas y series", feed.tmdbError);
                action(row, "↻", "Reintentar", "TMDB", () -> feed.refresh(true, onFeed), null, "Vuelvo a preguntarle a TMDB");
            }
        }

        // 6. Más (6.0: sin «Actualizar»: la cartelera y los estrenos se piden solos al abrir y cada 10 minutos)
        row = section("Más", null);
        action(row, "💜", "Airi", guia.modo() == AiriGuia.SIN ? "apagada" : "cuánto habla y look", () -> guia.menu(false), null, "Elige cuánto hablo\ny de qué color ando 💜");
    }

    /** Celular: lo último que veías, a todo el ancho y con un toque para seguir. */
    private void seguirGrande(final JSONObject o) {
        final String u = o.optString("u"), t = videoName(u, o.optString("t", ""));
        long p = o.optLong("p"), d = o.optLong("d");
        FuenteWeb.leerAntes(u);
        FrameLayout f = new FrameLayout(this);
        f.setBackground(box(SURFACE, 24)); f.setClipToOutline(true);
        ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap b = shot(u); if (b != null) iv.setImageBitmap(b); else if (!o.optString("im").isEmpty()) Images.into(iv, o.optString("im"), Images.POSTER);
        f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        View v = new View(this); v.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { 0xF5000000, 0x99000000, 0x1A000000 }));
        f.addView(v, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(18), 0, dp(18), dp(18));
        TextView n = label(t, 20, TEXT); n.setTypeface(monoB); n.setMaxLines(2); n.setEllipsize(TextUtils.TruncateAt.END); c.addView(n);
        TextView s = label(p > 0 && d > p ? "Quedan " + Math.max(1, (d - p) / 60000) + " min" : o.optBoolean("sig") ? "Siguiente capítulo" : "Ver otra vez", Ui.LABEL, Ui.ON_IMAGE); s.setPadding(0, dp(4), 0, dp(12)); c.addView(s);
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
        TextView go = button(Ui.Icon.PLAY, p > 0 ? "Seguir" : "Ver", () -> openRecent(o), true);
        ((GradientDrawable) go.getBackground()).setColor(Ui.INVERSE_SURFACE); go.setTextColor(Ui.INVERSE_ON); Ui.lead(go, Ui.Icon.PLAY, 20);
        r.addView(go);
        if (FuenteWeb.de(u) != null) {
            final String slug = FuenteWeb.serieDe(u);
            TextView cs = button(Ui.Icon.LIST, "Capítulos", () -> Motor.abrirSerie(this, slug));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2); cl.leftMargin = dp(Ui.S); r.addView(cs, cl);
        }
        c.addView(r);
        f.addView(c, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        if (p > 0 && d > 0) {
            View riel = new View(this); riel.setBackgroundColor(0x4DFFFFFF); f.addView(riel, new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM));
            View av = new View(this); av.setBackgroundColor(ACCENT); av.setPivotX(0); av.setScaleX(Math.min(1f, p / (float) d)); f.addView(av, new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM));
        }
        f.setClickable(true); Ui.hundir(f);
        f.setOnClickListener(x -> openRecent(o)); f.setOnLongClickListener(x -> { videoSheet(o); return true; });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(226)); lp.setMargins(dp(8), dp(4), dp(20), dp(4));
        homeRows.addView(f, lp);
        if (backdrop != null) backdrop.show(null, Images.BACKDROP);
    }

    void tmdbRow(String title, String hint, List<Catalog.Title> items, boolean ranked, boolean dates) {
        if (items.isEmpty()) return;
        LinearLayout row = section(title, hint);
        for (int i = 0; i < items.size() && i < 20; i++) {
            final Catalog.Title t = items.get(i);
            String sub = dates && t.date != null ? "Estreno " + niceDate(t.date) : CatalogScreen.metaLine(t);
            View pc = posterCard(row, t.imageUrl, t.name, sub, dates ? PEACH : t.kind == Catalog.Kind.SERIES ? PINK : SUB,
                    t.rating >= 7.5 ? "★ " + String.format(Locale.ROOT, "%.1f", t.rating) : null, PEACH, ranked && i < 10 ? i + 1 : 0,
                    () -> catalog.openTitleFromHome(t), t.name + "\n" + CatalogScreen.metaLine(t));
            // en TMDB hay imagen de fondo apaisada: mejor que la carátula estirada
            if (t.backdropUrl != null) { pc.setTag(ART_TAG, t.backdropUrl); pc.setTag(ART_TAG + 1, t.backdropUrl); }
        }
    }

    /** «2026-12-17» → «jue 17 dic». */
    static String niceDate(String iso) {
        try {
            java.util.Date d = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(iso);
            return new java.text.SimpleDateFormat("EEE d MMM", new Locale("es")).format(d).replace(".", "");
        } catch (Exception e) { return iso; }
    }

    void selectTabFocus(int i) { railItems[railOf(i)].requestFocus(); }

    /** Carátula 2:3 con insignia opcional (PREVENTA, nota) y número de ranking, al estilo de las tiendas de video. */
    View posterCard(LinearLayout row, String img, String t1, String t2, int t2color, String badge, int badgeColor, int rank,
                    final Runnable click, final String note) {
        int w = dp(146), ih = dp(219);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(0.5f), 0, dp(0.5f), dp(6));
        c.setClipChildren(false); c.setClipToPadding(false);
        Ui.Ring ring = new Ui.Ring(Ui.R_CARD);
        FrameLayout rf = Ui.ringFrame(this, ring);
        FrameLayout pic = new FrameLayout(this);
        pic.setBackground(box(SURFACE, Ui.R_CARD));
        pic.setClipToOutline(true);
        rf.addView(pic, new FrameLayout.LayoutParams(w - dp(12), ih));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Images.into(iv, img, Images.POSTER);
        pic.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        if (badge != null) {
            TextView b = label(badge, 10, CRUST);
            b.setTypeface(monoB); b.setIncludeFontPadding(false);
            b.setPadding(dp(8), dp(4), dp(8), dp(4));
            b.setBackground(box(badgeColor, 10));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            bp.setMargins(dp(8), dp(8), 0, 0);
            pic.addView(b, bp);
        }
        if (rank > 0) {
            TextView r = label(String.valueOf(rank), 14, TEXT);
            r.setTypeface(monoB); r.setGravity(Gravity.CENTER); r.setIncludeFontPadding(false);
            r.setBackground(box(Ui.alpha(Ui.BG, 0xCC), 14));
            FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM | Gravity.START);
            rp.setMargins(dp(8), 0, 0, dp(8));
            pic.addView(r, rp);
        }
        c.addView(rf, new LinearLayout.LayoutParams(-2, -2));
        TextView a = label(t1, 13, TEXT);
        a.setTypeface(monoB); a.setSingleLine(true); a.setEllipsize(TextUtils.TruncateAt.END);
        a.setPadding(dp(Ui.RING_PAD + 1), dp(3), 0, 0);
        c.addView(a, new LinearLayout.LayoutParams(w - dp(1), -2));
        TextView b2 = label(t2 == null ? "" : t2, 11, t2color);
        b2.setSingleLine(true); b2.setEllipsize(TextUtils.TruncateAt.END);
        b2.setPadding(dp(Ui.RING_PAD + 1), dp(1), 0, 0);
        c.addView(b2, new LinearLayout.LayoutParams(w - dp(1), -2));
        Ui.cardFocus(c, ring, Ui.SCALE_CARD);
        // su imagen pasa al fondo grande cuando el foco se queda quieto aquí
        if (img != null) c.setTag(ART_TAG, img);
        final View.OnFocusChangeListener base = c.getOnFocusChangeListener();
        c.setOnFocusChangeListener((v, has) -> { base.onFocusChange(v, has); if (has && note != null && !adminBusy()) airiNote(note); });
        c.setOnClickListener(v -> click.run());
        c.setContentDescription(t1 + (t2 == null ? "" : ", " + t2) + (badge == null ? "" : ", " + badge));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, -2);
        lp.rightMargin = dp(4);
        row.addView(c, lp);
        return c;
    }

    /**
     * Destacado grande con el fondo de la película (M3 Expressive: forma grande, título fuerte). Un solo botón con
     * foco: OK = ver ahora, mantener OK = ficha, ← → = otra película; los puntos dicen en cuál vas.
     */
    View hero() {
        // sin caja: la imagen es el fondo grande de toda la portada (Backdrop) y aquí van solo las letras
        FrameLayout hv = new FrameLayout(this);
        hv.setClipChildren(false); hv.setClipToPadding(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.BOTTOM);
        col.setPadding(dp(movil ? 10 : Ui.XS + 2), dp(Ui.XL), dp(Ui.XXL + 2), dp(Ui.L));
        col.setClipChildren(false); col.setClipToPadding(false);
        heroCol = col;
        heroTag = label("", Ui.CAPTION + 1, Ui.ON_IMAGE); heroTag.setTypeface(monoB);
        col.addView(heroTag);
        heroTitle = label("", Ui.DISPLAY, TEXT); heroTitle.setTypeface(monoB); heroTitle.setLetterSpacing(-0.04f);
        heroTitle.setMaxLines(2); heroTitle.setEllipsize(TextUtils.TruncateAt.END); heroTitle.setMaxWidth(dp(620));
        heroTitle.setLineSpacing(0, 0.92f); heroTitle.setPadding(0, dp(Ui.XS), 0, 0);
        col.addView(heroTitle);
        heroMeta = label("", Ui.LABEL, Ui.ON_IMAGE); heroMeta.setPadding(0, dp(6), 0, 0);
        col.addView(heroMeta);
        heroText = label("", Ui.BODY, Ui.ON_IMAGE);
        heroText.setMaxLines(2); heroText.setEllipsize(TextUtils.TruncateAt.END); heroText.setMaxWidth(dp(560));
        heroText.setLineSpacing(dp(2), 1f); heroText.setPadding(0, dp(Ui.S), 0, 0);
        col.addView(heroText);
        LinearLayout btns = new LinearLayout(this);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        btns.setClipChildren(false);
        btns.setPadding(0, dp(Ui.L), 0, 0);
        final TextView play = button(Ui.Icon.PLAY, "Ver ahora", () -> { Catalog.Title t = heroNow(); if (t != null) catalog.watchFromHome(t); }, true);
        play.setOnLongClickListener(v -> { Catalog.Title t = heroNow(); if (t != null) catalog.openTitleFromHome(t); return true; });
        btns.addView(play);
        heroPlay = play;
        TextView hint = label(movil ? "" : "← →  otra  ·  mantén OK: ficha", Ui.CAPTION + 1, Ui.ON_IMAGE);
        hint.setPadding(dp(Ui.L), 0, dp(Ui.L), 0);
        btns.addView(hint);
        heroDots = new Ui.Dots(this);
        btns.addView(heroDots);
        col.addView(btns);
        hv.addView(col, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(-1, dp(330));
        hv.setLayoutParams(outer);
        heroBox = hv;
        return hv;
    }

    View heroCol;

    Catalog.Title heroNow() { return heroItems.isEmpty() ? null : heroItems.get(Math.max(0, Math.min(heroIx, heroItems.size() - 1))); }

    /** ← → en el destacado: la película siguiente o la anterior entra deslizándose desde ese lado. */
    void heroStep(int d) {
        bindHero(heroIx + d);
        h.removeCallbacks(heroTick); h.postDelayed(heroTick, 9000);
        Catalog.Title t = heroNow();
        if (t != null && !adminBusy()) airiNote(t.name + "\nOK para verla · mantén OK: ficha");
    }

    void bindHero(int ix) {
        if (heroItems.isEmpty() || heroBox == null) return;
        int n = heroItems.size();
        int was = heroIx;
        heroIx = ((ix % n) + n) % n;
        Catalog.Title t = heroItems.get(heroIx);
        // el fondo grande pasa a esta película salvo que el foco esté en otra carátula (esa manda)
        View f = getCurrentFocus();
        if (backdrop != null && (f == null || f.getTag(ART_TAG) == null)) backdrop.show(heroArt(t), Images.BACKDROP);
        // las letras nuevas suben y aparecen (las de antes se van rápido)
        if (heroCol != null && was != heroIx && heroTitle.getText().length() > 0) {
            heroCol.animate().cancel();
            heroCol.setAlpha(0f); heroCol.setTranslationY(dp(14));
            heroCol.animate().alpha(1f).translationY(0).setDuration(Ui.LONG).setInterpolator(Ui.EASE).start();
        }
        heroTag.setText("TENDENCIA #" + (heroIx + 1) + " DE LA SEMANA · " + CatalogScreen.kindName(t.kind).toUpperCase(new Locale("es")));
        heroTitle.setText(t.name);
        heroMeta.setText((t.year > 0 ? t.year + "" : "") + (t.rating > 0 ? (t.year > 0 ? "  ·  " : "") + "★ " + String.format(Locale.ROOT, "%.1f", t.rating) : ""));
        heroText.setText(t.overview == null ? "" : t.overview);
        heroDots.set(n, heroIx);
        heroDots.requestLayout();
        heroPlay.setContentDescription("Ver ahora " + t.name + ". Película " + (heroIx + 1) + " de " + n + ". Izquierda o derecha para cambiar; mantén OK para la ficha");
    }

    /** Le dice a Airi qué está seleccionado (en una grilla o lista, la tarjeta elegida, no la grilla entera). */
    final Runnable airiTrack = () -> {
        View n = getCurrentFocus();
        if (n == null || !n.isShown() || airi == null || !airi.browse) return;
        if (n instanceof android.widget.AbsListView) { View sel = ((android.widget.AbsListView) n).getSelectedView(); if (sel != null) n = sel; }
        int[] p1 = new int[2], p2 = new int[2];
        n.getLocationOnScreen(p1); airi.getLocationOnScreen(p2);
        float l = p1[0] - p2[0], t = p1[1] - p2[1];
        airi.setFocus(new android.graphics.RectF(l, t, l + n.getWidth() * n.getScaleX(), t + n.getHeight() * n.getScaleY()));
    };

    /**
     * En una fila horizontal (carátulas, botones, pestañas), ← y → recorren solo esa fila y se detienen en las
     * puntas: con la tecla mantenida ya no se escapa el foco a otra fila ni a las pestañas.
     */
    boolean rowKey(KeyEvent e) {
        int k = e.getKeyCode();
        if (k != KeyEvent.KEYCODE_DPAD_LEFT && k != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
        View f = getCurrentFocus();
        // la barra adelanta; en un texto, ←/→ mueven el cursor; las grillas y listas (capítulos, canales, temporadas)
        // manejan sus propias flechas y, en su borde, el foco pasa a lo que está al lado
        if (f == null || f == bar || f instanceof EditText || f instanceof android.widget.AbsListView || !(f.getParent() instanceof LinearLayout)) return false;
        LinearLayout row = (LinearLayout) f.getParent();
        if (row.getOrientation() != LinearLayout.HORIZONTAL) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        int i = row.indexOfChild(f), d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
        // destacado del Inicio: ← → cambian la película (los puntos muestran cuál es)
        if (f == heroPlay && heroItems.size() > 1) { heroStep(d); return true; }
        for (int j = i + d; j >= 0 && j < row.getChildCount(); j += d) {
            View v = row.getChildAt(j);
            if (v.getVisibility() == View.VISIBLE && v.isFocusable()) { v.requestFocus(); return true; }
            if (v.getVisibility() == View.VISIBLE && v instanceof ViewGroup && v.requestFocus(d < 0 ? View.FOCUS_LEFT : View.FOCUS_RIGHT)) return true;
        }
        // punta izquierda de una fila de la portada: a la barra lateral (en la sección elegida); si no, se queda ahí
        if (d < 0 && home.getVisibility() == View.VISIBLE && inside(f, homeRows)) railItems[railOf(tab)].requestFocus();
        return true;
    }

    /** Lo que Airi cuenta al llegar a cada pestaña. */
    String tabSummary(int t) {
        List<JSONObject> vids = FuenteWeb.porSerie(recentsOf("recents"));
        List<String> lists = listUrls();
        int favs = colList(FAV, null).size();
        if (t == 1) {
            if (lists.isEmpty()) return "Todavía no tienes listas.\nAñade una y yo la ordeno.";
            int total = 0, ok = 0;
            for (String u : lists) { List<Iptv.Ch> l = listCache.get(u); if (l != null) { total += l.size(); ok += alive(l); } }
            int g = myGroups().size();
            return (lists.size() == 1 ? "1 lista" : lists.size() + " listas") + ": " + ok + " de " + total + " canales con señal."
                    + "\n" + (favs == 0 ? "Aún sin favoritos: mantén OK sobre un canal." : favs + " favoritos" + (g > 0 ? " y " + g + (g == 1 ? " grupo tuyo." : " grupos tuyos.") : "."));
        }
        if (t == 2) {
            if (vids.isEmpty()) return "Aquí guardo lo que vas viendo:\nminiatura, nombre y dónde quedaste.";
            String sabe = guia.resumenVideos();
            if (sabe != null) return sabe;
            JSONObject o = vids.get(0);
            long p = o.optLong("p", 0);
            return (vids.size() == 1 ? "1 video" : vids.size() + " videos") + " en tu historial.\n" + AiriSabe.con("Lo último: ", videoName(o.optString("u"), o.optString("t", "")), p > 0 ? " (" + time(p) + ")" : "");
        }
        Muvix.Home mh = feed == null ? null : feed.muvix;
        if (mh != null && !mh.now.isEmpty()) {
            int pre = 0;
            for (MuvixParse.Film f : mh.now) if (f.presale) pre++;
            String mas = pre > 0 && !mh.soon.isEmpty() ? pre + " en preventa y " + mh.soon.size() + " por estrenar 🎬" : pre > 0 ? pre + " en preventa 🎟" : mh.soon.isEmpty() ? "" : mh.soon.size() + (mh.soon.size() == 1 ? " estreno" : " estrenos") + " en camino 🎬";
            return "En Muvix Talca hay " + mh.now.size() + (mh.now.size() == 1 ? " película" : " películas") + (mas.isEmpty() ? "." : ",\n" + mas);
        }
        int half = 0;
        for (JSONObject o : vids) if (o.optLong("p", 0) > 0) half++;
        if (vids.isEmpty() && lists.isEmpty()) return "Abre un enlace o añade una lista IPTV\ny yo me encargo del resto.";
        return (half > 0 ? "Tienes " + half + (half == 1 ? " video a medias." : " videos a medias.") : vids.isEmpty() ? "Sin videos pendientes." : "Nada a medias por ahora.")
                + "\n" + (favs > 0 ? favs + " canales favoritos listos." : lists.isEmpty() ? "Añade una lista en IPTV." : "Tus canales están en IPTV.");
    }

    void listSheet(final String u) {
        List<Item> it = new ArrayList<>();
        it.add(new Item("🩺  Revisar la señal ahora", false, () -> {
            if (Checker.running != null) { toast("Ya estoy revisando una lista"); return; }
            Checker.file(this, u).delete(); chkStamp.remove(u);
            adminAll();
        }));
        it.add(new Item("🔄  Actualizar la lista", false, () -> open(u, null, new LinkedHashMap<>(), "auto", 0, null)));
        it.add(new Item("✏  Cambiarle el nombre", false, () -> ask("Nombre de la lista", "Por ejemplo: Chile, Internacional, Deportes…", listName(u), false, name -> { Iptv.rename(prefs, u, name); fillHome(false); })));
        it.add(new Item("🗑  Borrar la lista", false, () -> {
            List<Item> c = new ArrayList<>();
            c.add(new Item("No, dejarla", false, null));
            c.add(new Item("Sí, borrar «" + listName(u) + "»", false, () -> {
                if (u.equals(Checker.running)) Checker.cancel();
                Iptv.remove(this, prefs, u);
                Checker.file(this, u).delete();
                listCache.remove(u); listStamp.remove(u); listIndex.remove(u);
                if (u.equals(listUrl)) { listUrl = null; chAll = new ArrayList<>(); }
                if (u.equals(bList)) bList = null;
                airiSay(Airi.IDLE, "Lista borrada.", 3000);
                fillHome(true);
            }));
            sheet("¿Borrar la lista?", c);
        }));
        sheet("📡 " + listName(u), it);
    }

    void groupSheet(final String g) {
        List<Item> it = new ArrayList<>();
        it.add(new Item("✏  Cambiarle el nombre", false, () -> ask("Nombre del grupo", "", g, false, name -> {
            if (FAV.equals(name) || cols().has(name)) { toast("Ya existe un grupo con ese nombre"); return; }
            try { JSONObject o = cols(); o.put(name, o.optJSONArray(g)); o.remove(g); saveCols(o); } catch (Exception ignored) { }
            fillHome(false);
        })));
        it.add(new Item("🗑  Borrar el grupo (los canales no se borran)", false, () -> {
            JSONObject o = cols(); o.remove(g); saveCols(o);
            airiSay(Airi.IDLE, "Grupo «" + g + "» borrado.", 3000);
            fillHome(false);
        }));
        sheet("📁 " + g, it);
    }

    final Runnable airiWait = () -> { airiBusy = true; airi.play(Airi.WAITING, false, Airi.IDLE); airi.say("Cargando…", 0); updateAiri(); };

    /** Lo que antes era la ruedita de carga: ahora lo dice Airi. */
    void status(String msg, boolean spin) {
        if (tactil != null) { if (url != null || (msg == null && !spin)) tactil.estado(msg, spin); return; }
        h.removeCallbacks(airiWait);
        if (msg == null && !spin) {
            if (airiBusy) { airiBusy = false; airi.hush(); airi.play(Airi.IDLE, false, Airi.IDLE); airiHold = System.currentTimeMillis() + 600; }
        } else if (msg == null) {
            if (!airiBusy) h.postDelayed(airiWait, 900);
        } else {
            airiBusy = true;
            airi.play(spin ? Airi.WAITING : Airi.FAILED, !spin, Airi.WAITING);
            airi.say(msg, 0);
        }
        updateAiri();
    }

    void airiSay(int anim, String text, long ms) {
        if (movil) return;   // en el celular Airi taparía el contenido: lo importante sale como aviso
        airi.play(anim, anim != Airi.IDLE && anim != Airi.WAITING, Airi.IDLE);
        airi.say(text, ms);
        airiQuiet = System.currentTimeMillis() + Math.min(ms, 3000);
        airiHold = System.currentTimeMillis() + ms + 400;
        updateAiri();
    }

    /** Lo que Airi dice por conversar (saludos, resúmenes, «En pausa»): callada o sin Airi, no sale. */
    void airiCharla(int anim, String text, long ms) { if (text != null && guia.conversa()) airiSay(anim, text, ms); }

    /** Airi aparece con el menú, en la portada o cuando tiene algo que decir; si no, deja ver el video. */
    void updateAiri() {
        if (airi == null) return;
        if (movil) { airi.setVisibility(View.GONE); return; }
        boolean menu = overlay.getVisibility() == View.VISIBLE, hm = home.getVisibility() == View.VISIBLE,
                top = hm || browser.getVisibility() == View.VISIBLE || (catalog != null && catalog.isOpen()) || (cine != null && cine.isOpen());
        airi.setBrowse(top);
        if (!top) airi.moveTo(-1); // con el video vuelve a su rincón
        boolean show = airiBusy || menu || top || System.currentTimeMillis() < airiHold;
        airi.animate().translationY(menu && !top ? -dp(168) : 0).setDuration(260).setInterpolator(EMPHASIZED).start();
        if (show && airi.getVisibility() != View.VISIBLE) { airi.setAlpha(0f); airi.setVisibility(View.VISIBLE); airi.animate().alpha(1f).setDuration(200).start(); }
        else if (!show && airi.getVisibility() == View.VISIBLE) airi.setVisibility(View.INVISIBLE);
    }

    final Runnable hideToast = () -> toast.setVisibility(View.GONE);
    void toast(String s) {
        boolean was = toast.getVisibility() == View.VISIBLE;
        toast.setText(dedo(s)); toast.setVisibility(View.VISIBLE);
        toast.bringToFront();
        if (!was) { toast.setAlpha(0f); toast.setTranslationY(-dp(16)); toast.animate().alpha(1f).translationY(0).setDuration(Ui.MEDIUM).setInterpolator(Ui.EMPHASIZED).start(); }
        h.removeCallbacks(hideToast); h.postDelayed(hideToast, 2500);
    }

    void bump() { hideAt = System.currentTimeMillis() + 6000; }

    void showOverlay(boolean focusPlay) {
        if (movil && (Movil.enVentana(this) || tactil.bloqueado() || url == null)) return;
        refreshButtons(); refreshProgress();
        overlay.setVisibility(View.VISIBLE);
        overlay.setAlpha(0f); overlay.animate().alpha(1f).setDuration(150).start();
        if (focusPlay) bFirst.requestFocus();
        bump();
        updateAiri();
        guia.alAbrirControles();
    }

    /** Muestra los controles un momento sin robar el foco (teclas multimedia). */
    void peek() { if (overlay.getVisibility() != View.VISIBLE) { showOverlay(false); bar.requestFocus(); } else bump(); refreshButtons(); }

    void hideOverlay() { if (movil && url != null) Movil.barras(this, false); overlay.setVisibility(View.GONE); panel.setVisibility(View.GONE); updateAiri(); }

    void toggleInfo() {
        infoOn = !infoOn;
        infoView.setText(infoText());
        infoView.setVisibility(infoOn ? View.VISIBLE : View.GONE);
    }

    void refreshButtons() {
        if (player == null || bFirst == null) return;
        if (tactil != null) tactil.refrescar();
        boolean playing = player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED;
        mState.setText(failed ? "Error" : !playing ? "En pausa" : live ? "En vivo" : "Reproduciendo");
        mState.setBackground(box(failed || (live && playing) ? RED : playing ? GREEN : PEACH, 14));
        bLive.setVisibility(live ? View.VISIBLE : View.GONE);
        bSpeed.setVisibility(live ? View.GONE : View.VISIBLE);
        bFirst.setText(chPlaying != null ? "Canales" : webVideo != null ? "Capítulos" : "Lista");
        bar.setVisibility(player.isCurrentMediaItemSeekable() || !live ? View.VISIBLE : View.INVISIBLE);
        float sp = player.getPlaybackParameters().speed;
        bSpeed.setText(Math.abs(sp - 1f) < 0.01f ? "Velocidad" : ("Velocidad " + sp + "x").replace(".0x", "x"));
    }

    void refreshProgress() {
        if (player == null) return;
        if (tactil != null) { tactil.avance(); return; }
        Format vf = player.getVideoFormat();
        mRes.setText(vf == null ? "audio" : vf.height + "p");
        mBuf.setText("Buffer " + player.getTotalBufferedDuration() / 1000 + " s");
        mBuf.setVisibility(View.GONE); mDl.setVisibility(View.GONE);   // lo técnico va en Más › Información
        if (pf != null) mDl.setText(pf.complete ? "Descargado" : "Descarga " + pf.percent + " %");
        mClock.setText(new java.text.SimpleDateFormat("HH:mm", Locale.US).format(new java.util.Date()));
        long dur = player.getDuration(), pos = player.getCurrentPosition(), buf = player.getBufferedPosition();
        if (dur == C.TIME_UNSET || dur <= 0) { bar.set(0, 0, 0, -1); timeView.setText(live ? "En vivo" : time(pos)); return; }
        float cached = pf != null && pf.percent >= 0 ? pf.percent / 100f : -1;
        bar.set(pos / (float) dur, buf / (float) dur, 1, cached);
        if (live) {
            long off = player.getCurrentLiveOffset();
            timeView.setText(off == C.TIME_UNSET ? "En vivo" : off < 30000 ? "En vivo" : "−" + time(off));
        } else {
            timeView.setText(time(pos) + " / " + time(dur));
        }
    }

    /** 6.0: el panel a la vista se abrió desde «Más»: Atrás vuelve a «Más» y no cierra todo (regla 4: un paso). */
    private boolean panelDesdeMas;

    /** Título y detalle de lo que se ve, arriba de los controles (serie, temporada, número y nombre). */
    void ponerTitulo() {
        String[] x = panelCaps.cabecera();
        titleView.setText(x[0]); detalleView.setText(x[1]);
        detalleView.setVisibility(x[1].isEmpty() ? View.GONE : View.VISIBLE);
        if (tactil != null && player != null) tactil.refrescar();
    }

    /** Sombra suave bajo el panel: desde el costado, o desde abajo si el celular está de pie. */
    void sombraDelPanel(boolean costado) {
        panelSombra.setBackground(new GradientDrawable(costado ? GradientDrawable.Orientation.RIGHT_LEFT : GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] { 0x99000000, 0x73000000, 0x00000000 }));
    }

    /** Deja el panel vacío y con su título, para llenarlo; después, {@link #verPanel}. */
    void vaciarPanel(String t) {
        boolean visible = panel.getVisibility() == View.VISIBLE, eraMas = visible && "Más".contentEquals(panelTitle.getText());
        if ("Más".equals(t) || !visible) panelDesdeMas = false;   // oculto sin closePanel (controles escondidos): se parte de cero
        if (eraMas && !"Más".equals(t)) panelDesdeMas = true;
        panelTitle.setText(t);
        panelCabeza.removeAllViews(); panelCabeza.setVisibility(View.GONE);
        ((ScrollView) panelList.getParent()).setOnScrollChangeListener(null);
        panelList.removeAllViews();
    }

    void showPanel(String t, List<Item> items) {
        int keep = -1;
        if (panel.getVisibility() == View.VISIBLE && t.contentEquals(panelTitle.getText())) {
            View f = panelList.getFocusedChild();
            if (f != null) keep = panelList.indexOfChild(f);
        }
        vaciarPanel(t);
        View first = null, sel = null;
        int n = 0;
        for (final Item it : items) {
            final TextView r = label((it.on && it.run == null ? "●  " : "") + it.label, it.run == null ? 12 : 14, it.run == null ? SUB : it.on ? ACCENT : TEXT);
            r.setIncludeFontPadding(false);
            r.setPadding(dp(16), dp(it.run == null ? 10 : 13), dp(16), dp(it.run == null ? 4 : 13));
            if (it.run != null) {
                r.setGravity(Gravity.CENTER_VERTICAL); if (movil) r.setMinHeight(dp(Ui.TOQUE));
                r.setTypeface(monoB);
                GradientDrawable bg = box(CARD, 18);
                r.setBackground(bg);
                if (it.on) Ui.lead(r, Ui.Icon.CHECK, 18);
                expressive(r, bg, CARD, 18, 12, Ui.SCALE_ROW, new TextView[] { r }, new int[] { it.on ? ACCENT : TEXT });
                r.setOnClickListener(v -> { bump(); it.run.run(); });
                if (first == null) first = r;
                if (it.on && sel == null) sel = r;
                if (n == keep) sel = r;
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(3), 0, dp(3));
            panelList.addView(r, lp);
            n++;
        }
        verPanel(sel != null ? sel : first);
        if (movil && sel != null) { final View s0 = sel; panelList.post(() -> ((ScrollView) panelList.getParent()).scrollTo(0, Math.max(0, s0.getTop() - dp(90)))); }
    }

    /** Tele: Capítulos usa todo el alto (si no, cabrían menos de dos filas); la barra queda debajo, sin verse ni recibir el foco. */
    private void taparBarra(boolean si) {
        if (movil || overlay == null) return;
        overlay.animate().cancel(); overlay.setAlpha(si ? 0f : 1f);
        ((ViewGroup) overlay).setDescendantFocusability(si ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_BEFORE_DESCENDANTS);
    }

    void verPanel(View foco) {
        boolean alto = !movil && PanelCapitulos.TITULO.contentEquals(panelTitle.getText());
        if (!movil) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
            int arriba = dp(alto ? 20 : 96), abajo = dp(alto ? 20 : 168);
            if (lp.topMargin != arriba || lp.bottomMargin != abajo) { lp.topMargin = arriba; lp.bottomMargin = abajo; panel.setLayoutParams(lp); }
        }
        panel.setVisibility(View.VISIBLE); panel.bringToFront();
        if (movil) overlay.setAlpha(0f);   // nada se transparenta detrás del panel
        if (foco != null) foco.requestFocus();
        taparBarra(alto);
        bump();
    }

    void closePanel() {
        panelDesdeMas = false;
        panel.setVisibility(View.GONE);
        if (movil) overlay.animate().alpha(1f).setDuration(150).start();
        if (overlay.getVisibility() == View.VISIBLE) (lastBtn != null && lastBtn.getVisibility() == View.VISIBLE ? lastBtn : bFirst).requestFocus();
        bump();
    }

    /** Barra de progreso: reproducido, en buffer y descargado. */
    final class Bar extends View {
        float pos, buf, dur, cached = -1;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        Bar(Context c) {
            super(c);
            setFocusable(true);
            setOnFocusChangeListener((v, f) -> invalidate());
        }
        void set(float pos, float buf, float dur, float cached) {
            this.pos = Math.max(0, Math.min(1, pos)); this.buf = Math.max(0, Math.min(1, buf)); this.dur = dur; this.cached = cached;
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), cy = getHeight() / 2f, t = dp(isFocused() ? 4 : 2.5f), pad = dp(10);
            float x0 = pad, x1 = w - pad, len = x1 - x0;
            p.setColor(0x55FFFFFF); r.set(x0, cy - t, x1, cy + t); c.drawRoundRect(r, t, t, p);
            if (dur <= 0) return;
            if (cached > 0) { p.setColor(Ui.alpha(Ui.PRIMARY, 0x66)); r.set(x0, cy - t, x0 + len * Math.min(1, cached), cy + t); c.drawRoundRect(r, t, t, p); }
            p.setColor(0x99FFFFFF); r.set(x0, cy - t, x0 + len * buf, cy + t); c.drawRoundRect(r, t, t, p);
            p.setColor(ACCENT); r.set(x0, cy - t, x0 + len * pos, cy + t); c.drawRoundRect(r, t, t, p);
            p.setColor(isFocused() ? FOCUS : ACCENT);
            c.drawCircle(x0 + len * pos, cy, dp(isFocused() ? 9 : 6), p);
        }
    }
}
