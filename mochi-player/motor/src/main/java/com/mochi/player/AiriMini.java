package com.mochi.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

/**
 * La figura de Airi, chica: la que vive en las pantallas de Mochi Play (la mueve AiriViva), la de Ajustes y la de carga del
 * reproductor en el celular. Solo dibuja: no recibe toques ni foco. Lee nada más que las filas que usa.
 */
final class AiriMini extends View {
    /** Filas de la hoja: los gestos y, al final, las dos de mirar en 16 direcciones. */
    private static final int TODAS = Airi.LOOK + 2, MAXIMO = 6;   // 6 filas son unos 7 MB; las que no se usan se sueltan
    private static final Bitmap[] FILAS = new Bitmap[TODAS];   // compartidas; se tocan solo en el hilo principal
    private static final boolean[] PEDIDA = new boolean[TODAS], MALA = new boolean[TODAS];
    private static final long[] USADA = new long[TODAS];
    private static int look; private static int generacion;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect de = new Rect(); private final RectF a = new RectF();
    private int vueltas;   // cuántas veces repite el gesto antes de quedarse quieta (0 = mientras se vea)
    private int fila; private long desde;
    private int cuadro = -1;     // 0 o más: ese dibujo, sin moverse (mirar, dormir)
    private Bitmap previo; private int previaCol;   // lo último que se vio: queda mientras se lee la fila nueva
    boolean fija;                // sin moverse: «Reducir animaciones»

    AiriMini(Context c, int fila, int vueltas) {
        super(c);
        this.fila = fila; this.vueltas = vueltas;
        setFocusable(false); setClickable(false); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Otro look: lo leído se olvida. */
    static void ponerLook(int l) { if (l == look) return; look = l; generacion++; java.util.Arrays.fill(FILAS, null); java.util.Arrays.fill(PEDIDA, false); java.util.Arrays.fill(MALA, false); }

    /** Hace el gesto [f] desde el comienzo, [v] veces (0 = sin parar). */
    void gesto(int f, int v) { fila = f; vueltas = v; cuadro = -1; desde = SystemClock.uptimeMillis(); invalidate(); }
    void gesto(int f) { if (f != fila) gesto(f, vueltas); }
    /** Mira hacia una de las 16 direcciones (0 = arriba, en el sentido del reloj). */
    void mirar(int dir) { quieta(Airi.LOOK + (dir & 15) / 8, (dir & 15) % 8); }
    /** Camina: el paso depende de lo que avanzó, así los pies no patinan (como en Mochi Home). [px]: cuánto lleva recorrido. */
    void camina(boolean derecha, float px) {
        float paso = Airi.STRIDE * getHeight() / (float) Airi.CH;
        quieta(derecha ? Airi.RUN_R : Airi.RUN_L, paso <= 0 ? 0 : (int) (px / paso) % Airi.FRAMES[Airi.RUN_R]);
    }
    /** Un dibujo quieto. */
    void quieta(int f, int col) { if (fila == f && cuadro == col) return; fila = f; cuadro = col; invalidate(); }

    /** Al dejar la app se sueltan todas; se vuelven a leer al volver. */
    static void soltar() { generacion++; java.util.Arrays.fill(FILAS, null); java.util.Arrays.fill(PEDIDA, false); java.util.Arrays.fill(MALA, false); }
    private static void aligerar(int queda) {
        int n = 0, vieja = -1;
        for (int i = 0; i < TODAS; i++) if (FILAS[i] != null) { n++; if (i != queda && i != Airi.IDLE && (vieja < 0 || USADA[i] < USADA[vieja])) vieja = i; }
        if (n > MAXIMO && vieja >= 0) { FILAS[vieja] = null; PEDIDA[vieja] = false; }
    }

    /** Al volver a verse (aunque lo que se mostró fuera un padre), sigue moviéndose. */
    @Override protected void onVisibilityChanged(View v, int vis) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE) { desde = SystemClock.uptimeMillis(); invalidate(); } }

    @Override protected void onDraw(Canvas c) {
        Bitmap b = FILAS[fila];
        USADA[fila] = SystemClock.uptimeMillis();
        if (b == null) { pedir(); if (previo != null) dibujar(c, previo, previaCol); return; }
        if (cuadro >= 0) { dibujar(c, b, cuadro); return; }
        int n = Airi.FRAMES[fila], k = (int) ((SystemClock.uptimeMillis() - desde) * Airi.FPS[fila] / 1000);
        boolean quieta = fija || vueltas > 0 && k >= n * vueltas;
        dibujar(c, b, quieta ? 0 : k % n);
        if (!quieta) postInvalidateDelayed(1000 / Airi.FPS[fila]);
    }

    private void dibujar(Canvas c, Bitmap b, int col) {
        previo = b; previaCol = col;
        // la figura ocupa el centro de la celda: se recortan los costados vacíos
        int margen = Airi.CW / 6;
        de.set(col * Airi.CW + margen, 0, (col + 1) * Airi.CW - margen, Airi.CH);
        float e = Math.min(getWidth() / (float) de.width(), getHeight() / (float) de.height()), w = de.width() * e, h = de.height() * e;
        a.set((getWidth() - w) / 2, getHeight() - h, (getWidth() + w) / 2, getHeight());
        c.drawBitmap(b, de, a, p);
    }

    private void pedir() {
        final int f = fila, g = generacion, l = look; final Context c = getContext().getApplicationContext();
        if (!PEDIDA[f]) {
            PEDIDA[f] = true;
            new Thread(() -> {
                Bitmap x = null;
                try { x = AiriLooks.fila(c, f, l); } catch (Throwable ignored) { }   // sin ella no pasa nada: queda el texto
                final Bitmap b = x;
                H.post(() -> { if (g == generacion) { FILAS[f] = b; MALA[f] = b == null; aligerar(f); if (b != null) { desde = SystemClock.uptimeMillis(); invalidate(); } } else invalidate(); });
            }, "airi-mini").start();
        } else if (!MALA[f]) postInvalidateDelayed(300);   // otra Airi ya la está leyendo
    }
}
