package com.casita.ebook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Miniaturas de portada (PDF, CBZ e imágenes): un solo hilo, caché pequeña en memoria y en cacheDir. */
final class Thumbs {
    static final int W = 360;
    static final ExecutorService EX = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "miniaturas");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });
    static final Handler UI = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    private Thumbs() {}

    static boolean supports(File f) {
        String e = Fs.ext(f);
        return e.equals("pdf") || e.equals("cbz") || Fs.image(e);
    }

    private static String key(File f) { return f.getAbsolutePath() + "|" + f.lastModified() + "|" + f.length(); }

    /** Pone la miniatura en iv cuando esté lista (si iv sigue mostrando ese archivo). */
    static void load(Context c, File f, ImageView iv, Runnable onFail) {
        final String k = key(f);
        iv.setTag(k);
        Bitmap m = MEM.get(k);
        if (m != null) {
            iv.setImageBitmap(m);
            return;
        }
        final File cache = new File(c.getCacheDir(), "thumbs");
        EX.execute(() -> {
            Bitmap b = null;
            if (k.equals(iv.getTag())) {
                File disk = new File(cache, Integer.toHexString(k.hashCode()) + "_" + Integer.toHexString(k.length()) + ".jpg");
                try {
                    if (disk.isFile()) b = BitmapFactory.decodeFile(disk.getAbsolutePath());
                    if (b == null) {
                        b = make(f);
                        if (b != null) {
                            cache.mkdirs();
                            try (FileOutputStream o = new FileOutputStream(disk)) {
                                b.compress(Bitmap.CompressFormat.JPEG, 86, o);
                            }
                        }
                    }
                } catch (Throwable ignored) { }
                if (b != null) MEM.put(k, b);
            }
            final Bitmap fb = b;
            UI.post(() -> {
                if (!k.equals(iv.getTag())) return;
                if (fb != null) iv.setImageBitmap(fb);
                else if (onFail != null) onFail.run();
            });
        });
    }

    static Bitmap make(File f) {
        String e = Fs.ext(f);
        if (Fs.image(e)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int s = 1;
            while (o.outWidth / (s * 2) >= W) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        }
        Doc d = null;
        try {
            d = Doc.open(f);
            return d.thumb(0, W);
        } catch (Throwable t) {
            return null;
        } finally {
            if (d != null) d.close();
        }
    }

    /** Borra miniaturas en disco si la carpeta pasa de ~20 MB. */
    static void trim(Context c) {
        EX.execute(() -> {
            File[] l = new File(c.getCacheDir(), "thumbs").listFiles();
            if (l == null) return;
            long total = 0;
            for (File x : l) total += x.length();
            if (total < 20L * 1024 * 1024) return;
            java.util.Arrays.sort(l, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File x : l) {
                if (total < 12L * 1024 * 1024) break;
                total -= x.length();
                x.delete();
            }
        });
    }
}
