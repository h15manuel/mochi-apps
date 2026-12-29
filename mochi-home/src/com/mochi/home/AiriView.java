package com.mochi.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;

import java.io.InputStream;
import java.util.Random;

/**
 * Airi: animated companion that lives in the free area left of the panel while the panel is open.
 * Sprite atlas 8x11 cells of 192x208 (feet at y≈202, anchored bottom-centre). Only alive while the panel is shown.
 */
public class AiriView extends View {
    // atlas rows (see airi.json)
    static final int IDLE = 0, RUN_R = 1, RUN_L = 2, WAVE = 3, JUMP = 4, FAILED = 5, WAITING = 6, WORK = 7, REVIEW = 8, LOOK = 9;
    static final int[] FRAMES = {6, 8, 8, 4, 5, 8, 6, 6, 6, 8};
    static final int[] FPS = {6, 10, 10, 6, 8, 8, 6, 8, 6, 1};
    static boolean DEBUG = false;
    long lastLog;
    static final int CW = 192, CH = 208, BASE = 202;

    interface Bounds { int rightLimit(); }

    Bounds bounds;
    final Handler h = new Handler(Looper.getMainLooper());
    final Random rnd = new Random();
    final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    final Paint bubbleBg = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Rect src = new Rect();
    final RectF dst = new RectF(), tmp = new RectF();
    volatile Bitmap atlas;
    boolean released;

    // state
    int anim = IDLE, lookDir = 4;         // lookDir: index 0..15 (0 = up, 4 = right, 12 = left)
    boolean once;                          // play the current animation once, then go back to idle
    int afterOnce = IDLE;
    long animStart;
    float x = -1, targetX = Float.NaN;     // x = centre of the feet, in px
    long lastStep;
    float speed;                           // px per second
    long nextIdea;
    Runnable arrive;                       // what to do on reaching targetX

    // speech bubble
    final TextPaint bubbleText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    String say;
    StaticLayout sayLayout;
    int sayLayoutW;
    long sayStart, sayUntil;

    final float scale;

    // ------------------------------------------------------------------ lifetime across panel openings
    // Airi lives in an accessibility overlay owned by HomeKeyService, so she can say goodbye after the
    // panel closes and stay if it is reopened quickly. Fallback (service not running): inside the panel.

    static AiriView live;
    static long goneAt;
    Object owner;
    android.view.WindowManager wm;      // null in fallback mode
    boolean leaving;

    static final String[] TSUNDERE = {
            "¡Ay, ya po! Justo me iba… no es que quisiera quedarme, ¿eh? 😤",
            "¡Oye! Decídete… tampoco es que te extrañara 😒",
            "¿Otra vez? Hmph… bueno, me quedo. ¡Pero no por ti! 🙄",
            "¡Deja de molestar! …ya, ya, me quedo 😤",
            "¡Ay, por favor! Casi me voy… no me hagas correr así 💢",
            "¡Iba saliendo! ¿Tú crees que esto es un juego? …Bueno, un poquito 😤",
            "¡Me hiciste frenar en seco! Casi me caigo 💢",
            "Ya me había despedido y todo… qué vergüenza 😳",
            "¿Me llamaste? No es que me alegre, ¿eh? …Solo un poco 🙄",
            "¡Uf! Ni descansar me dejas. Ya, dime qué quieres 😒",
            "No es que me guste que me llames… pero aquí estoy 😤",
            "¡Oye, que tengo cosas que hacer! …Mentira, no tengo nada 😶",
    };

    static final String[] GRUMPY_IDLE = {
            "Hmph.", "…", "No me mires así 😒", "Sigo enojada, ¿eh?", "Estoy contando hasta diez 😤",
            "No te estoy hablando.", "¿Qué? Nada. No me pasa nada 🙄", "Ya se me va a pasar… todavía no 😒",
            "Tsk.", "Me debes una disculpa. Y un helado 🍦", "Hago como que no te veo 😑",
    };

    /** Called by the panel when it opens. Returns the Airi to talk to (may be the one that was leaving). */
    static AiriView panelOpened(PanelActivity a, Typeface tf, Bounds b, android.widget.FrameLayout fallbackRoot) {
        // modo aleatorio: cada vez que se abre el panel toca otro look
        if (cached != null && AiriLook.chosen(a) == AiriLook.RANDOM) AiriLook.reroll(a, cachedLook);
        if (cached != null && AiriLook.today(a) != cachedLook) {
            final Context app = a.getApplicationContext();
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() { public void run() { lookChanged(app); } }, 2500);
        }
        if (live != null && !live.released) {
            live.owner = a;
            live.bounds = b;
            live.page = PanelActivity.P_HOME;
            live.lastFocus = null;
            live.comeBack();
            return live;
        }
        HomeKeyService svc = HomeKeyService.instance;
        boolean recent = goneAt > 0 && SystemClock.uptimeMillis() - goneAt < 20000;
        AiriView v = new AiriView(svc != null ? svc : a, tf, b);
        v.owner = a;
        if (recent) {
            v.grumpyUntil = SystemClock.uptimeMillis() + 12000;
            v.bothered = 1;
            v.lastBother = SystemClock.uptimeMillis();
        }
        if (recent) v.pendingSay = v.pick("¿Ya me extrañaste? 😏", "¿Tan rápido de vuelta? Hmph… hola 😳", "¿Y ahora qué se te olvidó? 🙄",
                "¿De nuevo tú? Recién me estaba acomodando 😒", "Volviste… no es que estuviera esperando 😳", "A ver, ¿qué fue ahora? 🙄");
        if (svc != null) {
            try {
                android.view.WindowManager w = (android.view.WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
                android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(
                        android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT,
                        2032 /* TYPE_ACCESSIBILITY_OVERLAY */,
                        android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        android.graphics.PixelFormat.TRANSLUCENT);
                w.addView(v, lp);
                v.wm = w;
                live = v;
                return v;
            } catch (Exception ignored) { }
        }
        fallbackRoot.addView(v, 0, new android.widget.FrameLayout.LayoutParams(-1, -1));
        live = v;
        return v;
    }

    /** Called by the panel when it goes away. */
    void panelClosed(Object who) {
        if (owner != who || released) return;
        owner = null;
        final int w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        bounds = new Bounds() { public int rightLimit() { return w; } };
        if (wm == null || atlas == null) { finishLeave(); return; }
        leaving = true;
        h.removeCallbacks(focusReact);
        h.removeCallbacks(backToIdle);
        targetX = Float.NaN;
        play(WAVE, true, IDLE);
        if (grumpy()) speakForce(pick("¡Hmph! Me voy… y esta vez de verdad 😤", "Chao. Y no me llames. …Bueno, sí 😒", "Me voy. No me sigas 😤", "Adiós. …¿No me vas a detener? 😒"), 2200);
        else if (launchBye != null) speak(launchBye, 2000);
        else speak(pick("¡Chao! 👋", "Nos vemos 💜", "¡Me voy! Llámame si me necesitas", "Ya, me voy… ¡pórtate bien! 😌", "¡Hasta lueguito! ✨",
                "Mantén Home y vuelvo corriendo 🏃‍♀", "¡Que estés bien! 💜", "Me voy a estirar las piernas 🚶‍♀", "¡Chaíto! 👋", "Cualquier cosa, me llamas 😉"), 1800);
        h.postDelayed(runAway, 1300);
        h.postDelayed(failsafe, 7000);
    }

    final Runnable runAway = new Runnable() {
        public void run() {
            if (!leaving) return;
            go(-spriteW(), new Runnable() { public void run() { finishLeave(); } }, true, false);
        }
    };

    final Runnable failsafe = new Runnable() { public void run() { if (leaving) finishLeave(); } };

    void finishLeave() {
        leaving = false;
        if (live == this) live = null;
        goneAt = SystemClock.uptimeMillis();
        if (wm != null) try { wm.removeView(this); } catch (Exception ignored) { }
        release();
        Trim.soon();
    }

    /** The panel was reopened while she was leaving: she stops, annoyed, and stays. */
    void comeBack() {
        if (!leaving) return;
        leaving = false;
        launchBye = null;
        h.removeCallbacks(runAway);
        h.removeCallbacks(failsafe);
        h.removeCallbacks(focusReact);
        targetX = Float.NaN;
        arrive = null;
        long now = SystemClock.uptimeMillis();
        bothered = now - lastBother < 60000 ? bothered + 1 : 1;
        lastBother = now;
        String line;
        if (bothered <= 1) line = TSUNDERE[rnd.nextInt(TSUNDERE.length)];
        else if (bothered == 2) line = pick("¡Ya basta! ¿Lo haces a propósito? 💢", "¡¿Otra vez?! Me estás tomando el pelo 😠", "Abre, cierra, abre… ¡decídete de una vez! 💢",
                "¡Dos veces seguidas! Esto ya es personal 😠", "¿Te parece chistoso? Porque a mí no 💢", "¡Me tienes de aquí para allá como pelota! 😠");
        else line = pick("Ya… me rindo. Me quedo aquí sentada, ¿feliz? 😑", "No pienso moverme más. Hmph. 😤", "…No te hablo. 😶",
                "Ganaste. Me quedo. Pero enojada 😑", "Voy a fingir que soy un adorno 🗿", "Sigue no más. Yo ya no reacciono 😶");
        long talk = 6500 + Math.min(bothered, 3) * 1500;            // 8 s, 9.5 s, 11 s on screen
        grumpyUntil = now + talk + 4000 + Math.min(bothered, 3) * 2000; // stays annoyed a while longer
        play(FAILED, true, IDLE);
        speakForce(line, talk);
        h.postDelayed(new Runnable() {
            public void run() {
                if (!leaving && !released && x < homeMinX()) walkTo(minX() + (maxX() - minX()) * 0.55f, new Runnable() {
                    public void run() { look(12, 5000); } // arms crossed, looking away from you
                });
                else if (!leaving && !released) look(12, 5000);
            }
        }, 1400);
        scheduleIdea(8000);
    }

    static volatile Bitmap cached;
    static volatile int cachedLook;

    /** El panel cambió el look (o en modo sorpresa cambió el día): se recolorea la hoja en memoria y ella lo luce. */
    static void lookChanged(final Context c) {
        final int want = AiriLook.today(c);
        final Bitmap bm = cached;
        if (bm == null || bm.isRecycled() || want == cachedLook || AiriLook.busy) return;
        final AiriView v = live != null && !live.released ? live : null;
        if (v != null && v.atlas != null) v.spinFor(1400);
        AiriLook.apply(c, bm, want, new Runnable() {
            public void run() {
                if (AiriLook.applied != want) return;   // no se pudo: queda como estaba
                cachedLook = want;
                AiriView w = live != null && !live.released ? live : null;
                if (w == null || w.atlas == null) return;
                w.invalidate();
                if (w.leaving) return;
                w.grumpyUntil = 0;
                w.showOff(want);
            }
        });
    }

