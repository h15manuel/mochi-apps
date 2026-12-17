package com.mochi.ebook;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Explorador integrado: raíces, migas de pan, búsqueda en segundo plano, orden y menú por archivo. */
final class FilesPage extends LinearLayout {
    private static final String[] SORT_NAMES = {"A–Z", "Fecha", "Tamaño"};
    private static final int SEARCH_MAX = 300;

    private final HomeActivity a;
    private final EditText search;
    private final ImageView clearSearch;
    private final LinearLayout crumbs;
    private final TextView sortBtn;
    private final ImageView hiddenBtn;
    private final LinearLayout permRow;
    private final Pager pager;
    private final ExecutorService finder = Executors.newSingleThreadExecutor(r -> new Thread(r, "buscar"));

    private File cwd; // null = lista de raíces
    private boolean started;
    private boolean searching;
    private String query = "";
    private volatile int searchGen;
    private boolean searchCapped;
    private final ArrayList<File> items = new ArrayList<>();
    private List<Fs.Root> roots = new ArrayList<>();

    FilesPage(HomeActivity act) {
        super(act);
        a = act;
        setOrientation(VERTICAL);
        pager = new Pager(act, 1, 78);

        LinearLayout top = Ui.row(act);
        search = Ui.field(act, "Buscar en todo el almacenamiento");
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, id, e) -> {
            runSearch(search.getText().toString().trim());
            return true;
        });
        top.addView(search, Ui.lp(0, -2, 1));
        clearSearch = Ui.iconButton(act, "close", v -> cancelSearch());
        top.addView(clearSearch, Ui.margins(Ui.lp(Ui.dp(56), Ui.dp(56)), 10, 0, 0, 0));
        clearSearch.setVisibility(GONE);
        ImageView go = Ui.iconButton(act, "search", v -> runSearch(search.getText().toString().trim()));
        top.addView(go, Ui.margins(Ui.lp(Ui.dp(56), Ui.dp(56)), 10, 0, 0, 0));
        addView(top, Ui.lp(-1, -2));

        LinearLayout bar = Ui.row(act);
        crumbs = Ui.row(act);
        bar.addView(crumbs, Ui.lp(0, Ui.dp(56), 1));
        bar.addView(Ui.iconButton(act, "up", v -> up()), Ui.margins(Ui.lp(Ui.dp(56), Ui.dp(56)), 8, 0, 0, 0));
        sortBtn = Ui.button(act, SORT_NAMES[a.store.sort()], false);
        sortBtn.setTextSize(15);
        sortBtn.setOnClickListener(v -> {
            a.store.setSort((a.store.sort() + 1) % SORT_NAMES.length);
            sortBtn.setText(SORT_NAMES[a.store.sort()]);
            if (searching) sortItems(); else list(true);
            pager.refresh();
        });
        bar.addView(sortBtn, Ui.margins(Ui.lp(-2, -2), 8, 0, 0, 0));
        hiddenBtn = Ui.iconButton(act, "eye", v -> {
            a.store.setShowHiddenFiles(!a.store.showHiddenFiles());
            paintHiddenBtn();
            if (!searching) list(true);
        });
        bar.addView(hiddenBtn, Ui.margins(Ui.lp(Ui.dp(56), Ui.dp(56)), 8, 0, 0, 0));
        paintHiddenBtn();
        addView(bar, Ui.margins(Ui.lp(-1, -2), 0, 10, 0, 0));

        permRow = Ui.row(act);
        permRow.setBackground(Ui.press(Ui.box(Ui.PAPER, Ui.ACCENT, 12, 2), Ui.box(Ui.PRESS, Ui.ACCENT, 12, 2)));
        permRow.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        permRow.addView(Ui.text(act, "Falta el permiso de archivos. Toca aquí para darlo.", 16, Ui.MED, Ui.ACCENT));
        permRow.setOnClickListener(v -> a.askStorage());
        addView(permRow, Ui.margins(Ui.lp(-1, -2), 0, 10, 0, 0));

        addView(Ui.divider(act, Ui.INK, 2), Ui.margins(Ui.lp(-1, Ui.dp(2)), 0, 10, 0, 0));
        addView(pager, Ui.lp(-1, 0, 1));
        pager.setSource(sourceProxy(), false);
    }

    private void paintHiddenBtn() {
        boolean on = a.store.showHiddenFiles();
        hiddenBtn.setBackground(on ? Ui.press(Ui.box(Ui.INK, Ui.INK, 28, 2), Ui.box(Ui.GRAY, Ui.INK, 28, 2))
                : Ui.press(Ui.box(Ui.PAPER, Ui.INK, 28, 2), Ui.box(Ui.PRESS, Ui.INK, 28, 2)));
        ((Icon) hiddenBtn.getDrawable()).setColor(on ? Ui.PAPER : Ui.INK);
    }

    // ---------- Navegación ----------

    void onShow() {
        permRow.setVisibility(a.hasStorage() ? GONE : VISIBLE);
        if (!started) {
            started = true;
            String b = a.store.booksDir();
            if (!b.isEmpty() && new File(b).isDirectory()) cwd = new File(b);
        }
        if (!searching) list(true);
    }

    void go(File dir) {
        cancelSearchQuiet();
        cwd = dir;
        list(false);
    }

    private void up() {
        if (searching) { cancelSearch(); return; }
        if (cwd == null) return;
        Fs.Volume v = Fs.volumeOf(a, cwd);
        File p = cwd.getParentFile();
        if (v == null || cwd.equals(v.dir) || p == null) cwd = null;
        else cwd = p;
        list(false);
    }

    /** Atrás: cierra la búsqueda o sube una carpeta. false = ya está en las raíces. */
    boolean back() {
        if (searching) { cancelSearch(); return true; }
        if (cwd == null) return false;
        up();
        return true;
    }

    private void list(boolean keepPage) {
        items.clear();
        if (cwd == null) {
            roots = Fs.roots(a, a.store);
            pager.setEmptyText(a.hasStorage() ? "No hay carpetas." : "Sin permiso de archivos.");
        } else {
            File[] l = cwd.listFiles();
            if (l == null) {
                pager.setEmptyText(a.hasStorage() ? "No se puede leer esta carpeta." : "Sin permiso de archivos.");
            } else {
                boolean dot = a.store.showHiddenFiles();
                for (File f : l) if (dot || !f.getName().startsWith(".")) items.add(f);
                pager.setEmptyText("Carpeta vacía.");
            }
            sortItems();
        }
        renderCrumbs();
        pager.setSource(sourceProxy(), keepPage);
    }

    private Pager.Source sourceProxy() {
        return new Pager.Source() {
            @Override public int count() { return cwd == null && !searching ? roots.size() : items.size(); }

            @Override
            public View view(int i) {
                if (cwd == null && !searching) return rootRow(roots.get(i));
                return fileRow(items.get(i));
            }
        };
    }

    private void sortItems() {
        final int mode = a.store.sort();
        Comparator<File> byName = (x, y) -> CbzDoc.natural(x.getName().toLowerCase(Fs.ES), y.getName().toLowerCase(Fs.ES));
        // Se leen fecha y tamaño una sola vez por archivo.
        final java.util.HashMap<File, long[]> meta = new java.util.HashMap<>();
        for (File f : items) meta.put(f, new long[]{f.isDirectory() ? 1 : 0, f.lastModified(), f.length()});
        Collections.sort(items, (x, y) -> {
            long[] mx = meta.get(x), my = meta.get(y);
            if (mx[0] != my[0]) return mx[0] == 1 ? -1 : 1;
            if (mode == 1 && mx[1] != my[1]) return Long.compare(my[1], mx[1]);
            if (mode == 2 && mx[0] == 0 && mx[2] != my[2]) return Long.compare(my[2], mx[2]);
            return byName.compare(x, y);
        });
    }

    private void renderCrumbs() {
        crumbs.removeAllViews();
        if (searching) {
            String t = "«" + query + "»";
            TextView tv = Ui.line(a, t, 18, Ui.BOLD, Ui.INK);
            crumbs.addView(tv, Ui.lp(0, -2, 1));
            return;
        }
        if (cwd == null) {
            crumbs.addView(Ui.line(a, "Carpetas", 19, Ui.BOLD, Ui.INK), Ui.lp(0, -2, 1));
            return;
        }
        ArrayList<String> names = new ArrayList<>();
        ArrayList<File> dirs = new ArrayList<>();
        Fs.Volume v = Fs.volumeOf(a, cwd);
        File f = cwd;
        File stop = v == null ? null : v.dir;
        while (f != null && !f.equals(stop)) {
            names.add(0, f.getName());
            dirs.add(0, f);
            f = f.getParentFile();
        }
        names.add(0, v == null ? "/" : v.label);
        dirs.add(0, v == null ? new File("/") : v.dir);
        int start = Math.max(0, names.size() - 3);
        if (start > 0) addCrumb("…", dirs.get(start - 1), false);
        for (int i = start; i < names.size(); i++) {
            if (crumbs.getChildCount() > 0) {
                TextView sep = Ui.text(a, " › ", 18, Ui.REG, Ui.SOFT);
                crumbs.addView(sep);
            }
            addCrumb(names.get(i), dirs.get(i), i == names.size() - 1);
        }
    }

    private void addCrumb(String name, File dir, boolean last) {
        TextView t = Ui.line(a, name, 18, last ? Ui.BOLD : Ui.MED, last ? Ui.INK : Ui.GRAY);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(Ui.dp(56));
        t.setPadding(Ui.dp(4), 0, Ui.dp(4), 0);
        if (!last) {
            t.setBackground(Ui.roundPress(8));
            t.setOnClickListener(v -> go(dir));
        }
        LinearLayout.LayoutParams p = Ui.lp(-2, -2);
        if (last) p = Ui.lp(0, -2, 1);
        t.setMaxWidth(Ui.dp(last ? 400 : 150));
        crumbs.addView(t, p);
    }

    // ---------- Filas ----------

    private LinearLayout rowShell(View icon, String title, String meta, boolean chevron) {
        LinearLayout outer = Ui.col(a);
        LinearLayout r = Ui.row(a);
        r.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
        FrameLayout ib = new FrameLayout(a);
        ib.addView(icon, new FrameLayout.LayoutParams(-1, -1));
        r.addView(ib, Ui.lp(Ui.dp(48), Ui.dp(62)));
        LinearLayout tx = Ui.col(a);
        tx.setPadding(Ui.dp(16), 0, Ui.dp(8), 0);
        TextView t = Ui.text(a, title, 18, Ui.BOLD, Ui.INK);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        tx.addView(t);
        if (meta != null && !meta.isEmpty()) {
            TextView m = Ui.line(a, meta, 14, Ui.REG, Ui.GRAY);
            m.setEllipsize(TextUtils.TruncateAt.START);
            tx.addView(m, Ui.margins(Ui.lp(-1, -2), 0, 4, 0, 0));
        }
        r.addView(tx, Ui.lp(0, -2, 1));
        if (chevron) r.addView(Ui.icon(a, "chevron", 22));
        outer.addView(r, Ui.lp(-1, 0, 1));
        outer.addView(Ui.divider(a, Ui.LINE, 1));
        outer.setBackground(Ui.plainPress());
        return outer;
    }

    private View iconFor(File f) {
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageDrawable(new Icon(Fs.iconFor(f)));
        iv.setPadding(Ui.dp(4), Ui.dp(8), Ui.dp(4), Ui.dp(8));
        if (f.isFile() && Thumbs.supports(f)) {
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(Ui.box(Ui.PAPER, Ui.INK, 3, 1.5f));
            iv.setPadding(Ui.dp(1), Ui.dp(1), Ui.dp(1), Ui.dp(1));
            Thumbs.load(a, f, iv, () -> {
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setBackground(null);
                iv.setPadding(Ui.dp(4), Ui.dp(8), Ui.dp(4), Ui.dp(8));
            });
        }
        return iv;
    }

    private View rootRow(Fs.Root r) {
        ImageView iv = new ImageView(a);
        boolean vol = false;
        for (Fs.Volume v : Fs.volumes(a)) if (v.dir.equals(r.dir)) vol = true;
        iv.setImageDrawable(new Icon(vol ? "sd" : "folder"));
        iv.setPadding(Ui.dp(4), Ui.dp(8), Ui.dp(4), Ui.dp(8));
        String meta = r.dir.getAbsolutePath();
        if (vol) {
            long[] s = Fs.stat(r.dir);
            if (s[0] > 0) meta = Fs.size(s[1]) + " libres de " + Fs.size(s[0]);
        }
        LinearLayout row = rowShell(iv, r.label, meta, true);
        row.setOnClickListener(v -> go(r.dir));
        return row;
    }

    private View fileRow(File f) {
        boolean dir = f.isDirectory();
        String meta;
        if (searching) {
            File p = f.getParentFile();
            meta = p == null ? "" : prettyPath(p);
        } else if (dir) {
            meta = "Carpeta · " + Fs.date(f.lastModified());
        } else {
            meta = Fs.size(f.length()) + " · " + Fs.date(f.lastModified());
            if (Fs.readable(f) && a.store.hasDoc(f.getAbsolutePath())) {
                Store.Doc d = a.store.doc(f.getAbsolutePath());
                if (d.count > 0) meta += " · p. " + (d.page + 1) + " de " + d.count;
            }
        }
        LinearLayout row = rowShell(iconFor(f), f.getName(), meta, dir);
        row.setOnClickListener(v -> {
            if (f.isDirectory()) go(f);
            else a.openFile(f);
        });
        row.setOnLongClickListener(v -> { menu(f); return true; });
        return row;
    }

    private String prettyPath(File dir) {
        Fs.Volume v = Fs.volumeOf(a, dir);
        if (v == null) return dir.getAbsolutePath();
        String rest = dir.getAbsolutePath().substring(v.dir.getAbsolutePath().length());
        return v.label + rest.replace("/", " › ");
    }

    // ---------- Menú de archivo ----------

    private void menu(File f) {
        boolean dir = f.isDirectory();
        ArrayList<String> opts = new ArrayList<>();
        ArrayList<Runnable> acts = new ArrayList<>();
        if (dir) {
            opts.add("Abrir"); acts.add(() -> go(f));
        } else {
            opts.add("Abrir con…"); acts.add(() -> a.openWith(f));
        }
        opts.add("Renombrar"); acts.add(() -> rename(f));
        opts.add("Borrar"); acts.add(() -> delete(f));
        opts.add("Info"); acts.add(() -> info(f));
        String key = Fs.key(f);
        if (a.store.isFav(key)) { opts.add("Quitar de inicio"); acts.add(() -> a.store.removeFav(key)); }
        else { opts.add("Añadir a inicio"); acts.add(() -> a.addFav(key)); }
        if (dir) {
            opts.add("Usar como carpeta de libros");
            acts.add(() -> {
                a.store.setBooksDir(f.getAbsolutePath());
                Ui.info(a, "Carpeta de libros", "Archivos se abrirá en «" + f.getName() + "».");
            });
            opts.add("Añadir a las carpetas raíz");
            acts.add(() -> a.store.addExtraRoot(f.getAbsolutePath()));
        }
        Ui.menu(a, f.getName(), opts.toArray(new String[0]), k -> acts.get(k).run());
    }

    private void rename(File f) {
        Ui.prompt(a, "Renombrar", f.getName(), false, name -> {
            if (name.contains("/")) { Ui.info(a, "Nombre no válido", "El nombre no puede tener «/»."); return; }
            File to = new File(f.getParentFile(), name);
            if (to.exists()) { Ui.info(a, "Ya existe", "Ya hay algo llamado «" + name + "» en esta carpeta."); return; }
            String old = f.getAbsolutePath();
            if (!f.renameTo(to)) { Ui.info(a, "No se pudo renombrar", "Android no dejó cambiar el nombre."); return; }
            if (a.store.hasDoc(old)) {
                Store.Doc d = a.store.doc(old);
                d.path = to.getAbsolutePath();
                a.store.saveDoc(d);
                a.store.forgetDoc(old);
            }
            if (a.store.isFav(Fs.key(f))) {
                a.store.removeFav(Fs.key(f));
                a.store.addFav(Fs.key(to));
            }
            refreshAfterChange();
        });
    }

    private void delete(File f) {
        boolean dir = f.isDirectory();
        Ui.confirm(a, "¿Borrar «" + f.getName() + "»?",
                dir ? "Se borra la carpeta con todo lo que tiene adentro. No se puede deshacer."
                        : "Se borra para siempre. No se puede deshacer.", "Borrar", () -> {
                    String path = f.getAbsolutePath();
                    finder.execute(() -> {
                        boolean ok = Fs.deleteTree(f);
                        a.ui.post(() -> {
                            if (!ok) Ui.info(a, "No se pudo borrar todo", "Android no dejó borrar algunos archivos.");
                            a.store.forgetDoc(path);
                            a.store.removeFav(Fs.key(f));
                            refreshAfterChange();
                        });
                    });
                });
    }

    private void refreshAfterChange() {
        if (searching) {
            items.removeIf(x -> !x.exists());
            pager.refresh();
        } else list(true);
    }

    private void info(File f) {
        StringBuilder s = new StringBuilder();
        File p = f.getParentFile();
        s.append("Carpeta: ").append(p == null ? "/" : prettyPath(p)).append('\n');
        if (f.isDirectory()) {
            String[] k = f.list();
            int n = k == null ? 0 : k.length;
            s.append("Contiene: ").append(n == 0 ? "nada" : n == 1 ? "1 elemento" : n + " elementos").append('\n');
        } else {
            s.append("Tamaño: ").append(Fs.size(f.length())).append('\n');
            s.append("Tipo: ").append(Fs.ext(f).isEmpty() ? "sin extensión" : Fs.ext(f).toUpperCase()).append('\n');
        }
        s.append("Modificado: ").append(Fs.dateTime(f.lastModified()));
        if (Fs.readable(f) && a.store.hasDoc(f.getAbsolutePath())) {
            Store.Doc d = a.store.doc(f.getAbsolutePath());
            if (d.count > 0) s.append("\nLeído hasta la página ").append(d.page + 1).append(" de ").append(d.count);
            s.append("\nModo: ").append(Store.MODE_NAMES[Math.max(0, Math.min(2, d.mode))]);
        }
        s.append("\n\n").append(f.getAbsolutePath());
        Ui.info(a, f.getName(), s.toString());
    }

    // ---------- Búsqueda ----------

    private void runSearch(String q) {
        Ui.hideKeyboard(search);
        if (q.isEmpty()) { cancelSearch(); return; }
        searching = true;
        query = q;
        clearSearch.setVisibility(VISIBLE);
        items.clear();
        renderCrumbs();
        pager.setEmptyText("Buscando «" + q + "»…");
        pager.setSource(sourceProxy(), false);
        final int g = ++searchGen;
        final String needle = Fs.fold(q);
        final boolean dot = a.store.showHiddenFiles();
        final List<Fs.Volume> vols = Fs.volumes(a);
        finder.execute(() -> {
            ArrayList<File> found = new ArrayList<>();
            ArrayDeque<File> queue = new ArrayDeque<>();
            for (Fs.Volume v : vols) queue.add(v.dir);
            int dirs = 0;
            long until = System.currentTimeMillis() + 20000;
            boolean capped = false;
            while (!queue.isEmpty()) {
                if (g != searchGen) return;
                if (found.size() >= SEARCH_MAX || dirs > 40000 || System.currentTimeMillis() > until) { capped = true; break; }
                File d = queue.poll();
                dirs++;
                File[] l = d.listFiles();
                if (l == null) continue;
                for (File f : l) {
                    String n = f.getName();
                    if (!dot && n.startsWith(".")) continue;
                    boolean isDir = f.isDirectory();
                    if (isDir) {
                        // Android/data y obb no se pueden leer en Android 11; se saltan.
                        if (n.equals("Android") && d.getParentFile() != null && vols.stream().anyMatch(v -> v.dir.equals(d))) continue;
                        queue.add(f);
                    }
                    if (Fs.fold(n).contains(needle)) {
                        found.add(f);
                        if (found.size() >= SEARCH_MAX) break;
                    }
                }
            }
            final boolean cap = capped;
            a.ui.post(() -> {
                if (g != searchGen || !searching) return;
                items.clear();
                items.addAll(found);
                searchCapped = cap;
                sortItems();
                pager.setEmptyText("No se encontró nada con «" + query + "».");
                renderCrumbs();
                if (searchCapped) {
                    TextView more = Ui.line(a, "  · primeros " + found.size(), 15, Ui.REG, Ui.GRAY);
                    crumbs.addView(more);
                } else {
                    crumbs.addView(Ui.line(a, found.size() == 1 ? "  · 1 resultado" : "  · " + found.size() + " resultados", 15, Ui.REG, Ui.GRAY));
                }
                pager.setSource(sourceProxy(), false);
            });
        });
    }

    private void cancelSearchQuiet() {
        searchGen++;
        searching = false;
        query = "";
        search.setText("");
        clearSearch.setVisibility(GONE);
    }

    void cancelSearch() {
        if (!searching) return;
        cancelSearchQuiet();
        Ui.hideKeyboard(search);
        list(false);
    }
}
