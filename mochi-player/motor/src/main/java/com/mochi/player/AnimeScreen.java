package com.mochi.player;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * 5.1: ficha de un anime de AnimeAV1 (celular y tele): seguir donde ibas, todos los capítulos con lo visto marcado, las
 * otras temporadas y el aviso de capítulos nuevos. Mantener apretado un capítulo lo marca como visto o no visto.
 */
final class AnimeScreen {
    private final PlayerActivity a;
    private final FrameLayout root;
    private final ImageView fondo;
    private final TextView nombre, meta, resumen, estado, verBtn, avisoBtn, ordenBtn, tempBtn;
    private final LinearLayout cuerpo, botones;
    private final GridView grilla;
    private final Caps caps = new Caps();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private FuenteWeb.Serie serie;
    private String slug;
    /** 6.0: «Avisarme» = la serie en «Viendo» (un solo sistema). Lo que muestra el botón lo dice la Biblioteca. */
    private long malSerie = -1;
    private boolean siguiendo;
    private int gen;
    private boolean desdeBuscar;
    /** true = se está viendo un capítulo abierto desde aquí: Atrás vuelve a esta ficha. */
    boolean espera;
    private List<Double> lista = new ArrayList<>();
    private Runnable alVer;

    AnimeScreen(PlayerActivity act) {
        a = act;
        root = new FrameLayout(a);
        root.setBackgroundColor(Ui.BG); root.setClickable(true);
        fondo = new ImageView(a); fondo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        fondo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(fondo, new FrameLayout.LayoutParams(-1, a.dp(a.movil ? 300 : 360)));
        View velo = new View(a);
        velo.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { Ui.BG, Ui.alpha(Ui.BG, 0xB3), Ui.alpha(Ui.BG, 0x73) }));
        root.addView(velo, new FrameLayout.LayoutParams(-1, a.dp(a.movil ? 301 : 361)));

        cuerpo = new LinearLayout(a); cuerpo.setOrientation(LinearLayout.VERTICAL);
        cuerpo.setClipChildren(false); cuerpo.setClipToPadding(false);
        TextView sitio = a.label("ANIME", Ui.CAPTION + 1, PlayerActivity.ACCENT); sitio.setTypeface(a.monoB); sitio.setLetterSpacing(0.12f);
        cuerpo.addView(sitio);
        nombre = a.label("", Ui.DISPLAY, PlayerActivity.TEXT);
        Ui.ficha(nombre, a.movil); nombre.setPadding(0, a.dp(4), 0, 0);
        cuerpo.addView(nombre);
        meta = a.label("", Ui.BODY, PlayerActivity.TEXT); meta.setPadding(0, a.dp(8), 0, 0);
        cuerpo.addView(meta);
        resumen = a.label("", Ui.BODY, Ui.ON_IMAGE); resumen.setMaxLines(2); resumen.setEllipsize(TextUtils.TruncateAt.END);
        resumen.setLineSpacing(a.dp(3), 1f); resumen.setPadding(0, a.dp(8), 0, 0); resumen.setMaxWidth(a.dp(760));
        if (a.movil) resumen.setOnClickListener(v -> resumen.setMaxLines(resumen.getMaxLines() == 2 ? 9 : 2));
        cuerpo.addView(resumen);
        botones = new LinearLayout(a); botones.setClipChildren(false); botones.setPadding(0, a.dp(14), 0, a.dp(6));
        verBtn = boton(Ui.Icon.PLAY, "Ver", () -> { if (alVer != null) alVer.run(); }, true);
        tempBtn = boton(Ui.Icon.LIST, "Temporadas", this::temporadas, false);
        avisoBtn = boton(Ui.Icon.INFO, "Avisarme", this::avisar, false);
        ordenBtn = boton(null, "Primero el último", this::ordenar, false);
        HorizontalScrollView hs = new HorizontalScrollView(a); hs.setHorizontalScrollBarEnabled(false); hs.setClipChildren(false); hs.setClipToPadding(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER); hs.addView(botones);
        cuerpo.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        estado = a.label("", 14, PlayerActivity.SUB); estado.setPadding(0, a.dp(8), 0, 0); estado.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        cuerpo.addView(estado);
        grilla = new GridView(a);
        grilla.setNumColumns(a.movil ? 2 : 5); grilla.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grilla.setHorizontalSpacing(a.dp(a.movil ? 12 : 14)); grilla.setVerticalSpacing(a.dp(14));
        grilla.setVerticalScrollBarEnabled(false); grilla.setClipToPadding(false);
        Ui.grilla(grilla, false);
        if (a.movil) grilla.setSelector(new android.graphics.drawable.ColorDrawable(0)); else Ui.aro(grilla, Ui.R_CARD + 6);
        grilla.setAdapter(caps);
        grilla.setOnItemClickListener((p, v, i, id) -> ver(lista.get(i)));
        grilla.setOnItemLongClickListener((p, v, i, id) -> {
            double n = lista.get(i); boolean si = !visto(n);
            a.marcarVisto(slug, n, si); caps.notifyDataSetChanged(); principal();
            a.toast(si ? "Marcado como visto" : "Marcado como no visto");
            return true;
        });
        cuerpo.addView(grilla, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(cuerpo, new FrameLayout.LayoutParams(-1, -1));
        root.setVisibility(View.GONE);
        if (!a.movil) cuerpo.setPadding(a.dp(Ui.SAFE_H), a.dp(Ui.SAFE_V + 10), a.dp(Ui.SAFE_H), 0);
        grilla.setPadding(0, a.dp(12), 0, a.dp(40));
    }

    private TextView boton(String icono, String s, Runnable r, boolean lleno) {
        TextView b = a.button(icono, s, r, lleno);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); if (botones.getChildCount() > 0) l.leftMargin = a.dp(8);
        botones.addView(b, l);
        return b;
    }

    void medidasMovil() {
        cuerpo.setPadding(a.bL + a.dp(20), a.bT + a.dp(84), a.bR + a.dp(20), 0);
        grilla.setPadding(0, a.dp(12), 0, a.bB + a.dp(24));
    }

    View view() { return root; }
    boolean isOpen() { return root.getVisibility() == View.VISIBLE; }

    void open(String s, String titulo, String imagen, boolean buscar) {
        desdeBuscar = buscar;
        a.hideOverlay(); a.closeAsk(); a.closeSheet();
        a.home.setVisibility(View.GONE);
        if (!isOpen()) Ui.pageIn(root);
        mostrar();
        cargar(s, titulo, imagen);
    }

    private void mostrar() {
        root.setVisibility(View.VISIBLE); root.bringToFront(); a.airi.bringToFront(); a.toast.bringToFront();
        a.airiBusy = false; a.airiHold = Long.MAX_VALUE / 2; a.updateAiri(); a.guia.enFicha();
    }

    private void cargar(final String s, String titulo, String imagen) {
        slug = s; serie = null; lista = new ArrayList<>(); caps.notifyDataSetChanged(); malSerie = -1; siguiendo = false;
        nombre.setText(titulo == null ? "" : titulo); meta.setText(""); resumen.setText(""); resumen.setVisibility(View.GONE); resumen.setMaxLines(2);
        for (View b : new View[] { verBtn, tempBtn, avisoBtn, ordenBtn }) b.setVisibility(View.GONE);
        if (imagen != null) Images.into(fondo, imagen, Images.POSTER); else fondo.setImageDrawable(null);
        estado.setVisibility(View.VISIBLE); estado.setText("Cargando los capítulos…");
        final int g = ++gen;
        io.execute(() -> {
            FuenteWeb.Serie x = null; String e = null;
            try { x = FuenteWeb.serie(s); if (x == null) e = "Esta serie ya no está en " + FuenteWeb.nombreSitio(s) + "."; }
            catch (Exception er) { e = er.getMessage() == null ? "No pude leer la serie." : er.getMessage(); }
            final FuenteWeb.Serie fx = x; final String fe = e;
            a.h.post(() -> { if (g == gen) { if (fx == null) fallo(fe); else mostrarSerie(fx); } });
        });
    }

    private void fallo(String e) {
        estado.setText(e);
        verBtn.setVisibility(View.VISIBLE); verBtn.setText("Reintentar");
        alVer = () -> cargar(slug, nombre.getText().toString(), null);
        verBtn.requestFocus();
    }

    private void mostrarSerie(FuenteWeb.Serie x) {
        serie = x; a.guia.vioFicha(x);
        nombre.setText(x.titulo);
        int n = x.capitulos.size();
        meta.setText((x.inicio.length() >= 4 ? x.inicio.substring(0, 4) + "   ·   " : "") + (n == 0 ? "sin capítulos todavía" : n + (n == 1 ? " capítulo" : " capítulos")) + (x.emision ? "   ·   en emisión" : ""));
        resumen.setText(x.resumen); resumen.setVisibility(x.resumen.isEmpty() ? View.GONE : View.VISIBLE);
        if (x.fondo != null) Images.into(fondo, x.fondo, Images.BACKDROP);
        estado.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        estado.setText(n == 0 ? "Cuando salga el primero, aparece aquí." : "");
        tempBtn.setVisibility(x.otras.isEmpty() ? View.GONE : View.VISIBLE);
        avisoBtn.setVisibility(a.movil && (x.emision || n == 0) ? View.VISIBLE : View.GONE);
        if (a.movil) leerAviso();
        ordenBtn.setVisibility(n > 6 ? View.VISIBLE : View.GONE);
        lista = new ArrayList<>(x.capitulos);
        ordenLista(); textoAviso(); principal();
        verBtn.post(verBtn::requestFocus);
    }

    private boolean alReves() { return a.prefs.getBoolean("caps_reves", false); }
    private void ordenar() { a.prefs.edit().putBoolean("caps_reves", !alReves()).apply(); ordenLista(); grilla.setSelection(0); }
    private void ordenLista() {
        Collections.sort(lista); if (alReves()) Collections.reverse(lista);
        ordenBtn.setText(alReves() ? "Primero el 1" : "Primero el último");
        caps.notifyDataSetChanged();
    }

    private boolean visto(double n) {
        if (a.vistos(slug).contains(FuenteWeb.numero(n))) return true;
        JSONObject r = reciente(n);   // terminado antes de la 5.1
        return r != null && r.optBoolean("fin");
    }
    /** Volvió del navegador: lo visto al día. */
    void refrescar() { if (serie != null) { caps.notifyDataSetChanged(); principal(); } }
    private JSONObject reciente(double n) { return a.recent(FuenteWeb.enlace(slug, n)); }

    /** El botón grande: seguir a medias, el que sigue a lo último visto, o empezar. */
    private void principal() {
        if (serie == null || serie.capitulos.isEmpty()) { verBtn.setVisibility(View.GONE); return; }
        List<Double> l = new ArrayList<>(serie.capitulos); Collections.sort(l);
        double cual = -1; String t = null;
        for (JSONObject o : a.recentsOf("recents")) if (slug.equals(FuenteWeb.serieDe(o.optString("u")))) {
            for (double n : l) if (FuenteWeb.enlace(slug, n).equals(o.optString("u"))) cual = n;
            if (cual >= 0 && o.optLong("p") > 0) t = "Seguir · cap. " + FuenteWeb.numero(cual) + " desde " + PlayerActivity.time(o.optLong("p"));
            else if (cual >= 0 && visto(cual)) cual = -1;
            break;
        }
        if (cual < 0) {   // el primero después del último visto; sin nada visto, el 1
            double u = -1; for (double n : l) if (visto(n)) u = n;
            for (double n : l) if (n > u) { cual = n; break; }
            if (cual < 0) { cual = l.get(l.size() - 1); t = "Ver de nuevo el " + FuenteWeb.numero(cual); }
        }
        verBtn.setText(t != null ? t : "Ver capítulo " + FuenteWeb.numero(cual));
        verBtn.setVisibility(View.VISIBLE);
        final double c = cual; alVer = () -> ver(c);
        FuenteWeb.leerAntes(FuenteWeb.enlace(slug, c));
    }

    private void ver(double n) {
        if ("no".equals(a.prefs.getString("extraer", "auto"))) {   // «nunca»: el navegador, con la ficha debajo
            a.verPagina(FuenteWeb.enlace(slug, n), (serie == null ? "" : serie.titulo) + " · " + FuenteWeb.numero(n), false); return;
        }
        a.arteProximo = serie == null ? null : serie.fondo;
        gen++;
        root.setVisibility(View.GONE);
        a.open(FuenteWeb.enlace(slug, n), (serie == null ? nombre.getText().toString() : serie.titulo) + " · " + FuenteWeb.numero(n), new LinkedHashMap<>(), "auto", 0, null);
        espera = true; a.volverACatalogo = true;
    }

    /** Después de ver un capítulo: la misma ficha, con lo visto al día. */
    void volver() {
        espera = false;
        a.home.setVisibility(View.GONE);
        mostrar();
        if (serie == null) { cargar(slug, nombre.getText().toString(), null); return; }
        caps.notifyDataSetChanged(); principal();
        verBtn.post(verBtn::requestFocus);
    }

    private void temporadas() {
        List<PlayerActivity.Item> it = new ArrayList<>();
        for (final String[] o : serie.otras) it.add(new PlayerActivity.Item(o[1] + (o[2].isEmpty() ? "" : "  ·  " + o[2]), false, () -> cargar(o[0], o[1], null)));
        a.sheet("Otras temporadas", it);
    }

    private void textoAviso() { avisoBtn.setText(siguiendo ? "✓ En Viendo" : "Avisarme"); }

    /** Pregunta a la Biblioteca (por el número de MyAnimeList, nunca por nombre) si ya se avisa de esta serie. */
    private void leerAviso() {
        final int g = gen; final String s = slug;
        io.execute(() -> {
            long mal = -1; boolean sig = false;
            try { mal = AnimeAv1.malDeSlug(FuenteWeb.nombreDe(s)); sig = mal > 0 && com.mochi.guide.data.GuiaIA.siguePorMal(a, mal); }
            catch (Exception ignored) { }   // sin red: queda «Avisarme», y al tocarlo se vuelve a intentar
            final long fm = mal; final boolean fs = sig;
            a.h.post(() -> {
                if (g != gen) return;
                malSerie = fm; siguiendo = fs; textoAviso();
                if (fs) avisoBtn.setVisibility(View.VISIBLE);
            });
        });
    }

    private void avisar() {
        if (serie == null) return;
        if (siguiendo) { a.toast("Ya te aviso: está en «Viendo». Para dejar de recibir avisos, cámbiale el estado en su ficha."); return; }
        if (!Avisos.permiso(a)) return;   // Android pregunta; al aceptar se toca de nuevo
        final int g = gen; final String s = slug; final long conocido = malSerie;
        avisoBtn.setText("Un momento…");
        io.execute(() -> {
            String titulo = null, error = null;
            try {
                long mal = conocido > 0 ? conocido : AnimeAv1.malDeSlug(FuenteWeb.nombreDe(s));
                if (mal > 0) titulo = com.mochi.guide.data.GuiaIA.seguirPorMal(a, mal, true);
                if (titulo == null) error = "No pude ubicar esta serie en AniList. Prueba más tarde.";
            } catch (Exception e) { error = "No pude agregarla: revisa la conexión y prueba de nuevo."; }
            final String ft = titulo, fe = error;
            a.h.post(() -> {
                if (g == gen) { siguiendo = ft != null; textoAviso(); }
                a.toast(ft != null ? "Listo: «" + ft + "» quedó en «Viendo». Te aviso cuando el capítulo ya esté en AnimeAV1." : fe);
            });
        });
    }

    void back() { close(); }
    void close() {
        gen++; root.setVisibility(View.GONE);
        if (desdeBuscar) a.catalog.volver(); else a.showHome();
    }
    void hide() { gen++; root.setVisibility(View.GONE); }

    /** Capítulo: imagen, número, avance y si ya se vio. */
    private final class Caps extends android.widget.BaseAdapter {
        @Override public int getCount() { return lista.size(); }
        @Override public Object getItem(int i) { return lista.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup p) {
            Object[] t;
            if (v == null) {
                LinearLayout c = new LinearLayout(a); c.setOrientation(LinearLayout.VERTICAL);
                if (!a.movil) c.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(8));
                FrameLayout pic = new FrameLayout(a); pic.setBackground(a.box(PlayerActivity.SURFACE, Ui.R_CARD)); pic.setClipToOutline(true);
                ImageView iv = new ImageView(a); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                pic.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                View sombra = new View(a); sombra.setBackgroundColor(0x99000000); pic.addView(sombra, new FrameLayout.LayoutParams(-1, -1));
                View riel = new View(a); riel.setBackgroundColor(0x66FFFFFF); pic.addView(riel, new FrameLayout.LayoutParams(-1, a.dp(4), Gravity.BOTTOM));
                View av = new View(a); av.setBackgroundColor(PlayerActivity.ACCENT); av.setPivotX(0); pic.addView(av, new FrameLayout.LayoutParams(-1, a.dp(4), Gravity.BOTTOM));
                c.addView(pic, new LinearLayout.LayoutParams(-1, a.dp(a.movil ? 94 : 92)));
                TextView n = a.label("", Ui.LABEL, PlayerActivity.TEXT); n.setTypeface(a.monoB); n.setSingleLine(true); n.setPadding(a.dp(2), a.dp(6), 0, 0); c.addView(n);
                TextView s = a.label("", Ui.CAPTION, PlayerActivity.SUB); s.setSingleLine(true); s.setPadding(a.dp(2), a.dp(1), 0, 0); c.addView(s);
                c.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2));
                t = new Object[] { iv, sombra, riel, av, n, s }; c.setTag(t); v = c;
            } else t = (Object[]) v.getTag();
            double n = lista.get(i); boolean visto = visto(n);
            JSONObject r = reciente(n);
            long pos = r == null ? 0 : r.optLong("p"), dur = r == null ? 0 : r.optLong("d");
            boolean medias = pos > 0 && dur > 0;
            Images.into((ImageView) t[0], serie == null ? null : FuenteWeb.deClave(slug).imagenDe(serie, n), Images.POSTER);
            ((View) t[1]).setVisibility(visto && !medias ? View.VISIBLE : View.GONE);
            ((View) t[2]).setVisibility(medias ? View.VISIBLE : View.GONE); ((View) t[3]).setVisibility(medias ? View.VISIBLE : View.GONE);
            if (medias) ((View) t[3]).setScaleX(Math.min(1f, pos / (float) dur));
            ((TextView) t[4]).setText("Capítulo " + FuenteWeb.numero(n));
            ((TextView) t[4]).setTextColor(visto && !medias ? PlayerActivity.SUB : PlayerActivity.TEXT);
            ((TextView) t[5]).setText(medias ? "Vas en " + PlayerActivity.time(pos) : visto ? "✓ Visto" : " ");
            ((TextView) t[5]).setTextColor(medias ? PlayerActivity.ACCENT : PlayerActivity.SUB);
            v.setContentDescription("Capítulo " + FuenteWeb.numero(n) + (medias ? ", vas en " + PlayerActivity.time(pos) : visto ? ", visto" : ""));
            return v;
        }
    }
}
