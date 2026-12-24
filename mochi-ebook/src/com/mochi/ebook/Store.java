package com.mochi.ebook;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ajustes y estado de lectura en SharedPreferences (sin bases de datos). */
final class Store {
    static final int MODE_NORMAL = 0, MODE_GRAY = 1, MODE_SHARP = 2;
    static final String[] MODE_NAMES = {"Normal", "Grises y contraste", "Texto nítido"};
    static final int FIT_WIDTH = 0, FIT_PAGE = 1;
    static final int MAX_FAVS = 6;

    private static Store inst;
    final SharedPreferences p;
    final SharedPreferences docs;
    final Context app;

    static Store get(Context c) {
        if (inst == null) inst = new Store(c.getApplicationContext());
        return inst;
    }

    private Store(Context c) {
        app = c;
        p = c.getSharedPreferences("ebook", Context.MODE_PRIVATE);
        docs = c.getSharedPreferences("docs", Context.MODE_PRIVATE);
    }

    // ---------- Estado por documento ----------

    static final class Doc {
        String path;
        int page, count, mode, fit;
        boolean crop;
        long time;
    }

    Doc doc(String path) {
        Doc d = new Doc();
        d.path = path;
        d.mode = defMode();
        d.fit = defFit();
        d.crop = defCrop();
        String s = docs.getString(path, null);
        if (s != null) {
            try {
                JSONObject o = new JSONObject(s);
                d.page = o.optInt("p", 0);
                d.count = o.optInt("n", 0);
                d.mode = o.optInt("m", d.mode);
                d.fit = o.optInt("f", d.fit);
                d.crop = o.optBoolean("c", d.crop);
                d.time = o.optLong("t", 0);
            } catch (Exception ignored) { }
        }
        return d;
    }

    boolean hasDoc(String path) { return docs.contains(path); }

    void saveDoc(Doc d) {
        try {
            JSONObject o = new JSONObject();
            o.put("p", d.page).put("n", d.count).put("m", d.mode).put("f", d.fit).put("c", d.crop)
                    .put("t", d.time);
            docs.edit().putString(d.path, o.toString()).apply();
        } catch (Exception ignored) { }
    }

    void forgetDoc(String path) { docs.edit().remove(path).apply(); }

    /** Documentos abiertos, del más reciente al más viejo (solo los que siguen existiendo). */
    List<Doc> recents(int max) {
        ArrayList<Doc> all = new ArrayList<>();
        for (Map.Entry<String, ?> e : docs.getAll().entrySet()) {
            Doc d = doc(e.getKey());
            if (d.time > 0) all.add(d);
        }
        Collections.sort(all, (a, b) -> Long.compare(b.time, a.time));
        ArrayList<Doc> out = new ArrayList<>();
        for (Doc d : all) {
            if (out.size() >= max) break;
            if (new File(d.path).isFile()) out.add(d);
        }
        return out;
    }

    // ---------- Favoritos de inicio («app:paquete/clase» o «file:/ruta») ----------

    List<String> favs() {
        ArrayList<String> l = new ArrayList<>();
        String s = p.getString("favs", "");
        for (String x : s.split("\n")) if (!x.isEmpty()) l.add(x);
        return l;
    }

    private void setFavs(List<String> l) { p.edit().putString("favs", String.join("\n", l)).apply(); }

    boolean isFav(String key) { return favs().contains(key); }

    /** Devuelve false si ya hay 6. */
    boolean addFav(String key) {
        List<String> l = favs();
        if (l.contains(key)) return true;
        if (l.size() >= MAX_FAVS) return false;
        l.add(key);
        setFavs(l);
        return true;
    }

    void removeFav(String key) {
        List<String> l = favs();
        l.remove(key);
        setFavs(l);
    }

    // ---------- Apps ocultas ----------

    static boolean hiddenByDefault(String pkg) {
        if (pkg.startsWith("com.jxw.")) return true;
        return pkg.startsWith("com.xrz.") && !pkg.toLowerCase().contains("setting");
    }

    boolean isHidden(String pkg) {
        if (set("shown").contains(pkg)) return false;
        if (set("hidden").contains(pkg)) return true;
        return hiddenByDefault(pkg);
    }

    void setHidden(String pkg, boolean hide) {
        Set<String> h = set("hidden"), s = set("shown");
        h.remove(pkg);
        s.remove(pkg);
        if (hide && !hiddenByDefault(pkg)) h.add(pkg);
        if (!hide && hiddenByDefault(pkg)) s.add(pkg);
        p.edit().putStringSet("hidden", h).putStringSet("shown", s).apply();
    }

