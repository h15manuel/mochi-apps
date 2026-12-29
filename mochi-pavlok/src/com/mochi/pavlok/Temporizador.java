package com.mochi.pavlok;

import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Temporizador y cronómetro de la pulsera (corren en la pulsera, sin teléfono).
 * Protocolo (7001), sacado de la app oficial:
 *   configurar: 22 <largo LE 2B> <13 temporizador | 12 cronómetro> f5 <n> 01 <duración> f0 <4·k> { estímulo, 20+%/5, seg LE (bit 15 = «una vez») }…
 *               duración: < 128 s → 1 byte; si no, 2 bytes BE = 0x8000 + (s − 128). El cronómetro manda 0.
 *   control:    13 03 11 02 <11 iniciar · 13 pausar · 14 reanudar · 12 detener> <02 temporizador | 01 cronómetro>
 *   estado:     aviso 2002 = 0d <cuál> <80 corriendo · 40 pausado> <segundos LE>
 */
public class Temporizador extends Pantalla {
    static final int CRONO = 1, TEMPO = 2;
    private int cual = TEMPO;
    private JSONObject cfg;
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView reloj, estadoTxt;
    private LinearLayout botonesControl;
    private int editando = -1;   // intervalo abierto (-1 ninguno, -2 nuevo)
    private final Runnable refrescar = this::pintarReloj;
    private final Runnable tic = new Runnable() { public void run() { pintarReloj(); h.postDelayed(this, 500); } };

    // ------------------------------------------------------------------ datos y protocolo
    static JSONObject config(android.content.Context c, int cual) {
        try { return new JSONObject(Datos.p(c).getString(cual == TEMPO ? "temporizador" : "cronometro", "")); } catch (Exception e) { }
        JSONObject o = new JSONObject();
        try {   // lo que traía la pulsera
            o.put("dur", cual == TEMPO ? 60 : 0);
            JSONArray a = new JSONArray(); a.put(intervalo("zap", 50, 5, false)); o.put("intervalos", a);
        } catch (Exception e) { }
        return o;
    }
    static JSONObject intervalo(String tipo, int pct, int seg, boolean unaVez) {
        JSONObject i = new JSONObject();
        try { i.put("tipo", tipo); i.put("pct", pct); i.put("seg", seg); i.put("unaVez", unaVez); } catch (Exception e) { }
        return i;
    }
    static int codigoTipo(String t) { return "zap".equals(t) ? 3 : "beep".equals(t) ? 2 : 1; }

    static byte[] paqueteConfig(int cual, JSONObject o) {
        java.io.ByteArrayOutputStream c = new java.io.ByteArrayOutputStream();
        int d = cual == TEMPO ? Math.max(1, o.optInt("dur", 60)) : 0;
        byte[] dur = d < 128 ? new byte[]{(byte) d} : new byte[]{(byte) (0x80 | ((d - 128) >> 8)), (byte) (d - 128)};
        c.write(0xf5); c.write(1 + dur.length); c.write(1); c.write(dur, 0, dur.length);
        JSONArray a = o.optJSONArray("intervalos");
        int n = a == null ? 0 : a.length();
        c.write(0xf0); c.write(4 * n);
        for (int i = 0; i < n; i++) {
            JSONObject x = a.optJSONObject(i);
            int pct = Math.max(5, Math.min(100, x.optInt("pct", 50)));
            int seg = Math.max(1, Math.min(0x7fff, x.optInt("seg", 5)));
            c.write(codigoTipo(x.optString("tipo")));
            c.write(0x20 | (pct / 5));
            c.write(seg & 255);
            c.write(((seg >> 8) & 0x7f) | (x.optBoolean("unaVez") ? 0x80 : 0));
        }
        byte[] cuerpo = c.toByteArray();
        byte[] r = new byte[4 + cuerpo.length];
        r[0] = 0x22; r[1] = (byte) cuerpo.length; r[2] = (byte) (cuerpo.length >> 8); r[3] = (byte) (cual == TEMPO ? 0x13 : 0x12);
        System.arraycopy(cuerpo, 0, r, 4, cuerpo.length);
        return r;
    }
    static byte[] paqueteControl(int cual, int orden) { return new byte[]{0x13, 0x03, 0x11, 0x02, (byte) orden, (byte) cual}; }

