package com.mochi.player;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * Fondo grande del inicio, al estilo de la tele de Mochy Music: la imagen de lo elegido queda anclada arriba a la
 * derecha y se funde por la izquierda y por abajo (nunca se ve dónde empieza). Debajo, toda la pantalla toma un brillo
 * muy desenfocado de la misma imagen, que sigue ahí aunque bajes por las filas.
 *
 * Para la TCL (32 bits, Android 11): las máscaras se calculan una sola vez por imagen, a media resolución, en otro
 * hilo; el desenfoque es una imagen de 64 px difuminada y estirada. Al cambiar de imagen se funden en 700 ms.
 */
final class Backdrop extends View {
    /** Imagen nítida ya enmascarada (media resolución) y el brillo desenfocado, de la actual y la anterior. */
    private Bitmap sharp, glow, oldSharp, oldGlow;
    /** Alto de la imagen nítida respecto de la pantalla (el resto es brillo). */
    static final float TALL = 0.8f;
    /** Fuerza del brillo de fondo: bien notorio, que la pantalla tome el color de la película. */
    static final float GLOW = 0.8f;
    private float mix = 1f, sink;
    private String want;
    private ValueAnimator fade;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint();
    private final Rect src = new Rect(), dst = new Rect();
    private final Handler main = new Handler(Looper.getMainLooper());
    private int shadeW, shadeH;
    private LinearGradient left, top;

    Backdrop(Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);
    }

    /** Cuánto se bajó por las filas (px): la imagen nítida se hunde y se apaga; el brillo se queda. */
    void setScrolled(int y) {
        float s = Math.max(0f, Math.min(1f, y / (float) Math.max(1, getHeight() / 2)));
        if (s == sink) return;
        sink = s;
        invalidate();
    }

    /** Pone otra imagen (url de TMDB o Muvix) o null para dejar solo negro. Si llega otra antes, gana la última. */
    void show(final String url, final int max) {
        if (url == null ? want == null : url.equals(want)) return;
        want = url;
        if (url == null) { swap(null, null); return; }
        final int w = getWidth() > 0 ? getWidth() : Ui.dp(960), hh = Math.round((getHeight() > 0 ? getHeight() : Ui.dp(540)) * TALL);
        final Context app = getContext().getApplicationContext();
        Images.pool.execute(() -> {
            Bitmap b = Images.get(app, url, max);
            if (b == null || !url.equals(want)) return;
            final Bitmap s = masked(b, w, hh), g = glowOf(b);
            main.post(() -> { if (url.equals(want)) swap(s, g); });
        });
    }

    private void swap(Bitmap s, Bitmap g) {
        if (fade != null) fade.cancel();
        oldSharp = sharp; oldGlow = glow;
        sharp = s; glow = g;
        mix = 0f;
        fade = ValueAnimator.ofFloat(0f, 1f);
        fade.setDuration(Ui.FADE); fade.setInterpolator(Ui.EASE);
        fade.addUpdateListener(a -> { mix = (float) a.getAnimatedValue(); invalidate(); });
        fade.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { oldSharp = null; oldGlow = null; }
        });
        fade.start();
    }

    /** La imagen recortada al 82 % derecho, con sus bordes izquierdo e inferior fundidos (a media resolución). */
    private static Bitmap masked(Bitmap b, int viewW, int viewH) {
        try {
            int w = Math.max(2, Math.round(viewW * 0.82f / 2)), hh = Math.max(2, viewH / 2);
            Bitmap out = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            // recorte centrado a lo ancho, pegado arriba (las caras suelen estar arriba)
            float k = Math.max(w / (float) b.getWidth(), hh / (float) b.getHeight());
            int sw = Math.round(w / k), sh = Math.round(hh / k);
            int sx = (b.getWidth() - sw) / 2;
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(b, new Rect(sx, 0, sx + sw, sh), new Rect(0, 0, w, hh), p);
            Paint m = new Paint();
            m.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            m.setShader(new LinearGradient(0, 0, w * 0.5f, 0, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hh, m);
            m.setShader(new LinearGradient(0, hh * 0.45f, 0, hh, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hh, m);
            return out;
        } catch (Throwable e) { return null; }
    }

    /** Brillo: la imagen achicada a 64 px y muy difuminada. */
    private static Bitmap glowOf(Bitmap b) {
        try {
            int w = 64, hh = Math.max(2, Math.round(64f * b.getHeight() / b.getWidth()));
            Bitmap s = Bitmap.createScaledBitmap(b, w, hh, true);
            Bitmap g = Ui.blur(s, 6);
            if (s != b) s.recycle();
            return g;
        } catch (Throwable e) { return null; }
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), hh = getHeight();
        // brillo de fondo (toda la pantalla, tenue)
        drawGlow(c, oldGlow, (1f - mix) * GLOW, w, hh);
        drawGlow(c, glow, mix * GLOW, w, hh);
        // imagen nítida anclada arriba a la derecha; se hunde al bajar
        float a = Math.max(0f, 1f - sink * 1.4f);
        if (a > 0.01f) {
            int sw = Math.round(w * 0.82f);
            int ty = Math.round(-sink * hh * 0.3f);
            dst.set(w - sw, ty, w, Math.round(hh * TALL) + ty);
            drawBmp(c, oldSharp, (1f - mix) * a);
            drawBmp(c, sharp, mix * a);
        }
        // sombra donde van las letras (izquierda) y bajo la cabecera (arriba)
        if (shadeW != w || shadeH != hh) {
            shadeW = w; shadeH = hh;
            // de pie (celular) las letras van sobre la imagen: más oscuro, y a todo el ancho, para que se lean con fondos claros
            left = hh > w ? new LinearGradient(0, 0, w, 0, 0xB8000000, 0x59000000, Shader.TileMode.CLAMP)
                    : new LinearGradient(0, 0, w * 0.45f, 0, 0x8C000000, 0x00000000, Shader.TileMode.CLAMP);
            top = new LinearGradient(0, 0, 0, hh * 0.22f, 0x80000000, 0x00000000, Shader.TileMode.CLAMP);
        }
        shade.setShader(left); c.drawRect(0, 0, w, hh, shade);
        shade.setShader(top); c.drawRect(0, 0, w, hh, shade);
    }

    private void drawGlow(Canvas c, Bitmap g, float alpha, int w, int hh) {
        if (g == null || alpha < 0.01f) return;
        src.set(0, 0, g.getWidth(), g.getHeight());
        // cubre toda la pantalla manteniendo la proporción
        float k = Math.max(w / (float) g.getWidth(), hh / (float) g.getHeight());
        int dw = Math.round(g.getWidth() * k), dh = Math.round(g.getHeight() * k);
        Rect d = new Rect((w - dw) / 2, (hh - dh) / 2, (w + dw) / 2, (hh + dh) / 2);
        paint.setAlpha(Math.round(255 * alpha));
        c.drawBitmap(g, src, d, paint);
    }

    private void drawBmp(Canvas c, Bitmap b, float alpha) {
        if (b == null || alpha < 0.01f) return;
        src.set(0, 0, b.getWidth(), b.getHeight());
        paint.setAlpha(Math.round(255 * alpha));
        c.drawBitmap(b, src, dst, paint);
    }
}
