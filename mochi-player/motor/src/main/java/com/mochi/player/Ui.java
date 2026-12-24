package com.mochi.player;

import android.animation.ArgbEvaluator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;

/**
 * Sistema de diseño de Mochi Player (Google TV, tema oscuro), con el lenguaje visual de Mochy Music para la tele
 * (github.com/realidkroo/mochy-music, GPL-3.0; solo la idea visual, el código es propio): fondo negro, tarjetas casi
 * negras, grises para lo secundario, foco blanco (anillo con separación en carátulas, inversión en botones), fondo
 * grande que se funde y desenfoque barato (imagen achicada y difuminada, sin RenderEffect: la TCL es Android 11).
 * Todo color, tamaño de letra, espacio, radio, foco y animación sale de aquí; las pantallas no inventan los suyos.
 */
final class Ui {
    private Ui() { }

    // ---------------------------------------------------------------- color (los de Theme.kt de la app: vidrio y sakura)

    /** Principal: blanco lechoso (acciones, puntos). ACCENT: el sakura de «lo actual» (progreso, horarios, elegido): Pal.Sakura. */
    static final int PRIMARY = 0xFFF5F5F7, ON_PRIMARY = 0xFF000000, ACCENT = 0xFFF7CFE0;
    static final int PRIMARY_CONTAINER = 0xFF2C2C31, ON_PRIMARY_CONTAINER = 0xFFFFFFFF;
    /** Píldora tonal: blanco al 14 % (sobre el fondo o una imagen se ve como vidrio). */
    static final int SECONDARY_CONTAINER = 0x24FFFFFF, ON_SECONDARY_CONTAINER = 0xFFFFFFFF;
    /** Botón principal en reposo: blanco al 30 %; con foco pasa a blanco lleno. */
    static final int BRIGHT = 0x4DFFFFFF;
    static final int TERTIARY = 0xFFEFB8C8;
    /** Superficies opacas de menor a mayor elevación (Pal.Bg y las de AppTheme). */
    static final int BG = 0xFF000000, SURFACE_LOW = 0xFF111113, SURFACE = 0xFF141416, SURFACE_HIGH = 0xFF1F1F23, SURFACE_HIGHEST = 0xFF2C2C31;
    /** Fila de un panel o una ventana: blanco al 9 %, para que el vidrio de atrás se siga notando (Pal.CardStrong). */
    static final int FILA = 0x17FFFFFF;
    static final int ON_SURFACE = 0xFFF5F5F7, ON_SURFACE_VARIANT = 0xFFA6A6AE, OUTLINE = 0xFF77777F, OUTLINE_VARIANT = 0xFF2C2C31;
    /** Texto secundario sobre una imagen de fondo (destacado, fichas) y títulos de fila: más claro, para que se lea. */
    static final int ON_IMAGE = 0xFFE4E4EA;
    /** Vidrio de la barra y los paneles: gris oscuro, como las barras de la app. Se nota el video y el texto se lee; sin desenfoque en vivo. */
    static final int GLASS = 0xE0141416, GLASS_EDGE = 0x14FFFFFF;
    /** Foco: vidrio claro con aro (elegidoFondo y focusRing de la app); se ve desde el sillón. */
    static final int FOCO = 0x4DFFFFFF;
    /** Avisos breves y la oferta de saltar: claros con letra oscura, para que se vean sobre cualquier escena. */
    static final int INVERSE_SURFACE = 0xFFF5F5F7, INVERSE_ON = 0xFF000000;
    static final int SCRIM = 0xB3000000;
    /** Estados (en vivo, aviso, error, información, preventa). */
    static final int GREEN = 0xFFB7E4C0, PEACH = 0xFFFFD9B8, RED = 0xFFF2B8B5, BLUE = 0xFFB4CCFA, PINK = TERTIARY;

    static int alpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    // ---------------------------------------------------------------- tipografía (sp)

    static final float DISPLAY = 36, HEADLINE = 26, TITLE_L = 20, TITLE = 16, BODY = 14, LABEL = 13, CAPTION = 12;

