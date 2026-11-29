package com.casita.player;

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
    private MuvixParse.Film film;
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
        scrimL.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { 0xF21B1A1E, 0xD91B1A1E, 0x661B1A1E }));
        root.addView(scrimL, new FrameLayout.LayoutParams(-1, -1));
        View scrimB = new View(a);
        scrimB.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] { 0xFF1B1A1E, 0xCC1B1A1E, 0x001B1A1E }));
        root.addView(scrimB, new FrameLayout.LayoutParams(-1, a.dp(380), Gravity.BOTTOM));

        ScrollView sv = new ScrollView(a);
        sv.setFillViewport(true); sv.setVerticalScrollBarEnabled(false); sv.setClipChildren(false);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(a.dp(48), a.dp(40), a.dp(48), a.dp(PlayerActivity.STRIP + 16));
        col.setClipChildren(false); col.setClipToPadding(false);
        sv.addView(col);
        content = sv;
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        TextView chain = a.label("🎬  " + Muvix.CINEMA_NAME, 13, PlayerActivity.PINK);
        chain.setTypeface(a.monoB);
        col.addView(chain);

        LinearLayout top = new LinearLayout(a);
        top.setClipChildren(false);
        top.setPadding(0, a.dp(14), 0, 0);
        poster = new ImageView(a);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(a.box(PlayerActivity.SURFACE, 22));
        poster.setClipToOutline(true);
        poster.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(a.dp(170), a.dp(255));
        pp.rightMargin = a.dp(30);
        top.addView(poster, pp);
        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setClipChildren(false);
        title = a.label("", 34, PlayerActivity.TEXT);
        title.setTypeface(a.monoB); title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 0.92f);
        info.addView(title);
        meta = a.label("", 15, PlayerActivity.ACCENT);
        meta.setPadding(0, a.dp(8), 0, 0);
        info.addView(meta);
        release = a.label("", 14, PlayerActivity.PEACH);
        release.setPadding(0, a.dp(4), 0, 0);
        info.addView(release);
        synopsis = a.label("", 14, PlayerActivity.SUB);
        synopsis.setMaxLines(4); synopsis.setEllipsize(TextUtils.TruncateAt.END);
        synopsis.setLineSpacing(a.dp(3), 1f);
        synopsis.setPadding(0, a.dp(12), a.dp(80), 0);
        info.addView(synopsis);
        people = a.label("", 12, PlayerActivity.OVER);
        people.setMaxLines(2); people.setEllipsize(TextUtils.TruncateAt.END);
        people.setPadding(0, a.dp(8), a.dp(80), 0);
        info.addView(people);
        actions = new LinearLayout(a);
        actions.setClipChildren(false);
        actions.setPadding(0, a.dp(16), 0, 0);
        trailerBtn = a.button("▶  Tráiler", this::trailer);
        actions.addView(trailerBtn);
        TextView back = a.button("Volver", this::close);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2); bl.leftMargin = a.dp(10);
        actions.addView(back, bl);
        info.addView(actions);
        top.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(top);

        TextView h = a.label("Funciones", 20, PlayerActivity.TEXT);
        h.setTypeface(a.monoB);
        h.setPadding(a.dp(2), a.dp(26), 0, a.dp(2));
        col.addView(h);
        state = a.label("", 14, PlayerActivity.SUB);
        state.setPadding(a.dp(2), a.dp(6), 0, a.dp(4));
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(state);

        dayRow = new LinearLayout(a); dayRow.setClipChildren(false);
        dayScroll = scroller(dayRow);
        col.addView(dayScroll, new LinearLayout.LayoutParams(-1, -2));
        timeRow = new LinearLayout(a); timeRow.setClipChildren(false);
        timeScroll = scroller(timeRow);
        col.addView(timeScroll, new LinearLayout.LayoutParams(-1, -2));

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

    private void buildQr() {
        LinearLayout q = new LinearLayout(a);
        q.setOrientation(LinearLayout.VERTICAL);
        q.setGravity(Gravity.CENTER_HORIZONTAL);
        q.setPadding(a.dp(28), a.dp(24), a.dp(28), a.dp(22));
        q.setBackground(a.surface(32));
        qrTitle = a.label("", 20, PlayerActivity.TEXT);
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
        q.addView(a.button("Listo", this::closeQr));
        qrBox = q;
        q.setVisibility(View.GONE);
        root.addView(q, new FrameLayout.LayoutParams(a.dp(460), -2, Gravity.CENTER));
    }

    // ---------------------------------------------------------------- abrir

    void open(MuvixParse.Film f) {
        film = f; detail = null; daySel = 0; lastFocus = null;
        a.hideOverlay();
        a.closeAsk(); a.closeSheet();
        a.home.setVisibility(View.GONE);
        root.setVisibility(View.VISIBLE);
        root.bringToFront();
        a.airi.bringToFront();
        a.airiBusy = false; a.airiHold = Long.MAX_VALUE / 2; a.updateAiri();
        qrBox.setVisibility(View.GONE);
        backdrop.setImageDrawable(null);
        if (f.tBackdrop != null) Images.into(backdrop, f.tBackdrop, Images.BACKDROP);
        Images.into(poster, f.poster(), Images.POSTER);
        title.setText(MuvixParse.title(f.title));
        meta.setText(f.presale ? "Preventa" : "");
        release.setText(f.date != null ? "Estreno: " + f.date : "");
        synopsis.setText(f.tOverview == null ? "" : f.tOverview); people.setText("");
        trailerBtn.setVisibility(View.GONE);
        dayRow.removeAllViews(); timeRow.removeAllViews();
        state.setText("⏳  Buscando las funciones de Talca…");
        trailerBtn.post(() -> ((View) actions.getChildAt(1)).requestFocus());
        a.airiNote("Reviso los horarios de\n«" + MuvixParse.title(f.title) + "»");
        load(f);
    }

    private void load(final MuvixParse.Film f) {
        final int g = ++gen;
        io.execute(() -> {
            MuvixParse.Detail d = null;
            String err = null;
            try { d = Muvix.detail(a, f); } catch (Exception e) { err = e.getMessage(); }
            final MuvixParse.Detail dd = d;
            final String ee = err;
            a.h.post(() -> {
                if (g != gen || !isOpen()) return;
                if (dd == null) {
                    state.setText("⚠  No pude leer la ficha en muvix.cl." + (ee == null ? "" : "\n" + ee));
                    dayRow.removeAllViews();
                    dayRow.addView(a.button("Reintentar", () -> { state.setText("⏳  Reintentando…"); load(f); }));
                    dayRow.getChildAt(0).requestFocus();
                    return;
                }
                show(dd);
            });
        });
    }

    private void show(MuvixParse.Detail d) {
        detail = d;
        // fondo y carátula de TMDB si se encontró la película (mejor calidad); si no, los de Muvix
        if (film.tBackdrop == null) Images.into(backdrop, d.backdrop, Images.BACKDROP);
        if (film.tPoster == null && d.poster != null) Images.into(poster, d.poster, Images.POSTER);
        title.setText(MuvixParse.title(d.title));
        StringBuilder m = new StringBuilder();
        if (film.presale) m.append("Preventa · ");
        if (d.minutes > 0) m.append(d.minutes / 60).append(" h ").append(d.minutes % 60).append(" min · ");
        if (d.genre != null && !d.genre.isEmpty()) m.append(d.genre).append(" · ");
        if (d.rating != null) m.append(d.rating).append(" · ");
        if (film.tRating > 0) m.append("★ ").append(String.format(java.util.Locale.ROOT, "%.1f", film.tRating)).append(" TMDB · ");
        if (!film.rooms.isEmpty()) m.append(TextUtils.join(" · ", film.rooms)).append(" · ");
        meta.setText(m.length() > 3 ? m.substring(0, m.length() - 3) : "");
        release.setText(d.release == null ? "" : "Estreno: " + d.release);
        synopsis.setText(d.synopsis != null && !d.synopsis.isEmpty() ? d.synopsis : film.tOverview == null ? "" : film.tOverview);
        String pl = (d.director == null || d.director.isEmpty() ? "" : "Dirección: " + d.director) + (d.actors == null || d.actors.isEmpty() ? "" : "   ·   Reparto: " + d.actors);
        people.setText(pl.replaceFirst("^   ·   ", ""));
        trailerBtn.setVisibility(d.trailer != null ? View.VISIBLE : View.GONE);
        dayRow.removeAllViews(); timeRow.removeAllViews();
        if (d.days.isEmpty()) {
            state.setText(film.date != null || film.presale ? "Todavía no hay funciones en Talca. Estreno: " + (d.release != null ? d.release : film.date) + "."
                    : "No hay funciones en Talca para esta película.");
            (trailerBtn.getVisibility() == View.VISIBLE ? trailerBtn : actions.getChildAt(1)).requestFocus();
            return;
        }
        int total = 0;
        for (MuvixParse.Day day : d.days) for (MuvixParse.Group g : day.groups) total += g.shows.size();
        state.setText(d.days.size() + (d.days.size() == 1 ? " día" : " días") + " con funciones · " + total + " horarios. Elige un horario para comprar con el teléfono.");
        for (int i = 0; i < d.days.size(); i++) {
            final int ix = i;
            TextView chip = a.button(cap(d.days.get(i).label), () -> pickDay(ix, true));
            chip.setContentDescription("Funciones del " + d.days.get(i).label);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = a.dp(8);
            dayRow.addView(chip, lp);
        }
        pickDay(0, false);
        dayRow.getChildAt(0).requestFocus();
        a.airiSay(Airi.JUMP, total + " funciones en Talca.\nElige una y te muestro el QR.", 4500);
    }

    private void pickDay(int ix, boolean focusTimes) {
        if (detail == null || ix < 0 || ix >= detail.days.size()) return;
        daySel = ix;
        for (int i = 0; i < dayRow.getChildCount(); i++) {
            TextView c = (TextView) dayRow.getChildAt(i);
            String l = cap(detail.days.get(i).label);
            c.setText(i == ix ? "● " + l : l);
        }
        timeRow.removeAllViews();
        final MuvixParse.Day day = detail.days.get(ix);
        for (Object[] x : Muvix.timeline(day)) {
            final MuvixParse.Show s = (MuvixParse.Show) x[0];
            final MuvixParse.Group g = (MuvixParse.Group) x[1];
            View chip = timeChip(s, g, () -> showQr(day, s, g));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = a.dp(10);
            timeRow.addView(chip, lp);
        }
        if (focusTimes && timeRow.getChildCount() > 0) timeRow.getChildAt(0).requestFocus();
    }

    /** Horario: la hora grande y debajo el formato y la sala (como en la boletería). */
    private View timeChip(MuvixParse.Show s, MuvixParse.Group g, Runnable click) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10));
        GradientDrawable bg = a.box(PlayerActivity.CARD, 20);
        c.setBackground(bg);
        boolean late = s.time.compareTo("05:00") < 0;
        TextView t = a.label(s.time + (late ? "  madrugada" : ""), 20, PlayerActivity.TEXT);
        t.setTypeface(a.monoB);
        c.addView(t);
        String fmt = g.format == null ? "" : MuvixParse.cap(g.format.replace(" | ", " ").toLowerCase(java.util.Locale.ROOT));
        int color = g.room.startsWith("Aera") ? PlayerActivity.BLUE : g.room.startsWith("MX4D") ? PlayerActivity.PINK : PlayerActivity.SUB;
        TextView f = a.label(fmt + " · " + g.room, 11, color);
        c.addView(f);
        a.expressive(c, bg, PlayerActivity.CARD, 20, 14, 1.08f, new TextView[] { t, f }, new int[] { PlayerActivity.TEXT, color });
        c.setOnClickListener(v -> click.run());
        c.setContentDescription(s.time + ", " + fmt + ", sala " + g.room);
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
        qrTitle.setText(MuvixParse.title(detail.title));
        String fmt = g.format == null ? "" : MuvixParse.cap(g.format.replace(" | ", " ").toLowerCase(java.util.Locale.ROOT));
        qrSub.setText(cap(day.label) + " · " + s.time + "\n" + fmt + " · Sala " + g.room + "\n" + Muvix.CINEMA_NAME);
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

    void close() {
        gen++;
        root.setVisibility(View.GONE);
        a.showHome();
    }

    void hide() { gen++; root.setVisibility(View.GONE); qrBox.setVisibility(View.GONE); content.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS); }
}
