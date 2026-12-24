package com.mochi.ebook;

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

        header("Luz");
        item("Calidez automática por horario", () -> s.lightAuto() ? "Activada" : "Desactivada", () -> {
            s.setLightAuto(!s.lightAuto());
            Light.applySchedule(a);
            pager.refresh();
        });
        item("Hora de dormir", () -> hhmm(s.bedMin()), () -> askTime("Hora de dormir (HH:MM)", s.bedMin(), m -> { s.setBedMin(m); Light.applySchedule(a); }));
        item("Hora de despertar", () -> hhmm(s.wakeMin()), () -> askTime("Hora de despertar (HH:MM)", s.wakeMin(), m -> { s.setWakeMin(m); Light.applySchedule(a); }));
        item("Mínimo visible", () -> String.valueOf(s.lightMin()), this::calibrate);
        item("Calibrar mínimo visible", () -> "›", this::calibrate);

        header("Pantalla e-ink");
        item("Prueba de modos de refresco", () -> "›", () -> {
            a.startActivity(new Intent(a, EinkTestActivity.class));
            Ui.noAnim(a);
        });

        header("Navegación");
        item("Barra flotante (accesibilidad)", () -> navEnabled() ? "Activada" : "Desactivada · toca",
                () -> a.openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS, false));
        item("Posición de la barra", () -> new String[]{"Abajo", "Izquierda", "Derecha"}[s.navPos()],
                () -> { s.p.edit().putInt(Store.NAV_POS, (s.navPos() + 1) % 3).apply(); pager.refresh(); });
        item("Tamaño de la barra", () -> new String[]{"Chica", "Mediana", "Grande"}[s.navSize()],
                () -> { s.p.edit().putInt(Store.NAV_SIZE, (s.navSize() + 1) % 3).apply(); pager.refresh(); });
        item("Gestos de borde", () -> s.navGestures() ? "Activados" : "Desactivados",
                () -> { s.p.edit().putBoolean(Store.NAV_GESTURES, !s.navGestures()).apply(); pager.refresh(); });
        item("Botón de captura", () -> s.navShot() ? "Activado" : "Desactivado",
                () -> { s.p.edit().putBoolean(Store.NAV_SHOT, !s.navShot()).apply(); pager.refresh(); });

        header("Inicio");
        item("Formato de hora", () -> s.h24() ? "24 h" : "12 h", () -> { s.setH24(!s.h24()); a.updateClock(); pager.refresh(); });
        item("Carpeta de libros", () -> s.booksDir().isEmpty() ? "Sin elegir" : new File(s.booksDir()).getName(), () -> {
            if (s.booksDir().isEmpty()) {
                Ui.info(a, "Carpeta de libros", "En Archivos, mantén pulsada una carpeta y elige «Usar como carpeta de libros». Archivos se abrirá ahí.");
            } else {
                Ui.menu(a, s.booksDir(), new String[]{"Dejar de usarla"}, k -> { s.setBooksDir(""); pager.refresh(); });
            }
        });

        header("Carpetas raíz");
        ArrayList<File> missing = new ArrayList<>();
        for (Fs.Root r : Fs.allRoots(a, s)) {
            String path = r.dir.getAbsolutePath();
            if (r.fixed) {
                // Las que no existen no se muestran aquí ni en Archivos; se pueden crear abajo.
                if (!r.dir.isDirectory()) {
                    missing.add(r.dir);
                    continue;
                }
                item(r.label, () -> s.rootsOff().contains(path) ? "Oculta" : "Visible",
                        () -> { s.setRootOff(path, !s.rootsOff().contains(path)); pager.refresh(); });
            } else {
                item(r.label, () -> "Agregada", () -> Ui.confirm(a, "Quitar «" + r.label + "»", path, "Quitar",
                        () -> { s.removeExtraRoot(path); onShow(); }));
            }
        }
        if (!missing.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (File f : missing) names.append(names.length() == 0 ? "" : ", ").append(f.getName());
            item("Crear carpetas que faltan", names::toString, () -> {
                int ok = 0;
                for (File f : missing) if (f.mkdirs()) ok++;
                if (ok < missing.size()) Ui.info(a, "No se pudieron crear todas", "Revisa el permiso de archivos.");
                onShow();
            });
        }

        header("Apps");
        item("Apps ocultas", () -> hidden == null ? "…" : String.valueOf(hidden.size()), this::hiddenDialog);

        header("Permisos");
        item("Acceso a archivos", () -> a.hasStorage() ? "Concedido" : "Falta · toca", a::askStorage);
        item("Música en Inicio", () -> a.hasMusicAccess() ? "Concedido" : "Falta · toca",
                () -> a.openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, false));
        item("Modificar ajustes (luz y giro)", () -> Settings.System.canWrite(a) ? "Concedido" : "Falta · toca",
                () -> a.openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, true));
        item("Abrir desde la barra de Bigme", () -> Settings.canDrawOverlays(a) ? "Concedido" : "Falta · toca",
                () -> a.openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true));
        item("Launcher predeterminado", () -> isDefaultHome() ? "Mochi Ebook" : "Otro · toca",
                () -> a.openSettings(Settings.ACTION_HOME_SETTINGS, false));

        header("Sistema");
        item("Ajustes de Android", () -> "›", () -> a.openSettings(Settings.ACTION_SETTINGS, false));
        item("Wi‑Fi", () -> "›", () -> a.openSettings(Settings.ACTION_WIFI_SETTINGS, false));
        item("Pantalla", () -> "›", () -> a.openSettings(Settings.ACTION_DISPLAY_SETTINGS, false));

        header("Acerca de");
        item("Mochi Ebook", this::version, null);
    }

    static String hhmm(int m) { return String.format(Fs.ES, "%02d:%02d", m / 60, m % 60); }

    private void askTime(String title, int cur, java.util.function.IntConsumer done) {
        Ui.prompt(a, title, hhmm(cur), false, t -> {
            String[] p = t.trim().replace('.', ':').replace('h', ':').split(":");
            try {
                int h = Integer.parseInt(p[0].trim()), m = p.length > 1 && !p[1].trim().isEmpty() ? Integer.parseInt(p[1].trim()) : 0;
                if (h < 0 || h > 23 || m < 0 || m > 59) throw new NumberFormatException();
                done.accept(h * 60 + m);
                pager.refresh();
            } catch (Exception e) {
                Ui.info(a, "Hora no válida", "Escríbela como 23:00.");
            }
        });
    }

    private boolean navEnabled() {
        String v = Settings.Secure.getString(a.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return v != null && (v.contains(a.getPackageName() + "/.MochiNav") || v.contains(a.getPackageName() + "/" + MochiNav.class.getName()));
    }

    /** Prueba 1, 2, 3… con solo luz fría hasta que se vea, y guarda ese mínimo. */
    private void calibrate() {
        final Store s = a.store;
        final int b0 = s.lightB(), w0 = s.lightW();
        final int[] level = {1};
        LinearLayout box = Ui.dialogBox(a, "Calibrar mínimo visible");
        android.app.Dialog d = Ui.dialog(a, box, 560);
        d.setCanceledOnTouchOutside(false);
        TextView msg = Ui.text(a, "", 18, Ui.REG, Ui.INK);
        msg.setLineSpacing(0, 1.25f);
        msg.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), 0);
        box.addView(msg);
        Runnable show = () -> {
            msg.setText("Nivel " + level[0] + " de 255. Mira el borde de la pantalla en penumbra: ¿se ve la luz encendida?");
            Light.setRawAsync(a, level[0], 0);
        };
        LinearLayout act = Ui.row(a);
        act.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        act.setPadding(Ui.dp(12), Ui.dp(14), Ui.dp(12), Ui.dp(6));
        TextView cancel = Ui.button(a, "Cancelar", false);
        TextView up = Ui.button(a, "No, subir", false);
        TextView yes = Ui.button(a, "Sí, se ve", true);
        cancel.setOnClickListener(v -> { d.dismiss(); Light.apply(a, b0, w0, "fin de calibración"); });
        up.setOnClickListener(v -> {
            if (level[0] >= 40) return;
            level[0]++;
            show.run();
        });
        yes.setOnClickListener(v -> {
            d.dismiss();
            s.setLightMin(level[0]);
            Light.apply(a, b0, w0, "fin de calibración");
            pager.refresh();
            Ui.info(a, "Listo", "El mínimo visible queda en " + level[0] + ". «Brillo 1 %» nunca bajará de ahí.");
        });
        act.addView(cancel);
        act.addView(Ui.space(a, Ui.dp(10), 1));
        act.addView(up);
        act.addView(Ui.space(a, Ui.dp(10), 1));
        act.addView(yes);
        box.addView(act);
        d.show();
        show.run();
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
                ? "Toca una para mostrarla (" + names.length + " de " + l.size() + "; el resto en Apps → Mostrar ocultas)"
                : "Toca una para mostrarla en el cajón";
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
