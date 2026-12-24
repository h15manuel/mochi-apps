package com.mochi.ebook;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Visor de PDF y CBZ para tinta: una página por vez, toques por tercios, volumen pasa página,
 * modos Normal / Grises y contraste / Texto nítido, recorte de márgenes y zoom con detalle.
 * Todo el render va en un único hilo; en memoria solo la página actual, la anterior y la siguiente.
 */
public class ReaderActivity extends Activity implements PageView.Listener {
    static final String EXTRA_PATH = "path";

    private final ExecutorService rx = Executors.newSingleThreadExecutor(r -> new Thread(r, "visor"));
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final HashMap<Integer, Bitmap> cache = new HashMap<>();
    private final HashSet<Integer> pending = new HashSet<>();
    private final HashMap<Integer, RectF> crops = new HashMap<>(); // solo desde rx
    private final LruCache<Integer, Bitmap> thumbs = new LruCache<Integer, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(Integer k, Bitmap b) { return b.getByteCount(); }
    };

    private Store store;
    private Store.Doc st;
    private File file;
    private volatile Doc doc;
    private int count;
    private volatile int want;
    private volatile int gen;
    private volatile int vw, vh;
    private volatile int detailSeq;
    private int shown = -1;
    private boolean pendingBottom;
    private boolean destroyed;

    private FrameLayout root;
    private PageView pv;
    private TextView status;
    private LinearLayout top, bottom;
    private TextView pageLabel, progressLabel;
    private TextView[] modeBtn, fitBtn;
    private TextView cropBtn;
    private View overlay;
    private List<PdfOutline.Item> outline;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        store = Store.get(this);
        String path = getIntent().getStringExtra(EXTRA_PATH);
        if (path == null && getIntent().getData() != null) path = getIntent().getData().getPath();
        if (path == null) { finish(); return; }
        file = new File(path);
        st = store.doc(file.getAbsolutePath());
        store.setLastReader(getPackageName());
        want = Math.max(0, st.page);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setDecorFitsSystemWindows(false);
        build();
        hideBars();
        rx.execute(() -> {
            try {
                Doc d = Doc.open(file);
                doc = d;
                int n = d.count();
                ui.post(() -> opened(n));
            } catch (Throwable t) {
                ui.post(() -> status.setText("No se pudo abrir este archivo.\n\n" + file.getName()
                        + "\n\nPuede estar dañado o protegido con contraseña."));
            }
        });
    }

    // ---------- Interfaz ----------

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.PAPER);
        pv = new PageView(this);
        pv.setListener(this);
        root.addView(pv, new FrameLayout.LayoutParams(-1, -1));
        status = Ui.text(this, "Abriendo…", 20, Ui.REG, Ui.GRAY);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Ui.dp(32), 0, Ui.dp(32), 0);
        root.addView(status, new FrameLayout.LayoutParams(-1, -1));

        // Barra de arriba del menú.
        top = Ui.row(this);
        top.setBackgroundColor(Ui.PAPER);
        top.setPadding(Ui.dp(16), Ui.dp(36), Ui.dp(16), Ui.dp(12));
        top.addView(Ui.iconButton(this, "back", v -> finish()));
        TextView title = Ui.line(this, Fs.baseName(file.getName()), 20, Ui.BOLD, Ui.INK);
        title.setPadding(Ui.dp(16), 0, Ui.dp(12), 0);
        top.addView(title, Ui.lp(0, -2, 1));
        pageLabel = Ui.line(this, "", 18, Ui.MED, Ui.INK);
        top.addView(pageLabel);
        LinearLayout topWrap = Ui.col(this);
        topWrap.addView(top, Ui.lp(-1, -2));
        topWrap.addView(Ui.divider(this, Ui.INK, 2));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        root.addView(topWrap, tp);
        topWrap.setVisibility(View.GONE);
        top = topWrap;

        // Panel de abajo.
        LinearLayout bot = Ui.col(this);
        bot.setBackgroundColor(Ui.PAPER);
        bot.addView(Ui.divider(this, Ui.INK, 2));
        LinearLayout in = Ui.col(this);
        in.setPadding(Ui.dp(20), Ui.dp(14), Ui.dp(20), Ui.dp(24));
        bot.addView(in);

        progressLabel = Ui.line(this, "", 16, Ui.REG, Ui.GRAY);
        in.addView(progressLabel);
        in.addView(Ui.space(this, 1, Ui.dp(14)));

        in.addView(Ui.label(this, "Modo para tinta"));
        LinearLayout modes = Ui.row(this);
        modeBtn = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int m = i;
            modeBtn[i] = Ui.button(this, Store.MODE_NAMES[i], false);
            modeBtn[i].setTextSize(16);
            modeBtn[i].setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
            modeBtn[i].setOnClickListener(v -> setMode(m));
            modes.addView(modeBtn[i], Ui.margins(Ui.lp(0, -2, 1), i == 0 ? 0 : 5, 8, i == 2 ? 0 : 5, 14));
        }
        in.addView(modes);

        in.addView(Ui.label(this, "Ajuste"));
        LinearLayout fits = Ui.row(this);
        fitBtn = new TextView[2];
        String[] fn = {"A lo ancho", "Página entera"};
        for (int i = 0; i < 2; i++) {
            final int f = i;
            fitBtn[i] = Ui.button(this, fn[i], false);
            fitBtn[i].setTextSize(16);
            fitBtn[i].setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
            fitBtn[i].setOnClickListener(v -> setFit(f));
            fits.addView(fitBtn[i], Ui.margins(Ui.lp(0, -2, 1), i == 0 ? 0 : 5, 8, 5, 14));
        }
        cropBtn = Ui.button(this, "Recortar márgenes", false);
        cropBtn.setTextSize(16);
        cropBtn.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        cropBtn.setOnClickListener(v -> setCrop(!st.crop));
        fits.addView(cropBtn, Ui.margins(Ui.lp(0, -2, 1), 5, 8, 0, 14));
        in.addView(fits);

        LinearLayout go = Ui.row(this);
        TextView goto_ = Ui.button(this, "Ir a página…", false);
        goto_.setOnClickListener(v -> askPage());
        TextView idx = Ui.button(this, "Índice", false);
        idx.setOnClickListener(v -> showIndex());
        TextView th = Ui.button(this, "Miniaturas", false);
        th.setOnClickListener(v -> showThumbs());
        go.addView(goto_, Ui.margins(Ui.lp(0, -2, 1), 0, 0, 5, 0));
        go.addView(idx, Ui.margins(Ui.lp(0, -2, 1), 5, 0, 5, 0));
        go.addView(th, Ui.margins(Ui.lp(0, -2, 1), 5, 0, 0, 0));
        in.addView(go);
        TextView flash = Ui.button(this, "Refrescar pantalla", false);
        flash.setOnClickListener(v -> { toggleMenu(false); Ui.flash(this); });
        in.addView(flash, Ui.margins(Ui.lp(-1, -2), 0, 10, 0, 0));

        bottom = bot;
        bottom.setVisibility(View.GONE);
        // El panel absorbe los toques para que no pasen a la página.
        bottom.setClickable(true);
        top.setClickable(true);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
        refreshMenu();
    }

    private void hideBars() {
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.hide(WindowInsets.Type.systemBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) hideBars();
    }

    private boolean menuShown() { return bottom.getVisibility() == View.VISIBLE; }

    private void toggleMenu(boolean show) {
        top.setVisibility(show ? View.VISIBLE : View.GONE);
        bottom.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) refreshMenu();
    }

    private void refreshMenu() {
        int n = Math.max(1, count);
        pageLabel.setText(count == 0 ? "" : (want + 1) + " / " + count);
        progressLabel.setText(count == 0 ? "" : "Página " + (want + 1) + " de " + count + " · "
                + Math.round((want + 1) * 100f / n) + " %");
        for (int i = 0; i < 3; i++) Ui.setButtonState(modeBtn[i], st.mode == i);
        for (int i = 0; i < 2; i++) Ui.setButtonState(fitBtn[i], st.fit == i);
        Ui.setButtonState(cropBtn, st.crop);
    }

    // ---------- Documento y render ----------

    private void opened(int n) {
        if (destroyed) return;
        count = n;
        if (n == 0) {
            status.setText("Este archivo no tiene páginas.");
            return;
        }
        if (want >= n) want = n - 1;
        st.count = n;
        st.time = System.currentTimeMillis();
        store.saveDoc(st);
        if (vw > 0) showPage(want, false);
        refreshMenu();
    }

    @Override
    public void onSize(int w, int h) {
        if (w == vw && h == vh) return;
        vw = w;
        vh = h;
        invalidateRenders();
        if (count > 0) showPage(want, false);
    }

    private void invalidateRenders() {
        gen++;
        cache.clear();
        pending.clear();
        shown = -1;
    }

    private void showPage(int i, boolean atBottom) {
        if (count == 0) return;
        i = Math.max(0, Math.min(count - 1, i));
        want = i;
        pendingBottom = atBottom;
        st.page = i;
        st.count = count;
        st.time = System.currentTimeMillis();
        store.saveDoc(st);
        refreshMenu();
        Bitmap b = cache.get(i);
        if (b != null) {
            display(i, b);
        } else {
            request(i);
        }
    }

    private void display(int i, Bitmap b) {
        status.setVisibility(View.GONE);
        if (shown == i) pv.replace(b);
        else pv.show(b, pendingBottom);
        shown = i;
        // Solo quedan en memoria la actual, la anterior y la siguiente.
        cache.keySet().removeIf(k -> Math.abs(k - want) > 1);
        request(want + 1);
        request(want - 1);
    }

    private void request(int i) {
        if (i < 0 || i >= count || cache.containsKey(i) || pending.contains(i) || vw == 0) return;
        pending.add(i);
        final int g = gen;
        rx.execute(() -> {
            Bitmap b = null;
            String err = null;
            if (g == gen && Math.abs(i - want) <= 1 && doc != null) {
                try {
                    b = renderPage(i);
                } catch (OutOfMemoryError e) {
                    err = "Falta memoria para esta página.";
                } catch (Throwable t) {
                    err = "No se pudo mostrar la página " + (i + 1) + ".";
                }
            }
            final Bitmap fb = b;
            final String fe = err;
            ui.post(() -> {
                if (g != gen || destroyed) return;
                pending.remove(i);
                if (fb != null) {
                    if (Math.abs(i - want) <= 1) cache.put(i, fb);
                    if (i == want) display(i, fb);
                } else if (fe != null && i == want) {
                    status.setVisibility(View.VISIBLE);
                    status.setText(fe);
                }
            });
        });
    }

    /** Matriz unidades → píxeles de la página base (con recorte y ajuste). Solo desde rx. */
    private Matrix baseMatrix(int i, int[] outSize) {
        Doc d = doc;
        float[] s = d.size(i);
        RectF c = st.crop ? crop(i) : new RectF(0, 0, 1, 1);
        float cw = s[0] * c.width(), ch = s[1] * c.height();
        float sc = st.fit == Store.FIT_PAGE ? Math.min(vw / cw, vh / ch) : vw / cw;
        if (ch * sc > vh * 4f) sc = vh * 4f / ch;
        Matrix m = new Matrix();
        m.setScale(sc, sc);
        m.postTranslate(-c.left * s[0] * sc, -c.top * s[1] * sc);
        if (outSize != null) {
            outSize[0] = Math.max(1, Math.round(cw * sc));
            outSize[1] = Math.max(1, Math.round(ch * sc));
        }
        return m;
    }

    private RectF crop(int i) {
        RectF r = crops.get(i);
        if (r == null) {
            Bitmap small = doc.thumb(i, 320);
            r = Ink.contentBox(small);
            crops.put(i, r);
        }
        return r;
    }

    private Bitmap renderPage(int i) {
        int[] sz = new int[2];
        Matrix m = baseMatrix(i, sz);
        Bitmap b = doc.render(i, m, sz[0], sz[1]);
        Ink.apply(b, st.mode);
        return b;
    }

    @Override
    public void onDetail(float zoom, float tx, float ty) {
        if (count == 0 || shown != want) return;
        final int seq = ++detailSeq;
        final int g = gen, page = want;
        rx.execute(() -> {
            if (seq != detailSeq || g != gen || doc == null) return;
            try {
                Matrix m = baseMatrix(page, null);
                m.postScale(zoom, zoom);
                m.postTranslate(tx, ty);
                Bitmap b = doc.render(page, m, vw, vh);
                Ink.apply(b, st.mode);
                ui.post(() -> {
                    if (seq == detailSeq && g == gen && page == want) pv.setDetail(b, zoom, tx, ty);
                });
            } catch (Throwable ignored) { }
        });
    }

    // ---------- Navegación ----------

    @Override
    public void onTap(int zone) {
        if (menuShown()) {
            toggleMenu(false);
            return;
        }
        if (zone == 0) toggleMenu(true);
        else if (zone > 0) next();
        else prev();
    }

    private void next() {
        if (count == 0) return;
        if (pv.step(1)) return;
        if (want < count - 1) showPage(want + 1, false);
    }

    private void prev() {
        if (count == 0) return;
        if (pv.step(-1)) return;
        if (want > 0) showPage(want - 1, true);
    }

    private void askPage() {
        if (count == 0) return;
        Ui.prompt(this, "Ir a la página (1 a " + count + ")", "", true, s -> {
            try {
                int p = Integer.parseInt(s);
                toggleMenu(false);
                showPage(p - 1, false);
            } catch (NumberFormatException ignored) { }
        });
    }

    private void setMode(int m) {
        if (st.mode == m) return;
        st.mode = m;
        store.saveDoc(st);
        rerender();
    }

    private void setFit(int f) {
        if (st.fit == f) return;
        st.fit = f;
        store.saveDoc(st);
        rerender();
    }

    private void setCrop(boolean c) {
        st.crop = c;
        store.saveDoc(st);
        rerender();
    }

    private void rerender() {
        refreshMenu();
        int keep = shown;
        invalidateRenders();
        shown = keep; // la vista sigue mostrando la anterior hasta que llegue la nueva
        pendingBottom = false;
        if (count > 0) request(want);
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (overlay == null) next();
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_UP:
                if (overlay == null) prev();
                return true;
            default:
                return super.onKeyDown(code, e);
        }
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP) return true;
        return super.onKeyUp(code, e);
    }

    @Override
    public void onBackPressed() {
        if (overlay != null) { closeOverlay(); return; }
        if (menuShown()) { toggleMenu(false); return; }
        finish();
    }

    @Override
    public void finish() {
        super.finish();
        Ui.noAnim(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (st != null && count > 0) store.saveDoc(st);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        super.onDestroy();
        rx.execute(() -> {
            Doc d = doc;
            doc = null;
            if (d != null) d.close();
        });
        rx.shutdown();
    }

    // ---------- Índice y miniaturas ----------

    private LinearLayout overlayFrame(String title) {
        closeOverlay();
        LinearLayout box = Ui.col(this);
        box.setBackgroundColor(Ui.PAPER);
        box.setClickable(true);
        box.setPadding(Ui.dp(20), Ui.dp(36), Ui.dp(20), Ui.dp(20));
        LinearLayout head = Ui.row(this);
        TextView t = Ui.line(this, title, 28, Ui.BOLD, Ui.INK);
        head.addView(t, Ui.lp(0, -2, 1));
        head.addView(Ui.iconButton(this, "close", v -> closeOverlay()));
        box.addView(head);
        box.addView(Ui.space(this, 1, Ui.dp(10)));
        box.addView(Ui.divider(this, Ui.INK, 2));
        box.addView(Ui.space(this, 1, Ui.dp(6)));
        root.addView(box, new FrameLayout.LayoutParams(-1, -1));
        overlay = box;
        toggleMenu(false);
        return box;
    }

    private void closeOverlay() {
        if (overlay != null) root.removeView(overlay);
        overlay = null;
    }

    private void showIndex() {
        if (count == 0) return;
        if (!Fs.ext(file).equals("pdf")) { showThumbs(); return; }
        if (outline != null) {
            if (outline.isEmpty()) showThumbs();
            else showOutline();
            return;
        }
        LinearLayout box = overlayFrame("Índice");
        TextView wait = Ui.text(this, "Leyendo el índice…", 18, Ui.REG, Ui.GRAY);
        wait.setGravity(Gravity.CENTER);
        box.addView(wait, Ui.lp(-1, 0, 1));
        new Thread(() -> {
            List<PdfOutline.Item> o = PdfOutline.read(file);
            ui.post(() -> {
                outline = o;
                if (destroyed || overlay != box) return;
                if (o.isEmpty()) showThumbs();
                else showOutline();
            });
        }, "indice").start();
    }

    private void showOutline() {
        LinearLayout box = overlayFrame("Índice");
        Pager pager = new Pager(this, 1, 64);
        final List<PdfOutline.Item> items = outline;
        int cur = 0;
        for (int k = 0; k < items.size(); k++) if (items.get(k).page >= 0 && items.get(k).page <= want) cur = k;
        pager.setSource(new Pager.Source() {
            @Override public int count() { return items.size(); }

            @Override
            public View view(int i) {
                PdfOutline.Item it = items.get(i);
                LinearLayout r = Ui.row(ReaderActivity.this);
                r.setPadding(Ui.dp(8 + Math.min(it.level, 4) * 24), 0, Ui.dp(8), 0);
                r.setBackground(Ui.plainPress());
                TextView t = Ui.line(ReaderActivity.this, it.title, it.level == 0 ? 19 : 17,
                        it.level == 0 ? Ui.BOLD : Ui.REG, it.page < 0 ? Ui.SOFT : Ui.INK);
                r.addView(t, Ui.lp(0, -2, 1));
                if (it.page >= 0) {
                    TextView p = Ui.line(ReaderActivity.this, String.valueOf(it.page + 1), 17, Ui.MED, Ui.GRAY);
                    p.setPadding(Ui.dp(12), 0, 0, 0);
                    r.addView(p);
                    r.setOnClickListener(v -> { closeOverlay(); showPage(it.page, false); });
                }
                return r;
            }
        }, false);
        box.addView(pager, Ui.lp(-1, 0, 1));
        final int target = cur;
        pager.post(() -> pager.showIndex(target));
        TextView grid = Ui.button(this, "Ver miniaturas", false);
        grid.setOnClickListener(v -> showThumbs());
        box.addView(grid, Ui.margins(Ui.lp(-1, -2), 0, 10, 0, 0));
    }

    private void showThumbs() {
        if (count == 0) return;
        LinearLayout box = overlayFrame("Páginas");
        Pager pager = new Pager(this, 3, 250);
        final int g = gen;
        pager.setSource(new Pager.Source() {
            @Override public int count() { return count; }

            @Override
            public View view(int i) {
                LinearLayout c = Ui.col(ReaderActivity.this);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
                c.setBackground(Ui.plainPress());
                ImageView iv = new ImageView(ReaderActivity.this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setBackground(Ui.box(Ui.PAPER, i == want ? Ui.INK : Ui.LINE, 4, i == want ? 3 : 1));
                iv.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
                c.addView(iv, Ui.lp(-1, 0, 1));
                TextView n = Ui.line(ReaderActivity.this, String.valueOf(i + 1), 16, i == want ? Ui.BOLD : Ui.REG, Ui.INK);
                n.setGravity(Gravity.CENTER);
                n.setPadding(0, Ui.dp(6), 0, 0);
                c.addView(n, Ui.lp(-1, -2));
                c.setOnClickListener(v -> { closeOverlay(); showPage(i, false); });
                loadThumb(i, iv, g, box);
                return c;
            }
        }, false);
        box.addView(pager, Ui.lp(-1, 0, 1));
        pager.post(() -> pager.showIndex(want));
    }

    private void loadThumb(int i, ImageView iv, int g, View box) {
        iv.setTag(i);
        Bitmap b = thumbs.get(i);
        if (b != null) { iv.setImageBitmap(b); return; }
        rx.execute(() -> {
            if (overlay != box || doc == null || !Integer.valueOf(i).equals(iv.getTag()) || !iv.isAttachedToWindow()) return;
            try {
                Bitmap t = doc.thumb(i, 240);
                Ink.apply(t, st.mode);
                ui.post(() -> {
                    thumbs.put(i, t);
                    if (Integer.valueOf(i).equals(iv.getTag())) iv.setImageBitmap(t);
                });
            } catch (Throwable ignored) { }
        });
    }
}
