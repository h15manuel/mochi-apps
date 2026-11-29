package com.casita.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Logotipos de los canales: se bajan una vez, se guardan achicados en files/logos y se
 * mantienen en memoria los últimos usados. Así la grilla de canales se ve al instante.
 */
final class Logos {
    static final int MAX = 176; // px del lado mayor
    static final LruCache<String, Bitmap> mem = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    static final ExecutorService pool = Executors.newFixedThreadPool(4);
    static final Handler main = new Handler(Looper.getMainLooper());

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "logos");
        d.mkdirs();
        return d;
    }

    static File file(Context c, String u) { return new File(dir(c), Integer.toHexString(u.hashCode()) + ".png"); }

    static boolean has(Context c, String u) { return u == null || u.isEmpty() || file(c, u).exists(); }

    /** Pone el logo en la imagen (de memoria, de disco o bajándolo). */
    static void into(final ImageView iv, final String u) {
        iv.setTag(u);
        if (u == null || u.isEmpty()) { iv.setImageDrawable(null); return; }
        Bitmap b = mem.get(u);
        if (b != null) { iv.setImageBitmap(b); return; }
        iv.setImageDrawable(null);
        final Context c = iv.getContext().getApplicationContext();
        pool.execute(() -> {
            final Bitmap bm = get(c, u);
            if (bm != null) main.post(() -> { if (u.equals(iv.getTag())) iv.setImageBitmap(bm); });
        });
    }

    /** Desde memoria, disco o red (en ese orden). Fuera del hilo principal. */
    static Bitmap get(Context c, String u) {
        Bitmap b = mem.get(u);
        if (b != null) return b;
        File f = file(c, u);
        if (!f.exists()) fetch(c, u);
        if (!f.exists() || f.length() == 0) return null;
        b = BitmapFactory.decodeFile(f.getPath());
        if (b != null) mem.put(u, b);
        return b;
    }

    /** Baja y guarda el logo achicado. Devuelve false si no se pudo. */
    static boolean fetch(Context c, String u) {
        File f = file(c, u);
        if (f.exists()) return true;
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(u).openConnection();
            con.setConnectTimeout(7000); con.setReadTimeout(9000);
            con.setInstanceFollowRedirects(true);
            con.setRequestProperty("User-Agent", Media.UA);
            if (con.getResponseCode() >= 400) return false;
            byte[] data;
            try (InputStream in = con.getInputStream()) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0 && bo.size() < 4 * 1024 * 1024) bo.write(buf, 0, n);
                data = bo.toByteArray();
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth <= 0) return false;
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= MAX) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (b == null) return false;
            float k = Math.min(1f, MAX / (float) Math.max(b.getWidth(), b.getHeight()));
            if (k < 1f) b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            File tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
            return tmp.renameTo(f);
        } catch (Throwable e) {
            return false;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    interface Progress { void step(int done, int total, int failed); }

    /** Precarga todos los logos que falten. Avisa el avance en el hilo principal. */
    static void preload(final Context c, final List<String> urls, final Progress p) {
        final java.util.LinkedHashSet<String> todo = new java.util.LinkedHashSet<>();
        for (String u : urls) if (u != null && !u.isEmpty() && !file(c, u).exists()) todo.add(u);
        final int total = todo.size();
        if (total == 0) { main.post(() -> p.step(0, 0, 0)); return; }
        final AtomicInteger done = new AtomicInteger(), bad = new AtomicInteger();
        ExecutorService ex = Executors.newFixedThreadPool(6);
        for (final String u : todo) ex.execute(() -> {
            if (!fetch(c, u)) bad.incrementAndGet();
            final int d = done.incrementAndGet();
            if (d % 10 == 0 || d == total) main.post(() -> p.step(d, total, bad.get()));
        });
        ex.shutdown();
    }
}
