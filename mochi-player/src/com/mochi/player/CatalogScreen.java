package com.mochi.player;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pantalla «Películas y series»: buscar por título, ver resultados (nombre, año, imagen y tipo) y, en las series,
 * elegir temporada y episodio. Se maneja entera con la cruceta del control.
 *
 * Los datos salen de {@link Catalog.CatalogProvider} (TMDB o búsqueda por ID); la pantalla no sabe cuál es.
 * Para ver algo arma el enlace público del embed con {@link BingeApi} y lo abre en {@link EmbedActivity}.
 * No toca el flujo de reproducción de Mochi Player.
 */
final class CatalogScreen {
    private final PlayerActivity a;
    private Catalog.CatalogProvider provider;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService ioAv1 = Executors.newSingleThreadExecutor();   // sus consultas son varias: no frenan el catálogo

    private FrameLayout root;
    private EditText search;
    private TextView sub, stateIcon, stateText, retry, back;
    private LinearLayout stateBox;
    private GridView grid;
    private final List<Catalog.Title> results = new ArrayList<>();
    private TitleAdapter adapter;

    // ficha de una película o serie
    private LinearLayout detail, seasonRow, movieActions;
    private TextView watchBtn, subsBtn, serverBtn, srcBtn;
    private int[] wantSE;          // «tt… 2 5»: temporada y episodio pedidos al buscar
    private View seasonScroll;
    private ImageView dPoster, dBackdrop;
    private View dScrims, toolsRow, headBox, bodyBox, contentBox;
    private TextView dKind, dIds;
    private TextView dName, dMeta, dOverview, dState, dRetry;
    private GridView episodes;
    private EpAdapter epAdapter;
    private ListView seasonsLv;
    private PlayerActivity.Rows seasonRows;
    private LinearLayout seriesArea;
    private View detailCol;
    private final List<Catalog.Season> seasons = new ArrayList<>();
    private final List<Catalog.Episode> eps = new ArrayList<>();
    private Catalog.Title current;
    private int seasonSel = -1;

    private volatile int gen;               // descarta respuestas viejas
    private Runnable lastTry;      // lo que repite «Reintentar»
    private Runnable lastDetailTry;
    private String lastQuery = "";
    private View lastFocus;
    private boolean overPlayback, resumeOnClose, fromHome;

    CatalogScreen(PlayerActivity a) {
        this.a = a;
        this.provider = new Catalog.Manual();
        build();
    }

    View view() { return root; }
    boolean isOpen() { return root.getVisibility() == View.VISIBLE; }

    // ---------------------------------------------------------------- armar la pantalla

