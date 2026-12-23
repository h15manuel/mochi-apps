package com.mochi.player;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Ficha de una película de Muvix Go Florida Talca: fondo, carátula, datos, sinopsis, tráiler y, por día, todas las
 * funciones (sala y formato). Al elegir una función aparece un código QR con su enlace de compra de muvix.cl,
 * para pagar en el teléfono. Se maneja con la cruceta; Atrás vuelve al inicio.
 */
final class CineScreen {
    private final PlayerActivity a;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private FrameLayout root;
    private ImageView backdrop, poster, qrImg;
    private TextView title, meta, release, people, synopsis, state, qrTitle, qrSub, trailerBtn;
    private LinearLayout dayRow, timeRow, actions;
    private View dayScroll, timeScroll, qrBox;
    private ScrollView content;
    private MuvixParse.Movie movie;
    private MuvixParse.Detail detail;
    private int daySel;
    private int gen;
    private View lastFocus;

    CineScreen(PlayerActivity a) { this.a = a; build(); }

    View view() { return root; }
    boolean isOpen() { return root.getVisibility() == View.VISIBLE; }

    private void build() {
        root = new FrameLayout(a);
        root.setBackgroundColor(PlayerActivity.BASE);
        backdrop = new ImageView(a);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
        View scrimL = new View(a);
        scrimL.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { Ui.alpha(Ui.BG, 0xF2), Ui.alpha(Ui.BG, 0xD9), Ui.alpha(Ui.BG, 0x66) }));
        root.addView(scrimL, new FrameLayout.LayoutParams(-1, -1));
        View scrimB = new View(a);
        scrimB.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { Ui.alpha(Ui.BG, 0xFF), Ui.alpha(Ui.BG, 0xCC), Ui.alpha(Ui.BG, 0x00) }));
        root.addView(scrimB, new FrameLayout.LayoutParams(-1, a.dp(380), Gravity.BOTTOM));

        ScrollView sv = new ScrollView(a);
        sv.setFillViewport(true); sv.setVerticalScrollBarEnabled(false); sv.setClipChildren(false);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(a.dp(Ui.SAFE_H), a.dp(Ui.SAFE_V + 10), a.dp(Ui.SAFE_H), a.dp(PlayerActivity.STRIP + 16));
        col.setClipChildren(false); col.setClipToPadding(false);
        sv.addView(col);
        content = sv;
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        TextView chain = a.label(Muvix.CINEMA_NAME, 13, PlayerActivity.PINK);
        chain.setTypeface(a.monoB);
        Ui.lead(chain, Ui.Icon.TICKET, 18);
        col.addView(chain);

        LinearLayout top = new LinearLayout(a);
        top.setClipChildren(false);
        top.setPadding(0, a.dp(14), 0, 0);
        poster = new ImageView(a);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(a.box(PlayerActivity.SURFACE, Ui.R_CARD));
        poster.setClipToOutline(true);
        poster.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(a.dp(170), a.dp(255));
        if (a.movil) { pp.width = a.dp(116); pp.height = a.dp(174); }
        pp.rightMargin = a.dp(a.movil ? 16 : 30);
        top.addView(poster, pp);
        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setClipChildren(false);
        title = a.label("", Ui.DISPLAY, PlayerActivity.TEXT);
        Ui.ficha(title, a.movil);
        info.addView(title);
        meta = a.label("", Ui.BODY, PlayerActivity.TEXT);   // el celeste queda para lo actual
        meta.setPadding(0, a.dp(8), 0, 0);
        info.addView(meta);
        release = a.label("", 14, PlayerActivity.PEACH);
        release.setPadding(0, a.dp(4), 0, 0);
        info.addView(release);
        synopsis = a.label("", Ui.BODY, Ui.ON_IMAGE);
        synopsis.setMaxLines(a.movil ? 6 : 4); synopsis.setEllipsize(TextUtils.TruncateAt.END);
        synopsis.setLineSpacing(a.dp(3), 1f);
        synopsis.setPadding(0, a.dp(12), a.dp(a.movil ? 0 : 80), 0);
        info.addView(synopsis);
        people = a.label("", 12, PlayerActivity.OVER);
        people.setMaxLines(2); people.setEllipsize(TextUtils.TruncateAt.END);
        people.setPadding(0, a.dp(8), a.dp(a.movil ? 0 : 80), 0);
        info.addView(people);
        actions = new LinearLayout(a);
        actions.setClipChildren(false);
        actions.setPadding(0, a.dp(16), 0, 0);
        trailerBtn = a.button(Ui.Icon.PLAY, "Tráiler", this::trailer, true);
        actions.addView(trailerBtn);
        TextView back = a.button(Ui.Icon.BACK, "Volver", this::close);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2); bl.leftMargin = a.dp(Ui.S);
        if (!a.movil) actions.addView(back, bl);   // en el celular está el gesto Atrás
        info.addView(actions);
        top.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(top);

        TextView h = a.label("Funciones", Ui.TITLE, PlayerActivity.TEXT);
        Ui.fila(h, a.movil);
        h.setPadding(a.dp(2), a.dp(26), 0, a.dp(2));
        col.addView(h);
        state = a.label("", 14, PlayerActivity.SUB);
        state.setPadding(a.dp(2), a.dp(6), 0, a.dp(4));
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(state);

        dayRow = new LinearLayout(a); dayRow.setClipChildren(false);
        dayScroll = scroller(dayRow);
        col.addView(dayScroll, new LinearLayout.LayoutParams(-1, -2));
        // funciones del día elegido: una fila por sala y formato, con sus horarios
        timeRow = new LinearLayout(a); timeRow.setOrientation(LinearLayout.VERTICAL); timeRow.setClipChildren(false); timeRow.setClipToPadding(false);
        timeScroll = timeRow;
        col.addView(timeRow, new LinearLayout.LayoutParams(-1, -2));

        buildQr();
        root.setVisibility(View.GONE);
    }

    private View scroller(LinearLayout row) {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false); hs.setClipChildren(false); hs.setClipToPadding(false);
        hs.setPadding(a.dp(2), a.dp(10), a.dp(60), a.dp(6));
        hs.addView(row);
        return hs;
    }

    void medidasMovil() {
        if (content == null) return;
        ((android.view.ViewGroup) content).getChildAt(0).setPadding(a.bL + a.dp(16), a.bT + a.dp(16), a.bR + a.dp(16), a.bB + a.dp(24));
    }

    private void buildQr() {
        LinearLayout q = new LinearLayout(a);
        q.setOrientation(LinearLayout.VERTICAL);
        q.setGravity(Gravity.CENTER_HORIZONTAL);
        q.setPadding(a.dp(28), a.dp(24), a.dp(28), a.dp(22));
        q.setBackground(a.surface(Ui.R_XL));
        qrTitle = a.label("", Ui.TITLE_L, PlayerActivity.TEXT);
        qrTitle.setTypeface(a.monoB); qrTitle.setGravity(Gravity.CENTER);
        q.addView(qrTitle);
        qrSub = a.label("", 13, PlayerActivity.SUB);
        qrSub.setGravity(Gravity.CENTER);
        qrSub.setPadding(0, a.dp(6), 0, a.dp(14));
        q.addView(qrSub);
        qrImg = new ImageView(a);
        qrImg.setBackground(a.box(0xFFFFFFFF, 18));
        qrImg.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
        q.addView(qrImg, new LinearLayout.LayoutParams(a.dp(250), a.dp(250)));
        TextView hint = a.label("Escanéalo con la cámara del teléfono para elegir asientos y pagar en muvix.cl", 13, PlayerActivity.TEXT);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, a.dp(14), 0, a.dp(12));
        q.addView(hint);
        q.addView(a.button(Ui.Icon.CHECK, "Listo", this::closeQr, true));
        qrBox = q;
        q.setVisibility(View.GONE);
        root.addView(q, new FrameLayout.LayoutParams(a.dp(460), -2, Gravity.CENTER));
    }

    // ---------------------------------------------------------------- abrir

    /** Abre una película con todas sus versiones. cached: funciones ya cargadas por el inicio (o null). */
    void open(MuvixParse.Movie m, MuvixParse.Detail cached) {
        movie = m; detail = null; daySel = 0; lastFocus = null;
        MuvixParse.Film f = m.main();
        a.hideOverlay();
        a.closeAsk(); a.closeSheet();
        a.home.setVisibility(View.GONE);
        if (root.getVisibility() != View.VISIBLE) Ui.pageIn(root);
        root.setVisibility(View.VISIBLE);
        root.bringToFront();
        a.airi.bringToFront();
        a.airiBusy = false; a.airiHold = Long.MAX_VALUE / 2; a.updateAiri();
        qrBox.setVisibility(View.GONE);
        backdrop.setImageDrawable(null);
        if (f.tBackdrop != null) Images.into(backdrop, f.tBackdrop, Images.BACKDROP);
        Images.into(poster, m.poster(), Images.POSTER);
        title.setText(m.title);
        meta.setText(m.presale ? "Preventa" : "");
        release.setText(m.date != null ? "Estreno: " + m.date : "");
        synopsis.setText(f.tOverview == null ? "" : f.tOverview); people.setText("");
        trailerBtn.setVisibility(View.GONE);
        dayRow.removeAllViews(); timeRow.removeAllViews();
        state.setText("⏳  Buscando las funciones de Talca…");
        trailerBtn.post(() -> { View b = actions.getChildAt(1); if (b != null) b.requestFocus(); });
        if (cached != null) { show(cached); load(m, true); }   // se ve al instante y se actualiza por detrás
        else { a.airiNote("Reviso los horarios de\n«" + m.title + "»"); load(m, false); }
    }

    private void load(final MuvixParse.Movie m, final boolean quiet) {
        final int g = ++gen;
        io.execute(() -> {
            MuvixParse.Detail d = null;
            String err = null;
            try { d = a.feed.load(m); } catch (Exception e) { err = e.getMessage(); }
            final MuvixParse.Detail dd = d;
            final String ee = err;
            a.h.post(() -> {
                if (g != gen || !isOpen() || movie != m) return;
                if (dd == null) {
                    if (quiet) return;
                    state.setText("⚠  No pude leer las funciones en muvix.cl." + (ee == null ? "" : "\n" + ee));
                    dayRow.removeAllViews();
                    dayRow.addView(a.button(Ui.Icon.REFRESH, "Reintentar", () -> { state.setText("⏳  Reintentando…"); load(m, false); }));
                    dayRow.getChildAt(0).requestFocus();
                    return;
                }
                if (quiet && detail != null && sameShows(detail, dd)) return;
                View had = a.getCurrentFocus();
                boolean keep = quiet && had != null && PlayerActivity.inside(had, root);
                show(dd);
                if (keep && dayRow.getChildCount() > 0) { /* el foco ya quedó en el día */ }
            });
        });
    }

    private static boolean sameShows(MuvixParse.Detail x, MuvixParse.Detail y) {
        int a = 0, b = 0;
        for (MuvixParse.Day d : x.days) for (MuvixParse.Group g : d.groups) a += g.shows.size();
        for (MuvixParse.Day d : y.days) for (MuvixParse.Group g : d.groups) b += g.shows.size();
        return a == b && x.days.size() == y.days.size();
    }

    /** Días con funciones que todavía se pueden comprar (en «Hoy» se quitan las que ya pasaron). */
    private static java.util.List<MuvixParse.Day> upcoming(MuvixParse.Detail d, java.util.Calendar now) {
        String nowIso = String.format(java.util.Locale.ROOT, "%04d-%02d-%02dT%02d:%02d", now.get(java.util.Calendar.YEAR), now.get(java.util.Calendar.MONTH) + 1,
                now.get(java.util.Calendar.DAY_OF_MONTH), now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE));
        java.util.List<MuvixParse.Day> out = new java.util.ArrayList<>();
        for (MuvixParse.Day day : d.days) {
            MuvixParse.Day nd = new MuvixParse.Day();
            nd.date = day.date; nd.label = day.label;
            for (MuvixParse.Group g : day.groups) {
                MuvixParse.Group ng = new MuvixParse.Group();
                ng.room = g.room; ng.format = g.format;
                for (MuvixParse.Show sh : g.shows) if (sh.iso.compareTo(nowIso) > 0) ng.shows.add(sh);
                if (!ng.shows.isEmpty()) nd.groups.add(ng);
            }
            if (!nd.groups.isEmpty()) out.add(nd);
        }
        return out;
    }

    private java.util.List<MuvixParse.Day> days = new java.util.ArrayList<>();

    private void show(MuvixParse.Detail d) {
        detail = d;
        MuvixParse.Film f = movie.main();
        java.util.Calendar now = java.util.Calendar.getInstance();
        days = upcoming(d, now);
        // fondo y carátula de TMDB si se encontró la película (mejor calidad); si no, los de Muvix
        if (f.tBackdrop == null) Images.into(backdrop, d.backdrop, Images.BACKDROP);
        if (f.tPoster == null && d.poster != null) Images.into(poster, d.poster, Images.POSTER);
        title.setText(movie.title);
        StringBuilder m = new StringBuilder();
        if (d.minutes > 0) m.append(d.minutes / 60).append(" h ").append(d.minutes % 60).append(" min · ");
        if (d.genre != null && !d.genre.isEmpty()) m.append(d.genre).append(" · ");
        if (d.rating != null) m.append(d.rating).append(" · ");
        if (f.tRating > 0) m.append("★ ").append(String.format(java.util.Locale.ROOT, "%.1f", f.tRating)).append(" TMDB · ");
        if (!movie.rooms.isEmpty()) m.append(TextUtils.join(" · ", movie.rooms)).append(" · ");
        if (movie.variants.size() > 1) m.append(movie.variants.size()).append(" versiones · ");
        meta.setText(m.length() > 3 ? m.substring(0, m.length() - 3) : "");
        // venta de entradas
        String rel = d.release == null ? movie.date : d.release;
        String sale;
        if (days.isEmpty()) sale = "Aún sin funciones a la venta en Talca" + (rel == null ? "" : " · Estreno: " + rel);
        else if (movie.presale) sale = "🎟  Preventa abierta: ya puedes comprar · Estreno: " + (rel == null ? "" : rel) + "\nFunciones " + MuvixParse.range(rangeOf(days), now);
        else sale = "🎟  Entradas a la venta · funciones " + MuvixParse.range(rangeOf(days), now);
        release.setText(sale);
        synopsis.setText(d.synopsis != null && !d.synopsis.isEmpty() ? d.synopsis : f.tOverview == null ? "" : f.tOverview);
        String pl = (d.director == null || d.director.isEmpty() ? "" : "Dirección: " + d.director) + (d.actors == null || d.actors.isEmpty() ? "" : "   ·   Reparto: " + d.actors);
        people.setText(pl.replaceFirst("^   ·   ", ""));
        trailerBtn.setVisibility(d.trailer != null ? View.VISIBLE : View.GONE);
        dayRow.removeAllViews(); timeRow.removeAllViews();
        if (days.isEmpty()) {
            if (d.diag != null) android.util.Log.i("MochiPlayer", "muvix.cl: " + d.diag);   // para arreglarlo, no para la pantalla
            state.setText((d.days.isEmpty() ? "Muvix todavía no publica funciones en Talca para esta película." : "Ya pasaron todas las funciones publicadas en Talca."));
            (trailerBtn.getVisibility() == View.VISIBLE ? trailerBtn : actions.getChildAt(1)).requestFocus();
            return;
        }
        int total = 0;
        for (MuvixParse.Day day : days) for (MuvixParse.Group g : day.groups) total += g.shows.size();
        state.setText(total + " funciones en " + days.size() + (days.size() == 1 ? " día" : " días") + ". Elige el día y después el horario: te muestro el QR para comprar.");
        for (int i = 0; i < days.size(); i++) {
            final int ix = i;
            TextView chip = a.button(dayText(days.get(i), now), () -> pickDay(ix, true));
            chip.setContentDescription("Funciones de " + MuvixParse.dayName(days.get(i).date, now));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = a.dp(8);
            dayRow.addView(chip, lp);
        }
        pickDay(0, false);
        dayRow.getChildAt(0).requestFocus();
        a.airiSay(Airi.JUMP, total + " funciones en Talca.\nElige una y te muestro el QR.", 4500);
    }

    private static MuvixParse.Detail rangeOf(java.util.List<MuvixParse.Day> ds) { MuvixParse.Detail x = new MuvixParse.Detail(); x.days.addAll(ds); return x; }

    private static String dayText(MuvixParse.Day d, java.util.Calendar now) {
        int n = 0;
        for (MuvixParse.Group g : d.groups) n += g.shows.size();
        return cap(MuvixParse.dayName(d.date, now)) + " · " + n;
    }

    private void pickDay(int ix, boolean focusTimes) {
        if (detail == null || ix < 0 || ix >= days.size()) return;
        daySel = ix;
        java.util.Calendar now = java.util.Calendar.getInstance();
        for (int i = 0; i < dayRow.getChildCount(); i++) {
            TextView c = (TextView) dayRow.getChildAt(i);
            String l = dayText(days.get(i), now);
            c.setText(i == ix ? "● " + l : l);
        }
        timeRow.removeAllViews();
        final MuvixParse.Day day = days.get(ix);
        // una fila por sala y formato, ordenadas por su primera función
        java.util.List<MuvixParse.Group> gs = new java.util.ArrayList<>(day.groups);
        java.util.Collections.sort(gs, (x, y) -> x.shows.get(0).iso.compareTo(y.shows.get(0).iso));
        View first = null;
        for (final MuvixParse.Group g : gs) {
            java.util.Collections.sort(g.shows, (x, y) -> x.iso.compareTo(y.iso));
            int color = g.room.startsWith("Aera") ? PlayerActivity.BLUE : g.room.startsWith("MX4D") ? PlayerActivity.PINK : PlayerActivity.SUB;
            TextView head = a.label(groupName(g), 13, color);
            head.setTypeface(a.monoB);
            head.setPadding(a.dp(4), a.dp(10), 0, 0);
            timeRow.addView(head);
            LinearLayout row = new LinearLayout(a); row.setClipChildren(false);
            for (final MuvixParse.Show sh : g.shows) {
                View chip = timeChip(sh, g, () -> showQr(day, sh, g));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = a.dp(10);
                row.addView(chip, lp);
                if (first == null) first = chip;
            }
            timeRow.addView(scroller(row), new LinearLayout.LayoutParams(-1, -2));
        }
        if (focusTimes && first != null) first.requestFocus();
    }

    /** «Aera Dolby Atmos · 2D doblada · Infinity Vision». */
    static String groupName(MuvixParse.Group g) {
        String fmt = g.format == null ? "" : g.format.replace(" | ", " · ");
        String[] p = fmt.split(" · ");
        StringBuilder b = new StringBuilder(g.room);
        if (p.length >= 2) b.append(" · ").append(p[0]).append(" ").append(p[1].toLowerCase(java.util.Locale.ROOT));
        else if (!fmt.isEmpty()) b.append(" · ").append(fmt);
        for (int i = 2; i < p.length; i++) b.append(" · ").append(p[i]);
        return b.toString();
    }

    /** Horario: la hora grande y debajo el formato y la sala (como en la boletería). */
    private View timeChip(MuvixParse.Show s, MuvixParse.Group g, Runnable click) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(10));
        GradientDrawable bg = a.box(PlayerActivity.CARD, 20);
        c.setBackground(bg);
        boolean late = s.time.compareTo("05:00") < 0;
        TextView t = a.label(s.time + (late ? "  madrugada" : ""), 19, PlayerActivity.TEXT);
        t.setTypeface(a.monoB);
        c.addView(t);
        a.expressive(c, bg, PlayerActivity.CARD, 20, 14, 1.08f, new TextView[] { t }, new int[] { PlayerActivity.TEXT });
        c.setOnClickListener(v -> click.run());
        c.setContentDescription(s.time + ", " + groupName(g));
        return c;
    }

    static String cap(String s) { return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    // ---------------------------------------------------------------- QR de compra

    private void showQr(MuvixParse.Day day, MuvixParse.Show s, MuvixParse.Group g) {
        if (!MuvixParse.isBuyUrl(s.buyUrl)) { a.toast("Ese horario no trae un enlace de compra de Muvix"); return; }
        lastFocus = a.getCurrentFocus();
        Bitmap b;
        try { b = Qr.of(s.buyUrl, a.dp(230)); } catch (Exception e) { a.toast("No pude crear el código QR"); return; }
        qrImg.setImageBitmap(b);
        qrTitle.setText(movie.title);
        qrSub.setText(cap(MuvixParse.dayName(day.date, java.util.Calendar.getInstance())) + " · " + s.time + "\n" + groupName(g) + "\n" + Muvix.CINEMA_NAME);
        content.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        qrBox.setVisibility(View.VISIBLE);
        qrBox.bringToFront();
        a.airi.bringToFront();
        ((android.view.ViewGroup) qrBox).getChildAt(((android.view.ViewGroup) qrBox).getChildCount() - 1).requestFocus();
        a.airiSay(Airi.JUMP, "¡Escanéalo y compras\ndesde el teléfono!", 4000);
    }

    private void closeQr() {
        qrBox.setVisibility(View.GONE);
        content.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (lastFocus != null && lastFocus.isShown()) lastFocus.requestFocus();
    }

    private void trailer() {
        if (detail == null || detail.trailer == null) return;
        Uri u = Uri.parse(detail.trailer);
        String host = String.valueOf(u.getHost());
        if (!host.endsWith("youtube.com") && !host.equals("youtu.be")) { a.toast("El tráiler no es de YouTube"); return; }
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, u)); }
        catch (Exception e) { a.toast("No encontré una app para abrir YouTube"); }
    }

    // ---------------------------------------------------------------- cerrar

    /** Atrás: primero cierra el QR; después vuelve al inicio. */
    void back() {
        if (qrBox.getVisibility() == View.VISIBLE) { closeQr(); return; }
        close();
    }

    /** Si se abrió desde Inicio de Mochi Play: qué hacer al cerrar (volver allá) en vez de mostrar la portada. */
    Runnable alCerrar;

    void close() {
        gen++;
        root.setVisibility(View.GONE);
        Runnable r = alCerrar;
        alCerrar = null;
        if (r != null) r.run(); else a.showHome();
    }

    void hide() { gen++; alCerrar = null; root.setVisibility(View.GONE); qrBox.setVisibility(View.GONE); content.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS); }
}
