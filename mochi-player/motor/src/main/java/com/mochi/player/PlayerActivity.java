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

/** El reproductor de Mochi Play, en la tele y en el celular (HLS, HTTP, DASH, RTSP). */
public class PlayerActivity extends Activity implements Player.Listener {
    static final String TAG = "MochiPlayer";
    static final int PROG = 0, HLS = 1, DASH = 2, RTSP = 3, IPTV = 4, PAGINA = 5;
    // Colores y movimiento: alias de los tokens del sistema de diseño (Ui.java)
    static final int ACCENT = Ui.ACCENT, PINK = Ui.PINK, CRUST = Ui.INVERSE_ON, SURFACE = Ui.SURFACE_HIGHEST,
            TEXT = Ui.ON_SURFACE, SUB = Ui.ON_SURFACE_VARIANT, GREEN = Ui.GREEN, RED = Ui.RED, PEACH = Ui.PEACH, BLUE = Ui.BLUE;
    static final int CARD = Ui.FILA, FOCUS = Ui.INVERSE_SURFACE;
    static final android.animation.TimeInterpolator EMPHASIZED = Ui.EMPHASIZED;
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

    String listUrl;
    List<Iptv.Ch> chPlaying;
    int chIdx = -1;
    boolean viaIptv;
    /** Pedidos por el Panel Casita para la cámara: RTSP por TCP de entrada y sin dejar rastro en recientes. */
    boolean nextTcp, nextPrivate, privateNow, nextExternal, external;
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
    private final GustosVideo.Parejo parejo = new GustosVideo.Parejo();
    /** El sonido va sin abrir al equipo de audio: ahí la app no puede tocar el volumen. */
    private boolean sonidoDirecto;
    View overlay, panel;
    LinearLayout panelList, panelCabeza, buttons;
    TextView detalleView;                      // «Temporada · Capítulo 5 · Nombre», bajo el título
    View panelSombra;                          // oscurece un poco el video detrás del panel: se lee también en escenas claras
    final PanelCapitulos panelCaps = new PanelCapitulos(this);
    TextView titleView, timeView, quedaView, panelTitle, toast;
    Bar bar;
    TextView bFirst, bLive, bSpeed, bAudio, lastBtn, mState, mClock;
    EditText urlBox;
    int vw, vh; float par = 1f;
    int fit;
    long hideAt;

