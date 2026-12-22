package com.mochi.player;

import android.content.Context;
import android.graphics.Bitmap;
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
import java.util.Random;

/**
 * Airi en Mochi Player, con el mismo motor que en Mochi Home: camina sobre la pantalla con pasos de verdad (acelera,
 * frena, los pies no patinan), mira lo que tienes seleccionado (16 direcciones), reacciona cuando el foco se queda
 * quieto un momento y, si nadie la ocupa, hace cosas por su cuenta (patrulla, se asoma, gira, se estira, cuenta algo).
 *
 * Regla de Mochi Player: NUNCA tapa lo seleccionado. Si su cuerpo queda encima, camina a un costado; si el globo
 * quedaría encima, lo pone al otro lado o espera.
 *
 * Es una capa transparente a pantalla completa, sin foco ni toques. Dos modos:
 * - pantallas (inicio, IPTV, catálogo, cine): tamaño normal, se pasea y conversa;
 * - con un video: más grande, en su rincón, solo habla de lo que pasa con el video.
 */
final class Airi extends View {
    // filas del atlas (8x11 celdas de 192x208, pies en y≈202); 9 y 10: mirar en 16 direcciones
    static final int IDLE = 0, RUN_R = 1, RUN_L = 2, WAVE = 3, JUMP = 4, FAILED = 5, WAITING = 6, WORK = 7, REVIEW = 8, LOOK = 9;
    static final int[] FRAMES = {6, 8, 8, 4, 5, 8, 6, 6, 6, 8};
    static final int[] FPS = {6, 10, 10, 6, 8, 8, 6, 8, 6, 1};
    static final int CW = 192, CH = 208, BASE = 202;
    static final float STRIDE = 16f;

    /** Algo que contar cuando no hay nada que hacer (lo da la app: cartelera, estrenos, consejos). */
    interface Ideas { String tip(); }

    final Handler h = new Handler(Looper.getMainLooper());
    final Random rnd = new Random();
    final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    final Paint bubbleBg = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    final TextPaint bubbleText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final Rect src = new Rect();
    final RectF dst = new RectF(), tmp = new RectF(), body = new RectF(), bubble = new RectF();
    volatile Bitmap atlas;
    final float browseScale, watchScale;
    float scale;
    boolean browse = true;
    Ideas ideas;

    // animación y marcha
    int anim = IDLE, afterOnce = IDLE, lookDir = 4, lookTarget = 4, queuedAnim = -1;
    boolean once, queuedOnce, forceWalk;
    long animStart, lastStep, lastTurn, nextIdea;
    float x = -1, targetX = Float.NaN, vel, vmax, phase;
    Runnable arrive;

    // lo seleccionado (en coordenadas de esta vista)
    RectF focus;
    long focusAt;

    // globo
    String say;
    StaticLayout layout;
    int layoutW;
    long sayStart, sayUntil;
    String pendingNote;

