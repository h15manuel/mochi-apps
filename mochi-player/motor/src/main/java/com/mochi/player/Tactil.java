package com.mochi.player;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;

/**
 * 5.0: el reproductor en el celular. En la tele no existe (se usa el control remoto).
 * Un toque muestra u oculta los controles; dos toques a un lado saltan 10 s (cada toque más, suma otros 10) y al
 * centro pausan; mantener apretado ve a 2×; deslizar a lo ancho busca, y a lo alto sube o baja el brillo (izquierda) o
 * el volumen (derecha); pellizcar amplía hasta 4× (después un dedo mueve la imagen y dos toques al centro la devuelven). Lo que empieza en el borde de la pantalla es del
 * sistema (Atrás, Inicio, notificaciones) y aquí no hace nada.
 * El comportamiento sigue al de TMPlayer (github.com/dracu-lah/TMPlayer, GPL-3.0); el código es propio.
 */
final class Tactil {
    private static final int NADA = 0, BUSCAR = 1, BRILLO = 2, VOLUMEN = 3, AJENO = 4, MOVER = 5;
    private static final long SUMA_MS = 700, MANTENER_MS = 420;

    final PlayerActivity a;
    /** Los controles (se muestran y ocultan) y la capa de carga (tapa el video hasta que parte). */
    final FrameLayout controles, carga;
    private final FrameLayout avisos;
    private final LinearLayout arriba, abajo, centro, chips;
    private final TextView titulo, detalle, pasa, queda, burbuja, aviso, salto, cargaTitulo, cargaTexto;
    private final ImageView arte;
    private final ProgressBar cargaRueda, rueda;
    private final View play, prev, next, candado, pip, girar;
    private final TextView idioma, capitulos, velocidad, canales, directo;
    private final Barra barra;
    private final TextView proximo, deshacer;   // saltar o pasar al siguiente (con su ✕ para ocultarlo), y volver de un salto
    private final LinearLayout cajaOferta;
    private final GestureDetector gestos;
    private final ScaleGestureDetector pellizco;
    private final AudioManager audio;
    private final int margenDedo;

    private int arrastre = NADA, sumaLado;
    private long suma, sumaHasta, destino = -1, desde;
    private float nivel0, x0, y0, velAntes = 1f;
    private boolean enProximo, rapido, ajeno, pellizcado, bloqueado, cargando;
    private long cargaDesde;

