package com.casita.hija;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import rikka.shizuku.Shizuku;

/** Pantalla en la tele: estado de la app y botón para darle la llave de Shizuku. */
public class MainActivity extends Activity {
    private TextView status, log;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        startForegroundService(new Intent(this, HijaService.class));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#1c1420"));
        root.setPadding(96, 64, 96, 48);
        TextView title = new TextView(this);
        title.setText("Mochi Hija ✦");
        title.setTextColor(Color.parseColor("#ff9cc2"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        status = new TextView(this);
        status.setTextColor(Color.parseColor("#f8e8f1"));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        status.setPadding(0, 24, 0, 24);
        Button grant = new Button(this);
        grant.setText("Dar la llave de Shizuku");
        grant.setOnClickListener(v -> { try { Shizuku.requestPermission(7); } catch (Throwable t) { status.setText("Shizuku no está activo"); } });
        log = new TextView(this);
        log.setTextColor(Color.parseColor("#d6bfd0"));
        log.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        log.setGravity(Gravity.BOTTOM);
        root.addView(title);
        root.addView(status);
        root.addView(grant, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(log, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() { super.onResume(); tick(); }

    @Override
    protected void onPause() { super.onPause(); h.removeCallbacksAndMessages(null); }

    private void tick() {
        Core c = HijaService.core;
        status.setText("Versión " + Core.VERSION + "\nShizuku: " + (Shell.ready() ? "listo ✓ (" + Shell.lastLatencyMs + " ms)" : "sin llave")
                + "\nWi‑Fi: puerto " + (c == null ? "—" : c.store.cfg.optInt("lan_port", 8767))
                + "\nTwitch automático: " + (c != null && c.store.cfg.optBoolean("auto_enabled") ? "encendido" : "apagado"));
        log.setText(Log.tail(14));
        h.postDelayed(this::tick, 2000);
    }
}
