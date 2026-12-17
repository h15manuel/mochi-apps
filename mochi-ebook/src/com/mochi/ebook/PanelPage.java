package com.mochi.ebook;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Panel rápido (reemplaza al panel desplegable de Bigme): luz frontal, pantalla e-ink,
 * volumen, rotación y accesos. Tres secciones que se cambian sin animación.
 */
final class PanelPage extends LinearLayout {
    private static final String[] SECTIONS = {"Luz", "Pantalla", "Sistema"};
    private static final String[] ROT = {"Vertical", "Horizontal", "Automática"};

    private final HomeActivity a;
    private final Store store;
    private final FrameLayout body;
    private final TextView[] secBtn = new TextView[3];
    private final View[] secs = new View[3];
    private int sec = 0;

    // Luz
    private Slider bright, warm;
    private TextView brightVal, warmVal, lightNotice, autoBtn;
    private LinearLayout profGrid;
    // Pantalla
    private TextView dispNotice, modeNow, contrastVal, einkBtn;
    private final TextView[] readerBtn = new TextView[2];
    private final TextView[] modeBtn = new TextView[6];
    private Integer curMode, curContrast;
    private ComponentName einkCenter;
    // Sistema
    private Slider vol;
    private TextView volVal, rotNotice;
    private final TextView[] rotBtn = new TextView[3];

