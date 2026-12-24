package com.mochi.twitch.tele;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;
import java.util.zip.GZIPOutputStream;

/**
 * Registro: va a logcat (etiqueta «hija»), a una memoria corta para la pantalla y a archivos por día
 * (files/registro/AAAA-MM-DD.txt). Se guarda la última semana, con un tope total; Mochi TV las pide con la orden
 * «log» {hours} para mandárselas a Claude cuando algo falla. Nunca se escriben claves ni tokens.
 */
final class Log {
    private static final ArrayDeque<String> recent = new ArrayDeque<>();
    private static final SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US);
    private static final SimpleDateFormat line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
    static final int KEEP_HOURS = 168;   // 3.13: una semana
    private static final long MAX_DAY_BYTES = 4L << 20;   // tope por día (el Chromecast tiene poco disco)
    private static final long MAX_TOTAL_BYTES = 16L << 20;   // tope de todos los días juntos: al llenarse se borra el más viejo
    private static int sinceTrim;
    private static File dir;
    private static String lastClean = "";
    private static String lastKey = "";
    private static long lastAt;
    private static int repeats;

    /** Se llama una vez al arrancar, con la carpeta privada de la app. */
    static synchronized void init(File filesDir) {
        dir = new File(filesDir, "registro");
        if (!dir.isDirectory()) dir.mkdirs();
        clean();
    }

    static void i(String tag, String msg) { add("I", tag, msg); android.util.Log.i("hija", "[" + tag + "] " + safe(msg)); }
    static void w(String tag, String msg) { add("W", tag, msg); android.util.Log.w("hija", "[" + tag + "] " + safe(msg)); }

    /** Tapa cualquier cosa con forma de token de bot, clave en hexadecimal o token largo. */
    static String safe(String s) {
        if (s == null) return "";
        return s.replaceAll("bot\\d{5,}:[A-Za-z0-9_-]{20,}", "bot***")
                .replaceAll("\\b[0-9a-fA-F]{32,}\\b", "***")
                .replaceAll("\\b[A-Za-z0-9_-]{40,}\\b", "***");
    }

    private static synchronized void add(String level, String tag, String msg) {
        msg = safe(msg);
        Date now = new Date();
        recent.addLast(fmt.format(now) + " [" + tag + "] " + msg);
        while (recent.size() > 200) recent.removeFirst();
        if (dir == null) return;
        // el mismo mensaje repetido (por ejemplo sin internet) va al archivo una vez por minuto, con la cuenta
        String key = level + tag + msg;
        long t = now.getTime();
        if (key.equals(lastKey) && t - lastAt < 60_000) { repeats++; return; }
        if (repeats > 0 && key.equals(lastKey)) msg = msg + " (repetido " + repeats + " veces)";
        lastKey = key; lastAt = t; repeats = 0;
        try {
            String d = day.format(now);
            if (!d.equals(lastClean) || ++sinceTrim >= 500) clean();
            File f = new File(dir, d + ".txt");
            if (f.length() > MAX_DAY_BYTES) return;
            try (FileOutputStream o = new FileOutputStream(f, true)) {
                o.write((line.format(now) + " " + level + " [" + tag + "] " + msg.replace('\n', ' ') + "\n").getBytes("UTF-8"));
            }
        } catch (Exception ignored) { }
    }

    /** Borra los días que ya quedaron fuera de la semana y, si aun así pesan mucho, los más viejos. */
    private static void clean() {
        lastClean = day.format(new Date());
        sinceTrim = 0;
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs == null) return;
        String oldest = day.format(new Date(System.currentTimeMillis() - (KEEP_HOURS + 24) * 3600_000L));
        java.util.Arrays.sort(fs);
        long total = 0;
        for (int i = fs.length - 1; i >= 0; i--) {   // del más nuevo al más viejo
            total += fs[i].length();
            boolean today = i == fs.length - 1;
            if (fs[i].getName().compareTo(oldest + ".txt") < 0 || (!today && total > MAX_TOTAL_BYTES)) { total -= fs[i].length(); fs[i].delete(); }
        }
    }

    static synchronized String tail(int n) {
        StringBuilder sb = new StringBuilder();
        int skip = Math.max(0, recent.size() - n), i = 0;
        for (String s : recent) if (i++ >= skip) sb.append(s).append('\n');
        return sb.toString();
    }

    /** Las últimas [hours] horas (máx. una semana), comprimidas con gzip para mandarlas. */
    static byte[] lastHours(int hours) throws Exception {
        hours = Math.max(1, Math.min(KEEP_HOURS, hours));
        String from = line.format(new Date(System.currentTimeMillis() - hours * 3600_000L));
        File[] fs;
        synchronized (Log.class) { fs = dir == null ? null : dir.listFiles(); }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bo)) {
            gz.write(("Mochi Hija " + Core.VERSION + " · registro de las últimas " + hours + " h · " + android.os.Build.MODEL
                    + " · Android " + android.os.Build.VERSION.RELEASE + "\n").getBytes("UTF-8"));
            if (fs != null) {
                java.util.Arrays.sort(fs);
                for (File f : fs) {
                    if (!f.getName().endsWith(".txt") || f.getName().compareTo(from.substring(0, 10) + ".txt") < 0) continue;
                    try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"))) {
                        String l;
                        while ((l = r.readLine()) != null) if (l.compareTo(from) >= 0) gz.write((l + "\n").getBytes("UTF-8"));
                    }
                }
            }
        }
        return bo.toByteArray();
    }
}