    // 5.0: el mismo APK en el celular. movil = se maneja con el dedo; en la tele nada de esto se crea
    boolean movil, visible;
    static volatile java.lang.ref.WeakReference<PlayerActivity> viva;   // para la IA (ProveedorIA)
    Tactil tactil;
    Sesion sesion;
    String arte, arteProximo;            // imagen del video que se abre, para la pantalla de carga
    int bL, bT, bR, bB;   // bordes ocupados por la cámara y las barras del sistema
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
        cancelarAviso(i);
        handleIntent(i);
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        guia.alDia();
        if (redPendiente != null) { Runnable r = redPendiente; redPendiente = null; r.run(); }
        if (movil && player != null && url != null) {
            if (live) player.seekToDefaultPosition();
            if (player.getPlaybackState() == Player.STATE_IDLE && !failed) player.prepare();
            if (seguirAlVolver) player.setPlayWhenReady(true);
        }
        seguirAlVolver = false;
    }

    @Override protected void onResume() {
        super.onResume();
        enFrente = true;
        h.post(this::siQuedoVacio);
    }
    @Override protected void onPause() { super.onPause(); enFrente = false; otraPantalla = false; }
    /** Entre onResume y onPause. Con otra pantalla ya encima no se decide nada: irse ahora cerraría la que se acaba de abrir. */
    private boolean enFrente;

    /** Se está abriendo otra pantalla nuestra (navegador de Mochi, video de redes): esta queda vacía detrás hasta volver. */
    private boolean otraPantalla;
    /** Pedidos por id o por lista que todavía se están buscando en disco. */
    private int buscando;

    /** 6.0: sin video, aquí no hay nada que mostrar (la portada es el Inicio de Mochi Play). */
    private void siQuedoVacio() {
        if (enFrente && url == null && buscando == 0 && !otraPantalla && redPendiente == null) irse();
    }

    /** Sale del reproductor: a Mochi Play, o a la app que mandó el video. Con {@link #volverAInicio}, siempre a Mochi Play. */
    void irse() {
        if (isFinishing()) return;
        boolean deAfuera = external && !volverAInicio;
        // En ventana flotante no se abre Inicio encima de lo que estás usando: solo se cierra la ventana
        if (!deAfuera && !Movil.enVentana(this)) Motor.abrirInicio(this);
        finish();
    }
    /** Lo pedido no se pudo abrir. Con otro video puesto, se avisa ahí; si no, se sale (el aviso de Android sobrevive a la pantalla). */
    private void noSePudo(String motivo) {
        if (url != null) { if (motivo != null) toast(motivo); return; }
        if (motivo != null) android.widget.Toast.makeText(getApplicationContext(), motivo, android.widget.Toast.LENGTH_LONG).show();
        irse();
    }

    /** Deja la pantalla sin video ni controles, mientras se abre otra o se sale. */
    private void limpiar() {
        hideOverlay();
        panel.setVisibility(View.GONE);
        status(null, false);
        if (movil) Movil.modoVideo(this, false);
        airiBusy = false; airiHold = 0;
        updateAiri();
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
            LimpiezaVideos.enPausa(this);
            return;
        }
        if (url != null) {
            if (!privateNow && !live && playingCh == null) try {   // 4.3: al volver sigue el video donde estaba
                retomar = new JSONObject().put("u", url).put("t", title == null ? "" : title)
                        .put("p", !live && player != null ? Math.max(0, player.getCurrentPosition()) : 0);
                if (!headers.isEmpty()) retomar.put("h", new JSONObject(headers));
                if (paginaOrigen != null) retomar.put("pagina", paginaOrigen);
            } catch (Exception e) { retomar = null; }
            stopPlayback(false); limpiar();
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
        });
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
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

    /** Extra de Mochi Play: al salir del video, volver a sus pantallas. */
    static final String DESDE_INICIO = "desde_inicio";
    /** Se decide con cada intent que llega de afuera (onCreate, onNewIntent), no con los que arma esta actividad. */
    boolean volverAInicio;

    void handleIntent(Intent i) {
        // 6.0: un enlace de tu lista de capítulos, tocado en «En vivo y videos». Solo un id: el enlace ya está en la cola.
        final String colaId = i.getStringExtra("cola_id");
        if (colaId != null) {
            if (trustedCaller(i)) for (int k = 0; k < queue.size(); k++) if (colaId.equals(PuenteProvider.id("r", queue.get(k).optString("u")))) { puenteGen++; playIndex(k); return; }
            noSePudo("Ese video ya no está en tu lista");
            return;
        }
        // 4.3: la IA (Mochi Hija por shell) pide un canal o un «seguir viendo» por id opaco: nunca manda enlaces
        final String pid = i.getStringExtra("puente_id");
        if (pid != null) {
            if (!trustedCaller(i) || !pid.matches("[acr][0-9a-f]{16}")) { noSePudo(null); return; }
            final int s0 = session; final long g0 = ++puenteGen;
            // 6.0: tocado en «En vivo y videos»: ya se sabe cuál es y con cuáles se cambia de canal
            final Canales.Pedido cp = Canales.tomar(pid);
            if (cp != null) { playSet(cp.conjunto, cp.ch); return; }
            buscando++;
            new Thread(() -> {
                JSONObject r = null;
                try { r = PuenteProvider.resolver(this, pid); } catch (Exception e) { Log.w(TAG, "puente_id", e); }
                final JSONObject fr = r;
                h.post(() -> {
                    buscando--;
                    if (g0 != puenteGen || s0 != session) return;   // llegó otra cosa mientras buscaba
                    if (fr == null) { noSePudo("Ya no encuentro ese canal o video"); return; }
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
        if (u == null || u.trim().isEmpty()) { noSePudo(null); return; }
        u = Enlace.limpiar(u);
        // Cualquier app puede mandar enlaces: solo las Mochi (misma llave) o adb pueden pasar cabeceras, lista o cola
        final boolean trusted = trustedCaller(i);
        if (!allowedLink(u, trusted)) {
            Log.w(TAG, "Enlace rechazado (esquema no permitido)");
            noSePudo("Ese tipo de enlace no se puede abrir");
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
            buscando++;
            new Thread(() -> {
                final List<Iptv.Ch> all = Canales.leer(this, il).canales;
                h.post(() -> {
                    buscando--;
                    List<Iptv.Ch> sel = new ArrayList<>();
                    int ix = -1;
                    Iptv.Ch me = null;
                    for (Iptv.Ch c : all) if (ig == null || ig.isEmpty() || ig.equals(c.group)) { if (ix < 0 && fu.equals(c.url)) { ix = sel.size(); me = c; } sel.add(c); }
                    if (me != null && me.headers != null) fhd.putAll(me.headers);
                    if (ix >= 0) { listUrl = il; chPlaying = sel; chIdx = ix; viaIptv = true; markSeen(fu); }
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
        arte = arteProximo; arteProximo = null; abiertoA = android.os.SystemClock.uptimeMillis(); leidoAntes = false; zoom.quitar(); saltos.reiniciar(); fuente = null; webVideo = null; webAudio = null; medio = null; panelCaps.limpiar(); audioCambiado = false;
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
        LimpiezaVideos.abrio(this);
        final int s = ++session;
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
        final FuenteWeb fw = "no".equals(Preferencias.paginas(this)) ? null : FuenteWeb.de(u);
        if (fw != null) { final FuenteWeb.Video mio = Descargas.video(this, u); abrirFuente(fw, u, t == null || t.isEmpty(), s, mio != null ? mio : leido != null ? leido : FuenteWeb.tomar(u)); return; }   // descargado: sin internet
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
                    stopPlayback(false); limpiar();
                    otraPantalla = true;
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
        if (fw.sitioDelVideo() != null && (leido == null || leido.audios.isEmpty() || !Descargas.esLocal(leido.audios.values().iterator().next()))) PuenteWeb.calentar(fw.sitioDelVideo());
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
        stopPlayback(false);
        limpiar();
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
            proximoTele = label("", Ui.BODY, Ui.INVERSE_ON); proximoTele.setTypeface(monoB); proximoTele.setIncludeFontPadding(false);
            proximoTele.setPadding(dp(22), dp(14), dp(22), dp(14)); proximoTele.setBackground(box(Ui.INVERSE_SURFACE, Ui.R_FULL));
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
        arteProximo = arte; nextPrivate = privateNow;   // en privado, el que sigue también
        conservarCache = proximo != null && p.equals(proximo.pagina);
        open(p, null, new LinkedHashMap<>(), "auto", 0, null);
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
        final String u = url, archivo = enlaceVideo();
        new Thread(() -> Descargas.terminado(getApplicationContext(), archivo), "descarga-vista").start();
        alDia().terminadoLuego(v.id == null ? FuenteWeb.serieDe(u) : v.id, v.mal, v.numero, r -> h.post(() -> { if (!isDestroyed()) alTerminar(r, u); }));
    }

    void alTerminar(com.mochi.guide.data.Biblioteca.AlTerminar r, String u) {
        if (r instanceof com.mochi.guide.data.Biblioteca.AlTerminar.Marcado) {
            com.mochi.guide.data.Biblioteca.AlTerminar.Marcado m = (com.mochi.guide.data.Biblioteca.AlTerminar.Marcado) r;
            ultimaMarca = m.getMarca(); ultimaMarcaHasta = System.currentTimeMillis() + 10 * 60000;
            ultimaMarcaTexto = m.getTitulo() + ": ep. " + m.getEpisodio();
            toast(m.getNueva() ? "✓ " + ultimaMarcaTexto + ". La puse en «Viendo» · Deshacer en «Más»" : "✓ " + ultimaMarcaTexto + " marcado en tu biblioteca · Deshacer en «Más»");
        } else if (r instanceof com.mochi.guide.data.Biblioteca.AlTerminar.Preguntar) {
            com.mochi.guide.data.Biblioteca.AlTerminar.Preguntar q = (com.mochi.guide.data.Biblioteca.AlTerminar.Preguntar) r;
            porMarcar = q; porMarcarHasta = System.currentTimeMillis() + 10 * 60000;
            toast(q.getTitulo() + ": ibas en el " + q.getIbas() + " y viste el " + q.getEpisodio() + ". Si viste los del medio, márcalo en «Más»");
        }
    }

    // Te saltaste capítulos: se marca solo si lo pides en «Más».
    private com.mochi.guide.data.Biblioteca.AlTerminar.Preguntar porMarcar; private long porMarcarHasta;
    private void marcarPendiente() {
        final com.mochi.guide.data.Biblioteca.AlTerminar.Preguntar q = porMarcar; porMarcar = null;
        if (q == null) return;
        biblioteca().marcarLuego(q.getProductionId(), q.getEpisodio(), m -> h.post(() -> {
            if (isDestroyed()) return;
            if (m == null) { toast("No pude marcarlo. Hazlo desde su ficha"); return; }
            ultimaMarca = m; ultimaMarcaHasta = System.currentTimeMillis() + 10 * 60000; ultimaMarcaTexto = q.getTitulo() + ": ep. " + q.getEpisodio();
            toast("✓ " + ultimaMarcaTexto + " marcado en tu biblioteca · Deshacer en «Más»");
        }));
    }

    void deshacerMarca() {
        final com.mochi.guide.data.Biblioteca.Marca m = ultimaMarca; final String txt = ultimaMarcaTexto;
        ultimaMarca = null;
        if (m == null) return;
        biblioteca().deshacerLuego(m, ok -> h.post(() -> toast(ok ? "Listo: " + txt + " ya no está marcado" : "No pude deshacerlo: cambió después. Corrígelo en su ficha")));
    }

    // ---- Capítulos vistos en cada sitio, por serie (no se borran al limpiar el historial). Su dueño es la Biblioteca:
    // desde Mochi Play viven en su base, junto a tu seguimiento. Los de la 5.x los pasa VistosViejos una vez.
    com.mochi.guide.data.Biblioteca biblioteca() { return com.mochi.guide.data.AppGraph.Companion.get(this).getBiblioteca(); }
    private com.mochi.guide.data.AlDia alDia() { return com.mochi.guide.data.AppGraph.Companion.get(this).getAlDia(); }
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
        for (final int m : new int[] { 15, 30, 45, 60, 90 }) it.add(new Item(m + " min", false, () -> { closePanel(); ponerDormir(m); }).de(3));
        if (!live) it.add(new Item("Al terminar", dormirAlFinal, () -> { closePanel(); ponerDormir(-1); }).de(3));
        if (dormirAlFinal || dormirA > 0) it.add(new Item("Apagar el temporizador", false, () -> { closePanel(); ponerDormir(0); }).con(null, textoDormir()));
        showPanel("Dormir: se pausa solo", it);
    }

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
            player.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener() {
                @Override public void onAudioTrackInitialized(EventTime t, androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig a) {
                    sonidoDirecto = !androidx.media3.common.util.Util.isEncodingLinearPcm(a.encoding);
                    emparejar();
                }
            });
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
        Descargas.sonando = enlaceVideo();
        if (Descargas.esLocal(enlaceVideo())) { final String d = enlaceVideo(); new Thread(() -> Descargas.abierto(getApplicationContext(), d), "descarga-abierta").start(); }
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
            parejo.soltar(); sonidoDirecto = false;
            player.release();
            player = null;
        }
        if (url != null) {
            boolean borrar = clear && !conservarCache && !prefs.getBoolean("keep", false);
            if (borrar) Media.clear();
            LimpiezaVideos.cerro(this, borrar);   // salir con Inicio o apagar la tele: se borra después, si no vuelves
        }
        if (url != null && enlaceVideo().equals(Descargas.sonando)) Descargas.sonando = null;   // solo lo suyo: puede haber otra pantalla del reproductor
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
            Historial.guardar(prefs, key, neu);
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
            else { String t = guia.alTerminar(); if (t == null || movil) toast(t == null ? "Fin del video" : t.replace('\n', ' ')); else airiCharla(Airi.JUMP, t, 9000); h.postDelayed(() -> { if (player != null && player.getPlaybackState() == Player.STATE_ENDED) { stopPlayback(); irse(); } }, 2500); }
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

    /** Volumen estable, según el ajuste y el audio que suena ahora. */
    void emparejar() { parejo.aplicar(this, player == null || sonidoDirecto ? 0 : player.getAudioSessionId()); }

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
        String m = Preferencias.paginas(this);
        if (!"auto".equals(m)) return "si".equals(m);
        try { return !((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).isActiveNetworkMetered(); }
        catch (Exception e) { return true; }
    }

    // ---- datos sobre el video: se encienden en Más › Información
    private TextView fpsView;
    private long fpsAntes, fpsHora;
    private androidx.media3.exoplayer.DecoderCounters fpsDe;
    final Runnable fpsTick = new Runnable() { @Override public void run() {
        h.removeCallbacks(this);
        if (isFinishing() || isDestroyed()) return;
        boolean on = prefs.getBoolean("monitor", false);
        androidx.media3.exoplayer.DecoderCounters c = on && player != null && url != null ? player.getVideoDecoderCounters() : null;
        Format v = c == null ? null : player.getVideoFormat();
        if (v == null || movil && Movil.enVentana(PlayerActivity.this)) { if (fpsView != null) fpsView.setVisibility(View.GONE); fpsDe = null; }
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
        Ui.init(c);
        TextView t = Ui.label(c, "", Ui.LABEL, Ui.ON_SURFACE);
        t.setFontFeatureSettings("tnum");
        t.setBackground(Ui.box(Ui.SOBRE_IMAGEN, Ui.R_M));
        t.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        t.setFocusable(false);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP | android.view.Gravity.START);
        lp.setMargins(Ui.dp(PlayerActivity.esMovil(c) ? 16 : 36), Ui.dp(92), 0, 0);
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
        stopPlayback(false); limpiar();
        otraPantalla = true;
        startActivity(new Intent(this, WebVideoActivity.class).putExtra("url", u0).putExtra("title", t0).putExtra("pagina", pagina).putExtra("extraer", extraerOn()));
    }

    /** Abre una página en el navegador de Mochi. sinNativo: no volver a probar el reproductor nativo (ya falló con Cloudflare). */
    void abrirPagina(String pag, String t0, boolean sinNativo) {
        stopPlayback(false); limpiar();
        verPagina(pag, t0, sinNativo);
    }

    private void verPagina(String pag, String t0, boolean sinNativo) {
        JSONObject r = recent(pag);
        aWeb(pag, t0, new Intent(this, WebVideoActivity.class).putExtra("no_history", webPrivado).putExtra("url", pag).putExtra("title", t0).putExtra("pos", r == null ? 0 : r.optLong("p"))
                .putExtra("pagina", true).putExtra("sin_nativo", sinNativo).putExtra("extraer", extraerOn()));
    }

    private String webUrl, webTitulo;
    private boolean webPrivado;   // pedido sin dejar rastro: tampoco si termina en el navegador
    private void aWeb(String u, String t, Intent i) {
        webUrl = webPrivado ? null : u; webPrivado = false; webTitulo = t;
        if (dormirA > 0) i.putExtra("dormir_ms", Math.max(1000, dormirA - System.currentTimeMillis()));
        otraPantalla = true;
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
            Historial.guardar(prefs, "recents", neu);
            FuenteWeb fw = FuenteWeb.de(webUrl);
            if (fin && fw != null) {
                marcarVisto(FuenteWeb.serieDe(webUrl), fw.capituloDelEnlace(webUrl), true);
                alDia().terminadoLuego(FuenteWeb.serieDe(webUrl), 0, fw.capituloDelEnlace(webUrl), null);   // en el navegador también cuenta
            }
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
            if (x.responseCode == 403 || x.responseCode == 410) return "Este enlace ya no deja ver el video: puede haber vencido (" + x.responseCode + ")";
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
            String u = url, t = title; long p = resumePos; Map<String, String> hd = new LinkedHashMap<>(headers);
            arteProximo = arte; nextPrivate = privateNow; nextExternal = external;
            fromQueue = qi >= 0 && qi < queue.size() && u.equals(queue.get(qi).optString("u"));
            paginaProxima = paginaOrigen;
            open(u, t, hd, mode, p, null);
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
            if (player == null) return;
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
            if (datosVista != null) pintarDatos();
            if (pf != null && pf.complete && !dlCheered) { dlCheered = true; if (pf.fullActive) airiCharla(Airi.JUMP, "¡Ya lo tengo guardado entero!\nAhora no se corta aunque falle el internet.", 4000); }
            if (!airiBusy && airi.getVisibility() == View.VISIBLE && System.currentTimeMillis() > airiHold && overlay.getVisibility() != View.VISIBLE) updateAiri();
        }
    };

    void feedPrefetch(int st, long pos) {
        boolean vod = !live && !Descargas.esLocal(enlaceVideo()) && (kind == PROG || kind == HLS) && player.getDuration() != C.TIME_UNSET && player.getDuration() > 0;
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
        String icono, valor;   // ícono a la izquierda y cómo está ahora, a la derecha
        int columnas = 1;      // opciones cortas seguidas: de a varias por fila, para que el panel ocupe poco
        Item(String l, boolean on, Runnable r) { label = l; this.on = on; run = r; }
        Item con(String icono, String valor) { this.icono = icono; this.valor = valor; return this; }
        Item de(int columnas) { this.columnas = columnas; return this; }
    }

    /** Las calidades que trae el video, de mayor a menor: { grupo, índice, formato }. */
    private List<Object[]> calidades() {
        final List<Object[]> rows = new ArrayList<>();
        if (player == null) return rows;
        for (final Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_VIDEO) continue;
            for (int i = 0; i < g.length; i++) if (g.isTrackSupported(i)) rows.add(new Object[] { g, i, g.getTrackFormat(i) });
        }
        rows.sort((a, b) -> ((Format) b[2]).height * 10000 + ((Format) b[2]).bitrate / 1000 - ((Format) a[2]).height * 10000 - ((Format) a[2]).bitrate / 1000);
        return rows;
    }
    private boolean calidadFija() {
        for (Tracks.Group g : player.getCurrentTracks().getGroups())
            if (g.getType() == C.TRACK_TYPE_VIDEO && player.getTrackSelectionParameters().overrides.containsKey(g.getMediaTrackGroup())) return true;
        return false;
    }

    /** ¿Cuántos audios se pueden elegir? Los de la página (subtitulado, doblado) o las pistas del archivo. */
    private int audios() {
        if (webVideo != null && webVideo.audios.size() > 1) return webVideo.audios.size();
        int n = 0;
        if (player != null) for (Tracks.Group g : player.getCurrentTracks().getGroups())
            if (g.getType() == C.TRACK_TYPE_AUDIO) for (int i = 0; i < g.length; i++) if (g.isTrackSupported(i)) n++;
        return n;
    }
    /** ¿Trae subtítulos aparte? En los sitios de anime van en la imagen, y HLS agrega una pista «608» vacía aunque nadie la declare. */
    private boolean conSubtitulos() {
        if (player != null) for (Tracks.Group g : player.getCurrentTracks().getGroups())
            if (g.getType() == C.TRACK_TYPE_TEXT) for (int i = 0; i < g.length; i++) if (esSubtitulo(g.getTrackFormat(i))) return true;
        return false;
    }
    private boolean esSubtitulo(Format f) { return webVideo == null || f.language != null || f.label != null || !(MimeTypes.APPLICATION_CEA608.equals(f.sampleMimeType) || MimeTypes.APPLICATION_CEA708.equals(f.sampleMimeType)); }

    /** El botón de audio: null si no hay nada que elegir (entonces no se muestra). */
    String nombreAudio() {
        if (audios() < 2) return conSubtitulos() ? "Subtítulos" : null;
        if (webVideo != null && webVideo.audios.size() > 1) return "DUB".equals(webAudio) ? "Doblado" : "Subtitulado";
        return "Audio";
    }

    void menuQuality() {
        List<Item> it = new ArrayList<>();
        final List<Object[]> rows = calidades();
        final boolean isAuto = !calidadFija();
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
        showPanel("Calidad", it);
    }

    void iconoAudio(TextView t) {
        for (android.graphics.drawable.Drawable d : t.getCompoundDrawables()) if (d instanceof Ui.Icon) ((Ui.Icon) d).setName(audios() > 1 ? Ui.Icon.VOLUME : Ui.Icon.SUBS);
    }

    /** Audio y subtítulos en un solo panel: solo lo que este video deja elegir. */
    void menuLang() {
        List<Item> it = new ArrayList<>();
        boolean audio = audios() > 1, texto = conSubtitulos();
        if (audio && texto) it.add(new Item("Audio", false, null));
        if (webVideo != null && webVideo.audios.size() > 1) for (final String k : webVideo.audios.keySet())
            it.add(new Item("DUB".equals(k) ? "Doblado" : "SUB".equals(k) ? "Subtitulado" : fuente.nombreAudio(k), k.equals(webAudio), () -> { closePanel(); cambiarAudioWeb(k, true); }).de(2));
        else if (audio) addTracks(it, C.TRACK_TYPE_AUDIO);
        if (audio && texto) it.add(new Item("Subtítulos", false, null));
        if (texto) { addTracks(it, C.TRACK_TYPE_TEXT); it.add(new Item(GustosVideo.ESTILO, false, this::menuEstilo).con(Ui.Icon.SUBS, GustosVideo.TAMANOS[GustosVideo.tamano(this)].toLowerCase(Locale.ROOT))); }
        if (it.isEmpty()) { closePanel(); return; }   // cambió el video con el panel abierto
        showPanel(audio && texto ? "Audio y subtítulos" : audio ? "Audio" : "Subtítulos", it);
    }

    /** Tamaño, fondo y altura de los subtítulos: se ve al momento en el video que suena. */
    void menuEstilo() {
        List<Item> it = new ArrayList<>();
        final int t = GustosVideo.tamano(this), f = GustosVideo.fondo(this), a = GustosVideo.altura(this);
        it.add(new Item("Tamaño", false, null));
        for (int i = 0; i < GustosVideo.TAMANOS.length; i++) { final int n = i; it.add(new Item(GustosVideo.TAMANOS[i], i == t, () -> ponerEstilo(n, f, a)).de(3)); }
        it.add(new Item("Fondo", false, null));
        for (int i = 0; i < GustosVideo.FONDOS.length; i++) { final int n = i; it.add(new Item(GustosVideo.FONDOS[i], i == f, () -> ponerEstilo(t, n, a)).de(2)); }
        it.add(new Item("Altura", false, null));
        for (int i = 0; i < GustosVideo.ALTURAS.length; i++) { final int n = i; it.add(new Item(GustosVideo.ALTURAS[i], i == a, () -> ponerEstilo(t, f, n)).de(2)); }
        showPanel(GustosVideo.ESTILO, it);
    }
    private void ponerEstilo(int t, int f, int a) { GustosVideo.ponerSubtitulos(this, t, f, a); GustosVideo.vestir(this, subs); menuEstilo(); }

    void addTracks(List<Item> it, final int type) {
        final boolean text = type == C.TRACK_TYPE_TEXT;
        boolean anySel = false;
        int at = it.size(), num = 0;
        for (final Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != type) continue;
            for (int i = 0; i < g.length; i++) {
                if (text ? !esSubtitulo(g.getTrackFormat(i)) : !g.isTrackSupported(i)) continue;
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
            it.add(new Item(s == 1f ? "Normal" : (s + "×").replace(".0×", "×"), Math.abs(cur - s) < 0.01f, () -> {
                player.setPlaybackParameters(new PlaybackParameters(s)); recordarVelocidad(s); refreshButtons(); closePanel();
            }).de(3));
        showPanel("Velocidad", it);
    }

    void menuFit() {
        List<Item> it = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            final int m = i;
            it.add(new Item(FIT_NAMES[i], fit == i, () -> { fijarImagen(m); closePanel(); }).de(3));
        }
        showPanel("Imagen", it);
    }

    void menuCache() {
        List<Item> it = new ArrayList<>();
        final boolean vod = pf != null || (!live && player != null && (kind == PROG || kind == HLS));
        final boolean full = prefs.getBoolean("full", true), keep = prefs.getBoolean("keep", false);
        if (vod) {
            String st = pf == null ? "" : pf.complete ? "lista" : pf.percent >= 0 ? pf.percent + " %" : "";
            it.add(new Item("Cargar el video entero", full, () -> {
                prefs.edit().putBoolean("full", !full).apply();
                if (pf != null) pf.wantFull = !full;
                if (full && qualityLocked && !userQuality) {
                    qualityLocked = false;
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build());
                }
                menuCache();
            }).con(null, st));
        }
        it.add(new Item("Conservar lo cargado al salir", keep, () -> { prefs.edit().putBoolean("keep", !keep).apply(); menuCache(); }));
        long cap = Media.evictor.cap;
        int ci = 0;
        for (int i = 0; i < CAPS.length; i++) if (CAPS[i] == cap) ci = i;
        final int next = (ci + 1) % CAPS.length;
        it.add(new Item("Espacio máximo", false, () -> {
            Media.evictor.cap = CAPS[next]; prefs.edit().putLong("cap", CAPS[next]).apply(); menuCache();
        }).con(null, size(cap)));
        // 6.0: «Borrar caché ahora» se va de aquí: se borra en un solo lugar, Ajustes › Respaldo › Liberar espacio
        it.add(new Item("Usado: " + size(Media.used()) + " de " + size(Media.evictor.max()) + " · Libre: " + size(Media.free()), false, null));
        showPanel("Carga de este video", it);
    }

    // ---- Más › Información: todo en un panel, al día cada segundo
    private LinearLayout datosVista;
    private boolean datosEnVideo() { return prefs.getBoolean("monitor", false); }

    void menuInfo() {
        if (player == null) return;
        List<Item> it = new ArrayList<>();
        final boolean on = Preferencias.monitor(this);   // lo guardado de verdad, no lo que se tocó antes
        it.add(new Item("Ver datos sobre el video", on, () -> {
            if (!Preferencias.ponerMonitor(this, !on)) toast("No pude guardarlo");
            h.post(fpsTick);
            menuInfo();
        }));
        showPanel("Información", it);
        datosVista = new LinearLayout(this); datosVista.setOrientation(LinearLayout.VERTICAL); datosVista.setPadding(dp(12), dp(8), dp(12), dp(4));
        panelList.addView(datosVista, new LinearLayout.LayoutParams(-1, -2));
        pintarDatos();
    }

    private void pintarDatos() {
        if (player == null || panel.getVisibility() != View.VISIBLE) return;
        List<String[]> d = datos();
        for (int i = 0; i < d.size(); i++) {
            LinearLayout f = (LinearLayout) datosVista.getChildAt(i);
            if (f == null) {
                f = new LinearLayout(this); f.setPadding(0, dp(4), 0, dp(4));
                f.addView(label("", Ui.LABEL, SUB), new LinearLayout.LayoutParams(dp(108), -2));
                TextView v = label("", Ui.LABEL, TEXT); v.setTypeface(monoB); v.setFontFeatureSettings("tnum");
                f.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
                datosVista.addView(f, new LinearLayout.LayoutParams(-1, -2));
            }
            ((TextView) f.getChildAt(0)).setText(d.get(i)[0]); ((TextView) f.getChildAt(1)).setText(d.get(i)[1]);
        }
        while (datosVista.getChildCount() > d.size()) datosVista.removeViewAt(datosVista.getChildCount() - 1);
    }

    /** Los datos técnicos: { nombre, valor }. */
    private List<String[]> datos() {
        List<String[]> l = new ArrayList<>();
        Format v = player.getVideoFormat(), a = player.getAudioFormat();
        String[] kinds = { url != null && url.toLowerCase().startsWith("ftp") ? "Archivo FTP" : "Archivo", "HLS", "DASH", "RTSP" + (rtspTcp ? " (TCP)" : ""), "Lista" };
        if (v != null) {
            l.add(new String[] { "Imagen", v.width + "×" + v.height + (v.frameRate > 0 ? String.format(Locale.US, " · %.0f cuadros/s", v.frameRate) : "") });
            l.add(new String[] { "Video", codec(v) + (v.bitrate > 0 ? String.format(Locale.US, " · %.1f Mbps", v.bitrate / 1e6) : "") });
        }
        if (a != null) l.add(new String[] { "Audio", codec(a) + (a.channelCount == 2 ? " · estéreo" : a.channelCount >= 6 ? " · 5.1" : a.channelCount == 1 ? " · mono" : "") + (a.bitrate > 0 ? " · " + a.bitrate / 1000 + " kbps" : "") });
        l.add(new String[] { "Origen", (kind >= 0 && kind < kinds.length ? kinds[kind] : "Video") + (live ? " · en vivo" : "") });
        androidx.media3.exoplayer.DecoderCounters c = player.getVideoDecoderCounters();
        if (c != null) {
            c.ensureUpdated();
            long total = (long) c.renderedOutputBufferCount + c.droppedBufferCount;
            l.add(new String[] { "Fluidez", c.droppedBufferCount == 0 ? "sin cuadros perdidos" : String.format(Locale.US, "%d cuadros perdidos (%.1f%%)", c.droppedBufferCount, total == 0 ? 0 : c.droppedBufferCount * 100.0 / total) });
        }
        l.add(new String[] { "Cortes", cortes.texto().replace("Cortes: ", "") + (attempts > 0 ? " · " + attempts + (attempts == 1 ? " reconexión" : " reconexiones") : "") });
        l.add(new String[] { "Por delante", player.getTotalBufferedDuration() / 1000 + " s" });
        long off = live ? player.getCurrentLiveOffset() : C.TIME_UNSET;
        if (off != C.TIME_UNSET) l.add(new String[] { "Retraso", off / 1000 + " s" });
        if (pf != null) l.add(new String[] { "Descarga", (pf.complete ? "lista" : pf.percent >= 0 ? pf.percent + " %" : "esperando") + (pf.error != null ? " (reintentando)" : "") });
        l.add(new String[] { "Espacio", size(Media.used()) + " de " + size(Media.evictor.max()) });
        return l;
    }

    static String codec(Format f) {
        String m = f.codecs != null ? f.codecs : f.sampleMimeType;
        if (m == null) return "?";
        m = m.replace("video/", "").replace("audio/", "");
        if (m.startsWith("avc")) return "H.264";
        if (m.startsWith("hvc") || m.startsWith("hev")) return "H.265";
        if (m.startsWith("mp4a")) return "AAC";
        if (m.startsWith("av01")) return "AV1";
        if (m.startsWith("vp09") || m.equals("x-vnd.on2.vp9")) return "VP9";
        if (m.startsWith("opus")) return "Opus";
        if (m.startsWith("ac-3")) return "Dolby Digital";
        if (m.startsWith("ec-3") || m.startsWith("eac3")) return "Dolby Digital+";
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
            // 4.2: si no es una lista de canales (por ejemplo, un HLS que falló o una página web), no se guarda como lista
            count = Canales.bajar(this, u, hd);
        } catch (Canales.NoEsLista e) { err = "Ese enlace no trae canales ni un video que se pueda ver";
        } catch (Exception e) { err = Canales.motivo(e); }
        final String ferr = err; final int n = count;
        h.post(() -> {
            if (s != session) return;
            if (ferr != null) {   // 4.3: no era una lista: era el video con un tropiezo. Reintentar sin borrar la cola
                if (player != null) { recover("El video no respondió bien"); return; }
                stopPlayback(false); noSePudo(ferr); return;
            }
            stopPlayback(false);
            queue.clear(); saveQueue();
            listUrl = null;
            // 6.0: la lista recién guardada se abre en Mochi Play, no en el navegador viejo
            android.widget.Toast.makeText(getApplicationContext(), "Lista guardada: " + n + " canales", android.widget.Toast.LENGTH_LONG).show();
            volverAInicio = false;
            Motor.abrirCanales(this, PuenteProvider.id("l", u));
            finish();
        });
    }

    // ---------------------------------------------------------------- datos de canales: listas, señal, favoritos y grupos propios

    static final String FAV = Canales.FAV;
    final Map<String, List<Iptv.Ch>> listCache = new HashMap<>();
    final Map<String, Long> listStamp = new HashMap<>();
    final Map<String, Map<String, Iptv.Ch>> listIndex = new HashMap<>();

    List<String> listUrls() {
        return PuenteProvider.listas(this);
    }

    void putList(String u, Canales.Leida l) { listCache.put(u, l.canales); listStamp.put(u, l.sello); listIndex.put(u, l.porUrl); }

    /** La lista leída del disco; queda en memoria mientras el archivo no cambie. */
    List<Iptv.Ch> cachedList(String u) {
        long st = Iptv.file(this, u).lastModified();
        Long had = listStamp.get(u);
        if (had == null || had != st) putList(u, Canales.leer(this, u));
        return listCache.get(u);
    }

    /** Lee (fuera del hilo principal) las listas que falten y después sigue. */
    void ensureLists(final Runnable then) {
        final List<String> need = new ArrayList<>();
        for (String u : listUrls()) { Long had = listStamp.get(u); if (had == null || had != Iptv.file(this, u).lastModified()) need.add(u); }
        if (need.isEmpty()) { then.run(); return; }
        new Thread(() -> {
            final List<Canales.Leida> got = new ArrayList<>();
            for (String u : need) got.add(Canales.leer(this, u));
            h.post(() -> { for (int i = 0; i < need.size(); i++) putList(need.get(i), got.get(i)); then.run(); });
        }, "iptv-lists").start();
    }

    Checker.Result chkOf(String u) { return Canales.senal(this, u); }

    boolean dead(Iptv.Ch c) { return c.list != null && chkOf(c.list).dead(c.url); }

    // Colecciones: "★" (favoritos) y los grupos que arma el usuario. prefs "cols" = {nombre: [{l: lista, u: canal}]}

    JSONObject cols() { return Canales.colecciones(prefs); }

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

    /** Nombre limpio para mostrar: sin estrellitas ni el «| CL» del final. */
    static String cleanName(String n) { return Canales.limpio(n); }

    /** Abre un canal desde la portada; CH+ / CH− recorren su mismo conjunto (favoritos, recientes, su lista…). */
    void playSet(List<Iptv.Ch> set, Iptv.Ch c) {
        List<Iptv.Ch> sel = new ArrayList<>();
        int ix = -1;
        for (Iptv.Ch x : set) { if (x == c) ix = sel.size(); if (x == c || !dead(x)) sel.add(x); }
        if (ix < 0) { sel.add(0, c); ix = 0; }
        chPlaying = sel; chIdx = ix;
        tune();
    }

    void zap(int d) {
        if (chPlaying == null || chPlaying.isEmpty()) return;
        chIdx = ((chIdx + d) % chPlaying.size() + chPlaying.size()) % chPlaying.size();
        tune();
    }

    void tune() {
        Iptv.Ch c = chPlaying.get(chIdx);
        viaIptv = true;
        if (c.list != null) listUrl = c.list;
        markSeen(c.url);
        Map<String, String> hd = new LinkedHashMap<>();
        if (c.headers != null) hd.putAll(c.headers);
        open(c.url, cleanName(c.name), hd, "auto", 0, null);
        toast((chIdx + 1) + " · " + cleanName(c.name));
    }

    // ---------------------------------------------------------------- canales vistos

    void markSeen(String u) {
        Canales.visto(prefs, u);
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
        return Historial.miniatura(this, u);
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
        else irse();
    }

    void menuQueue() {
        List<Item> it = new ArrayList<>();
        it.add(new Item("Añadir enlace", false, this::openAdd).con(Ui.Icon.ENLACE, null));
        it.add(new Item("Mantén OK sobre uno para ver sus opciones", false, null));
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
            final GradientDrawable rbg = box(i == qi && url != null ? Ui.ELEGIDO : CARD, Ui.R_L);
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
            final TextView t1 = label(entryTitle(i), Ui.BODY, TEXT);
            t1.setTypeface(monoB); t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            long d = e.optLong("d", 0);
            int th = e.optInt("th", 0);
            final TextView t2 = label((d > 0 ? time(d) + " · " : "") + (now ? "viendo ahora" : th == 0 && !tf.exists() ? "preparando miniatura…" : niceName(e.optString("u"))), Ui.CAPTION, SUB);
            t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(t1); col.addView(t2);
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            expressive(r, rbg, now ? Ui.ELEGIDO : CARD, Ui.R_L, Ui.R_L, Ui.SCALE_ROW, new TextView[] { t1, t2 }, new int[] { TEXT, SUB });
            r.setOnClickListener(v -> { bump(); if (ix == qi && url != null) closePanel(); else playIndex(ix); });
            r.setOnLongClickListener(v -> {
                bump();
                List<Item> op = new ArrayList<>();
                if (now) { toast("Ese es el que estás viendo"); return true; }
                op.add(new Item("Ver", false, () -> playIndex(ix)).con(Ui.Icon.PLAY, null));
                op.add(new Item("Quitar de la lista", false, () -> removeIndex(ix)).con(Ui.Icon.CLOSE, null));
                sheet(entryTitle(ix), op);
                return true;
            });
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
        // filas de botones (no en el video sin menú, donde ←/→ adelantan)
        if (overlay.getVisibility() == View.VISIBLE && rowKey(e)) return true;
        if (addBox.getVisibility() == View.VISIBLE) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) closeAdd(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (player == null && url != null) {   // abriendo, o no se pudo abrir
            int c = e.getKeyCode();
            if (c == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) atrasVideo(); return true; }
            if (failed && (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_NUMPAD_ENTER || c == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || c == KeyEvent.KEYCODE_MEDIA_PLAY)) {
                if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) retryNow();
                return true;
            }
        }
        if (player == null) return super.dispatchKeyEvent(e);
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
            case KeyEvent.KEYCODE_INFO: if (down && e.getRepeatCount() == 0) { if (datosVista != null) closePanel(); else menuInfo(); } return true;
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
        // desde la barra se baja al botón que usaste, o al primero (Android elegía el del medio)
        if (bar.isFocused() && k == KeyEvent.KEYCODE_DPAD_DOWN) { if (down) (lastBtn != null && lastBtn.isShown() ? lastBtn : bFirst).requestFocus(); return true; }
        if (bar.isFocused() && ok) { if (down && e.getRepeatCount() == 0) togglePlay(); return true; }
        return super.dispatchKeyEvent(e);
    }

    /** Sale del video: abierto desde Mochi Play, vuelve ahí; desde otra app, se cierra. */
    void atrasVideo() {
        dormirAlFinal = false;   // «al terminar» era para este video
        grabShot();
        stopPlayback();
        irse();
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (movil && url != null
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
        if (en) { savePosition(); hideOverlay(); h.post(fpsTick); }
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
        arteProximo = imagen; nextPrivate = privateNow;
        conservarCache = proximo != null && p.equals(proximo.pagina);
        open(p, null, new LinkedHashMap<>(), "auto", 0, null);
    }

    /** Celular: cambiar de canal sin salir del video. */
    void panelCanales() {
        if (chPlaying == null) return;
        ensureLists(() -> { if (chPlaying != null) panelCanalesListo(); });   // los favoritos pueden ser de otra lista, todavía sin leer
    }
    /** La lista del canal que suena, en Mochi Play (deja el video). */
    private void listaCompleta() {
        closePanel();
        String l = playingCh != null && playingCh.list != null ? playingCh.list : listUrl;
        if (l == null) { atrasVideo(); return; }
        if (playingCh != null) Canales.dejarSonando(playingCh.url);
        stopPlayback();
        volverAInicio = false;
        Motor.abrirCanales(this, PuenteProvider.id("l", l));
        finish();
    }
    private void panelCanalesListo() {
        List<Item> it = new ArrayList<>();
        it.add(new Item("Ver la lista completa", false, this::listaCompleta));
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

    /** Lo que se usa menos, cada cosa con cómo está. Lo que este video no permite no aparece. */
    void menuMas() {
        List<Item> it = new ArrayList<>();
        if (ultimaMarca != null && System.currentTimeMillis() < ultimaMarcaHasta) it.add(new Item("Deshacer: " + ultimaMarcaTexto, false, () -> { closePanel(); deshacerMarca(); }).con(Ui.Icon.BACK, null));
        if (porMarcar != null && System.currentTimeMillis() < porMarcarHasta) it.add(new Item("Marcar hasta el " + porMarcar.getEpisodio() + " en tu biblioteca", false, () -> { closePanel(); marcarPendiente(); }).con(Ui.Icon.CHECK, null));
        if (calidades().size() > 1) {
            Format v = player.getVideoFormat();
            it.add(new Item("Calidad", false, this::menuQuality).con(Ui.Icon.CALIDAD, !calidadFija() ? "automática" : v == null ? "" : v.height + "p"));
        }
        if (GustosVideo.admiteVolumen() && !sonidoDirecto) { final boolean v = GustosVideo.volumen(this);
            it.add(new Item(GustosVideo.VOLUMEN, v, () -> { GustosVideo.ponerVolumen(this, !v); emparejar(); menuMas(); }).con(Ui.Icon.VOLUME, v ? "sí" : "no")); }
        it.add(new Item("Dormir", false, this::menuDormir).con(Ui.Icon.LUNA, textoDormir()));
        if (webVideo != null) it.add(new Item("Opening y ending", false, this::menuSaltar).con(Ui.Icon.NEXT, "auto".equals(modoSaltar()) ? "saltar solo" : "no".equals(modoSaltar()) ? "no ofrecer" : "con botón"));
        if (!live && !Descargas.esLocal(enlaceVideo())) it.add(new Item("Carga de este video", false, this::menuCache).con(Ui.Icon.BAJAR, pf == null ? "" : pf.complete ? "lista" : pf.percent >= 0 ? pf.percent + " %" : ""));
        it.add(new Item("Lista de enlaces", false, this::menuQueue).con(Ui.Icon.ENLACE, queue.isEmpty() ? "" : String.valueOf(queue.size())));
        if (!movil) it.add(new Item("Buscar en Explorar", false, () -> { closePanel(); Motor.abrirExplorar(this); }).con(Ui.Icon.BUSCAR, null));
        if (webVideo != null) it.add(new Item("Abrir en el navegador", false, this::alNavegador).con(Ui.Icon.WEB, null));
        it.add(new Item("Información", false, this::menuInfo).con(Ui.Icon.INFO, datosEnVideo() ? "a la vista" : ""));
        // 6.0: cuánto habla Airi y su look se eligen en un solo lugar: Ajustes › Airi
        showPanel("Más", it);
    }

    /** Mientras más tiempo se mantiene la tecla, más grande el salto. */
    static long step(KeyEvent e) {
        int r = e.getRepeatCount();
        return r < 5 ? 10000 : r < 15 ? 30000 : r < 40 ? 60000 : 180000;
    }

    // ---------------------------------------------------------------- interfaz

    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    GradientDrawable box(int color, float radius) { return Ui.box(color, radius); }

    /** Superficie de paneles y ventanas (Ui.panel). */
    GradientDrawable surface(float radius) { return Ui.panel(radius); }

    /** Foco expresivo del sistema de diseño (Ui.focus): rebote, vidrio claro con aro y forma que se cierra. */
    void expressive(final View v, final GradientDrawable bg, final int normal, final float r1, final float r2, final float scale,
                    final TextView[] texts, final int[] colors) {
        Ui.focus(v, bg, normal, r1, r2, scale, texts, colors);
    }

    /** Los textos hablan del control remoto y de la tele; en el celular, del dedo y del celular. */
    String dedo(String s) {
        if (!movil || s == null) return s;
        return s.replace("OK: funciones y compra", "toca para ver funciones")
                .replace("mantén OK", "mantén apretado").replace("Mantén OK", "Mantén apretado").replace("pulsa Enter", "toca buscar").replace("Pulsa Enter", "Toca buscar")
                .replace("Libre en la tele", "Libre en el celular").replace("de la tele", "del celular").replace("esta tele", "este celular").replace("La tele", "El celular");
    }
    TextView label(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(dedo(s)); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color); t.setTypeface(mono);
        t.setLetterSpacing(-0.01f);
        return t;
    }

    /** Botón píldora: gris liso y, al enfocarlo, más claro y con aro. */
    TextView button(String s, final Runnable r) { return button(null, s, r, false); }

    TextView button(String icon, String s, final Runnable r) { return button(icon, s, r, false); }

    /**
     * Botón grande para la cruceta. icon: ícono vectorial a la izquierda (Ui.Icon) o null; filled: acción principal
     * (blanco, uno por ventana) o secundaria (gris liso).
     */
    TextView button(String icon, String s, final Runnable r, boolean filled) {
        int fg = filled ? Ui.ON_PRIMARY : Ui.ON_SECONDARY_CONTAINER, bgc = filled ? Ui.PRIMARY : Ui.SECONDARY_CONTAINER;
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
        GustosVideo.vestir(this, subs);
        root.addView(subs, new FrameLayout.LayoutParams(-1, -1));
        root.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, i) -> applyFit());

        // Estado: lo cuenta Airi con su globo (ver status())
        panelSombra = new View(this); panelSombra.setVisibility(View.GONE);
        sombraDelPanel(true);
        root.addView(panelSombra, new FrameLayout.LayoutParams(-1, -1));

        // Controles
        FrameLayout ov = new FrameLayout(this);
        ov.setClipChildren(false);   // si no, corta el aro del primer botón en el borde de la fila
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { 0xE6000000, 0x99000000, 0 });
        View sh = new View(this); sh.setBackground(shade);
        ov.addView(sh, new FrameLayout.LayoutParams(-1, dp(240), Gravity.BOTTOM));
        GradientDrawable shadeTop = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { 0xCC000000, 0x80000000, 0 });
        View st = new View(this); st.setBackground(shadeTop);
        ov.addView(st, new FrameLayout.LayoutParams(-1, dp(150), Gravity.TOP));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tt = new LinearLayout(this); tt.setOrientation(LinearLayout.VERTICAL);
        titleView = label("", Ui.TITLE_L, TEXT);
        titleView.setTypeface(monoB); titleView.setIncludeFontPadding(false);
        titleView.setSingleLine(true); titleView.setEllipsize(TextUtils.TruncateAt.END);
        detalleView = label("", Ui.LABEL, Ui.ON_IMAGE); detalleView.setIncludeFontPadding(false); detalleView.setPadding(0, dp(6), 0, 0);
        detalleView.setSingleLine(true); detalleView.setEllipsize(TextUtils.TruncateAt.END);
        tt.addView(titleView); tt.addView(detalleView);
        top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        // solo cuando dice algo que no se ve: en pausa, en vivo o con error
        mState = label("", Ui.LABEL, TEXT); mState.setTypeface(monoB); mState.setIncludeFontPadding(false);
        mState.setPadding(dp(12), dp(8), dp(12), dp(8)); mState.setBackground(box(Ui.SOBRE_IMAGEN, Ui.R_FULL));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2); ml.leftMargin = dp(20);
        top.addView(mState, ml);
        mClock = label("", Ui.TITLE, TEXT); mClock.setTypeface(monoB); mClock.setIncludeFontPadding(false); mClock.setPadding(dp(16), 0, 0, 0); mClock.setFontFeatureSettings("tnum");
        top.addView(mClock);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        tlp.setMargins(dp(Ui.SAFE_H), dp(Ui.SAFE_V), dp(Ui.SAFE_H), 0);
        ov.addView(top, tlp);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setClipChildren(false); bottom.setClipToPadding(false);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        bar = new Bar(this);
        timeView = tiempo(); quedaView = tiempo(); quedaView.setGravity(Gravity.END);
        row.addView(timeView);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, dp(34), 1); rl.setMargins(dp(4), 0, dp(4), 0);
        row.addView(bar, rl);
        row.addView(quedaView);
        bottom.addView(row);

        buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(dp(10), dp(8), dp(10), dp(6));
        buttons.setClipChildren(false); buttons.setClipToPadding(false);   // el aro del foco no se corta
        bFirst = button(Ui.Icon.LIST, "Capítulos", () -> { if (chPlaying != null) panelCanales(); else menuCapitulos(); }); addBtn(bFirst);
        bAudio = button(Ui.Icon.SUBS, "Audio", this::menuLang); addBtn(bAudio);
        bSpeed = button(Ui.Icon.SPEED, "Velocidad", this::menuSpeed); addBtn(bSpeed);
        addBtn(button(Ui.Icon.FIT, "Imagen", this::menuFit));
        addBtn(button(Ui.Icon.MORE, "Más", this::menuMas));   // lo demás: calidad, dormir, opening, descarga, enlaces, buscar e información
        bLive = button(Ui.Icon.LIVE, "Ir al directo", this::goLive); addBtn(bLive);
        // 6.0: sin el segundo «Canales» (siempre oculto): con un canal puesto, el primer botón ya dice «Canales»
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false); hs.setClipChildren(false); hs.setClipToPadding(false);
        hs.addView(buttons);
        // la fila corta lo que sale de sus bordes: con este margen cabe el aro del primer botón, y el botón sigue alineado al título
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2); hl.setMargins(-dp(10), 0, -dp(10), 0);
        bottom.addView(hs, hl);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        blp.setMargins(dp(Ui.SAFE_H), 0, dp(Ui.SAFE_H), dp(Ui.SAFE_V));
        ov.addView(bottom, blp);
        overlay = ov;
        ov.setVisibility(View.GONE);
        if (movil) { tactil = new Tactil(this); tactil.poner(root); overlay = tactil.controles; }
        else root.addView(ov, new FrameLayout.LayoutParams(-1, -1));

        // Panel lateral de opciones
        LinearLayout pn = new LinearLayout(this) {
            @Override public void setVisibility(int v) { super.setVisibility(v); panelSombra.setVisibility(v); if (v != View.VISIBLE) { datosVista = null; taparBarra(false); } }
        };
        pn.setOrientation(LinearLayout.VERTICAL);
        pn.setBackground(surface(Ui.R_XL));
        pn.setPadding(dp(12), dp(16), dp(12), dp(12));
        panelTitle = label("", Ui.TITLE, TEXT);
        panelTitle.setTypeface(monoB); panelTitle.setIncludeFontPadding(false);
        panelTitle.setPadding(dp(12), 0, dp(12), dp(10));
        pn.addView(panelTitle);
        panelCabeza = new LinearLayout(this); panelCabeza.setOrientation(LinearLayout.VERTICAL); panelCabeza.setPadding(0, 0, 0, dp(8)); panelCabeza.setVisibility(View.GONE);
        pn.addView(panelCabeza, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this);
        panelList = new LinearLayout(this);
        Ui.opciones(sv, panelList);
        sv.addView(panelList);
        pn.addView(sv, new LinearLayout.LayoutParams(-1, -2, 1));   // del alto de sus opciones; si no caben, se desliza
        panel = pn;
        pn.setVisibility(View.GONE);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(360), -2, Gravity.END | Gravity.BOTTOM);
        plp.setMargins(0, dp(20), dp(28), dp(20));
        root.addView(pn, plp);

        // Aviso breve
        toast = label("", Ui.BODY, TEXT);
        toast.setTypeface(monoB);
        toast.setBackground(box(SURFACE, Ui.R_L));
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
        });
        airi.setVisibility(View.INVISIBLE);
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
        ab.addView(label("Pega uno o varios enlaces y pulsa Enter.", Ui.LABEL, SUB));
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

        buildDialogs();
        airi.bringToFront();
        toast.bringToFront();
        if (movil) Movil.pantallas(this);
        loadQueue();
        setContentView(root);
        h.post(fpsTick);
    }

    void addBtn(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, 0, dp(8), 0);
        buttons.addView(v, lp);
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
        scrim.setOnClickListener(v -> closeSheet()); scrim.setFocusable(false);   // tocar afuera cierra las opciones
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout ub = new LinearLayout(this);
        ub.setOrientation(LinearLayout.VERTICAL);
        ub.setBackground(surface(Ui.R_XL));
        ub.setPadding(dp(22), dp(18), dp(22), dp(18));
        askTitle = label("", Ui.TITLE_L, TEXT); askTitle.setTypeface(monoB);
        ub.addView(askTitle);
        askSub = label("", Ui.LABEL, SUB);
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
        // con un panel abierto, los controles de atrás siguen sin recibir el foco al cerrar la ventana
        int m = on || !movil && panel.getVisibility() == View.VISIBLE ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS;
        ((ViewGroup) overlay).setDescendantFocusability(m);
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
        scrim.setVisibility(View.VISIBLE);
        scrim.bringToFront();
        if (!was) { scrim.setAlpha(0f); scrim.animate().alpha(1f).setDuration(Ui.MEDIUM).start(); }
        box.bringToFront();
        box.setVisibility(View.VISIBLE);
        box.setAlpha(0f); box.setScaleX(0.92f); box.setScaleY(0.92f);
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Ui.LONG).setInterpolator(Ui.SPRING).start();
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
            final View r = opcion(it);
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

    // ---------- videos: historial, miniaturas y qué serie es

    File shotFile(String u) {
        return Historial.foto(this, u);
    }

    /** Una vez: borra las fotos con ruido que dejaron las versiones anteriores en la tele. */
    void limpiarFotos() {
        if (prefs.getBoolean("fotos54", false)) return;
        final File d = new File(getFilesDir(), "shots");
        new Thread(() -> {
            File[] l = d.listFiles();
            if (l != null) for (File f : l) { Bitmap b = BitmapFactory.decodeFile(f.getPath()); if (b != null && Images.ruido(b)) f.delete(); }
            prefs.edit().putBoolean("fotos54", true).apply();
            h.post(() -> { });
        }, "limpiar-fotos").start();
    }

    Bitmap shot(String u) {
        return Historial.imagen(this, u);
    }

    JSONObject meta(String u) { return Historial.datos(prefs, u); }

    void putMeta(String u, JSONObject m) {
        Historial.ponerDatos(prefs, u, m);
    }

    /** Nombre para mostrar de un video: serie y capítulo si se sabe; si no, su título. */
    String videoName(String u, String fallback) {
        String n = Historial.nombre(prefs, u, fallback);
        return n == null ? niceName(u) : n;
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
            Historial.anotarReconocido(prefs, u, r);
            if (r != null) {
                String name = videoName(u, null);
                Log.i(TAG, "reconocido: " + name);
                if (u.equals(url)) { title = name; ponerTitulo(); airiSay(Airi.JUMP, "¡Lo reconocí!\n" + name, 4500); }
            } else if (asked) airiSay(Airi.FAILED, "No logré reconocerlo…\nSolo me sé los anime.", 4500);
        });
    }

    void saveRecents(String key, List<JSONObject> l) {
        Historial.guardar(prefs, key, l);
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
        for (int j = i + d; j >= 0 && j < row.getChildCount(); j += d) {
            View v = row.getChildAt(j);
            if (v.getVisibility() == View.VISIBLE && v.isFocusable()) { v.requestFocus(); return true; }
            if (v.getVisibility() == View.VISIBLE && v instanceof ViewGroup && v.requestFocus(d < 0 ? View.FOCUS_LEFT : View.FOCUS_RIGHT)) return true;
        }
        return true;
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
        airiHold = System.currentTimeMillis() + ms + 400;
        updateAiri();
    }

    /** Lo que Airi dice por conversar (saludos, resúmenes, «En pausa»): callada o sin Airi, no sale. */
    void airiCharla(int anim, String text, long ms) { if (text != null && guia.conversa()) airiSay(anim, text, ms); }

    /** Airi aparece con el menú o cuando tiene algo que decir; si no, deja ver el video. */
    void updateAiri() {
        if (airi == null) return;
        if (movil) { airi.setVisibility(View.GONE); return; }
        boolean menu = overlay.getVisibility() == View.VISIBLE;
        airi.setBrowse(false);
        airi.moveTo(-1); // en su rincón
        boolean show = airiBusy || menu || System.currentTimeMillis() < airiHold;
        airi.animate().translationY(menu ? -dp(168) : 0).setDuration(260).setInterpolator(EMPHASIZED).start();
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
        subs.animate().translationY(-dp(movil ? 84 : 96)).setDuration(150).start();   // los subtítulos no se cruzan con los botones
        if (focusPlay) bFirst.requestFocus();
        bump();
        updateAiri();
        guia.alAbrirControles();
    }

    /** Muestra los controles un momento sin robar el foco (teclas multimedia). */
    void peek() { if (overlay.getVisibility() != View.VISIBLE) { showOverlay(false); bar.requestFocus(); } else bump(); refreshButtons(); }

    void hideOverlay() { if (movil && url != null) Movil.barras(this, false); overlay.setVisibility(View.GONE); if (subs != null) subs.animate().translationY(0).setDuration(150).start(); panel.setVisibility(View.GONE); updateAiri(); }

    void refreshButtons() {
        if (player == null || bFirst == null) return;
        if (tactil != null) tactil.refrescar();
        boolean playing = player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED;
        mState.setText(failed ? "Error" : !playing ? "En pausa" : live ? "En vivo" : "");
        mState.setTextColor(failed || live && playing ? RED : TEXT);
        mState.setVisibility(mState.length() == 0 ? View.GONE : View.VISIBLE);
        String au = nombreAudio();
        if (au == null && lastBtn == bAudio) lastBtn = null;
        if (au != null) { bAudio.setText(au); iconoAudio(bAudio); }
        bAudio.setVisibility(au == null ? View.GONE : View.VISIBLE);
        bLive.setVisibility(live ? View.VISIBLE : View.GONE);
        bSpeed.setVisibility(live ? View.GONE : View.VISIBLE);
        bFirst.setText(chPlaying != null ? "Canales" : webVideo != null ? "Capítulos" : "Lista");
        bar.setVisibility(player.isCurrentMediaItemSeekable() || !live ? View.VISIBLE : View.INVISIBLE);
        float sp = player.getPlaybackParameters().speed;
        bSpeed.setText(Math.abs(sp - 1f) < 0.01f ? "Velocidad" : ("Velocidad " + sp + "×").replace(".0×", "×"));
    }

    private TextView tiempo() {
        TextView t = label("", Ui.LABEL, TEXT); t.setTypeface(monoB); t.setIncludeFontPadding(false); t.setMinWidth(dp(48)); t.setFontFeatureSettings("tnum");
        return t;
    }

    void refreshProgress() {
        if (player == null) return;
        if (tactil != null) { tactil.avance(); return; }
        mClock.setText(new java.text.SimpleDateFormat("HH:mm", Locale.US).format(new java.util.Date()));
        long dur = player.getDuration(), pos = player.getCurrentPosition(), buf = player.getBufferedPosition();
        if (dur == C.TIME_UNSET || dur <= 0) { bar.set(0, 0, 0, -1); timeView.setText(live ? "En vivo" : time(pos)); quedaView.setText(""); return; }
        float cached = pf != null && pf.percent >= 0 ? pf.percent / 100f : -1;
        bar.set(pos / (float) dur, buf / (float) dur, 1, cached);
        if (live) {
            long off = player.getCurrentLiveOffset();
            timeView.setText(off == C.TIME_UNSET || off < 30000 ? "En vivo" : "−" + time(off)); quedaView.setText("");
        } else {
            timeView.setText(time(pos)); quedaView.setText("−" + time(dur - pos));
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
        datosVista = null;
        panelTitle.setText(t);
        panelCabeza.removeAllViews(); panelCabeza.setVisibility(View.GONE);
        ((ScrollView) panelList.getParent()).setOnScrollChangeListener(null);
        panelList.removeAllViews();
    }

    /** Una opción: ícono, nombre y cómo está. La elegida va en gris claro, con su marca. Sola en su fila o de a varias, centrada. */
    private View opcion(Item it) {
        boolean corta = it.columnas > 1;
        int fondo = it.on ? Ui.ELEGIDO : CARD;
        LinearLayout r = new LinearLayout(this);
        r.setGravity(corta ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        r.setPadding(dp(corta ? 6 : 14), dp(8), dp(corta ? 6 : 14), dp(8));
        r.setMinimumHeight(dp(movil ? Ui.TOQUE : 42));
        TextView n = label(it.label, Ui.BODY, TEXT), v = label(it.valor == null ? "" : it.valor, Ui.LABEL, SUB);
        n.setTypeface(monoB); n.setIncludeFontPadding(false); n.setMaxLines(corta ? 1 : 2); n.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false); v.setSingleLine(true); v.setPadding(dp(10), 0, 0, 0);
        if (it.icono != null) { Ui.lead(n, it.icono, 20); n.setCompoundDrawablePadding(dp(12)); }
        r.addView(n, corta ? new LinearLayout.LayoutParams(-2, -2) : new LinearLayout.LayoutParams(0, -2, 1));
        if (!corta && it.valor != null && !it.valor.isEmpty()) r.addView(v);
        if (!corta && it.on) { LinearLayout.LayoutParams c = new LinearLayout.LayoutParams(dp(20), dp(20)); c.leftMargin = dp(10); r.addView(Ui.icon(this, Ui.Icon.CHECK, TEXT, 20), c); }
        GradientDrawable bg = box(fondo, corta ? Ui.R_FULL : Ui.R_L);
        r.setBackground(bg);
        expressive(r, bg, fondo, corta ? Ui.R_FULL : Ui.R_L, corta ? Ui.R_FULL : Ui.R_L, Ui.SCALE_ROW, new TextView[] { n, v }, new int[] { TEXT, SUB });
        r.setSelected(it.on);
        r.setContentDescription(it.label + (it.valor == null || it.valor.isEmpty() ? "" : ": " + it.valor) + (it.on ? ", elegido" : ""));
        return r;
    }

    void showPanel(String t, List<Item> items) {
        Object keep = null;
        if (panel.getVisibility() == View.VISIBLE && t.contentEquals(panelTitle.getText())) {
            View f = panelList.findFocus();
            if (f != null) keep = f.getTag();
        }
        vaciarPanel(t);
        View first = null, sel = null;
        LinearLayout fila = null;
        int n = 0;
        for (final Item it : items) {
            View r;
            if (it.run == null) {
                TextView x = label(it.label, Ui.LABEL, SUB); x.setIncludeFontPadding(false);
                x.setPadding(dp(12), dp(n == 0 ? 2 : 10), dp(12), dp(6)); r = x;
            } else {
                r = opcion(it);
                r.setOnClickListener(v -> { bump(); it.run.run(); });
                r.setTag(n);
                if (first == null) first = r;
                if (keep != null ? keep.equals(n) : it.on && sel == null) sel = r;
            }
            n++;
            if (it.columnas > 1) {   // opciones cortas: varias por fila
                if (fila == null || fila.getChildCount() == it.columnas) {
                    fila = new LinearLayout(this); fila.setWeightSum(it.columnas); fila.setClipChildren(false);
                    panelList.addView(fila, new LinearLayout.LayoutParams(-1, -2));
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                fila.addView(r, lp);
            } else {
                fila = null;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                panelList.addView(r, lp);
            }
        }
        verPanel(sel != null ? sel : first);
        if (movil && sel != null) { final View s0 = sel.getParent() == panelList ? sel : (View) sel.getParent(); panelList.post(() -> ((ScrollView) panelList.getParent()).scrollTo(0, Math.max(0, s0.getTop() - dp(90)))); }
    }

    boolean panelAlto;
    /** El tamaño del panel, según lo que trae y cómo está la pantalla. */
    void medirPanel() {
        if (movil) { Movil.medidas(this); return; }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        lp.width = dp(panelAlto ? 430 : 360); lp.height = panelAlto ? -1 : -2;
        panel.setLayoutParams(lp);
    }

    /** Con un panel abierto, los controles no se ven ni reciben el foco: en pantalla queda una sola cosa. */
    private void taparBarra(boolean si) {
        if (movil || overlay == null) return;
        overlay.animate().cancel(); overlay.setAlpha(si ? 0f : 1f);
        ((ViewGroup) overlay).setDescendantFocusability(si ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_BEFORE_DESCENDANTS);
    }

    void verPanel(View foco) {
        // las listas largas usan todo el alto; las opciones, solo lo que ocupan
        boolean alto = PanelCapitulos.TITULO.contentEquals(panelTitle.getText()) || "Canales".contentEquals(panelTitle.getText()) || "Lista".contentEquals(panelTitle.getText());
        if (panelAlto != alto) { panelAlto = alto; medirPanel(); }
        panel.setVisibility(View.VISIBLE); panel.bringToFront();
        if (movil) overlay.setAlpha(0f);   // nada se transparenta detrás del panel
        if (foco != null) foco.requestFocus();
        taparBarra(true);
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