    Set<String> set(String k) { return new HashSet<>(p.getStringSet(k, Collections.emptySet())); }

    // ---------- Ajustes ----------

    int defMode() { return p.getInt("def_mode", MODE_NORMAL); }
    void setDefMode(int m) { p.edit().putInt("def_mode", m).apply(); }
    int defFit() { return p.getInt("def_fit", FIT_WIDTH); }
    void setDefFit(int f) { p.edit().putInt("def_fit", f).apply(); }
    boolean defCrop() { return p.getBoolean("def_crop", false); }
    void setDefCrop(boolean b) { p.edit().putBoolean("def_crop", b).apply(); }

    boolean h24() { return p.getBoolean("h24", DateFormat.is24HourFormat(app)); }
    void setH24(boolean b) { p.edit().putBoolean("h24", b).apply(); }

    String booksDir() { return p.getString("books", ""); }
    void setBooksDir(String s) { p.edit().putString("books", s).apply(); }

    int sort() { return p.getInt("sort", 0); }
    void setSort(int s) { p.edit().putInt("sort", s).apply(); }
    boolean showHiddenFiles() { return p.getBoolean("dotfiles", false); }
    void setShowHiddenFiles(boolean b) { p.edit().putBoolean("dotfiles", b).apply(); }

    /** Raíces fijas que el usuario apagó (por ruta) y raíces que agregó. */
    Set<String> rootsOff() { return set("roots_off"); }
    void setRootOff(String path, boolean off) {
        Set<String> s = rootsOff();
        if (off) s.add(path); else s.remove(path);
        p.edit().putStringSet("roots_off", s).apply();
    }
    List<String> extraRoots() {
        ArrayList<String> l = new ArrayList<>(set("roots_extra"));
        Collections.sort(l);
        return l;
    }
    void addExtraRoot(String path) {
        Set<String> s = set("roots_extra");
        s.add(path);
        p.edit().putStringSet("roots_extra", s).apply();
    }
    // ---------- Luz frontal ----------

    int lightB() { return p.getInt("light_b", 25); }
    int lightW() { return p.getInt("light_w", 10); }
    void setLight(int b, int w) { p.edit().putInt("light_b", b).putInt("light_w", w).apply(); }
    boolean lightAuto() { return p.getBoolean("light_auto", false); }
    void setLightAuto(boolean b) { p.edit().putBoolean("light_auto", b).apply(); }
    /** Minutos desde medianoche. */
    int bedMin() { return p.getInt("bed_min", 23 * 60); }
    void setBedMin(int m) { p.edit().putInt("bed_min", m).apply(); }
    int wakeMin() { return p.getInt("wake_min", 7 * 60 + 30); }
    void setWakeMin(int m) { p.edit().putInt("wake_min", m).apply(); }
    /** Valor mínimo (0..255) con el que la luz se ve; «Brillo 1 %» nunca baja de esto. */
    int lightMin() { return p.getInt("light_min", 3); }
    void setLightMin(int v) { p.edit().putInt("light_min", v).apply(); }
    String profilesJson() { return p.getString("light_profiles", ""); }
    void setProfilesJson(String s) { p.edit().putString("light_profiles", s).apply(); }

    // ---------- Pantalla e-ink y navegación ----------

    /** Última app de lectura usada (Mihon o el visor de Mochi), para «Pantalla de la app actual». */
    String lastReader() { return p.getString("last_reader", InicioPage.MIHON); }
    void setLastReader(String pkg) { p.edit().putString("last_reader", pkg).apply(); }

    static final String NAV_POS = "nav_pos", NAV_SIZE = "nav_size", NAV_GESTURES = "nav_gestures", NAV_SHOT = "nav_shot";
    int navPos() { return p.getInt(NAV_POS, 0); }       // 0 abajo, 1 izquierda, 2 derecha
    int navSize() { return p.getInt(NAV_SIZE, 1); }     // 0 chica, 1 mediana, 2 grande
    boolean navGestures() { return p.getBoolean(NAV_GESTURES, false); }
    boolean navShot() { return p.getBoolean(NAV_SHOT, false); }

    void removeExtraRoot(String path) {
        Set<String> s = set("roots_extra");
        s.remove(path);
        p.edit().putStringSet("roots_extra", s).apply();
    }
}
