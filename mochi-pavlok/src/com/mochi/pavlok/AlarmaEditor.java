package com.mochi.pavlok;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;
import org.json.JSONObject;

/** Detalles de una alarma: hora, días, nombre, y estímulos. Todo se guarda en la pulsera. */
public class AlarmaEditor extends Pantalla {
    static final int MORADO = 0xFF8B5CF6;
    private JSONObject a;
    private boolean nueva;
    private final TextView[] dias = new TextView[7];
    private final View[] tiles = new View[3];
    private final TextView[] porcentajes = new TextView[3];
    private static final String[] CLAVES = {"vib", "pit", "zap"};
    private static final String[] NOMBRES = {"Vibración", "Pitido", "Zap"};
    private static final int[] ICONOS = {R.drawable.ic_vibrar, R.drawable.ic_pitido, R.drawable.ic_zap};
    private int elegido = 0;
    private TextView tituloDeslizador, etiquetaVeces, linea;
    private LinearLayout cajaVeces;
    private static final String[] VECES = {"vibN", "pitN", "zapN"};
    private static final int[] VECES_DEF = {5, 5, 2};
    private android.widget.SeekBar deslizador;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        long id = getIntent().getLongExtra("id", -1);
        a = id < 0 ? null : Datos.buscar(this, "alarmas", id);
        nueva = a == null;
        if (nueva) a = Alarmas.nueva();
        else Alarmas.migrar(a);

        // Cabecera: atrás + basura
        LinearLayout cab = new LinearLayout(this);
        cab.setGravity(Gravity.CENTER_VERTICAL);
        View atras = Estilo.botonAtras(this, v -> finish());
        cab.addView(atras);
        cab.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        if (!nueva) {
            FrameLayout bor = new FrameLayout(this);
            bor.setBackground(Estilo.fondo(0xFF3A1A1A, Estilo.dp(this, 20)));
            ImageView i = new ImageView(this); i.setImageResource(R.drawable.ic_basura); i.setColorFilter(0xFFF87171);
            bor.addView(i, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(40), dp(40));
            p.rightMargin = dp(20); p.topMargin = dp(12);
            bor.setOnClickListener(v -> borrar());
            Estilo.presionable(bor);
            cab.addView(bor, p);
        }
        raiz.addView(cab);
        añadir(Estilo.texto(this, nueva ? "Nueva alarma" : "Detalles de alarma", 34, Color.WHITE, 750), 18, 22);

