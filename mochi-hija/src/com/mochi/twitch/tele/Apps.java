package com.mochi.twitch.tele;

import android.app.AppOpsManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Process;
import android.os.StatFs;
import android.os.SystemClock;
import android.os.storage.StorageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Apps de la tele: información (peso, RAM, uso), acciones (abrir, detener, caché, desinstalar)
 * e instalación de APK que manda el celular. Todo lo que necesita permisos pasa por Shizuku.
 */
final class Apps {
    static final String SHIZUKU = "moe.shizuku.privileged.api";
    /** Margen que siempre queda libre en el disco (la hija, Shizuku y Twitch viven ahí). */
    static final long FREE_MARGIN = 400L << 20;
    private static final Pattern PKG = Pattern.compile("[A-Za-z0-9_.]{3,100}");

    private final Core core;
    private final Context ctx;
    private final Object installLock = new Object();
    private volatile boolean installing;

    Apps(Core core, Context ctx) {
        this.core = core;
        this.ctx = ctx.getApplicationContext();
        // una APK que se cortó a medio camino antes de un reinicio: nadie la va a terminar
        File[] sobras = this.ctx.getCacheDir().listFiles((d, n) -> n.startsWith("entrante-") && n.endsWith(".apk"));
        if (sobras != null) for (File f : sobras) f.delete();
    }

    static String checkPkg(String p) {
        if (p == null || !PKG.matcher(p).matches()) throw new IllegalArgumentException("Paquete inválido");
        return p;
    }

    private boolean isProtected(String p) { return p.equals(ctx.getPackageName()) || p.equals(SHIZUKU); }

