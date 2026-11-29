package com.casita.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;
import java.io.InputStream;

/** Airi, la compañera del Panel Casita, en versión reproductor: reacciona a lo que pasa con el video. */
final class Airi extends View {
    // filas del atlas (8x11 celdas de 192x208, pies en y≈202)
    static final int IDLE = 0, RUN_R = 1, RUN_L = 2, WAVE = 3, JUMP = 4, FAILED = 5, WAITING = 6, WORK = 7, REVIEW = 8;
    static final int[] FRAMES = {6, 8, 8, 4, 5, 8, 6, 6, 6, 8};
    static final int[] FPS = {6, 10, 10, 6, 8, 8, 6, 8, 6, 1};
    static final int CW = 192, CH = 208, BASE = 202;

    final Handler h = new Handler(Looper.getMainLooper());
    final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    final Paint bubbleBg = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    final TextPaint bubbleText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final Rect src = new Rect();
    final RectF dst = new RectF(), tmp = new RectF();
    final float bigScale;
    float scale;
    /** En la franja de abajo (portada, IPTV, catálogo, cine) es más chica y camina siguiendo el foco. */
    void setSmall(boolean small) {
        float s = small ? dp(92) / (float) CH : bigScale;
        if (s != scale) { scale = s; layout = null; invalidate(); }
    }
    volatile Bitmap atlas;
    int anim = IDLE, after = IDLE;
    boolean once;
    long animStart, sayStart, sayUntil;
    String say;
    /** Posición horizontal (centro, px): cx actual, tx a donde va corriendo. -1 = su rincón de siempre. */
    float cx = -1, tx = -1;
    long lastDraw;

    /** Corre hasta x (px, centro). x < 0: vuelve a su rincón. */
    void moveTo(float x) { tx = x; invalidate(); }
    /** Se coloca de inmediato, sin correr. */
    void placeAt(float x) { tx = x; cx = -1; invalidate(); }
    boolean moving() { return cx >= 0 && tx >= 0 && Math.abs(tx - cx) > 1.5f; }
    StaticLayout layout;

