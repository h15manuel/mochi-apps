package com.casita.player;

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
import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Sistema de diseño de Mochi Player (Google TV + Material 3 Expressive, tema oscuro).
 * Todo color, tamaño de letra, espacio, radio, foco y animación sale de aquí; las pantallas no inventan los suyos.
 * Pensado para la TCL de 32 bits: nada de sombras reales ni desenfoques, solo superficies tonales y escalas.
 */
final class Ui {
    private Ui() { }

    // ---------------------------------------------------------------- color (esquema oscuro tonal, semilla lavanda)

    static final int PRIMARY = 0xFFD0BCFF, ON_PRIMARY = 0xFF381E72;
    static final int PRIMARY_CONTAINER = 0xFF4F378B, ON_PRIMARY_CONTAINER = 0xFFEADDFF;
    static final int SECONDARY_CONTAINER = 0xFF4A4458, ON_SECONDARY_CONTAINER = 0xFFE8DEF8;
    static final int TERTIARY = 0xFFEFB8C8;
    /** Superficies de menor a mayor elevación (en M3 la elevación es tono, no sombra). */
    static final int BG = 0xFF141218, SURFACE_LOW = 0xFF1D1B20, SURFACE = 0xFF211F26, SURFACE_HIGH = 0xFF2B2930, SURFACE_HIGHEST = 0xFF36343B;
    static final int ON_SURFACE = 0xFFE6E0E9, ON_SURFACE_VARIANT = 0xFFCAC4D0, OUTLINE = 0xFF938F99, OUTLINE_VARIANT = 0xFF49454F;
    /** Foco: superficie inversa (clara) con texto oscuro; se ve desde el sillón. */
    static final int INVERSE_SURFACE = 0xFFECE6F0, INVERSE_ON = 0xFF1D1B20;
    static final int SCRIM = 0xB3000000;
    /** Estados (en vivo, aviso, error, información, preventa). */
    static final int GREEN = 0xFFB7E4C0, PEACH = 0xFFFFD9B8, RED = 0xFFF2B8B5, BLUE = 0xFFB4CCFA, PINK = TERTIARY;

    static int alpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    // ---------------------------------------------------------------- tipografía (sp)

    static final float DISPLAY = 36, HEADLINE = 26, TITLE_L = 20, TITLE = 16, BODY = 14, LABEL = 13, CAPTION = 11;

    // ---------------------------------------------------------------- espacios, radios, áreas seguras (dp)

    static final int XS = 4, S = 8, M = 12, L = 16, XL = 24, XXL = 32;
    /** Área segura de la tele: 5 % del ancho (≈48 dp) y del alto (≈27 dp) en 16:9. */
    static final int SAFE_H = 48, SAFE_V = 27;
    static final int R_S = 8, R_M = 12, R_L = 16, R_XL = 28, R_FULL = 100;
    /** Ancho de la barra lateral (Navigation Rail). */
    static final int RAIL = 92;

    // ---------------------------------------------------------------- movimiento

    static final int SHORT = 150, MEDIUM = 260, LONG = 420;
    /** Muelle con un pequeño rebote (escala del foco). */
    static final TimeInterpolator SPRING = x -> (float) (1 - Math.exp(-7.5 * x) * Math.cos(7.0 * x));
    static final TimeInterpolator EMPHASIZED = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    /** Escalas del foco según el tamaño del elemento: lo chico crece más que lo grande. */
    static final float SCALE_CARD = 1.08f, SCALE_BUTTON = 1.06f, SCALE_ROW = 1.03f;

    // ---------------------------------------------------------------- tipos de letra

    static Typeface regular = Typeface.DEFAULT, medium = Typeface.DEFAULT_BOLD;
    static float density = 2f;
    private static boolean ready;