        // ── Tarjeta CUÁNDO: hora, días y nombre ──
        LinearLayout tc = tarjeta(Estilo.TARJETA, 28);
        tc.addView(pastillaMorada("CUÁNDO"));
        TimePicker tp = new TimePicker(this, null, 0, R.style.Rueda);
        tp.setIs24HourView(true);
        tp.setHour(a.optInt("hora", 7)); tp.setMinute(a.optInt("minuto", 0));
        tp.setOnTimeChangedListener((v, h, m) -> { poner("hora", h); poner("minuto", m); if (linea != null) pintarLinea(); });
        LinearLayout.LayoutParams ptp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ptp.gravity = Gravity.CENTER_HORIZONTAL;
        tc.addView(tp, ptp);
        tc.addView(separador());
        tc.addView(tituloSeccion("Repetir", null));
        LinearLayout fd = new LinearLayout(this);
        for (int i = 0; i < 7; i++) {
            final int k = i;
            TextView t = Estilo.texto(this, Datos.DIAS[i], 17, Color.WHITE, 750);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> { poner("dias", a.optInt("dias") ^ (1 << k)); pintarDias(); });
            Estilo.presionable(t);
            dias[i] = t;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(42), 1f);
            if (i > 0) p.leftMargin = dp(6);
            fd.addView(t, p);
        }
        tc.addView(fd);
        TextView nd = Estilo.texto(this, "", 13, Estilo.TEXTO2, 600);
        nd.setPadding(0, dp(12), 0, 0);
        nd.setTag("notaDias");
        tc.addView(nd);
        tc.addView(separador());
        tc.addView(tituloSeccion("Nombre", null));
        EditText nombre = new EditText(this);
        nombre.setText(a.optString("nombre", "")); nombre.setHint("+  ej: Trabajo"); nombre.setHintTextColor(0xFF6B6B70);
        nombre.setTextColor(Color.WHITE); nombre.setTextSize(16); nombre.setTypeface(Estilo.letra(600)); nombre.setSingleLine(true);
        nombre.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        nombre.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)});
        nombre.setBackground(Estilo.fondo(Estilo.SUB, Estilo.dp(this, 22))); nombre.setPadding(dp(18), dp(13), dp(18), dp(13));
        tc.addView(nombre);
        añadir(tc, 20, 16);
        pintarDias();

        flechaAbajo();

        // ── Tarjeta LA PULSERA HACE: estímulos, escalada y posponer ──
        LinearLayout te = tarjeta(Estilo.TARJETA, 28);
        te.addView(pastillaMorada("LA PULSERA HACE"));
        LinearLayout ft = new LinearLayout(this);
        ft.setPadding(0, dp(18), 0, 0);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout circ = new FrameLayout(this);
            ImageView ic = new ImageView(this); ic.setImageResource(ICONOS[i]);
            circ.addView(ic, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
            col.addView(circ, new LinearLayout.LayoutParams(dp(64), dp(64)));
            TextView pc = Estilo.texto(this, "", 17, Color.WHITE, 700);
            pc.setPadding(0, dp(10), 0, 0); pc.setGravity(Gravity.CENTER);
            col.addView(pc);
            TextView nm = Estilo.texto(this, NOMBRES[i], 12, Estilo.TEXTO2, 600);
            nm.setPadding(0, dp(4), 0, 0); nm.setGravity(Gravity.CENTER);
            col.addView(nm);
            tiles[i] = circ; porcentajes[i] = pc;
            col.setOnClickListener(v -> { elegido = k; pintarEstimulos(); });
            Estilo.presionable(col);
            ft.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        te.addView(ft);
        tituloDeslizador = Estilo.texto(this, "", 24, Color.WHITE, 750);
        tituloDeslizador.setGravity(Gravity.CENTER);
        tituloDeslizador.setPadding(0, dp(20), 0, dp(4));
        te.addView(tituloDeslizador);
        LinearLayout fs = deslizador(0, 100, 0, " %", v -> { poner(CLAVES[elegido], v > 0 && v < 5 ? 5 : v); pintarEstimulos(); });   // 0 = apagado; si no, 5–100 como la oficial
        deslizador = (android.widget.SeekBar) fs.getChildAt(0);
        fs.getChildAt(1).setVisibility(View.GONE);
        te.addView(fs);
        TextView nz = Estilo.texto(this, "En 0 % queda apagado.", 13, Estilo.TEXTO2, 600);
        nz.setGravity(Gravity.CENTER); nz.setPadding(0, dp(6), 0, 0);
        te.addView(nz);
        // Veces del estímulo elegido
        etiquetaVeces = etiqueta("");
        te.addView(etiquetaVeces);
        cajaVeces = new LinearLayout(this);
        te.addView(cajaVeces);
        te.addView(separador());
        // Escalada de la pulsera: un estímulo por paso, separados por el intervalo
        te.addView(tituloSeccion("Tiempo entre cada paso", "La pulsera va por turnos: vibración, pitido y zap, y repite hasta que la detengas. Lo apagado se salta."));
        te.addView(deslizador(5, 60, a.optInt("intervalo", 15), " s", v -> { poner("intervalo", v); pintarLinea(); }));
        linea = Estilo.texto(this, "", 15, Color.WHITE, 600);
        linea.setPadding(dp(16), dp(14), dp(16), dp(14)); linea.setLineSpacing(0, 1.35f);
        linea.setBackground(Estilo.fondo(Estilo.SUB, Estilo.dp(this, 18)));
        te.addView(linea, Estilo.lpMargen(this, 12, 0));
        te.addView(separador());
        Estilo.Interruptor sPos = new Estilo.Interruptor(this, a.optBoolean("posponer", true));
        View fPos = fila("Permitir posponer", "Desde la pulsera o el teléfono", sPos);
        fPos.setOnClickListener(v -> { boolean n = !a.optBoolean("posponer", true); poner("posponer", n); sPos.poner(n, true); });
        te.addView(fPos);
        añadir(te, 6, 16);
        pintarEstimulos();

        // Botones
        LinearLayout botones = new LinearLayout(this); botones.setOrientation(LinearLayout.VERTICAL);
        TextView guardar = botonPrincipal("Guardar", v -> {
            poner("nombre", nombre.getText().toString().trim()); poner("activa", true);
            guardar();
        });
        botones.addView(guardar);
        añadir(botones, 24, 16);
    }

    private void pintarDias() {
        int d = a.optInt("dias");
        for (int i = 0; i < 7; i++) {
            boolean on = (d & (1 << i)) != 0;
            dias[i].setBackground(Estilo.fondo(on ? MORADO : Estilo.SUB, Estilo.dp(this, 21)));
            dias[i].setTextColor(on ? Color.WHITE : 0xFF8A8A90);
        }
        View n = raiz.findViewWithTag("notaDias");
        if (n != null) ((TextView) n).setText(d == 0 ? "Sin días marcados: suena una sola vez." : Datos.textoDias(d));
    }

    private void pintarEstimulos() {
        for (int i = 0; i < 3; i++) {
            int v = a.optInt(CLAVES[i], 0);
            boolean sel = i == elegido;
            tiles[i].setBackground(Estilo.fondo(sel ? MORADO : (v > 0 ? 0xFF2E2440 : Estilo.SUB), Estilo.dp(this, 32)));
            ((ImageView) ((FrameLayout) tiles[i]).getChildAt(0)).setColorFilter(v > 0 || sel ? (i == 2 ? 0xFFFFD54F : Color.WHITE) : 0xFF6B6B70);
            int mostrar = v;
            porcentajes[i].setText(v == 0 ? "Apagado" : mostrar + " %");
            porcentajes[i].setTextColor(v == 0 ? 0xFF6B6B70 : Color.WHITE);
        }
        int v = a.optInt(CLAVES[elegido], 0);
        tituloDeslizador.setText(NOMBRES[elegido] + (v == 0 ? " apagado" : " " + v + " %"));
        if (deslizador.getProgress() != v) deslizador.setProgress(v);
        if (cajaVeces != null) {
            final int k = elegido;
            String[] nombresVeces = {"Vibraciones", "Pitidos", "Zaps"};
            etiquetaVeces.setText(nombresVeces[k] + " por paso");
            cajaVeces.removeAllViews();
            int[] op = {1, 2, 3, 4, 5};
            cajaVeces.addView(chips(new String[]{"1", "2", "3", "4", "5"}, Math.max(0, a.optInt(VECES[k], VECES_DEF[k]) - 1), i -> { poner(VECES[k], op[i]); pintarLinea(); }),
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            pintarLinea();
        }
    }

    /** «07:00:00 vibración · 07:00:15 pitido · 07:00:30 zap» según lo que esté prendido. */
    private void pintarLinea() {
        if (linea == null) return;
        int iv = a.optInt("intervalo", 15), t = 0;
        String[] nom = {"Vibración", "Pitido", "Zap"};
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            int v = a.optInt(CLAVES[i], 0);
            if (v == 0) continue;
            int seg = a.optInt("hora") * 3600 + a.optInt("minuto") * 60 + t;
            s.append(s.length() > 0 ? "\n" : "").append(String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", (seg / 3600) % 24, (seg / 60) % 60, seg % 60))
             .append("   ").append(nom[i]).append(" ").append(v).append(" % × ").append(a.optInt(VECES[i], VECES_DEF[i]));
            t += iv;
        }
        if (s.length() == 0) s.append("Todo apagado: la alarma no hará nada");
        else if (a.optInt("zap", 0) > 0) s.append("\n\nEl zap llega ").append(t - iv).append(" s después de que empieza");
        linea.setText(s);
    }

    private void guardar() {
        if (a.optInt("dias", 127) == 0) {
            Toast.makeText(this, "Elige al menos un día (la pulsera no guarda alarmas de una sola vez).", Toast.LENGTH_LONG).show();
            return;
        }
        // Todo vive en la pulsera y sin «garantías»: se apaga normal (AO 01) y se borran los datos de garantías de la app oficial.
        poner("pulsera", true); poner("garantia", false); poner("ao", 1);
        a.remove("sn"); a.remove("extra");
        Datos.guardar(this, "alarmas", a);
        Alarmas.programar(this);
        Toast.makeText(this, "Guardando en la pulsera…", Toast.LENGTH_SHORT).show();
        Alarmas.sincronizarPulsera(this, a, ok -> {
            Toast.makeText(this, ok ? "Alarma guardada en la pulsera" : "La pulsera no está conectada: se guarda apenas se conecte", Toast.LENGTH_LONG).show();
            finish();
        });
    }

    private void borrar() {
        Datos.borrar(this, "alarmas", a.optLong("id"));
        Alarmas.programar(this);
        Alarmas.sincronizarPulsera(this, null, ok -> finish());   // reescribe la lista sin esta
    }

    private static int idx(int[] a, int v) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return 0; }
    private void poner(String k, Object v) { try { a.put(k, v); } catch (Exception e) { } }
}