    /** Campo para escribir: píldora con el mismo alto que los botones y borde blanco con el foco. */
    static void campo(final TextView e, boolean movil) {
        e.setSingleLine(true); e.setTextColor(ON_SURFACE); e.setHintTextColor(ON_SURFACE_VARIANT); e.setTypeface(regular);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, BODY + 1);
        e.setGravity(android.view.Gravity.CENTER_VERTICAL);
        e.setMinHeight(dp(movil ? TOQUE : BOTON)); e.setPadding(dp(L), dp(S), dp(L), dp(S));
        final GradientDrawable bg = box(SURFACE_HIGH, R_FULL);
        e.setBackground(bg);
        e.setOnFocusChangeListener((v, has) -> bg.setStroke(has ? dp(2) : 0, INVERSE_SURFACE));
    }

    // ---------------------------------------------------------------- espacios, radios, áreas seguras (dp)

    static final int XS = 4, S = 8, M = 12, L = 16, XL = 24, XXL = 32;
    /** Área segura de la tele: 5 % del ancho (≈48 dp) y del alto (≈27 dp) en 16:9. */
    static final int SAFE_H = 48, SAFE_V = 27;
    static final int R_S = 8, R_M = 12, R_L = 16, R_XL = 28, R_FULL = 100;
    /** Alto de botones y campos: 44 en la tele; en el celular, 48 (lo mínimo cómodo para el dedo). */
    static final int BOTON = 44, TOQUE = 48;

    // ---------------------------------------------------------------- movimiento

    static final int SHORT = 150, MEDIUM = 260, LONG = 420, REVEAL = 520, FADE = 700;
    /** Muelle firme, casi sin rebote (el foco se asienta rápido, como un control remoto bien hecho). */
    static final TimeInterpolator SPRING = x -> (float) (1 - Math.exp(-8.0 * x) * Math.cos(5.0 * x));
    /** La única curva de la tele: sale rápido y aterriza largo y suave. */
    static final TimeInterpolator EASE = new PathInterpolator(0.2f, 0f, 0f, 1f);
    static final TimeInterpolator EMPHASIZED = EASE;
    /** Escalas del foco: carátulas 6 %, botones y píldoras 8 %, filas de una lista apenas. */
    static final float SCALE_CARD = 1.06f, SCALE_BUTTON = 1.08f, SCALE_ROW = 1.02f;

    // ---------------------------------------------------------------- tipos de letra

    static Typeface regular = Typeface.DEFAULT, medium = Typeface.DEFAULT_BOLD;
    static float density = 2f;
    private static boolean ready;

    static void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        if (ready) return;
        ready = true;
        regular = redonda(c, 500, Typeface.DEFAULT);
        medium = redonda(c, 700, Typeface.DEFAULT_BOLD);
    }

    /** Quicksand, la misma letra que las pantallas de la app (assets/fuentes). Si el aparato no la abre, la del sistema. */
    private static Typeface redonda(Context c, int peso, Typeface si) {
        try {
            Typeface t = new Typeface.Builder(c.getAssets(), "fuentes/Quicksand.ttf").setFontVariationSettings("'wght' " + peso).setWeight(peso).build();
            return t == null ? si : t;
        } catch (RuntimeException e) { return si; }
    }

    static int dp(float v) { return Math.round(v * density); }

    // ---------------------------------------------------------------- piezas

    static GradientDrawable box(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius));
        return g;
    }

    /** Contenedor flotante (paneles, ventanas, barra): el vidrio de Guide con borde fino. */
    static GradientDrawable panel(float radius) {
        GradientDrawable g = box(GLASS, radius);
        g.setStroke(dp(1), GLASS_EDGE);
        return g;
    }

    static TextView label(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color); t.setTypeface(regular);
        return t;
    }

    static TextView title(Context c, String s, float sp) {
        TextView t = label(c, s, sp, ON_SURFACE);
        t.setTypeface(medium); t.setIncludeFontPadding(false); t.setLetterSpacing(-0.02f);
        return t;
    }

    /**
     * Foco expresivo: crece con muelle, el fondo pasa a vidrio claro con aro, la forma se cierra (r1 → r2) y los textos
     * (y sus íconos) quedan en el claro de lectura. Es la única forma de foco de la app: botones, tarjetas, chips y filas.
     */
    static void focus(final View v, final GradientDrawable bg, final int normal, final float r1, final float r2, final float scale,
                      final TextView[] texts, final int[] colors) {
        v.setFocusable(true); v.setClickable(true);
        final int[] cur = { normal };
        final float[] curR = { dp(r1) };
        final ValueAnimator[] an = { null };
        final ArgbEvaluator ev = new ArgbEvaluator();
        v.setOnFocusChangeListener((view, has) -> {
            view.animate().scaleX(has ? scale : 1f).scaleY(has ? scale : 1f)
                    .setDuration(has ? LONG : MEDIUM).setInterpolator(has ? SPRING : EASE).start();
            if (an[0] != null) an[0].cancel();
            bg.setStroke(has ? dp(2.5f) : 0, ON_SURFACE);
            final int from = cur[0], to = has ? FOCO : normal;
            final float fr = curR[0], tr = has ? dp(r2) : dp(r1);
            an[0] = ValueAnimator.ofFloat(0, 1);
            an[0].setDuration(MEDIUM - 20); an[0].setInterpolator(EMPHASIZED);
            an[0].addUpdateListener(a -> {
                float f = (float) a.getAnimatedValue();
                cur[0] = (int) ev.evaluate(f, from, to);
                curR[0] = fr + (tr - fr) * f;
                bg.setColor(cur[0]); bg.setCornerRadius(curR[0]);
                if (texts != null) for (int i = 0; i < texts.length; i++) {
                    int c = (int) ev.evaluate(f, has ? colors[i] : ON_SURFACE, has ? ON_SURFACE : colors[i]);
                    texts[i].setTextColor(c);
                    for (Drawable d : texts[i].getCompoundDrawables()) if (d instanceof Icon) ((Icon) d).setColor(c);
                }
            });
            an[0].start();
        });
    }

    /**
     * Lista de opciones dentro de una ventana o panel: se desvanece en los bordes, no pasa sobre el título, y la fila
     * elegida puede crecer sin que se le corten los costados. El padre de sv tiene que recortar (lo normal).
     */
    static void opciones(android.widget.ScrollView sv, android.widget.LinearLayout lista) {
        sv.setVerticalScrollBarEnabled(false); sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setVerticalFadingEdgeEnabled(true); sv.setFadingEdgeLength(dp(XL));
        lista.setOrientation(android.widget.LinearLayout.VERTICAL);
        lista.setPadding(dp(XS + 1), dp(2), dp(XS + 1), dp(2));
        lista.setClipChildren(false); lista.setClipToPadding(false);
    }

    /** Ícono a la izquierda de un texto (botones con ícono + etiqueta). */
    static void lead(TextView t, String icon, float sizeDp) {
        if (!Icon.has(icon)) return;
        Icon d = new Icon(icon, t.getCurrentTextColor());
        int s = dp(sizeDp);
        d.setBounds(0, 0, s, s);
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(dp(S));
    }

    // ---------------------------------------------------------------- íconos vectoriales (rejilla de 24, trazo 2)

    /** Íconos dibujados con trazos al estilo Material Symbols (redondeados); se tiñen con setColor. */
    static final class Icon extends Drawable {
        static final String TV = "tv", LIST = "list", REFRESH = "refresh", PLAY = "play", INFO = "info", BACK = "back",
                SUBS = "subs", SPEED = "speed", FIT = "fit", LIVE = "live", CHECK = "check", PAUSE = "pause", NEXT = "next",
                PREV = "prev", REW = "rew10", FWD = "fwd10", PIP = "pip", LOCK = "lock", ROTATE = "rotate", MORE = "more",
                VOLUME = "volume", SUN = "sun", CLOSE = "close";
        private static final Map<String, Path[]> CACHE = new HashMap<>();
        static boolean has(String name) { return name != null && build(name) != null; }

        String name;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Path[] paths;

        Icon(String name, int color) {
            this.name = name;
            paths = build(this.name);
            stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeWidth(2f);
            stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setStyle(Paint.Style.FILL);
            setColor(color);
        }

        void setName(String n) { name = n; paths = build(name); invalidateSelf(); }

        void setColor(int c) {
            if (stroke.getColor() == c) return;
            stroke.setColor(c); fill.setColor(c);
            invalidateSelf();
        }

        @Override public void draw(Canvas cv) {
            if (paths == null) return;
            Rect b = getBounds();
            int sv = cv.save();
            cv.translate(b.left, b.top);
            cv.scale(b.width() / 24f, b.height() / 24f);
            if (paths[0] != null) cv.drawPath(paths[0], stroke);
            if (paths.length > 1 && paths[1] != null) cv.drawPath(paths[1], fill);
            cv.restoreToCount(sv);
        }

        @Override public int getIntrinsicWidth() { return dp(24); }
        @Override public int getIntrinsicHeight() { return dp(24); }
        @Override public void setAlpha(int a) { stroke.setAlpha(a); fill.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); fill.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        /** [0] trazos, [1] rellenos. Se arman una sola vez por nombre. */
        private static synchronized Path[] build(String n) {
            if (n == null) return null;
            if (CACHE.containsKey(n)) return CACHE.get(n);
            Path s = new Path(), f = new Path();
            switch (n) {
                case TV:
                    rr(s, 3, 5, 21, 17, 2.5f); line(s, 8, 20, 16, 20);
                    break;
                case LIST:
                    line(s, 9, 7, 20, 7); line(s, 9, 12, 20, 12); line(s, 9, 17, 20, 17);
                    f.addCircle(5, 7, 1.3f, Path.Direction.CW); f.addCircle(5, 12, 1.3f, Path.Direction.CW); f.addCircle(5, 17, 1.3f, Path.Direction.CW);
                    break;
                case REFRESH:
                    s.addArc(new RectF(5, 5, 19, 19), -60, 290); poly(s, false, 19.5f, 3.5f, 18.6f, 7.6f, 14.6f, 6.8f);
                    break;
                case PLAY:
                    poly(f, true, 7.5f, 4.5f, 19.5f, 12, 7.5f, 19.5f);
                    break;
                case INFO:
                    s.addCircle(12, 12, 9, Path.Direction.CW); line(s, 12, 11, 12, 16.5f); f.addCircle(12, 7.8f, 1.3f, Path.Direction.CW);
                    break;
                case BACK:
                    line(s, 19, 12, 5, 12); poly(s, false, 11, 6, 5, 12, 11, 18);
                    break;
                case SUBS:
                    rr(s, 3, 5, 21, 19, 2.5f); line(s, 6.5f, 12, 10, 12); line(s, 12.5f, 12, 17.5f, 12); line(s, 6.5f, 15.5f, 14, 15.5f); line(s, 16, 15.5f, 17.5f, 15.5f);
                    break;
                case SPEED:
                    s.addArc(new RectF(3, 5, 21, 23), 180, 180); line(s, 12, 14, 16.5f, 9); f.addCircle(12, 14, 1.6f, Path.Direction.CW);
                    break;
                case FIT:
                    rr(s, 3, 5, 21, 19, 2.5f); poly(s, false, 7, 11, 7, 8.5f, 9.5f, 8.5f); poly(s, false, 14.5f, 15.5f, 17, 15.5f, 17, 13);
                    break;
                case LIVE:
                    f.addCircle(12, 12, 2.4f, Path.Direction.CW);
                    s.addArc(new RectF(6.5f, 6.5f, 17.5f, 17.5f), -45, 90); s.addArc(new RectF(6.5f, 6.5f, 17.5f, 17.5f), 135, 90);
                    s.addArc(new RectF(2.5f, 2.5f, 21.5f, 21.5f), -45, 90); s.addArc(new RectF(2.5f, 2.5f, 21.5f, 21.5f), 135, 90);
                    break;
                case CHECK:
                    poly(s, false, 5, 12.5f, 10, 17.5f, 19.5f, 7);
                    break;
                case PAUSE:
                    f.addRoundRect(new RectF(6, 4.5f, 10.2f, 19.5f), 1.4f, 1.4f, Path.Direction.CW); f.addRoundRect(new RectF(13.8f, 4.5f, 18, 19.5f), 1.4f, 1.4f, Path.Direction.CW);
                    break;
                case NEXT:
                    poly(f, true, 5, 5, 15, 12, 5, 19); f.addRoundRect(new RectF(16.5f, 5, 19, 19), 1, 1, Path.Direction.CW);
                    break;
                case PREV:
                    poly(f, true, 19, 5, 9, 12, 19, 19); f.addRoundRect(new RectF(5, 5, 7.5f, 19), 1, 1, Path.Direction.CW);
                    break;
                case REW:
                    s.addArc(new RectF(4, 4.5f, 20, 20.5f), -100, -285); poly(s, false, 13.5f, 1.6f, 10, 4.6f, 13.2f, 7.8f);
                    break;
                case FWD:
                    s.addArc(new RectF(4, 4.5f, 20, 20.5f), -80, 285); poly(s, false, 10.5f, 1.6f, 14, 4.6f, 10.8f, 7.8f);
                    break;
                case PIP:
                    rr(s, 3, 5, 21, 19, 2.5f); f.addRoundRect(new RectF(11.5f, 11.5f, 18.5f, 16.5f), 1, 1, Path.Direction.CW);
                    break;
                case LOCK:
                    rr(s, 5, 10.5f, 19, 20.5f, 2.5f); s.addArc(new RectF(8, 3.5f, 16, 11.5f), 180, 180); line(s, 8, 7.5f, 8, 10.5f); line(s, 16, 7.5f, 16, 10.5f);
                    break;
                case ROTATE:
                    rr(s, 8, 5.5f, 16, 18.5f, 2); s.addArc(new RectF(2, 2, 22, 22), 200, 50); s.addArc(new RectF(2, 2, 22, 22), 20, 50);
                    break;
                case MORE:
                    f.addCircle(12, 5.5f, 1.8f, Path.Direction.CW); f.addCircle(12, 12, 1.8f, Path.Direction.CW); f.addCircle(12, 18.5f, 1.8f, Path.Direction.CW);
                    break;
                case VOLUME:
                    poly(f, true, 4, 9.5f, 7.5f, 9.5f, 12, 5.5f, 12, 18.5f, 7.5f, 14.5f, 4, 14.5f); s.addArc(new RectF(9, 7.5f, 18, 16.5f), -50, 100);
                    break;
                case SUN:
                    s.addCircle(12, 12, 4, Path.Direction.CW);
                    for (int i = 0; i < 8; i++) { double g = Math.toRadians(i * 45); line(s, 12 + (float) Math.cos(g) * 7, 12 + (float) Math.sin(g) * 7, 12 + (float) Math.cos(g) * 9.5f, 12 + (float) Math.sin(g) * 9.5f); }
                    break;
                case CLOSE:
                    line(s, 6, 6, 18, 18); line(s, 18, 6, 6, 18);
                    break;
                default:
                    CACHE.put(n, null);
                    return null;
            }
            Path[] r = { s.isEmpty() ? null : s, f.isEmpty() ? null : f };
            CACHE.put(n, r);
            return r;
        }

        private static void line(Path p, float x1, float y1, float x2, float y2) { p.moveTo(x1, y1); p.lineTo(x2, y2); }

        private static void rr(Path p, float l, float t, float r, float b, float rad) { p.addRoundRect(new RectF(l, t, r, b), rad, rad, Path.Direction.CW); }

        private static void poly(Path p, boolean close, float... xy) {
            p.moveTo(xy[0], xy[1]);
            for (int i = 2; i + 1 < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
            if (close) p.close();
        }
    }

    /** Celular: fondo y respuesta al toque (se hunde un poco y vuelve con muelle). fondo 0 = sin fondo. */
    static void presion(final View v, int fondo, float radio) {
        GradientDrawable forma = box(0xFFFFFFFF, radio);
        v.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), fondo == 0 ? null : box(fondo, radio), forma));
        v.setClickable(true); v.setFocusable(true);
        hundir(v);
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    static void hundir(final View v) {
        v.setOnTouchListener((x, e) -> {
            int m = e.getActionMasked();
            if (m == android.view.MotionEvent.ACTION_DOWN) v.animate().scaleX(0.95f).scaleY(0.95f).setStartDelay(0).setDuration(90).setInterpolator(EASE).start();
            else if (m == android.view.MotionEvent.ACTION_UP || m == android.view.MotionEvent.ACTION_CANCEL) v.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(LONG).setInterpolator(SPRING).start();
            return false;
        });
    }
    static void cambiarIcono(View v, String n) { if (v.getTag() instanceof Icon) { ((Icon) v.getTag()).setName(n); v.invalidate(); } }

    /** Vista de ícono suelto (tarjetas de acción, barra lateral). */
    static View icon(Context c, String name, int color, final int sizeDp) {
        final Icon d = new Icon(name, color);
        View v = new View(c) {
            @Override protected void onDraw(Canvas cv) {
                int s = Math.min(Math.min(getWidth(), getHeight()), dp(sizeDp));
                int l = (getWidth() - s) / 2, t = (getHeight() - s) / 2;
                d.setBounds(l, t, l + s, t + s);
                d.draw(cv);
            }

            @Override protected boolean verifyDrawable(Drawable who) { return who == d || super.verifyDrawable(who); }
        };
        d.setCallback(v);
        v.setTag(d);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

}
