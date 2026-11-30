package com.casita.ebook;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.IOException;

/** PDF con android.graphics.pdf.PdfRenderer (viene en Android, sin dependencias). */
final class PdfDoc extends Doc {
    private final ParcelFileDescriptor fd;
    private final PdfRenderer r;
    private final float[][] sizes;

    PdfDoc(File f) throws IOException {
        fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        try {
            r = new PdfRenderer(fd);
        } catch (IOException | RuntimeException e) {
            fd.close();
            throw e instanceof IOException ? (IOException) e : new IOException(e.getMessage());
        }
        sizes = new float[r.getPageCount()][];
    }

    @Override int count() { return r.getPageCount(); }

    @Override
    float[] size(int i) {
        if (sizes[i] == null) {
            PdfRenderer.Page p = r.openPage(i);
            sizes[i] = new float[]{Math.max(1, p.getWidth()), Math.max(1, p.getHeight())};
            p.close();
        }
        return sizes[i];
    }

    @Override
    Bitmap render(int i, Matrix m, int w, int h) {
        Bitmap b = blank(w, h);
        PdfRenderer.Page p = r.openPage(i);
        try {
            if (sizes[i] == null) sizes[i] = new float[]{Math.max(1, p.getWidth()), Math.max(1, p.getHeight())};
            p.render(b, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        } finally {
            p.close();
        }
        return b;
    }

    @Override
    void close() {
        try { r.close(); } catch (Exception ignored) { }
        try { fd.close(); } catch (Exception ignored) { }
    }
}