    Tactil(PlayerActivity act) {
        a = act;
        audio = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        margenDedo = ViewConfiguration.get(a).getScaledTouchSlop();

        controles = new FrameLayout(a);
        View v1 = new View(a); v1.setBackgroundColor(0x40000000);
        controles.addView(v1, new FrameLayout.LayoutParams(-1, -1));
        View v2 = new View(a); v2.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { 0xB3000000, 0 }));
        controles.addView(v2, new FrameLayout.LayoutParams(-1, a.dp(190), Gravity.BOTTOM));
        View v3 = new View(a); v3.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { 0xCC000000, 0x99000000, 0 }));
        controles.addView(v3, new FrameLayout.LayoutParams(-1, a.dp(130), Gravity.TOP));

        arriba = fila();
        arriba.addView(redondo(Ui.Icon.BACK, "Volver", 48, 24, 0, a::atrasVideo));
        LinearLayout tt = new LinearLayout(a); tt.setOrientation(LinearLayout.VERTICAL);
        tt.setPadding(a.dp(6), 0, a.dp(8), 0);
        titulo = Ui.label(a, "", Ui.TITLE, Ui.ON_SURFACE); titulo.setTypeface(Ui.medium); titulo.setIncludeFontPadding(false);
        titulo.setSingleLine(true); titulo.setEllipsize(TextUtils.TruncateAt.END);
        detalle = Ui.label(a, "", Ui.LABEL, Ui.ON_IMAGE); detalle.setMaxLines(2); detalle.setEllipsize(TextUtils.TruncateAt.END);
        detalle.setPadding(0, a.dp(3), 0, 0);
        tt.addView(titulo); tt.addView(detalle);
        arriba.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        pip = redondo(Ui.Icon.PIP, "Ventana flotante", 48, 22, 0, () -> a.ventana(true));
        girar = redondo(Ui.Icon.ROTATE, "Girar la pantalla", 48, 22, 0, a::girar);
        arriba.addView(pip); arriba.addView(girar);
        arriba.addView(redondo(Ui.Icon.LOCK, "Bloquear los toques", 48, 22, 0, () -> bloquear(true)));
        controles.addView(arriba, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        centro = fila(); centro.setGravity(Gravity.CENTER);
        prev = redondo(Ui.Icon.PREV, "Capítulo anterior", 52, 24, 0, () -> a.saltoLista(-1));
        next = redondo(Ui.Icon.NEXT, "Capítulo siguiente", 52, 24, 0, () -> a.saltoLista(1));
        play = redondo(Ui.Icon.PAUSE, "Pausar", 72, 32, Ui.PRIMARY, a::togglePlay);   // el único botón blanco
        ((Ui.Icon) play.getTag()).setColor(Ui.ON_PRIMARY);
        centro.addView(prev, sep(52, 0)); centro.addView(diez(-1), sep(56, 14)); centro.addView(play, sep(72, 24)); centro.addView(diez(1), sep(56, 24)); centro.addView(next, sep(52, 14));
        controles.addView(centro, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        abajo = new LinearLayout(a); abajo.setOrientation(LinearLayout.VERTICAL);
        LinearLayout t = fila();
        pasa = tiempo(); queda = tiempo(); queda.setGravity(Gravity.END);
        barra = new Barra(a);
        t.addView(pasa, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, a.dp(44), 1); bl.setMargins(a.dp(8), 0, a.dp(8), 0);
        t.addView(barra, bl);
        t.addView(queda, new LinearLayout.LayoutParams(-2, -2));
        abajo.addView(t, new LinearLayout.LayoutParams(-1, -2));
        chips = fila();
        directo = chip(Ui.Icon.LIVE, "Ir al directo", a::goLive);
        canales = chip(Ui.Icon.TV, "Canales", a::panelCanales);
        capitulos = chip(Ui.Icon.LIST, "Capítulos", a::menuCapitulos);
        idioma = chip(Ui.Icon.SUBS, "Audio", a::menuLang);
        velocidad = chip(Ui.Icon.SPEED, "Velocidad", a::menuSpeed);
        // solo el ícono: así caben todos sin deslizar
        soloIcono(velocidad, ""); soloIcono(chip(Ui.Icon.FIT, "Imagen", a::menuFit), ""); soloIcono(chip(Ui.Icon.MORE, "Más opciones", a::menuMas), "");
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false); hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.setHorizontalFadingEdgeEnabled(true); hs.setFadingEdgeLength(a.dp(20));
        hs.addView(chips);
        abajo.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        controles.addView(abajo, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        controles.setVisibility(View.GONE);

        // avisos de los gestos: encima de todo, no reciben toques
        avisos = new FrameLayout(a);
        aviso = Ui.label(a, "", Ui.BODY, Ui.ON_SURFACE); aviso.setTypeface(Ui.medium); aviso.setIncludeFontPadding(false);
        aviso.setBackground(Ui.panel(Ui.R_FULL)); aviso.setPadding(a.dp(18), a.dp(11), a.dp(18), a.dp(11)); aviso.setVisibility(View.GONE);
        avisos.addView(aviso, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        salto = Ui.label(a, "", Ui.TITLE_L, Ui.ON_SURFACE); salto.setTypeface(Ui.medium); salto.setGravity(Gravity.CENTER);
        salto.setBackground(Ui.box(Ui.SOBRE_IMAGEN, 44)); salto.setVisibility(View.GONE);
        avisos.addView(salto, new FrameLayout.LayoutParams(a.dp(110), a.dp(88), Gravity.CENTER_VERTICAL));
        burbuja = Ui.label(a, "", Ui.BODY, Ui.INVERSE_ON); burbuja.setTypeface(Ui.medium); burbuja.setIncludeFontPadding(false);
        burbuja.setBackground(Ui.box(Ui.INVERSE_SURFACE, Ui.R_M)); burbuja.setPadding(a.dp(12), a.dp(7), a.dp(12), a.dp(7)); burbuja.setVisibility(View.GONE);
        avisos.addView(burbuja, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        rueda = new ProgressBar(a); rueda.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY)); rueda.setVisibility(View.GONE);
        avisos.addView(rueda, new FrameLayout.LayoutParams(a.dp(76), a.dp(76), Gravity.CENTER));
        proximo = Ui.label(a, "Siguiente capítulo", Ui.BODY, Ui.INVERSE_ON); proximo.setTypeface(Ui.medium); proximo.setIncludeFontPadding(false);
        proximo.setGravity(Gravity.CENTER_VERTICAL); proximo.setPadding(a.dp(16), 0, a.dp(20), 0);
        Ui.lead(proximo, Ui.Icon.NEXT, 18); Ui.presion(proximo, Ui.INVERSE_SURFACE, 24);
        proximo.setOnClickListener(v -> { if (oferta != null) a.usarOferta(oferta); });
        cajaOferta = fila();
        cajaOferta.addView(proximo, new LinearLayout.LayoutParams(-2, a.dp(48)));
        cajaOferta.addView(redondo(Ui.Icon.CLOSE, "Ocultar", 48, 18, Ui.SOBRE_IMAGEN, () -> { if (oferta != null) a.ocultarOferta(oferta); }), sep(48, 8));
        cajaOferta.setVisibility(View.GONE);
        avisos.addView(cajaOferta, new FrameLayout.LayoutParams(-2, a.dp(48), Gravity.BOTTOM | Gravity.END));
        deshacer = Ui.label(a, "", Ui.BODY, Ui.ON_SURFACE); deshacer.setTypeface(Ui.medium); deshacer.setIncludeFontPadding(false);
        deshacer.setGravity(Gravity.CENTER_VERTICAL); deshacer.setPadding(a.dp(16), 0, a.dp(20), 0);
        Ui.lead(deshacer, Ui.Icon.BACK, 18); Ui.presion(deshacer, Ui.SOBRE_IMAGEN, 24);
        deshacer.setOnClickListener(v -> { Saltos.Oferta d = a.saltos.deshacer(SystemClock.uptimeMillis()); if (d != null) a.usarOferta(d); });
        deshacer.setVisibility(View.GONE);
        avisos.addView(deshacer, new FrameLayout.LayoutParams(-2, a.dp(48), Gravity.BOTTOM | Gravity.START));
        candado = redondo(Ui.Icon.LOCK, "Desbloquear los toques", 56, 24, Ui.SOBRE_IMAGEN, () -> bloquear(false)); candado.setVisibility(View.GONE);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(a.dp(56), a.dp(56), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); cl.bottomMargin = a.dp(36);
        avisos.addView(candado, cl);

        // pantalla de carga: imagen, nombre y qué está pasando
        carga = new FrameLayout(a);
        carga.setBackgroundColor(Ui.BG);
        arte = new ImageView(a); arte.setScaleType(ImageView.ScaleType.CENTER_CROP); arte.setAlpha(0.45f);
        carga.addView(arte, new FrameLayout.LayoutParams(-1, -1));
        View velo = new View(a); velo.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { 0xF2000000, 0x66000000, 0x33000000 }));
        carga.addView(velo, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout cx = new LinearLayout(a); cx.setOrientation(LinearLayout.VERTICAL);
        cx.setPadding(a.dp(24), 0, a.dp(24), a.dp(30));
        airi = new AiriMini(a, Airi.WAITING, 0);   // dentro de la columna, sobre el nombre: no tapa nada
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(a.dp(60), a.dp(92)); al.bottomMargin = a.dp(6);
        cx.addView(airi, al); verAiri(a.guia.modo() != AiriGuia.SIN);
        cargaTitulo = Ui.title(a, "", Ui.TITLE_L); cargaTitulo.setMaxLines(2); cargaTitulo.setEllipsize(TextUtils.TruncateAt.END);
        cx.addView(cargaTitulo);
        cargaTexto = Ui.label(a, "", Ui.BODY, Ui.ON_IMAGE); cargaTexto.setPadding(0, a.dp(10), 0, a.dp(14));
        cargaTexto.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        cx.addView(cargaTexto);
        cargaRueda = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal); cargaRueda.setIndeterminate(true);
        cargaRueda.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        cx.addView(cargaRueda, new LinearLayout.LayoutParams(-1, a.dp(6)));
        carga.addView(cx, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        carga.addView(redondo(Ui.Icon.BACK, "Volver", 48, 24, Ui.SOBRE_IMAGEN, a::atrasVideo), new FrameLayout.LayoutParams(a.dp(48), a.dp(48), Gravity.TOP | Gravity.START));
        carga.setVisibility(View.GONE);

        gestos = new GestureDetector(a, new Dedos());
        gestos.setIsLongpressEnabled(false);   // lo lleva «mantener»: antes que el del sistema
        pellizco = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            float fx, fy;
            private void foco(ScaleGestureDetector d) { View r = controles.getRootView(); fx = d.getFocusX() - r.getWidth() / 2f; fy = d.getFocusY() - r.getHeight() / 2f; }
            @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                pellizcado = true; a.h.removeCallbacks(mantener);
                if (arrastre != NADA || a.fit == 2) return false;   // «Estirar» ya deforma la imagen: no se amplía
                foco(d); a.hideOverlay(); return true;
            }
            @Override public boolean onScale(ScaleGestureDetector d) {
                float ax = fx, ay = fy; foco(d);
                a.zoom.pellizcar(d.getScaleFactor(), fx, fy); a.zoom.mover(fx - ax, fy - ay);
                a.applyFit();
                aviso.setText(Math.round(a.zoom.z * 100) + " %"); Ui.lead(aviso, Ui.Icon.FIT, 20); aviso.setVisibility(View.VISIBLE); a.h.removeCallbacks(sinAviso);
                return true;
            }
            @Override public void onScaleEnd(ScaleGestureDetector d) {
                View r = controles.getRootView();
                float llenar = a.baseW <= 0 || a.baseH <= 0 ? 1f : Math.max(r.getWidth() / (float) a.baseW, r.getHeight() / (float) a.baseH);
                boolean llena = a.zoom.asentar(llenar);
                a.applyFit();
                mostrarAviso(llena ? "Llena la pantalla" : a.zoom.activo() ? Math.round(a.zoom.z * 100) + " %  ·  dos toques al centro para volver" : "Tamaño normal", null);
            }
        });
        pellizco.setQuickScaleEnabled(false);   // si no, dos toques y arrastrar ampliaría sin querer
    }

    void poner(FrameLayout root) {
        root.addView(controles, new FrameLayout.LayoutParams(-1, -1));
        root.addView(avisos, new FrameLayout.LayoutParams(-1, -1));
        root.addView(carga, new FrameLayout.LayoutParams(-1, -1));
    }

    // ---------------------------------------------------------------- piezas

    private LinearLayout fila() { LinearLayout l = new LinearLayout(a); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private LinearLayout.LayoutParams sep(int lado, int izq) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(a.dp(lado), a.dp(lado)); l.leftMargin = a.dp(izq); return l; }
    private TextView tiempo() {
        TextView t = Ui.label(a, "0:00", Ui.LABEL, Ui.ON_SURFACE); t.setTypeface(Ui.medium); t.setMinWidth(a.dp(46));
        t.setFontFeatureSettings("tnum"); return t;
    }

    /** Botón redondo que se hunde al apretarlo. */
    private View redondo(String icono, String nombre, int lado, int tam, int fondo, final Runnable r) {
        View v = Ui.icon(a, icono, Ui.ON_SURFACE, tam);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        v.setContentDescription(nombre);
        v.setMinimumWidth(a.dp(lado)); v.setMinimumHeight(a.dp(lado));
        v.setLayoutParams(new LinearLayout.LayoutParams(a.dp(lado), a.dp(lado)));
        Ui.presion(v, fondo, lado / 2f);
        v.setOnClickListener(x -> { a.bump(); r.run(); });
        return v;
    }

    private View diez(final int lado) {
        FrameLayout f = new FrameLayout(a);
        f.addView(Ui.icon(a, lado < 0 ? Ui.Icon.REW : Ui.Icon.FWD, Ui.ON_SURFACE, 32), new FrameLayout.LayoutParams(-1, -1));
        TextView n = Ui.label(a, "10", 10, Ui.ON_SURFACE); n.setTypeface(Ui.medium); n.setIncludeFontPadding(false); n.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER); nl.topMargin = a.dp(1); f.addView(n, nl);
        f.setMinimumWidth(a.dp(56)); f.setMinimumHeight(a.dp(56));
        Ui.presion(f, 0, 28);
        f.setContentDescription(lado < 0 ? "Retroceder 10 segundos" : "Adelantar 10 segundos");
        f.setOnClickListener(v -> { a.bump(); a.seekBy(10000L * lado); });
        return f;
    }

    private void soloIcono(TextView t, String s) {
        t.setText(s); t.setCompoundDrawablePadding(s.isEmpty() ? 0 : a.dp(8));
        t.setPadding(a.dp(14), 0, a.dp(s.isEmpty() ? 14 : 16), 0);
    }

    private TextView chip(String icono, String s, final Runnable r) {
        TextView t = Ui.label(a, s, Ui.BODY, Ui.ON_SURFACE); t.setTypeface(Ui.medium); t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL); t.setSingleLine(true); t.setContentDescription(s);
        t.setPadding(a.dp(14), 0, a.dp(16), 0); t.setMinHeight(a.dp(48));
        Ui.lead(t, icono, 20);
        Ui.presion(t, Ui.SOBRE_IMAGEN, 24);
        t.setOnClickListener(v -> { a.bump(); r.run(); });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, a.dp(48)); l.rightMargin = a.dp(8);
        chips.addView(t, l);
        return t;
    }

    /** Con la lista de canales encima, los avisos y la carga no se dibujan sobre ella. */
    void taparse(boolean si) { avisos.setVisibility(si ? View.GONE : View.VISIBLE); if (si) carga.setVisibility(View.GONE); else if (cargando) carga.setVisibility(View.VISIBLE); }

    /** Lo que tapan la cámara y las barras del sistema, para que nada quede debajo. */
    void bordes(int l, int t, int r, int b) {
        boolean ancho = a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int h = a.dp(ancho ? 20 : 12);
        arriba.setPadding(l + a.dp(ancho ? 12 : 4), t + a.dp(8), r + a.dp(ancho ? 12 : 4), 0);
        abajo.setPadding(l + h, 0, r + h, b + a.dp(ancho ? 10 : 20));
        ((FrameLayout.LayoutParams) aviso.getLayoutParams()).topMargin = t + a.dp(ancho ? 20 : 90); aviso.requestLayout();
        FrameLayout.LayoutParams k = (FrameLayout.LayoutParams) carga.getChildAt(carga.getChildCount() - 1).getLayoutParams();
        k.leftMargin = l + a.dp(ancho ? 12 : 8); k.topMargin = t + a.dp(8); carga.requestLayout();
        FrameLayout.LayoutParams pr = (FrameLayout.LayoutParams) cajaOferta.getLayoutParams();
        pr.setMargins(0, 0, r + a.dp(ancho ? 28 : 16), b + a.dp(ancho ? 28 : 40)); cajaOferta.setLayoutParams(pr);
        FrameLayout.LayoutParams ds = (FrameLayout.LayoutParams) deshacer.getLayoutParams();
        ds.setMargins(l + a.dp(ancho ? 28 : 16), 0, 0, b + a.dp(ancho ? 28 : 40) + (ancho ? 0 : a.dp(56))); deshacer.setLayoutParams(ds);
        carga.getChildAt(2).setPadding(l + a.dp(24), 0, r + a.dp(24), b + a.dp(30));
    }

    // ---------------------------------------------------------------- estado

    boolean visibles() { return controles.getVisibility() == View.VISIBLE; }

    private String iconoPlay = Ui.Icon.PAUSE;
    void refrescar() {
        if (a.player == null) return;
        boolean toca = a.player.getPlayWhenReady() && a.player.getPlaybackState() != Player.STATE_ENDED && !a.failed;
        String ic = toca ? Ui.Icon.PAUSE : Ui.Icon.PLAY;
        if (!ic.equals(iconoPlay)) { iconoPlay = ic; Ui.cambiarIcono(play, ic); play.setContentDescription(toca ? "Pausar" : "Reproducir"); }
        String[] x = a.panelCaps.cabecera();
        titulo.setText(x[0]);
        String d = x[1];   // el audio ya lo dice el botón «Subtitulado» o «Doblado»
        if (a.webVideo == null && a.live) d = "En vivo" + (a.playingCh != null && a.playingCh.group != null ? "  ·  " + a.playingCh.group : "");
        detalle.setText(d); detalle.setVisibility(d.isEmpty() ? View.GONE : View.VISIBLE);
        boolean ant = a.hayEnLista(-1), sig = a.hayEnLista(1);
        prev.setVisibility(ant || sig ? View.VISIBLE : View.INVISIBLE); next.setVisibility(prev.getVisibility());
        prev.setAlpha(ant ? 1f : 0.35f); prev.setEnabled(ant); next.setAlpha(sig ? 1f : 0.35f); next.setEnabled(sig);
        directo.setVisibility(a.live ? View.VISIBLE : View.GONE);
        canales.setVisibility(a.chPlaying != null ? View.VISIBLE : View.GONE);
        velocidad.setVisibility(a.live ? View.GONE : View.VISIBLE);
        capitulos.setText(a.webVideo != null ? "Capítulos" : "Lista");
        capitulos.setVisibility(a.chPlaying != null ? View.GONE : View.VISIBLE);
        float sp = a.player.getPlaybackParameters().speed;
        soloIcono(velocidad, Math.abs(sp - 1f) < 0.01f || rapido ? "" : (sp + "×").replace(".0×", "×"));
        velocidad.setContentDescription("Velocidad" + (velocidad.length() == 0 ? "" : ": " + velocidad.getText()));
        String au = a.nombreAudio();
        if (au != null) { idioma.setText(au); a.iconoAudio(idioma); idioma.setContentDescription("Audio: " + au); }
        idioma.setVisibility(au == null ? View.GONE : View.VISIBLE);   // sin nada que elegir, no está
        boolean pipOk = android.os.Build.VERSION.SDK_INT >= 26 && a.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);
        pip.setVisibility(pipOk ? View.VISIBLE : View.GONE);
        avance();
    }

    /** En el último minuto y medio (los créditos), un botón para pasar al siguiente. Con los controles a la vista se corre arriba. */
    private Saltos.Oferta oferta;
    void ofrecerSiguiente() {
        Saltos.Oferta o = null, d = null;
        boolean puede = a.player != null && !a.live && !cargando && !bloqueado && a.chPlaying == null && !Movil.enVentana(a) && a.panel.getVisibility() != View.VISIBLE;
        if (puede) { o = a.oferta(visibles()); d = a.saltos.deshacer(SystemClock.uptimeMillis()); }
        poner(cajaOferta, o != null); poner(deshacer, d != null);
        if (d != null) deshacer.setText(d.texto);
        oferta = o;
        if (o != null && !o.texto.contentEquals(proximo.getText())) proximo.setText(o.texto);
    }
    private void poner(View v, boolean on) {
        // acostado hay poco alto: entre los botones del medio (radio 28) y la barra de tiempo; de pie sobra espacio
        boolean ancho = a.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        if (on) v.setTranslationY(visibles() ? -a.dp(ancho ? 78 : 120) : 0);
        if (on == (v.getVisibility() == View.VISIBLE)) return;
        if (on) { v.setAlpha(0f); v.setVisibility(View.VISIBLE); v.animate().alpha(1f).setDuration(Ui.MEDIUM).start(); } else v.setVisibility(View.GONE);
    }

    void avance() {
        if (a.player == null) return;
        long dur = a.player.getDuration(), pos = a.player.getCurrentPosition();
        boolean mueve = dur != C.TIME_UNSET && dur > 0 && a.player.isCurrentMediaItemSeekable();
        barra.setVisibility(dur == C.TIME_UNSET || dur <= 0 ? View.INVISIBLE : View.VISIBLE);
        if (!mueve) { pasa.setText(a.live ? "En vivo" : PlayerActivity.time(pos)); queda.setText(""); return; }
        if (barra.tocando) return;
        pasa.setText(PlayerActivity.time(pos)); queda.setText("-" + PlayerActivity.time(dur - pos));
        barra.poner(pos, a.player.getBufferedPosition(), dur, a.pf != null && a.pf.complete);
    }

    /** msg null y spin false = ya partió. Antes de la primera imagen, a pantalla completa; después, una rueda. */
    void estado(String msg, boolean spin) {
        a.h.removeCallbacks(tarda); a.h.removeCallbacks(ruedaTarde);
        if (msg == null && !spin) { cerrarCarga(); rueda.setVisibility(View.GONE); return; }
        if (cargando || !a.greeted || !spin) {
            abrirCarga();
            cargaTexto.setText(msg != null ? msg.replace("OK para reintentar · Atrás para salir", "Toca para reintentar") : a.resumePos > 0 ? "Siguiendo desde " + PlayerActivity.time(a.resumePos) : "Cargando…");
            cargaRueda.setVisibility(spin ? View.VISIBLE : View.INVISIBLE);
            airi.gesto(spin ? Airi.WAITING : Airi.FAILED);
            if (spin) a.h.postDelayed(tarda, Math.max(500, 9000 - (SystemClock.uptimeMillis() - cargaDesde)));
        } else a.h.postDelayed(ruedaTarde, 500);
    }
    private final Runnable ruedaTarde = () -> tarde();
    private void tarde() { if (a.url != null) rueda.setVisibility(View.VISIBLE); }
    private final Runnable tarda = () -> demora();
    private void demora() { if (cargando) cargaTexto.setText(cargaTexto.getText().toString().replace("\nEsto está tardando más de lo normal", "") + "\nEsto está tardando más de lo normal"); }

    private void abrirCarga() {
        if (cargando) return;
        cargando = true; cargaDesde = SystemClock.uptimeMillis();
        carga.animate().cancel(); carga.setAlpha(1f); carga.setVisibility(View.VISIBLE);
        cargaTitulo.setText(a.title == null ? "" : a.title);
        arte.setImageDrawable(null);
        Bitmap b = a.url == null ? null : a.shot(a.url);
        if (b != null) arte.setImageBitmap(b);
        if (a.arte != null) Images.into(arte, a.arte, Images.BACKDROP);
    }
    void imagenCarga(String u) { if (cargando) Images.into(arte, u, Images.BACKDROP); }
    private final AiriMini airi;
    void verAiri(boolean si) { airi.setVisibility(si ? View.VISIBLE : View.GONE); }
    void tituloCarga(String t) { cargaTitulo.setText(t); }
    private void cerrarCarga() {
        if (!cargando) return;
        cargando = false;
        carga.animate().alpha(0f).setDuration(Ui.MEDIUM).withEndAction(() -> { if (!cargando) carga.setVisibility(View.GONE); }).start();
    }
    void fin() {
        a.h.removeCallbacks(tarda); a.h.removeCallbacks(ruedaTarde); a.h.removeCallbacks(mantener);
        cargando = false; carga.setVisibility(View.GONE); rueda.setVisibility(View.GONE); cajaOferta.setVisibility(View.GONE); deshacer.setVisibility(View.GONE); aviso.setVisibility(View.GONE); salto.setVisibility(View.GONE); burbuja.setVisibility(View.GONE);
        rapido = false; if (bloqueado) bloquear(false);
        controles.setVisibility(View.GONE);
        WindowManager.LayoutParams w = a.getWindow().getAttributes();
        if (w.screenBrightness >= 0) { w.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; a.getWindow().setAttributes(w); }
    }

    private void bloquear(boolean b) {
        bloqueado = b;
        if (b) { a.hideOverlay(); mostrarCandado(); mostrarAviso("Toques bloqueados", null); }
        else { candado.setVisibility(View.GONE); if (a.url != null && a.player != null) a.showOverlay(false); }
    }
    private void mostrarCandado() { candado.setVisibility(View.VISIBLE); a.h.removeCallbacks(sinCandado); a.h.postDelayed(sinCandado, 2500); }
    private final Runnable sinCandado = () -> quitarCandado();
    private void quitarCandado() { candado.setVisibility(View.GONE); }
    boolean bloqueado() { return bloqueado; }

    private final Runnable sinAviso = () -> quitarAviso();
    private void quitarAviso() { aviso.setVisibility(View.GONE); }
    private void mostrarAviso(String s, String icono) {
        aviso.setText(s);
        if (icono != null) Ui.lead(aviso, icono, 20); else aviso.setCompoundDrawables(null, null, null, null);
        aviso.setVisibility(View.VISIBLE);
        a.h.removeCallbacks(sinAviso); a.h.postDelayed(sinAviso, 900);
    }

    // ---------------------------------------------------------------- gestos

    /** Todos los toques mientras se ve un video. true = ya se usó y no llega a los botones. */
    boolean toque(MotionEvent e) {
        int m = e.getActionMasked();
        if (bloqueado) {
            if (candado.getVisibility() == View.VISIBLE && dentro(candado, e)) return false;
            if (m == MotionEvent.ACTION_DOWN) mostrarCandado();
            return true;
        }
        if (cargando) {   // cargando o con error: solo Volver, o un toque para reintentar
            if (a.failed && m == MotionEvent.ACTION_UP && !dentro(carga.getChildAt(carga.getChildCount() - 1), e)) { a.retryNow(); return true; }
            return false;
        }
        if (m == MotionEvent.ACTION_DOWN) {
            a.h.removeCallbacks(mantener);
            if (rapido) soltar(true);   // resguardo: un dedo nuevo nunca encuentra el 2× pegado
            arrastre = NADA; pellizcado = false; destino = -1;
            x0 = e.getX(); y0 = e.getY();
            enProximo = dentro(cajaOferta, e) || dentro(deshacer, e);
            ajeno = visibles() && enBoton(e) || enBorde(e);
            if (!ajeno && !enProximo && a.player != null && !a.live) a.h.postDelayed(mantener, MANTENER_MS);
        }
        if (enProximo) return false;
        if (ajeno) return !visibles();
        if (m == MotionEvent.ACTION_POINTER_DOWN) a.h.removeCallbacks(mantener);
        if (m == MotionEvent.ACTION_MOVE && !rapido && Math.hypot(e.getX() - x0, e.getY() - y0) > margenDedo) a.h.removeCallbacks(mantener);
        pellizco.onTouchEvent(e);
        if (!rapido) gestos.onTouchEvent(e);
        if (m == MotionEvent.ACTION_UP || m == MotionEvent.ACTION_CANCEL) soltar(m == MotionEvent.ACTION_CANCEL);
        return true;
    }

    private static final int[] LUGAR = new int[2];
    private static boolean dentro(View v, MotionEvent e) {
        if (!v.isShown()) return false;
        v.getLocationOnScreen(LUGAR);
        return e.getRawX() >= LUGAR[0] && e.getRawX() <= LUGAR[0] + v.getWidth() && e.getRawY() >= LUGAR[1] && e.getRawY() <= LUGAR[1] + v.getHeight();
    }
    private boolean enBoton(MotionEvent e) {
        if (dentro(abajo, e)) return true;
        for (int i = 0; i < arriba.getChildCount(); i++) if (arriba.getChildAt(i).isClickable() && dentro(arriba.getChildAt(i), e)) return true;
        for (int i = 0; i < centro.getChildCount(); i++) if (dentro(centro.getChildAt(i), e)) return true;
        return false;
    }
    /** Los bordes son de los gestos del sistema. */
    private boolean enBorde(MotionEvent e) {
        int l = a.dp(22), w = controles.getRootView().getWidth(), hh = controles.getRootView().getHeight();
        return e.getRawY() < a.dp(28) || e.getRawY() > hh - a.dp(28) || e.getRawX() < l || e.getRawX() > w - l;
    }

    private final Runnable mantener = () -> acelerar();
    private void acelerar() {
        if (a.player == null || !a.player.isPlaying() || arrastre != NADA || pellizcado) return;
        rapido = true;
        velAntes = a.player.getPlaybackParameters().speed;
        a.player.setPlaybackParameters(new PlaybackParameters(2f));
        a.root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        a.hideOverlay();
        aviso.setText("2×  mientras mantengas apretado"); Ui.lead(aviso, Ui.Icon.SPEED, 20); aviso.setVisibility(View.VISIBLE);
        a.h.removeCallbacks(sinAviso);
    }

    private void soltar(boolean cancelado) {
        a.h.removeCallbacks(mantener);
        if (rapido) {
            rapido = false; quitarAviso();
            if (a.player != null) a.player.setPlaybackParameters(new PlaybackParameters(velAntes));
        }
        if (arrastre == BUSCAR && destino >= 0 && !cancelado && a.player != null) { a.irA(destino); a.bump(); }
        if (arrastre != NADA && arrastre != MOVER) { a.h.removeCallbacks(sinAviso); a.h.postDelayed(sinAviso, 500); }
        arrastre = NADA; destino = -1;
    }

    private void sumar(int lado) {
        long ahora = SystemClock.uptimeMillis();
        suma = lado == sumaLado && ahora < sumaHasta ? suma + 10 : 10;
        sumaLado = lado; sumaHasta = ahora + SUMA_MS;
        if (a.player == null || !a.player.isCurrentMediaItemSeekable()) { mostrarAviso(a.live ? "En vivo: no se puede mover" : "Este video no permite moverse", null); return; }
        a.seekBy(10000L * lado);
        a.root.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        salto.setText((lado < 0 ? "−" : "+") + suma + " s");
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) salto.getLayoutParams();
        l.gravity = Gravity.CENTER_VERTICAL | (lado < 0 ? Gravity.START : Gravity.END);
        l.leftMargin = l.rightMargin = Math.round(controles.getRootView().getWidth() * 0.12f); salto.setLayoutParams(l);
        salto.animate().cancel(); salto.setAlpha(1f); salto.setVisibility(View.VISIBLE);
        salto.animate().alpha(0f).setStartDelay(SUMA_MS - 150).setDuration(200).withEndAction(() -> salto.setVisibility(View.GONE)).start();
    }

    private final class Dedos extends GestureDetector.SimpleOnGestureListener {
        private int lado(MotionEvent e) { float f = e.getX() / Math.max(1, controles.getRootView().getWidth()); return f < 0.36f ? -1 : f > 0.64f ? 1 : 0; }

        @Override public boolean onDown(MotionEvent e) { return true; }
        @Override public boolean onSingleTapUp(MotionEvent e) {
            int l = lado(e);   // del tercer toque en adelante
            if (l != 0 && l == sumaLado && SystemClock.uptimeMillis() < sumaHasta) sumar(l);
            return true;
        }
        @Override public boolean onSingleTapConfirmed(MotionEvent e) {
            if (SystemClock.uptimeMillis() < sumaHasta || arrastre != NADA || pellizcado) return true;
            if (visibles()) a.hideOverlay(); else a.showOverlay(false);
            return true;
        }
        @Override public boolean onDoubleTap(MotionEvent e) {
            a.h.removeCallbacks(mantener);
            int l = lado(e);
            if (l == 0 && a.zoom.activo()) { a.zoom.quitar(); a.applyFit(); mostrarAviso("Tamaño normal", null); }
            else if (l == 0) a.togglePlay(); else sumar(l);
            return true;
        }
        @Override public boolean onScroll(MotionEvent s, MotionEvent e, float dx, float dy) {
            if (s == null || pellizcado || e.getPointerCount() > 1 || a.player == null) return false;
            float mx = e.getX() - s.getX(), my = e.getY() - s.getY();
            int W = controles.getRootView().getWidth(), H = controles.getRootView().getHeight();
            if (arrastre == NADA) {
                if (Math.hypot(mx, my) < a.dp(18)) return true;   // todavía no se sabe qué quiere
                // ampliada: un dedo mueve la imagen; brillo y volumen siguen en las orillas
                if (a.zoom.activo() && !(Math.abs(my) > Math.abs(mx) * 1.4f && (s.getX() < W * 0.15f || s.getX() > W * 0.85f))) { arrastre = MOVER; a.hideOverlay(); }
                else
                if (Math.abs(mx) > Math.abs(my) * 1.4f) {
                    if (a.live || !a.player.isCurrentMediaItemSeekable() || a.player.getDuration() <= 0) { arrastre = AJENO; return true; }
                    arrastre = BUSCAR; desde = a.player.getCurrentPosition();
                } else if (Math.abs(my) > Math.abs(mx) * 1.4f) {
                    if (s.getX() < W * 0.4f) { arrastre = BRILLO; nivel0 = brillo(); }
                    else if (s.getX() > W * 0.6f) { arrastre = VOLUMEN; nivel0 = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC); }
                    else arrastre = AJENO;
                } else return true;
                if (arrastre != AJENO) a.hideOverlay();
            }
            if (arrastre == MOVER) { a.zoom.mover(-dx, -dy); a.applyFit(); return true; }
            if (arrastre == BUSCAR) {
                long dur = a.player.getDuration();
                float fino = Math.abs(my) > H * 0.3f ? 0.25f : 1f;   // con el dedo lejos, avanza más fino
                destino = Math.max(0, Math.min(dur - 1000, desde + (long) (mx / W * 120000f * fino)));
                long d = (destino - desde) / 1000;
                aviso.setText(PlayerActivity.time(destino) + "   " + (d < 0 ? "−" : "+") + PlayerActivity.time(Math.abs(d) * 1000));
                Ui.lead(aviso, d < 0 ? Ui.Icon.REW : Ui.Icon.FWD, 20);
            } else if (arrastre == BRILLO || arrastre == VOLUMEN) {
                float n = Math.max(0f, Math.min(1f, nivel0 - my / (H * 0.75f)));
                if (arrastre == BRILLO) {
                    WindowManager.LayoutParams w = a.getWindow().getAttributes();
                    w.screenBrightness = Math.max(0.01f, n); a.getWindow().setAttributes(w);
                } else {
                    int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), v = Math.round(n * max);
                    try { if (v != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); } catch (SecurityException ignored) { }   // No molestar
                }
                aviso.setText(Math.round(n * 100) + " %");
                Ui.lead(aviso, arrastre == BRILLO ? Ui.Icon.SUN : Ui.Icon.VOLUME, 20);
            } else return true;
            aviso.setVisibility(View.VISIBLE); a.h.removeCallbacks(sinAviso);
            return true;
        }
    }

    private float brillo() {
        float b = a.getWindow().getAttributes().screenBrightness;
        if (b >= 0) return b;
        try { return android.provider.Settings.System.getInt(a.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f; } catch (Exception e) { return 0.5f; }
    }

    // ---------------------------------------------------------------- barra de avance

    /** Se toca o se arrastra; arriba del dedo sale el tiempo al que va a saltar. */
    private final class Barra extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float pos, buf, grosor = 4;
        private long dur;
        private boolean lista;
        boolean tocando;

        Barra(Context c) {
            super(c);
            setContentDescription("Avance del video");
            setFocusable(true);
        }
        void poner(long x, long b, long d, boolean todo) {
            dur = d; pos = d <= 0 ? 0 : x / (float) d; buf = d <= 0 ? 0 : b / (float) d; lista = todo;
            invalidate();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (dur <= 0 || a.player == null) return false;
            float rad = a.dp(9), f = Math.max(0, Math.min(1, (e.getX() - rad) / Math.max(1, getWidth() - 2 * rad)));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: tocando = true; getParent().requestDisallowInterceptTouchEvent(true); // sigue
                case MotionEvent.ACTION_MOVE:
                    pos = f; grosor = 8; a.bump(); mostrar(f); invalidate(); return true;
                case MotionEvent.ACTION_UP:
                    a.irA((long) (f * dur)); // sigue
                default:
                    tocando = false; grosor = 4; burbuja.setVisibility(GONE); a.bump(); invalidate(); return true;
            }
        }
        private void mostrar(float f) {
            long t = (long) (f * dur);
            burbuja.setText(PlayerActivity.time(t)); pasa.setText(PlayerActivity.time(t)); queda.setText("-" + PlayerActivity.time(dur - t));
            burbuja.setVisibility(VISIBLE); burbuja.measure(0, 0);
            getLocationInWindow(LUGAR);
            int w = burbuja.getMeasuredWidth(), W = avisos.getWidth();
            burbuja.setTranslationX(Math.max(a.dp(8), Math.min(W - w - a.dp(8), LUGAR[0] + a.dp(9) + f * (getWidth() - a.dp(18)) - w / 2f)));
            burbuja.setTranslationY(LUGAR[1] - burbuja.getMeasuredHeight() - a.dp(2));
        }
        @Override protected void onDraw(Canvas c) {
            float rad = a.dp(9), g = a.dp(grosor) / 2f, y = getHeight() / 2f, w = getWidth() - 2 * rad;
            p.setColor(0x4DFFFFFF); r.set(rad, y - g, rad + w, y + g); c.drawRoundRect(r, g, g, p);
            p.setColor(lista ? 0x99B7E4C0 : 0x80FFFFFF); r.set(rad, y - g, rad + w * (lista ? 1 : Math.max(pos, Math.min(1, buf))), y + g); c.drawRoundRect(r, g, g, p);
            p.setColor(Ui.ACCENT); r.set(rad, y - g, rad + w * pos, y + g); c.drawRoundRect(r, g, g, p);
            c.drawCircle(rad + w * pos, y, a.dp(tocando ? 9 : 7), p);
        }
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo n) {
            super.onInitializeAccessibilityNodeInfo(n);
            n.setClassName("android.widget.SeekBar");
            n.addAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); n.addAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            n.setText(pasa.getText() + ", faltan " + queda.getText().toString().replace("-", ""));
        }
        @Override public boolean performAccessibilityAction(int x, android.os.Bundle b) {
            if (x == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) { a.seekBy(10000); return true; }
            if (x == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) { a.seekBy(-10000); return true; }
            return super.performAccessibilityAction(x, b);
        }
    }
}
