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
 * Airi para el celular: chica, quieta en su lugar y dentro del contenido (la pantalla de carga, un vacío, su línea del Inicio).
 * Nunca flota encima de nada ni recibe toques. Solo lee la fila de dibujos que usa.
 */
final class AiriMini extends View {
    private static final Bitmap[] FILAS = new Bitmap[Airi.FRAMES.length];   // compartidas; se tocan solo en el hilo principal
    private static final boolean[] PEDIDA = new boolean[Airi.FRAMES.length], MALA = new boolean[Airi.FRAMES.length];
    private static int look; private static int generacion;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect de = new Rect(); private final RectF a = new RectF();
    private final int vueltas;   // cuántas veces repite el gesto antes de quedarse quieta (0 = mientras se vea)
    private int fila; private long desde;
    boolean fija;                // sin moverse: «Reducir animaciones»

    AiriMini(Context c, int fila, int vueltas) {
        super(c);
        this.fila = fila; this.vueltas = vueltas;
        setFocusable(false); setClickable(false); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Otro look: lo leído se olvida. */
    static void ponerLook(int l) { if (l == look) return; look = l; generacion++; java.util.Arrays.fill(FILAS, null); java.util.Arrays.fill(PEDIDA, false); java.util.Arrays.fill(MALA, false); }

    void gesto(int f) { if (f == fila) return; fila = f; desde = SystemClock.uptimeMillis(); invalidate(); }

    /** Al volver a verse (aunque lo que se mostró fuera un padre), sigue moviéndose. */
    @Override protected void onVisibilityChanged(View v, int vis) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE) { desde = SystemClock.uptimeMillis(); invalidate(); } }

    @Override protected void onDraw(Canvas c) {
        final Bitmap b = FILAS[fila];
        if (b == null) { pedir(); return; }
        int n = Airi.FRAMES[fila], k = (int) ((SystemClock.uptimeMillis() - desde) * Airi.FPS[fila] / 1000);
        boolean quieta = fija || vueltas > 0 && k >= n * vueltas;
        int col = quieta ? 0 : k % n;
        // la figura ocupa el centro de la celda: se recortan los costados vacíos
        int margen = Airi.CW / 6;
        de.set(col * Airi.CW + margen, 0, (col + 1) * Airi.CW - margen, Airi.CH);
        float e = Math.min(getWidth() / (float) de.width(), getHeight() / (float) de.height()), w = de.width() * e, h = de.height() * e;
        a.set((getWidth() - w) / 2, getHeight() - h, (getWidth() + w) / 2, getHeight());
        c.drawBitmap(b, de, a, p);
        if (!quieta) postInvalidateDelayed(1000 / Airi.FPS[fila]);
    }

    private void pedir() {
        final int f = fila, g = generacion, l = look; final Context c = getContext().getApplicationContext();
        if (!PEDIDA[f]) {
            PEDIDA[f] = true;
            new Thread(() -> {
                Bitmap x = null;
                try { x = AiriLooks.fila(c, f, l); } catch (Throwable ignored) { }   // sin ella no pasa nada: queda el texto
                final Bitmap b = x;
                H.post(() -> { if (g == generacion) { FILAS[f] = b; MALA[f] = b == null; if (b != null) { desde = SystemClock.uptimeMillis(); invalidate(); } } });
            }, "airi-mini").start();
        } else if (!MALA[f]) postInvalidateDelayed(300);   // otra Airi ya la está leyendo
    }
}
