package com.mochi.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

/**
 * Revisa qué canales de una lista tienen señal (sin reproducirlos: pide el comienzo del stream).
 * Resultado en files/lists/<hash>.chk = {"t": cuándo, "s": {url: 1 con señal / 0 sin señal}}.
 * Los que fallan se prueban otra vez con más paciencia antes de darlos por caídos.
 */
final class Checker {
    static final long MAX_AGE = 24 * 3600 * 1000L;
    static volatile String running; // lista que se está revisando ahora
    static final Handler main = new Handler(Looper.getMainLooper());

    static File file(Context c, String listUrl) {
        File d = new File(c.getFilesDir(), "lists");
        d.mkdirs();
        return new File(d, Integer.toHexString(listUrl.hashCode()) + ".chk");
    }

    static final class Result {
        long time;
        final Map<String, Integer> s = new HashMap<>();
        boolean dead(String u) { Integer v = s.get(u); return v != null && v == 0; }
        int alive() { int n = 0; for (int v : s.values()) if (v == 1) n++; return n; }
    }

    static Result load(Context c, String listUrl) {
        Result r = new Result();
        try (InputStream in = new FileInputStream(file(c, listUrl))) {
            JSONObject o = new JSONObject(Iptv.read(in, 8 * 1024 * 1024));
            r.time = o.optLong("t");
            JSONObject s = o.optJSONObject("s");
            if (s != null) for (java.util.Iterator<String> it = s.keys(); it.hasNext();) { String k = it.next(); r.s.put(k, s.optInt(k)); }
        } catch (Exception ignored) { }
        return r;
    }

    static boolean stale(Context c, String listUrl) {
        File f = file(c, listUrl);
        return !f.exists() || System.currentTimeMillis() - f.lastModified() > MAX_AGE;
    }

    /** ¿Responde el canal? Mira el comienzo de la respuesta, sin bajar el video. */
    static boolean probe(Iptv.Ch ch, int timeout) {
        String l = ch.url.toLowerCase();
        if (!l.startsWith("http")) return true; // rtsp, rtmp…: no se puede saber así; se deja visible
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(ch.url).openConnection();
            c.setConnectTimeout(timeout); c.setReadTimeout(timeout);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Media.UA);
            if (ch.headers != null) for (Map.Entry<String, String> e : ch.headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
            int code = c.getResponseCode();
            if (code >= 400) return false;
            byte[] b = new byte[2048];
            int n = 0, r;
            try (InputStream in = c.getInputStream()) {
                while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            }
            if (n == 0) return false;
            String head = new String(b, 0, n, "ISO-8859-1");
            String ct = String.valueOf(c.getContentType()).toLowerCase();
            boolean playlist = ct.contains("mpegurl") || l.split("[?#]")[0].endsWith(".m3u8") || head.startsWith("#EXTM3U");
            if (playlist) return head.contains("#EXT"); // una lista HLS de verdad
            return !ct.startsWith("text/html"); // video directo; una página web es error
        } catch (Throwable e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    interface Listener {
        void progress(int done, int total, int alive);
        void finished(Result r);
    }

    // Revisión en curso: «gen» sube al cancelar o al empezar otra, y así la anterior deja de avisar y de guardar.
    private static int gen;
    private static ExecutorService pool;

    private static synchronized boolean current(int my) { return gen == my; }

    /** Pool nuevo para la revisión «my» (null si ya se canceló). */
    private static synchronized ExecutorService newPool(int my, int threads) {
        if (gen != my) return null;
        pool = Executors.newFixedThreadPool(threads);
        return pool;
    }

    /** Corta la revisión en curso (al cerrar la app o borrar la lista): no avisa ni guarda nada a medias. */
    static synchronized void cancel() {
        gen++;
        if (pool != null) pool.shutdownNow();
        pool = null;
        running = null;
    }

    /** Revisa todos los canales (en paralelo, pocos hilos para no ahogar la tele) y guarda el resultado. */
    static void run(final Context ctx, final String listUrl, final List<Iptv.Ch> chs, final Listener l) {
        if (listUrl.equals(running)) return;
        final int my;
        synchronized (Checker.class) { my = ++gen; running = listUrl; }
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            final Result r = new Result();
            final int total = chs.size();
            final AtomicInteger done = new AtomicInteger(), alive = new AtomicInteger();
            final java.util.List<Iptv.Ch> retry = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
            ExecutorService ex = newPool(my, 6);
            if (ex == null) return;
            try {
                for (final Iptv.Ch ch : chs) ex.execute(() -> {
                    if (!current(my)) return;
                    boolean ok = probe(ch, 5000);
                    synchronized (r) { r.s.put(ch.url, ok ? 1 : 0); }
                    if (ok) alive.incrementAndGet(); else retry.add(ch);
                    int d = done.incrementAndGet();
                    if (d % 8 == 0 || d == total) {
                        final int fd = d, fa = alive.get();
                        main.post(() -> { if (current(my)) l.progress(fd, total, fa); });
                    }
                });
            } catch (RejectedExecutionException e) { return; } // se canceló mientras se encolaba
            ex.shutdown();
            try { ex.awaitTermination(15, TimeUnit.MINUTES); } catch (InterruptedException e) { ex.shutdownNow(); return; }
            if (!current(my)) return;
            // segunda oportunidad, más lenta, para los que fallaron
            ExecutorService ex2 = newPool(my, 4);
            if (ex2 == null) return;
            try {
                for (final Iptv.Ch ch : retry) ex2.execute(() -> {
                    if (!current(my)) return;
                    if (probe(ch, 10000)) { synchronized (r) { r.s.put(ch.url, 1); } alive.incrementAndGet(); }
                });
            } catch (RejectedExecutionException e) { return; }
            ex2.shutdown();
            try { ex2.awaitTermination(10, TimeUnit.MINUTES); } catch (InterruptedException e) { ex2.shutdownNow(); return; }
            if (!current(my)) return;
            r.time = System.currentTimeMillis();
            try {
                JSONObject s = new JSONObject();
                synchronized (r) { for (Map.Entry<String, Integer> e : r.s.entrySet()) s.put(e.getKey(), e.getValue()); }
                File f = file(app, listUrl), tmp = new File(f.getPath() + ".tmp");
                try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(new JSONObject().put("t", r.time).put("s", s).toString().getBytes("UTF-8")); }
                tmp.renameTo(f);
            } catch (Exception ignored) { }
            synchronized (Checker.class) {
                if (gen != my) return;
                running = null;
                pool = null;
            }
            main.post(() -> { if (current(my)) l.finished(r); });
        }, "iptv-check").start();
    }
}
