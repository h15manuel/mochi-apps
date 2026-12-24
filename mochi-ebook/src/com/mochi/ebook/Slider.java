package com.mochi.ebook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Control deslizante plano para tinta: sin animación; se arrastra o se usa con − / +. */
final class Slider extends View {
    interface Listener { void onValue(int v, boolean done); }

    private int max = 100, value;
    private Listener listener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Slider(Context c) { super(c); }

    void setMax(int m) { max = Math.max(1, m); invalidate(); }

    int max() { return max; }

    int value() { return value; }

    void setValue(int v) {
        v = Math.max(0, Math.min(max, v));
        if (v == value) return;
        value = v;
        invalidate();
    }

    void setListener(Listener l) { listener = l; }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = Ui.dp(12), track = Ui.dp(14), sw = Ui.dp(2);
        float left = r, right = w - r, cy = h / 2f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sw);
        p.setColor(Ui.INK);
        c.drawRoundRect(left, cy - track / 2, right, cy + track / 2, track / 2, track / 2, p);
        float x = left + (right - left) * value / max;
        p.setStyle(Paint.Style.FILL);
        if (x > left + 1) c.drawRoundRect(left, cy - track / 2, x, cy + track / 2, track / 2, track / 2, p);
        c.drawCircle(x, cy, r, p);
        p.setColor(Ui.PAPER);
        c.drawCircle(x, cy, r - Ui.dp(4), p);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            float r = Ui.dp(12);
            float f = (e.getX() - r) / Math.max(1f, getWidth() - 2 * r);
            int v = Math.round(Math.max(0f, Math.min(1f, f)) * max);
            boolean changed = v != value;
            value = v;
            if (changed) invalidate();
            if (listener != null && (changed || a == MotionEvent.ACTION_UP)) listener.onValue(v, a == MotionEvent.ACTION_UP);
            return true;
        }
        return a == MotionEvent.ACTION_CANCEL || super.onTouchEvent(e);
    }

    /** Fila «Título ........ valor» + [−] [control] [+]. Devuelve {cabecera, fila}. */
    static LinearLayout block(Context c, String title, TextView valueOut, Slider s, int step) {
        LinearLayout box = Ui.col(c);
        LinearLayout head = Ui.row(c);
        head.addView(Ui.line(c, title, 18, Ui.BOLD, Ui.INK), Ui.lp(0, -2, 1));
        head.addView(valueOut);
        box.addView(head, Ui.margins(Ui.lp(-1, -2), 4, 0, 4, 6));
        LinearLayout row = Ui.row(c);
        row.addView(Ui.iconButton(c, "minus", v -> s.nudge(-step)));
        row.addView(s, Ui.margins(Ui.lp(0, Ui.dp(56), 1), 10, 0, 10, 0));
        row.addView(Ui.iconButton(c, "plus", v -> s.nudge(step)));
        box.addView(row);
        return box;
    }

    void nudge(int d) {
        int v = Math.max(0, Math.min(max, value + d));
        value = v;
        invalidate();
        if (listener != null) listener.onValue(v, true);
    }
}
