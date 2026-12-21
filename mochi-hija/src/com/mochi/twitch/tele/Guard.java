package com.mochi.twitch.tele;

import android.content.Intent;
import android.content.pm.ResolveInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guardián de memoria (ajuste por aparato; pensado para la TV-Box de 2 GB): deja como mucho N apps abiertas en
 * segundo plano (3 por defecto) y cierra las que se usaron hace más tiempo.
 *
 * Solo cuenta y cierra apps «de verdad» (las que aparecen en el inicio), nunca: Mochi Hija, Shizuku, el launcher
 * (Monet y el de Google), Mochi Home Box, los teclados, la tienda y los servicios de Google, ni procesos del sistema.
 * Tampoco cierra una app que está sonando (música con servicio en primer plano) ni la que está en pantalla.
 * El mismo filtro sirve para «cerrar todo» cuando alguien usa la tele (Tele compartida).
 */
final class Guard {
    static final String MONET = "com.klevico.monet";
    static final String MOCHI_HOME_BOX = "com.casita.box";
    /** Del sistema / de Google: nunca se cierran aunque tengan ícono. */
    private static final Set<String> KEEP = new HashSet<>(java.util.Arrays.asList(
            Apps.SHIZUKU, MONET, MOCHI_HOME_BOX,
            "com.android.vending", "com.google.android.gms", "com.google.android.gsf",
            "com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher", "com.google.android.leanbacklauncher",
            "com.google.android.katniss", "com.google.android.tvrecommendations", "com.google.android.apps.tv.dreamx",
            "com.android.tv.settings", "com.android.systemui", "com.google.android.tungsten.setupwraith"));
    /** «#52: fg TOP LCMNFU ---- 3456:com.algo/u0a123» (dumpsys activity lru, del más reciente al más viejo) */
    private static final Pattern LRU = Pattern.compile("#\\d+:\\s+(.*?)\\s(\\d+):([A-Za-z0-9_.]+)(?::[A-Za-z0-9_.]+)?/u\\d+a\\d+");

    private final Core core;
    private final Map<String, Boolean> launchable = new HashMap<>();
    private long launchableAt;
    private long lastRun;
    volatile String lastText = "";

    Guard(Core core) { this.core = core; }

    boolean enabled() { return core.store.cfg.optBoolean("memory_guard"); }

    int max() { return Math.max(1, Math.min(10, core.store.cfg.optInt("memory_guard_max", 3))); }

    /** Cada ~5 s (hilo «guardian»); trabaja una vez por minuto. */
    void tick() {
        if (!enabled() || !Shell.ready()) return;
        if (System.currentTimeMillis() - lastRun < 60_000) return;
        lastRun = System.currentTimeMillis();
        List<String[]> bg = background();
        int max = max();
        StringBuilder names = new StringBuilder();
        for (String[] a : bg) names.append(names.length() == 0 ? "" : ", ").append(a[0]);
        lastText = bg.size() + " en segundo plano" + (bg.isEmpty() ? "" : " (" + names + ")");
        if (bg.size() <= max) return;
        int toClose = bg.size() - max;
        for (int i = bg.size() - 1; i >= 0 && toClose > 0; i--) {   // de la más vieja a la más nueva
            String[] a = bg.get(i);
            if (!killable(a[1])) continue;
            if (stop(a[0])) { toClose--; Log.i("MEMORIA", "Cerré " + a[0] + " (había " + bg.size() + " en segundo plano; máximo " + max + ")"); }
        }
    }

    /** Apps abiertas que no están en pantalla, de la más reciente a la más vieja: [paquete, estado]. */
    List<String[]> background() {
        List<String[]> all = lru();
        List<String[]> out = new ArrayList<>();
        for (String[] a : all) if (!a[1].contains("TOP")) out.add(a);
        return out;
    }

    /** Cierra todo lo que se puede cerrar (Tele compartida). Devuelve cuántas cerró. */
    int closeAll() {
        int n = 0;
        StringBuilder names = new StringBuilder();
        for (String[] a : lru()) {
            if (stop(a[0])) { n++; names.append(' ').append(a[0]); }
        }
        // Twitch y Kick siempre, aunque Android no los liste como abiertos
        for (String p : new String[]{Device.TWITCH, core.device.kickPkg()}) {
            if (names.indexOf(" " + p) < 0 && Shell.run("pidof " + p, 5).text().length() > 0 && stop(p)) { n++; names.append(' ').append(p); }
        }
        Log.i("MEMORIA", "Cerré " + n + " apps:" + names);
        return n;
    }

    private boolean stop(String pkg) {
        return Shell.run("timeout 10 am force-stop " + Shell.q(pkg), 12).ok();
    }

    /** Solo las cacheadas o de servicio de fondo; nunca las que suenan o están visibles. */
    private static boolean killable(String state) {
        String s = " " + state + " ";
        return !(s.contains(" fg ") || s.contains(" vis ") || s.contains(" prcp ") || s.contains("FGS") || s.contains(" TOP "));
    }

    /** Procesos de apps con ícono, sin las protegidas: [paquete, estado], sin repetir paquete. */
    private List<String[]> lru() {
        Set<String> keep = protectedSet();
        List<String[]> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Matcher m = LRU.matcher(Shell.run("dumpsys activity lru", 10).text());
        while (m.find()) {
            String pkg = m.group(3);
            if (!seen.add(pkg) || keep.contains(pkg) || !isLaunchable(pkg)) continue;
            out.add(new String[]{pkg, m.group(1).replaceAll("\\s+", " ")});
        }
        return out;
    }

    private Set<String> protectedSet() {
        Set<String> s = new HashSet<>(KEEP);
        s.add(core.ctx.getPackageName());
        // teclados habilitados y launcher predeterminado
        for (String ime : Shell.run("settings get secure enabled_input_methods; settings get secure default_input_method", 6).text().split("[:\\s]+")) {
            int slash = ime.indexOf('/');
            if (slash > 0) s.add(ime.substring(0, slash));
        }
        try {
            ResolveInfo home = core.ctx.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            if (home != null && home.activityInfo != null) s.add(home.activityInfo.packageName);
        } catch (Exception ignored) { }
        JSONArray extra = core.store.cfg.optJSONArray("guard_keep");
        for (int i = 0; extra != null && i < extra.length(); i++) s.add(extra.optString(i));
        return s;
    }

    private boolean isLaunchable(String pkg) {
        if (System.currentTimeMillis() - launchableAt > 30 * 60_000) { launchable.clear(); launchableAt = System.currentTimeMillis(); }
        Boolean b = launchable.get(pkg);
        if (b == null) { b = core.device.launchComponent(pkg) != null; launchable.put(pkg, b); }
        return b;
    }

    JSONObject json() throws Exception {
        JSONArray keep = core.store.cfg.optJSONArray("guard_keep");
        return new JSONObject().put("enabled", enabled()).put("max", max()).put("keep", keep == null ? new JSONArray() : keep).put("text", lastText);
    }
}
