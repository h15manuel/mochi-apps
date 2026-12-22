package com.mochi.pavlok;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Base de las pantallas: fondo negro, columna con scroll y piezas al estilo Mochy. */
public abstract class Pantalla extends Activity {
    protected LinearLayout raiz;
    protected ScrollView scroll;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.BLACK); getWindow().setNavigationBarColor(Color.BLACK);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Estilo.FONDO);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setPadding(0, Estilo.dpi(this, 20), 0, Estilo.dpi(this, 48));
        scroll.addView(raiz);
        setContentView(scroll);
    }

    int dp(float v) { return Estilo.dpi(this, v); }

    void añadir(View v, int arriba, int lados) { raiz.addView(v, Estilo.lpMargen(this, arriba, lados)); }

    void cabecera(String titulo, String sub, boolean atras) {
        if (atras) raiz.addView(Estilo.botonAtras(this, v -> finish()));
        añadir(Estilo.texto(this, titulo, atras ? 34 : 44, Color.WHITE, 750), atras ? 18 : 14, 22);
        if (sub != null) añadir(Estilo.texto(this, sub, 15, Estilo.TEXTO2, 600), 8, 22);
    }

    LinearLayout tarjeta(int color, int radio) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(Estilo.fondo(color, Estilo.dp(this, radio)));
        t.setPadding(dp(20), dp(18), dp(20), dp(18));
        return t;
    }

    void grupo(String s) {
        TextView t = Estilo.texto(this, s.toUpperCase(), 12, 0xFFB39DFA, 750);
        t.setLetterSpacing(0.14f);
        añadir(t, 30, 30);
    }

    TextView etiqueta(String s) {
        TextView t = Estilo.texto(this, s, 14, Estilo.TEXTO2, 600);
        t.setPadding(0, dp(16), 0, dp(8));
        return t;
    }

    /** Fila con título, subtítulo y algo a la derecha (interruptor, flecha…). */
    LinearLayout fila(String titulo, String sub, View derecha) {
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(0, dp(10), 0, dp(10));
        f.setMinimumHeight(dp(56));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        TextView t = Estilo.texto(this, titulo, 17, Color.WHITE, 600);
        tx.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = Estilo.texto(this, sub, 13, Estilo.TEXTO2, 600);
            s.setPadding(0, dp(4), 0, 0); s.setLineSpacing(0, 1.15f);
            tx.addView(s);
        }
        f.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (derecha != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = dp(12);
            f.addView(derecha, p);
        }
        return f;
    }

    View divisor() {
        View d = new View(this); d.setBackgroundColor(Estilo.DIVISOR);
        d.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return d;
    }

    /** Botón tipo píldora. */
    TextView boton(String s, int fondo, int color, View.OnClickListener l) {
        TextView b = Estilo.texto(this, s, 16, color, 700);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(14), dp(18), dp(14));
        b.setMinHeight(dp(52));
        b.setBackground(Estilo.fondo(fondo, Estilo.dp(this, 26)));
        b.setOnClickListener(l);
        Estilo.presionable(b);
        return b;
    }

    /** Grupo de opciones donde solo una queda marcada. */
    interface AlElegir { void elegido(int i); }
    LinearLayout chips(String[] textos, int marcado, AlElegir al) {
        LinearLayout f = new LinearLayout(this);
        List<TextView> lista = new ArrayList<>();
        for (int i = 0; i < textos.length; i++) {
            final int k = i;
            TextView t = Estilo.texto(this, textos[i], 15, Color.WHITE, 600);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(6), dp(12), dp(6), dp(12));
            t.setMinHeight(dp(46));
            t.setMaxLines(1);   // si no cabe, la letra se achica en vez de partirse en dos líneas
            t.setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            lista.add(t);
            t.setOnClickListener(v -> { pintar(lista, k); al.elegido(k); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) p.leftMargin = dp(6);
            f.addView(t, p);
        }
        pintar(lista, marcado);
        return f;
    }
    void pintar(List<TextView> l, int k) {
        for (int i = 0; i < l.size(); i++) {
            boolean on = i == k;
            l.get(i).setBackground(Estilo.fondo(on ? Color.WHITE : Estilo.SUB, Estilo.dp(this, 23)));
            l.get(i).setTextColor(on ? Color.BLACK : Color.WHITE);
        }
    }

    /** Deslizador 1–max con el valor a la derecha. */
    interface AlMover { void movido(int v); }
    LinearLayout deslizador(int min, int max, int valor, String sufijo, AlMover al) {
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min); s.setProgress(valor - min);
        android.content.res.ColorStateList morado = android.content.res.ColorStateList.valueOf(0xFF8B5CF6);
        s.setProgressTintList(morado); s.setThumbTintList(morado);
        s.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF55555A));
        TextView v = Estilo.texto(this, valor + sufijo, 17, Color.WHITE, 700);
        v.setMinWidth(dp(64)); v.setGravity(Gravity.END);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean u) { v.setText((p + min) + sufijo); al.movido(p + min); }
            public void onStartTrackingTouch(SeekBar sb) { }
            public void onStopTrackingTouch(SeekBar sb) { }
        });
        f.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        f.addView(v);
        return f;
    }

    // ---- Piezas del diseño «Si… / Entonces…» (compartidas por todas las pantallas) ----
    static final int MORADO = 0xFF8B5CF6;

    /** Pastilla morada con texto en mayúsculas («SI», «ENTONCES», «CUÁNDO»…). */
    TextView pastillaMorada(String s) {
        TextView t = Estilo.texto(this, s, 12, Color.WHITE, 750);
        t.setLetterSpacing(0.12f);
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        t.setBackground(Estilo.fondo(MORADO, Estilo.dp(this, 14)));
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }
    /** Flecha ↓ entre dos tarjetas. */
    void flechaAbajo() {
        TextView f = Estilo.texto(this, "↓", 22, 0xFF55555A, 700);
        f.setGravity(Gravity.CENTER);
        añadir(f, 6, 16);
    }
    /** Separador con aire, dentro de una tarjeta. */
    View separador() {
        View d = divisor();
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) d.getLayoutParams();
        p.topMargin = dp(16); p.bottomMargin = dp(16);
        return d;
    }
    /** Título de una sección dentro de una tarjeta, con explicación opcional. */
    View tituloSeccion(String t, String sub) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, 0, 0, dp(10));
        l.addView(Estilo.texto(this, t, 17, Color.WHITE, 700));
        if (sub != null) {
            TextView s = Estilo.texto(this, sub, 13, Estilo.TEXTO2, 600);
            s.setPadding(0, dp(4), 0, 0); s.setLineSpacing(0, 1.15f);
            l.addView(s);
        }
        return l;
    }
    /** Botón principal morado y grande. */
    TextView botonPrincipal(String s, View.OnClickListener l) {
        TextView b = boton(s, MORADO, Color.WHITE, l);
        b.setMinHeight(dp(60)); b.setTextSize(18);
        return b;
    }

    static final String[] TIPOS = {"vibe", "beep", "zap"};
    static final String[] TIPOS_TXT = {"Vibración", "Pitido", "Zap"};
    static int indiceTipo(String t) { for (int i = 0; i < TIPOS.length; i++) if (TIPOS[i].equals(t)) return i; return 0; }

    Context c() { return this; }
}
