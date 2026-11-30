package com.casita.ebook;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Ajustes del launcher, como lista por páginas (filas de alto fijo). */
final class SettingsPage extends LinearLayout {
    private final HomeActivity a;
    private final Pager pager;
    private final ArrayList<Row> rows = new ArrayList<>();
    private volatile List<Apps.App> hidden = null;

    private static final class Row {
        final String title;
        final Supplier<String> value;
        final Runnable click;
        final boolean header;
        Row(String t, Supplier<String> v, Runnable c, boolean h) { title = t; value = v; click = c; header = h; }
    }

    SettingsPage(HomeActivity act) {
        super(act);
        a = act;
        setOrientation(VERTICAL);
        pager = new Pager(act, 1, 66);
        addView(pager, Ui.lp(-1, -1));
    }

    void onShow() {
        build();
        Thumbs.EX.execute(() -> {
            List<Apps.App> h = hiddenApps();
            a.ui.post(() -> { hidden = h; pager.refresh(); });
        });
        pager.setSource(new Pager.Source() {
            @Override public int count() { return rows.size(); }
            @Override public View view(int i) { return rowView(rows.get(i)); }
        }, true);
    }

    private void header(String t) { rows.add(new Row(t, null, null, true)); }

    private void item(String t, Supplier<String> v, Runnable c) { rows.add(new Row(t, v, c, false)); }

    private void build() {
        rows.clear();
        Store s = a.store;

        header("Visor");
        item("Modo por defecto", () -> Store.MODE_NAMES[s.defMode()], () -> { s.setDefMode((s.defMode() + 1) % 3); pager.refresh(); });
        item("Ajuste por defecto", () -> s.defFit() == Store.FIT_WIDTH ? "A lo ancho" : "Página entera",
                () -> { s.setDefFit(1 - s.defFit()); pager.refresh(); });
        item("Recortar márgenes por defecto", () -> s.defCrop() ? "Activado" : "Desactivado",
                () -> { s.setDefCrop(!s.defCrop()); pager.refresh(); });

        header("Inicio");
        item("Formato de hora", () -> s.h24() ? "24 h" : "12 h", () -> { s.setH24(!s.h24()); a.updateClock(); pager.refresh(); });
        item("Carpeta de libros", () -> s.booksDir().isEmpty() ? "Sin elegir" : new File(s.booksDir()).getName(), () -> {
            if (s.booksDir().isEmpty()) {
                Ui.info(a, "Carpeta de libros", "En Archivos, mantené pulsada una carpeta y elegí «Usar como carpeta de libros». Archivos va a abrir ahí.");
            } else {
                Ui.menu(a, s.booksDir(), new String[]{"Dejar de usarla"}, k -> { s.setBooksDir(""); pager.refresh(); });
            }
        });

        header("Carpetas raíz");
        java.util.Set<String> off = s.rootsOff();
        for (Fs.Root r : Fs.allRoots(a, s)) {
            String path = r.dir.getAbsolutePath();
            if (r.fixed) {
                boolean exists = r.dir.isDirectory();
                item(r.label, () -> !exists ? "No existe" : s.rootsOff().contains(path) ? "Oculta" : "Visible",
                        () -> { s.setRootOff(path, !s.rootsOff().contains(path)); pager.refresh(); });
            } else {
                item(r.label, () -> "Agregada", () -> Ui.confirm(a, "Quitar «" + r.label + "»", path, "Quitar",
                        () -> { s.removeExtraRoot(path); onShow(); }));
            }
        }

        header("Apps");
        item("Apps ocultas", () -> hidden == null ? "…" : String.valueOf(hidden.size()), this::hiddenDialog);

        header("Permisos");
        item("Acceso a archivos", () -> a.hasStorage() ? "Concedido" : "Falta · tocá", a::askStorage);
        item("Música en Inicio", () -> a.hasMusicAccess() ? "Concedido" : "Falta · tocá",
                () -> a.openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, false));
        item("Launcher predeterminado", () -> isDefaultHome() ? "Mochi Ebook" : "Otro · tocá",
                () -> a.openSettings(Settings.ACTION_HOME_SETTINGS, false));

        header("Sistema");
        item("Ajustes de Android", () -> "›", () -> a.openSettings(Settings.ACTION_SETTINGS, false));
        item("Wi‑Fi", () -> "›", () -> a.openSettings(Settings.ACTION_WIFI_SETTINGS, false));
        item("Pantalla", () -> "›", () -> a.openSettings(Settings.ACTION_DISPLAY_SETTINGS, false));

        header("Acerca de");
        item("Mochi Ebook", this::version, null);
    }

    private String version() {
        try {
            PackageInfo pi = a.getPackageManager().getPackageInfo(a.getPackageName(), 0);
            return "Versión " + pi.versionName + " (build " + pi.getLongVersionCode() + ")";
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private boolean isDefaultHome() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        android.content.pm.ResolveInfo r = a.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && a.getPackageName().equals(r.activityInfo.packageName);
    }

    private List<Apps.App> hiddenApps() {
        ArrayList<Apps.App> l = new ArrayList<>();
        for (Apps.App x : Apps.load(a)) if (a.store.isHidden(x.pkg)) l.add(x);
        return l;
    }

    private void hiddenDialog() {
        List<Apps.App> l = hidden;
        if (l == null) return;
        if (l.isEmpty()) {
            Ui.info(a, "Apps ocultas", "No hay apps ocultas.");
            return;
        }
        String[] names = new String[Math.min(l.size(), 12)];
        for (int i = 0; i < names.length; i++) names[i] = l.get(i).label;
        String title = l.size() > names.length
                ? "Tocá una para mostrarla (" + names.length + " de " + l.size() + "; el resto en Apps → Mostrar ocultas)"
                : "Tocá una para mostrarla en el cajón";
        Ui.menu(a, title, names, k -> {
            a.store.setHidden(l.get(k).pkg, false);
            onShow();
        });
    }

    private View rowView(Row r) {
        if (r.header) {
            LinearLayout h = Ui.col(a);
            h.setGravity(Gravity.BOTTOM);
            h.setPadding(Ui.dp(4), 0, 0, Ui.dp(8));
            TextView t = Ui.label(a, r.title);
            t.setTextColor(Ui.INK);
            h.addView(t);
            h.addView(Ui.divider(a, Ui.INK, 2), Ui.margins(Ui.lp(-1, Ui.dp(2)), 0, 8, 0, 0));
            return h;
        }
        LinearLayout outer = Ui.col(a);
        LinearLayout row = Ui.row(a);
        row.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
        row.addView(Ui.line(a, r.title, 18, Ui.REG, Ui.INK), Ui.lp(0, -2, 1));
        String v = r.value == null ? "" : r.value.get();
        TextView val = Ui.line(a, v, 17, Ui.MED, v.startsWith("Falta") || v.startsWith("Otro") ? Ui.ACCENT : Ui.GRAY);
        val.setMaxWidth(Ui.dp(330));
        row.addView(val);
        outer.addView(row, Ui.lp(-1, 0, 1));
        outer.addView(Ui.divider(a, Ui.LINE, 1));
        if (r.click != null) {
            outer.setBackground(Ui.plainPress());
            outer.setOnClickListener(x -> r.click.run());
        }
        return outer;
    }
}