    Airi(Context c, Typeface tf) {
        super(c);
        bigScale = 1.15f * c.getResources().getDisplayMetrics().heightPixels / 1080f;
        scale = bigScale;
        bubbleBg.setColor(0xF02B2930);
        bubbleText.setColor(0xFFE6E1E5);
        bubbleText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15, getResources().getDisplayMetrics()));
        if (tf != null) bubbleText.setTypeface(tf);
        shadow.setColor(0x44000000);
        new Thread(() -> {
            try (InputStream in = c.getAssets().open("airi.webp")) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inScaled = false;
                final Bitmap bm = BitmapFactory.decodeStream(in, null, o);
                h.post(() -> { atlas = bm; invalidate(); });
            } catch (Throwable ignored) { }
        }, "airi-decode").start();
    }

    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    /** Animación en bucle, o una sola vez y después la que se indique. */
    void play(int a, boolean playOnce, int then) {
        if (anim == a && once == playOnce) { after = then; return; }
        anim = a; once = playOnce; after = then; animStart = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Globo de texto. ms <= 0: se queda hasta que se cambie o se llame a hush(). */
    void say(String s, long ms) {
        long now = SystemClock.uptimeMillis();
        if (s == null) { hush(); return; }
        if (!s.equals(say)) { say = s; layout = null; sayStart = now; }
        sayUntil = ms <= 0 ? Long.MAX_VALUE / 2 : now + ms;
        invalidate();
    }

    void hush() {
        long now = SystemClock.uptimeMillis();
        if (say != null && sayUntil > now) sayUntil = now;
        invalidate();
    }

    boolean talking() { return say != null && SystemClock.uptimeMillis() < sayUntil; }

    @Override protected void onDraw(Canvas c) {
        Bitmap bm = atlas;
        if (bm == null || getVisibility() != VISIBLE) return;
        long now = SystemClock.uptimeMillis();
        int n = FRAMES[anim];
        int f = (int) ((now - animStart) * FPS[anim] / 1000);
        if (once && f >= n) { anim = after; once = false; animStart = now; f = 0; n = FRAMES[anim]; }
        int col = f % n;
        int cw = bm.getWidth() / 8, ch = bm.getHeight() / 11;
        float w = CW * scale, hh = CH * scale;
        float corner = dp(24) + w / 2;
        float goal = tx < 0 ? corner : Math.max(w / 2, Math.min(getWidth() - w / 2, tx));
        if (cx < 0) cx = goal;
        long dt = Math.min(50, Math.max(0, now - lastDraw));
        lastDraw = now;
        int row = anim;
        boolean run = Math.abs(goal - cx) > 1.5f;
        if (run) {
            float step = dp(620) * dt / 1000f, d = goal - cx;
            row = d > 0 ? RUN_R : RUN_L;
            cx += Math.signum(d) * Math.min(step, Math.abs(d));
            col = (int) (now * FPS[row] / 1000) % FRAMES[row];
        }
        src.set(col * cw, row * ch, col * cw + cw, row * ch + ch);
        float x = cx, feetY = getHeight() - dp(14);
        float jump = 0;
        if (anim == JUMP && !run) {
            float p = Math.min(1f, (now - animStart) / (FRAMES[JUMP] * 1000f / FPS[JUMP]));
            jump = (float) Math.sin(p * Math.PI) * dp(24);
        }
        float left = x - w / 2, top = feetY - BASE * scale - jump;
        float sw = w * 0.42f * (1 - jump / dp(60));
        tmp.set(x - sw / 2, feetY - dp(5), x + sw / 2, feetY + dp(5));
        c.drawOval(tmp, shadow);
        dst.set(left, top, left + w, top + hh);
        c.drawBitmap(bm, src, dst, paint);

        boolean fading = false;
        if (say != null) {
            if (now > sayUntil + 250) { say = null; layout = null; }
            else {
                float a = now < sayStart + 200 ? (now - sayStart) / 200f : now > sayUntil ? 1 - (now - sayUntil) / 250f : 1f;
                a = Math.max(0, Math.min(1, a));
                fading = a < 1f;
                float pad = dp(16), padV = dp(11);
                // el globo va a la derecha; si no cabe (Airi cerca del borde), a la izquierda
                float rightSpace = getWidth() - (x + w * 0.22f);
                boolean leftSide = rightSpace < dp(280) && x > rightSpace;
                int maxW = (int) Math.max(dp(120), (leftSide ? x - w * 0.22f : rightSpace) - 2 * pad - dp(8));
                if (layout == null) {
                    float widest = 0;
                    for (String line : say.split("\n")) widest = Math.max(widest, bubbleText.measureText(line));
                    layout = new StaticLayout(say, bubbleText, Math.max(1, (int) Math.ceil(Math.min(maxW, widest))), Layout.Alignment.ALIGN_NORMAL, 1.15f, 0, false);
                }
                float lw = 0;
                for (int i = 0; i < layout.getLineCount(); i++) lw = Math.max(lw, layout.getLineWidth(i));
                float bw = lw + 2 * pad, bh = layout.getHeight() + 2 * padV;
                float bx = leftSide ? x - w * 0.22f - bw : x + w * 0.22f, by = Math.max(dp(2), top + dp(34) - bh) - (1 - a) * dp(8);
                bubbleBg.setAlpha((int) (240 * a));
                bubbleText.setAlpha((int) (255 * a));
                float r = Math.min(bh / 2, dp(22));
                tmp.set(bx, by, bx + bw, by + bh);
                c.drawRoundRect(tmp, r, r, bubbleBg);
                if (leftSide) tmp.set(bx + bw - dp(16), by + bh - dp(9), bx + bw - dp(2), by + bh + dp(5));
                else tmp.set(bx + dp(2), by + bh - dp(9), bx + dp(16), by + bh + dp(5));
                c.drawOval(tmp, bubbleBg);
                c.save();
                c.translate(bx + pad, by + padV);
                layout.draw(c);
                c.restore();
            }
        }
        if (anim == JUMP || fading || run) postInvalidateOnAnimation();
        else postInvalidateDelayed(Math.max(16, 1000 / Math.max(2, FPS[anim])));
    }
}
