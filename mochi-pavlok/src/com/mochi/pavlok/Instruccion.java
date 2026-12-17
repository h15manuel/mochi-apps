package com.mochi.pavlok;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Pantalla de pruebas guiadas (se abre por adb): instrucción grande + cuenta regresiva + lo que avisa la pulsera en vivo.
 * Solo muestra texto: no cambia nada en la pulsera.
 *   adb shell am start -n com.mochi.pavlok/.Instruccion --es titulo "…" --es texto "…" --ei cuenta 3
 *   --ez cerrar true la cierra.
 */
public class Instruccion extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView titulo, texto, numero, registro;
    private final Runnable refrescar = this::pintarRegistro;
    private final Runnable vivo = new Runnable() { public void run() { pintarRegistro(); h.postDelayed(this, 700); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true); setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK); getWindow().setNavigationBarColor(Color.BLACK);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL); r.setGravity(Gravity.CENTER_HORIZONTAL);
        r.setBackgroundColor(Color.BLACK);
        int p = Estilo.dpi(this, 26);
        r.setPadding(p, Estilo.dpi(this, 60), p, p);
        TextView marca = Estilo.texto(this, "PRUEBA CON CLAUDE", 12, 0xFFB39DFA, 750);
        marca.setLetterSpacing(0.14f); marca.setGravity(Gravity.CENTER);
        r.addView(marca);
        titulo = Estilo.texto(this, "", 34, Color.WHITE, 750); titulo.setGravity(Gravity.CENTER);
        titulo.setPadding(0, Estilo.dpi(this, 18), 0, 0);
        r.addView(titulo);
        texto = Estilo.texto(this, "", 20, Estilo.TEXTO2, 600); texto.setGravity(Gravity.CENTER);
        texto.setPadding(0, Estilo.dpi(this, 14), 0, 0); texto.setLineSpacing(0, 1.2f);
        r.addView(texto);
        numero = Estilo.texto(this, "", 150, 0xFF8B5CF6, 750); numero.setGravity(Gravity.CENTER);
        r.addView(numero, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView et = Estilo.texto(this, "LO QUE DICE LA PULSERA", 12, 0xFFB39DFA, 750);
        et.setLetterSpacing(0.14f);
        r.addView(et);
        registro = Estilo.texto(this, "", 13, 0xFFB0B0B6, 0);
        registro.setPadding(0, Estilo.dpi(this, 8), 0, 0);
        registro.setMaxLines(7);
        r.addView(registro, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(r);
        Servicio.iniciar(this);
        aplicar(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); aplicar(i); }

    private void aplicar(Intent i) {
        if (i.getBooleanExtra("cerrar", false)) { finish(); return; }
        titulo.setText(i.getStringExtra("titulo") != null ? i.getStringExtra("titulo") : "");
        texto.setText(i.getStringExtra("texto") != null ? i.getStringExtra("texto") : "");
        h.removeCallbacksAndMessages(null);
        h.post(vivo);
        int c = i.getIntExtra("cuenta", 0);
        String ahora = i.getStringExtra("ahora") != null ? i.getStringExtra("ahora") : "¡Ahora!";
        if (c <= 0) { numero.setText(i.getStringExtra("grande") != null ? i.getStringExtra("grande") : ""); return; }
        numero.setTextSize(150);
        for (int k = 0; k <= c; k++) {
            final int n = c - k;
            h.postDelayed(() -> {
                if (n > 0) { numero.setTextSize(150); numero.setText(String.valueOf(n)); }
                else { numero.setTextSize(64); numero.setText(ahora); }
            }, k * 1000L);
        }
    }

    private void pintarRegistro() {
        String[] l = Pulsera.de(this).registro().split("\n");
        StringBuilder s = new StringBuilder();
        int n = 0;
        for (String x : l) {
            if (x.contains("Botón") || x.contains("alarma") || x.contains("Alarma") || x.contains("Temporizador") || x.contains("Cronómetro") || x.contains("Conectada") || x.contains("Desconectada")) {
                s.append(x).append('\n');
                if (++n >= 7) break;
            }
        }
        registro.setText(s.toString().trim());
    }

    @Override protected void onResume() { super.onResume(); Pulsera.de(this).oyentes.add(refrescar); }
    @Override protected void onPause() { Pulsera.de(this).oyentes.remove(refrescar); super.onPause(); }
    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy(); }
}
