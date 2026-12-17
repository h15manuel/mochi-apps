package com.mochi.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Recuadro chico arriba a la derecha con el avance de una sesión de Claude Code (gasto, % y qué está haciendo, con
 * una imagen opcional). Se maneja SOLO desde adb (el receptor exige el permiso DUMP, que tiene el shell):
 *
 *   adb shell am broadcast -a com.mochi.home.CLAUDE --es gasto "…" --ei pct 40 --es txt "…" [--es img <base64>]
 *   adb shell am broadcast -a com.mochi.home.CLAUDE --ez ocultar true
 *
 * No toca el control remoto ni roba el foco: es una capa de accesibilidad que no se puede tocar.
 */
class ClaudeOsd {
    static final String ACTION = "com.mochi.home.CLAUDE";

    private final Context c;
    private final WindowManager wm;
    private LinearLayout root;
    private TextView gasto, pct, txt;
    private View bar, barBg;
    private ImageView img;
    private int percent = -1;

    final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context ctx, Intent i) {
            try { handle(i); } catch (Exception ignored) { }
        }
    };

    ClaudeOsd(Context c) {
        this.c = c;
        this.wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
    }

    void register() {
        c.registerReceiver(rx, new IntentFilter(ACTION), "android.permission.DUMP", null);
    }

    void unregister() {
        try { c.unregisterReceiver(rx); } catch (Exception ignored) { }
        hide();
    }

    private int dp(float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    private void handle(Intent i) {
        if (i.getBooleanExtra("ocultar", false)) { hide(); return; }
        if (root == null) build();
        String g = i.getStringExtra("gasto");
        if (g != null) gasto.setText(g);
        if (i.hasExtra("pct")) {
            percent = Math.max(0, Math.min(100, i.getIntExtra("pct", 0)));
            pct.setText(percent + " %");
            final int p = percent;
            barBg.post(new Runnable() {
                public void run() {
                    bar.getLayoutParams().width = barBg.getWidth() * p / 100;
                    bar.requestLayout();
                }
            });
        }
        String t = i.getStringExtra("txt");
        if (t != null) txt.setText(t);
        String b64 = i.getStringExtra("img");
        if (b64 != null) {
            Bitmap bm = null;
            if (!b64.isEmpty()) {
                byte[] raw = Base64.decode(b64, Base64.DEFAULT);
                bm = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            }
            img.setImageBitmap(bm);
            img.setVisibility(bm == null ? View.GONE : View.VISIBLE);
        }
    }

    private TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setShadowLayer(4, 0, 1, 0xAA000000);
        return t;
    }

    private void build() {
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(9), dp(12), dp(11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xD9141218);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), 0x33FFFFFF);
        root.setBackground(bg);

        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(11, 0xFFD9A066, true);
        name.setText("Claude Code");
        head.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        pct = text(13, Color.WHITE, true);
        pct.setText("—");
        head.addView(pct);
        root.addView(head);

        FrameLayout track = new FrameLayout(c);
        barBg = track;
        GradientDrawable tb = new GradientDrawable();
        tb.setColor(0x33FFFFFF);
        tb.setCornerRadius(dp(2));
        track.setBackground(tb);
        bar = new View(c);
        GradientDrawable fb = new GradientDrawable();
        fb.setColor(0xFFD9A066);
        fb.setCornerRadius(dp(2));
        bar.setBackground(fb);
        track.addView(bar, new FrameLayout.LayoutParams(0, dp(4)));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        tl.topMargin = dp(5);
        root.addView(track, tl);

        gasto = text(10.5f, 0xFFB8B3C8, false);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gl.topMargin = dp(5);
        root.addView(gasto, gl);

        txt = text(11.5f, Color.WHITE, false);
        txt.setMaxLines(4);
        txt.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        xl.topMargin = dp(4);
        root.addView(txt, xl);

        img = new ImageView(c);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setVisibility(View.GONE);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        il.topMargin = dp(6);
        root.addView(img, il);
        img.setMaxHeight(dp(150));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(250), WindowManager.LayoutParams.WRAP_CONTENT,
                2032 /* TYPE_ACCESSIBILITY_OVERLAY */,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = dp(18);
        lp.y = dp(14);
        try {
            root.setAlpha(0f);
            wm.addView(root, lp);
            root.animate().alpha(1f).setDuration(300).start();
        } catch (Exception e) {
            root = null;
        }
    }

    void hide() {
        if (root == null) return;
        final View v = root;
        root = null;
        v.animate().alpha(0f).setDuration(300).withEndAction(new Runnable() {
            public void run() { try { wm.removeView(v); } catch (Exception ignored) { } }
        }).start();
    }
}
