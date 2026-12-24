package com.mochi.ebook;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.HashSet;
import java.util.List;

/** Página de inicio: Leyendo ahora, Mihon, música, almacenamiento y favoritos. */
final class InicioPage extends LinearLayout {
    static final String MIHON = "app.mihon";

    private final HomeActivity a;
    private final LinearLayout permBanner;
    private final LinearLayout readCard;
    private final ImageView cover;
    private final TextView readTitle, readSub, readPage;
    private final Bar readBar;
    private final LinearLayout readMain, readEmpty, recentRow;
    private final View recentDivider;
    private final TextView recentLabel;
    private final TextView mihonSub;
    private final LinearLayout storageList;
    private final LinearLayout music;
    private final TextView musicTitle, musicArtist;
    private final ImageView playBtn;
    private final LinearLayout favRow;
    private final TextView favHint;
    private boolean hasRecents;

    private MediaSessionManager msm;
    private MediaController ctl;
    private final HashSet<String> playedHere = new HashSet<>();
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = l -> pickSession(l);
    private final MediaController.Callback ctlCb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { showMusic(); }
        @Override public void onMetadataChanged(MediaMetadata m) { showMusic(); }
        @Override public void onSessionDestroyed() { refreshMusic(); }
    };

    InicioPage(HomeActivity act) {
        super(act);
        a = act;
        Context c = act;
        setOrientation(VERTICAL);

        // Aviso de permiso (solo si falta).
        permBanner = Ui.row(c);
        permBanner.setBackground(Ui.press(Ui.box(Ui.PAPER, Ui.ACCENT, 12, 2), Ui.box(Ui.PRESS, Ui.ACCENT, 12, 2)));
        permBanner.setPadding(Ui.dp(18), Ui.dp(12), Ui.dp(18), Ui.dp(12));
        TextView pt = Ui.text(c, "Falta el permiso de archivos. Toca aquí para darlo.", 16, Ui.MED, Ui.ACCENT);
        permBanner.addView(pt, Ui.lp(0, -2, 1));
        permBanner.setOnClickListener(v -> a.askStorage());
        addView(permBanner, Ui.margins(Ui.lp(-1, -2), 0, 0, 0, 12));

        // ----- Leyendo ahora -----
        readCard = Ui.card(c, true);
        readCard.setBackground(Ui.cardBg());
        readMain = Ui.row(c);
        readMain.setGravity(Gravity.TOP);
        cover = new CoverView(c);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Ui.box(Ui.PAPER, Ui.INK, 4, 2));
        cover.setPadding(Ui.dp(2), Ui.dp(2), Ui.dp(2), Ui.dp(2));
        readMain.addView(cover, Ui.lp(-2, -1));

        LinearLayout info = Ui.col(c);
        info.setPadding(Ui.dp(20), Ui.dp(2), 0, 0);
        TextView lbl = Ui.label(c, "Leyendo ahora");
        lbl.setTextColor(Ui.ACCENT);
        info.addView(lbl);
        readTitle = Ui.text(c, "", 26, Ui.BOLD, Ui.INK);
        readTitle.setMaxLines(4);
        readTitle.setEllipsize(TextUtils.TruncateAt.END);
        readTitle.setLineSpacing(0, 1.08f);
        info.addView(readTitle, Ui.margins(Ui.lp(-1, -2), 0, 10, 0, 0));
        readSub = Ui.line(c, "", 16, Ui.REG, Ui.GRAY);
        info.addView(readSub, Ui.margins(Ui.lp(-1, -2), 0, 8, 0, 0));
        info.addView(Ui.flex(c), Ui.lp(1, 0, 1));
        readPage = Ui.line(c, "", 18, Ui.MED, Ui.INK);
        info.addView(readPage);
        readBar = new Bar(c);
        info.addView(readBar, Ui.margins(Ui.lp(-1, Ui.dp(12)), 0, 10, 0, 12));
        // Toda la tarjeta es el botón; esto solo lo dice.
        LinearLayout cont = Ui.row(c);
        cont.addView(Ui.line(c, "Seguir leyendo", 18, Ui.BOLD, Ui.INK));
        cont.addView(Ui.icon(c, "chevron", 22));
        info.addView(cont, Ui.lp(-2, -2));
        readMain.addView(info, Ui.lp(0, -1, 1));
        readCard.addView(readMain, Ui.lp(-1, 0, 1));

        readEmpty = Ui.col(c);
        readEmpty.setGravity(Gravity.CENTER);
        ImageView eb = Ui.icon(c, "book", 64);
        readEmpty.addView(eb);
        TextView et = Ui.text(c, "Abre un PDF o un CBZ desde Archivos", 21, Ui.BOLD, Ui.INK);
        et.setGravity(Gravity.CENTER);
        et.setPadding(0, Ui.dp(16), 0, Ui.dp(6));
        readEmpty.addView(et);
        TextView es = Ui.text(c, "El último que leas aparecerá aquí.", 16, Ui.REG, Ui.GRAY);
        es.setGravity(Gravity.CENTER);
        readEmpty.addView(es);
        readCard.addView(readEmpty, Ui.lp(-1, 0, 1));

        recentDivider = Ui.divider(c, Ui.LINE, 1);
        readCard.addView(recentDivider, Ui.margins(Ui.lp(-1, 1), 0, 16, 0, 12));
        recentLabel = Ui.label(c, "Recientes");
        readCard.addView(recentLabel);
        recentRow = Ui.row(c);
        readCard.addView(recentRow, Ui.margins(Ui.lp(-1, Ui.dp(72)), 0, 10, 0, 0));
        addView(readCard, Ui.lp(-1, 0, 1));

        // ----- Mihon + almacenamiento -----
        LinearLayout duo = Ui.row(c);
        duo.setGravity(Gravity.TOP);
        LinearLayout mihon = Ui.card(c, true);
        mihon.setBackground(Ui.cardBg());
        LinearLayout mh = Ui.row(c);
        mh.addView(Ui.icon(c, "manga", 38));
        mh.addView(Ui.flex(c));
        mh.addView(Ui.icon(c, "chevron", 26));
        mihon.addView(mh);
        mihon.addView(Ui.flex(c), Ui.lp(1, 0, 1));
        mihon.addView(Ui.line(c, "Manga · Mihon", 22, Ui.BOLD, Ui.INK));
        mihonSub = Ui.line(c, "Tu biblioteca de manga", 15, Ui.REG, Ui.GRAY);
        mihon.addView(mihonSub, Ui.margins(Ui.lp(-1, -2), 0, 6, 0, 0));
        mihon.setOnClickListener(v -> openMihon());
        duo.addView(mihon, Ui.margins(Ui.lp(0, -1, 1), 0, 0, 7, 0));

        LinearLayout stor = Ui.card(c, true);
        stor.setBackground(Ui.cardBg());
        LinearLayout sh = Ui.row(c);
        sh.addView(Ui.icon(c, "sd", 26));
        TextView stl = Ui.line(c, "Almacenamiento", 17, Ui.BOLD, Ui.INK);
        stl.setPadding(Ui.dp(10), 0, 0, 0);
        sh.addView(stl);
        stor.addView(sh);
        storageList = Ui.col(c);
        stor.addView(storageList, Ui.lp(-1, 0, 1));
        stor.setOnClickListener(v -> a.showTab(HomeActivity.TAB_FILES));
        duo.addView(stor, Ui.margins(Ui.lp(0, -1, 1), 7, 0, 0, 0));
        addView(duo, Ui.margins(Ui.lp(-1, Ui.dp(132)), 0, 14, 0, 0));

        // ----- Música (solo si suena algo) -----
        music = Ui.card(c, false);
        music.setGravity(Gravity.CENTER_VERTICAL);
        music.setPadding(Ui.dp(18), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        music.addView(Ui.icon(c, "music", 30));
        LinearLayout mt = Ui.col(c);
        mt.setPadding(Ui.dp(14), 0, Ui.dp(8), 0);
        musicTitle = Ui.line(c, "", 19, Ui.BOLD, Ui.INK);
        musicArtist = Ui.line(c, "", 15, Ui.REG, Ui.GRAY);
        mt.addView(musicTitle);
        mt.addView(musicArtist, Ui.margins(Ui.lp(-1, -2), 0, 4, 0, 0));
        music.addView(mt, Ui.lp(0, -2, 1));
        music.addView(Ui.iconButton(c, "prev", v -> transport(-1)));
        music.addView(Ui.space(c, Ui.dp(8), 1));
        playBtn = Ui.iconButton(c, "play", v -> transport(0));
        music.addView(playBtn);
        music.addView(Ui.space(c, Ui.dp(8), 1));
        music.addView(Ui.iconButton(c, "next", v -> transport(1)));
        music.setVisibility(GONE);
        addView(music, Ui.margins(Ui.lp(-1, -2), 0, 14, 0, 0));

        // ----- Favoritos -----
        LinearLayout favCard = Ui.card(c, true);
        favCard.setPadding(Ui.dp(8), Ui.dp(10), Ui.dp(8), Ui.dp(8));
        FrameLayout favFrame = new FrameLayout(c);
        favRow = Ui.row(c);
        favFrame.addView(favRow, new FrameLayout.LayoutParams(-1, -1));
        favHint = Ui.text(c, "Mantén pulsada una app en Apps y elige «Añadir a inicio».", 16, Ui.REG, Ui.GRAY);
        favHint.setGravity(Gravity.CENTER);
        favHint.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
        favFrame.addView(favHint, new FrameLayout.LayoutParams(-1, -1));
        favCard.addView(favFrame, Ui.lp(-1, Ui.dp(84)));
        addView(favCard, Ui.margins(Ui.lp(-1, -2), 0, 14, 0, 0));
    }

    // ---------- Refresco (onResume) ----------

    void refresh() {
        permBanner.setVisibility(a.hasStorage() ? GONE : VISIBLE);
        refreshReading();
        refreshMihon();
        refreshStorage();
        refreshFavs();
    }

    private void refreshReading() {
        List<Store.Doc> rec = a.hasStorage() ? a.store.recents(4) : java.util.Collections.emptyList();
        if (rec.isEmpty()) {
            readMain.setVisibility(GONE);
            readEmpty.setVisibility(VISIBLE);
            hasRecents = false;
            showRecents();
            readCard.setOnClickListener(v -> a.showTab(HomeActivity.TAB_FILES));
            return;
        }
        readMain.setVisibility(VISIBLE);
        readEmpty.setVisibility(GONE);
        Store.Doc d = rec.get(0);
        File f = new File(d.path);
        readTitle.setText(Fs.baseName(f.getName()));
        File parent = f.getParentFile();
        readSub.setText(parent == null ? "" : parent.getName() + " · " + Fs.ext(f).toUpperCase());
        int n = Math.max(1, d.count);
        readPage.setText(d.count > 0 ? "Página " + (d.page + 1) + " de " + d.count : "Página " + (d.page + 1));
        readBar.set(d.count > 0 ? (d.page + 1f) / n : 0f);
        cover.setImageDrawable(new Icon("book"));
        Thumbs.load(a, f, cover, null);
        readCard.setOnClickListener(v -> a.openFile(f));

        recentRow.removeAllViews();
        hasRecents = rec.size() > 1;
        showRecents();
        for (int i = 1; i < 4; i++) {
            if (i >= rec.size()) {
                recentRow.addView(new View(a), Ui.lp(0, -1, 1));
                continue;
            }
            Store.Doc r = rec.get(i);
            File rf = new File(r.path);
            LinearLayout item = Ui.row(a);
            item.setBackground(Ui.roundPress(8));
            item.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
            ImageView t = new ImageView(a);
            t.setScaleType(ImageView.ScaleType.CENTER_CROP);
            t.setBackground(Ui.box(Ui.PAPER, Ui.INK, 3, 1.5f));
            t.setPadding(Ui.dp(1), Ui.dp(1), Ui.dp(1), Ui.dp(1));
            t.setImageDrawable(new Icon("book"));
            item.addView(t, Ui.lp(Ui.dp(54), -1));
            LinearLayout tx = Ui.col(a);
            tx.setPadding(Ui.dp(10), 0, 0, 0);
            TextView nm = Ui.text(a, Fs.baseName(rf.getName()), 15, Ui.BOLD, Ui.INK);
            nm.setMaxLines(2);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(nm);
            TextView pg = Ui.line(a, r.count > 0 ? "p. " + (r.page + 1) + " de " + r.count : "", 13, Ui.REG, Ui.GRAY);
            tx.addView(pg, Ui.margins(Ui.lp(-1, -2), 0, 4, 0, 0));
            item.addView(tx, Ui.lp(0, -2, 1));
            item.setOnClickListener(v -> a.openFile(rf));
            recentRow.addView(item, Ui.margins(Ui.lp(0, -1, 1), i == 1 ? 0 : 4, 0, i == 3 ? 0 : 4, 0));
            Thumbs.load(a, rf, t, null);
        }
    }

    /** Con el widget de música no hay lugar para la fila de recientes: se esconde mientras suena. */
    private void showRecents() {
        boolean on = hasRecents && music.getVisibility() != VISIBLE;
        int v = on ? VISIBLE : GONE;
        if (recentRow.getVisibility() == v) return;
        recentDivider.setVisibility(v);
        recentLabel.setVisibility(v);
        recentRow.setVisibility(v);
    }

    private void refreshMihon() {
        boolean has;
        try {
            a.getPackageManager().getPackageInfo(MIHON, 0);
            has = true;
        } catch (PackageManager.NameNotFoundException e) {
            has = false;
        }
        mihonSub.setText(has ? "Tu biblioteca de manga" : "Mihon no está instalado");
    }

    private void openMihon() {
        Intent i = a.getPackageManager().getLaunchIntentForPackage(MIHON);
        if (i == null) {
            Ui.info(a, "Mihon no está instalado", "Instala Mihon (app.mihon) para leer manga desde aquí.");
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        a.store.setLastReader(MIHON);
        a.launch(i);
    }

    private void refreshStorage() {
        storageList.removeAllViews();
        List<Fs.Volume> vols = Fs.volumes(a);
        int shown = 0;
        for (Fs.Volume v : vols) {
            if (shown == 2) break;
            long[] s = Fs.stat(v.dir);
            if (s[0] <= 0) continue;
            shown++;
            LinearLayout r = Ui.row(a);
            r.addView(Ui.line(a, v.label, 14, Ui.MED, Ui.INK), Ui.lp(0, -2, 1));
            r.addView(Ui.line(a, Fs.size(s[1]) + " libres", 14, Ui.REG, Ui.GRAY));
            storageList.addView(r, Ui.margins(Ui.lp(-1, -2), 0, shown == 1 ? 12 : 8, 0, 6));
            Bar b = new Bar(a);
            b.set(1f - (float) s[1] / s[0]);
            storageList.addView(b, Ui.lp(-1, Ui.dp(10)));
            if (vols.size() == 1) {
                TextView tot = Ui.line(a, "Usado " + Fs.size(s[0] - s[1]) + " de " + Fs.size(s[0]), 13, Ui.REG, Ui.GRAY);
                storageList.addView(tot, Ui.margins(Ui.lp(-1, -2), 0, 8, 0, 0));
            }
        }
    }

    // ---------- Favoritos ----------

    void refreshFavs() {
        favRow.removeAllViews();
        List<String> favs = a.store.favs();
        favHint.setVisibility(favs.isEmpty() ? VISIBLE : GONE);
        if (favs.isEmpty()) return;
        PackageManager pm = a.getPackageManager();
        for (int i = 0; i < Store.MAX_FAVS; i++) {
            if (i >= favs.size()) {
                favRow.addView(new View(a), Ui.lp(0, -1, 1));
                continue;
            }
            final String key = favs.get(i);
            LinearLayout cell = Ui.col(a);
            cell.setGravity(Gravity.CENTER);
            cell.setBackground(Ui.roundPress(10));
            ImageView ic = new ImageView(a);
            ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cell.addView(ic, Ui.lp(Ui.dp(52), Ui.dp(52)));
            TextView lb = Ui.line(a, "", 13, Ui.MED, Ui.INK);
            lb.setGravity(Gravity.CENTER);
            lb.setPadding(Ui.dp(2), Ui.dp(6), Ui.dp(2), 0);
            cell.addView(lb, Ui.lp(-1, -2));
            if (key.startsWith("app:")) {
                ComponentName cn = ComponentName.unflattenFromString(key.substring(4));
                if (cn == null) continue;
                try {
                    ActivityInfo ai = pm.getActivityInfo(cn, 0);
                    lb.setText(ai.loadLabel(pm));
                    Drawable d = Apps.icon(a, cn);
                    if (d != null) ic.setImageDrawable(d);
                } catch (Exception e) {
                    lb.setText(cn.getPackageName());
                    ic.setImageDrawable(new Icon("apps").color(Ui.SOFT));
                }
                cell.setOnClickListener(v -> a.launchApp(cn));
            } else {
                File f = new File(key.substring(5));
                lb.setText(f.isDirectory() ? f.getName() : Fs.baseName(f.getName()));
                ic.setImageDrawable(new Icon(Fs.iconFor(f)));
                ic.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
                cell.setOnClickListener(v -> a.openFile(f));
            }
            cell.setOnLongClickListener(v -> {
                Ui.menu(a, lb.getText().toString(), new String[]{"Quitar de inicio"}, k -> {
                    a.store.removeFav(key);
                    refreshFavs();
                });
                return true;
            });
            favRow.addView(cell, Ui.lp(0, -1, 1));
        }
    }

    // ---------- Música ----------

    void startMusic() {
        MusicListener.onChange = this::refreshMusic;
        if (msm == null) msm = (MediaSessionManager) a.getSystemService(Context.MEDIA_SESSION_SERVICE);
        try {
            msm.addOnActiveSessionsChangedListener(sessions, new ComponentName(a, MusicListener.class), a.ui);
        } catch (Exception ignored) { }
        refreshMusic();
    }

    void stopMusic() {
        MusicListener.onChange = null;
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(sessions); } catch (Exception ignored) { }
        setController(null);
    }

    private void refreshMusic() {
        if (msm == null || !a.isResumedNow()) return;
        try {
            pickSession(msm.getActiveSessions(new ComponentName(a, MusicListener.class)));
        } catch (Exception e) {
            setController(null); // sin acceso a notificaciones: no hay widget
            showMusic();
        }
    }

    private static boolean playing(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        if (s == null) return false;
        int st = s.getState();
        return st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
                || st == PlaybackState.STATE_CONNECTING;
    }

    private void pickSession(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            for (MediaController c : list) {
                if (playing(c)) {
                    best = c;
                    playedHere.add(c.getPackageName());
                    break;
                }
            }
            // En pausa se sigue mostrando si sonó mientras el launcher estaba a mano.
            if (best == null) for (MediaController c : list) if (playedHere.contains(c.getPackageName()) && c.getMetadata() != null) { best = c; break; }
        }
        setController(best);
        showMusic();
    }

    private void setController(MediaController c) {
        if (ctl != null && (c == null || !c.getSessionToken().equals(ctl.getSessionToken()))) {
            ctl.unregisterCallback(ctlCb);
            ctl = null;
        }
        if (c != null && ctl == null) {
            ctl = c;
            ctl.registerCallback(ctlCb, a.ui);
        }
    }

    private void showMusic() {
        MediaController c = ctl;
        MediaMetadata m = c == null ? null : c.getMetadata();
        String title = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (c == null || title == null || title.isEmpty()
                || !(playing(c) || playedHere.contains(c.getPackageName()))) {
            music.setVisibility(GONE);
            showRecents();
            return;
        }
        if (playing(c)) playedHere.add(c.getPackageName());
        String artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null || artist.isEmpty()) artist = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (artist == null || artist.isEmpty()) artist = appName(c.getPackageName());
        if (!title.equals(musicTitle.getText().toString())) musicTitle.setText(title);
        if (!artist.equals(musicArtist.getText().toString())) musicArtist.setText(artist);
        playBtn.setImageDrawable(new Icon(playing(c) ? "pause" : "play"));
        music.setVisibility(VISIBLE);
        showRecents();
    }

    private String appName(String pkg) {
        try {
            PackageManager pm = a.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private void transport(int what) {
        MediaController c = ctl;
        if (c == null) return;
        MediaController.TransportControls t = c.getTransportControls();
        if (what < 0) t.skipToPrevious();
        else if (what > 0) t.skipToNext();
        else if (playing(c)) t.pause();
        else t.play();
    }

    // ---------- Vistas pequeñas ----------

    /** Portada: ancho = 0,72 × alto, para que llene el alto disponible de la tarjeta. */
    static final class CoverView extends ImageView {
        CoverView(Context c) { super(c); }

        @Override
        protected void onMeasure(int ws, int hs) {
            int h = MeasureSpec.getSize(hs);
            int w = Math.round(h * 0.72f);
            int maxW = MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED ? w : MeasureSpec.getSize(ws) / 2;
            w = Math.min(w, maxW);
            setMeasuredDimension(w, h);
        }
    }

    /** Barra de progreso plana: borde negro, relleno negro. */
    static final class Bar extends View {
        private float v;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Bar(Context c) { super(c); }

        void set(float f) {
            v = Math.max(0f, Math.min(1f, f));
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2f, sw = Ui.dp(1.5f);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setColor(Ui.INK);
            c.drawRoundRect(sw / 2, sw / 2, w - sw / 2, h - sw / 2, r, r, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            float fw = (w - sw * 4) * v;
            if (fw > 0) c.drawRoundRect(sw * 2, sw * 2, sw * 2 + Math.max(fw, h - sw * 4), h - sw * 2, r, r, p);
        }
    }
}
