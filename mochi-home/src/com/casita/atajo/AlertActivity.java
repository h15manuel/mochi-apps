package com.casita.atajo;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Bundle;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

/** Small card shown when the kitchen timer ends; any key dismisses it. */
public class AlertActivity extends Activity {
    Ringtone tone;
    final Handler h = new Handler();

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Typeface tf = Typeface.DEFAULT_BOLD;
        try {
            File f = new File("/system/fonts/Google_Sans-500-100_0-0_0.ttf");
            if (f.canRead()) tf = Typeface.createFromFile(f);
        } catch (Exception ignored) { }
        FrameLayout root = new FrameLayout(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(28), dp(22), dp(28), dp(22));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xF0ECE6F0);
        g.setCornerRadius(dp(28));
        card.setBackground(g);
        TextView e = new TextView(this);
        e.setText(getIntent().getStringExtra("emoji") != null ? getIntent().getStringExtra("emoji") : "⏰");
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        TextView t = new TextView(this);
        t.setText(getIntent().getStringExtra("title") != null ? getIntent().getStringExtra("title") : "Se terminó el temporizador");
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setTextColor(0xFF1D1B20);
        t.setTypeface(tf);
        t.setPadding(0, dp(8), 0, dp(4));
        TextView s = new TextView(this);
        s.setText("Pulsa cualquier botón para cerrar");
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        s.setTextColor(0xFF49454F);
        card.addView(e);
        card.addView(t);
        card.addView(s);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(32);
        root.addView(card, lp);
        setContentView(root);
        card.setTranslationY(-dp(80));
        card.setAlpha(0f);
        card.animate().translationY(0).alpha(1f).setDuration(450).setInterpolator(PanelActivity.SPRING).start();
        if (getIntent().getBooleanExtra("sound", true)) try {
            tone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
            if (tone == null) tone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
            if (tone != null) tone.play();
        } catch (Exception ignored) { }
        h.postDelayed(new Runnable() { public void run() { finish(); } }, 60000);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_UP) finish();
        return true;
    }

    @Override protected void onDestroy() {
        if (tone != null) try { tone.stop(); } catch (Exception ignored) { }
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