    // ── permisos de uso (una vez, con Shizuku) ──────────────────────────────
    private boolean usageAccess() {
        AppOpsManager ops = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
        int mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName());
        if (mode == AppOpsManager.MODE_ALLOWED) return true;
        if (!Shell.ready()) return false;
        Shell.run("appops set " + ctx.getPackageName() + " GET_USAGE_STATS allow", 8);
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    /** [app, datos, caché] en bytes, o null si Android no lo dice. */
    private long[] sizes(ApplicationInfo ai) {
        try {
            StorageStatsManager ssm = (StorageStatsManager) ctx.getSystemService(Context.STORAGE_STATS_SERVICE);
            StorageStats s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, Process.myUserHandle());
            return new long[]{s.getAppBytes(), s.getDataBytes() - s.getCacheBytes(), s.getCacheBytes()};
        } catch (Exception e) {
            return null;
        }
    }

    /** RAM de cada app en marcha (suma de sus procesos): paquete → {kB, pids…}. */
    private static Map<String, long[]> running() {
        Map<String, long[]> out = new HashMap<>();
        String t = Shell.run("ps -A -o PID=,RSS=,NAME=", 8).text();
        for (String line : t.split("\n")) {
            String[] f = line.trim().split("\\s+");
            if (f.length < 3) continue;
            String pkg = f[2].contains(":") ? f[2].substring(0, f[2].indexOf(':')) : f[2];
            if (!pkg.contains(".")) continue;
            try {
                long[] prev = out.get(pkg);
                long[] now = new long[(prev == null ? 1 : prev.length) + 1];
                if (prev != null) System.arraycopy(prev, 0, now, 0, prev.length);
                now[0] += Long.parseLong(f[1]);
                now[now.length - 1] = Long.parseLong(f[0]);
                out.put(pkg, now);
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    private static double mb(long bytes) { return Math.round(bytes / 1048576.0 * 10) / 10.0; }

    // ── lista ───────────────────────────────────────────────────────────────
    JSONArray list(boolean music) throws Exception {
        JSONArray base = core.device.apps(music);
        PackageManager pm = ctx.getPackageManager();
        boolean stats = usageAccess();
        Map<String, long[]> ram = Shell.ready() ? running() : new HashMap<>();
        for (int i = 0; i < base.length(); i++) {
            JSONObject o = base.getJSONObject(i);
            String p = o.getString("package");
            try {
                PackageInfo pi = pm.getPackageInfo(p, 0);
                o.put("version", pi.versionName == null ? "" : pi.versionName);
                long[] s = stats ? sizes(pi.applicationInfo) : null;
                if (s != null) o.put("size_mb", mb(s[0] + s[1] + s[2]));
                long[] r = ram.get(p);
                if (r != null) o.put("ram_mb", Math.round(r[0] / 1024.0));
            } catch (Exception ignored) { }
        }
        return base;
    }

    // ── detalle ─────────────────────────────────────────────────────────────
    JSONObject info(String pkg) throws Exception {
        checkPkg(pkg);
        PackageManager pm = ctx.getPackageManager();
        PackageInfo pi;
        try { pi = pm.getPackageInfo(pkg, 0); }
        catch (PackageManager.NameNotFoundException e) { return new JSONObject().put("package", pkg).put("installed", false); }
        ApplicationInfo ai = pi.applicationInfo;
        boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        JSONObject o = new JSONObject().put("package", pkg).put("installed", true)
                .put("name", String.valueOf(pm.getApplicationLabel(ai)))
                .put("version", pi.versionName == null ? "" : pi.versionName).put("version_code", pi.getLongVersionCode())
                .put("installed_at", pi.firstInstallTime / 1000).put("updated_at", pi.lastUpdateTime / 1000)
                .put("target_sdk", ai.targetSdkVersion).put("system", system)
                .put("enabled", ai.enabled).put("launchable", core.device.launchComponent(pkg) != null)
                .put("protected", isProtected(pkg))
                .put("can_uninstall", !system && !isProtected(pkg));
        if (usageAccess()) {
            long[] s = sizes(ai);
            if (s != null) o.put("app_mb", mb(s[0])).put("data_mb", mb(s[1])).put("cache_mb", mb(s[2])).put("size_mb", mb(s[0] + s[1] + s[2]));
            try {
                UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
                long now = System.currentTimeMillis();
                Calendar c = Calendar.getInstance();
                c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0);
                UsageStats week = usm.queryAndAggregateUsageStats(now - 7 * 86400_000L, now).get(pkg);
                UsageStats today = usm.queryAndAggregateUsageStats(c.getTimeInMillis(), now).get(pkg);
                if (week != null) {
                    if (week.getLastTimeUsed() > 0) o.put("last_used", week.getLastTimeUsed() / 1000);
                    o.put("week_min", week.getTotalTimeInForeground() / 60000);
                }
                o.put("today_min", today == null ? 0 : today.getTotalTimeInForeground() / 60000);
            } catch (Exception e) { Log.w("APPS", "uso: " + e); }
        }
        if (Shell.ready()) {
            long[] r = running().get(pkg);
            o.put("running", r != null);
            if (r != null) {
                o.put("ram_mb", Math.round(r[0] / 1024.0)).put("processes", r.length - 1);
                StringBuilder pids = new StringBuilder();
                for (int i = 1; i < r.length; i++) pids.append(r[i]).append(' ');
                // VmHWM: lo máximo que usó cada proceso desde que arrancó
                String t = Shell.run("for p in " + pids.toString().trim() + "; do grep VmHWM /proc/$p/status; done", 6).text();
                long peak = 0;
                Matcher m = Pattern.compile("VmHWM:\\s+(\\d+)").matcher(t);
                while (m.find()) peak += Long.parseLong(m.group(1));
                if (peak > 0) o.put("peak_mb", Math.round(peak / 1024.0));
            }
        }
        return o;
    }

    // ── acciones ────────────────────────────────────────────────────────────
    JSONObject act(String pkg, String what, boolean confirm) throws Exception {
        checkPkg(pkg);
        JSONObject cur = info(pkg);
        if (!cur.optBoolean("installed")) throw new IllegalArgumentException("Esa app ya no está en la tele");
        String name = cur.optString("name", pkg);
        String msg;
        switch (what) {
            case "open":
                core.pauseForManualUse();
                if (!core.device.launch(pkg)) throw new RuntimeException("No pude abrir " + name);
                msg = "▶️ Abriendo " + name + " en la tele.";
                break;
            case "stop":
                if (isProtected(pkg)) throw new IllegalArgumentException(name + " no se puede detener desde aquí");
                if (!Shell.run("timeout 10 am force-stop " + Shell.q(pkg), 12).ok()) throw new RuntimeException("Android no detuvo " + name);
                msg = "⏹ " + name + " detenida.";
                break;
            case "uninstall": {
                if (!cur.optBoolean("can_uninstall")) throw new IllegalArgumentException(name + " no se puede desinstalar desde aquí");
                if (!confirm) throw new IllegalArgumentException("Falta confirmar");
                Shell.Result r = Shell.run("timeout 60 pm uninstall " + Shell.q(pkg) + " 2>&1", 65);
                if (!r.text().contains("Success")) throw new RuntimeException("No pude desinstalar: " + r.text());
                Log.i("APPS", "Desinstalé " + pkg);
                return new JSONObject().put("message", "🗑 " + name + " desinstalada.").put("app", info(pkg));
            }
            default: throw new IllegalArgumentException("acción desconocida");
        }
        Log.i("APPS", what + " " + pkg);
        return new JSONObject().put("message", msg).put("app", info(pkg));
    }

    /**
     * Libera la caché de todas las apps («pm trim-caches», lo mismo que hace Android cuando le falta espacio).
     * Borrar la de una sola app («pm clear --cache-only») en este Chromecast se cuelga y no borra nada.
     */
    JSONObject freeCache() throws Exception {
        if (!Shell.ready()) throw new IllegalStateException("La tele todavía no puede ejecutar órdenes");
        long before = new StatFs("/data").getAvailableBytes();
        Shell.Result r = Shell.run("timeout 60 pm trim-caches 64G 2>&1", 65);
        if (!r.ok()) throw new RuntimeException("Android no liberó la caché: " + r.text());
        long freed = Math.max(0, new StatFs("/data").getAvailableBytes() - before);
        String msg = "🧹 Liberé " + (freed >> 20) + " MB de caché de las apps.";
        Log.i("APPS", msg);
        return new JSONObject().put("message", msg).put("freed_mb", freed >> 20).put("free_mb", new StatFs("/data").getAvailableBytes() >> 20);
    }

    // ── instalar ────────────────────────────────────────────────────────────
    File incoming(String tag) { return new File(ctx.getCacheDir(), "entrante-" + tag + ".apk"); }

    /** ¿Entra un archivo de este tamaño (más la copia que hace Android al instalar) dejando el margen libre? */
    static String spaceProblem(long size) {
        long free = new StatFs("/data").getAvailableBytes();
        if (free - 2 * size < FREE_MARGIN)
            return "No hay espacio en la tele: libres " + (free >> 20) + " MB y hacen falta " + ((2 * size + FREE_MARGIN) >> 20) + " MB";
        return null;
    }

    boolean busy() { return installing; }

    /** Instala la APK (y la borra después). Si es la propia hija, responde antes y se instala en segundo plano. */
    JSONObject install(File apk, String via) throws Exception {
        if (!Shell.ready()) { apk.delete(); throw new IllegalStateException("La tele todavía no puede ejecutar órdenes: no puedo instalar"); }
        PackageManager pm = ctx.getPackageManager();
        PackageInfo neu = pm.getPackageArchiveInfo(apk.getPath(), 0);
        if (neu == null) {
            boolean bundle = false;
            try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk)) {
                for (java.util.Enumeration<? extends java.util.zip.ZipEntry> e = z.entries(); e.hasMoreElements(); )
                    if (e.nextElement().getName().endsWith(".apk")) { bundle = true; break; }
            } catch (Exception ignored) { }
            apk.delete();
            throw new IllegalArgumentException(bundle ? "Es un paquete dividido (.apks/.xapk): por ahora solo se instalan .apk sueltas"
                    : "Ese archivo no es una APK válida");
        }
        neu.applicationInfo.sourceDir = neu.applicationInfo.publicSourceDir = apk.getPath();
        String pkg = neu.packageName, name = String.valueOf(pm.getApplicationLabel(neu.applicationInfo));
        String ver = neu.versionName == null ? "" : neu.versionName;
        if (pkg.equals(SHIZUKU)) { apk.delete(); throw new IllegalArgumentException("Shizuku no se actualiza a distancia: si se corta, la tele queda sin llave"); }
        PackageInfo old = null;
        try { old = pm.getPackageInfo(pkg, 0); } catch (PackageManager.NameNotFoundException ignored) { }
        if (old != null && neu.getLongVersionCode() < old.getLongVersionCode()) {
            apk.delete();
            throw new IllegalArgumentException(name + " " + ver + " es más vieja que la instalada (" + old.versionName + ")");
        }
        if (pkg.equals(ctx.getPackageName()) && old != null) {
            // la propia Hija: no reinstalarse con la misma versión ni dos veces seguidas (cada vez se reinicia)
            JSONObject pend = core.store.st.optJSONObject("pending_install");
            if (neu.getLongVersionCode() == old.getLongVersionCode()) { apk.delete(); throw new IllegalArgumentException("Mochi Hija ya está en la " + old.versionName); }
            if (pend != null && pend.optLong("version_code") == neu.getLongVersionCode() && System.currentTimeMillis() / 1000 - pend.optLong("at") < 300) {
                apk.delete();
                throw new IllegalStateException("Mochi Hija ya se está actualizando a la " + ver);
            }
        }
        String space = spaceProblem(apk.length());
        if (space != null) { apk.delete(); throw new IllegalStateException(space); }
        final String oldVer = old == null ? null : old.versionName;
        JSONObject out = new JSONObject().put("package", pkg).put("name", name).put("version", ver).put("previous", oldVer == null ? JSONObject.NULL : oldVer);
        if (pkg.equals(ctx.getPackageName())) {
            core.store.setState("pending_install", new JSONObject().put("version_code", neu.getLongVersionCode()).put("version", ver).put("via", via)
                    .put("previous", oldVer).put("at", System.currentTimeMillis() / 1000));
            core.pool.execute(() -> { Core.sleep(2000); runInstall(apk, pkg, name, ver, oldVer); });   // primero sale la respuesta
            return out.put("message", "⏳ Actualizando Mochi Hija a " + ver + ": se reinicia sola y te aviso cuando vuelva.").put("self", true);
        }
        String err = runInstall(apk, pkg, name, ver, oldVer);
        if (err != null) throw new RuntimeException(err);
        return out.put("message", "✅ " + name + " " + ver + (oldVer == null ? " instalada en la tele." : " instalada (antes " + oldVer + ")."));
    }

    /** null si salió bien; si no, el motivo en castellano. */
    private String runInstall(File apk, String pkg, String name, String ver, String oldVer) {
        synchronized (installLock) {
            installing = true;
            long t0 = SystemClock.elapsedRealtime();
            try {
                Log.i("INSTALAR", name + " " + ver + " (" + (apk.length() >> 10) + " kB)");
                Shell.Result r = Shell.run("timeout 300 pm install -r -S " + apk.length() + " 2>&1", 310, apk);
                String t = r.text();
                if (t.contains("Success")) {
                    String msg = "✅ " + name + " " + ver + (oldVer == null ? " instalada" : " instalada (antes " + oldVer + ")");
                    Log.i("INSTALAR", msg + " en " + (SystemClock.elapsedRealtime() - t0) / 1000 + " s");
                    core.store.setState("last_result", msg);
                    return null;
                }
                String why = explain(t);
                Log.w("INSTALAR", name + ": " + t);
                core.store.setState("last_result", "❌ " + name + ": " + why);
                return why;
            } finally {
                installing = false;
                apk.delete();
            }
        }
    }

    static String explain(String t) {
        if (t.contains("UPDATE_INCOMPATIBLE") || t.contains("SIGNATURE")) return "la firma no coincide con la app instalada (habría que desinstalarla primero y se pierden sus datos)";
        if (t.contains("VERSION_DOWNGRADE")) return "es más vieja que la instalada";
        if (t.contains("NO_MATCHING_ABIS")) return "esa APK no es para este equipo (es de 32 bits, armeabi-v7a)";
        if (t.contains("INSUFFICIENT_STORAGE")) return "no hay espacio en la tele";
        if (t.contains("OLDER_SDK") || t.contains("DEPRECATED_SDK")) return "la app pide otra versión de Android";
        if (t.contains("MISSING_SPLIT")) return "le faltan partes (es un paquete dividido)";
        if (t.contains("PARSE_FAILED") || t.contains("INVALID_APK")) return "el archivo está dañado o no es una APK";
        if (t.contains("Tiempo de espera")) return "Android tardó demasiado en instalarla";
        return t.isEmpty() ? "Android no la instaló" : (t.length() > 200 ? t.substring(0, 200) : t);
    }

    /** Al arrancar: si veníamos de actualizarnos a nosotros mismos, avisar cómo salió. */
    void reportSelfUpdate() {
        JSONObject p = core.store.st.optJSONObject("pending_install");
        if (p == null) return;
        synchronized (core.store) { core.store.st.remove("pending_install"); }
        core.store.saveState();
        try {
            PackageInfo me = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            boolean ok = me.getLongVersionCode() == p.optLong("version_code");
            String msg = ok ? "✅ Mochi Hija actualizada a " + me.versionName : "❌ La actualización de Mochi Hija a " + p.optString("version") + " no se instaló";
            Log.i("INSTALAR", msg);
            core.store.setState("last_result", msg);
            core.buzon.event("installed", new JSONObject().put("ok", ok).put("name", "Mochi Hija").put("version", ok ? me.versionName : p.optString("version"))
                    .put("previous", p.optString("previous")).put("result", msg));
        } catch (Exception e) { Log.w("INSTALAR", "aviso: " + e); }
    }
}
