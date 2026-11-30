package com.casita.ebook;

import android.graphics.Bitmap;
import android.graphics.Matrix;

import java.io.File;
import java.io.IOException;

/**
 * Un documento por páginas. size() da el tamaño de la página en «unidades» (puntos en PDF, píxeles
 * en CBZ); render() pinta la página con una matriz unidades → píxeles en un bitmap blanco de w×h.
 * Solo se usa desde un único hilo (PdfRenderer no admite dos páginas abiertas).
 */
abstract class Doc {
    abstract int count();

    abstract float[] size(int i);

    abstract Bitmap render(int i, Matrix m, int w, int h);

    abstract void close();

    static Doc open(File f) throws IOException {
        String e = Fs.ext(f);
        if (e.equals("cbz")) return new CbzDoc(f);
        return new PdfDoc(f);
    }

    static Bitmap blank(int w, int h) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFFFFFFFF);
        return b;
    }

    /** Miniatura de la primera página (o la que se pida) de ancho w. */
    Bitmap thumb(int i, int w) {
        float[] s = size(i);
        float sc = w / s[0];
        int h = Math.max(1, Math.round(s[1] * sc));
        if (h > w * 3) h = w * 3;
        Matrix m = new Matrix();
        m.setScale(sc, sc);
        return render(i, m, w, h);
    }
}
