package com.mochi.twitch;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Registro de Mochi TV: archivos por día (files/registro/AAAA-MM-DD.txt) con las últimas 48 horas.
 * Se comparte desde Ajustes → Registro, junto con el de la Hija, para mandárselo a Claude cuando algo falla.
 * Nunca se escriben claves ni tokens (se tapan por si acaso).
 */
public final class Bitacora {
    static final int KEEP_HOURS = 48;
    private static final long MAX_DAY_BYTES = 4L << 20;
    private static final SimpleDateFormat LINE = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat DAY = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
    private static File dir;
    private static String lastClean = "";

    private Bitacora() { }

    /** Idempotente: lo llama Transport al crearse (la app, el servicio de avisos y los receptores pasan por ahí). */
    static synchronized void init(Context ctx) {
        if (dir != null) return;
        dir = new File(ctx.getApplicationContext().getFilesDir(), "registro");
        if (!dir.isDirectory()) dir.mkdirs();
        clean();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                w("CIERRE", "La app se cerró por un error en «" + t.getName() + "»: " + sw.toString().replace('\n', '|'));
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
        });
        String v = "?";
        try { v = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName; } catch (Exception ignored) { }
        i("ARRANQUE", "Mochi TV " + v + " · " + android.os.Build.MODEL + " · Android " + android.os.Build.VERSION.RELEASE);
    }

    static void i(String tag, String msg) { add("I", tag, msg); }
    static void w(String tag, String msg) { add("W", tag, msg); android.util.Log.w("tele", "[" + tag + "] " + safe(msg)); }
    static void w(String tag, String msg, Throwable t) { w(tag, msg + (t == null ? "" : " · " + t)); }

    static String safe(String s) {
        if (s == null) return "";
        return s.replaceAll("bot\\d{5,}:[A-Za-z0-9_-]{20,}", "bot***")
                .replaceAll("\\b[0-9a-fA-F]{32,}\\b", "***")
                .replaceAll("\\b[A-Za-z0-9_-]{40,}\\b", "***");
    }

    private static String lastKey = "";
    private static long lastAt;
    private static int repeats;

    private static synchronized void add(String level, String tag, String msg) {
        if (dir == null) return;
        // el mismo mensaje repetido (por ejemplo sin internet) se anota una vez por minuto, con la cuenta
        String key = level + tag + msg;
        long t = System.currentTimeMillis();
        if (key.equals(lastKey) && t - lastAt < 60_000) { repeats++; return; }
        if (repeats > 0 && key.equals(lastKey)) msg = msg + " (repetido " + repeats + " veces)";
        if (!key.equals(lastKey) || t - lastAt >= 60_000) { lastKey = key; lastAt = t; repeats = 0; }
        try {
            Date now = new Date();
            String d = DAY.format(now);
            if (!d.equals(lastClean)) clean();
            File f = new File(dir, d + ".txt");
            if (f.length() > MAX_DAY_BYTES) return;
            try (FileOutputStream o = new FileOutputStream(f, true)) {
                o.write((LINE.format(now) + " " + level + " [" + tag + "] " + safe(msg).replace('\n', ' ') + "\n").getBytes("UTF-8"));
            }
        } catch (Exception ignored) { }
    }

    private static void clean() {
        lastClean = DAY.format(new Date());
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs == null) return;
        String oldest = DAY.format(new Date(System.currentTimeMillis() - (KEEP_HOURS + 24) * 3600_000L));
        for (File f : fs) if (f.getName().compareTo(oldest + ".txt") < 0) f.delete();
    }

    /** Texto de las últimas [hours] horas. */
    static String lastHours(int hours) {
        hours = Math.max(1, Math.min(KEEP_HOURS, hours));
        String from = LINE.format(new Date(System.currentTimeMillis() - hours * 3600_000L));
        File[] fs;
        synchronized (Bitacora.class) { fs = dir == null ? null : dir.listFiles(); }
        StringBuilder sb = new StringBuilder();
        if (fs == null) return "";
        java.util.Arrays.sort(fs);
        for (File f : fs) {
            if (!f.getName().endsWith(".txt") || f.getName().compareTo(from.substring(0, 10) + ".txt") < 0) continue;
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"))) {
                String l;
                while ((l = r.readLine()) != null) if (l.compareTo(from) >= 0) sb.append(l).append('\n');
            } catch (Exception ignored) { }
        }
        return sb.toString();
    }
}
