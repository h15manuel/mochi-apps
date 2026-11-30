package com.casita.ebook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Muestra una página ya renderizada. Sin inercia ni animaciones: arrastrar mueve, pellizcar acerca,
 * tocar avisa la zona (izquierda / centro / derecha). Con zoom pide un render nítido de lo visible.
 */
final class PageView extends View {
    interface Listener {
        void onTap(int zone); // -1 izquierda, 0 centro, 1 derecha
        void onDetail(float zoom, float tx, float ty);
        void onSize(int w, int h);
    }

    private Bitmap base;
    private Bitmap detail;
    private float dz, dtx, dty; // transformación con la que se pidió el detalle
    private float zoom = 1f, tx, ty;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix m = new Matrix();
    private final ScaleGestureDetector scaler;
    private final int slop;
    private Listener listener;
    private float lastX, lastY, downX, downY;
    private long downT;
    private boolean moved, scaling;

    PageView(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector d) {
                scaling = true;
                return base != null;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float nz = Math.max(1f, Math.min(4f, zoom * d.getScaleFactor()));
                float f = nz / zoom;
                float fx = d.getFocusX(), fy = d.getFocusY();
                tx = fx - (fx - tx) * f;
                ty = fy - (fy - ty) * f;
                zoom = nz;
                clamp();
                detail = null;
                invalidate();
                return true;
            }
        });
        scaler.setQuickScaleEnabled(false);
        setBackgroundColor(Ui.PAPER);
    }

    void setListener(Listener l) { listener = l; }

    Bitmap base() { return base; }

    /** Página nueva: zoom 1, arriba (o abajo si se viene retrocediendo). */
    void show(Bitmap b, boolean atBottom) {
        base = b;
        detail = null;
        zoom = 1f;
        tx = 0;
        ty = atBottom ? -1e9f : 0;
        clamp();
        invalidate();
    }

    /** Cambia el bitmap sin mover la vista (por ejemplo, otro modo de color). */
    void replace(Bitmap b) {
        base = b;
        detail = null;
        clamp();
        invalidate();
    }

    void setDetail(Bitmap d, float z, float x, float y) {
        if (z != zoom || x != tx || y != ty) return;
        detail = d;
        dz = z;
        dtx = x;
        dty = y;
        invalidate();
    }

    float zoom() { return zoom; }

    void resetZoom() {
        zoom = 1f;
        detail = null;
        clamp();
        invalidate();
    }

    /** Avanza o retrocede una pantalla dentro de la página si sobra contenido. false = hay que cambiar de página. */
    boolean step(int dir) {
        if (base == null) return false;
        float ch = base.getHeight() * zoom, cw = base.getWidth() * zoom;
        int vh = getHeight(), vw = getWidth();
        float margin = vh * 0.04f;
        if (ch > vh + 1) {
            float minTy = vh - ch;
            if (dir > 0 && ty > minTy + margin) {
                ty = Math.max(minTy, ty - (vh - margin * 2));
                fix();
                return true;
            }
            if (dir < 0 && ty < -margin) {
                ty = Math.min(0, ty + (vh - margin * 2));
                fix();
                return true;
            }
        }
        if (zoom > 1.01f && cw > vw + 1) {
            float minTx = vw - cw;
            if (dir > 0 && tx > minTx + 1) {
                tx = Math.max(minTx, tx - vw * 0.9f);
                ty = 0;
                fix();
                return true;
            }
            if (dir < 0 && tx < -1) {
                tx = Math.min(0, tx + vw * 0.9f);
                ty = 0;
                fix();
                return true;
            }
        }
        return false;
    }

    private void fix() {
        clamp();
        detail = null;
        invalidate();
        if (zoom > 1.01f && listener != null) listener.onDetail(zoom, tx, ty);
    }

    private void clamp() {
        if (base == null) return;
        float cw = base.getWidth() * zoom, ch = base.getHeight() * zoom;
        int vw = getWidth(), vh = getHeight();
        if (cw <= vw) tx = (vw - cw) / 2f;
        else tx = Math.max(vw - cw, Math.min(0, tx));
        if (ch <= vh) ty = (vh - ch) / 2f;
        else ty = Math.max(vh - ch, Math.min(0, ty));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        clamp();
        if (listener != null && w > 0 && h > 0) listener.onSize(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (base == null) return;
        if (detail != null && dz == zoom && dtx == tx && dty == ty) {
            c.drawBitmap(detail, 0, 0, null);
            return;
        }
        m.setScale(zoom, zoom);
        m.postTranslate(tx, ty);
        c.drawBitmap(base, m, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                downT = e.getEventTime();
                moved = false;
                scaling = false;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                moved = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (scaler.isInProgress() || e.getPointerCount() > 1) {
                    moved = true;
                    lastX = e.getX();
                    lastY = e.getY();
                    return true;
                }
                if (!moved && (Math.abs(e.getX() - downX) > slop * 2 || Math.abs(e.getY() - downY) > slop * 2)) moved = true;
                if (moved && base != null) {
                    float ch = base.getHeight() * zoom, cw = base.getWidth() * zoom;
                    if (cw > getWidth() || ch > getHeight()) {
                        tx += e.getX() - lastX;
                        ty += e.getY() - lastY;
                        clamp();
                        detail = null;
                        invalidate();
                    }
                }
                lastX = e.getX();
                lastY = e.getY();
                return true;
            case MotionEvent.ACTION_UP:
                if (!moved && !scaling && e.getEventTime() - downT < 600 && listener != null) {
                    float x = e.getX(), w = getWidth();
                    listener.onTap(x < w / 3f ? -1 : x > w * 2f / 3f ? 1 : 0);
                } else if (moved && !scaling && zoom <= 1.01f && base != null && listener != null) {
                    // Deslizar horizontal sin zoom = pasar página (si la página no se desplaza a lo ancho).
                    float dx = e.getX() - downX, dy = e.getY() - downY;
                    if (Math.abs(dx) > Ui.dp(70) && Math.abs(dx) > Math.abs(dy) * 1.5f) listener.onTap(dx < 0 ? 1 : -1);
                } else if (zoom > 1.01f && listener != null) {
                    listener.onDetail(zoom, tx, ty);
                }
                scaling = false;
                return true;
            default:
                return true;
        }
    }
}
