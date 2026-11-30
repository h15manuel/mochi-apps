package com.casita.ebook;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Lista o cuadrícula por páginas enteras, sin scroll: botones ‹ › abajo y deslizar en cualquier
 * dirección cambia de página. Cuántos elementos caben se calcula con el alto real disponible.
 */
final class Pager extends LinearLayout {
    interface Source {
        int count();
        View view(int index);
    }

    private final FrameLayout body;
    private final LinearLayout grid;
    private final TextView empty;
    private final TextView label;
    private final ImageView prev, next;
    private final int cols;
    private final int itemH;
    private final float swipe;
    private final int slop;
    private Source src;
    private int page;
    private int perPage = 0;
    private int rows = 0;
    private String emptyText = "";
    private float downX, downY;
    private boolean swiping;
    /** Se llama al cambiar de página (por ejemplo, para cargar iconos solo de lo visible). */
    Runnable onPage;

    Pager(Context c, int cols, int itemHdp) {
        super(c);
        setOrientation(VERTICAL);
        this.cols = cols;
        this.itemH = Ui.dp(itemHdp);
        this.swipe = Ui.dp(56);
        this.slop = ViewConfiguration.get(c).getScaledTouchSlop() * 2;
        body = new FrameLayout(c);
        grid = new LinearLayout(c);
        grid.setOrientation(VERTICAL);
        body.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        empty = Ui.text(c, "", 18, Ui.REG, Ui.GRAY);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(24), 0, Ui.dp(24), 0);
        body.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        addView(body, Ui.lp(-1, 0, 1));

        LinearLayout foot = Ui.row(c);
        foot.setPadding(0, Ui.dp(8), 0, 0);
        prev = Ui.iconButton(c, "left", v -> go(page - 1));
        next = Ui.iconButton(c, "right", v -> go(page + 1));
        label = Ui.text(c, "", 17, Ui.MED, Ui.INK);
        label.setGravity(Gravity.CENTER);
        foot.addView(prev);
        foot.addView(label, Ui.lp(0, -2, 1));
        foot.addView(next);
        addView(foot, Ui.lp(-1, -2));

        body.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int h = b - t;
            int nr = Math.max(1, h / itemH);
            if (nr != rows) {
                rows = nr;
                perPage = rows * this.cols;
                post(this::render);
            }
        });
    }

    void setEmptyText(String s) {
        emptyText = s;
        if (src == null || src.count() == 0) empty.setText(s);
    }

    void setSource(Source s, boolean keepPage) {
        src = s;
        if (!keepPage) page = 0;
        render();
    }

    void refresh() { render(); }

    int page() { return page; }

    int perPage() { return perPage; }

    /** Primer índice visible. */
    int first() { return page * Math.max(1, perPage); }

    void showIndex(int i) {
        if (perPage > 0) page = i / perPage;
        render();
    }

    int pages() {
        int n = src == null ? 0 : src.count();
        return perPage <= 0 ? 1 : Math.max(1, (n + perPage - 1) / perPage);
    }

    void go(int p) {
        int max = pages() - 1;
        p = Math.max(0, Math.min(max, p));
        if (p == page) return;
        page = p;
        render();
        if (onPage != null) onPage.run();
    }

    private void render() {
        grid.removeAllViews();
        int n = src == null ? 0 : src.count();
        empty.setText(n == 0 ? emptyText : "");
        empty.setVisibility(n == 0 ? VISIBLE : GONE);
        if (perPage <= 0) { label.setText(""); return; }
        int pages = pages();
        if (page >= pages) page = pages - 1;
        if (page < 0) page = 0;
        int start = page * perPage;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            for (int k = 0; k < cols; k++) {
                int i = start + r * cols + k;
                View v = i < n ? src.view(i) : new View(getContext());
                row.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
            grid.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        label.setText(n == 0 ? "" : (page + 1) + " / " + pages);
        prev.setAlpha(page > 0 ? 1f : 0.25f);
        next.setAlpha(page < pages - 1 ? 1f : 0.25f);
    }

    // ---------- Deslizar = página entera ----------

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                swiping = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dx) > slop || Math.abs(dy) > slop) {
                    swiping = true;
                    return true;
                }
                break;
            default: break;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                swiping = false;
                return true;
            case MotionEvent.ACTION_UP:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dx) >= Math.abs(dy)) {
                    if (dx <= -swipe) go(page + 1);
                    else if (dx >= swipe) go(page - 1);
                } else {
                    if (dy <= -swipe) go(page + 1);
                    else if (dy >= swipe) go(page - 1);
                }
                swiping = false;
                return true;
            default:
                return true;
        }
    }
}