    static void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        if (ready) return;
        ready = true;
        regular = font("Google_Sans-400-100_0-0_0.ttf", Typeface.NORMAL);
        medium = font("Google_Sans-500-100_0-0_0.ttf", Typeface.BOLD);
    }

    private static Typeface font(String file, int style) {
        try { File f = new File("/system/fonts/" + file); if (f.canRead()) return Typeface.createFromFile(f); } catch (Exception ignored) { }
        return Typeface.create("sans-serif" + (style == Typeface.BOLD ? "-medium" : ""), Typeface.NORMAL);
    }

    static int dp(float v) { return Math.round(v * density); }

    // ---------------------------------------------------------------- piezas

    static GradientDrawable box(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius));
        return g;
    }

    /** Contenedor elevado (paneles, diálogos): tono más alto y borde sutil. */
    static GradientDrawable panel(float radius) {
        GradientDrawable g = box(alpha(SURFACE_HIGH, 0xF5), radius);
        g.setStroke(dp(1), OUTLINE_VARIANT);
        return g;
    }

    static TextView label(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color); t.setTypeface(regular);
        return t;
    }

    static TextView title(Context c, String s, float sp) {
        TextView t = label(c, s, sp, ON_SURFACE);
        t.setTypeface(medium); t.setIncludeFontPadding(false);
        return t;
    }

    /**
     * Foco expresivo: crece con muelle, el fondo pasa a superficie inversa, la forma se cierra (r1 → r2) y los textos
     * (y sus íconos) se invierten. Es la única forma de foco de la app: igual en botones, tarjetas, chips y filas.
     */
    static void focus(final View v, final GradientDrawable bg, final int normal, final float r1, final float r2, final float scale,
                      final TextView[] texts, final int[] colors) {
        v.setFocusable(true); v.setClickable(true);
        final int[] cur = { normal };
        final float[] curR = { dp(r1) };
        final ValueAnimator[] an = { null };
        final ArgbEvaluator ev = new ArgbEvaluator();
        v.setOnFocusChangeListener((view, has) -> {
            view.animate().scaleX(has ? scale : 1f).scaleY(has ? scale : 1f).translationZ(has ? dp(6) : 0)
                    .setDuration(has ? LONG : MEDIUM).setInterpolator(has ? SPRING : EMPHASIZED).start();
            if (an[0] != null) an[0].cancel();
            final int from = cur[0], to = has ? INVERSE_SURFACE : normal;
            final float fr = curR[0], tr = has ? dp(r2) : dp(r1);
            an[0] = ValueAnimator.ofFloat(0, 1);
            an[0].setDuration(MEDIUM - 20); an[0].setInterpolator(EMPHASIZED);
            an[0].addUpdateListener(a -> {
                float f = (float) a.getAnimatedValue();
                cur[0] = (int) ev.evaluate(f, from, to);
                curR[0] = fr + (tr - fr) * f;
                bg.setColor(cur[0]); bg.setCornerRadius(curR[0]);
                if (texts != null) for (int i = 0; i < texts.length; i++) {
                    int c = (int) ev.evaluate(f, has ? colors[i] : INVERSE_ON, has ? INVERSE_ON : colors[i]);
                    texts[i].setTextColor(c);
                    for (Drawable d : texts[i].getCompoundDrawables()) if (d instanceof Icon) ((Icon) d).setColor(c);
                }
            });
            an[0].start();
        });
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
        static final String HOME = "home", SEARCH = "search", TV = "tv", VIDEOS = "videos", ADD = "add", LIST = "list", STAR = "star",
                SETTINGS = "settings", REFRESH = "refresh", KEY = "key", LINK = "link", PASTE = "paste", CLEAN = "clean", MOVIE = "movie",
                FOLDER = "folder", PLAY = "play", INFO = "info", BACK = "back", SUBS = "subs", SPEED = "speed", FIT = "fit",
                STORAGE = "storage", LIVE = "live", HD = "hd", TICKET = "ticket", QR = "qr", CHECK = "check";
        private static final Map<String, Path[]> CACHE = new HashMap<>();
        /** Símbolos de texto que se dibujan como ícono vectorial. */
        private static final Map<String, String> ALIAS = new HashMap<>();
        static {
            String[][] a = { { "🔍", SEARCH }, { "＋", ADD }, { "+", ADD }, { "☰", LIST }, { "★", STAR }, { "⚙", SETTINGS }, { "↻", REFRESH },
                    { "🔑", KEY }, { "🔗", LINK }, { "📋", PASTE }, { "🧹", CLEAN }, { "🎬", MOVIE }, { "📁", FOLDER }, { "📺", TV },
                    { "▶", PLAY }, { "🎟", TICKET } };
            for (String[] p : a) ALIAS.put(p[0], p[1]);
        }

        static boolean has(String name) { return name != null && (ALIAS.containsKey(name) || build(name) != null); }

        final String name;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path[] paths;

        Icon(String name, int color) {
            this.name = ALIAS.containsKey(name) ? ALIAS.get(name) : name;
            paths = build(this.name);
            stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeWidth(2f);
            stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setStyle(Paint.Style.FILL);
            setColor(color);
        }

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
                case HOME:
                    poly(s, true, 4, 10.5f, 12, 4, 20, 10.5f, 20, 20, 14.5f, 20, 14.5f, 14.5f, 9.5f, 14.5f, 9.5f, 20, 4, 20);
                    break;
                case SEARCH:
                    s.addCircle(10.5f, 10.5f, 6, Path.Direction.CW); line(s, 15, 15, 20, 20);
                    break;
                case TV:
                    rr(s, 3, 5, 21, 17, 2.5f); line(s, 8, 20, 16, 20);
                    break;
                case VIDEOS:
                    line(s, 6, 3.5f, 18, 3.5f); rr(s, 3, 7, 21, 20.5f, 2.5f); poly(f, true, 10, 10.5f, 15, 13.75f, 10, 17);
                    break;
                case ADD:
                    line(s, 12, 5, 12, 19); line(s, 5, 12, 19, 12);
                    break;
                case LIST:
                    line(s, 9, 7, 20, 7); line(s, 9, 12, 20, 12); line(s, 9, 17, 20, 17);
                    f.addCircle(5, 7, 1.3f, Path.Direction.CW); f.addCircle(5, 12, 1.3f, Path.Direction.CW); f.addCircle(5, 17, 1.3f, Path.Direction.CW);
                    break;
                case STAR: {
                    float[] p = new float[20];
                    for (int i = 0; i < 10; i++) {
                        double ang = Math.toRadians(-90 + i * 36); float r = i % 2 == 0 ? 9 : 4;
                        p[i * 2] = 12 + (float) (Math.cos(ang) * r); p[i * 2 + 1] = 12.8f + (float) (Math.sin(ang) * r);
                    }
                    poly(s, true, p);
                    break;
                }
                case SETTINGS: {
                    float[] p = new float[64];
                    for (int i = 0; i < 8; i++) {
                        double a0 = Math.toRadians(i * 45);
                        double[] off = { -13, -7, 7, 13 }; float[] rad = { 6.8f, 9.3f, 9.3f, 6.8f };
                        for (int k = 0; k < 4; k++) {
                            double ang = a0 + Math.toRadians(off[k]);
                            p[(i * 4 + k) * 2] = 12 + (float) (Math.cos(ang) * rad[k]); p[(i * 4 + k) * 2 + 1] = 12 + (float) (Math.sin(ang) * rad[k]);
                        }
                    }
                    poly(s, true, p); s.addCircle(12, 12, 3, Path.Direction.CW);
                    break;
                }
                case REFRESH:
                    s.addArc(new RectF(5, 5, 19, 19), -60, 290); poly(s, false, 19.5f, 3.5f, 18.6f, 7.6f, 14.6f, 6.8f);
                    break;
                case KEY:
                    s.addCircle(7.5f, 12, 4, Path.Direction.CW); line(s, 11.5f, 12, 21, 12); line(s, 17, 12, 17, 15.5f); line(s, 20.5f, 12, 20.5f, 14.5f);
                    break;
                case LINK:
                    rr(s, 2.5f, 8, 11.5f, 16, 4); rr(s, 12.5f, 8, 21.5f, 16, 4); line(s, 8.5f, 12, 15.5f, 12);
                    break;
                case PASTE:
                    rr(s, 5, 4.5f, 19, 21, 2.5f); rr(s, 9, 2.5f, 15, 6.5f, 1.5f); line(s, 9, 12, 15, 12); line(s, 9, 16, 13, 16);
                    break;
                case CLEAN:
                    line(s, 4, 6.5f, 20, 6.5f); poly(s, false, 6, 6.5f, 7, 20.5f, 17, 20.5f, 18, 6.5f);
                    poly(s, false, 9.5f, 6.5f, 9.5f, 3.5f, 14.5f, 3.5f, 14.5f, 6.5f); line(s, 10, 10.5f, 10, 16.5f); line(s, 14, 10.5f, 14, 16.5f);
                    break;
                case MOVIE:
                    rr(s, 3, 4, 21, 20, 2.5f); line(s, 7.5f, 4, 7.5f, 20); line(s, 16.5f, 4, 16.5f, 20);
                    line(s, 3, 9.5f, 7.5f, 9.5f); line(s, 3, 14.5f, 7.5f, 14.5f); line(s, 16.5f, 9.5f, 21, 9.5f); line(s, 16.5f, 14.5f, 21, 14.5f);
                    break;
                case FOLDER:
                    poly(s, true, 3, 6, 9.5f, 6, 11.5f, 8.5f, 21, 8.5f, 21, 19, 3, 19);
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
                case STORAGE:
                    line(s, 12, 3.5f, 12, 14.5f); poly(s, false, 7.5f, 10, 12, 14.5f, 16.5f, 10); line(s, 5, 19.5f, 19, 19.5f);
                    break;
                case LIVE:
                    f.addCircle(12, 12, 2.4f, Path.Direction.CW);
                    s.addArc(new RectF(6.5f, 6.5f, 17.5f, 17.5f), -45, 90); s.addArc(new RectF(6.5f, 6.5f, 17.5f, 17.5f), 135, 90);
                    s.addArc(new RectF(2.5f, 2.5f, 21.5f, 21.5f), -45, 90); s.addArc(new RectF(2.5f, 2.5f, 21.5f, 21.5f), 135, 90);
                    break;
                case HD:
                    rr(s, 2.5f, 5, 21.5f, 19, 2.5f); line(s, 6.5f, 9, 6.5f, 15); line(s, 10, 9, 10, 15); line(s, 6.5f, 12, 10, 12);
                    poly(s, false, 13, 9, 15.5f, 9, 17.5f, 10.5f, 17.5f, 13.5f, 15.5f, 15, 13, 15); line(s, 13, 9, 13, 15);
                    break;
                case TICKET:
                    poly(s, true, 3, 6, 21, 6, 21, 10, 19.5f, 12, 21, 14, 21, 18, 3, 18, 3, 14, 4.5f, 12, 3, 10); line(s, 14, 8, 14, 16);
                    break;
                case QR:
                    rr(s, 3.5f, 3.5f, 10, 10, 1.5f); rr(s, 14, 3.5f, 20.5f, 10, 1.5f); rr(s, 3.5f, 14, 10, 20.5f, 1.5f);
                    f.addRect(14, 14, 16.5f, 16.5f, Path.Direction.CW); f.addRect(18, 18, 20.5f, 20.5f, Path.Direction.CW); f.addRect(14, 18.5f, 15.5f, 20.5f, Path.Direction.CW);
                    break;
                case CHECK:
                    poly(s, false, 5, 12.5f, 10, 17.5f, 19.5f, 7);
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

    /** Indicador de posición de un carrusel: puntos, y el actual se estira en una píldora. */
    static final class Dots extends View {
        int count, current;
        private static final ArgbEvaluator EV = new ArgbEvaluator();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float pos = -1;
        private ValueAnimator an;

        Dots(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

        void set(int n, int cur) {
            count = n;
            if (pos < 0 || n < 2) { current = cur; pos = cur; invalidate(); return; }
            if (an != null) an.cancel();
            final float from = pos;
            current = cur;
            an = ValueAnimator.ofFloat(from, cur);
            an.setDuration(MEDIUM); an.setInterpolator(EMPHASIZED);
            an.addUpdateListener(a -> { pos = (float) a.getAnimatedValue(); invalidate(); });
            an.start();
        }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(Math.max(1, count) * dp(14) + dp(16), dp(10)); }

        @Override protected void onDraw(Canvas cv) {
            if (count < 2) return;
            float r = dp(3.5f), gap = dp(14), y = getHeight() / 2f, x = r;
            for (int i = 0; i < count; i++) {
                float w = Math.max(0, 1 - Math.abs(pos - i));   // 1 en el actual
                p.setColor((int) EV.evaluate(w, alpha(ON_SURFACE, 0x66), PRIMARY));
                float ext = dp(16) * w;
                cv.drawRoundRect(x - r, y - r, x + r + ext, y + r, r, r, p);
                x += gap + ext;
            }
        }
    }
}
