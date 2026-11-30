package com.casita.ebook;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** CBZ = zip de imágenes, en orden natural de nombre. Decodifica con inSampleSize, nunca todo junto. */
final class CbzDoc extends Doc {
    private final ZipFile zip;
    private final ArrayList<ZipEntry> pages = new ArrayList<>();
    private final float[][] sizes;
    // Última imagen decodificada (para el zoom con detalle sin volver a leer el zip).
    private int lastI = -1, lastSample = 0;
    private Bitmap last;

    CbzDoc(File f) throws IOException {
        zip = new ZipFile(f);
        Enumeration<? extends ZipEntry> en = zip.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (e.isDirectory()) continue;
            String n = e.getName();
            String base = n.substring(n.lastIndexOf('/') + 1);
            if (base.startsWith(".") || n.contains("__MACOSX")) continue;
            if (Fs.image(Fs.ext(n))) pages.add(e);
        }
        Collections.sort(pages, (a, b) -> natural(a.getName(), b.getName()));
        sizes = new float[pages.size()][];
        if (pages.isEmpty()) {
            zip.close();
            throw new IOException("El CBZ no tiene imágenes");
        }
    }

    static int natural(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (Character.isDigit(x) && Character.isDigit(y)) {
                int si = i, sj = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                String na = a.substring(si, i).replaceFirst("^0+(?=.)", "");
                String nb = b.substring(sj, j).replaceFirst("^0+(?=.)", "");
                if (na.length() != nb.length()) return na.length() - nb.length();
                int c = na.compareTo(nb);
                if (c != 0) return c;
            } else {
                int c = Character.compare(Character.toLowerCase(x), Character.toLowerCase(y));
                if (c != 0) return c;
                i++;
                j++;
            }
        }
        return (a.length() - i) - (b.length() - j);
    }

    @Override int count() { return pages.size(); }

    @Override
    float[] size(int i) {
        if (sizes[i] == null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = zip.getInputStream(pages.get(i))) {
                BitmapFactory.decodeStream(in, null, o);
            } catch (IOException ignored) { }
            sizes[i] = new float[]{Math.max(1, o.outWidth), Math.max(1, o.outHeight)};
        }
        return sizes[i];
    }

    private Bitmap decode(int i, int sample) {
        if (i == lastI && sample == lastSample && last != null) return last;
        last = null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b = null;
        try (InputStream in = zip.getInputStream(pages.get(i))) {
            b = BitmapFactory.decodeStream(in, null, o);
        } catch (IOException | OutOfMemoryError ignored) { }
        lastI = i;
        lastSample = sample;
        last = b;
        return b;
    }

    @Override
    Bitmap render(int i, Matrix m, int w, int h) {
        Bitmap out = blank(w, h);
        float[] v = new float[9];
        m.getValues(v);
        float scale = (float) Math.hypot(v[Matrix.MSCALE_X], v[Matrix.MSKEW_Y]);
        int sample = 1;
        while (scale * sample * 2 <= 1.0001f) sample *= 2;
        Bitmap src = decode(i, sample);
        if (src == null) return out;
        Matrix mm = new Matrix(m);
        mm.preScale(sample, sample);
        new Canvas(out).drawBitmap(src, mm, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return out;
    }

    @Override
    void close() {
        last = null;
        try { zip.close(); } catch (IOException ignored) { }
    }
}
