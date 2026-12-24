package com.mochi.twitch.tele;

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

/** Pantalla en la tele: estado, llave de Shizuku y vinculación con Mochi TV por código. */
public class MainActivity extends Activity {
    private TextView status, log, pairTitle, pairCode, pairInfo;
    private LinearLayout pairBox;
    private Button pairBtn;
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
        grant.setText("Dar permiso a Mochi Hija");
        grant.setOnClickListener(v -> { try { Shizuku.requestPermission(7); } catch (Throwable t) { status.setText("No hay nada que permitir en esta tele"); } });
        // ── vincular: código grande, IP y tiempo ──
        pairBox = new LinearLayout(this);
        pairBox.setOrientation(LinearLayout.VERTICAL);
        pairBox.setPadding(48, 32, 48, 32);
        pairBox.setBackgroundColor(Color.parseColor("#2a1f30"));
        pairTitle = text("", 26, "#ff9cc2");
        pairCode = text("", 96, "#ffffff");
        pairCode.setLetterSpacing(0.15f);
        pairInfo = text("", 18, "#f8e8f1");
        pairBox.addView(pairTitle);
        pairBox.addView(pairCode);
        pairBox.addView(pairInfo);
        pairBtn = new Button(this);
        pairBtn.setOnClickListener(v -> {
            Core c = HijaService.core;
            if (c == null) return;
            if (c.pairing.screen() != null) c.pairing.cancel(); else c.pairing.startGive();
            tick();
        });
        log = new TextView(this);
        log.setTextColor(Color.parseColor("#d6bfd0"));
        log.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        log.setGravity(Gravity.BOTTOM);
        root.addView(title);
        root.addView(status);
        root.addView(pairBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout buttons = new LinearLayout(this);
        buttons.addView(grant);
        buttons.addView(pairBtn);
        root.addView(buttons, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(log, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() { super.onResume(); tick(); }

    @Override
    protected void onPause() { super.onPause(); h.removeCallbacksAndMessages(null); }

    private TextView text(String s, int sp, String color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.parseColor(color));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    private void showPairing(Core c) {
        if (c == null) { pairBox.setVisibility(android.view.View.GONE); pairBtn.setVisibility(android.view.View.GONE); return; }
        c.pairing.ensureIfNoKeys();
        org.json.JSONObject p = c.pairing.screen();
        boolean keys = Pairing.hasKeys(c.store);
        if (p == null) {
            String last = c.pairing.lastResult();
            pairBox.setVisibility(last == null ? android.view.View.GONE : android.view.View.VISIBLE);
            pairTitle.setText(last == null ? "" : last);
            pairCode.setText("");
            pairInfo.setText("");
            pairBtn.setText("Vincular un celular");
        } else {
            pairBox.setVisibility(android.view.View.VISIBLE);
            String code = p.optString("code");
            long s = p.optLong("seconds");
            boolean receive = p.optString("mode").equals("recibir");
            pairTitle.setText(receive ? "Vincular con Mochi TV" : "Vincular un celular nuevo");
            pairCode.setText(code.length() == 6 ? code.substring(0, 3) + " " + code.substring(3) : code);
            pairInfo.setText((receive ? "En Mochi TV: Ajustes → Vincular → «Vincular tele nueva». La encuentra sola: solo escribe este código."
                    : "En el celular nuevo: Mochi TV → «Traer las claves desde mi tele» y escribe este código.")
                    + "\nEsta tele: " + p.optString("device", "") + " · " + p.optString("address", "sin Wi-Fi") + " · vence en " + (s / 60) + ":" + String.format(java.util.Locale.US, "%02d", s % 60));
            pairBtn.setText("Cancelar");
        }
        pairBtn.setVisibility(keys ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    private void tick() {
        Core c = HijaService.core;
        showPairing(c);
        status.setText("Versión " + Core.VERSION + "\nLlave: " + (Shell.ready() ? Shell.modeText() + " ✓ (" + Shell.lastLatencyMs + " ms)" : "sin llave") + (AdbLocal.fingerprint.isEmpty() || Shell.mode().equals("shizuku") ? "" : "\nHuella ADB: " + AdbLocal.fingerprint)
                + "\nWi‑Fi: puerto " + (c == null ? "—" : c.store.cfg.optInt("lan_port", 8767))
                + "\nAutomático: " + (c != null && c.store.cfg.optBoolean("auto_enabled") ? "activado" : "desactivado"));
        log.setText(Log.tail(14));
        h.postDelayed(this::tick, 2000);
    }
}