    PanelPage(HomeActivity act) {
        super(act);
        a = act;
        store = act.store;
        setOrientation(VERTICAL);
        LinearLayout seg = Ui.row(act);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            secBtn[i] = Ui.button(act, SECTIONS[i], false);
            secBtn[i].setOnClickListener(v -> showSection(k));
            seg.addView(secBtn[i], Ui.margins(Ui.lp(0, -2, 1), i == 0 ? 0 : 4, 0, i == 2 ? 0 : 4, 0));
        }
        addView(seg, Ui.lp(-1, -2));
        body = new FrameLayout(act);
        addView(body, Ui.margins(Ui.lp(-1, 0, 1), 0, 14, 0, 0));
        secs[0] = lightSection();
        secs[1] = displaySection();
        secs[2] = systemSection();
        showSection(0);
    }

    private void showSection(int k) {
        sec = k;
        body.removeAllViews();
        body.addView(secs[k], new FrameLayout.LayoutParams(-1, -1));
        for (int i = 0; i < 3; i++) Ui.setButtonState(secBtn[i], i == k);
        if (k == 1) loadDisplay();
        if (k == 2) loadSystem();
    }

    void onShow() {
        Light.onChange = this::syncLight;
        syncLight();
        int[] sys = Light.readSystem(a, store.lightW());
        if (sys != null && !store.lightAuto()) {
            // Arranca en el valor real que dejó Bigme (o su panel).
            bright.setValue(sys[0]);
            warm.setValue(sys[1]);
            store.setLight(sys[0], sys[1]);
            labels();
            buildProfiles();
        }
        Thumbs.EX.execute(() -> {
            boolean ok = Bigme.available(Bigme.SYS);
            String err = Bigme.lastError;
            a.ui.post(() -> {
                lightNotice.setVisibility(ok ? GONE : VISIBLE);
                if (!ok) lightNotice.setText("La luz no responde desde la app. " + (err == null ? "" : err));
            });
        });
        if (sec == 1) loadDisplay();
        if (sec == 2) loadSystem();
    }

    private TextView notice() {
        TextView t = Ui.text(a, "", 15, Ui.MED, Ui.ACCENT);
        t.setPadding(Ui.dp(4), 0, Ui.dp(4), Ui.dp(10));
        t.setVisibility(GONE);
        return t;
    }

    private TextView valueText() {
        TextView t = Ui.line(a, "", 18, Ui.MED, Ui.GRAY);
        t.setGravity(Gravity.END);
        return t;
    }

    // ---------- Luz ----------

    private View lightSection() {
        LinearLayout v = Ui.col(a);
        lightNotice = notice();
        v.addView(lightNotice);
        brightVal = valueText();
        bright = new Slider(a);
        // Mover el brillo no apaga el automático (este solo maneja la calidez).
        bright.setListener((x, done) -> {
            Light.apply(a, x, warm.value(), "a mano");
            labels();
            if (done) buildProfiles();
        });
        v.addView(Slider.block(a, "Brillo", brightVal, bright, 5));
        warmVal = valueText();
        warm = new Slider(a);
        warm.setListener((x, done) -> {
            manual();
            Light.apply(a, bright.value(), x, "a mano");
            labels();
            if (done) buildProfiles();
        });
        v.addView(Slider.block(a, "Calidez", warmVal, warm, 5), Ui.margins(Ui.lp(-1, -2), 0, 10, 0, 0));

        LinearLayout row = Ui.row(a);
        TextView off = Ui.button(a, "Apagar luz", false);
        off.setOnClickListener(x -> {
            bright.setValue(0);
            Light.apply(a, 0, warm.value(), "apagar");
            labels();
            buildProfiles();
        });
        row.addView(off, Ui.margins(Ui.lp(0, -2, 1), 0, 0, 5, 0));
        autoBtn = Ui.button(a, "Calidez automática", false);
        autoBtn.setTextSize(15);
        autoBtn.setOnClickListener(x -> toggleAuto());
        row.addView(autoBtn, Ui.margins(Ui.lp(0, -2, 1), 5, 0, 0, 0));
        v.addView(row, Ui.margins(Ui.lp(-1, -2), 0, 12, 0, 0));

        v.addView(Ui.label(a, "Perfiles"), Ui.margins(Ui.lp(-1, -2), 4, 14, 0, 6));
        profGrid = Ui.col(a);
        v.addView(profGrid, Ui.lp(-1, -2));
        return v;
    }

    private void syncLight() {
        bright.setValue(store.lightB());
        warm.setValue(store.lightW());
        labels();
        paintAuto();
        buildProfiles();
    }

    private void labels() {
        brightVal.setText(bright.value() == 0 ? "Apagada" : bright.value() + " %");
        warmVal.setText(warm.value() + " %");
    }

    /** Cambiar la calidez a mano apaga el automático (como en Kobo). */
    private void manual() {
        if (!store.lightAuto()) return;
        store.setLightAuto(false);
        Light.applySchedule(a);
        paintAuto();
    }

    private void paintAuto() {
        boolean on = store.lightAuto();
        Ui.setButtonState(autoBtn, on);
        autoBtn.setText(on ? "Calidez automática: activada" : "Calidez automática");
    }

    private void toggleAuto() {
        boolean on = !store.lightAuto();
        store.setLightAuto(on);
        Light.applySchedule(a);
        syncLight();
        if (on) {
            Ui.info(a, "Calidez automática", "La calidez sigue la hora: 10 % de día; desde 1 h antes de dormir ("
                    + SettingsPage.hhmm(store.bedMin()) + ") sube cada 30 min hasta 100 %, y vuelve a 10 % al despertar ("
                    + SettingsPage.hhmm(store.wakeMin()) + "). El brillo no cambia. Mover la calidez a mano lo desactiva.");
        }
    }

    private void buildProfiles() {
        profGrid.removeAllViews();
        List<Light.Profile> l = Light.profiles(store);
        int custom = 0;
        for (Light.Profile p : l) if (!p.preset) custom++;
        ArrayList<View> cells = new ArrayList<>();
        for (Light.Profile p : l) cells.add(profileCell(l, p));
        if (custom < Light.MAX_CUSTOM) cells.add(saveCell(l));
        LinearLayout row = null;
        for (int i = 0; i < cells.size(); i++) {
            if (i % 3 == 0) {
                row = Ui.row(a);
                profGrid.addView(row, Ui.lp(-1, Ui.dp(60)));
            }
            row.addView(cells.get(i), Ui.margins(Ui.lp(0, -1, 1), 3, 3, 3, 3));
        }
        if (row != null) while (row.getChildCount() < 3) row.addView(new View(a), Ui.margins(Ui.lp(0, -1, 1), 3, 3, 3, 3));
    }

    private boolean active(Light.Profile p) {
        if (p.b == 0) return bright.value() == 0;
        return bright.value() == p.b && (p.w < 0 || warm.value() == p.w);
    }

    private View profileCell(List<Light.Profile> all, Light.Profile p) {
        boolean on = active(p);
        LinearLayout c = Ui.col(a);
        c.setGravity(Gravity.CENTER);
        c.setBackground(on ? Ui.press(Ui.box(Ui.INK, Ui.INK, 12, 2), Ui.box(Ui.GRAY, Ui.INK, 12, 2)) : Ui.cardBg());
        TextView n = Ui.line(a, p.name, 15, Ui.BOLD, on ? Ui.PAPER : Ui.INK);
        n.setGravity(Gravity.CENTER);
        c.addView(n, Ui.lp(-1, -2));
        String sub = p.b == 0 ? "Apagada" : p.b + " % · " + (p.w < 0 ? "—" : p.w + " %");
        TextView s = Ui.line(a, sub, 12, Ui.REG, on ? Ui.PAPER : Ui.GRAY);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, Ui.dp(3), 0, 0);
        c.addView(s, Ui.lp(-1, -2));
        c.setOnClickListener(v -> {
            if (p.w >= 0) manual();
            int w = p.w < 0 ? warm.value() : p.w;
            bright.setValue(p.b);
            warm.setValue(w);
            Light.apply(a, p.b, w, "perfil " + p.name);
            labels();
            buildProfiles();
        });
        c.setOnLongClickListener(v -> {
            profileMenu(all, p);
            return true;
        });
        return c;
    }

    private void profileMenu(List<Light.Profile> all, Light.Profile p) {
        String[] items = p.preset
                ? new String[]{"Guardar los valores actuales aquí", "Restaurar el original"}
                : new String[]{"Renombrar", "Guardar los valores actuales aquí", "Borrar"};
        Ui.menu(a, p.name, items, k -> {
            String what = items[k];
            if (what.startsWith("Guardar")) {
                p.b = bright.value();
                if (p.b > 0) p.w = warm.value();
            } else if (what.startsWith("Restaurar")) {
                Light.Profile o = Light.preset(p.id);
                if (o != null) { p.name = o.name; p.b = o.b; p.w = o.w; }
            } else if (what.equals("Borrar")) {
                all.remove(p);
            } else {
                Ui.prompt(a, "Nombre del perfil", p.name, false, name -> {
                    p.name = name.length() > 18 ? name.substring(0, 18) : name;
                    Light.save(store, all);
                    buildProfiles();
                });
                return;
            }
            Light.save(store, all);
            buildProfiles();
        });
    }

    private View saveCell(List<Light.Profile> all) {
        TextView t = Ui.text(a, "Guardar actual…", 15, Ui.BOLD, Ui.INK);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.press(Ui.box(Ui.PAPER, Ui.SOFT, 12, 2), Ui.box(Ui.PRESS, Ui.SOFT, 12, 2)));
        t.setOnClickListener(v -> Ui.prompt(a, "Guardar actual como perfil", "", false, name -> {
            all.add(new Light.Profile("c" + System.currentTimeMillis(), name.length() > 18 ? name.substring(0, 18) : name,
                    bright.value(), warm.value(), false));
            Light.save(store, all);
            buildProfiles();
        }));
        return t;
    }

    // ---------- Pantalla e-ink ----------

    private View displaySection() {
        LinearLayout v = Ui.col(a);
        dispNotice = notice();
        v.addView(dispNotice);
        TextView refresh = Ui.button(a, "Refrescar pantalla", true);
        refresh.setMinHeight(Ui.dp(64));
        refresh.setOnClickListener(x -> Ui.flash(a));
        v.addView(refresh, Ui.lp(-1, -2));

        v.addView(Ui.label(a, "Pantalla de la app actual"), Ui.margins(Ui.lp(-1, -2), 4, 18, 0, 8));
        LinearLayout seg = Ui.row(a);
        String[] names = {"Mihon", "Visor de Mochi"};
        for (int i = 0; i < 2; i++) {
            final String pkg = i == 0 ? InicioPage.MIHON : a.getPackageName();
            readerBtn[i] = Ui.button(a, names[i], false);
            readerBtn[i].setOnClickListener(x -> { store.setLastReader(pkg); loadDisplay(); });
            seg.addView(readerBtn[i], Ui.margins(Ui.lp(0, -2, 1), i == 0 ? 0 : 5, 0, i == 0 ? 5 : 0, 0));
        }
        v.addView(seg);

        modeNow = Ui.line(a, "", 17, Ui.MED, Ui.INK);
        v.addView(modeNow, Ui.margins(Ui.lp(-1, -2), 4, 14, 0, 8));
        for (int r = 0; r < 2; r++) {
            LinearLayout row = Ui.row(a);
            for (int k = 0; k < 3; k++) {
                final int code = 0xb0 + r * 3 + k;
                TextView b = Ui.button(a, "0x" + Integer.toHexString(code), false);
                b.setOnClickListener(x -> setMode(code));
                modeBtn[r * 3 + k] = b;
                row.addView(b, Ui.margins(Ui.lp(0, -2, 1), k == 0 ? 0 : 4, 0, k == 2 ? 0 : 4, 8));
            }
            v.addView(row);
        }
        TextView note = Ui.text(a, "Los nombres de los modos (HD, Regal, Normal, Extremo) se fijarán cuando confirmes cuál es cuál "
                + "en Ajustes → Pantalla e-ink → Prueba de modos.", 13, Ui.REG, Ui.GRAY);
        v.addView(note, Ui.margins(Ui.lp(-1, -2), 4, 2, 4, 10));

        LinearLayout cr = Ui.row(a);
        cr.addView(Ui.iconButton(a, "minus", x -> setContrast(-1)));
        contrastVal = Ui.line(a, "Contraste", 18, Ui.MED, Ui.INK);
        contrastVal.setGravity(Gravity.CENTER);
        cr.addView(contrastVal, Ui.lp(0, -2, 1));
        cr.addView(Ui.iconButton(a, "plus", x -> setContrast(1)));
        v.addView(cr);

        einkBtn = Ui.button(a, "Abrir Centro Eink de Bigme", false);
        einkBtn.setOnClickListener(x -> {
            if (einkCenter != null) a.launch(new Intent().setComponent(einkCenter).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
        einkBtn.setVisibility(GONE);
        v.addView(einkBtn, Ui.margins(Ui.lp(-1, -2), 0, 14, 0, 0));
        return v;
    }

    private String readerPkg() {
        String p = store.lastReader();
        return p.equals(InicioPage.MIHON) ? p : a.getPackageName();
    }

    private void loadDisplay() {
        final String pkg = readerPkg();
        Ui.setButtonState(readerBtn[0], pkg.equals(InicioPage.MIHON));
        Ui.setButtonState(readerBtn[1], !pkg.equals(InicioPage.MIHON));
        modeNow.setText("Leyendo…");
        Thumbs.EX.execute(() -> {
            Integer m = Bigme.refreshMode(pkg);
            String err = m == null ? Bigme.lastError : null;
            Integer c = m == null ? null : Bigme.contrast(pkg);
            if (einkCenter == null) einkCenter = findEinkCenter(a);
            a.ui.post(() -> {
                curMode = m;
                curContrast = c;
                paintDisplay(err);
            });
        });
    }

    private void paintDisplay(String err) {
        dispNotice.setVisibility(err == null ? GONE : VISIBLE);
        if (err != null) dispNotice.setText("La pantalla e-ink no responde desde la app. " + err);
        modeNow.setText("Modo de refresco: " + (curMode == null ? "no disponible" : Bigme.hex(curMode)));
        for (int i = 0; i < 6; i++) Ui.setButtonState(modeBtn[i], curMode != null && curMode == 0xb0 + i);
        contrastVal.setText(curContrast == null ? "Contraste: —" : "Contraste: " + curContrast);
        einkBtn.setVisibility(einkCenter == null ? GONE : VISIBLE);
    }

    private void setMode(int code) {
        final String pkg = readerPkg();
        Thumbs.EX.execute(() -> {
            Integer ok = Bigme.setRefreshMode(pkg, code);
            Integer m = Bigme.refreshMode(pkg);
            String err = ok == null ? Bigme.lastError : null;
            a.ui.post(() -> { curMode = m; paintDisplay(err); });
        });
    }

    private void setContrast(int d) {
        if (curContrast == null) return;
        final String pkg = readerPkg();
        final int c = Math.max(0, curContrast + d);
        Thumbs.EX.execute(() -> {
            Integer ok = Bigme.setContrast(pkg, c);
            Integer now = Bigme.contrast(pkg);
            String err = ok == null ? Bigme.lastError : null;
            a.ui.post(() -> { curContrast = now; paintDisplay(err); });
        });
    }

    /** Busca en com.xrz.settings la actividad del Centro Eink (la que abre ☀ en la barra de Bigme). */
    static ComponentName findEinkCenter(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo("com.xrz.settings", PackageManager.GET_ACTIVITIES);
            if (pi.activities == null) return null;
            ComponentName best = null;
            for (ActivityInfo ai : pi.activities) {
                String n = ai.name.toLowerCase(Locale.ROOT);
                if (!ai.exported || !ai.enabled) continue;
                if (n.contains("eink") || n.contains("einkcenter") || n.contains("inkcenter")) {
                    Log.i(Bigme.TAG, "Centro Eink candidato: " + ai.name);
                    if (best == null || n.contains("center")) best = new ComponentName(ai.packageName, ai.name);
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- Sistema: volumen, rotación y accesos ----------

    private View systemSection() {
        LinearLayout v = Ui.col(a);
        AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        volVal = valueText();
        vol = new Slider(a);
        vol.setMax(am == null ? 15 : am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        vol.setListener((x, done) -> {
            if (am != null) am.setStreamVolume(AudioManager.STREAM_MUSIC, x, 0);
            volVal.setText(x == 0 ? "Silencio" : Math.round(x * 100f / vol.max()) + " %");
        });
        v.addView(Slider.block(a, "Volumen", volVal, vol, 1));

        v.addView(Ui.label(a, "Rotación"), Ui.margins(Ui.lp(-1, -2), 4, 18, 0, 8));
        LinearLayout rr = Ui.row(a);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            rotBtn[i] = Ui.button(a, ROT[i], false);
            rotBtn[i].setOnClickListener(x -> setRotation(k));
            rr.addView(rotBtn[i], Ui.margins(Ui.lp(0, -2, 1), i == 0 ? 0 : 4, 0, i == 2 ? 0 : 4, 0));
        }
        v.addView(rr);
        rotNotice = notice();
        rotNotice.setPadding(Ui.dp(4), Ui.dp(8), Ui.dp(4), 0);
        rotNotice.setOnClickListener(x -> a.openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, true));
        v.addView(rotNotice);

        v.addView(Ui.label(a, "Accesos"), Ui.margins(Ui.lp(-1, -2), 4, 18, 0, 8));
        String[][] acc = {
                {"Wi‑Fi", Settings.ACTION_WIFI_SETTINGS},
                {"Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS},
                {"Pantalla", Settings.ACTION_DISPLAY_SETTINGS},
                {"Batería", Intent.ACTION_POWER_USAGE_SUMMARY},
                {"Ajustes de Android", Settings.ACTION_SETTINGS},
        };
        LinearLayout row = null;
        for (int i = 0; i < acc.length; i++) {
            if (i % 3 == 0) {
                row = Ui.row(a);
                v.addView(row, Ui.lp(-1, -2));
            }
            final String action = acc[i][1];
            TextView b = Ui.button(a, acc[i][0], false);
            b.setTextSize(15);
            b.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
            b.setOnClickListener(x -> a.openSettings(action, false));
            row.addView(b, Ui.margins(Ui.lp(0, -2, 1), 4, 4, 4, 4));
        }
        while (row != null && row.getChildCount() < 3) row.addView(new View(a), Ui.margins(Ui.lp(0, 0, 1), 4, 4, 4, 4));
        return v;
    }

    private void loadSystem() {
        AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            vol.setValue(am.getStreamVolume(AudioManager.STREAM_MUSIC));
            volVal.setText(vol.value() == 0 ? "Silencio" : Math.round(vol.value() * 100f / vol.max()) + " %");
        }
        paintRotation();
    }

    private int currentRotation() {
        try {
            if (Settings.System.getInt(a.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1) return 2;
            int r = Settings.System.getInt(a.getContentResolver(), Settings.System.USER_ROTATION, 0);
            return r == 1 || r == 3 ? 1 : 0;
        } catch (Exception e) {
            return -1;
        }
    }

    private void paintRotation() {
        int r = currentRotation();
        for (int i = 0; i < 3; i++) Ui.setButtonState(rotBtn[i], i == r);
        boolean can = Settings.System.canWrite(a);
        rotNotice.setVisibility(can ? GONE : VISIBLE);
        if (!can) rotNotice.setText("Falta el permiso «Modificar ajustes del sistema». Se intentará con el servicio de Bigme; toca aquí para darlo.");
    }

    private void setRotation(int k) {
        if (Settings.System.canWrite(a)) {
            try {
                Settings.System.putInt(a.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, k == 2 ? 1 : 0);
                if (k < 2) Settings.System.putInt(a.getContentResolver(), Settings.System.USER_ROTATION, k == 0 ? 0 : 1);
                Log.i(Bigme.TAG, "rotación por Settings.System: " + ROT[k]);
                paintRotation();
                return;
            } catch (Exception e) {
                Log.w(Bigme.TAG, "rotación por Settings.System falló", e);
            }
        }
        Thumbs.EX.execute(() -> {
            Integer r = k == 2 ? Bigme.thawRotation() : Bigme.freezeRotation(k == 0 ? 0 : 1);
            String err = r == null ? Bigme.lastError : null;
            a.ui.post(() -> {
                paintRotation();
                if (err != null) Ui.info(a, "No se pudo girar", err);
                else for (int i = 0; i < 3; i++) Ui.setButtonState(rotBtn[i], i == k);
            });
        });
    }
}