    Airi(Context c, Typeface tf) {
        super(c);
        float k = c.getResources().getDisplayMetrics().heightPixels / 1080f;
        browseScale = 0.95f * k;
        watchScale = 1.15f * k;
        scale = browseScale;
        bubbleBg.setColor(Ui.alpha(Ui.SURFACE_HIGH, 0xF0));
        bubbleText.setColor(Ui.ON_SURFACE);
        bubbleText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14, getResources().getDisplayMetrics()));
        if (tf != null) bubbleText.setTypeface(tf);
        shadow.setColor(0x38000000);
        setFocusable(false); setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        toque = SystemClock.uptimeMillis();
        scheduleIdea(5000);
    }

    // ------------------------------------------------------------------ modos (los elige AiriGuia)

    /** «Sin Airi»: no hay figura ni ideas, pero lo que pasa con el video se sigue avisando en el globo. */
    boolean soloGlobo;
    void soloGlobo(boolean b) {
        soloGlobo = b;
        if (b) { atlas = null; pedido++; targetX = Float.NaN; }   // suelta los 14 MB de la hoja
        layout = null; invalidate();
    }

    private int pedido;
    /** Lee la hoja con ese look, en segundo plano. La anterior se suelta antes: nunca hay dos en memoria. */
    void cargar(final int look) {
        atlas = null;
        final int n = ++pedido; final Context c = getContext().getApplicationContext();
        new Thread(() -> {
            Bitmap b = null;
            try { b = AiriLooks.hoja(c, look); } catch (Throwable ignored) { }
            final Bitmap bm = b;
            h.post(() -> { if (n == pedido) { atlas = bm; invalidate(); } });
        }, "airi-decode").start();
    }

    // ------------------------------------------------------------------ descansar

    static final long SUENO = 4 * 60_000L;
    private long toque; private boolean dormida;
    /** Alguien tocó algo. true = estaba dormida y se despertó. */
    boolean despierta() {
        toque = SystemClock.uptimeMillis();
        if (!dormida) return false;
        dormida = false; scheduleIdea(9000); invalidate();
        return browse && isShown();
    }

    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    float spriteW() { return CW * scale; }
    float minX() { return dp(24) + spriteW() * 0.4f; }
    float maxX() { return Math.max(minX(), getWidth() - dp(24) - spriteW() * 0.4f); }
    float feetY() { return getHeight() - dp(browse ? 10 : 18); }
    float headY() { return feetY() - 170 * scale; }

    // ------------------------------------------------------------------ lo que usa la app

    /** Pantallas (true) o video (false). */
    void setBrowse(boolean b) {
        if (b == browse) return;
        browse = b; dormida = false;
        scale = b ? browseScale : watchScale;
        layout = null;
        if (!b) { focus = null; pendingNote = null; h.removeCallbacks(noteRun); }
        invalidate();
    }

    /** Animación en bucle, o una sola vez y después la indicada. Caminando, se guarda para cuando llegue. */
    void play(int a, boolean playOnce, int then) {
        if (!Float.isNaN(targetX) && a != RUN_R && a != RUN_L && a != IDLE) { queuedAnim = a; queuedOnce = playOnce; return; }
        if (anim == a && once == playOnce) { afterOnce = then; return; }
        anim = a; once = playOnce; afterOnce = then; animStart = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Habla ya (estado del video, avisos). ms <= 0: hasta que se cambie o se llame a hush(). */
    void say(String s, long ms) {
        if (s == null) { hush(); return; }
        long now = SystemClock.uptimeMillis();
        if (!s.equals(say)) { say = s; layout = null; sayStart = now; }
        sayUntil = ms <= 0 ? Long.MAX_VALUE / 2 : now + ms;
        scheduleIdea(9000);
        invalidate();
    }

    /** Comentario sobre lo seleccionado: espera a que el foco se quede quieto (0,65 s) para no hablar en cada tecla. */
    void note(String s) {
        if (s == null) return;
        pendingNote = s;
        h.removeCallbacks(noteRun);
        h.postDelayed(noteRun, 650);
    }

    final Runnable noteRun = () -> {
        String s = pendingNote;
        pendingNote = null;
        if (s != null) say(s, 3800);
    };

    void hush() {
        long now = SystemClock.uptimeMillis();
        if (say != null && sayUntil > now) sayUntil = now;
        pendingNote = null;
        h.removeCallbacks(noteRun);
        invalidate();
    }

    boolean talking() { return say != null && SystemClock.uptimeMillis() < sayUntil; }
    boolean moving() { return !Float.isNaN(targetX); }

    /** Camina hasta x (centro de los pies). x < 0: a su rincón. */
    void moveTo(float px) { walkTo(px < 0 ? minX() : px, null); }

    /** Se coloca de inmediato. */
    void placeAt(float px) { x = px < 0 ? minX() : Math.max(minX(), Math.min(maxX(), px)); targetX = Float.NaN; invalidate(); }

    /** Lo seleccionado cambió (rectángulo en coordenadas de esta vista, o null). Lo mira y se aparta si lo tapa. */
    void setFocus(RectF r) {
        focus = r == null ? null : new RectF(r);
        focusAt = SystemClock.uptimeMillis();
        if (focus == null || !browse) return;
        // después de cambiar de foco, un rato sin ideas propias
        scheduleIdea(7000);
        if (covers(x)) walkTo(safeX(x), () -> lookAtFocus(2500));
        else lookAtFocus(2600);
        invalidate();
    }

    // ------------------------------------------------------------------ no tapar lo seleccionado

    /** ¿Su cuerpo, parada en px, tapa lo seleccionado? */
    boolean covers(float px) {
        if (focus == null || getWidth() == 0) return false;
        float w = spriteW();
        body.set(px - w * 0.33f, feetY() - BASE * scale * 0.95f, px + w * 0.33f, feetY());
        return RectF.intersects(body, grown(focus, dp(10)));
    }

    RectF grown(RectF r, float m) { return new RectF(r.left - m, r.top - m, r.right + m, r.bottom + m); }

    /** El lugar libre más cercano a px (a un costado de lo seleccionado). */
    float safeX(float px) {
        px = Math.max(minX(), Math.min(maxX(), px));
        if (!covers(px)) return px;
        float w = spriteW(), gap = dp(18);
        float left = focus.left - w * 0.33f - gap, right = focus.right + w * 0.33f + gap;
        boolean okL = left >= minX() && !covers(left), okR = right <= maxX() && !covers(right);
        if (okL && okR) return Math.abs(left - px) <= Math.abs(right - px) ? left : right;
        if (okL) return left;
        if (okR) return right;
        return px < getWidth() / 2f ? minX() : maxX();
    }

    void lookAtFocus(long ms) {
        if (focus == null) return;
        look(dirTo(focus.centerX() - x, focus.centerY() - headY()), ms);
    }

    static int dirTo(float dx, float dy) {
        double a = Math.toDegrees(Math.atan2(dx, -dy));
        if (a < 0) a += 360;
        return (int) Math.round(a / 22.5) % 16;
    }

    // ------------------------------------------------------------------ marcha y gestos (como en Mochi Home)

    void walkTo(float tx, Runnable onArrive) { go(tx, onArrive, false); }
    void runTo(float tx, Runnable onArrive) { go(tx, onArrive, true); }

    void go(float tx, Runnable onArrive, boolean hurry) {
        if (getWidth() == 0) { x = tx; if (onArrive != null) onArrive.run(); return; }
        tx = Math.max(minX(), Math.min(maxX(), tx));
        if (x < 0) x = tx;
        if (soloGlobo) { x = tx; targetX = Float.NaN; invalidate(); if (onArrive != null) onArrive.run(); return; }
        arrive = onArrive;
        if (Math.abs(tx - x) < dp(6)) { targetX = Float.NaN; if (onArrive != null) onArrive.run(); return; }
        boolean wasMoving = !Float.isNaN(targetX) && Math.signum(targetX - x) == Math.signum(tx - x);
        targetX = tx;
        boolean run = hurry || (!forceWalk && Math.abs(tx - x) > (maxX() - minX()) * 0.45f);
        forceWalk = false;
        vmax = STRIDE * scale * (run ? 13f : 7f);
        if (!wasMoving) { vel = 0; phase = 0; }
        h.removeCallbacks(backToIdle);
        anim = tx > x ? RUN_R : RUN_L;
        once = false;
        animStart = SystemClock.uptimeMillis();
        lastStep = animStart;
        invalidate();
    }

    void look(int dir, long ms) {
        if (!Float.isNaN(targetX)) return;          // mientras camina, mira el camino
        if (anim != LOOK && anim != IDLE) return;   // no corta un gesto
        if (anim != LOOK) lookDir = dir;
        lookTarget = dir;
        anim = LOOK; once = false;
        animStart = SystemClock.uptimeMillis();
        h.removeCallbacks(backToIdle);
        h.postDelayed(backToIdle, ms);
        invalidate();
    }

    final Runnable backToIdle = () -> { if (anim == LOOK) play(IDLE, false, IDLE); };

    void scheduleIdea(long base) { nextIdea = SystemClock.uptimeMillis() + base + rnd.nextInt(5000); }

    boolean free() { return Float.isNaN(targetX) && !talking(); }

    /** Lo que hace por su cuenta en las pantallas (con el video se queda tranquila). */
    void idea() {
        if (!browse || soloGlobo || !free() || !isShown()) { scheduleIdea(15000); return; }
        int r = rnd.nextInt(12);
        if (r < 3 && ideas != null) {                       // cuenta algo útil: cartelera, estrenos, consejos
            String t = ideas.tip();
            if (t != null) { play(REVIEW, true, IDLE); say(t, 5500); scheduleIdea(12000); return; }
        }
        if (r < 6) lookAtFocus(2600);
        else if (r < 7) play(JUMP, true, IDLE);
        else if (r < 8) patrol();
        else if (r < 9) peek();
        else if (r < 10) twirl();
        else if (r < 11) stretch();
        else play(REVIEW, true, IDLE);
        scheduleIdea(6000);
    }

    /** Va hacia un lado, mira para los dos lados y vuelve. */
    void patrol() {
        final float back = x;
        float to = safeX(x < getWidth() / 2f ? minX() : maxX());
        walkTo(to, () -> {
            look(x < getWidth() / 2f ? 12 : 4, 1200);
            h.postDelayed(() -> { if (free()) look(x < getWidth() / 2f ? 4 : 12, 1200); }, 1300);
            h.postDelayed(() -> { if (Float.isNaN(targetX)) { forceWalk = true; walkTo(safeX(back), null); } }, 2700);
        });
        scheduleIdea(8000);
    }

    /** Se acerca a lo seleccionado (sin taparlo), lo mira de cerca y vuelve. */
    void peek() {
        if (focus == null) { twirl(); return; }
        final float back = x;
        float to = safeX(focus.centerX());
        walkTo(to, () -> {
            lookAtFocus(1800);
            h.postDelayed(() -> { if (Float.isNaN(targetX)) { forceWalk = true; walkTo(safeX(back), null); } }, 2100);
        });
        scheduleIdea(8000);
    }

    /** Gira la cabeza dando la vuelta y termina con un saltito. */
    void twirl() {
        final int[] dirs = {4, 8, 12, 0, 4};
        for (int i = 0; i < dirs.length; i++) {
            final int d = dirs[i];
            h.postDelayed(() -> { if (Float.isNaN(targetX)) look(d, 700); }, i * 450L);
        }
        h.postDelayed(() -> { if (Float.isNaN(targetX)) play(JUMP, true, IDLE); }, dirs.length * 450L + 200);
        scheduleIdea(6500);
    }

    /** Se despereza: espera, salta y saluda. */
    void stretch() {
        play(WAITING, true, IDLE);
        h.postDelayed(() -> { if (Float.isNaN(targetX)) play(JUMP, true, WAVE); }, 1300);
        scheduleIdea(6500);
    }

    // ------------------------------------------------------------------ dibujo

    private void figura(Canvas c, Bitmap bm, int row, int col, float top, float alto, float w, float sombra) {
        int cw = bm.getWidth() / 8, ch = bm.getHeight() / 11;
        float feet = feetY();
        tmp.set(x - sombra / 2, feet - dp(5), x + sombra / 2, feet + dp(5));
        c.drawOval(tmp, shadow);
        src.set(col * cw, row * ch, col * cw + cw, row * ch + ch);
        dst.set(x - w / 2, top, x + w / 2, top + alto);
        c.drawBitmap(bm, src, dst, paint);
    }

    /** Dormida de pie: ojos cerrados (cuadro 3 de IDLE) y unas zetas. Sin animación: no pide volver a dibujar. */
    private void dormir(Canvas c, Bitmap bm) {
        dormida = true;
        float w = CW * scale, top = feetY() - BASE * scale;
        figura(c, bm, IDLE, 3, top, CH * scale, w, w * 0.42f);
        RectF f = focus == null ? null : grown(focus, dp(6));
        float zx = x + w * 0.24f, zy = top + dp(26);
        tmp.set(zx, zy - dp(34), zx + dp(34), zy + dp(4));
        if (f != null && RectF.intersects(tmp, f)) return;   // ni las zetas tapan lo elegido
        float t = bubbleText.getTextSize();
        bubbleText.setAlpha(190);
        for (int i = 0; i < 3; i++) { bubbleText.setTextSize(t * (0.7f + 0.2f * i)); c.drawText("z", zx + dp(9) * i, zy - dp(9) * i, bubbleText); }
        bubbleText.setTextSize(t);
    }

    @Override protected void onDraw(Canvas c) {
        Bitmap bm = atlas;
        if ((bm == null && !soloGlobo) || getVisibility() != VISIBLE || getWidth() == 0) return;
        long now = SystemClock.uptimeMillis();
        if (x < 0) x = minX();
        if (soloGlobo && say == null) return;   // nada que mostrar: no se vuelve a dibujar hasta que haya un aviso

        // marcha: acelera y frena; un cuadro del ciclo por cada STRIDE de distancia real
        boolean moving = !Float.isNaN(targetX);
        if (moving) {
            float dt = Math.min(0.05f, (now - lastStep) / 1000f);
            lastStep = now;
            float rem = targetX - x, dir = Math.signum(rem), dist = Math.abs(rem);
            float acc = vmax * 3.5f;
            if (dist <= vel * vel / (2 * acc) + dp(2)) vel = Math.max(vmax * 0.22f, vel - acc * dt);
            else vel = Math.min(vmax, vel + acc * dt);
            float step = Math.min(Math.max(vel, vmax * 0.18f) * dt, dist);
            phase += step / (STRIDE * scale);
            x += dir * step;
            if (step >= dist || dir == 0) {
                vel = 0; x = targetX; targetX = Float.NaN; moving = false;
                Runnable a = arrive; arrive = null;
                play(IDLE, false, IDLE);
                if (a != null) a.run();
                if (queuedAnim >= 0 && Float.isNaN(targetX)) { int q = queuedAnim; queuedAnim = -1; if (anim == IDLE) play(q, queuedOnce, IDLE); }
            }
        } else if (browse && covers(x) && Math.abs(safeX(x) - x) > dp(6)) {
            walkTo(safeX(x), () -> lookAtFocus(2000));   // lo seleccionado quedó encima de ella (p. ej. al bajar la lista)
            moving = !Float.isNaN(targetX);
        } else if (x > maxX() + dp(4)) {
            walkTo(maxX(), null);
        } else if (browse && !soloGlobo && say == null && anim == IDLE && now - toque > SUENO) {
            dormir(c, bm);   // cuadro fijo y nada más: con la pantalla sola no gasta
            return;
        } else if (now > nextIdea && anim == IDLE && !talking() && !soloGlobo) {
            nextIdea = now + 60_000L;   // idea() pone la próxima
            h.post(this::idea);         // elegir qué contar no es trabajo del dibujo
        }

        // cuadro
        int row = anim, col;
        boolean turning = false;
        if (moving && !Float.isNaN(targetX)) {
            row = targetX > x ? RUN_R : RUN_L;
            anim = row;
            col = ((int) phase) % FRAMES[row];
        } else if (anim == LOOK) {
            if (lookDir != lookTarget && now - lastTurn >= 55) {
                int d = (lookTarget - lookDir + 16) % 16;
                lookDir = (lookDir + (d <= 8 ? 1 : 15)) % 16;
                lastTurn = now;
            }
            turning = lookDir != lookTarget;
            row = LOOK + lookDir / 8;
            col = lookDir % 8;
        } else {
            if (anim == RUN_R || anim == RUN_L) anim = IDLE;
            int n = FRAMES[anim];
            int f = (int) ((now - animStart) * FPS[anim] / 1000);
            if (once && f >= n) {
                play(afterOnce, false, IDLE);
                // después de un gesto, vuelve a mirar lo seleccionado
                if (anim == IDLE && browse && focus != null && now - focusAt < 8000) { look(dirTo(focus.centerX() - x, focus.centerY() - headY()), 3000); lookDir = lookTarget; }
                f = 0;
                n = FRAMES[anim];
            }
            row = anim == LOOK ? LOOK + lookDir / 8 : anim;
            col = anim == LOOK ? lookDir % 8 : f % n;
        }
        float w = CW * scale, hh = CH * scale, feet = feetY();
        float jump = 0;
        if (anim == JUMP) {
            float p = Math.min(1f, (now - animStart) / (FRAMES[JUMP] * 1000f / FPS[JUMP]));
            jump = (float) Math.sin(p * Math.PI) * dp(24);
        }
        float top = feet - BASE * scale - jump;
        if (soloGlobo) top = feet - dp(12);   // el globo, donde estarían sus pies
        else figura(c, bm, row, col, top, hh, w, w * 0.42f * (1 - jump / dp(60)));

        // globo: arriba de la cabeza; si taparía lo seleccionado, a un costado; si igual lo tapa, espera
        boolean bubbleAnim = false;
        if (say != null) {
            if (now > sayUntil + 250) { say = null; layout = null; }
            else {
                float a = now < sayStart + 200 ? (now - sayStart) / 200f : now > sayUntil ? 1 - (now - sayUntil) / 250f : 1f;
                a = Math.max(0, Math.min(1, a));
                bubbleAnim = a < 1f;
                float pad = dp(14), padV = dp(9);
                int maxW = (int) Math.min(dp(320), getWidth() - dp(40) - 2 * pad);
                if (layout == null || layoutW != maxW) {
                    float widest = 0;
                    for (String line : say.split("\n")) widest = Math.max(widest, bubbleText.measureText(line));
                    layout = new StaticLayout(say, bubbleText, Math.max(1, (int) Math.ceil(Math.min(maxW, widest))), Layout.Alignment.ALIGN_NORMAL, 1.12f, 0, false);
                    layoutW = maxW;
                }
                float lw = 0;
                for (int i = 0; i < layout.getLineCount(); i++) lw = Math.max(lw, layout.getLineWidth(i));
                float bw = lw + 2 * pad, bh = layout.getHeight() + 2 * padV;
                float zoneL = dp(16), zoneR = getWidth() - dp(16);
                // 1) encima de la cabeza
                float bx = Math.max(zoneL, Math.min(x - bw / 2, zoneR - bw)), by = top + dp(6) - bh;
                int tail = 0;   // 0: abajo; 1: a la izquierda (globo a su derecha); 2: a la derecha (globo a su izquierda)
                bubble.set(bx, by, bx + bw, by + bh);
                RectF f = browse && focus != null ? grown(focus, dp(6)) : null;
                if (f != null && RectF.intersects(bubble, f)) {
                    // 2) a su derecha o 3) a su izquierda, a la altura de la cabeza
                    float hy = Math.max(dp(8), top + dp(12));
                    float rx = x + w * 0.3f, lx = x - w * 0.3f - bw;
                    bubble.set(rx, hy, rx + bw, hy + bh);
                    if (rx + bw <= zoneR && !RectF.intersects(bubble, f)) { bx = rx; by = hy; tail = 1; }
                    else {
                        bubble.set(lx, hy, lx + bw, hy + bh);
                        if (lx >= zoneL && !RectF.intersects(bubble, f)) { bx = lx; by = hy; tail = 2; }
                        else bx = Float.NaN;   // no hay lugar sin tapar: espera
                    }
                }
                if (!Float.isNaN(bx)) {
                    by -= (1 - a) * dp(8);
                    bubbleBg.setAlpha((int) (240 * a));
                    bubbleText.setAlpha((int) (255 * a));
                    float r = Math.min(bh / 2, dp(19));
                    tmp.set(bx, by, bx + bw, by + bh);
                    c.drawRoundRect(tmp, r, r, bubbleBg);
                    if (soloGlobo) tmp.setEmpty();
                    else if (tail == 0) { float tx = Math.max(bx + r, Math.min(x, bx + bw - r)); tmp.set(tx - dp(6), by + bh - dp(7), tx + dp(6), by + bh + dp(5)); }
                    else if (tail == 1) tmp.set(bx - dp(6), by + bh - dp(16), bx + dp(8), by + bh - dp(4));
                    else tmp.set(bx + bw - dp(8), by + bh - dp(16), bx + bw + dp(6), by + bh - dp(4));
                    c.drawOval(tmp, bubbleBg);
                    c.save();
                    c.translate(bx + pad, by + padV);
                    layout.draw(c);
                    c.restore();
                } else if (sayUntil < Long.MAX_VALUE / 4 && now - sayStart < 8000) sayUntil = Math.max(sayUntil, now + 300);   // lo guarda un rato, hasta que haya lugar
            }
        }

        if (moving || anim == JUMP || bubbleAnim || turning) postInvalidateOnAnimation();
        else {
            long delay = 1000 / Math.max(2, FPS[anim]);
            if (say != null) delay = Math.min(delay, Math.max(16, sayUntil - now));
            long untilIdea = nextIdea - now;
            if (soloGlobo) { if (say != null) postInvalidateDelayed(Math.max(16, Math.min(60_000L, sayUntil - now))); return; }
            if (untilIdea > 0) delay = Math.min(delay, untilIdea);
            postInvalidateDelayed(Math.max(16, delay));
        }
    }
}
