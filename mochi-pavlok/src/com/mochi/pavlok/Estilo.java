package com.mochi.pavlok;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;

/** El lenguaje visual de Mochy: negro puro, grises neutros, letra del sistema en SemiBold, esquinas grandes. */
public class Estilo {
    static final int FONDO = Color.BLACK, TARJETA = 0xFF141416, HUB = 0xFF222225, SUB = 0xFF282830,
        DIVISOR = 0xFF232326, TEXTO2 = 0xFF9A9AA0, ATRAS = 0xFF5E5E62, CIRCULO = 0xFFD6D6DA, VERDE = 0xFF4ADE80;
    private static Typeface semi, negrita, mono;

    static float dp(Context c, float v) { return v * c.getResources().getDisplayMetrics().density; }
    static int dpi(Context c, float v) { return Math.round(dp(c, v)); }

    static Typeface letra(int peso) {
        if (semi == null) {
            File f = new File("/system/fonts/OneUISans-VF.ttf");
            try {
                if (f.exists()) {
                    semi = new Typeface.Builder(f).setFontVariationSettings("'wght' 600").build();
                    negrita = new Typeface.Builder(f).setFontVariationSettings("'wght' 750").build();
                }
            } catch (Throwable t) { semi = null; }
            if (semi == null) { semi = Typeface.create("sans-serif-medium", Typeface.NORMAL); negrita = Typeface.DEFAULT_BOLD; }
            mono = Typeface.MONOSPACE;
        }
        return peso >= 700 ? negrita : peso == 0 ? mono : semi;
    }

    static TextView texto(Context c, String s, float sp, int color, int peso) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setTypeface(letra(peso));
        t.setLetterSpacing(peso == 0 ? 0.02f : -0.04f);
        t.setIncludeFontPadding(false);
        return t;
    }

    static GradientDrawable fondo(int color, float radio) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(radio); return g;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lpMargen(Context c, int arriba, int lados) {
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dpi(c, arriba); p.leftMargin = p.rightMargin = dpi(c, lados); return p;
    }

    /** Al apretar se encoge un poco y rebota al soltar, como en Mochy. */
    static void presionable(View v) {
        v.setOnTouchListener((vista, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN)
                vista.animate().scaleX(0.97f).scaleY(0.97f).setDuration(120).setInterpolator(new DecelerateInterpolator()).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                vista.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(2.2f)).start();
            return false;
        });
    }

    /** Aparece subiendo y desvaneciéndose, escalonado. */
    static void aparecer(View v, int orden) {
        v.setAlpha(0f); v.setTranslationY(dp(v.getContext(), 18));
        v.animate().alpha(1f).translationY(0).setStartDelay(40L * orden).setDuration(420)
            .setInterpolator(new DecelerateInterpolator(2f)).start();
    }

    /** Ícono oscuro dentro de un círculo gris claro (filas de grupos). */
    static View iconoCirculo(Context c, int res, boolean claro) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(fondo(claro ? CIRCULO : 0xFF2C2C30, dp(c, 20)));
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setColorFilter(claro ? 0xFF111114 : Color.WHITE);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dpi(c, 22), dpi(c, 22), Gravity.CENTER);
        f.addView(i, p);
        f.setLayoutParams(new LinearLayout.LayoutParams(dpi(c, 40), dpi(c, 40)));
        return f;
    }

    /** Interruptor de Mochy: carril gris con bola blanca (encendido) o carril oscuro con borde y bola gris. */
    static class Interruptor extends View {
        boolean on; float pos; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Interruptor(Context c, boolean inicial) { super(c); on = inicial; pos = on ? 1 : 0; }
        void poner(boolean v, boolean animar) {
            on = v;
            if (!animar) { pos = on ? 1 : 0; invalidate(); return; }
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(pos, on ? 1 : 0);
            a.setDuration(260); a.setInterpolator(new OvershootInterpolator(1.4f));
            a.addUpdateListener(an -> { pos = (float) an.getAnimatedValue(); invalidate(); });
            a.start();
        }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(dpi(getContext(), 52), dpi(getContext(), 32)); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = h / 2f, b = dp(getContext(), 1.5f);
            RectF carril = new RectF(b, b, w - b, h - b);
            p.setStyle(Paint.Style.FILL);
            p.setColor(blend(0xFF1A1A1D, 0xFF6B6B70, Math.max(0, Math.min(1, pos))));
            cv.drawRoundRect(carril, r, r, p);
            if (pos < 0.5f) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(b); p.setColor(0xFF3A3A3F); cv.drawRoundRect(carril, r, r, p); p.setStyle(Paint.Style.FILL); }
            float bola = r - dp(getContext(), 5);
            float cx = r + (w - 2 * r) * pos;
            p.setColor(blend(0xFF6E6E74, Color.WHITE, Math.max(0, Math.min(1, pos))));
            cv.drawCircle(cx, h / 2f, bola, p);
        }
        static int blend(int a, int b, float t) {
            int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
            return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
        }
    }

    /** Botón Atrás redondo gris de 40 dp. */
    static View botonAtras(Context c, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(fondo(ATRAS, dp(c, 20)));
        ImageView i = new ImageView(c); i.setImageResource(R.drawable.ic_atras); i.setColorFilter(Color.WHITE);
        f.addView(i, new FrameLayout.LayoutParams(dpi(c, 22), dpi(c, 22), Gravity.CENTER));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dpi(c, 40), dpi(c, 40));
        p.leftMargin = dpi(c, 20); p.topMargin = dpi(c, 12);
        f.setLayoutParams(p);
        f.setOnClickListener(l); presionable(f);
        return f;
    }
}
