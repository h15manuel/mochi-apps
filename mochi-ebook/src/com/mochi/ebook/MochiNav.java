package com.mochi.ebook;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * Navegación propia (opcional): barra flotante con Atrás, Inicio y Recientes, gestos de borde y captura.
 * No lee el contenido de las apps (sin tipos de evento ni canRetrieveWindowContent).
 */
public class MochiNav extends AccessibilityService implements SharedPreferences.OnSharedPreferenceChangeListener {
    private WindowManager wm;
    private Store store;
    private View bar, edgeRight, edgeBottom;

    @Override
    protected void onServiceConnected() {
        Ui.init(this);
        store = Store.get(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        store.p.registerOnSharedPreferenceChangeListener(this);
        build();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }

    @Override public void onInterrupt() { }

    @Override
    public void onDestroy() {
        if (store != null) store.p.unregisterOnSharedPreferenceChangeListener(this);
        clear();
        super.onDestroy();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (key != null && key.startsWith("nav_")) build();
    }

    private void clear() {
        for (View v : new View[]{bar, edgeRight, edgeBottom}) {
            if (v != null) try { wm.removeView(v); } catch (Exception ignored) { }
        }
        bar = edgeRight = edgeBottom = null;
    }

    private WindowManager.LayoutParams params(int w, int h, int gravity) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = gravity;
        lp.windowAnimations = 0;
        return lp;
    }

    private void build() {
        clear();
        if (store.navGestures()) {
            edgeRight = edge(true);
            wm.addView(edgeRight, params(Ui.dp(14), -1, Gravity.END | Gravity.CENTER_VERTICAL));
            edgeBottom = edge(false);
            wm.addView(edgeBottom, params(-1, Ui.dp(14), Gravity.BOTTOM));
        }
        int pos = store.navPos();
        int size = new int[]{44, 56, 68}[Math.max(0, Math.min(2, store.navSize()))];
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(pos == 0 ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        l.setBackground(Ui.box(Ui.PAPER, Ui.INK, size / 2f, 2));
        l.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        l.addView(button("back", size, () -> performGlobalAction(GLOBAL_ACTION_BACK)));
        l.addView(button("home", size, () -> performGlobalAction(GLOBAL_ACTION_HOME)));
        l.addView(button("recents", size, () -> performGlobalAction(GLOBAL_ACTION_RECENTS)));
        if (store.navShot()) l.addView(button("shot", size, this::screenshot));
        bar = l;
        int g = pos == 0 ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                : (pos == 1 ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL;
        WindowManager.LayoutParams lp = params(-2, -2, g);
        lp.x = pos == 0 ? 0 : Ui.dp(6);
        lp.y = pos == 0 ? Ui.dp(6) : 0;
        wm.addView(bar, lp);
    }

    private View button(String icon, int sizeDp, Runnable r) {
        ImageView v = new ImageView(this);
        v.setImageDrawable(new Icon(icon));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = Ui.dp(sizeDp * 0.24f);
        v.setPadding(pad, pad, pad, pad);
        v.setBackground(Ui.roundPress(sizeDp / 2f));
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(sizeDp), Ui.dp(sizeDp)));
        v.setOnClickListener(x -> r.run());
        return v;
    }

    private void screenshot() {
        // La barra no debe salir en la captura.
        View b = bar;
        if (b != null) b.setVisibility(View.INVISIBLE);
        Light.UI.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), 250);
        Light.UI.postDelayed(() -> { if (b != null) b.setVisibility(View.VISIBLE); }, 1500);
    }

    /** Franja invisible en el borde: deslizar hacia adentro = Atrás (derecha) o Inicio (abajo). */
    private View edge(boolean right) {
        View v = new View(this);
        final float[] down = new float[2];
        v.setOnTouchListener((x, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                down[0] = e.getRawX();
                down[1] = e.getRawY();
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
                if (right && dx < -Ui.dp(50) && Math.abs(dx) > Math.abs(dy)) performGlobalAction(GLOBAL_ACTION_BACK);
                if (!right && dy < -Ui.dp(50) && Math.abs(dy) > Math.abs(dx)) performGlobalAction(GLOBAL_ACTION_HOME);
            }
            return true;
        });
        return v;
    }
}