    /** Decodifica la hoja de Airi en segundo plano al iniciar el servicio. */
    static void warmUp(final Context c) {
        if (cached != null) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    int look = AiriLook.today(c);
                    Bitmap bm = AiriLook.decode(c, look);
                    if (cached == null) { cached = bm; cachedLook = look; }
                } catch (Throwable ignored) { }
            }
        }, "airi-warm").start();
    }

    public AiriView(Context c, Typeface tf, Bounds b) {
        super(c);
        bounds = b;
        scale = 1.3f * c.getResources().getDisplayMetrics().heightPixels / 1080f;
        speed = 260 * scale;
        bubbleBg.setColor(0xF02B2930);
        bubbleText.setColor(0xFFE6E1E5);
        bubbleText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14, getResources().getDisplayMetrics()));
        if (tf != null) bubbleText.setTypeface(tf);
        shadow.setColor(0x33000000);
        notePaint.setColor(0xFFE8DEF8);
        notePaint.setTextAlign(Paint.Align.CENTER);
        notePaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22, getResources().getDisplayMetrics()));
        notePaint.setShadowLayer(dp(3), 0, dp(1), 0x66000000);
        setFocusable(false);
        setClickable(false);
        setWillNotDraw(false);
        // la hoja de Airi se decodifica una sola vez y queda en memoria (antes, en cada apertura)
        if (cached != null && !cached.isRecycled()) {
            atlas = cached;
            h.post(new Runnable() { @Override public void run() { if (!released) enter(); } });
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                Bitmap bm = null;
                final int look = AiriLook.today(getContext());
                try {
                    bm = AiriLook.decode(getContext(), look);
                } catch (Throwable ignored) { }
                final Bitmap fb = bm;
                h.post(new Runnable() {
                    @Override public void run() {
                        if (fb != null) { cached = fb; cachedLook = look; }
                        if (released) return;
                        atlas = fb;
                        enter();
                    }
                });
            }
        }, "airi-decode").start();
    }

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    float spriteW() { return CW * scale; }

    float minX() { return dp(40) + spriteW() * 0.4f; }

    float maxX() {
        int right = bounds.rightLimit();
        // recién abierto el panel todavía no tiene posición en pantalla (da 0): se usa dónde va a quedar
        int sw = getResources().getDisplayMetrics().widthPixels;
        if (right < sw * 0.3f) right = sw - dp(PanelActivity.W + 24);
        return Math.max(minX(), right - dp(28) - spriteW() * 0.4f);
    }

    /** Desde dónde le gusta andar: no tan a la orilla izquierda, más cerca del panel. */
    float homeMinX() { return minX() + (maxX() - minX()) * 0.42f; }

    /** Un punto al azar en su zona, al menos un poco lejos de donde está (para que se note que camina). */
    float wanderX() {
        float lo = homeMinX(), hi = maxX(), span = Math.max(1, hi - lo), t = x;
        for (int i = 0; i < 6 && Math.abs(t - x) < span * 0.22f; i++) t = lo + rnd.nextFloat() * span;
        return t;
    }

    /** Camina tranquila a otro lugar de su zona y después hace «then». */
    void wander(final Runnable then) {
        strollTo(wanderX(), new Runnable() {
            public void run() { if (!released && !leaving && then != null) then.run(); }
        });
    }

    // ------------------------------------------------------------------ behaviour

    int queuedAnim = -1;
    boolean queuedOnce;

    static final String[] ANIM_NAMES = {"quieta", "corre→", "corre←", "saluda", "salta", "falla", "espera", "trabaja", "revisa", "mira"};

    /** Registro de lo que hace Airi: adb logcat -s airi.act */
    void act(String what) {
        android.util.Log.i("airi.act", "p" + page + " x=" + Math.round(x) + " " + what);
    }

    void play(int a, boolean playOnce, int then) {
        if (a != IDLE && a >= 0 && a < ANIM_NAMES.length) { act("anim " + ANIM_NAMES[a]); lastAct = ANIM_NAMES[a]; }
        stopDance();
        if (!Float.isNaN(targetX) && a != RUN_R && a != RUN_L && a != IDLE) {
            // she is walking: never swap the walk for another pose mid-way (that looked like a sliding PNG)
            queuedAnim = a;
            queuedOnce = playOnce;
            return;
        }
        anim = a;
        once = playOnce;
        afterOnce = then;
        animStart = SystemClock.uptimeMillis();
        invalidate();
    }

    // gait: short trips are a calm walk, long ones (or entering/leaving) a run; both accelerate and brake
    float vel, vmax, gaitFps, phase;

    // measured on the run cycle: the planted foot moves back ~16 sprite px per frame, so the frames are driven
    // by the distance actually covered (no foot sliding, no "ghost" glide), whatever the speed
    static final float STRIDE = 16f;
    boolean forceWalk;

    void walkTo(float tx, Runnable onArrive) { go(tx, onArrive, false, true); }

    void strollTo(float tx, Runnable onArrive) { forceWalk = true; go(tx, onArrive, false, true); }

    void runTo(float tx, Runnable onArrive) { go(tx, onArrive, true, true); }

    void go(float tx, Runnable onArrive, boolean hurry, boolean clamp) {
        act((hurry ? "corre" : forceWalk ? "pasea" : "camina") + " a x=" + Math.round(tx));
        stopDance();
        if (clamp) tx = Math.max(minX(), Math.min(maxX(), tx));
        arrive = onArrive;
        if (Math.abs(tx - x) < dp(6)) {
            targetX = Float.NaN;
            if (onArrive != null) onArrive.run();
            return;
        }
        boolean wasMoving = !Float.isNaN(targetX) && Math.signum(targetX - x) == Math.signum(tx - x);
        targetX = tx;
        boolean run = hurry || (!forceWalk && Math.abs(tx - x) > (maxX() - minX()) * 0.45f);
        forceWalk = false;
        vmax = STRIDE * scale * (run ? 13f : 7f);   // walk ≈ 7 steps-frames/s, run ≈ 13
        if (!wasMoving) { vel = 0; phase = 0; }
        h.removeCallbacks(backToIdle);
        anim = tx > x ? RUN_R : RUN_L;
        once = false;
        animStart = SystemClock.uptimeMillis();
        lastStep = animStart;
        invalidate();
    }

    // ---- gaze: 16 directions (0 = up, 4 = screen-right, 8 = down, 12 = screen-left), head turns step by step
    int lookTarget = 4;
    long lastTurn, focusAt;
    float focusX = Float.NaN, focusY;

    float headY() { return getHeight() - dp(18) - 170 * scale; }

    static int dirTo(float dx, float dy) {
        double a = Math.toDegrees(Math.atan2(dx, -dy));
        if (a < 0) a += 360;
        return (int) Math.round(a / 22.5) % 16;
    }

    /** Look at a point on screen (e.g. the focused button). */
    long lastUserAt = SystemClock.uptimeMillis(), lastTrivia;
    boolean dozing, saidLongTime;
    int lastChimeHour = -1;
    String lastAct;

    /** Hiciste algo en el panel: si estaba dormitando, despierta. */
    void userActive() {
        lastUserAt = SystemClock.uptimeMillis();
        saidLongTime = false;   // la próxima vez que lo dejes quieto, puede volver a preguntarte
        if (dozing && !leaving && !released) {
            dozing = false;
            play(JUMP, true, IDLE);
            speakForce(pick("¡Ay! Me quedé dormida 😳", "¡Estoy despierta! …casi 😅", "¡Volviste! Pensé que te habías ido 💜", "Mmm… ¿qué? ¡Aquí estoy! 👓"), 3000);
            scheduleIdea(6000);
        }
    }

    void lookAt(float px, float py, long ms) {
        userActive();
        focusX = px;
        focusY = py;
        focusAt = SystemClock.uptimeMillis();
        if (leaving || grumpy() || !Float.isNaN(targetX) || (anim != IDLE && anim != LOOK)) return;
        look(dirTo(px - x, py - headY()), ms);
    }

    void look(int dir, long ms) {
        act("mira dir " + dir);
        if (!Float.isNaN(targetX)) return;   // eyes on the road while walking
        if (dance != null) return;           // está bailando: no la interrumpas por mirar
        if (anim != LOOK) lookDir = dir;      // from the front pose: straight to it; then turn gradually
        lookTarget = dir;
        anim = LOOK;
        once = false;
        animStart = SystemClock.uptimeMillis();
        invalidate();
        h.removeCallbacks(backToIdle);
        h.postDelayed(backToIdle, ms);
    }

    final Runnable backToIdle = new Runnable() {
        @Override public void run() { if (anim == LOOK) play(IDLE, false, IDLE); }
    };

    void enter() {
        x = -spriteW() * 0.45f;
        float tx = minX() + (maxX() - minX()) * 0.55f;
        strollTo(tx, new Runnable() {
            @Override public void run() {
                play(WAVE, true, IDLE);
                int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                if (pendingSay == null) speak(greeting(hr), 3400);
            }
        });
        if (pendingSay != null) {
            final String s = pendingSay;
            pendingSay = null;
            h.postDelayed(new Runnable() { public void run() { speakForce(s, grumpy() ? 6000 : 3500); } }, 900);
        }
        scheduleIdea(6000);
    }

    static long lastSeen;

    /** Saludo según la hora, el día de la semana, fechas especiales y cuánto hace que no la llamabas. */
    String greeting(int hr) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int dow = c.get(java.util.Calendar.DAY_OF_WEEK), day = c.get(java.util.Calendar.DAY_OF_MONTH), mon = c.get(java.util.Calendar.MONTH) + 1;
        long now = System.currentTimeMillis(), away = lastSeen == 0 ? 0 : now - lastSeen;
        lastSeen = now;
        if (mon == 9 && (day == 18 || day == 19)) return pick("¡Felices Fiestas Patrias! 🇨🇱", "¡Tiqui tiqui tí! ¿Hay empanadas? 🥟", "¡Viva Chile! ¿Bailamos una cueca? 🇨🇱");
        if (mon == 12 && (day == 24 || day == 25)) return pick("¡Feliz Navidad! 🎄", "¡Jo jo jo! ¿Te portaste bien? 🎅");
        if (mon == 12 && day == 31) return "¡Último día del año! ¿Listo para los abrazos? 🎆";
        if (mon == 1 && day == 1) return "¡Feliz Año Nuevo! ✨";
        if (mon == 10 && day == 31) return pick("¡Bu! 👻 …¿Te asusté?", "¡Dulce o travesura! 🎃");
        if (mon == 2 && day == 14) return "Feliz día del cariño 💜";
        if (away > 3 * 24 * 3600 * 1000L && rnd.nextBoolean()) return pick("¡Tanto tiempo! Pensé que te habías olvidado de mí 🥺", "¡Volviste! Te estaba guardando el puesto 💜", "¡Por fin! Ya me estaba aburriendo sola 😌");
        if (rnd.nextInt(4) == 0) {
            if (dow == java.util.Calendar.MONDAY) return pick("Lunes… ánimo, que se pasa rápido 💪", "¡Arriba ese lunes! ☕");
            if (dow == java.util.Calendar.FRIDAY) return pick("¡Por fin viernes! 🎉", "Viernes: hoy sí que se ve algo bueno 🍿");
            if (dow == java.util.Calendar.SATURDAY || dow == java.util.Calendar.SUNDAY) return pick("¡Fin de semana! ¿Maratón? 🍿", "Hoy toca descansar. Yo te acompaño 😌", "Día de tele y regaloneo 🛋");
            if (dow == java.util.Calendar.WEDNESDAY) return "Mitad de semana: ya queda menos 😉";
        }
        if (hr < 6) return pick("¿Todavía despierto? 🌙", "Shh… es tardísimo 🤫", "¿No puedes dormir? Yo tampoco 🌙", "A esta hora solo estamos tú, yo y los búhos 🦉");
        if (hr < 12) return pick("¡Buenos días!", "¡Buen día! ¿Ya tomaste desayuno? ☕", "¡Arriba! ¿Qué vemos hoy? ☀", "¡Hola, hola! Amaneció lindo ✨");
        if (hr < 14) return pick("¡Hola! ¿Hora de almuerzo? 🍽", "¡Buenas! ¿Qué hacemos?", "¡Hola! Llegaste justo 😊");
        if (hr < 20) return pick("¡Hola! ¿Qué hacemos?", "¡Buenas tardes! 🌤", "¡Holi! ¿Algo para ver? 📺", "¿Una once con tele? ☕", "¡Hola de nuevo! 💜");
        return pick("¡Buenas noches!", "¡Buenas noches! ¿Una antes de dormir? 🌙", "Ya es de noche… ¿peli? 🍿", "¡Hola! Qué rico estar en casa a esta hora 🌙");
    }

    String pendingSay;

    long grumpyUntil;
    int bothered;
    long lastBother;

    boolean grumpy() { return SystemClock.uptimeMillis() < grumpyUntil; }

    /** Normal chatter: ignored while she is annoyed (she would not be talking about the weather). */
    void speak(String s, long ms) {
        if (grumpy()) return;
        speakForce(s, ms);
    }

    void speakForce(String s, long ms) {
        act("dice «" + s + "»");
        if (atlas == null) { pendingSay = s; return; }
        say = s;
        sayLayout = null;
        sayStart = SystemClock.uptimeMillis();
        sayUntil = sayStart + ms;
        invalidate();
    }

    void scheduleIdea(long base) {
        nextIdea = SystemClock.uptimeMillis() + base + rnd.nextInt(6000);
    }

    int page;
    String lastFocus;
    long lastReact;

    static final String[] FACTS = {
            // Chile
            "Chile tiene el desierto más seco del mundo: Atacama 🌵",
            "Chile mide unos 4.300 km de largo, pero en promedio menos de 200 km de ancho 🇨🇱",
            "En Atacama hay lugares donde han pasado años enteros sin una gota de lluvia 🌵",
            "El terremoto más fuerte jamás medido fue el de Valdivia, en 1960: magnitud 9,5",
            "Los moáis de Rapa Nui pesan en promedio unas 12 toneladas 🗿",
            "En el norte de Chile está ALMA, un radiotelescopio gigante a 5.000 metros de altura 🔭",
            "El Ojos del Salado, entre Chile y Argentina, es el volcán más alto del mundo 🌋",
            "Las momias Chinchorro, del norte de Chile, son más antiguas que las de Egipto",
            "Una araucaria puede vivir más de mil años 🌲",
            "El copihue es la flor nacional de Chile 🌺",
            "El cóndor andino abre sus alas más de 3 metros de punta a punta",
            "Chile es el mayor productor de cobre del mundo ⛏",
            "El pudú, del sur de Chile, es uno de los ciervos más pequeños del mundo 🦌",
            "Después de una buena lluvia, Atacama se llena de flores: el desierto florido 🌸",
            "Valparaíso es Patrimonio de la Humanidad desde 2003 ⚓",
            "Rapa Nui está a más de 3.500 km del continente 🌊",
            "Gabriela Mistral fue la primera persona de Latinoamérica en ganar el Nobel de Literatura, en 1945 ✍",
            "El alerce del sur de Chile puede vivir más de 3.000 años 🌲",
            "Chile tiene unos 90 volcanes activos 🌋",
            "Los cielos del norte de Chile son de los más limpios del planeta para mirar estrellas ✨",
            "Puerto Williams, en Chile, se considera la ciudad más austral del mundo 🧭",
            "Los Campos de Hielo Sur son una de las mayores reservas de hielo fuera de los polos 🧊",
            // espacio
            "La luz del Sol tarda unos 8 minutos en llegar a la Tierra ☀",
            "Dentro de Júpiter cabrían más de 1.300 Tierras 🪐",
            "Saturno es tan poco denso que flotaría en el agua 🪐",
            "En la Luna no hay viento: las huellas de los astronautas siguen ahí 👣",
            "El volcán más alto del sistema solar está en Marte: el Monte Olimpo, de unos 22 km",
            "Un año en Mercurio dura solo 88 días",
            "La Vía Láctea tiene más de 100 mil millones de estrellas ✨",
            "Los astronautas crecen unos centímetros en el espacio: la columna se les estira 🧑‍🚀",
            "Neptuno tarda 165 años en dar una vuelta al Sol",
            "Un día en Venus dura más que un año en Venus 🪐",
            "La Luna se aleja de la Tierra unos 4 cm cada año 🌙",
            "En el espacio no se escucha nada: no hay aire que lleve el sonido 🤫",
            "Hay más árboles en la Tierra que estrellas en la Vía Láctea 🌳",
            // animales
            "¿Sabías? Los pulpos tienen tres corazones 🐙",
            "Los gatos duermen casi dos tercios de su vida 😺",
            "Las estrellas de mar no tienen cerebro ⭐",
            "Los koalas duermen hasta 20 horas al día 🐨",
            "Un caracol puede dormir hasta tres años 🐌",
            "Las jirafas tienen las mismas vértebras en el cuello que tú: siete 🦒",
            "Los colibríes pueden volar hacia atrás",
            "El corazón de una ballena azul pesa unos 180 kilos 🐋",
            "Las nutrias marinas duermen tomadas de la mano para no separarse 🦦",
            "Los delfines duermen con medio cerebro despierto 🐬",
            "El pingüino emperador aguanta más de 20 minutos bajo el agua 🐧",
            "Las abejas se avisan dónde hay flores… bailando 🐝",
            "Los flamencos son rosados por lo que comen 🦩",
            "Un guepardo pasa de 0 a 100 km/h en unos 3 segundos 🐆",
            "La nariz de cada perro es única, como una huella dactilar 🐶",
            "Los elefantes no pueden saltar 🐘",
            "Las mariposas sienten el sabor con las patas 🦋",
            "Los búhos no pueden mover los ojos: por eso giran tanto la cabeza 🦉",
            "Los gatos no sienten el sabor dulce 😺",
            "Las tortugas marinas vuelven a poner huevos a la playa donde nacieron 🐢",
            // cuerpo y ciencia
            "¿Sabías? Un rayo es cinco veces más caliente que la superficie del Sol ⚡",
            "Las nubes pesan muchísimo: una nube normal puede pesar como 100 elefantes ☁",
            "Tu corazón late unas 100 mil veces al día ❤",
            "El sonido viaja cuatro veces más rápido en el agua que en el aire 🌊",
            "Parpadeas entre 15 y 20 veces por minuto 👁",
            "Los plátanos son un poquito radiactivos, por el potasio 🍌",
            "El diamante y la mina de un lápiz están hechos de lo mismo: carbono 💎",
            "La Torre Eiffel crece unos 15 cm en verano por el calor 🗼",
            "El Everest crece unos milímetros cada año 🏔",
            "El océano Pacífico es más grande que todos los continentes juntos 🌊",
            "A igual peso, un hueso resiste más que el acero 🦴",
            // tele, tecnología y anime
            "La primera tele a color se vendió en 1954 📺",
            "El primer control remoto sin cable es de 1955 y se llamaba Flash-Matic 📺",
            "El primer video de YouTube se llama «Me at the zoo» y dura 19 segundos",
            "El primer mensaje de texto, en 1992, decía «Merry Christmas» 📱",
            "La palabra «robot» viene del checo y significa trabajo forzado 🤖",
            "El primer mouse de computador era de madera 🖱",
            "«Wi‑Fi» no es una sigla: es solo un nombre de marca 📶",
            "El primer correo electrónico se envió en 1971 📧",
            "Bluetooth se llama así por un rey vikingo: Harald «Diente Azul»",
            "Toy Story fue el primer largometraje hecho entero por computador 🎬",
            "En Japón, «anime» es cualquier dibujo animado, no solo el japonés",
            "One Piece ya pasó los mil capítulos 🏴‍☠️",
            "Pikachu: «pika» es el sonido de una chispa y «chu» el chillido de un ratón ⚡",
            "El Viaje de Chihiro ganó el Óscar a mejor película animada 🏆",
            "El mochi es un pastelito japonés de arroz… igual que tu reproductor 🍡",
            // comida
            "¿Sabías? La miel nunca se echa a perder 🍯",
            "Los aztecas usaban granos de cacao como dinero 🍫",
            "Para la botánica, la frutilla no es una baya… pero el plátano sí 🍓",
            "La palta es una fruta 🥑",
            "Las zanahorias antes eran moradas 🥕",
            "En el siglo XIX el kétchup se vendía como remedio 🍅",
    };

    static final String[] JOKES = {
            "¿Qué le dice una iguana a su hermana gemela? Somos iguanitas 🦎",
            "¿Cuál es el colmo de Aladdín? Tener mal genio 🧞",
            "¿Qué hace una abeja en el gimnasio? ¡Zum-ba! 🐝",
            "¿Por qué estaba triste el libro de matemáticas? Tenía muchos problemas 📘",
            "¿Cómo se despiden los químicos? Ácido un placer 🧪",
            "¿Qué le dice un techo a otro? Techo de menos 🏠",
            "¿Cuál es el café más peligroso del mundo? El ex-preso ☕",
            "¿Qué hace un pez? ¡Nada! 🐟",
            "¿Cuál fue el último animal en subir al arca? El del-fin 🐬",
            "¿Qué le dijo el 0 al 8? ¡Bonito cinturón!",
            "¿Qué le dice un jardinero a otro? Seamos felices mientras podamos 🌱",
            "¿Por qué las focas miran siempre hacia arriba? ¡Porque ahí están los focos! 💡",
            "Hoy vi un chiste de relojes… pero no era el momento ⏰",
            "¿Cómo se llama el campeón de buceo japonés? Tokofondo 🤿",
    };

    static final String[] SMALL_TALK = {
            "Me gusta este rinconcito de la pantalla 😌", "¿Viste qué lindo quedó tu menú? 💜", "Si te aburres, pídeme una curiosidad ✨",
            "Hoy ando con harta energía ⚡", "La la la… 🎵", "Estoy practicando mi mejor pose 💃", "¿Me veo bien desde ahí? 👓",
            "A veces me quedo mirando el reloj… pasa lento cuando no me llamas 🕰", "Me encanta cuando eliges algo bueno 🍿",
            "¿Tomaste agua hoy? 💧", "Estírate un poquito, que llevas rato sentado 🙆", "Qué rico estar en casa 🏠",
            "Yo feliz mientras haya algo que ver 📺", "Hmm… ¿qué estará pensando el control remoto? 🤔", "¡Estoy de buen humor! ✨",
            "Si quieres ver la cámara, está aquí abajito 👇", "Tengo ganas de bailar un poco 🎶", "Qué bueno verte por aquí 💜",
    };

    /** Weather tip for the panel's current place (said once per opening, before you look at the weather page). */
    void onWeather(Weather.Data d) {
        if (d == null || saidWeather) return;
        saidWeather = true;
        lastWeather = d;
        StringBuilder sb = new StringBuilder();
        String city = d.city == null || d.city.isEmpty() ? "afuera" : "en " + d.city;
        long t = Math.round(d.temp);
        sb.append(pick("Ahora " + city + " hay " + t + "° ", "Están haciendo " + t + "° " + city + " ", "Afuera marca " + t + "° ")).append(Weather.emoji(d.code, d.day));
        int c = d.code;
        long mx = Math.round(d.max), mn = Math.round(d.min);
        if ((c >= 51 && c <= 67) || (c >= 80 && c <= 82)) sb.append(pick(". ¡Ojo, lluvia! ☔", ". Si sales, lleva paraguas ☔", ". Día de lluvia: rico para quedarse viendo algo 🍿", ". Está lloviendo: ¿sopaipillas? 😋"));
        else if (c >= 95) sb.append(pick(". Hay tormenta, mejor quedarse adentro", ". ¡Tormenta! Yo me quedo aquí contigo ⛈", ". Truenos afuera… súbele el volumen 😅"));
        else if ((c >= 71 && c <= 77) || c == 85 || c == 86) sb.append(pick(". ¡Está nevando! ❄", ". Nieve afuera: abrígate harto 🧤"));
        else if (c == 45 || c == 48) sb.append(pick(". Hay neblina: cuidado si manejas 🌫", ". Todo tapado de neblina 🌫"));
        else if (mx >= 30) sb.append(pick(". Hoy llega a " + mx + "°: ¡toma agua!", ". Va a hacer calor: " + mx + "° de máxima 🥵", ". Con " + mx + "° de máxima, hoy es día de helado 🍦"));
        else if (mn <= 3) sb.append(pick(". En la noche baja a " + mn + "°: abrígate 🧣", ". Va a helar: mínima de " + mn + "° 🥶", ". Noche fría, " + mn + "°: ¿un tecito? 🍵"));
        else if (mx - mn >= 15) sb.append(pick(". Hoy va de " + mn + "° a " + mx + "°, gran diferencia", ". Mañana fría y tarde tibia: de " + mn + "° a " + mx + "°. Vístete por capas 🧅"));
        else if (c <= 1 && d.day) sb.append(pick(". Día despejado: máx " + mx + "° ☀", ". Está lindo afuera, máx " + mx + "° 😎", ". Cielo limpio. Máx " + mx + "°, mín " + mn + "°"));
        else if (c <= 1) sb.append(pick(". Noche despejada: buena para mirar estrellas ✨", ". Cielo limpio esta noche 🌙"));
        else sb.append(pick(". Máx " + mx + "°, mín " + mn + "°", ". Hoy entre " + mn + "° y " + mx + "°", ". Nublado, pero tranquilo: máx " + mx + "°"));
        weatherTip = sb.toString();
        h.postDelayed(weatherSay, atlas == null ? 6000 : 3800);
    }

    boolean weatherGrudging;
    final Runnable weatherSay = new Runnable() {
        public void run() {
            if (released || leaving || weatherTip == null) return;
            long wait = grumpyUntil - SystemClock.uptimeMillis();
            if (wait > 0) { weatherGrudging = true; h.postDelayed(this, wait + 1500); return; }
            if (say != null) { h.postDelayed(this, 2000); return; }
            speak(weatherGrudging ? "…Hmph. Por si te importa: " + lowerFirst(weatherTip) : weatherTip, 5000);
            play(REVIEW, true, IDLE);
        }
    };

    static String lowerFirst(String t) {
        return t.isEmpty() ? t : Character.toLowerCase(t.charAt(0)) + t.substring(1);
    }

    boolean saidWeather;
    String weatherTip;
    Weather.Data lastWeather;

    /** Comentario suelto sobre el pronóstico, para la página del clima. */
    String weatherChat() {
        Weather.Data d = lastWeather;
        if (d == null) return pick("Le pregunto al cielo… ☁", "A ver qué dice el pronóstico 🔎");
        int c = d.code;
        if (d.dayCodes.length > 1) {
            int tm = d.dayCodes[1];
            boolean rainT = (tm >= 51 && tm <= 67) || (tm >= 80 && tm <= 82) || tm >= 95;
            boolean rainN = (c >= 51 && c <= 67) || (c >= 80 && c <= 82) || c >= 95;
            if (rainT && !rainN && rnd.nextBoolean()) return pick("Mañana se viene lluvia ☔", "Ojo: mañana llueve. Aprovecha hoy 😉");
            if (!rainT && rainN && rnd.nextBoolean()) return "Mañana ya no llueve 🌤";
            if (d.dayMax.length > 1 && rnd.nextInt(3) == 0) {
                long diff = Math.round(d.dayMax[1] - d.max);
                if (diff >= 4) return "Mañana sube la temperatura: " + Math.round(d.dayMax[1]) + "° 🌡";
                if (diff <= -4) return "Mañana refresca: máxima de " + Math.round(d.dayMax[1]) + "° 🍃";
            }
        }
        if ((c >= 51 && c <= 67) || (c >= 80 && c <= 82)) return pick("Me gusta el sonido de la lluvia 🌧", "Día de lluvia, día de tele 🍿", "¿Escuchas? Llueve rico afuera ☔");
        if (c >= 95) return pick("¡Qué truenos! ⛈", "Yo no le tengo miedo a la tormenta… casi 😳");
        if (d.temp >= 30) return pick("¡Qué calor! Necesito un ventilador 🥵", "Con este calor, mejor adentro con algo helado 🍧");
        if (d.temp <= 5) return pick("Brrr… qué frío 🥶", "Con este frío, frazada y tele 🛋", "¿Me prestas un chaleco? 🧥");
        if (c <= 1 && d.day) return pick("Está precioso afuera ☀", "Con este sol dan ganas de salir 😎", "Cielo despejado, mi favorito ✨");
        if (c <= 1) return pick("Noche despejada 🌙", "Hoy se ven las estrellas ✨");
        return pick("Hay nubes, pero no me quejo ☁", "Clima tranquilo hoy 🙂", "Ni frío ni calor: perfecto 👌", "Yo te aviso si cambia ☁");
    }

    /** What Airi does on her own depends on the page you are on. */
    void idea() {
        act("idea");
        if (grumpy()) {                                   // pouting: looks away, stamps a foot
            if (rnd.nextBoolean()) look(rnd.nextBoolean() ? 12 : 11, 3500); else play(FAILED, true, IDLE);
            if (rnd.nextInt(3) == 0) speakForce(pick(GRUMPY_IDLE), 2500);
            scheduleIdea(3000);
            return;
        }
        long now = SystemClock.uptimeMillis(), quiet = now - lastUserAt;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int hr = cal.get(java.util.Calendar.HOUR_OF_DAY);
        if (cal.get(java.util.Calendar.MINUTE) == 0 && hr != lastChimeHour && say == null) {   // hora en punto
            lastChimeHour = hr;
            play(WAVE, true, IDLE);
            speak(pick("¡Son las " + hr + " en punto! 🕐", "Din, don… las " + hr + ":00 🔔", "Te aviso: ya son las " + hr + " ⏰"), 3500);
            scheduleIdea(8000);
            return;
        }
        if (quiet > 5 * 60_000L && !saidLongTime && say == null) {   // mucho rato sin tocar nada
            saidLongTime = true;
            wander(new Runnable() { public void run() {
                look(4, 2500);
                speak(pick("Llevas un ratito con el panel abierto… ¿abrimos algo? 👀", "¿Te quedaste pensando? Yo espero 😌",
                        "Si no vas a usar el panel, mantén Home y me voy a descansar 💤"), 4500);
            } });
            scheduleIdea(12000);
            return;
        }
        if (quiet > 3 * 60_000L) {                        // sin que hagas nada: le da sueño y dormita
            dozing = true;
            play(WAITING, true, IDLE);
            if (rnd.nextInt(3) == 0) speak(pick("Aaah… 🥱", "Zzz… 💤", "Cierro los ojitos un rato… 😴", "Avísame si me necesitas 💤", "Mmm… cinco minutitos más 😴"), 3000);
            scheduleIdea(14000);
            return;
        }
        if (page == PanelActivity.P_CAM) {               // watching the camera with you
            if (rnd.nextBoolean()) look(rnd.nextBoolean() ? 4 : 3, 3000); else play(WAITING, true, IDLE);
            if (rnd.nextInt(3) == 0) speak(pick("Sigo mirando… 👀", "Nada raro por ahora", "¿Viene alguien?", "Yo vigilo contigo", "Todo en orden por allá 👌",
                    "¿Ese fue un gato? 🐈", "Me siento guardia de seguridad 🕵️‍♀️", "Si pasa algo, te aviso", "Qué tranquila está la calle", "Ojos bien abiertos 👓"), 3000);
            scheduleIdea(3500);
            return;
        }
        // la mitad de las veces primero se da una vueltita caminando y recién ahí hace o dice lo suyo
        if (rnd.nextBoolean() && Float.isNaN(targetX)) {
            scheduleIdea(12000);
            wander(new Runnable() { public void run() { ideaHere(); } });
            return;
        }
        ideaHere();
    }

    long lastAutoDance;

    /** Lo que hace en el lugar donde está, según la página. */
    void ideaHere() {
        if (page == PanelActivity.P_APPS) {              // playful
            int r = rnd.nextInt(4);
            if (r == 0) look(4, 2400);                     // mira las apps
            else if (r == 1) peek();
            else if (r == 2) wander(new Runnable() { public void run() { play(REVIEW, true, IDLE); } });
            else if (rnd.nextInt(3) == 0) dance(); else twirl();
            if (rnd.nextInt(4) == 0) speak(pick("¿Cuál abrimos? 👀", "Tantas apps y tan poco tiempo 😅", "Yo voto por algo con palomitas 🍿", "Mantén OK sobre una app y te muestro más opciones",
                    "¿Hace cuánto no abres esa del fondo? 🤔", "Elige tú, yo te sigo 💜"), 3200);
            scheduleIdea(3800);
            return;
        }
        if (page == PanelActivity.P_IPTV) {              // channel surfing
            if (rnd.nextBoolean()) look(4, 2600); else play(rnd.nextBoolean() ? REVIEW : JUMP, true, IDLE);
            if (rnd.nextInt(3) == 0) speak(pick("¿Qué estarán dando? 📺", "Zapping, zapping… 🎛", "Avísame si encuentras algo bueno", "¿Noticias, deportes o pelis?",
                    "Con CH+ y CH− cambias de canal sin volver aquí 😉", "Yo veo lo que tú veas 🍿", "¿Habrá algún canal de anime? 🌸"), 3200);
            scheduleIdea(4200);
            return;
        }
        if (page == PanelActivity.P_SYS) {               // busy "working" on the TV
            int r = rnd.nextInt(5);
            if (r == 0) wander(new Runnable() { public void run() { play(WORK, true, IDLE); } });
            else if (r == 1) peek();
            else if (r == 2) look(4, 2400);
            else if (r == 3 && !"trabaja".equals(lastAct)) play(WORK, true, IDLE);
            else play(REVIEW, true, IDLE);
            if (rnd.nextInt(3) == 0) speak(pick("Revisando cablecitos… 🔧", "Todo funcionando por aquí ✅", "Mantén OK en Internet y te muestro la IP 🤓", "Le saco el polvo a la memoria 🧹",
                    "¿Probamos la velocidad? 🏃‍♀", "Yo me encargo de que la tele ande bien 💪", "Mantén OK sobre un aviso y lo boto 🗑"), 3200);
            scheduleIdea(4500);
            return;
        }
        if (page == PanelActivity.P_WEATHER) {
            if (rnd.nextBoolean()) look(rnd.nextBoolean() ? 0 : 1, 2600); else play(REVIEW, true, IDLE);   // mira el cielo
            if (rnd.nextBoolean() && say == null) speak(weatherChat(), 3800);
            scheduleIdea(5500);
            return;
        }
        if (page == PanelActivity.P_TIME) {
            play(rnd.nextBoolean() ? WAITING : REVIEW, true, IDLE);
            if (rnd.nextInt(3) == 0) speak(pick("Tic, tac… ⏱", "Yo te aviso cuando se cumpla", "¿Algo en el horno? Pon el temporizador 🍰", "No se me pasa ni un minuto 😉",
                    "Ojo con el tiempo de pantalla 👀", "Los recordatorios son lo mío 📌"), 3000);
            scheduleIdea(5000);
            return;
        }
        int roll = rnd.nextInt(24);
        if (roll >= 20 && say == null) {
            String[] np = nowPlaying();
            if (np != null && roll < 22) {               // comenta lo que estás viendo/escuchando
                String t = np[0].length() > 30 ? np[0].substring(0, 29) + "…" : np[0];
                if (rnd.nextBoolean()) look(4, 2500); else play(REVIEW, true, IDLE);   // mira hacia el panel
                speak(pick("¿Qué tal «" + t + "»? 👀", "Sigo atenta a «" + t + "» 🍿", "«" + t + "»… ¿está bueno?",
                        np[1].isEmpty() ? "¿Seguimos viendo esto? ▶" : "¿Te gusta " + np[1] + "? 😊", "Si quieres, desde aquí lo pausas ⏯"), 4000);
                scheduleIdea(9000);
                return;
            }
            long nt = SystemClock.uptimeMillis();
            if (nt - lastTrivia < 150_000) { play(REVIEW, true, IDLE); speak(deal(FACTS, FACT_DECK), 6000); scheduleIdea(9500); return; }
            lastTrivia = nt;
            final String[] q = TRIVIA[rnd.nextInt(TRIVIA.length)];   // adivinanza (máx. una cada 2,5 min): pregunta y después responde
            play(REVIEW, true, IDLE);
            speak("¿Sabes " + q[0] + " 🤔", 5200);
            h.postDelayed(new Runnable() { public void run() {
                if (!released && !leaving && !grumpy()) { play(JUMP, true, IDLE); speakForce(pick("Respuesta: ", "Era ", "¡Fácil! Es ") + q[1], 4500); }
            } }, 6500);
            scheduleIdea(14000);
            return;
        }
        if (roll < 5 && say == null) {                   // curiosidad
            play(REVIEW, true, IDLE);
            speak(deal(FACTS, FACT_DECK), 6000);
            scheduleIdea(9500);
            return;
        }
        if (roll < 7 && say == null) {                   // chiste
            play(WAVE, true, JUMP);
            speak(deal(JOKES, JOKE_DECK), 6000);
            scheduleIdea(9500);
            return;
        }
        if (roll < 10 && say == null) {                  // comentario suelto, según la hora
            int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            if (hr >= 23 || hr < 6) { play(WAITING, true, IDLE); speak(pick("Aaah… qué sueño 😴", "¿No es hora de dormir? 🌙", "Yo me quedo hasta que apagues 😌", "Bostezo… perdón 🥱"), 3200); }
            else {
                String t = pick(SMALL_TALK);
                if (t.contains("bailar")) dance(); else play(rnd.nextBoolean() ? WAVE : JUMP, true, IDLE);
                speak(t, 3400);
            }
            scheduleIdea(7500);
            return;
        }
        int r = rnd.nextInt(13);
        long nowD = SystemClock.uptimeMillis();
        if (r == 12 && nowD - lastAutoDance > 90_000) {  // bailar sola: de vez en cuando, no a cada rato
            lastAutoDance = nowD;
            int k = pickDance();
            dance(k);
            if (rnd.nextBoolean()) speak(danceLine(k), 2600);
            return;
        }
        if (r < 4 || r == 12) {                         // pasea y, a veces, cuenta una curiosidad al llegar
            wander(new Runnable() {
                public void run() {
                    if (say == null && rnd.nextInt(3) == 0) { play(REVIEW, true, IDLE); speak(deal(FACTS, FACT_DECK), 6000); scheduleIdea(9500); }
                    else look(4, 2200);
                }
            });
        } else if (r < 5) {
            play(JUMP, true, IDLE);
        } else if (r < 7) {
            if (!Float.isNaN(focusX)) look(dirTo(focusX - x, focusY - headY()), 2600);
            else look(4, 2200); // towards the panel
        } else if (r < 8) {
            patrol();
        } else if (r < 9) {
            peek();
        } else if (r < 10) {
            twirl();
        } else if (r < 11) {
            stretch();
        } else {
            play(REVIEW, true, IDLE);
        }
        scheduleIdea(5000);
    }

    static final String[][] TRIVIA = {
            {"cuál es el animal más rápido del mundo?", "el halcón peregrino: más de 300 km/h en picada 🦅"},
            {"cuántos corazones tiene un pulpo?", "tres 🐙💜💜💜"},
            {"cuál es el planeta más caluroso?", "Venus, aunque Mercurio esté más cerca del Sol 🪐"},
            {"qué fruta es la más cultivada del mundo?", "el tomate (sí, es fruta) 🍅"},
            {"cuántos huesos tiene una persona adulta?", "206 🦴"},
            {"cuál es el océano más grande?", "el Pacífico, el mismo de Chile 🌊"},
            {"qué animal duerme de pie?", "el caballo (aunque para soñar se acuesta) 🐴"},
            {"cuál es la capital de Australia?", "Canberra, no Sídney 😉"},
            {"de qué color es la sangre del pulpo?", "azul 🐙"},
            {"cuántas patas tiene una araña?", "ocho 🕷"},
            {"cuál es el río más largo de Chile?", "el Loa, con unos 440 km 🏞"},
            {"qué planeta tiene más lunas?", "Saturno, con más de 140 🪐"},
            {"cuánto tarda la luz del Sol en llegar a la Tierra?", "unos 8 minutos ☀"},
            {"qué animal tiene las huellas digitales parecidas a las humanas?", "el koala 🐨"},
    };

    /** {título, canal} de lo que suena ahora, o null. */
    String[] nowPlaying() {
        try {
            PanelActivity o = owner instanceof PanelActivity ? (PanelActivity) owner : null;
            if (o == null || o.controller == null || o.mediaTitle == null) return null;
            android.media.session.PlaybackState st = o.controller.getPlaybackState();
            if (st == null || st.getState() != android.media.session.PlaybackState.STATE_PLAYING) return null;
            String t = String.valueOf(o.mediaTitle.getText()), sub = o.mediaSub != null ? String.valueOf(o.mediaSub.getText()) : "";
            if (t.isEmpty() || t.startsWith("Nada en")) return null;
            int dot = sub.indexOf(" · ");
            return new String[]{t, dot > 0 ? sub.substring(0, dot) : ""};
        } catch (Throwable e) { return null; }
    }

    // ---- movimientos compuestos con las mismas animaciones

    /** Va hasta la orilla, mira para los dos lados y vuelve. */
    void patrol() {
        final float back = x;
        strollTo(minX() + (maxX() - minX()) * 0.3f, new Runnable() {
            public void run() {
                look(12, 1200);
                h.postDelayed(new Runnable() { public void run() { if (!released && !leaving && Float.isNaN(targetX)) look(4, 1200); } }, 1300);
                h.postDelayed(new Runnable() { public void run() { if (!released && !leaving && Float.isNaN(targetX)) walkTo(back, null); } }, 2700);
            }
        });
        scheduleIdea(8000);
    }

    /** Se acerca corriendo al panel, se asoma a mirar lo que eliges y vuelve caminando. */
    void peek() {
        final float back = x;
        runTo(maxX(), new Runnable() {
            public void run() {
                look(4, 1800);
                if (rnd.nextInt(3) == 0) speak(pick("¿Qué estás mirando? 👀", "A ver, a ver…", "Déjame ver más de cerca 👓", "Mmm, interesante 🤔"), 2200);
                h.postDelayed(new Runnable() { public void run() { if (!released && !leaving && Float.isNaN(targetX)) strollTo(back, null); } }, 2100);
            }
        });
        scheduleIdea(8000);
    }

    /** Gira la cabeza dando la vuelta completa y termina con un saltito. */
    void twirl() {
        targetX = Float.NaN;
        final int[] dirs = {4, 8, 12, 0, 4};
        for (int i = 0; i < dirs.length; i++) {
            final int d = dirs[i];
            h.postDelayed(new Runnable() { public void run() { if (!released && !leaving && Float.isNaN(targetX)) look(d, 700); } }, i * 450L);
        }
        h.postDelayed(new Runnable() { public void run() { if (!released && !leaving && Float.isNaN(targetX)) play(JUMP, true, IDLE); } }, dirs.length * 450L + 200);
        scheduleIdea(6500);
    }

    /** Se despereza: espera, salta y saluda. */
    void stretch() {
        targetX = Float.NaN;
        play(WAITING, true, IDLE);
        h.postDelayed(new Runnable() { public void run() { if (!released && !leaving && Float.isNaN(targetX)) play(JUMP, true, WAVE); } }, 1300);
        scheduleIdea(6500);
    }

    /** Celebra: dos saltos y un saludo. */
    void cheer() {
        targetX = Float.NaN;
        final int[] seq = {JUMP, JUMP, WAVE};
        for (int i = 0; i < seq.length; i++) {
            final int a = seq[i];
            h.postDelayed(new Runnable() { public void run() { if (!released && !leaving && Float.isNaN(targetX)) play(a, true, IDLE); } }, i * 650L);
        }
        scheduleIdea(6500);
    }

    // ------------------------------------------------------------------ reactions (called by the panel)    // ------------------------------------------------------------------ reactions (called by the panel)

    /** Elige una frase evitando las que dijo hace poco (la memoria dura mientras el servicio siga vivo). */
    static final java.util.ArrayList<String> RECENT = new java.util.ArrayList<>();

    String pick(String... o) {
        String c = o[rnd.nextInt(o.length)];
        for (int t = 0; t < 8 && RECENT.contains(c); t++) c = o[rnd.nextInt(o.length)];
        RECENT.remove(c);
        RECENT.add(c);
        if (RECENT.size() > 70) RECENT.remove(0);
        return c;
    }

    /** Baraja: no repite ninguna hasta haberlas dicho todas. */
    static final java.util.ArrayList<Integer> FACT_DECK = new java.util.ArrayList<>(), JOKE_DECK = new java.util.ArrayList<>();

    String deal(String[] all, java.util.ArrayList<Integer> deck) {
        if (deck.isEmpty()) {
            for (int i = 0; i < all.length; i++) deck.add(i);
            java.util.Collections.shuffle(deck, rnd);
        }
        return all[deck.remove(deck.size() - 1)];
    }

    void onPage(int page) {
        userActive();
        this.page = page;
        lastFocus = null;
        if (grumpy()) { look(12, 3000); return; }
        switch (page) {
            case PanelActivity.P_HOME:
                react(WAVE, pick("¿Qué hacemos?", "De vuelta al inicio 🏠", "¿Y ahora qué? 😊", "Aquí está todo a mano", "¿Algo más? 💜")); break;
            case PanelActivity.P_CAM:
                // walk closer to the panel (leaving room for her bubble) and watch the camera with you
                walkTo(minX() + (maxX() - minX()) * 0.7f, new Runnable() {
                    public void run() { look(4, 4000); speak(pick("Veamos qué pasa afuera 👀", "A ver quién anda por ahí 🕵️‍♀️", "Turno de vigilancia 👓", "¿Llegó alguien? Miremos 👀"), 3200); }
                });
                scheduleIdea(5000);
                return;
            case PanelActivity.P_APPS:
                react(JUMP, pick("¿Qué app abrimos?", "¡Las apps! ¿Cuál toca? 📱", "Elige una, yo te acompaño 🍿", "¿Vemos algo o jugamos?")); break;
            case PanelActivity.P_TIME:
                react(WAITING, pick("Yo te cuido el tiempo ⏱", "Temporizadores y recordatorios ⏰", "¿Te aviso de algo? 📌")); break;
            case PanelActivity.P_WEATHER:
                react(JUMP, null); break;
            case PanelActivity.P_SYS:
                react(WORK, pick("Revisando la tele…", "Cámara, entradas, avisos y la tele: todo junto 🧰", "A ver cómo anda todo por aquí 🔧", "Modo técnica activado 👓", "¿Vemos la cámara? Está arriba 📹")); break;
            case PanelActivity.P_IPTV:
                react(JUMP, pick("¿Qué canal vemos? 📺", "¡Canales! A ver qué están dando 📡", "Tele en vivo, qué entrete 📺", "Elige un canal y lo abro en Mochi Player 🍡")); break;
            case PanelActivity.P_CITY:
            case PanelActivity.P_SEARCH:
                react(WAITING, "Te espero mientras escribes ✍"); break;
        }
    }

    /** Reaction to the focused button, once the focus rests on it for a moment. */
    void onFocus(final String label) {
        userActive();
        if (leaving || label == null || label.equals(lastFocus)) return;
        lastFocus = label;
        h.removeCallbacks(focusReact);
        pendingFocus = label;
        h.postDelayed(focusReact, 650);
    }

    String pendingFocus;
    final Runnable focusReact = new Runnable() {
        public void run() {
            long now = SystemClock.uptimeMillis();
            if (released || atlas == null || now - lastReact < 2200 || grumpy()) return;
            if (reactTo(pendingFocus)) lastReact = now;
        }
    };

    boolean has(String l, String... keys) {
        for (String k : keys) if (l.contains(k)) return true;
        return false;
    }

    static boolean isVideoApp(String p) {
        return p != null && (p.equals("com.tmplayer") || p.equals("com.mochi.player") || p.contains("appletv") || p.contains("netflix") || p.equals("com.google.android.youtube.tv")
                || p.contains("nova") || p.contains("vlc") || p.equals("com.tcl.tv") || p.contains("disney") || p.contains("primevideo")
                || p.contains("hbo") || p.contains("com.wbd") || p.contains("crunchyroll") || p.contains("twitch"));
    }

    /** Lines for well-known apps (offline, no AI: the TV has little memory). */
    boolean reactToApp(String p) {
        if (p.equals("com.mochi.player")) { play(JUMP, true, IDLE); speak(pick("Mochi Player: ahí también estoy yo 💜", "Pega un enlace y yo lo dejo guardado para que no se corte 🍿", "¿Qué capítulo toca hoy?",
                "Ahí te guardo el video entero mientras lo ves 😉", "Mochi Player: listas, canales y capítulos 🍡", "¿Seguimos donde quedamos? ▶", "Mi app favorita… no porque salga yo, ¿eh? 😳"), 3800); return true; }
        if (p.equals("com.tmplayer")) { play(WAITING, true, IDLE); speak(pick("TMPlayer: tus canales de Telegram en la tele 📺", "¿Qué canal vemos hoy?", "¿Maratón de series? Yo traigo las palomitas 🍿",
                "¿Llegó algo nuevo a tus canales? 👀", "Telegram en pantalla grande 📺"), 3500); return true; }
        if (p.contains("appletv")) { play(REVIEW, true, IDLE); speak(pick("Apple TV: series como Severance o Ted Lasso 🍎", "Dicen que Severance es buenísima… ¿la vemos?", "Apple TV también tiene pelis para arrendar 🎬",
                "¿Algo de ciencia ficción? En Apple TV hay harto 🚀", "Ted Lasso siempre me sube el ánimo ⚽"), 3800); return true; }
        if (p.equals("com.android.vending")) { play(REVIEW, true, IDLE); speak(pick("Play Store: aquí se descargan apps ⬇", "¿Una app nueva? Ojo, que la tele tiene poca memoria 😅", "Acuérdate de actualizar las apps de vez en cuando",
                "¿Vamos de compras? 🛍", "Antes de instalar, mira cuánto espacio queda 💾"), 3800); return true; }
        if (p.contains("aurora")) { play(REVIEW, true, IDLE); speak(pick("Aurora: apps de Play sin usar tu cuenta 🔒", "Aurora Store, la tienda más privada 🦊", "Aurora: lo mismo que Play, pero calladita 🤫"), 3500); return true; }
        if (p.equals("com.google.android.youtube.tv")) { play(JUMP, true, IDLE); speak(pick("YouTube: ¿videos de gatos? 😺", "¿Música, tutoriales o algo para reírse?", "Dato: cada minuto se suben más de 500 horas de video a YouTube",
                "¿Qué salió nuevo de tus canales? 🔔", "Un video y ya… dijo nadie nunca 😅", "¿Un directo o un resumen? 🎥", "YouTube: entras por uno y sales tres horas después ⏳",
                "¿Noticias, música o gameplays? 🎮", "El primer video de YouTube dura 19 segundos. Los de ahora, no tanto 😄", "¿Ponemos música de fondo? 🎶"), 3800); return true; }
        if (p.contains("youtube.tvmusic") || p.contains("music")) { dance(); speak(pick("¡Pon música! 🎶", "Tú eliges, yo bailo 💃", "¿Algo movido o algo tranquilo? 🎧", "¡Esa canción me la sé! 🎤"), 3000); return true; }
        if (p.contains("netflix")) { play(JUMP, true, IDLE); speak(pick("Netflix: ¿peli o serie? 🍿", "Dato: Netflix empezó arrendando DVD por correo 📀", "¿Algo de terror? …yo me tapo los ojos 🙈",
                "¿Seguimos la serie o empezamos otra? 📺", "«Un capítulo más»… ya te conozco 😏", "¿Hay anime en Netflix? Yo digo que sí 🌸", "Elige rápido, que se enfría la comida 😄"), 3800); return true; }
        if (p.contains("echogram")) { play(WAVE, true, IDLE); speak(pick("Echogram: Telegram en la tele 💬", "¿Revisamos los mensajes?", "¿Te escribió alguien? 👀"), 3200); return true; }
        if (p.contains("nova")) { play(REVIEW, true, IDLE); speak(pick("Nova: tus videos guardados y los de la red 🎞", "¿Vemos algo que tengas descargado?"), 3500); return true; }
        if (p.contains("vlc")) { play(REVIEW, true, IDLE); speak(pick("VLC: el conito naranja que lo reproduce todo 🧡", "Dato: el logo de VLC es un cono porque en su universidad los coleccionaban 🚧"), 4200); return true; }
        if (p.equals("com.tcl.browser")) { play(REVIEW, true, IDLE); speak(pick("El navegador: ¿buscamos algo en internet? 🌐", "Internet en la tele… a la antigua 😄", "¿Qué vamos a buscar? 🔎"), 3200); return true; }
        if (p.equals("com.tcl.tv")) { play(WAITING, true, IDLE); speak(pick("La tele de siempre: canales y entradas 📡", "¿Volvemos a la tele normal?", "¿Noticias de la tele abierta? 📰"), 3200); return true; }
        if (p.contains("monet")) { play(WAVE, true, IDLE); speak(pick("Tu pantalla de inicio 🏠", "De vuelta a casa 🏠"), 2800); return true; }
        if (p.contains("spotify")) { dance(); speak(pick("¡Spotify! ¿Qué suena hoy? 🎧", "¿Tu lista de siempre o algo nuevo? 🎶"), 3000); return true; }
        if (p.contains("disney")) { play(JUMP, true, IDLE); speak(pick("Disney+: ¿Marvel, Pixar o Star Wars? ✨", "¿Una de Pixar para llorar un poquito? 🥲"), 3500); return true; }
        if (p.contains("primevideo")) { play(JUMP, true, IDLE); speak(pick("Prime Video: ¿qué hay de nuevo? 📦", "¿Peli de acción? 💥"), 3200); return true; }
        if (p.contains("crunchyroll")) { cheer(); speak(pick("¡Anime! Mi favorito 🌸", "¿Qué temporada estamos viendo? 🍥", "¡Crunchyroll! Yo elijo el opening 🎶"), 3500); return true; }
        if (p.contains("twitch")) { play(JUMP, true, IDLE); speak(pick("Twitch: ¿quién está en vivo? 🔴", "¿Vemos un directo? 🎮"), 3200); return true; }
        if (isVideoApp(p)) { play(JUMP, true, IDLE); speak(pick("¿Vemos algo ahí? 🍿", "¿Esa? Dale, yo me apunto 🍿", "Se ve entretenido 👀"), 2800); return true; }
        play(JUMP, true, IDLE);
        if (rnd.nextInt(3) == 0) speak(pick("¿Abrimos esa? 👀", "Mmm… ¿esa?", "¡Esa me gusta!", "¿Y esa para qué era? 🤔", "Hace rato que no la abres", "Dale, a ver qué tiene"), 2500);
        return true;
    }

    /** The panel is about to open something: tailor the goodbye. */
    String launchBye;

    void onLaunch(String p) {
        if (p == null) return;
        if (p.equals("camera")) launchBye = pick("Yo vigilo contigo 👀", "¡A ver quién anda afuera!");
        else if (p.contains("music") || p.contains("spotify")) launchBye = pick("¡Sube el volumen! 🎶", "¡A bailar! 💃");
        else if (p.equals("com.android.vending") || p.contains("aurora")) launchBye = "¡Que encuentres algo bueno! 🛍";
        else if (p.equals("com.mochi.player")) launchBye = pick("¡Nos vemos adentro! 🍡", "Te espero en Mochi Player 💜", "¡Voy corriendo para allá! 🏃‍♀");
        else if (p.equals("com.google.android.youtube.tv")) launchBye = pick("¡A YouTube! No te pierdas por horas 😄", "¡Disfruta el video! 🎥", "Si es de gatitos, me cuentas 😺");
        else if (isVideoApp(p)) launchBye = pick("¡Disfruta! Yo miro de reojo 🍿", "¡Buena elección! Que la disfrutes 🎬", "¡A ver! Yo traigo las palomitas 🍿",
                "¡Que esté buena! 🎬", "Después me cuentas cómo termina 😉", "¡Apaga la luz y a disfrutar! 🌙");
        else launchBye = pick("¡Listo, abriendo! ✨", "¡Vamos! 👋", "¡Ahí va! 💨");
    }

    boolean reactTo(String l) {
        if (l.startsWith("pkg:")) return reactToApp(l.substring(4));
        if (l.startsWith("media")) {
            // baila con la música, pero no cada vez que pasas por la tarjeta
            long nm = SystemClock.uptimeMillis();
            if (nm - lastAutoDance > 45_000) { lastAutoDance = nm; dance(); } else play(WAVE, true, IDLE);
            speak(pick("¡Me gusta esta! 🎵", "¡A bailar! 💃", "Súbele un poquito 🎶", "¡Temazo! 🎶", "Esa la tengo pegada 🎧", "¿La ponemos de nuevo? 🔁"), 3000); return true; }
        if (l.startsWith("Look")) { react(REVIEW, pick("¿Me cambio de ropa? 👗", "Elige mi look, yo me lo pongo ✨", "¿Qué color me queda mejor? 🎨", "Mantén OK y vuelvo a mi look de siempre 💜")); return true; }
        if (l.startsWith("Bailar")) { react(JUMP, pick("¿Bailamos? 🎶", "¡Ponme a bailar! 💃", "Tengo pasos nuevos 😏")); return true; }
        if (l.equals("camera")) { look(4, 3500); speak(pick("Mantén OK y la vemos en grande", "Vigilando la entrada 👀", "¿Todo tranquilo afuera? 👓"), 3000); return true; }
        if (has(l, "Ajustes")) { react(WORK, pick("Imagen, sonido y modo de la tele", "¿Le subimos el brillo? 🔆", "Ajustes rápidos de la tele ⚡")); return true; }
        if (has(l, "HDMI", "Dispositivo en")) { react(REVIEW, pick("¿Qué tenemos conectado? 🔌", "¿Cambiamos a eso? 🔌", "Mantén OK y lo dejo fijo en Inicio 📌")); return true; }
        if (l.equals("Apps")) { react(JUMP, pick("¡Abramos algo entretenido!", "¡A las apps! 📱", "¿Qué vamos a ver hoy? 🍿")); return true; }
        if (l.equals("Canales")) { react(JUMP, pick("¿Tele en vivo? 📡", "Tus listas de canales 📺", "¿Qué estarán dando ahora? 📺", "¡Zapping! 🎛")); return true; }
        if (has(l, "Avisos")) { react(REVIEW, pick("Veamos si llegó algo 🔔", "¿Alguna novedad? 🔔", "A ver qué dicen los avisos 👀")); return true; }
        if (has(l, "Apagar")) { react(WAITING, pick("¿Programamos el apagado? Yo también me iré a dormir 😴", "Mantén OK y cancelo el apagado ⏰", "¿En cuánto rato apago? 😴")); return true; }
        if (has(l, "Noche")) { look(2, 2500); speak(pick("Luz cálida para cuidar tus ojos 🌙", "Así la pantalla cansa menos 🌙", "Mantén OK y lo apago de una ☀"), 3000); return true; }
        if (has(l, "Config")) { react(WORK, pick("La configuración completa de la tele ⚙", "Aquí está todo lo serio ⚙")); return true; }
        if (has(l, "Fijar")) { react(WAVE, pick("Mantén OK sobre una app para dejarla aquí 📌", "Aquí cabe tu app favorita 📌")); return true; }
        if (l.contains("°") && page == PanelActivity.P_HOME) {
            if (weatherTip != null) { speak(rnd.nextBoolean() ? weatherTip : weatherChat(), 4500); play(REVIEW, true, IDLE); return true; }
            return false;
        }
        if (has(l, "Buscar")) { react(WAITING, pick("¿Qué buscamos? 🔍", "Pega un enlace y lo abro en Mochi Player 🍡", "¿Un video, una app o un canal? 🔍")); return true; }
        if (has(l, "Sin avisos")) { react(WAVE, pick("¡Todo al día! Nada pendiente ✨", "Ni un aviso: qué paz 😌")); return true; }
        if (has(l, "Borrar todas")) { react(WORK, "¿Los boto todos? 🗑"); return true; }
        if (has(l, "Mostrar más")) { react(JUMP, pick("¡Hay más canales! 📺", "Sigue, sigue, que quedan más 👇")); return true; }
        if (has(l, "Todos")) { react(REVIEW, "¿Todos juntos? Son hartos 😅"); return true; }
        if (l.contains(" canales")) { react(REVIEW, pick("A ver qué trae esa lista 📺", "¿Entramos? 👀", "Esa tiene buena pinta 📡")); return true; }
        if (has(l, "Abrir")) { react(JUMP, "¡Vamos! ▶"); return true; }
        if (has(l, "Quitar de Inicio")) { react(WAITING, "¿La saco de Inicio? 📌"); return true; }
        if (has(l, "Información de la app")) { react(REVIEW, "Ahí ves permisos y cuánto espacio ocupa 🔎"); return true; }
        if (has(l, "Cerrar en segundo plano")) { react(WORK, "La cierro y libero memoria 🧹"); return true; }
        if (has(l, "Desinstalar")) { play(FAILED, true, IDLE); speak(pick("¿La vas a borrar? 🥺 …Bueno, tú mandas", "¿Seguro, seguro? No hay vuelta atrás 😬", "Adiós, appcita 👋"), 3200); return true; }
        if (l.contains(" min")) { react(WAITING, pick("Yo te aviso cuando se cumpla el tiempo ⏱", "Dale, yo cuento ⏱")); return true; }
        if (has(l, "Ahora")) { react(WORK, pick("Le pregunto al cielo… ☁", "Actualizando el pronóstico 🔄")); return true; }
        if (has(l, "Cambiar ciudad")) { react(JUMP, pick("¿Vamos a otra ciudad? ✈", "¿A dónde viajamos hoy? 🧳")); return true; }
        if (has(l, "Wi")) { zoom(); speak(pick("¿Probamos qué tan rápido va el internet? 🏃‍♀", "Mantén OK y te muestro la IP y la señal 🤓", "¡Carrera contra el Wi‑Fi! 🏃‍♀"), 3200); return true; }
        if (has(l, "Cable de red", "Sin conexión")) { react(REVIEW, "Mantén OK y te muestro los datos de la red 🤓"); return true; }
        if (has(l, "Memoria", "Liberar")) { react(WORK, pick("Ordeno un poco la memoria 🧹", "Mantén OK y te cuento cuánto espacio queda 💾", "¿Cierro lo que no se usa? 🧹")); return true; }
        if (has(l, "Protector")) { react(WAITING, pick("¿Un descanso con fotos lindas? 💤", "Mantén OK para elegir el protector 🖼")); return true; }
        if (has(l, "Cuenta")) { react(REVIEW, "Aquí se cambia la cuenta de la cámara"); return true; }
        if (has(l, "Mochi")) { react(WAVE, pick("La abro en grande en Mochi Player 💜", "En Mochi Player se ve en pantalla completa 📺")); return true; }
        if (page == PanelActivity.P_IPTV && !l.isEmpty()) {
            if (rnd.nextInt(3) != 0) return false;
            play(rnd.nextBoolean() ? JUMP : REVIEW, true, IDLE);
            speak(pick("¿Ese? Dale 👍", "Ese canal me gusta 📺", "¿Qué estarán dando ahí?", "Mmm, puede ser…", "¡Ese, ese! 😄", "A ver, ponlo 👀"), 2400);
            return true;
        }
        if (page == PanelActivity.P_APPS && l.isEmpty()) { play(JUMP, true, IDLE); return true; }
        return false;
    }

    // ------------------------------------------------------------------ bailes
    // Coreografías armadas con los cuadros que ya existen + movimientos de cámara: rebote al ritmo,
    // balanceo, vuelta tipo carta (se achica de lado y se da vuelta), pasitos y espejo para usar la otra mano.

    static final class Step {
        final int row, col, fps, beats;           // col: cuadro fijo (o dirección si row == LOOK); -1 = animación en loop; -2 = un cuadro por tiempo
        final float hop, tilt, ox, flips;         // hop/ox en dp; tilt en grados; flips = vueltas completas en el paso
        final boolean mirror, snap;               // snap: inclinación de golpe (robot)
        Step(int row, int col, int fps, int beats, float hop, float tilt, float ox, boolean mirror, float flips, boolean snap) {
            this.row = row; this.col = col; this.fps = fps; this.beats = beats; this.hop = hop; this.tilt = tilt;
            this.ox = ox; this.mirror = mirror; this.flips = flips; this.snap = snap;
        }
    }

    static Step st(int row, int col, int beats, float hop, float tilt) { return new Step(row, col, 8, beats, hop, tilt, 0, false, 0, false); }

    static final String[] DANCE_NAMES = {"Saltitos", "Pasito", "Vueltita", "Robot", "Cueca", "Fiesta"};

    static Step[] choreo(int k) {
        switch (k) {
            case 0: return new Step[]{ // saltitos: rebota, saluda con una mano y con la otra, dos saltos
                    st(IDLE, -1, 4, 10, 6), new Step(WAVE, -1, 6, 2, 6, 4, 0, false, 0, false),
                    new Step(WAVE, -1, 6, 2, 6, -4, 0, true, 0, false), st(JUMP, -1, 2, 22, 0), st(JUMP, -1, 2, 22, 0),
                    st(IDLE, -1, 2, 10, 6), new Step(WAVE, 3, 6, 2, 4, 0, 0, false, 0, false)};
            case 1: return new Step[]{ // pasito pa'cá, pasito pa'llá
                    new Step(LOOK, 4, 0, 2, 9, 5, 18, false, 0, false), new Step(LOOK, 12, 0, 2, 9, -5, -18, false, 0, false),
                    new Step(LOOK, 4, 0, 2, 9, 5, 18, false, 0, false), new Step(LOOK, 12, 0, 2, 9, -5, -18, false, 0, false),
                    new Step(IDLE, -1, 6, 2, 12, 0, 0, false, 0, false), new Step(IDLE, -1, 6, 2, 0, 0, 0, false, 1, false),
                    new Step(WAVE, -1, 6, 2, 5, 0, 0, false, 0, false)};
            case 2: return new Step[]{ // vueltita
                    st(IDLE, -1, 2, 8, 5), new Step(IDLE, -1, 6, 2, 6, 0, 0, false, 1, false),
                    new Step(IDLE, -1, 6, 2, 6, 0, 0, true, 1, false), st(JUMP, -1, 2, 26, 0),
                    new Step(WAVE, -1, 6, 2, 0, 0, 0, false, 0, false)};
            case 3: return new Step[]{ // robot
                    new Step(WORK, -2, 0, 4, 0, 8, 0, false, 0, true), new Step(LOOK, 4, 0, 1, 0, 8, 0, false, 0, true),
                    new Step(LOOK, 12, 0, 1, 0, -8, 0, false, 0, true), new Step(REVIEW, -2, 0, 4, 0, 6, 0, false, 0, true),
                    new Step(LOOK, 8, 0, 2, 0, 0, 0, false, 0, true), st(JUMP, -1, 2, 18, 0)};
            case 4: return new Step[]{ // cuequita: pañuelo arriba, media vuelta y zapateo
                    new Step(WAVE, -1, 6, 2, 5, 4, 22, false, 0, false), new Step(WAVE, -1, 6, 2, 5, -4, -22, true, 0, false),
                    new Step(WAVE, -1, 6, 2, 5, 0, 0, false, 0.5f, false), new Step(WAVE, -1, 6, 2, 5, 4, 22, true, 0, false),
                    new Step(WAVE, -1, 6, 2, 5, -4, -22, false, 0, false), new Step(IDLE, -1, 12, 2, 4, 0, 0, false, 0, false),
                    st(JUMP, -1, 2, 24, 0), new Step(WAVE, 3, 6, 2, 0, 0, 0, false, 0, false)};
            default: return new Step[]{ // fiesta: tres saltos, vuelta y saludo
                    st(JUMP, -1, 2, 24, 0), st(JUMP, -1, 2, 24, 0), st(JUMP, -1, 2, 24, 0),
                    new Step(IDLE, -1, 6, 2, 8, 0, 0, false, 1, false), new Step(WAVE, -1, 6, 2, 6, 0, 0, false, 0, false)};
        }
    }

    Step[] dance;
    long lastDanceT;
    static final String[] NOTE_GLYPHS = {"♪", "♫", "♬"};
    int danceKind;
    long danceStart, beatMs = 460;
    float danceOx;                      // desplazamiento actual (para que los pasitos no salten)
    final java.util.ArrayList<float[]> notes = new java.util.ArrayList<>();   // {x, y0, t0, glyph}
    final TextPaint notePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    long lastNote;

    /** Baila una de las coreografías (k = -1: la que toque). */
    void dance() { dance(-1); }

    void dance(int k) {
        if (released || leaving || atlas == null) return;
        if (k < 0) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            boolean patrias = (c.get(java.util.Calendar.MONTH) == 8 && c.get(java.util.Calendar.DAY_OF_MONTH) >= 10) || cachedLook == AiriLook.PATRIA;
            k = patrias && rnd.nextInt(3) > 0 ? 4 : pickDance();
        }
        targetX = Float.NaN;
        arrive = null;
        h.removeCallbacks(backToIdle);
        anim = IDLE;
        once = false;
        danceKind = k;
        act("baila " + DANCE_NAMES[k]);
        dance = choreo(k);
        beatMs = k == 3 ? 520 : k == 4 ? 430 : 460;
        danceStart = SystemClock.uptimeMillis();
        danceOx = 0;
        lastNote = 0;
        int beats = 0;
        for (Step x : dance) beats += x.beats;
        scheduleIdea(beats * beatMs + 3500);
        invalidate();
    }

    int lastDance = -1;

    int pickDance() {
        int[] pool = {0, 1, 2, 3, 5, 0, 1, 2};
        int k = pool[rnd.nextInt(pool.length)];
        if (k == lastDance) k = pool[rnd.nextInt(pool.length)];
        lastDance = k;
        return k;
    }

    String danceLine(int k) {
        switch (k) {
            case 0: return pick("¡Saltitos! 🐰", "Un, dos, un, dos 🎶", "¡Arriba esas manos! 🙌");
            case 1: return pick("Pasito pa'cá, pasito pa'llá 💃", "¡Mira mis pasos! 👟", "A la derecha… ¡y a la izquierda! 🎶");
            case 2: return pick("¡Una vueltita! 🌀", "¡Vuelta y vuelta! ✨", "Me mareo… ¡pero me encanta! 😵‍💫");
            case 3: return pick("Modo robot activado 🤖", "Bip, bup… bailando 🤖", "Soy un robot muy elegante 🤖");
            case 4: return pick("¡Cuequita! 🇨🇱", "¡Viva Chile! Saquen el pañuelo 🇨🇱", "¡Zapatea, zapatea! 👞");
            default: return pick("¡Fiesta! 🎉", "¡A celebrar! 🥳", "¡Esto hay que bailarlo! 🎉");
        }
    }

    /** Baile pedido desde el menú: avisa cuál va a bailar. */
    void danceNow() {
        if (released || leaving) return;
        grumpyUntil = 0;
        int k = pickDance();
        dance(k);
        speakForce(danceLine(k), 2600);
    }

    void stopDance() {
        if (dance == null) return;
        dance = null;
        danceOx = 0;
    }

    /** Vuelta mientras se cambia de ropa (el cambio de colores queda escondido en el giro). */
    void spinFor(long ms) {
        if (released || leaving) return;
        targetX = Float.NaN;
        arrive = null;
        h.removeCallbacks(backToIdle);
        anim = IDLE;
        int beats = Math.max(2, (int) (ms / 460));
        dance = new Step[]{new Step(IDLE, -1, 6, beats, 6, 0, 0, false, beats / 2f, false)};
        danceKind = 2;
        beatMs = 460;
        danceStart = SystemClock.uptimeMillis();
        danceOx = 0;
        notes.clear();
        lastNote = Long.MAX_VALUE;   // sin notitas musicales
        invalidate();
    }

    /** Muestra el look nuevo: pose, saltito y comentario. */
    void showOff(int look) {
        stopDance();
        String n = AiriLook.NAMES[look];
        String line;
        if (look == 0) line = pick("¡De vuelta a mi look de siempre! 💜", "Lo clásico nunca falla 😌", "Yo de siempre. ¿Me extrañabas así? 😊");
        else if (look == AiriLook.PATRIA) line = pick("¡Lista pa' las fondas! 🇨🇱", "¿Cómo me veo de huasita? 🇨🇱");
        else if (look == AiriLook.NAVIDAD) line = pick("¡Ho, ho, ho! ¿Te gusta mi look navideño? 🎄", "Lista para la Navidad 🎁");
        else if (look == AiriLook.HALLOWEEN) line = pick("¡Bu! Look de Halloween 🎃", "¿Doy miedo? …¿no? 😤🎃");
        else if (AiriLook.chosen(getContext()) == AiriLook.WEATHER && AiriLook.weather(getContext()) != null) {
            Weather.Data w = AiriLook.weather(getContext());
            String e = Weather.emoji(w.code, w.day);
            line = pick("Afuera está " + e + ", así que me puse el look " + n,
                    "Me vestí según el clima: look " + n + " " + e,
                    Math.round(w.temp) + "° y " + e + "… ¡look " + n + "! ✨");
        }
        else if (AiriLook.chosen(getContext()) == AiriLook.RANDOM) line = pick("¡Sorteo de look! Me tocó " + n + " 🎲", "Hoy al azar: look " + n + " 🎲", "🎲 … ¡" + n + "! ¿Cómo me veo?");
        else line = pick("¡Look " + n + "! ¿Cómo me veo? ✨", "¿Te gusta mi look " + n + "? 💜", "Estrenando look: " + n + " ✨",
                "¡Cambio de look! ¿Me queda bien? 👓", "Look " + n + "… ¿muy atrevido? 😳");
        play(REVIEW, true, JUMP);
        speakForce(line, 3800);
        scheduleIdea(6500);
    }

    /** Runs to one side and back (speed test). */
    void zoom() {
        final float back = x;
        runTo(minX(), new Runnable() {
            public void run() { runTo(back, new Runnable() { public void run() { play(JUMP, true, IDLE); } }); }
        });
        scheduleIdea(7000);
    }

    void react(int a, String text) {
        if (grumpy()) { look(12, 3000); return; }
        play(a, true, IDLE);
        if (text != null) speak(text, 3000);
        scheduleIdea(7000);
        // y no se queda pegada: al rato camina un poquito hacia otro lado
        h.postDelayed(new Runnable() {
            public void run() {
                if (!released && !leaving && !grumpy() && dance == null && Float.isNaN(targetX) && anim == IDLE) wander(null);
            }
        }, 1800 + rnd.nextInt(1200));
    }

    void onCameraLive() {
        speak(pick("Todo tranquilo afuera 🌿", "Ya la veo. Todo en orden 👌", "¡Ahí está! Se ve tranquilo 👀", "Cámara lista. Yo vigilo 👓"), 3500);
        look(4, 3000);
    }

    void onCameraFailed() {
        play(FAILED, true, IDLE);
        speak(pick("Uy… no veo la cámara", "No me responde la cámara 😟", "Se cortó la imagen… reintento", "¿Estará desenchufada la cámara? 🔌"), 3500);
    }

    void release() {
        released = true;
        h.removeCallbacksAndMessages(null);
        atlas = null; // la hoja queda guardada en «cached» para la próxima vez
        setVisibility(GONE);
    }

    // ------------------------------------------------------------------ drawing

    @Override protected void onDraw(Canvas c) {
        Bitmap bm = atlas;
        if (bm == null || released) return;
        long now = SystemClock.uptimeMillis();

        // movement
        boolean moving = !Float.isNaN(targetX);
        if (moving) {
            float dt = Math.min(0.05f, (now - lastStep) / 1000f);
            lastStep = now;
            float rem = targetX - x, dir = Math.signum(rem), dist = Math.abs(rem);
            float acc = vmax * 3.5f;
            if (dist <= vel * vel / (2 * acc) + dp(2)) vel = Math.max(vmax * 0.22f, vel - acc * dt);
            else vel = Math.min(vmax, vel + acc * dt);
            float step = Math.min(Math.max(vel, vmax * 0.18f) * dt, dist);
            // feet locked to the ground: one sprite frame per STRIDE of real distance
            phase += step / (STRIDE * scale);
            x += dir * step;
            if (step >= dist || dir == 0) {
                vel = 0;
                x = targetX;
                targetX = Float.NaN;
                moving = false;
                Runnable a = arrive;
                arrive = null;
                play(IDLE, false, IDLE);
                if (a != null) a.run();
                if (queuedAnim >= 0 && Float.isNaN(targetX)) {
                    int q = queuedAnim;
                    queuedAnim = -1;
                    if (anim == IDLE) play(q, queuedOnce, IDLE);
                }
            }
        } else {
            // the panel may have widened (camera page): step aside
            if (leaving) { /* saying goodbye */ }
            else if (x > maxX() + dp(4)) walkTo(maxX(), null);
            else if (now > nextIdea && anim == IDLE && say == null && dance == null) idea();
        }

        // frame
        int row = anim, col;
        boolean turning = false;
        if (moving) {
            // while moving, ALWAYS the run cycle in the travel direction, feet locked to the distance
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
        } else if (moving && (anim == RUN_R || anim == RUN_L)) {
            col = ((int) phase) % FRAMES[anim];
        } else {
            int n = FRAMES[anim];
            int f = (int) ((now - animStart) * FPS[anim] / 1000);
            if (once && f >= n) {
                // lo que viene después se hace UNA vez y vuelve a quieta (antes quedaba en bucle: saltaba minutos)
                play(afterOnce, afterOnce != IDLE, IDLE);
                // after a reaction, go back to watching what you selected
                if (anim == IDLE && !Float.isNaN(focusX) && now - focusAt < 6000 && !grumpy() && !leaving) {
                    look(dirTo(focusX - x, focusY - headY()), 3000);
                    lookDir = lookTarget;
                }
                row = anim;
                f = 0;
                n = FRAMES[anim];
            }
            col = f % n;
        }

        // baile: la coreografía manda sobre el cuadro y agrega rebote, balanceo, pasitos y vueltas
        float dHop = 0, dTilt = 0, dFlip = 1, dSquash = 1;
        if (dance != null && !moving) {
            long el = now - danceStart, acc = 0;
            Step cur = null;
            for (Step stp : dance) {
                long len = stp.beats * beatMs;
                if (el < acc + len) { cur = stp; break; }
                acc += len;
            }
            if (cur == null) {
                stopDance();
                play(IDLE, false, IDLE);
                row = IDLE;
                col = 0;
            } else {
                long se = el - acc;
                float sp = se / (float) (cur.beats * beatMs);
                float bp = (el % beatMs) / (float) beatMs;
                if (cur.row == LOOK) { row = LOOK + (cur.col & 15) / 8; col = (cur.col & 15) % 8; }
                else {
                    row = cur.row;
                    int n = FRAMES[row];
                    if (cur.col >= 0) col = Math.min(cur.col, n - 1);
                    else if (cur.col == -2) col = (int) (el / beatMs) % n;
                    else if (row == JUMP) col = Math.min(n - 1, (int) (sp * n));
                    else col = (int) (se * cur.fps / 1000) % n;
                }
                if (row == JUMP) dHop = (float) Math.sin(sp * Math.PI) * dp(cur.hop);
                else if (cur.hop > 0) {
                    dHop = cur.hop * 4 * bp * (1 - bp) * dp(1);
                    dSquash = 1 - 0.05f * Math.max(0, 1 - bp * 6);
                }
                if (cur.snap) dTilt = ((el / beatMs) % 2 == 0 ? 1 : -1) * cur.tilt;
                else dTilt = cur.tilt * (float) Math.sin(Math.PI * el / (double) beatMs);
                float dt = Math.min(0.05f, (now - lastDanceT) / 1000f);
                danceOx += (dp(cur.ox) - danceOx) * Math.min(1f, dt * 7f);
                dFlip = cur.flips > 0 ? (float) Math.cos(2 * Math.PI * cur.flips * sp) : 1f;
                if (cur.mirror) dFlip = -dFlip;
                if (lastNote != Long.MAX_VALUE && el - lastNote >= 2 * beatMs) {
                    lastNote = el;
                    notes.add(new float[]{x + danceOx + (rnd.nextBoolean() ? 1 : -1) * (CW * scale * (0.22f + rnd.nextFloat() * 0.12f)),
                            getHeight() - dp(18) - 150 * scale, now, rnd.nextInt(3), rnd.nextBoolean() ? 1 : -1});
                }
            }
        } else if (danceOx != 0) danceOx = 0;
        lastDanceT = now;
        int cw = bm.getWidth() / 8, ch = bm.getHeight() / 11;
        src.set(col * cw, row * ch, col * cw + cw, row * ch + ch);
        if (DEBUG && now - lastLog > 120) { lastLog = now; android.util.Log.d("atajo.airi", "row=" + row + " col=" + col + " x=" + (int) x + (moving ? " moving" : "")); }
        float w = CW * scale, hh = CH * scale;
        float feetY = getHeight() - dp(18);
        float jump = 0;
        if (anim == JUMP) {
            float p = Math.min(1f, (now - animStart) / (FRAMES[JUMP] * 1000f / FPS[JUMP]));
            jump = (float) Math.sin(p * Math.PI) * dp(26);
        }
        jump += dHop;
        float bx0 = x + danceOx;
        float left = bx0 - w / 2, top = feetY - BASE * scale - jump;
        // soft shadow on the "floor"
        float sw = w * 0.42f * Math.max(0.3f, 1 - jump / dp(60)) * Math.max(0.35f, Math.abs(dFlip));
        tmp.set(bx0 - sw / 2, feetY - dp(5), bx0 + sw / 2, feetY + dp(5));
        c.drawOval(tmp, shadow);
        dst.set(left, top, left + w, top + hh);
        if (dTilt != 0 || dFlip != 1 || dSquash != 1) {
            c.save();
            c.rotate(dTilt, bx0, feetY - jump);
            c.scale(dFlip, dSquash, bx0, feetY - jump);
            c.drawBitmap(bm, src, dst, paint);
            c.restore();
        } else c.drawBitmap(bm, src, dst, paint);

        // notitas musicales mientras baila
        for (int i = notes.size() - 1; i >= 0; i--) {
            float[] nt = notes.get(i);
            float age = (now - nt[2]) / 1500f;
            if (age >= 1) { notes.remove(i); continue; }
            float al = age < 0.15f ? age / 0.15f : 1 - (age - 0.15f) / 0.85f;
            notePaint.setAlpha((int) (230 * al));
            float nx = nt[0] + (float) Math.sin(age * 7) * dp(6) * nt[4], ny = nt[1] - age * dp(80);
            c.drawText(NOTE_GLYPHS[(int) nt[3]], nx, ny, notePaint);
        }

        // speech bubble: wrapped, kept inside the free area (never under the panel)
        boolean bubbleAnim = false;
        if (say != null) {
            if (now > sayUntil + 250) {
                say = null;
                sayLayout = null;
            } else {
                float a = now < sayStart + 200 ? (now - sayStart) / 200f : now > sayUntil ? 1 - (now - sayUntil) / 250f : 1f;
                bubbleAnim = a < 1f;
                float zoneL = dp(16), zoneR = Math.max(zoneL + dp(120), bounds.rightLimit() - dp(20));
                float pad = dp(14), padV = dp(9);
                int maxW = (int) Math.min(dp(300), zoneR - zoneL - 2 * pad);
                if (sayLayout == null || sayLayoutW != maxW) {
                    int tw = (int) Math.ceil(Math.min(maxW, bubbleText.measureText(say)));
                    sayLayout = new StaticLayout(say, bubbleText, Math.max(1, tw), Layout.Alignment.ALIGN_NORMAL, 1.1f, 0, false);
                    sayLayoutW = maxW;
                }
                float lw = 0;
                for (int i = 0; i < sayLayout.getLineCount(); i++) lw = Math.max(lw, sayLayout.getLineWidth(i));
                float bw = lw + 2 * pad, bh = sayLayout.getHeight() + 2 * padV;
                float bx = Math.max(zoneL, Math.min(x - bw / 2, zoneR - bw));
                float by = top + dp(4) - bh - (1 - a) * dp(8);
                bubbleBg.setAlpha((int) (240 * a));
                bubbleText.setAlpha((int) (255 * a));
                float r = Math.min(bh / 2, dp(19));
                tmp.set(bx, by, bx + bw, by + bh);
                c.drawRoundRect(tmp, r, r, bubbleBg);
                float tx = Math.max(tmp.left + r, Math.min(x, tmp.right - r));
                tmp.set(tx - dp(6), by + bh - dp(7), tx + dp(6), by + bh + dp(5));
                c.drawOval(tmp, bubbleBg);
                c.save();
                c.translate(bx + pad, by + padV);
                sayLayout.draw(c);
                c.restore();
            }
        }

        // schedule the next frame: smooth while moving/jumping/fading, otherwise just at the sprite's fps
        if (moving || anim == JUMP || bubbleAnim || turning || dance != null || !notes.isEmpty()) {
            postInvalidateOnAnimation();
        } else {
            long fps = Math.max(2, FPS[anim]);
            long delay = 1000 / fps;
            if (say != null) delay = Math.min(delay, Math.max(16, sayUntil - now));
            long untilIdea = nextIdea - now;
            if (untilIdea > 0) delay = Math.min(delay, untilIdea);
            postInvalidateDelayed(Math.max(16, delay));
        }
    }
}
