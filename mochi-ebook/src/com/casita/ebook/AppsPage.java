package com.casita.ebook;

import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Cajón de apps: cuadrícula de 4 columnas por páginas, búsqueda arriba y «Mostrar ocultas». */
final class AppsPage extends LinearLayout {
    private final HomeActivity a;
    private final EditText search;
    private final TextView showHidden;
    private final Pager pager;
    private List<Apps.App> all = new ArrayList<>();
    private final ArrayList<Apps.App> visible = new ArrayList<>();
    private boolean includeHidden;

    AppsPage(HomeActivity act) {
        super(act);
        a = act;
        setOrientation(VERTICAL);
        LinearLayout top = Ui.row(act);
        search = Ui.field(act, "Buscar apps");
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { filter(false); }
        });
        search.setOnEditorActionListener((v, id, e) -> { Ui.hideKeyboard(search); return true; });
        top.addView(search, Ui.lp(0, -2, 1));
        showHidden = Ui.button(act, "Mostrar ocultas", false);
        showHidden.setTextSize(15);
        showHidden.setOnClickListener(v -> {
            includeHidden = !includeHidden;
            Ui.setButtonState(showHidden, includeHidden);
            filter(true);
        });
        top.addView(showHidden, Ui.margins(Ui.lp(-2, -2), 10, 0, 0, 0));
        addView(top, Ui.lp(-1, -2));

        pager = new Pager(act, 4, 132);
        pager.setEmptyText("Cargando apps…");
        addView(pager, Ui.margins(Ui.lp(-1, 0, 1), 0, 12, 0, 0));
    }

    /** Se recarga cada vez (en segundo plano) por si se instaló o quitó una app. */
    void onShow() { reload(); }

    void reload() {
        Thumbs.EX.execute(() -> {
            List<Apps.App> l = Apps.load(a);
            a.ui.post(() -> {
                all = l;
                pager.setEmptyText("No hay apps que coincidan.");
                filter(true);
            });
        });
    }

    private void filter(boolean keepPage) {
        String q = Fs.fold(search.getText().toString().trim());
        visible.clear();
        for (Apps.App x : all) {
            if (!includeHidden && a.store.isHidden(x.pkg)) continue;
            if (!q.isEmpty() && !x.folded.contains(q) && !x.pkg.contains(q)) continue;
            visible.add(x);
        }
        pager.setSource(new Pager.Source() {
            @Override public int count() { return visible.size(); }
            @Override public View view(int i) { return cell(visible.get(i)); }
        }, keepPage);
    }

    private View cell(Apps.App x) {
        LinearLayout c = Ui.col(a);
        c.setGravity(Gravity.CENTER);
        c.setBackground(Ui.roundPress(12));
        c.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(6));
        ImageView ic = new ImageView(a);
        ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        c.addView(ic, Ui.lp(Ui.dp(64), Ui.dp(64)));
        boolean hidden = a.store.isHidden(x.pkg);
        TextView l = Ui.text(a, x.label, 15, Ui.MED, hidden ? Ui.SOFT : Ui.INK);
        l.setGravity(Gravity.CENTER);
        l.setMaxLines(2);
        l.setEllipsize(TextUtils.TruncateAt.END);
        l.setPadding(0, Ui.dp(8), 0, 0);
        c.addView(l, Ui.lp(-1, -2));
        if (hidden) ic.setAlpha(0.45f);
        Drawable d = Apps.cachedIcon(x.cn());
        if (d != null) ic.setImageDrawable(d);
        else {
            ic.setTag(x.key());
            Thumbs.EX.execute(() -> {
                Drawable dd = Apps.icon(a, x.cn());
                a.ui.post(() -> { if (x.key().equals(ic.getTag()) && dd != null) ic.setImageDrawable(dd); });
            });
        }
        c.setOnClickListener(v -> a.launchApp(x.cn()));
        c.setOnLongClickListener(v -> { menu(x); return true; });
        return c;
    }

    private void menu(Apps.App x) {
        boolean fav = a.store.isFav(x.key());
        boolean hidden = a.store.isHidden(x.pkg);
        String[] items = {fav ? "Quitar de inicio" : "Añadir a inicio", "Info de la app",
                hidden ? "Mostrar en el cajón" : "Ocultar del cajón"};
        Ui.menu(a, x.label, items, k -> {
            if (k == 0) {
                if (fav) a.store.removeFav(x.key());
                else a.addFav(x.key());
            } else if (k == 1) {
                a.appInfo(x.pkg);
            } else {
                a.store.setHidden(x.pkg, !hidden);
                filter(true);
            }
        });
    }
}
