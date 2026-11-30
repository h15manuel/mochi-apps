package com.casita.ebook;

import android.graphics.Bitmap;
import android.graphics.RectF;

/** Filtros para tinta electrónica y recorte automático de márgenes blancos. */
final class Ink {
    private static final int[] GRAY_LUT = new int[256];
    private static final int[] SHARP_LUT = new int[256];

    static {
        // Grises + contraste: niveles 38..212 y curva que oscurece los medios tonos (texto más negro,
        // fondo más blanco).
        for (int y = 0; y < 256; y++) {
            float t = (y - 38f) / (212f - 38f);
            t = Math.max(0f, Math.min(1f, t));
            t = (float) Math.pow(t, 1.35);
            GRAY_LUT[y] = Math.round(t * 255f);
        }
        // Texto nítido: umbral con una rampa corta para que los bordes de las letras no se vean serruchados.
        for (int y = 0; y < 256; y++) {
            int v;
            if (y < 138) v = 0;
            else if (y > 182) v = 255;
            else v = Math.round((y - 138) * 255f / (182 - 138));
            SHARP_LUT[y] = v;
        }
    }

    private Ink() {}

    static int luma(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return (r * 77 + g * 150 + b * 29) >> 8;
    }

    /** Aplica el modo sobre el bitmap (mutable), por franjas para no duplicar la memoria. */
    static void apply(Bitmap b, int mode) {
        if (mode == Store.MODE_NORMAL) return;
        int[] lut = mode == Store.MODE_SHARP ? SHARP_LUT : GRAY_LUT;
        int w = b.getWidth(), h = b.getHeight();
        int strip = Math.max(1, Math.min(h, 65536 / Math.max(1, w)));
        int[] px = new int[w * strip];
        for (int y = 0; y < h; y += strip) {
            int n = Math.min(strip, h - y);
            b.getPixels(px, 0, w, 0, y, w, n);
            for (int k = 0, e = w * n; k < e; k++) {
                int v = lut[luma(px[k])];
                px[k] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
            b.setPixels(px, 0, w, 0, y, w, n);
        }
    }

    /**
     * Rectángulo con contenido (fracciones 0..1 de la página). Ignora motas sueltas: una fila o columna
     * cuenta solo si tiene suficiente tinta. Si casi no hay nada, devuelve la página entera.
     */
    static RectF contentBox(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] rowInk = new int[h];
        int[] colInk = new int[w];
        int[] line = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(line, 0, w, 0, y, w, 1);
            int n = 0;
            for (int x = 0; x < w; x++) {
                if (luma(line[x]) < 215) {
                    n++;
                    colInk[x]++;
                }
            }
            rowInk[y] = n;
        }
        int tr = Math.max(1, w / 250), tc = Math.max(1, h / 250);
        int top = 0, bot = h - 1, left = 0, right = w - 1;
        while (top < h && rowInk[top] <= tr) top++;
        while (bot > top && rowInk[bot] <= tr) bot--;
        while (left < w && colInk[left] <= tc) left++;
        while (right > left && colInk[right] <= tc) right--;
        if (top >= bot || left >= right) return new RectF(0, 0, 1, 1);
        float padX = w * 0.02f, padY = h * 0.015f;
        RectF r = new RectF(Math.max(0, left - padX) / w, Math.max(0, top - padY) / h,
                Math.min(w, right + 1 + padX) / w, Math.min(h, bot + 1 + padY) / h);
        if (r.width() * r.height() < 0.08f) return new RectF(0, 0, 1, 1);
        return r;
    }
}