    private void build() {
        root = new FrameLayout(a);
        root.setBackgroundColor(Ui.alpha(Ui.BG, 0xF7));

        // ficha al estilo de las tiendas de streaming: la imagen de fondo ocupa la pantalla y se funde a la izquierda y abajo
        dBackdrop = new ImageView(a);
        dBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        dBackdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        dBackdrop.setVisibility(View.GONE);
        FrameLayout.LayoutParams bdl = new FrameLayout.LayoutParams(-1, -1);
        root.addView(dBackdrop, bdl);
        FrameLayout sc = new FrameLayout(a);
        View sL = new View(a);
        sL.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { Ui.alpha(Ui.BG, 0xFA), Ui.alpha(Ui.BG, 0xE6), Ui.alpha(Ui.BG, 0x80), Ui.alpha(Ui.BG, 0x10) }));
        sc.addView(sL, new FrameLayout.LayoutParams(-1, -1));
        View sB = new View(a);
        sB.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] { Ui.BG, Ui.alpha(Ui.BG, 0xF0), Ui.alpha(Ui.BG, 0x90), Ui.alpha(Ui.BG, 0) }));
        sc.addView(sB, new FrameLayout.LayoutParams(-1, -1));
        sc.setVisibility(View.GONE);
        dScrims = sc;
        root.addView(sc, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setGravity(Gravity.END);
        TextView title = a.label("Películas y series", Ui.HEADLINE - 2, PlayerActivity.TEXT);
        title.setTypeface(a.monoB);
        head.addView(title);
        sub = a.label("", 12, PlayerActivity.SUB);
        head.addView(sub);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        hp.setMargins(0, a.dp(Ui.SAFE_V - 6), a.dp(Ui.SAFE_H), 0);
        root.addView(head, hp);
        headBox = head;

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(a.dp(Ui.SAFE_H), a.dp(86), a.dp(Ui.SAFE_H), a.dp(PlayerActivity.STRIP));
        body.setClipChildren(false); body.setClipToPadding(false);

        // buscador · Buscar · Volver al reproductor (a la izquierda queda el lugar de Airi)
        LinearLayout tools = new LinearLayout(a);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(0, 0, 0, 0);
        tools.setClipChildren(false);
        search = new EditText(a);
        search.setSingleLine(true); search.setTextColor(PlayerActivity.TEXT); search.setHintTextColor(PlayerActivity.OVER);
        search.setHint("Título, o ID de IMDb / TMDB…");
        Ui.lead(search, Ui.Icon.SEARCH, 20);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15); search.setTypeface(a.mono);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setContentDescription("Buscar películas y series por título o por ID. Pulsa Enter para buscar");
        final GradientDrawable sbg = a.box(PlayerActivity.CARD, 22);
        search.setBackground(sbg);
        search.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10));
        search.setOnFocusChangeListener((v, has) -> sbg.setStroke(has ? a.dp(2) : 0, PlayerActivity.FOCUS));
        search.setOnEditorActionListener((v, act, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            doSearch();
            return true;
        });
        tools.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        TextView go = a.button(Ui.Icon.SEARCH, "Buscar", this::doSearch);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.leftMargin = a.dp(12);
        tools.addView(go, glp);
        TextView opts = a.button(Ui.Icon.SETTINGS, "Ajustes", this::settings);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-2, -2);
        olp.leftMargin = a.dp(8);
        tools.addView(opts, olp);
        back = a.button(Ui.Icon.BACK, "Volver al reproductor", this::close);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.leftMargin = a.dp(8);
        tools.addView(back, blp);
        body.addView(tools, new LinearLayout.LayoutParams(-1, -2));
        toolsRow = tools; bodyBox = body;

        FrameLayout content = new FrameLayout(a);
        content.setClipChildren(false);

        // estados: inicio, cargando, error, sin resultados, sin configurar
        stateBox = new LinearLayout(a);
        stateBox.setOrientation(LinearLayout.VERTICAL);
        stateBox.setGravity(Gravity.CENTER);
        stateIcon = a.label("", 40, PlayerActivity.ACCENT);
        stateIcon.setGravity(Gravity.CENTER);
        stateIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        stateBox.addView(stateIcon);
        stateText = a.label("", 15, PlayerActivity.SUB);
        stateText.setGravity(Gravity.CENTER);
        stateText.setLineSpacing(a.dp(3), 1f);
        stateText.setPadding(0, a.dp(10), 0, a.dp(16));
        stateText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        stateBox.addView(stateText);
        retry = a.button(Ui.Icon.REFRESH, "Reintentar", () -> { if (lastTry != null) lastTry.run(); });
        stateBox.addView(retry, new LinearLayout.LayoutParams(-2, -2));
        content.addView(stateBox, new FrameLayout.LayoutParams(-1, -1));

        grid = new GridView(a);
        grid.setColumnWidth(a.dp(150));
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(a.dp(10)); grid.setVerticalSpacing(a.dp(12));
        grid.setVerticalScrollBarEnabled(false);
        grid.setClipToPadding(false);
        grid.setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(40));
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(0); ring.setCornerRadius(a.dp(16)); ring.setStroke(a.dp(2.5f), PlayerActivity.FOCUS);
        grid.setSelector(ring);
        grid.setDrawSelectorOnTop(true);
        adapter = new TitleAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, i, id) -> {
            if (i < 0 || i >= results.size()) return;
            Catalog.Title t = results.get(i);
            if (t.av1 == null) { openTitle(t); return; }
            hideKeyboard(); lastFocus = grid; root.setVisibility(View.GONE);
            a.anime.open(t.av1, t.name, t.imageUrl, true);
        });
        grid.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) {
                if (i >= 0 && i < results.size() && grid.hasFocus()) a.airiNote(results.get(i).name + "\n" + metaLine(results.get(i)));
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        content.addView(grid, new FrameLayout.LayoutParams(-1, -1));

        buildDetail();
        content.addView(detail, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, 0, 1);
        clp.topMargin = a.dp(30);
        body.addView(content, clp);
        contentBox = content;
        root.addView(body, new FrameLayout.LayoutParams(-1, -1));
        root.setVisibility(View.GONE);
    }

    /**
     * Ficha: arriba la información (carátula, nombre, datos, resumen, opciones); en las series, abajo y ocupando todo
     * el espacio, las temporadas en una columna lateral y los capítulos en una grilla con su imagen.
     */
    private void buildDetail() {
        detail = new LinearLayout(a);
        detail.setOrientation(LinearLayout.VERTICAL);
        detail.setClipChildren(false);
        detail.setPadding(a.dp(4), a.dp(4), a.dp(4), 0);

        LinearLayout head = new LinearLayout(a);
        head.setClipChildren(false);
        dPoster = new ImageView(a);
        dPoster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        dPoster.setBackground(a.box(PlayerActivity.SURFACE, 16));
        dPoster.setClipToOutline(true);
        dPoster.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        dPoster.setVisibility(View.GONE);   // la imagen de fondo ya muestra la película; la carátula queda de respaldo
        head.addView(dPoster, new LinearLayout.LayoutParams(a.dp(150), a.dp(225)));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setPadding(0, 0, 0, 0);
        dKind = a.label("", Ui.CAPTION + 1, PlayerActivity.ACCENT);
        dKind.setTypeface(a.monoB); dKind.setLetterSpacing(0.12f);
        col.addView(dKind);
        dName = a.label("", Ui.DISPLAY, PlayerActivity.TEXT);
        dName.setTypeface(a.monoB);
        dName.setMaxLines(2); dName.setEllipsize(TextUtils.TruncateAt.END);
        dName.setLineSpacing(0, 0.9f); dName.setMaxWidth(a.dp(620));
        dName.setPadding(0, a.dp(4), 0, 0);
        col.addView(dName);
        dMeta = a.label("", Ui.BODY, PlayerActivity.TEXT);
        dMeta.setPadding(0, a.dp(8), 0, a.dp(8));
        col.addView(dMeta);
        dOverview = a.label("", Ui.BODY, PlayerActivity.SUB);
        dOverview.setMaxLines(3); dOverview.setEllipsize(TextUtils.TruncateAt.END);
        dOverview.setLineSpacing(a.dp(3), 1f); dOverview.setMaxWidth(a.dp(560));
        col.addView(dOverview);
        dIds = a.label("", Ui.CAPTION, PlayerActivity.OVER);
        dIds.setPadding(0, a.dp(6), 0, 0);
        col.addView(dIds);

        movieActions = new LinearLayout(a);
        movieActions.setClipChildren(false);
        movieActions.setPadding(0, a.dp(Ui.L), 0, 0);
        watchBtn = a.button(Ui.Icon.PLAY, "Ver", () -> { if (current != null) watch(current, null); }, true);
        movieActions.addView(watchBtn);
        srcBtn = a.button(Ui.Icon.LINK, "", this::pickSource);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-2, -2); fl.leftMargin = a.dp(8);
        movieActions.addView(srcBtn, fl);
        subsBtn = a.button(Ui.Icon.SUBS, "", this::toggleSubs);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.leftMargin = a.dp(8);
        movieActions.addView(subsBtn, sl);
        serverBtn = a.button(Ui.Icon.HD, "", this::pickServer);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, -2); vl.leftMargin = a.dp(8);
        movieActions.addView(serverBtn, vl);
        refreshOpts();
        if (a.movil) dIds.setVisibility(View.GONE);   // el número de TMDB no le sirve a nadie en el celular
        seguirBtn = a.button(Ui.Icon.PLAY, "Ver", () -> { if (current != null && seguirEp != null) watch(current, seguirEp); }, true);
        seguirBtn.setVisibility(View.GONE);
        movieActions.addView(seguirBtn, 0);
        if (a.movil) {   // fuente, subtítulos y servidor: juntos en un botón
            TextView op = a.button(Ui.Icon.SETTINGS, "Opciones", this::opcionesMovil);
            LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-2, -2); ol.leftMargin = a.dp(8);
            movieActions.addView(op, ol);
        }
        if (a.movil) {
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false); hs.addView(movieActions); col.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        } else col.addView(movieActions);

        dState = a.label("", 14, PlayerActivity.SUB);
        dState.setPadding(0, a.dp(8), 0, a.dp(4));
        dState.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(dState);
        dRetry = a.button(Ui.Icon.REFRESH, "Reintentar", () -> { if (lastDetailTry != null) lastDetailTry.run(); });
        LinearLayout r = new LinearLayout(a);
        r.addView(dRetry);
        col.addView(r);
        head.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        detailCol = col;
        detail.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // series: temporadas al costado + grilla de capítulos
        seriesArea = new LinearLayout(a);
        seriesArea.setClipChildren(false);
        seriesArea.setPadding(0, a.dp(Ui.XL), 0, a.dp(6));
        seasonsLv = a.listView();
        seasonRows = a.new Rows();
        seasonsLv.setAdapter(seasonRows);
        LinearLayout sf = new LinearLayout(a);
        sf.setOrientation(LinearLayout.VERTICAL);
        TextView st = a.label("Temporadas", Ui.TITLE, PlayerActivity.TEXT);
        st.setTypeface(a.monoB); st.setPadding(a.dp(14), 0, 0, a.dp(8));
        sf.addView(st);
        sf.addView(seasonsLv, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout.LayoutParams sfl = new LinearLayout.LayoutParams(a.dp(210), -1);
        sfl.rightMargin = a.dp(Ui.XL);
        if (a.movil) {   // las temporadas van en un botón que abre la lista
            seriesArea.setOrientation(LinearLayout.VERTICAL);
            temporada = a.button(Ui.Icon.LIST, "Temporadas", () -> {
                List<PlayerActivity.Item> it = new ArrayList<>();
                for (int i = 0; i < seasonRows.items.size(); i++) { final int ix = i; it.add(new PlayerActivity.Item(seasonRows.items.get(i), i == seasonSel, () -> pickSeason(ix, false))); }
                a.sheet("Temporadas", it);
            });
            seriesArea.addView(temporada, new LinearLayout.LayoutParams(-2, -2));
        } else seriesArea.addView(sf, sfl);
        seasonsLv.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) {
                if (!seasonsLv.hasFocus() || i == seasonSel) return;
                pendingSeason = i;
                a.h.removeCallbacks(seasonDelay);
                a.h.postDelayed(seasonDelay, 380);   // al recorrer temporadas, carga la que quede quieta
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        seasonsLv.setOnItemClickListener((p, v, i, id) -> { if (i == seasonSel && !eps.isEmpty()) episodes.requestFocus(); else pickSeason(i, true); });

        episodes = new GridView(a);
        episodes.setNumColumns(3);
        episodes.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        episodes.setHorizontalSpacing(a.dp(Ui.L)); episodes.setVerticalSpacing(a.dp(Ui.L));
        episodes.setVerticalScrollBarEnabled(false);
        episodes.setClipToPadding(false);
        episodes.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(30));
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(0); ring.setCornerRadius(a.dp(16)); ring.setStroke(a.dp(2.5f), PlayerActivity.FOCUS);
        episodes.setSelector(ring);
        episodes.setDrawSelectorOnTop(true);
        epAdapter = new EpAdapter();
        episodes.setAdapter(epAdapter);
        episodes.setOnItemClickListener((p, v, i, id) -> { if (current != null && i >= 0 && i < eps.size()) watch(current, eps.get(i)); });
        episodes.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) {
                if (episodes.hasFocus() && i >= 0 && i < eps.size()) a.airiNote(episodeNote(eps.get(i)));
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        episodes.setOnFocusChangeListener((v, has) -> { int i = episodes.getSelectedItemPosition(); if (has && i >= 0 && i < eps.size()) a.airiNote(episodeNote(eps.get(i))); });
        seriesArea.addView(episodes, a.movil ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(0, -1, 1));
        detail.addView(seriesArea, new LinearLayout.LayoutParams(-1, 0, 1));
        setDetail(false);
    }

    private int pendingSeason = -1;
    private final Runnable seasonDelay = () -> { if (pendingSeason >= 0 && seasonsLv.hasFocus()) pickSeason(pendingSeason, false); };

    /** Lo que Airi cuenta de un capítulo. */
    static String episodeNote(Catalog.Episode e) {
        String head = "E" + (e.number < 10 ? "0" : "") + e.number + (e.name != null && !e.name.isEmpty() ? " · " + e.name : "")
                + (e.durationMs > 0 ? " · " + Math.max(1, Math.round(e.durationMs / 60000f)) + " min" : "");
        String ov = e.overview == null ? "" : e.overview.trim();
        if (ov.length() > 120) ov = ov.substring(0, ov.lastIndexOf(' ', 118) > 60 ? ov.lastIndexOf(' ', 118) : 118) + "…";
        return ov.isEmpty() ? head + "\nOK para verlo" : head + "\n" + ov;
    }

    /** Capítulo: imagen (TMDB) con su número encima, nombre y duración. */
    private final class EpAdapter extends android.widget.BaseAdapter {
        @Override public int getCount() { return eps.size(); }
        @Override public Object getItem(int i) { return eps.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup parent) {
            Object[] t;
            if (v == null) {
                LinearLayout c = new LinearLayout(a);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(8));
                FrameLayout pic = new FrameLayout(a);
                pic.setBackground(a.box(PlayerActivity.SURFACE, 12));
                pic.setClipToOutline(true);
                ImageView iv = new ImageView(a);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                pic.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                TextView num = a.label("", 13, PlayerActivity.TEXT);
                num.setTypeface(a.monoB); num.setIncludeFontPadding(false);
                num.setPadding(a.dp(8), a.dp(4), a.dp(8), a.dp(4));
                num.setBackground(a.box(Ui.alpha(Ui.BG, 0xCC), 10));
                FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
                np.setMargins(a.dp(8), 0, 0, a.dp(8));
                pic.addView(num, np);
                c.addView(pic, new LinearLayout.LayoutParams(-1, a.dp(112)));
                TextView name = a.label("", 13, PlayerActivity.TEXT);
                name.setTypeface(a.monoB); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.END);
                name.setPadding(a.dp(2), a.dp(6), 0, 0);
                c.addView(name);
                TextView sub = a.label("", 11, PlayerActivity.OVER);
                sub.setSingleLine(true); sub.setPadding(a.dp(2), a.dp(2), 0, 0);
                c.addView(sub);
                c.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2));
                t = new Object[] { iv, num, name, sub };
                c.setTag(t);
                v = c;
            } else t = (Object[]) v.getTag();
            Catalog.Episode e = eps.get(i);
            Images.into((ImageView) t[0], e.still, Images.POSTER);
            String n = "E" + (e.number < 10 ? "0" : "") + e.number;
            ((TextView) t[1]).setText(n);
            ((TextView) t[2]).setText(e.name != null && !e.name.isEmpty() ? e.name : "Episodio " + e.number);
            ((TextView) t[3]).setText(e.durationMs > 0 ? Math.max(1, Math.round(e.durationMs / 60000f)) + " min" : "Temporada " + e.season);
            v.setContentDescription(n + ", " + ((TextView) t[2]).getText());
            return v;
        }
    }

    /** Tarjeta de resultado: imagen, nombre, año y tipo. */
    private final class TitleAdapter extends android.widget.BaseAdapter {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int i) { return results.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup parent) {
            PlayerActivity.Tile t;
            if (v == null) {
                LinearLayout c = new LinearLayout(a);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(8));
                c.setBackground(a.box(PlayerActivity.CARD, 16));
                t = new PlayerActivity.Tile();
                t.iv = new ImageView(a);
                t.iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                t.iv.setBackground(a.box(PlayerActivity.SURFACE, 12));
                t.iv.setClipToOutline(true);
                t.iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                c.addView(t.iv, new LinearLayout.LayoutParams(-1, a.dp(a.movil ? 156 : 190)));
                t.name = a.label("", 13, PlayerActivity.TEXT);
                t.name.setTypeface(a.monoB);
                t.name.setSingleLine(true); t.name.setEllipsize(TextUtils.TruncateAt.END);
                t.name.setPadding(a.dp(2), a.dp(6), 0, 0);
                c.addView(t.name, new LinearLayout.LayoutParams(-1, -2));
                t.sub = a.label("", 11, PlayerActivity.SUB);
                t.sub.setSingleLine(true); t.sub.setEllipsize(TextUtils.TruncateAt.END);
                t.sub.setPadding(a.dp(2), a.dp(2), 0, 0);
                c.addView(t.sub, new LinearLayout.LayoutParams(-1, -2));
                c.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2));
                c.setTag(t);
                v = c;
            } else t = (PlayerActivity.Tile) v.getTag();
            Catalog.Title x = results.get(i);
            Logos.into(t.iv, x.imageUrl);
            t.name.setText(x.name);
            t.sub.setText(metaLine(x));
            t.sub.setTextColor(x.kind == Catalog.Kind.SERIES ? PlayerActivity.PINK : PlayerActivity.BLUE);
            v.setContentDescription(x.name + ", " + metaLine(x));
            return v;
        }
    }

    static String kindName(Catalog.Kind k) { return k == Catalog.Kind.SERIES ? "Serie" : "Película"; }

    static String metaLine(Catalog.Title x) { if (x.av1 != null) { String t = FuenteAv1.temporada(x.name); return t.isEmpty() ? "Anime" : "Anime · " + t; } return (x.year > 0 ? x.year + " · " : "") + kindName(x.kind); }

    static String idLine(Catalog.Title x) { return ("imdb".equals(x.idSource) ? "IMDb " : "TMDB ") + x.id; }

    // ---------------------------------------------------------------- celular

    private TextView temporada;
    /** Botón principal de una serie: el último capítulo que abriste, o el primero. */
    private TextView seguirBtn; private Catalog.Episode seguirEp;
    private void botonSeguir() {
        seguirEp = null;
        if (seguirBtn == null) return;
        if (current == null || current.kind != Catalog.Kind.SERIES || eps.isEmpty()) { seguirBtn.setVisibility(View.GONE); return; }
        int[] v = null;
        try { org.json.JSONArray x = new org.json.JSONObject(a.prefs.getString("series_ult", "{}")).optJSONArray(current.id); if (x != null) v = new int[] { x.getInt(0), x.getInt(1) }; } catch (Exception ignored) { }
        for (Catalog.Episode e : eps) if (v != null && e.season == v[0] && e.number == v[1]) seguirEp = e;
        boolean sigue = seguirEp != null;
        if (!sigue) seguirEp = eps.get(0);
        seguirBtn.setText((sigue ? "Seguir T" : "Ver T") + seguirEp.season + " E" + seguirEp.number);
        seguirBtn.setVisibility(View.VISIBLE);
    }
    private void recordarEp(Catalog.Title t, Catalog.Episode ep) {
        if (ep == null || t == null) return;
        try {
            org.json.JSONObject o = new org.json.JSONObject(a.prefs.getString("series_ult", "{}"));
            if (o.length() > 200) o = new org.json.JSONObject();
            o.put(t.id, new org.json.JSONArray().put(ep.season).put(ep.number));
            a.prefs.edit().putString("series_ult", o.toString()).apply();
        } catch (Exception ignored) { }
    }
    private int temporadaGuardada() {
        try { org.json.JSONArray x = new org.json.JSONObject(a.prefs.getString("series_ult", "{}")).optJSONArray(current.id); return x == null ? -1 : x.getInt(0); } catch (Exception e) { return -1; }
    }
    private void opcionesMovil() {
        List<PlayerActivity.Item> it = new ArrayList<>();
        it.add(new PlayerActivity.Item("Fuente: " + srcName(), false, this::pickSource));
        if (!av1On()) {
            it.add(new PlayerActivity.Item("Subtítulos en español (BingeAPI)", subsOn(), this::toggleSubs));
            it.add(new PlayerActivity.Item(serverText() + " (BingeAPI)", false, this::pickServer));
        }
        a.sheet("Opciones para ver", it);
    }
    private boolean movilListo;

    /** De pie: buscador a todo el ancho, resultados en 3 columnas y la ficha con la imagen arriba. */
    void medidasMovil() {
        if (bodyBox == null || contentBox == null) return;
        boolean ficha = detail.getVisibility() == View.VISIBLE;
        if (!movilListo) {
            movilListo = true;
            ((ViewGroup) toolsRow).getChildAt(1).setVisibility(View.GONE);   // «Buscar»: está en el teclado
            TextView o = (TextView) ((ViewGroup) toolsRow).getChildAt(2);
            o.setText(""); o.setCompoundDrawablePadding(0); o.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12)); o.setContentDescription("Ajustes de Películas y series");
            ((LinearLayout) headBox).setGravity(Gravity.START);
            grid.setColumnWidth(a.dp(98));
            TextView v = (TextView) back;
            v.setText(""); v.setCompoundDrawablePadding(0); v.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12)); v.setContentDescription("Volver al reproductor");
            episodes.setNumColumns(2);
            dBackdrop.getLayoutParams().height = a.dp(330);
            dScrims.getLayoutParams().height = a.dp(331);
            ((ViewGroup) dScrims).getChildAt(0).setVisibility(View.GONE);
            ((ViewGroup) dScrims).getChildAt(1).setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { Ui.BG, Ui.alpha(Ui.BG, 0x99), Ui.alpha(Ui.BG, 0x33) }));
        }
        back.setVisibility(overPlayback ? View.VISIBLE : View.GONE);   // solo si hay un video esperando
        FrameLayout.LayoutParams h = (FrameLayout.LayoutParams) headBox.getLayoutParams();
        h.gravity = Gravity.TOP | Gravity.START; h.setMargins(a.bL + a.dp(20), a.bT + a.dp(12), a.dp(20), 0); headBox.setLayoutParams(h);
        bodyBox.setPadding(a.bL + a.dp(16), a.bT + a.dp(ficha ? 140 : 74), a.bR + a.dp(16), Math.max(0, a.teclado));
        grid.setPadding(0, a.dp(6), 0, a.bB + a.dp(24));
        episodes.setPadding(0, a.dp(12), 0, a.bB + a.dp(24));
        seriesArea.setPadding(0, a.dp(Ui.M), 0, 0);
    }

    // ---------------------------------------------------------------- abrir y cerrar

    /** overPlayback: se abrió desde los controles de un video (queda en pausa y «Volver» lo sigue). */
    void open(boolean overPlayback) {
        this.overPlayback = overPlayback;
        fromHome = false;
        resumeOnClose = overPlayback && a.player != null && a.player.getPlayWhenReady();
        if (overPlayback && a.player != null) a.player.setPlayWhenReady(false);
        a.hideOverlay();
        a.home.setVisibility(View.GONE);
        a.browser.setVisibility(View.GONE);
        a.closeAsk(); a.closeSheet();
        Catalog.CatalogProvider was = provider;
        provider = Catalog.current(a);
        if (was.getClass() != provider.getClass()) { results.clear(); lastQuery = ""; current = null; setDetail(false); lastFocus = null; }
        sub.setText("Datos: " + provider.name() + " · fuente " + srcName());
        refreshOpts();
        if (a.movil) medidasMovil();
        root.bringToFront();
        a.airi.bringToFront();
        if (root.getVisibility() != View.VISIBLE) Ui.pageIn(root);
        root.setVisibility(View.VISIBLE);
        a.airiBusy = false; a.airiHold = Long.MAX_VALUE / 2; a.updateAiri();
        if (detail.getVisibility() != View.VISIBLE && results.isEmpty() && lastQuery.isEmpty()) showIdle();
        restoreFocus();
    }

    private void restoreFocus() {
        if (lastFocus != null && lastFocus.isShown() && inside(lastFocus)) { lastFocus.requestFocus(); return; }
        if (detail.getVisibility() == View.VISIBLE) { focusDetail(); return; }
        if (!results.isEmpty()) { grid.requestFocus(); return; }
        search.requestFocus();
    }

    private boolean inside(View v) { return PlayerActivity.inside(v, root); }

    /** Desde el inicio: abre directo la ficha; Atrás vuelve al inicio. */
    void openTitleFromHome(Catalog.Title t) {
        open(false);
        fromHome = true;
        results.clear(); adapter.notifyDataSetChanged();
        openTitle(t);
    }

    /** «Ver ahora» del destacado: película → embed directo; serie → ficha para elegir episodio. */
    void watchFromHome(Catalog.Title t) {
        openTitleFromHome(t);
        if (t.kind == Catalog.Kind.MOVIE) watch(t, null);
    }

    /** «Volver al reproductor»: al video que estaba (si se abrió encima) o a la portada del reproductor. */
    void close() {
        hideKeyboard();
        gen++;
        detailState(null, false);
        root.setVisibility(View.GONE);
        fromHome = false;
        if (overPlayback && a.url != null && a.player != null) {
            if (resumeOnClose) a.player.setPlayWhenReady(true);
            a.updateAiri();
            a.peek();
        } else a.showHome();
        overPlayback = false; resumeOnClose = false;
    }

    /** Se esconde sin tocar el video (al empezar uno nuevo o al salir de la app). */
    void hide() {
        hideKeyboard();
        View f = a.getCurrentFocus();
        if (f != null && inside(f)) lastFocus = f;
        root.setVisibility(View.GONE);
        overPlayback = false; resumeOnClose = false;
    }

    /** Vuelve a mostrarse tal como estaba (al terminar o salir de un video abierto desde la ficha). */
    void volver() {
        a.home.setVisibility(View.GONE);
        root.setVisibility(View.VISIBLE);
        detailState(null, false);
        if (lastFocus != null && lastFocus.isShown()) lastFocus.requestFocus(); else root.requestFocus();
        a.updateAiri();
    }

    /** Atrás: de la ficha a los resultados, de los resultados al buscador, y del buscador se vuelve. */
    void back() {
        if (detail.getVisibility() == View.VISIBLE && fromHome) { close(); return; }
        if (detail.getVisibility() == View.VISIBLE) { closeDetail(); return; }
        View f = a.getCurrentFocus();
        if (f != null && f != search && !results.isEmpty()) { search.requestFocus(); return; }
        close();
    }

    private void hideKeyboard() {
        ((InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    // ---------------------------------------------------------------- estados de la lista

    private boolean manual() { return provider instanceof Catalog.Manual; }

    private void showIdle() {
        if (!manual()) state("🎬", "Escribe el título de una película o serie y pulsa Enter.\nTambién acepta IDs de IMDb (tt…) o TMDB.", false);
        else state("🎬", "Búsqueda por ID.\nEscribe un ID de IMDb (tt0903747) o de TMDB (1396) y pulsa Enter.\n"
                + "Para series puedes sumar temporada y episodio: «tt0903747 2 5».", false);
    }

    private void state(String icon, String text, boolean canRetry) {
        grid.setVisibility(View.GONE);
        setDetail(false);
        stateBox.setVisibility(View.VISIBLE);
        stateIcon.setText(icon);
        stateText.setText(a.dedo(text));
        retry.setVisibility(canRetry ? View.VISIBLE : View.GONE);
    }

    private void showResults() {
        stateBox.setVisibility(View.GONE);
        setDetail(false);
        grid.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    // ---------------------------------------------------------------- buscar

    // 5.1: el anime de AnimeAV1 se busca aparte: lo de TMDB se ve al tiro y el anime se suma adelante cuando llega
    private final List<Catalog.Title> animeListo = new ArrayList<>();
    private int animeDe = -1;
    private boolean tmdbVacio;
    private void buscarAnime(final String q, final int g) {
        new Thread(() -> {
            final List<Catalog.Title> an = new ArrayList<>();
            try {
                for (FuenteWeb.Serie s : FuenteAv1.buscarBien(q)) {
                    if (an.size() >= 6) break;
                    Catalog.Title t = new Catalog.Title(s.id, "av1", s.titulo, 0, Catalog.Kind.SERIES, s.imagen, "", false);
                    t.av1 = s.id; an.add(t);
                }
            } catch (Exception e) { android.util.Log.i("Catalogo", "sin AnimeAV1 en la búsqueda"); }
            a.h.post(() -> {
                if (g != gen || !isOpen()) return;
                animeListo.clear(); animeListo.addAll(an); animeDe = g;
                if (tmdbVacio && an.isEmpty()) { state("🔍", "Sin resultados para «" + q + "».\nPrueba con otro título o revisa cómo está escrito.", false); search.requestFocus(); return; }
                if (an.isEmpty() || (results.isEmpty() && !tmdbVacio)) return;   // TMDB todavía no responde: los suma él
                int sel = grid.getSelectedItemPosition();
                results.addAll(0, an);
                showResults();
                if (tmdbVacio) grid.requestFocus();
                if (sel > 0) grid.setSelection(sel + an.size());   // en la tele, sigue donde estaba
            });
        }, "buscar-anime").start();
    }

    private void doSearch() {
        final String q = search.getText().toString().trim();
        if (q.length() < 2) { a.toast("Escribe al menos 2 letras"); search.requestFocus(); return; }
        hideKeyboard();
        lastQuery = q;
        lastTry = this::doSearch;
        wantSE = Catalog.parseId(q) != null ? Catalog.parseSE(q) : null;
        final Catalog.CatalogProvider pv = provider;
        final boolean man = manual();
        final int g = ++gen;
        results.clear(); adapter.notifyDataSetChanged();
        state("⏳", "Buscando «" + q + "»…", false);
        a.airi.play(Airi.WORK, false, Airi.IDLE); a.airiNote("Busco «" + q + "»…");
        tmdbVacio = false;
        if (!man) buscarAnime(q, g);
        io.execute(() -> {
            List<Catalog.Title> got = null;
            Catalog.CatalogException err = null;
            try { got = pv.search(q); } catch (Catalog.CatalogException e) { err = e; } catch (Throwable e) { err = new Catalog.CatalogException("No pude buscar: " + e.getClass().getSimpleName(), e); }
            final List<Catalog.Title> r = got;
            final Catalog.CatalogException ex = err;
            a.h.post(() -> {
                if (g != gen || !isOpen()) return;
                if (ex != null && !man && animeDe == g && !animeListo.isEmpty()) { results.clear(); results.addAll(animeListo); showResults(); grid.requestFocus(); return; }
                if (ex != null) {
                    if (man) state("🔑", ex.getMessage(), false);
                    else state("⚠", "No se pudo completar la búsqueda.\n" + ex.getMessage(), true);
                    (man ? search : retry).requestFocus();
                    a.airiSay(Airi.FAILED, man ? "Necesito un ID de IMDb o TMDB." : "Algo falló al buscar…", 4000);
                    return;
                }
                results.clear();
                if (animeDe == g) results.addAll(animeListo);
                if (r != null) for (Catalog.Title t : r) if (t != null && t.name != null) results.add(t);
                tmdbVacio = results.isEmpty();
                if (tmdbVacio && !man && animeDe != g) return;   // el anime viene en camino: se sigue buscando
                if (results.isEmpty()) {
                    state("🔍", "Sin resultados para «" + q + "».\nPrueba con otro título o revisa cómo está escrito.", false);
                    search.requestFocus();
                    a.airiSay(Airi.FAILED, "No encontré nada con «" + q + "»", 4000);
                    return;
                }
                showResults();
                grid.requestFocus(); grid.setSelection(0);
                a.airiSay(Airi.JUMP, (results.size() == 1 ? "Encontré 1 resultado" : "Encontré " + results.size() + " resultados") + "\ncon «" + q + "»", 4000);
            });
        });
    }

    // ---------------------------------------------------------------- ficha: película o serie

    private void openTitle(Catalog.Title t) {
        current = t;
        lastFocus = null;
        gen++;
        stateBox.setVisibility(View.GONE);
        grid.setVisibility(View.GONE);
        setDetail(true);
        boolean series = t.kind == Catalog.Kind.SERIES;
        // ficha: fondo grande, tipo, título, datos y resumen; en las series, más corto para darle espacio a los capítulos
        dOverview.setMaxLines(series ? 2 : 4);
        // película: la información abajo a la izquierda sobre la imagen; serie: arriba, con los capítulos debajo
        detail.setGravity(series || a.movil ? Gravity.TOP : Gravity.BOTTOM);
        detail.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(series ? 0 : 36));
        dBackdrop.setAlpha(0f);
        Images.into(dBackdrop, t.backdropUrl != null ? t.backdropUrl : t.imageUrl, Images.BACKDROP);
        dBackdrop.animate().alpha(1f).setDuration(Ui.LONG * 2).start();
        dKind.setText(kindName(t.kind).toUpperCase(java.util.Locale.ROOT));
        dName.setText(t.name);
        dName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, a.movil ? 28 : series ? Ui.DISPLAY - 6 : Ui.DISPLAY);
        StringBuilder m = new StringBuilder();
        if (t.year > 0) m.append(t.year);
        if (t.rating > 0) m.append(m.length() > 0 ? "   ·   " : "").append("★ ").append(String.format(java.util.Locale.ROOT, "%.1f", t.rating));
        if (t.date != null && !t.date.isEmpty() && t.year <= 0) m.append(m.length() > 0 ? "   ·   " : "").append(t.date);
        dMeta.setText(m.length() > 0 ? m.toString() : kindName(t.kind));
        dIds.setText(idLine(t));
        dOverview.setText(t.overview == null ? "" : t.overview);
        dOverview.setVisibility(t.overview == null || t.overview.isEmpty() ? View.GONE : View.VISIBLE);
        seasons.clear(); eps.clear(); seasonSel = -1;
        seasonRows.items.clear(); seasonRows.marked = -1; seasonRows.notifyDataSetChanged();
        epAdapter.notifyDataSetChanged(); botonSeguir();
        watchBtn.setVisibility(series ? View.GONE : View.VISIBLE);
        refreshOpts();
        seriesArea.setVisibility(series ? View.VISIBLE : View.GONE);
        detailState(null, false);
        if (series) loadSeasons(t);
        else watchBtn.requestFocus();
    }

    /**
     * Muestra u oculta la ficha. Con la ficha a la vista se esconden el buscador y el título de arriba, y la imagen
     * de fondo ocupa la pantalla (Atrás vuelve a los resultados).
     */
    private void setDetail(boolean on) {
        if (detail == null) return;
        detail.setVisibility(on ? View.VISIBLE : View.GONE);
        // al armar la pantalla todavía no existen todas las piezas: solo se oculta la ficha
        if (toolsRow == null || headBox == null || bodyBox == null || contentBox == null) return;
        toolsRow.setVisibility(on ? View.GONE : View.VISIBLE);
        headBox.setVisibility(on ? View.GONE : View.VISIBLE);
        dBackdrop.setVisibility(on ? View.VISIBLE : View.GONE);
        dScrims.setVisibility(on ? View.VISIBLE : View.GONE);
        root.setBackgroundColor(on ? Ui.BG : Ui.alpha(Ui.BG, 0xF7));
        if (a.movil) { medidasMovil(); } else bodyBox.setPadding(bodyBox.getPaddingLeft(), a.dp(on ? Ui.SAFE_V + 13 : 86), bodyBox.getPaddingRight(), bodyBox.getPaddingBottom());
        LinearLayout.LayoutParams cl = (LinearLayout.LayoutParams) contentBox.getLayoutParams();
        cl.topMargin = a.dp(on ? 0 : a.movil ? 12 : 30);
        contentBox.setLayoutParams(cl);
        if (on) { detail.setAlpha(0f); detail.setTranslationX(a.dp(24)); detail.animate().alpha(1f).translationX(0).setDuration(Ui.LONG).setInterpolator(Ui.EMPHASIZED).start(); }
    }

    private void focusDetail() {
        if (current == null) return;
        if (current.kind != Catalog.Kind.SERIES) { watchBtn.requestFocus(); return; }
        if (!eps.isEmpty()) { episodes.requestFocus(); return; }
        if (!seasons.isEmpty()) { seasonsLv.requestFocus(); return; }
        if (dRetry.getVisibility() == View.VISIBLE) dRetry.requestFocus(); else srcBtn.requestFocus();
    }

    private void closeDetail() {
        gen++;
        setDetail(false);
        lastFocus = null;
        int ix = results.indexOf(current);
        if (results.isEmpty()) { showIdle(); search.requestFocus(); return; }
        showResults();
        grid.requestFocus();
        if (ix >= 0) grid.setSelection(ix);
    }

    private void detailState(String text, boolean canRetry) {
        dState.setVisibility(text == null ? View.GONE : View.VISIBLE);
        dState.setText(text == null ? "" : text);
        dRetry.setVisibility(canRetry ? View.VISIBLE : View.GONE);
    }

    static String seasonName(Catalog.Season s) {
        String name = s.name != null && !s.name.isEmpty() ? s.name : "Temporada " + s.number;
        return s.episodes > 0 ? name + "  ·  " + s.episodes + " ep." : name;
    }

    private void loadSeasons(final Catalog.Title t) {
        lastDetailTry = () -> loadSeasons(t);
        final int g = ++gen;
        detailState("⏳  Cargando temporadas…", false);
        io.execute(() -> {
            List<Catalog.Season> got = null;
            Catalog.CatalogException err = null;
            try { got = provider.seasons(t); } catch (Catalog.CatalogException e) { err = e; } catch (Throwable e) { err = new Catalog.CatalogException("No pude cargar las temporadas.", e); }
            final List<Catalog.Season> r = got;
            final Catalog.CatalogException ex = err;
            a.h.post(() -> {
                if (g != gen || current != t || !isOpen()) return;
                if (ex != null) { detailState("⚠  " + ex.getMessage(), true); focusDetail(); return; }
                seasons.clear();
                if (r != null) for (Catalog.Season s : r) if (s != null) seasons.add(s);
                if (seasons.isEmpty()) { detailState("Esta serie no tiene temporadas disponibles.", false); srcBtn.requestFocus(); return; }
                detailState(null, false);
                seasonRows.items.clear();
                for (Catalog.Season s : seasons) seasonRows.items.add(seasonName(s));
                seasonRows.notifyDataSetChanged();
                int first = 0;
                if (wantSE != null) for (int i = 0; i < seasons.size(); i++) if (seasons.get(i).number == wantSE[0]) first = i;
                if (wantSE == null) { int tg = temporadaGuardada(); for (int i = 0; i < seasons.size(); i++) if (seasons.get(i).number == tg) first = i; }   // la que ibas viendo
                seasonsLv.setSelection(first);
                pickSeason(first, true);
                a.airiNote(t.name + "\n" + (seasons.size() == 1 ? "1 temporada" : seasons.size() + " temporadas") + ". Elige un capítulo 🍿");
            });
        });
    }

    private void pickSeason(final int ix, final boolean focusList) {
        if (current == null || ix < 0 || ix >= seasons.size()) return;
        seasonSel = ix;
        seasonRows.marked = ix; seasonRows.notifyDataSetChanged();
        if (temporada != null && ix < seasonRows.items.size()) temporada.setText(seasonRows.items.get(ix));
        final Catalog.Title t = current;
        final Catalog.Season s = seasons.get(ix);
        lastDetailTry = () -> pickSeason(ix, focusList);
        final int g = ++gen;
        eps.clear(); epAdapter.notifyDataSetChanged(); botonSeguir();
        detailState("⏳  Cargando capítulos de " + (s.name != null && !s.name.isEmpty() ? s.name : "la temporada " + s.number) + "…", false);
        io.execute(() -> {
            List<Catalog.Episode> got = null;
            Catalog.CatalogException err = null;
            try { got = provider.episodes(t, s); } catch (Catalog.CatalogException e) { err = e; } catch (Throwable e) { err = new Catalog.CatalogException("No pude cargar los episodios.", e); }
            final List<Catalog.Episode> r = got;
            final Catalog.CatalogException ex = err;
            a.h.post(() -> {
                if (g != gen || current != t || seasonSel != ix || !isOpen()) return;
                if (ex != null) { detailState("⚠  " + ex.getMessage(), true); if (focusList) focusDetail(); return; }
                if (r != null) for (Catalog.Episode e : r) if (e != null) eps.add(e);
                if (eps.isEmpty()) { detailState("Esta temporada no tiene episodios disponibles.", false); return; }
                detailState(null, false);
                epAdapter.notifyDataSetChanged(); botonSeguir();
                int sel = 0;
                if (wantSE != null) { for (int i = 0; i < eps.size(); i++) if (eps.get(i).number == wantSE[1]) sel = i; wantSE = null; }
                episodes.setSelection(sel);
                if (focusList) episodes.requestFocus();
            });
        });
    }

    static String episodeLine(Catalog.Episode e) {
        StringBuilder b = new StringBuilder("E").append(e.number < 10 ? "0" : "").append(e.number);
        if (e.name != null && !e.name.isEmpty()) b.append("  ·  ").append(e.name);
        if (e.durationMs > 0) b.append("  ·  ").append(Math.max(1, Math.round(e.durationMs / 60000f))).append(" min");
        return b.toString();
    }

    // ---------------------------------------------------------------- ver: embed de BingeAPI

    boolean subsOn() { return a.prefs.getBoolean("emb_subs", true); }

    /** "" = automático (no se pide servidor). Por defecto el de la documentación. */
    String server() {
        // 1.6: si nunca elegiste servidor a mano (lo de antes lo puso la app), pasa al nuevo predeterminado «HD primero»
        if (!a.prefs.getBoolean("emb_srv_mig2", false)) {
            if (!a.prefs.getBoolean("emb_srv_user", false)) a.prefs.edit().remove("emb_server").apply();
            a.prefs.edit().putBoolean("emb_srv_mig2", true).apply();
        }
        return a.prefs.getString("emb_server", BingeApi.DEFAULT_SERVER);
    }

    String serverText() { String s = server(); return "Servidor: " + BingeApi.prefName(s); }

    private void refreshOpts() {
        if (subsBtn == null) return;
        srcBtn.setText("Fuente: " + srcName());
        subsBtn.setText("Subtítulos en español: " + (subsOn() ? "activado" : "desactivado"));
        serverBtn.setText(serverText());
        if (a.movil) { srcBtn.setVisibility(View.GONE); subsBtn.setVisibility(View.GONE); serverBtn.setVisibility(View.GONE); return; }
        serverBtn.setVisibility(!av1On() ? View.VISIBLE : View.GONE);   // solo BingeAPI deja elegir servidor
        subsBtn.setVisibility(av1On() ? View.GONE : View.VISIBLE);       // AnimeAV1 viene subtitulado en el video
    }

    // ---------------------------------------------------------------- fuentes: BingeAPI o AnimeAV1

    static final String BINGE = "binge";

    /** Lo que no sea AnimeAV1 es BingeAPI, incluido «latin» (PlayLatin, quitada en la 4.6). */
    /** 5.0: «auto» (lo normal): el anime japonés en AnimeAV1, que se ve en nuestro reproductor; lo demás, o lo que ahí no esté, en BingeAPI. */
    static final String AUTO = "auto";
    String src() { return a.prefs.getString("emb_src", AUTO); }
    boolean av1On() { return AnimeAv1.SRC.equals(src()); }
    boolean bingeOn() { return BINGE.equals(src()); }
    boolean autoOn() { return !av1On() && !bingeOn(); }
    String srcName() { return av1On() ? "AnimeAV1" : bingeOn() ? "BingeAPI" : "automática"; }

    private void pickSource() {
        List<PlayerActivity.Item> it = new ArrayList<>();
        it.add(new PlayerActivity.Item("Automática  ·  anime en AnimeAV1, lo demás en BingeAPI", autoOn(), () -> setSource(AUTO)));
        it.add(new PlayerActivity.Item("BingeAPI  ·  servidores HD/4K, subtítulos en español", bingeOn(), () -> setSource(BINGE)));
        it.add(new PlayerActivity.Item("AnimeAV1  ·  solo anime, subtitulado en español", av1On(), () -> setSource(AnimeAv1.SRC)));
        a.sheet("Fuente para ver", it);
    }

    private void setSource(String s) { a.prefs.edit().putString("emb_src", s).apply(); refreshOpts(); detailState(null, false); }

    private void toggleSubs() {
        a.prefs.edit().putBoolean("emb_subs", !subsOn()).apply();
        refreshOpts();
    }

    /** Preferencia opcional del servidor: los de la documentación, el orden del sitio o una lista propia. */
    private void pickServer() {
        final String cur = server();
        List<PlayerActivity.Item> it = new ArrayList<>();
        it.add(new PlayerActivity.Item("HD primero  ·  más fluido (recomendado)", BingeApi.HD.equals(cur), () -> setServer(BingeApi.HD)));
        it.add(new PlayerActivity.Item("4K primero  ·  94 → 80 → 84 → 87 → 88", BingeApi.FOUR_K.equals(cur), () -> setServer(BingeApi.FOUR_K)));
        it.add(new PlayerActivity.Item("Orden del sitio  (sin preferencia)", cur.isEmpty(), () -> setServer("")));
        for (final String[] x : BingeApi.SERVERS)
            it.add(new PlayerActivity.Item(x[0] + "  ·  " + x[1] + "  ·  " + x[2], x[0].equals(cur), () -> setServer(x[0])));
        it.add(new PlayerActivity.Item("Varios, en orden…", cur.contains(",") && !BingeApi.FOUR_K.equals(cur) && !BingeApi.HD.equals(cur), () ->
                a.ask("Servidores preferidos", "Números separados por coma; se prueban en ese orden", "94,88,80", false, v -> {
                    String n = v.replaceAll("\\s", "");
                    if (!BingeApi.validServers(n)) { a.toast("Escribe números separados por coma"); return; }
                    setServer(n);
                })));
        a.sheet("Servidor preferido", it);
    }

    private void setServer(String s) { a.prefs.edit().putString("emb_server", s).putBoolean("emb_srv_user", true).apply(); refreshOpts(); }

    /** Ajustes: fuente, audio, subtítulos y servidor. La clave de TMDB viene al compilar; aquí solo se borra una propia, si hay. */
    void settings() {
        final boolean hasKey = Secrets.has(a, Secrets.TMDB);
        List<PlayerActivity.Item> it = new ArrayList<>();
        it.add(new PlayerActivity.Item("📺  Fuente: " + srcName(), false, this::pickSource));
        it.add(new PlayerActivity.Item("💬  BingeAPI · subtítulos en español: " + (subsOn() ? "activado" : "desactivado"), subsOn(), this::toggleSubs));
        it.add(new PlayerActivity.Item("🖥  BingeAPI · " + serverText(), false, this::pickServer));
        final boolean mon = a.prefs.getBoolean("monitor", false);
        it.add(new PlayerActivity.Item("📊  Monitor de FPS y cortes: " + (mon ? "activado" : "apagado"), mon, () -> {
            a.prefs.edit().putBoolean("monitor", !mon).apply();
            a.h.post(a.fpsTick);
            a.toast(mon ? "Monitor de FPS apagado" : "Verás FPS, cuadros perdidos, buffer y cortes sobre el video");
        }));
        final String ex = a.prefs.getString("extraer", "auto");
        it.add(new PlayerActivity.Item("🎞  Páginas web · video en Mochi Player: " + ("si".equals(ex) ? "siempre" : "no".equals(ex) ? "nunca" : "según la red"), false, () -> {
            String n = "auto".equals(ex) ? "si" : "si".equals(ex) ? "no" : "auto";
            a.prefs.edit().putString("extraer", n).apply();
            a.toast("si".equals(n) ? "Siempre: saca el video de la página" : "no".equals(n) ? "Nunca: se ve en el navegador de Mochi" : "Según la red: no lo saca con datos medidos");
        }));
        if (hasKey) it.add(new PlayerActivity.Item("🗑  Borrar la clave propia de esta tele (usar la incluida)", false, () -> { Secrets.put(a, Secrets.TMDB, ""); a.toast("Clave de TMDB borrada"); reload(); }));
        a.sheet("Ajustes de Películas y series", it);
    }

    /** Cambió la clave: se vuelve a elegir la fuente de datos. */
    private void reload() {
        gen++;
        if (a.feed != null) a.feed.reset();
        provider = Catalog.current(a);
        results.clear(); lastQuery = ""; current = null; lastFocus = null;
        setDetail(false);
        sub.setText("Datos: " + provider.name() + " · fuente " + srcName());
        showIdle();
        search.requestFocus();
    }

    /** Arma el enlace público del embed (película o episodio) y lo abre en el WebView a pantalla completa. */
    private void watch(final Catalog.Title t, final Catalog.Episode ep) {
        final String name = ep == null ? t.name : t.name + " · T" + ep.season + " E" + ep.number + (ep.name != null && !ep.name.isEmpty() ? " · " + ep.name : "");
        lastFocus = a.getCurrentFocus();
        hideKeyboard();
        recordarEp(t, ep); if (ep != null) botonSeguir();
        if (av1On() || (autoOn() && provider instanceof Catalog.Tmdb)) { watchAv1(t, ep, name); return; }
        watchBinge(t, ep, name);
    }

    private void watchBinge(final Catalog.Title t, final Catalog.Episode ep, final String name) {
        gen++;   // si quedaba una búsqueda en AnimeAV1, ya no abre nada
        String u = ep == null ? BingeApi.movie(t.id, subsOn(), server()) : BingeApi.episode(t.id, ep.season, ep.number, subsOn(), server());
        if (u == null) { detailState("⚠  El ID «" + t.id + "» no es válido (IMDb tt… o TMDB numérico).", false); return; }
        cerrarVideo();
        detailState(null, false);
        a.airiSay(Airi.JUMP, "¡A ver «" + name + "»!", 2500);
        EmbedActivity.start(a, u, name);
    }

    /** AnimeAV1: se ubica el capítulo exacto y se abre su página en el navegador de Mochi (parte solo). */
    private void watchAv1(final Catalog.Title t, final Catalog.Episode ep, final String name) {
        if (!(provider instanceof Catalog.Tmdb)) { detailState("⚠  AnimeAV1 necesita el catálogo de TMDB. Prueba con otra fuente.", false); return; }
        final Catalog.Tmdb tmdb = (Catalog.Tmdb) provider;
        final boolean auto = autoOn();
        detailState(auto ? "⏳  Abriendo…" : "⏳  Buscándolo en AnimeAV1…", false);
        final int g = ++gen;
        ioAv1.execute(() -> {
            String u = null, e = null;
            try { u = AnimeAv1.enlace(tmdb, t, ep, () -> { if (g != gen) throw new Catalog.CatalogException("Cancelado"); }); }
            catch (Catalog.CatalogException x) { e = x.getMessage(); }
            catch (RuntimeException x) { e = "No pude ubicarlo en AnimeAV1."; }
            final String fu = u, fe = e;
            a.h.post(() -> {
                if (g != gen) return;
                if (!isOpen()) { detailState(null, false); return; }
                if (fu == null && auto) { watchBinge(t, ep, name); return; }
                if (fu == null) { detailState("⚠  " + fe, false); return; }
                cerrarVideo();
                detailState(null, false);
                a.airiSay(Airi.JUMP, "¡A ver «" + name + "»!", 2500);
                if ("no".equals(a.prefs.getString("extraer", "auto"))) { a.verPagina(fu, name, false); return; }   // «nunca»: el navegador, y Atrás vuelve a la ficha
                a.arteProximo = t.backdropUrl != null ? t.backdropUrl : t.imageUrl;
                a.open(fu, name, new java.util.LinkedHashMap<>(), "auto", 0, null);
                a.volverACatalogo = true; a.anime.espera = false;
            });
        });
    }

    /** El video de Mochi Player que estaba debajo se cierra (queda guardado dónde ibas). */
    private void cerrarVideo() {
        if (!overPlayback || a.url == null) return;
        a.grabShot();
        a.stopPlayback();
        overPlayback = false; resumeOnClose = false;
    }
}
