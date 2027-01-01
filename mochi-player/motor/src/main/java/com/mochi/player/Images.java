package com.mochi.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Carátulas y fondos del inicio (TMDB y Muvix). Como {@link Logos}, pero con el tamaño que pide cada uso y en
 * RGB_565 (la mitad de memoria; la TCL es de 32 bits). Se guardan achicadas en caché del disco (se pueden borrar).
 */
final class Images {
    private Images() { }

    static final int POSTER = 360, BACKDROP = 1280;   // px del lado mayor
    static final LruCache<String, Bitmap> mem = new LruCache<String, Bitmap>(Math.min(48, (int) (Runtime.getRuntime().maxMemory() / 1024 / 1024 / 6)) * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    static final ExecutorService pool = Executors.newFixedThreadPool(3);
    static final Handler main = new Handler(Looper.getMainLooper());

    static File dir(Context c) { File d = new File(c.getCacheDir(), "img"); d.mkdirs(); return d; }

    static File file(Context c, String u, int max) { return new File(dir(c), Integer.toHexString(u.hashCode()) + "_" + max + ".jpg"); }

    /** Pone la imagen (memoria → disco → red). Si la vista ya muestra otra cosa cuando llega, no la toca. */
    static void into(final ImageView iv, final String u, final int max) {
        final String key = u == null ? null : u + "#" + max;
        iv.setTag(R_TAG, key);
        if (u == null || u.isEmpty()) { iv.setImageDrawable(null); return; }
        Bitmap b = mem.get(key);
        if (b != null) { iv.setImageBitmap(b); return; }
        iv.setImageDrawable(null);
        final Context c = iv.getContext().getApplicationContext();
        pool.execute(() -> {
            final Bitmap bm = get(c, u, max);
            if (bm != null) main.post(() -> {
                if (key.equals(iv.getTag(R_TAG))) {
                    iv.setAlpha(0f);
                    iv.setImageBitmap(bm);
                    iv.animate().alpha(1f).setDuration(220).start();
                }
            });
        });
    }

    /** Clave de etiqueta propia (no choca con setTag de Logos). */
    static final int R_TAG = 0x7f0a0b01;

    static Bitmap get(Context c, String u, int max) {
        String key = u + "#" + max;
        Bitmap b = mem.get(key);
        if (b != null) return b;
        File f = file(c, u, max);
        if (f.exists()) f.setLastModified(System.currentTimeMillis());
        else if (!fetch(u, max, f)) return null;
        else recortar(f.getParentFile(), TOPE);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b != null) mem.put(key, b);
        return b;
    }

    /** Tope de las carátulas en el disco. */
    private static final long TOPE = 40L * 1024 * 1024;

    /** Si pasan del tope, se van las que no se usan hace más tiempo, hasta quedar en tres cuartos. */
    static synchronized void recortar(File dir, long tope) {
        File[] l = dir.listFiles();
        if (l == null) return;
        long total = 0;
        for (File f : l) total += f.length();
        if (total <= tope) return;
        java.util.Map<File, Long> usada = new java.util.HashMap<>();   // leída una vez: otro hilo puede cambiarla mientras se ordena
        for (File f : l) usada.put(f, f.lastModified());
        java.util.Arrays.sort(l, (a, b) -> Long.compare(usada.get(a), usada.get(b)));
        for (File f : l) { if (total <= tope * 3 / 4) return; total -= f.length(); f.delete(); }
    }

    /** ¿Es puro ruido? Hay teles que entregan revuelto el cuadro que se les fotografía. */
    static boolean ruido(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(); int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        return ruido(px, w, h);
    }
    /** En una imagen de verdad los puntos vecinos se parecen (medido: 2 a 9 de 255 en promedio); en el ruido de la TCL, 34. */
    static boolean ruido(int[] px, int w, int h) {
        long s = 0, n = 0;
        for (int y = 1; y < h; y++) for (int x = 1; x < w; x++) {
            int l = luz(px[y * w + x]);
            s += Math.abs(l - luz(px[y * w + x - 1])) + Math.abs(l - luz(px[(y - 1) * w + x])); n += 2;
        }
        return n > 0 && s > 20 * n;
    }
    /** Foto casi negra (un fundido, los créditos): no muestra nada, mejor el afiche. Brillo promedio menor a 12 de 255, mirando 1 de cada 25 puntos. */
    static boolean oscura(Bitmap b) {
        long s = 0, n = 0;
        for (int y = 0; y < b.getHeight(); y += 5) for (int x = 0; x < b.getWidth(); x += 5) { s += luz(b.getPixel(x, y)); n++; }
        return n > 0 && s < 12 * n;
    }
    private static int luz(int c) { return ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8; }

    private static boolean fetch(String u, int max, File f) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(u).openConnection();
            con.setConnectTimeout(8000); con.setReadTimeout(12000);
            con.setInstanceFollowRedirects(true);
            con.setRequestProperty("User-Agent", Media.UA);
            if (con.getResponseCode() >= 400) return false;
            byte[] data;
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0 && bo.size() < 8 * 1024 * 1024) bo.write(buf, 0, n);
                data = bo.toByteArray();
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth <= 0) return false;
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (b == null) return false;
            float k = Math.min(1f, max / (float) Math.max(b.getWidth(), b.getHeight()));
            if (k < 1f) b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            File tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { b.compress(Bitmap.CompressFormat.JPEG, 88, out); }
            return tmp.renameTo(f);
        } catch (Throwable e) {
            return false;
        } finally {
            if (con != null) con.disconnect();
        }
    }
}
