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
import java.io.File;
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
    /** Celular: título de pantalla y título de fila (los de Mochy Music); en la tele son HEADLINE y TITLE. */
    static final float PAGINA_MOVIL = 30, FILA_MOVIL = 21;

    /** Título de una pantalla (Buscar, canales): una línea. */
    static void pagina(TextView t, boolean movil) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, movil ? PAGINA_MOVIL : HEADLINE);
        t.setTypeface(medium); t.setIncludeFontPadding(false); t.setLetterSpacing(-0.03f);
        t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    }

    /** Título de una fila o de un bloque dentro de una pantalla. */
    static void fila(TextView t, boolean movil) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, movil ? FILA_MOVIL : TITLE);
        t.setTextColor(movil ? ON_SURFACE : ON_IMAGE);
        t.setTypeface(medium); t.setIncludeFontPadding(false); t.setLetterSpacing(-0.02f);
        t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    }

    /** Nombre de la serie o película en su ficha: el mismo en anime, catálogo y cartelera. */
    static void ficha(TextView t, boolean movil) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, movil ? HEADLINE : DISPLAY);
        t.setTypeface(medium); t.setLetterSpacing(-0.02f); t.setLineSpacing(0, 0.92f);
        t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    }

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
    /** Carátulas, miniaturas y tarjetas: el mismo radio en todas las pantallas. */
    static final int R_CARD = 20;
    /** Alto de botones y campos: 44 en la tele; en el celular, 48 (lo mínimo cómodo para el dedo). */
    static final int BOTON = 44, TOQUE = 48;
    /** Espacio que deja a la izquierda la barra lateral (píldora flotante de 54 dp + márgenes). */
    static final int RAIL = 84;
    /** Alto del borde donde se desvanece lo que se desplaza (nunca un corte a plomo). */
    static final int FADE_EDGE = 28;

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

    // ---------------------------------------------------------------- listas y grillas que se desplazan

    /**
     * Grilla que se desplaza bajo una cabecera: lo que sube se desvanece en su borde y no se dibuja más arriba, aunque
     * sus contenedores no recorten (los botones de al lado crecen con el foco). A los costados deja aire para el anillo.
     * negro: el fondo es negro parejo (se pinta un degradado, sin capas); si detrás hay una imagen, borde transparente.
     */
    static void grilla(final android.widget.AbsListView g, boolean negro) {
        g.setVerticalFadingEdgeEnabled(true); g.setFadingEdgeLength(dp(FADE_EDGE));
        g.setCacheColorHint(negro ? BG : 0);   // con color, Android pinta el borde de ese color; con 0, lo hace transparente
        g.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v.getClipBounds() == null || r - l != or - ol || b - t != ob - ot) v.setClipBounds(new Rect(-dp(XL), 0, r - l + dp(XL), b - t));
        });
    }

    /** Aro de lo elegido en una grilla. radio: el de la forma que rodea (carátula sin caja: R_CARD + el relleno). */
    static GradientDrawable aro(float radio) {
        GradientDrawable g = box(0, radio);
        g.setStroke(dp(2.5f), INVERSE_SURFACE);
        return g;
    }

    /** Pone el aro en una grilla: solo se ve con el foco adentro (o al tocar), así nunca hay dos cosas marcadas a la vez. */
    static void aro(android.widget.GridView g, float radio) {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, aro(radio));
        s.addState(new int[]{android.R.attr.state_pressed}, aro(radio));
        s.addState(new int[0], new android.graphics.drawable.ColorDrawable(0));
        g.setSelector(s); g.setDrawSelectorOnTop(true);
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

    // ---------------------------------------------------------------- foco de carátula (anillo con separación)

    /**
     * Anillo de foco de las carátulas: se dibuja por fuera de la imagen con una separación oscura, así se ve también
     * sobre carátulas claras. Va de fondo de un marco con relleno = separación + grosor (ver {@link #ringFrame}).
     */
    static final class Ring extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float radius, width;
        private float amount;

        Ring(float radiusDp) {
            width = dp(2.5f);
            radius = dp(radiusDp) + dp(3) + width / 2;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width); p.setColor(INVERSE_SURFACE);
        }

        void set(float a) { amount = a; invalidateSelf(); }

        @Override public void draw(Canvas c) {
            if (amount < 0.01f) return;
            Rect b = getBounds();
            r.set(b.left + width / 2, b.top + width / 2, b.right - width / 2, b.bottom - width / 2);
            p.setAlpha(Math.round(255 * Math.min(1f, amount)));
            c.drawRoundRect(r, radius, radius, p);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Separación entre la imagen y el anillo + grosor del anillo (dp). */
    static final float RING_PAD = 5.5f;

    /** Marco que envuelve la imagen de una carátula y lleva su anillo de foco. */
    static android.widget.FrameLayout ringFrame(Context c, Ring ring) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(c);
        int p = dp(RING_PAD);
        f.setPadding(p, p, p, p);
        f.setBackground(ring);
        f.setClipChildren(false); f.setClipToPadding(false);
        return f;
    }

    /** Foco de carátula: crece con muelle firme y aparece el anillo; los textos de abajo no se invierten. */
    static void cardFocus(final View v, final Ring ring, final float scale) {
        v.setFocusable(true); v.setClickable(true);
        final ValueAnimator[] an = { null };
        final float[] cur = { 0 };
        v.setOnFocusChangeListener((view, has) -> {
            view.animate().scaleX(has ? scale : 1f).scaleY(has ? scale : 1f)
                    .setDuration(has ? LONG : MEDIUM).setInterpolator(has ? SPRING : EASE).start();
            if (an[0] != null) an[0].cancel();
            an[0] = ValueAnimator.ofFloat(cur[0], has ? 1f : 0f);
            an[0].setDuration(has ? MEDIUM : SHORT); an[0].setInterpolator(EASE);
            an[0].addUpdateListener(a -> { cur[0] = (float) a.getAnimatedValue(); ring.set(cur[0]); });
            an[0].start();
        });
    }

    // ---------------------------------------------------------------- movimiento de páginas y filas

    /** Una fila o tarjeta que sube y aparece la primera vez que se muestra (nunca más en la misma visita). */
    static void reveal(View v, int delayMs) {
        v.animate().cancel();
        v.setAlpha(0f); v.setTranslationY(dp(28));
        v.animate().alpha(1f).translationY(0).setStartDelay(delayMs).setDuration(REVEAL).setInterpolator(EASE)
                .withEndAction(() -> v.animate().setStartDelay(0)).start();
    }

    /** Una página que entra: aparece y crece apenas desde el 96 %. */
    static void pageIn(View v) {
        v.animate().cancel();
        v.setAlpha(0f); v.setScaleX(0.96f); v.setScaleY(0.96f);
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(LONG).setInterpolator(EASE).start();
    }

    // ---------------------------------------------------------------- desenfoque (barato, sin RenderEffect)

    /**
     * Desenfoque de caja en 3 pasadas (se parece a un gaussiano) sobre una imagen YA achicada. Pensado para imágenes
     * de unos 200 px de ancho: en la TCL tarda unos pocos milisegundos. Devuelve una copia ARGB_8888.
     */
    static android.graphics.Bitmap blur(android.graphics.Bitmap src, int radius) {
        android.graphics.Bitmap b = src.copy(android.graphics.Bitmap.Config.ARGB_8888, true);
        if (b == null) return null;
        int w = b.getWidth(), hh = b.getHeight();
        int[] px = new int[w * hh], tmp = new int[w * hh];
        b.getPixels(px, 0, w, 0, 0, w, hh);
        for (int pass = 0; pass < 3; pass++) {
            boxH(px, tmp, w, hh, radius);
            boxV(tmp, px, w, hh, radius);
        }
        b.setPixels(px, 0, w, 0, 0, w, hh);
        return b;
    }

    private static void boxH(int[] in, int[] out, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, a = 0, rr = 0, g = 0, bb = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[row + Math.max(0, Math.min(w - 1, i))];
                a += c >>> 24; rr += (c >> 16) & 255; g += (c >> 8) & 255; bb += c & 255;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = ((a / div) << 24) | ((rr / div) << 16) | ((g / div) << 8) | (bb / div);
                int c1 = in[row + Math.min(w - 1, x + r + 1)], c0 = in[row + Math.max(0, x - r)];
                a += (c1 >>> 24) - (c0 >>> 24); rr += ((c1 >> 16) & 255) - ((c0 >> 16) & 255);
                g += ((c1 >> 8) & 255) - ((c0 >> 8) & 255); bb += (c1 & 255) - (c0 & 255);
            }
        }
    }

    private static void boxV(int[] in, int[] out, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int x = 0; x < w; x++) {
            int a = 0, rr = 0, g = 0, bb = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[Math.max(0, Math.min(h - 1, i)) * w + x];
                a += c >>> 24; rr += (c >> 16) & 255; g += (c >> 8) & 255; bb += c & 255;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = ((a / div) << 24) | ((rr / div) << 16) | ((g / div) << 8) | (bb / div);
                int c1 = in[Math.min(h - 1, y + r + 1) * w + x], c0 = in[Math.max(0, y - r) * w + x];
                a += (c1 >>> 24) - (c0 >>> 24); rr += ((c1 >> 16) & 255) - ((c0 >> 16) & 255);
                g += ((c1 >> 8) & 255) - ((c0 >> 8) & 255); bb += (c1 & 255) - (c0 & 255);
            }
        }
    }

    /**
     * Foto achicada de lo que se ve en una vista (para el vidrio esmerilado detrás de las ventanas), ya desenfocada.
     * null si la vista no tiene tamaño o no hay memoria.
     */
    static android.graphics.Bitmap frosted(View v) {
        int w = v.getWidth(), hh = v.getHeight();
        if (w <= 0 || hh <= 0) return null;
        try {
            float k = 200f / w;
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(200, Math.max(1, Math.round(hh * k)), android.graphics.Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(BG);
            c.scale(k, k);
            v.draw(c);
            android.graphics.Bitmap out = blur(b, 4);
            b.recycle();
            return out;
        } catch (Throwable e) { return null; }
    }

    // ---------------------------------------------------------------- íconos vectoriales (rejilla de 24, trazo 2)

    /** Íconos dibujados con trazos al estilo Material Symbols (redondeados); se tiñen con setColor. */
    static final class Icon extends Drawable {
        static final String HOME = "home", SEARCH = "search", TV = "tv", VIDEOS = "videos", ADD = "add", LIST = "list", STAR = "star",
                SETTINGS = "settings", REFRESH = "refresh", KEY = "key", LINK = "link", PASTE = "paste", CLEAN = "clean", MOVIE = "movie",
                FOLDER = "folder", PLAY = "play", INFO = "info", BACK = "back", SUBS = "subs", SPEED = "speed", FIT = "fit",
                STORAGE = "storage", LIVE = "live", HD = "hd", TICKET = "ticket", QR = "qr", CHECK = "check", CHEVRON = "chevron",
                PAUSE = "pause", NEXT = "next", PREV = "prev", REW = "rew10", FWD = "fwd10", PIP = "pip", LOCK = "lock", ROTATE = "rotate", MORE = "more",
                VOLUME = "volume", SUN = "sun", CLOSE = "close";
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

        String name;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Path[] paths;

        Icon(String name, int color) {
            this.name = ALIAS.containsKey(name) ? ALIAS.get(name) : name;
            paths = build(this.name);
            stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeWidth(2f);
            stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setStyle(Paint.Style.FILL);
            setColor(color);
        }

        void setName(String n) { name = ALIAS.containsKey(n) ? ALIAS.get(n) : n; paths = build(name); invalidateSelf(); }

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
                case CHEVRON:
                    poly(s, false, 9.5f, 6, 15.5f, 12, 9.5f, 18);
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
