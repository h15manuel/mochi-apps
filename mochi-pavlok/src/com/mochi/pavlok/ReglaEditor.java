package com.mochi.pavlok;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;

/**
 * Regla al estilo de Rutinas: tarjeta «Si…» (app, de quién —solo mensajería— y qué dice) y tarjeta «Entonces…» (qué hace la pulsera).
 */
public class ReglaEditor extends Pantalla {
    static final int MORADO = 0xFF8B5CF6, MORADO_OSC = 0xFF2E2440;
    private JSONObject r;
    private boolean nueva;
    private final List<String> de = new ArrayList<>(), palabras = new ArrayList<>();
    private LinearLayout cajaSi, selector, listaApps;
    private final List<String[]> apps = new ArrayList<>(); // {nombre, paquete}
    private boolean selectorAbierto = false;
    private String filtroApps = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        long id = getIntent().getLongExtra("id", -1);
        r = id < 0 ? null : Datos.buscar(this, "reglas", id);
        nueva = r == null;
        if (nueva) {
            r = new JSONObject();
            try { r.put("id", System.currentTimeMillis()); r.put("app", "*"); r.put("appNombre", "Cualquier app");
                r.put("tipo", "vibe"); r.put("intensidad", 50); r.put("veces", 1); r.put("activa", true); } catch (Exception e) { }
        }
        separar(r.optString("de", ""), de);
        separar(r.optString("palabras", ""), palabras);

        raiz.addView(Estilo.botonAtras(this, v -> finish()));
        añadir(Estilo.texto(this, nueva ? "Nueva regla" : "Editar regla", 34, Color.WHITE, 750), 18, 22);

        cajaSi = tarjeta(Estilo.TARJETA, 28);
        añadir(cajaSi, 20, 16);
        pintarSi();

        // Flecha entre las dos tarjetas
        TextView flecha = Estilo.texto(this, "↓", 22, 0xFF55555A, 700);
        flecha.setGravity(Gravity.CENTER);
        añadir(flecha, 6, 16);

        LinearLayout entonces = tarjeta(Estilo.TARJETA, 28);
        entonces.addView(pastilla("ENTONCES"));
        entonces.addView(Estilo.texto(this, "La pulsera hace", 15, Estilo.TEXTO2, 600), Estilo.lpMargen(this, 12, 0));
        construirEntonces(entonces);
        añadir(entonces, 6, 16);

