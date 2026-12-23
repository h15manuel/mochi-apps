package com.mochi.player;

import android.app.PictureInPictureParams;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.util.Rational;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 5.0: lo que cambia en el celular respecto de la tele: ventana, bordes, giro, ventana flotante y portada en vertical. */
final class Movil {
    private Movil() { }

    // ---------------------------------------------------------------- ventana y bordes

    static void ventana(final PlayerActivity a) {
        Window w = a.getWindow();
        w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        // sin esta marca Android ignora los colores (el tema es de los antiguos) y deja una franja negra arriba y otra abajo
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT); w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams l = w.getAttributes();
            l.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(l);
        }
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
        a.root.setOnApplyWindowInsetsListener((v, i) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets b = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                a.bL = b.left; a.bT = b.top; a.bR = b.right; a.bB = b.bottom;
                a.teclado = i.getInsets(WindowInsets.Type.ime()).bottom;
            } else { a.bL = i.getSystemWindowInsetLeft(); a.bT = i.getSystemWindowInsetTop(); a.bR = i.getSystemWindowInsetRight(); a.bB = i.getSystemWindowInsetBottom(); }
            medidas(a);
            return i;
        });
        orientar(a, false);
        barras(a, true);
    }

    static boolean ancho(PlayerActivity a) { return a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }

    /** Muestra u oculta la hora y la barra de gestos (en el video, solo se ve el video). */
    static void barras(PlayerActivity a, boolean ver) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = a.getWindow().getInsetsController();
            if (c == null) return;
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (ver) c.show(WindowInsets.Type.systemBars()); else c.hide(WindowInsets.Type.systemBars());
        } else {
            int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            a.getWindow().getDecorView().setSystemUiVisibility(ver ? f : f | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    static void orientar(PlayerActivity a, boolean acostado) {
        a.setRequestedOrientation(acostado ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    static void modoVideo(PlayerActivity a, boolean video) {
        orientar(a, video && a.acostado());
        barras(a, !video);
        if (video) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);   // en los menús la pantalla se apaga como siempre
        pipAuto(a);
    }

    /** En pausa la pantalla se apaga sola como siempre: no calienta ni gasta. */
    static void pantallaEncendida(PlayerActivity a, boolean si) {
        if (si) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    // ---------------------------------------------------------------- ventana flotante

    static boolean enVentana(PlayerActivity a) { return Build.VERSION.SDK_INT >= 26 && a.isInPictureInPictureMode(); }

    private static PictureInPictureParams params(PlayerActivity a, boolean auto) {
        PictureInPictureParams.Builder b = new PictureInPictureParams.Builder();
        if (a.vw > 0 && a.vh > 0) {
            float r = a.vw * a.par / a.vh;
            b.setAspectRatio(r > 2.35f ? new Rational(235, 100) : r < 0.45f ? new Rational(45, 100) : new Rational(Math.round(r * 1000), 1000));
        }
        Rect q = new Rect();
        if (a.surface.getGlobalVisibleRect(q)) b.setSourceRectHint(q);
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(auto);
        return b.build();
    }
    static boolean aVentana(PlayerActivity a) {
        if (Build.VERSION.SDK_INT < 26 || a.player == null || a.url == null) return false;
        try { a.hideOverlay(); return a.enterPictureInPictureMode(params(a, true)); } catch (RuntimeException e) { return false; }
    }
    /** Android 12+: al salir con el video andando, pasa solo a la ventana flotante. */
    static void pipAuto(PlayerActivity a) {
        if (Build.VERSION.SDK_INT < 31) return;
        boolean menu = a.home != null && a.home.getVisibility() == View.VISIBLE;
        try { a.setPictureInPictureParams(params(a, !menu && a.url != null && a.player != null && a.player.isPlaying())); } catch (RuntimeException ignored) { }
    }

    /**
     * Sombra bajo la hora y la batería donde el contenido pasa por detrás (Inicio y cartelera), para que se lean sobre
     * una carátula clara. Es un degradado fijo: no usa capas.
     */
    private static View velo(PlayerActivity a) {
        View v = new View(a);
        v.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { Ui.alpha(Ui.BG, 0xB3), Ui.alpha(Ui.BG, 0x73), Ui.alpha(Ui.BG, 0) }));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    // ---------------------------------------------------------------- portada, listas y ventanas en vertical

    /** Una sola vez, después de armar todo: cambia lo que en la tele va al costado por lo que va abajo. */
    static void pantallas(final PlayerActivity a) {
        ((FrameLayout.LayoutParams) a.toast.getLayoutParams()).gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        a.homeScroll.setVerticalFadingEdgeEnabled(false);
        a.pageTitle.setVisibility(View.VISIBLE);
        a.homeCard.setVisibility(View.GONE);
        ViewGroup cont = (ViewGroup) a.homeScroll.getParent();
        cont.addView(a.veloInicio = velo(a), cont.indexOfChild(a.homeScroll) + 1, new FrameLayout.LayoutParams(-1, 0, Gravity.TOP));
        ((ViewGroup) a.cine.view()).addView(a.veloCine = velo(a), new FrameLayout.LayoutParams(-1, 0, Gravity.TOP));
        // barra de abajo: píldora de vidrio con ícono y nombre
        a.rail.removeAllViews();
        a.rail.setOrientation(LinearLayout.HORIZONTAL);
        a.rail.setBackground(Ui.panel(32));
        a.rail.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(6));
        for (int i = 0; i < PlayerActivity.RAIL_TAB.length; i++) a.rail.addView(destino(a, i), new LinearLayout.LayoutParams(0, -1, 1));
        a.railTip.setVisibility(View.GONE);
        Avisos.programar(a);
        View g = Ui.icon(a, Ui.Icon.SETTINGS, Ui.ON_SURFACE, 22);
        g.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES); g.setContentDescription("Ajustes");
        Ui.presion(g, Ui.SECONDARY_CONTAINER, 24);
        g.setOnClickListener(v -> a.ajustes());
        ((FrameLayout) a.homeScroll.getParent()).addView(g, new FrameLayout.LayoutParams(a.dp(48), a.dp(48), Gravity.TOP | Gravity.END));
        a.engranaje = g;
        a.markTabs();
        medidas(a);
    }

    private static View destino(final PlayerActivity a, final int i) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER);
        View ic = Ui.icon(a, PlayerActivity.RAIL_ICON[i], Ui.ON_SURFACE_VARIANT, 22);
        l.addView(ic, new LinearLayout.LayoutParams(a.dp(26), a.dp(24)));
        TextView t = Ui.label(a, PlayerActivity.RAIL_NAME[i], 11, Ui.ON_SURFACE_VARIANT);
        t.setTypeface(Ui.medium); t.setIncludeFontPadding(false); t.setPadding(0, a.dp(4), 0, 0); t.setGravity(Gravity.CENTER); t.setSingleLine(true);
        l.addView(t, new LinearLayout.LayoutParams(-1, -2));
        l.setBackground(Ui.box(0, 26));
        l.setClickable(true); l.setFocusable(true);
        l.setContentDescription(PlayerActivity.RAIL_NAME[i]);
        Ui.hundir(l);
        a.railItems[i] = l; a.railIcons[i] = (Ui.Icon) ic.getTag(); l.setTag(t);
        l.setOnClickListener(v -> {
            int d = PlayerActivity.RAIL_TAB[i];
            if (d < 0) a.catalog.open(false);
            else if (d == a.tab) a.homeScroll.smoothScrollTo(0, 0);
            else a.selectTab(d, false);
        });
        return l;
    }

    static void marcar(PlayerActivity a, int i) {
        View it = a.railItems[i];
        boolean sel = PlayerActivity.RAIL_TAB[i] == a.tab;
        ((android.graphics.drawable.GradientDrawable) it.getBackground()).setColor(sel ? Ui.SECONDARY_CONTAINER : 0);
        a.railIcons[i].setColor(sel ? Ui.ON_SURFACE : Ui.ON_SURFACE_VARIANT);
        if (it.getTag() instanceof TextView) ((TextView) it.getTag()).setTextColor(sel ? Ui.ON_SURFACE : Ui.ON_SURFACE_VARIANT);
        it.setSelected(sel);
    }

    /** Alto que ocupa una cabecera con la letra que tenga puesta el celular. */
    static int alto(View v) { v.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); return v.getMeasuredHeight(); }

    private static void margen(View v, int l, int t, int r, int b) {
        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        if (m.leftMargin == l && m.topMargin == t && m.rightMargin == r && m.bottomMargin == b) return;
        m.setMargins(l, t, r, b); v.setLayoutParams(m);
    }

    /** Vuelve a calcular todo lo que depende del tamaño, el giro, la cámara, las barras y el teclado. */
    static void medidas(PlayerActivity a) {
        if (a.home == null || a.catalog == null || a.panel == null) return;
        boolean ancho = ancho(a);
        int abajo = Math.max(a.bB, a.dp(8));
        a.tactil.bordes(a.bL, a.bT, a.bR, a.bB);
        // portada
        margen((View) a.homeScroll.getParent(), a.bL, 0, a.bR, 0);
        margen(a.homeScroll, 0, 0, 0, 0);
        margen(a.pageTitle, a.dp(22), a.bT + a.dp(14), 0, 0);
        margen(a.engranaje, 0, a.bT + a.dp(4), a.dp(16), 0);
        for (View v : new View[] { a.veloInicio, a.veloCine }) if (v != null && v.getLayoutParams().height != a.bT + a.dp(20)) { v.getLayoutParams().height = a.bT + a.dp(20); v.requestLayout(); }
        a.homeScroll.inset = a.bT + a.dp(60);
        a.homeRows.setPadding(a.dp(12), a.bT + a.dp(56), 0, abajo + a.dp(96));
        FrameLayout.LayoutParams r = (FrameLayout.LayoutParams) a.rail.getLayoutParams();
        r.width = Math.min(a.dp(420), a.getResources().getDisplayMetrics().widthPixels - a.dp(32)); r.height = a.dp(66); r.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        r.setMargins(0, 0, 0, abajo + a.dp(6)); a.rail.setLayoutParams(r);
        margen(a.toast, a.dp(16), 0, a.dp(16), abajo + a.dp(ancho ? 24 : 88));
        // panel de opciones del video: al costado si está acostado, desde abajo si está de pie
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) a.panel.getLayoutParams();
        int alto = a.getResources().getDisplayMetrics().heightPixels;
        p.width = ancho ? a.dp(380) : -1; p.height = ancho ? -1 : Math.round(alto * 0.58f);
        p.gravity = ancho ? Gravity.END : Gravity.BOTTOM; a.sombraDelPanel(ancho);
        p.setMargins(a.dp(10), a.dp(12), a.dp(10) + (ancho ? a.bR : 0), ancho ? a.dp(12) : abajo + a.dp(6)); a.panel.setLayoutParams(p);
        FrameLayout.LayoutParams in = (FrameLayout.LayoutParams) a.infoView.getLayoutParams();
        in.gravity = Gravity.TOP | Gravity.START; in.setMargins(a.bL + a.dp(20), a.bT + a.dp(72), a.dp(20), 0); a.infoView.setLayoutParams(in);
        // ventanas: opciones desde abajo; escribir, arriba del teclado
        FrameLayout.LayoutParams s = (FrameLayout.LayoutParams) a.sheetBox.getLayoutParams();
        s.width = ancho ? a.dp(460) : -1; s.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        s.setMargins(a.dp(8), a.bT + a.dp(40), a.dp(8), abajo + a.dp(4)); a.sheetBox.setLayoutParams(s);
        for (View b : new View[] { a.askBox, a.addBox }) {
            FrameLayout.LayoutParams q = (FrameLayout.LayoutParams) b.getLayoutParams();
            q.width = ancho ? a.dp(520) : -1; q.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            q.setMargins(a.dp(12), a.bT + a.dp(ancho ? 8 : 90), a.dp(12), 0); b.setLayoutParams(q);
        }
        if (a.anime != null) a.anime.medidasMovil();
        a.catalog.medidasMovil(); a.cine.medidasMovil(); a.canalesMovil();
    }
}
