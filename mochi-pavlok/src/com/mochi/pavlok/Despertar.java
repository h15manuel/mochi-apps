package com.mochi.pavlok;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONObject;

/** Pantalla de la alarma: manda avisos a la pulsera cada cierto tiempo y sube a zap si no te levantas. */
public class Despertar extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private JSONObject a;
    private long id;
    private int intento = 0;
    private long inicio;
    private TextView hora, estado;
    private PowerManager.WakeLock wl;
    private boolean terminado = false;
    static final long MAXIMO = 10 * 60000L;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true); setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK); getWindow().setNavigationBarColor(Color.BLACK);

        id = getIntent().getLongExtra("id", -1);
        a = id == -2 ? Datos.buscar(this, "alarmas_prueba", id) : Datos.buscar(this, "alarmas", id);
        if (a == null) { finish(); return; }
        Alarmas.migrar(a);
        if (a.optInt("dias", 0) == 0 && !getIntent().getBooleanExtra("prueba", false)) {
            try { a.put("activa", false); } catch (Exception e) { }
            Datos.guardar(this, "alarmas", a);
        }
        if (!getIntent().getBooleanExtra("prueba", false)) { Alarmas.limpiarPospuesta(this); Alarmas.programar(this); }
        Servicio.iniciar(this);
        Pulsera.de(this).conectar();
        wl = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pavlok:alarma");
        wl.acquire(MAXIMO + 60000);

        construir();
        inicio = System.currentTimeMillis();
        h.post(paso);
        h.post(reloj);
    }

    private final Runnable reloj = new Runnable() { public void run() {
        hora.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        h.postDelayed(this, 5000);
    }};

    private final Runnable paso = new Runnable() { public void run() {
        if (terminado) return;
        if (System.currentTimeMillis() - inicio > MAXIMO) {
            estado.setText("Se detuvo sola después de 10 minutos");
            Datos.anotar(Despertar.this, "Alarma sin respuesta, se detuvo a los 10 min");
            terminar(false); return;
        }
        intento++;
        int vib = a.optInt("vib", 0), pit = a.optInt("pit", 0), zap = a.optInt("zap", 0);
        boolean subir = zap > 0 && intento > a.optInt("intentos", 3);
        Pulsera p = Pulsera.de(Despertar.this);
        StringBuilder que = new StringBuilder();
        if (subir) { p.estimulo("zap", zap, 1, "despertador"); que.append("Zap ").append(zap).append(" %"); }
        else {
            if (vib > 0) { p.estimulo("vibe", vib, 2, "despertador"); que.append("Vibración ").append(vib).append(" %"); }
            if (pit > 0) { p.estimulo("beep", pit, 1, "despertador"); que.append(que.length() > 0 ? " + " : "").append("pitido ").append(pit).append(" %"); }
            if (que.length() == 0) que.append("Solo el teléfono");
        }
        int intervalo = a.optInt("intervalo", 30);
        String sig;
        if (zap > 0 && !subir) {
            int quedan = a.optInt("intentos", 3) - intento;
            sig = quedan <= 0 ? "Si no te levantas, el próximo es zap " + zap + " %" : "Zap en " + (quedan + 1) + " avisos más";
        } else sig = "Siguiente aviso en " + intervalo + " s";
        estado.setText("Aviso " + intento + " · " + que + "\n" + sig);
        h.postDelayed(this, intervalo * 1000L);
    }};

    private void construir() {
        Context c = this;
        LinearLayout raiz = new LinearLayout(c);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setGravity(Gravity.CENTER_HORIZONTAL);
        raiz.setBackgroundColor(Color.BLACK);
        raiz.setPadding(Estilo.dpi(c, 24), Estilo.dpi(c, 90), Estilo.dpi(c, 24), Estilo.dpi(c, 40));

        hora = Estilo.texto(c, "", 84, Color.WHITE, 750);
        hora.setGravity(Gravity.CENTER);
        raiz.addView(hora);
        TextView t = Estilo.texto(c, a.optString("nombre", "").isEmpty() ? "Hora de levantarse" : a.optString("nombre"), 20, Estilo.TEXTO2, 600);
        t.setGravity(Gravity.CENTER); t.setPadding(0, Estilo.dpi(c, 10), 0, 0);
        raiz.addView(t);
        estado = Estilo.texto(c, "", 15, 0xFFFFD54F, 600);
        estado.setGravity(Gravity.CENTER); estado.setPadding(0, Estilo.dpi(c, 28), 0, 0);
        estado.setLineSpacing(0, 1.3f);
        raiz.addView(estado);

        View relleno = new View(c);
        raiz.addView(relleno, new LinearLayout.LayoutParams(1, 0, 1f));

        BotonMantener ya = new BotonMantener(c, "Mantén para apagar", () -> {
            Datos.anotar(this, "Alarma apagada en el aviso " + intento);
            terminar(true);
        });
        raiz.addView(ya, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Estilo.dpi(c, 76)));

        TextView posp = Estilo.texto(c, "Posponer " + a.optInt("posponer", 5) + " min", 17, Color.WHITE, 600);
        posp.setGravity(Gravity.CENTER);
        posp.setBackground(Estilo.fondo(Estilo.HUB, Estilo.dp(c, 38)));
        posp.setMinHeight(Estilo.dpi(c, 64));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pp.topMargin = Estilo.dpi(c, 14);
        posp.setOnClickListener(v -> {
            Alarmas.posponer(this, id, a.optInt("posponer", 5));
            Datos.anotar(this, "Alarma pospuesta " + a.optInt("posponer", 5) + " min");
            terminar(true);
        });
        Estilo.presionable(posp);
        raiz.addView(posp, pp);
        setContentView(raiz);
    }

    private void terminar(boolean cerrar) {
        terminado = true;
        Pulsera.de(this).limpiarPendientes();   // nada de avisos atrasados después de apagar
        h.removeCallbacks(paso);
        if (wl != null && wl.isHeld()) wl.release();
        if (cerrar) finish();
    }

    @Override public void onBackPressed() { /* no se apaga con Atrás */ }
    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); if (wl != null && wl.isHeld()) wl.release(); super.onDestroy(); }

    /** Botón que se llena mientras lo mantienes apretado (1,5 s), para no apagarlo dormido de un toque. */
    static class BotonMantener extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final String texto; final Runnable listo;
        float avance = 0; ValueAnimator anim;
        BotonMantener(Context c, String t, Runnable r) { super(c); texto = t; listo = r; p.setTypeface(Estilo.letra(750)); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                if (anim != null) anim.cancel();
                anim = ValueAnimator.ofFloat(avance, 1f);
                anim.setDuration((long) (1500 * (1 - avance))); anim.setInterpolator(new LinearInterpolator());
                anim.addUpdateListener(an -> { avance = (float) an.getAnimatedValue(); invalidate(); if (avance >= 1f) { anim.removeAllUpdateListeners(); listo.run(); } });
                anim.start();
                return true;
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                if (anim != null) anim.cancel();
                if (avance < 1f) { anim = ValueAnimator.ofFloat(avance, 0f); anim.setDuration(250); anim.addUpdateListener(an -> { avance = (float) an.getAnimatedValue(); invalidate(); }); anim.start(); }
                return true;
            }
            return true;
        }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), hh = getHeight(), r = hh / 2f;
            p.setColor(0xFF2A2A30); cv.drawRoundRect(new RectF(0, 0, w, hh), r, r, p);
            cv.save(); cv.clipRect(0, 0, w * avance, hh);
            p.setColor(0xFFFFD54F); cv.drawRoundRect(new RectF(0, 0, w, hh), r, r, p);
            cv.restore();
            p.setColor(avance > 0.5f ? Color.BLACK : Color.WHITE);
            p.setTextSize(Estilo.dp(getContext(), 19)); p.setTextAlign(Paint.Align.CENTER);
            cv.drawText(texto, w / 2, hh / 2 - (p.descent() + p.ascent()) / 2, p);
        }
    }
}