        LinearLayout botones = new LinearLayout(this); botones.setOrientation(LinearLayout.VERTICAL);
        TextView guardar = boton("Guardar", MORADO, Color.WHITE, v -> guardar());
        guardar.setMinHeight(dp(60)); guardar.setTextSize(18);
        botones.addView(guardar);
        if (!nueva) botones.addView(boton("Borrar regla", 0xFF3A1A1A, 0xFFF87171, v -> { Datos.borrar(this, "reglas", r.optLong("id")); finish(); }), Estilo.lpMargen(this, 10, 0));
        añadir(botones, 24, 16);
    }

    // ------------------------------------------------------------------ tarjeta «Si…»
    private void pintarSi() {
        juntarPendientes(cajaSi);   // no perder lo escrito al redibujar
        cajaSi.removeAllViews();
        String pkg = r.optString("app", "*");
        boolean chat = !pkg.equals("*") && Mensajeria.es(this, pkg);
        cajaSi.addView(pastilla("SI"));

        // App
        LinearLayout fa = new LinearLayout(this);
        fa.setGravity(Gravity.CENTER_VERTICAL);
        fa.setPadding(0, dp(14), 0, dp(6));
        fa.addView(iconoApp(pkg, 48));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(14), 0, 0, 0);
        tx.addView(Estilo.texto(this, chat ? "Te escriben por" : "Llega una notificación de", 13, Estilo.TEXTO2, 600));
        TextView nom = Estilo.texto(this, r.optString("appNombre", "Cualquier app"), 20, Color.WHITE, 750);
        nom.setPadding(0, dp(4), 0, 0);
        tx.addView(nom);
        fa.addView(tx, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView cambiar = Estilo.texto(this, selectorAbierto ? "Cerrar" : "Cambiar", 14, MORADO, 700);
        fa.addView(cambiar);
        fa.setOnClickListener(v -> { selectorAbierto = !selectorAbierto; pintarSi(); });
        cajaSi.addView(fa);

        if (selectorAbierto) { cajaSi.addView(selectorApps()); return; }

        // De quién (solo mensajería)
        if (chat) {
            cajaSi.addView(divisorCon());
            cajaSi.addView(titulo("De", "La persona o el grupo. Vacío = de cualquiera."));
            cajaSi.addView(etiquetas(de, "Agregar persona o grupo"));
            List<String> rec = new ArrayList<>(Oyente.recientes(this, pkg));
            rec.removeAll(de);
            if (!rec.isEmpty()) {
                TextView t = Estilo.texto(this, "Te escribieron hace poco", 13, Estilo.TEXTO2, 600);
                t.setPadding(0, dp(14), 0, dp(2));
                cajaSi.addView(t);
                cajaSi.addView(sugerencias(rec.subList(0, Math.min(12, rec.size())), de));
            }
        }

        // Qué dice
        cajaSi.addView(divisorCon());
        cajaSi.addView(titulo(chat ? "Y el mensaje dice" : "Y el texto dice", "Basta con una palabra. Da igual mayúsculas o tildes. Vacío = cualquiera."));
        cajaSi.addView(etiquetas(palabras, "Agregar palabra"));
    }

    private View titulo(String t, String sub) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, dp(4), 0, dp(8));
        l.addView(Estilo.texto(this, t, 17, Color.WHITE, 700));
        TextView s = Estilo.texto(this, sub, 13, Estilo.TEXTO2, 600);
        s.setPadding(0, dp(4), 0, 0); s.setLineSpacing(0, 1.15f);
        l.addView(s);
        return l;
    }

    private View divisorCon() {
        View d = divisor();
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) d.getLayoutParams();
        p.topMargin = dp(14); p.bottomMargin = dp(14);
        return d;
    }

    /** Pastillas moradas con ✕ para lo elegido + campo para agregar. */
    private View etiquetas(List<String> lista, String pista) {
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL);
        List<View> piezas = new ArrayList<>();
        for (String s : lista) {
            TextView c = pieza(s + "  ✕", Color.WHITE, MORADO);
            c.setOnClickListener(x -> { lista.remove(s); pintarSi(); });
            piezas.add(c);
        }
        if (!piezas.isEmpty()) v.addView(envolver(piezas));
        EditText e = new EditText(this);
        e.setHint("+  " + pista); e.setHintTextColor(0xFF6B6B70); e.setTextColor(Color.WHITE); e.setTextSize(15);
        e.setTypeface(Estilo.letra(600)); e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setBackground(Estilo.fondo(Estilo.SUB, Estilo.dp(this, 22)));
        e.setPadding(dp(18), dp(13), dp(18), dp(13));
        e.setOnEditorActionListener((tv, a, ev) -> {
            for (String s : e.getText().toString().split(",")) { s = s.trim(); if (!s.isEmpty() && !lista.contains(s)) lista.add(s); }
            pintarSi();
            return true;
        });
        e.setTag(lista);   // para guardar lo que quede escrito sin apretar «listo»
        v.addView(e, Estilo.lpMargen(this, piezas.isEmpty() ? 0 : 10, 0));
        return v;
    }

    /** Pastillas grises para tocar y agregar. */
    private View sugerencias(List<String> nombres, List<String> destino) {
        List<View> piezas = new ArrayList<>();
        for (String s : nombres) {
            TextView c = pieza("+ " + s, 0xFFD6D6DA, Estilo.SUB);
            c.setOnClickListener(x -> { if (!destino.contains(s)) destino.add(s); pintarSi(); });
            piezas.add(c);
        }
        return envolver(piezas);
    }

    private TextView pieza(String s, int color, int fondo) {
        TextView c = Estilo.texto(this, s, 14, color, 600);
        c.setSingleLine(true); c.setEllipsize(TextUtils.TruncateAt.END);
        c.setMaxWidth(getResources().getDisplayMetrics().widthPixels - dp(100));
        c.setPadding(dp(14), dp(9), dp(14), dp(9));
        c.setBackground(Estilo.fondo(fondo, Estilo.dp(this, 20)));
        Estilo.presionable(c);
        return c;
    }

    /** Acomoda las pastillas en filas según el ancho disponible. */
    private View envolver(List<View> piezas) {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        int max = getResources().getDisplayMetrics().widthPixels - dp(80), ancho = 0;
        LinearLayout fila = null;
        for (View p : piezas) {
            p.measure(0, 0);
            int w = p.getMeasuredWidth() + dp(8);
            if (fila == null || ancho + w > max) {
                fila = new LinearLayout(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(8);
                col.addView(fila, lp);
                ancho = 0;
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            fila.addView(p, lp);
            ancho += w;
        }
        return col;
    }

    private TextView pastilla(String s) {
        TextView t = Estilo.texto(this, s, 12, Color.WHITE, 750);
        t.setLetterSpacing(0.12f);
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        t.setBackground(Estilo.fondo(MORADO, Estilo.dp(this, 14)));
        t.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private View iconoApp(String pkg, int tam) {
        ImageView ic = new ImageView(this);
        if (!pkg.equals("*")) { try { ic.setImageDrawable(getPackageManager().getApplicationIcon(pkg)); } catch (Exception e) { } }
        else {
            ic.setImageResource(R.drawable.ic_mas); ic.setColorFilter(Color.WHITE);
            ic.setBackground(Estilo.fondo(MORADO_OSC, Estilo.dp(this, tam / 2f)));
            ic.setPadding(dp(tam / 4f), dp(tam / 4f), dp(tam / 4f), dp(tam / 4f));
        }
        ic.setLayoutParams(new LinearLayout.LayoutParams(dp(tam), dp(tam)));
        return ic;
    }

    // ------------------------------------------------------------------ elegir app: mensajería primero
    private View selectorApps() {
        selector = new LinearLayout(this); selector.setOrientation(LinearLayout.VERTICAL);
        EditText filtro = new EditText(this);
        filtro.setHint("Buscar app…"); filtro.setHintTextColor(0xFF6B6B70); filtro.setTextColor(Color.WHITE); filtro.setTextSize(15);
        filtro.setTypeface(Estilo.letra(600)); filtro.setSingleLine(true);
        filtro.setBackground(Estilo.fondo(Estilo.SUB, Estilo.dp(this, 22)));
        filtro.setPadding(dp(18), dp(13), dp(18), dp(13));
        filtro.setText(filtroApps);
        filtro.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { filtroApps = s.toString(); pintarApps(); }
            public void afterTextChanged(Editable e) { }
        });
        selector.addView(filtro, Estilo.lpMargen(this, 12, 0));
        listaApps = new LinearLayout(this); listaApps.setOrientation(LinearLayout.VERTICAL);
        selector.addView(listaApps);
        if (apps.isEmpty()) {
            TextView cargando = Estilo.texto(this, "Cargando apps…", 14, Estilo.TEXTO2, 600);
            cargando.setPadding(0, dp(14), 0, dp(6));
            listaApps.addView(cargando);
            new Thread(() -> {
                PackageManager pm = getPackageManager();
                List<ResolveInfo> l = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
                List<String[]> res = new ArrayList<>();
                java.util.Set<String> ya = new java.util.HashSet<>();
                for (ResolveInfo ri : l) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || !ya.add(pkg)) continue;
                    res.add(new String[]{ri.loadLabel(pm).toString(), pkg});
                }
                Collections.sort(res, (x, y) -> x[0].compareToIgnoreCase(y[0]));
                runOnUiThread(() -> { apps.clear(); apps.addAll(res); pintarApps(); });
            }).start();
        } else pintarApps();
        return selector;
    }

    private void pintarApps() {
        if (listaApps == null || apps.isEmpty()) return;
        listaApps.removeAllViews();
        String f = Datos.plano(filtroApps);
        List<String[]> chat = new ArrayList<>(), otras = new ArrayList<>();
        for (String[] a : apps) {
            if (!f.isEmpty() && !Datos.plano(a[0]).contains(f)) continue;
            (Mensajeria.es(this, a[1]) ? chat : otras).add(a);
        }
        if (f.isEmpty()) filaApp(new String[]{"Cualquier app", "*"});
        if (!chat.isEmpty()) { listaApps.addView(seccion("Mensajería · puedes elegir de quién")); for (String[] a : chat) filaApp(a); }
        if (!otras.isEmpty()) { listaApps.addView(seccion("Otras apps")); int n = 0; for (String[] a : otras) { if (++n > 50) break; filaApp(a); } }
    }

    private View seccion(String s) {
        TextView t = Estilo.texto(this, s.toUpperCase(), 11, Estilo.TEXTO2, 0);
        t.setPadding(0, dp(18), 0, dp(4));
        return t;
    }

    private void filaApp(String[] a) {
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding(0, dp(8), 0, dp(8));
        fila.addView(iconoApp(a[1], 38));
        TextView t = Estilo.texto(this, a[0], 16, Color.WHITE, 600);
        t.setPadding(dp(14), 0, 0, 0);
        fila.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (a[1].equals(r.optString("app", "*"))) fila.addView(Estilo.texto(this, "✓", 18, MORADO, 750));
        fila.setOnClickListener(v -> {
            poner("app", a[1]); poner("appNombre", a[0]);
            if (!Mensajeria.es(this, a[1])) de.clear();
            selectorAbierto = false; filtroApps = ""; pintarSi();
        });
        listaApps.addView(fila);
    }

    // ------------------------------------------------------------------ tarjeta «Entonces…»
    private final View[] tiles = new View[3];
    private TextView valor;
    private android.widget.SeekBar deslizador;

    private void construirEntonces(LinearLayout t) {
        LinearLayout ft = new LinearLayout(this);
        ft.setPadding(0, dp(16), 0, 0);
        int[] iconos = {R.drawable.ic_vibrar, R.drawable.ic_pitido, R.drawable.ic_zap};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout circ = new FrameLayout(this);
            ImageView ic = new ImageView(this); ic.setImageResource(iconos[i]);
            circ.addView(ic, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
            col.addView(circ, new LinearLayout.LayoutParams(dp(64), dp(64)));
            TextView nm = Estilo.texto(this, TIPOS_TXT[i], 13, Estilo.TEXTO2, 600);
            nm.setGravity(Gravity.CENTER); nm.setPadding(0, dp(8), 0, 0);
            col.addView(nm);
            tiles[i] = circ;
            col.setOnClickListener(v -> { poner("tipo", TIPOS[k]); pintarEntonces(); });
            Estilo.presionable(col);
            ft.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        t.addView(ft);

        valor = Estilo.texto(this, "", 28, Color.WHITE, 750);
        valor.setGravity(Gravity.CENTER);
        valor.setPadding(0, dp(18), 0, 0);
        t.addView(valor);
        LinearLayout fs = deslizador(5, 100, r.optInt("intensidad", 50), " %", v -> { poner("intensidad", v); pintarEntonces(); });
        deslizador = (android.widget.SeekBar) fs.getChildAt(0);
        fs.getChildAt(1).setVisibility(View.GONE);
        t.addView(fs);
        t.addView(etiqueta("Veces"));
        int[] vv = {1, 2, 3, 5};
        int sel = 0; for (int i = 0; i < vv.length; i++) if (vv[i] == r.optInt("veces", 1)) sel = i;
        t.addView(chips(new String[]{"1", "2", "3", "5"}, sel, i -> poner("veces", vv[i])));
        TextView probar = boton("Probar en la pulsera", Estilo.SUB, Color.WHITE,
            v -> Pulsera.de(this).estimulo(r.optString("tipo"), r.optInt("intensidad"), r.optInt("veces"), "prueba de regla"));
        t.addView(probar, Estilo.lpMargen(this, 16, 0));
        pintarEntonces();
    }

    private void pintarEntonces() {
        int sel = indiceTipo(r.optString("tipo", "vibe"));
        for (int i = 0; i < 3; i++) {
            tiles[i].setBackground(Estilo.fondo(i == sel ? MORADO : Estilo.SUB, Estilo.dp(this, 32)));
            ((ImageView) ((FrameLayout) tiles[i]).getChildAt(0)).setColorFilter(i == sel ? (i == 2 ? 0xFFFFD54F : Color.WHITE) : 0xFF8A8A90);
        }
        valor.setText(TIPOS_TXT[sel] + " " + r.optInt("intensidad", 50) + " %");
    }

    // ------------------------------------------------------------------ guardar
    private void guardar() {
        // Lo que quedó escrito en los campos sin apretar «listo» también cuenta.
        juntarPendientes(cajaSi);
        boolean chat = !r.optString("app", "*").equals("*") && Mensajeria.es(this, r.optString("app"));
        poner("de", chat ? String.join(", ", de) : "");
        poner("palabras", String.join(", ", palabras));
        Datos.guardar(this, "reglas", r);
        finish();
    }

    @SuppressWarnings("unchecked")
    private void juntarPendientes(View v) {
        if (v instanceof EditText && v.getTag() instanceof List) {
            List<String> l = (List<String>) v.getTag();
            for (String s : ((EditText) v).getText().toString().split(",")) { s = s.trim(); if (!s.isEmpty() && !l.contains(s)) l.add(s); }
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) juntarPendientes(g.getChildAt(i));
        }
    }

    private static void separar(String s, List<String> l) { for (String x : s.split(",")) if (!x.trim().isEmpty()) l.add(x.trim()); }
    private void poner(String k, Object v) { try { r.put(k, v); } catch (Exception e) { } }
}