    static String hms(long s) {
        s = Math.max(0, s);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) : String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }
    static String describir(JSONObject x) {
        String t = Datos.nombreTipo(x.optString("tipo"));
        int s = x.optInt("seg");
        String tiempo = s >= 60 && s % 60 == 0 ? (s / 60) + " min" : s + " s";
        return t + " " + x.optInt("pct") + " % · " + (x.optBoolean("unaVez") ? "una vez a los " : "cada ") + tiempo;
    }

    // ------------------------------------------------------------------ pantalla
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        cual = getIntent().getIntExtra("cual", TEMPO);
        construir();
    }
    @Override protected void onResume() { super.onResume(); Pulsera.de(this).oyentes.add(refrescar); h.post(tic); }
    @Override protected void onPause() { Pulsera.de(this).oyentes.remove(refrescar); h.removeCallbacks(tic); super.onPause(); }

    private void construir() {
        cfg = config(this, cual);
        int y = scroll.getScrollY();
        raiz.removeAllViews();
        raiz.addView(Estilo.botonAtras(this, v -> finish()));
        añadir(Estilo.texto(this, "Temporizador y cronómetro", 30, Color.WHITE, 750), 18, 22);
        TextView sub = Estilo.texto(this, "Corren en la pulsera, aunque el teléfono esté apagado.", 15, Estilo.TEXTO2, 600);
        añadir(sub, 8, 22);
        LinearLayout pest = chips(new String[]{"Temporizador", "Cronómetro"}, cual == TEMPO ? 0 : 1, i -> { cual = i == 0 ? TEMPO : CRONO; editando = -1; construir(); });
        añadir(pest, 18, 16);

        // ── Reloj en vivo + controles ──
        LinearLayout tr = tarjeta(Estilo.TARJETA, 28);
        tr.setGravity(Gravity.CENTER_HORIZONTAL);
        reloj = Estilo.texto(this, "", 58, Color.WHITE, 750);
        reloj.setGravity(Gravity.CENTER);
        tr.addView(reloj, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        estadoTxt = Estilo.texto(this, "", 14, Estilo.TEXTO2, 600);
        estadoTxt.setGravity(Gravity.CENTER); estadoTxt.setPadding(0, dp(6), 0, 0);
        tr.addView(estadoTxt, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        botonesControl = new LinearLayout(this);
        tr.addView(botonesControl, Estilo.lpMargen(this, 18, 0));
        TextView nota = Estilo.texto(this, "En la pulsera: mantén apretado el botón central para detenerlo.", 13, Estilo.TEXTO2, 600);
        nota.setGravity(Gravity.CENTER); nota.setPadding(0, dp(14), 0, 0);
        tr.addView(nota, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        añadir(tr, 14, 16);
        pintarReloj();

        // ── Duración (solo temporizador) ──
        if (cual == TEMPO) {
            LinearLayout td = tarjeta(Estilo.TARJETA, 28);
            td.addView(pastillaMorada("DURACIÓN"));
            int dur = cfg.optInt("dur", 60);
            LinearLayout ruedas = new LinearLayout(this);
            ruedas.setGravity(Gravity.CENTER);
            NumberPicker hh = rueda(0, 9, dur / 3600), mm = rueda(0, 59, (dur / 60) % 60), ss = rueda(0, 59, dur % 60);
            NumberPicker.OnValueChangeListener al = (p, a, nv) -> poner(cfg, "dur", Math.max(1, hh.getValue() * 3600 + mm.getValue() * 60 + ss.getValue()));
            hh.setOnValueChangedListener(al); mm.setOnValueChangedListener(al); ss.setOnValueChangedListener(al);
            ruedas.addView(conTitulo(hh, "h")); ruedas.addView(conTitulo(mm, "min")); ruedas.addView(conTitulo(ss, "s"));
            td.addView(ruedas, Estilo.lpMargen(this, 10, 0));
            añadir(td, 12, 16);
        }

        flechaAbajo();

        // ── Intervalos ──
        LinearLayout ti = tarjeta(Estilo.TARJETA, 28);
        ti.addView(pastillaMorada("MIENTRAS CORRE, LA PULSERA HACE"));
        JSONArray a = cfg.optJSONArray("intervalos");
        if (a == null) { a = new JSONArray(); poner(cfg, "intervalos", a); }
        TextView vacio = Estilo.texto(this, "Sin intervalos: solo cuenta el tiempo.", 14, Estilo.TEXTO2, 600);
        vacio.setPadding(0, dp(14), 0, 0);
        if (a.length() == 0) ti.addView(vacio);
        for (int i = 0; i < a.length(); i++) {
            final int k = i;
            JSONObject x = a.optJSONObject(i);
            if (editando == k) { ti.addView(editor(x, false)); continue; }
            LinearLayout f = fila(Datos.nombreTipo(x.optString("tipo")) + " " + x.optInt("pct") + " %", describir(x).replaceFirst("^[^·]*· ", ""), cruz(() -> { quitar(k); construir(); }));
            f.setOnClickListener(v -> { editando = k; construir(); });
            ti.addView(f);
        }
        if (editando == -2) ti.addView(editor(intervalo("vibe", 50, 15, false), true));
        else {
            TextView mas = Estilo.texto(this, "+  Añadir intervalo", 16, MORADO, 700);
            mas.setPadding(0, dp(16), 0, dp(4));
            mas.setOnClickListener(v -> { editando = -2; construir(); });
            ti.addView(mas);
        }
        añadir(ti, 6, 16);

        añadir(botonPrincipal("Guardar en la pulsera", v -> guardar(null)), 22, 16);
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private View conTitulo(NumberPicker p, String t) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.addView(p);
        TextView l = Estilo.texto(this, t, 13, Estilo.TEXTO2, 600); l.setGravity(Gravity.CENTER);
        c.addView(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        c.setLayoutParams(lp);
        return c;
    }
    private NumberPicker rueda(int min, int max, int v) {
        NumberPicker p = new NumberPicker(this);
        // Con setFormatter Android no dibuja el valor inicial (falla conocida): se usan textos fijos.
        String[] t = new String[max - min + 1];
        for (int i = 0; i < t.length; i++) t[i] = String.format(Locale.ROOT, "%02d", min + i);
        p.setMinValue(min); p.setMaxValue(max); p.setDisplayedValues(t);
        p.setValue(Math.max(min, Math.min(max, v)));
        if (android.os.Build.VERSION.SDK_INT >= 29) { p.setTextColor(Color.WHITE); p.setTextSize(Estilo.dp(this, 26)); p.setSelectionDividerHeight(0); }
        return p;
    }
    private View cruz(Runnable r) {
        TextView x = Estilo.texto(this, "✕", 18, 0xFF8A8A90, 700);
        x.setPadding(dp(12), dp(6), dp(4), dp(6));
        x.setOnClickListener(v -> r.run());
        return x;
    }
    private void quitar(int k) {
        JSONArray a = cfg.optJSONArray("intervalos"), n = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (i != k) n.put(a.opt(i));
        poner(cfg, "intervalos", n);
        Datos.p(this).edit().putString(cual == TEMPO ? "temporizador" : "cronometro", cfg.toString()).apply();
    }

    /** Editor de un intervalo: estímulo, intensidad y tiempo («cada» o «una vez a los»). */
    private View editor(JSONObject x, boolean nuevo) {
        LinearLayout e = new LinearLayout(this); e.setOrientation(LinearLayout.VERTICAL);
        e.setPadding(0, dp(14), 0, dp(6));
        e.addView(separador());
        String[] tipos = {"vibe", "beep", "zap"};
        int[] iconos = {R.drawable.ic_vibrar, R.drawable.ic_pitido, R.drawable.ic_zap};
        View[] tiles = new View[3];
        LinearLayout ft = new LinearLayout(this);
        Runnable[] pintar = new Runnable[1];
        for (int i = 0; i < 3; i++) {
            final int k = i;
            LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout circ = new FrameLayout(this);
            ImageView ic = new ImageView(this); ic.setImageResource(iconos[i]);
            circ.addView(ic, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
            col.addView(circ, new LinearLayout.LayoutParams(dp(58), dp(58)));
            TextView nm = Estilo.texto(this, TIPOS_TXT[i], 12, Estilo.TEXTO2, 600); nm.setGravity(Gravity.CENTER); nm.setPadding(0, dp(6), 0, 0);
            col.addView(nm);
            tiles[i] = circ;
            col.setOnClickListener(v -> { poner(x, "tipo", tipos[k]); pintar[0].run(); });
            ft.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        e.addView(ft);
        TextView valor = Estilo.texto(this, "", 22, Color.WHITE, 750); valor.setGravity(Gravity.CENTER); valor.setPadding(0, dp(14), 0, 0);
        e.addView(valor);
        pintar[0] = () -> {
            int sel = indiceTipo(x.optString("tipo", "vibe"));
            for (int i = 0; i < 3; i++) {
                tiles[i].setBackground(Estilo.fondo(i == sel ? MORADO : Estilo.SUB, Estilo.dp(this, 29)));
                ((ImageView) ((FrameLayout) tiles[i]).getChildAt(0)).setColorFilter(i == sel ? (i == 2 ? 0xFFFFD54F : Color.WHITE) : 0xFF8A8A90);
            }
            valor.setText(TIPOS_TXT[sel] + " " + x.optInt("pct", 50) + " %");
        };
        LinearLayout fs = deslizador(1, 20, Math.max(1, x.optInt("pct", 50) / 5), "", v -> { poner(x, "pct", v * 5); pintar[0].run(); });
        fs.getChildAt(1).setVisibility(View.GONE);
        e.addView(fs);
        pintar[0].run();

        e.addView(etiqueta("Cuándo"));
        e.addView(chips(new String[]{"Cada", "Una vez a los"}, x.optBoolean("unaVez") ? 1 : 0, i -> poner(x, "unaVez", i == 1)));
        boolean enMin = x.optInt("seg", 15) >= 60 && x.optInt("seg") % 60 == 0;
        int[] unidad = {enMin ? 60 : 1};
        NumberPicker num = rueda(1, 59, enMin ? x.optInt("seg") / 60 : Math.min(59, x.optInt("seg", 15)));
        LinearLayout ft2 = new LinearLayout(this); ft2.setGravity(Gravity.CENTER_VERTICAL);
        ft2.addView(num, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout uni = chips(new String[]{"seg", "min"}, enMin ? 1 : 0, i -> { unidad[0] = i == 1 ? 60 : 1; poner(x, "seg", num.getValue() * unidad[0]); });
        ft2.addView(uni, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f));
        num.setOnValueChangedListener((p, a, nv) -> poner(x, "seg", nv * unidad[0]));
        e.addView(ft2, Estilo.lpMargen(this, 8, 0));

        LinearLayout bot = new LinearLayout(this);
        TextView listo = boton(nuevo ? "Añadir" : "Listo", MORADO, Color.WHITE, v -> {
            if (x.optInt("seg", 0) <= 0) poner(x, "seg", num.getValue() * unidad[0]);
            if (nuevo) cfg.optJSONArray("intervalos").put(x);
            editando = -1;
            Datos.p(this).edit().putString(cual == TEMPO ? "temporizador" : "cronometro", cfg.toString()).apply();
            construir();
        });
        TextView cancelar = boton("Cancelar", Estilo.SUB, Color.WHITE, v -> { editando = -1; construir(); });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f); p2.leftMargin = dp(10);
        bot.addView(cancelar, p1); bot.addView(listo, p2);
        e.addView(bot, Estilo.lpMargen(this, 16, 0));
        return e;
    }

    // ------------------------------------------------------------------ guardar y controlar
    private void guardar(Runnable despues) {
        Datos.p(this).edit().putString(cual == TEMPO ? "temporizador" : "cronometro", cfg.toString()).apply();
        Pulsera.de(this).enviar7001(paqueteConfig(cual, cfg), false, ok -> {
            Toast.makeText(this, ok ? "Guardado en la pulsera" : "La pulsera no está conectada", Toast.LENGTH_SHORT).show();
            if (ok && despues != null) despues.run();
        });
    }
    private void control(int orden) {
        Pulsera.de(this).enviar7001(paqueteControl(cual, orden), false, ok -> { if (!ok) Toast.makeText(this, "La pulsera no está conectada", Toast.LENGTH_SHORT).show(); });
    }

    /** Reloj con el último estado que avisó la pulsera (avanza solo mientras corre). */
    private void pintarReloj() {
        if (reloj == null) return;
        long[] r = Pulsera.de(this).reloj[cual];
        int f = r == null ? 0 : (int) r[0];
        boolean corriendo = (f & 0x80) != 0 && (f & 0x40) == 0, pausado = (f & 0x40) != 0;
        long seg = r == null ? 0 : r[1] + (corriendo ? (System.currentTimeMillis() - r[2]) / 1000 : 0);
        if (r != null && !corriendo && !pausado) seg = 0;
        int dur = cfg.optInt("dur", 60);
        reloj.setText(cual == TEMPO ? hms(corriendo || pausado ? dur - seg : dur) : hms(seg));
        reloj.setTextColor(corriendo ? Color.WHITE : pausado ? 0xFFFFD54F : 0xFFB0B0B6);
        estadoTxt.setText(corriendo ? "Corriendo en la pulsera" : pausado ? "En pausa" : "Detenido");
        String clave = corriendo ? "c" : pausado ? "p" : "d";
        if (clave.equals(botonesControl.getTag())) return;
        botonesControl.setTag(clave);
        botonesControl.removeAllViews();
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f); p2.leftMargin = dp(10);
        if (corriendo) {
            botonesControl.addView(boton("Detener", 0xFF3A1A1A, 0xFFF87171, v -> control(0x12)), p1);
            botonesControl.addView(boton("Pausar", MORADO, Color.WHITE, v -> control(0x13)), p2);
        } else if (pausado) {
            botonesControl.addView(boton("Detener", 0xFF3A1A1A, 0xFFF87171, v -> control(0x12)), p1);
            botonesControl.addView(boton("Reanudar", MORADO, Color.WHITE, v -> control(0x14)), p2);
        } else {
            botonesControl.addView(boton("Iniciar", MORADO, Color.WHITE, v -> guardar(() -> control(0x11))), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private static void poner(JSONObject o, String k, Object v) { try { o.put(k, v); } catch (Exception e) { } }
}
