package com.mochi.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Rect;
import java.io.DataInputStream;
import java.io.InputStream;
import java.util.Calendar;
import java.util.zip.InflaterInputStream;

/**
 * Los looks de Airi (los mismos de Mochi Home): otro color de pelo, mechas y polerón sobre la misma hoja de animaciones.
 * assets/airi_mask.bin dice qué es cada píxel (0 nada, 1 pelo, 2 mechas, 3 polerón) y cada look es un degradado de 4 colores,
 * de la sombra a la luz. Se pinta al leer la hoja, por franjas y en segundo plano: no queda memoria extra.
 */
final class AiriLooks {
    static final int FECHA = -1, ORIGINAL = 0;
    private static final int PATRIA = 8, NAVIDAD = 9, HALLOWEEN = 10;
    static final String[] NOMBRES = { "Original", "Sakura", "Rubia", "Noche", "Plateada", "Océano", "Pelirroja", "Menta", "Fiestas Patrias", "Navidad", "Halloween" };
    private static final int[][] SAKURA = { { 0x4A1A2E, 0xC25A84, 0xF29BBB, 0xFFE0EC }, { 0x2A2A3A, 0x8D8FB0, 0xE8EAF8, 0xFFFFFF }, { 0x3D5E52, 0x7FB8A3, 0xBFE8D6, 0xEFFFF8 } };
    private static final int[] ROJO = { 0x4A0610, 0xA8101E, 0xE0303C, 0xFF9AA0 }, NEGRO = { 0x0B0B12, 0x24242F, 0x4A4A5C, 0x8D8DA6 };
    /** {pelo, mechas, polerón}; null = como el original. */
    private static final int[][][] ESTILOS = {
            null, SAKURA,
            { { 0x4A2A0E, 0xC48A32, 0xF2CF78, 0xFFF5D6 }, { 0x4A1030, 0xC2457F, 0xFF8EC0, 0xFFD2E6 }, { 0x1E3A66, 0x4A7CC4, 0x9CC2F2, 0xE3F0FF } },
            { NEGRO, { 0x3A0710, 0xA3172C, 0xFF4A5C, 0xFFB0B8 }, { 0x121216, 0x2C2C33, 0x55555F, 0x9A9AA6 } },
            { { 0x3C3C48, 0x9A9AAC, 0xD9D9E6, 0xFFFFFF }, { 0x2C1A4A, 0x7A4EC2, 0xB48CFF, 0xE8DCFF }, { 0x5A1E3C, 0xC4507F, 0xF09AB8, 0xFFE0EC } },
            { { 0x0C1838, 0x1F4A96, 0x4E8AE0, 0xA8D0FF }, { 0x3A2A00, 0xC99A10, 0xFFD84A, 0xFFF4C0 }, { 0x5A4400, 0xD1A514, 0xFFE066, 0xFFF8D6 } },
            { { 0x3A0E06, 0xA8321A, 0xE8673A, 0xFFC09A }, { 0x4A2A00, 0xE08A10, 0xFFC04A, 0xFFE8B8 }, { 0x1A3A1E, 0x3F8A4A, 0x86C98F, 0xDFF5E2 } },
            { { 0x0E3A34, 0x2A8A7A, 0x6AD1BC, 0xD0FFF4 }, { 0x3A0E3A, 0xA8329E, 0xEC7AE0, 0xFFD4FA }, { 0x3A1E4A, 0x7A4AA8, 0xB88AE8, 0xEFE0FF } },
            { null, { 0x0A1A4A, 0x1F45B8, 0x5C86F0, 0xD8E4FF }, ROJO },
            { null, { 0x0E3A1A, 0x1F8A3C, 0x5CD17A, 0xE0FFE8 }, ROJO },
            { NEGRO, { 0x2C0E4A, 0x7A2CC2, 0xB46CFF, 0xEAD8FF }, { 0x5A2800, 0xD1600E, 0xFF9A3C, 0xFFE2C4 } },
    };
    // brillo (×1000) más oscuro y más claro de cada zona en la hoja original
    private static final int[] LO = { 16144, 23825, 75750 }, HI = { 150040, 141556, 207180 };

    private AiriLooks() { }

    static String nombre(int v) { return v == FECHA ? "Según la fecha" : NOMBRES[v >= 0 && v < NOMBRES.length ? v : 0]; }

    /** El look que toca hoy: «según la fecha» se viste para las fiestas y el resto del año va original. */
    static int hoy(int v) {
        if (v != FECHA) return v >= 0 && v < ESTILOS.length ? v : ORIGINAL;
        Calendar k = Calendar.getInstance();
        int d = k.get(Calendar.DAY_OF_MONTH), m = k.get(Calendar.MONTH) + 1;
        return m == 9 && d >= 15 && d <= 20 ? PATRIA : m == 12 && d >= 8 && d <= 26 ? NAVIDAD : m == 10 && d >= 25 ? HALLOWEEN : ORIGINAL;
    }

    /** La hoja entera (la tele). Fuera del hilo principal. */
    static Bitmap hoja(Context c, int look) throws Exception {
        try (InputStream in = c.getAssets().open("airi.webp")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false; o.inMutable = look > 0;
            return pintar(c, BitmapFactory.decodeStream(in, null, o), 0, look);
        }
    }

    /** Una sola fila de la hoja (el celular, donde Airi va chica): 1,2 MB en vez de 14. Fuera del hilo principal. */
    static Bitmap fila(Context c, int fila, int look) throws Exception {
        BitmapRegionDecoder d;
        try (InputStream in = c.getAssets().open("airi.webp")) { d = BitmapRegionDecoder.newInstance(in, false); }
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false; o.inMutable = look > 0;
            Bitmap b = d.decodeRegion(new Rect(0, fila * Airi.CH, d.getWidth(), (fila + 1) * Airi.CH), o);
            if (look > 0 && b != null && !b.isMutable()) b = b.copy(Bitmap.Config.ARGB_8888, true);
            return pintar(c, b, fila, look);
        } finally { d.recycle(); }
    }

    /** Cambia los colores en el lugar. Si algo falla, Airi queda como se alcanzó a pintar: nunca sin Airi. */
    private static Bitmap pintar(Context c, Bitmap b, int fila0, int look) {
        if (b == null || look <= 0 || look >= ESTILOS.length || !b.isMutable()) return b;
        int[][] tabla = new int[3][];
        for (int z = 0; z < 3; z++) if (ESTILOS[look][z] != null) tabla[z] = degradado(ESTILOS[look][z]);
        final int w = b.getWidth(), h = b.getHeight(), alto = Airi.CH;
        try (DataInputStream m = new DataInputStream(new InflaterInputStream(c.getAssets().open("airi_mask.bin")))) {
            byte[] zona = new byte[w * alto]; int[] px = new int[w * alto];
            for (int i = 0; i < fila0; i++) m.readFully(zona);
            for (int y = 0; y + alto <= h; y += alto) {
                m.readFully(zona);
                b.getPixels(px, 0, w, 0, y, w, alto);
                for (int i = 0; i < px.length; i++) {
                    int z = zona[i] - 1, p = px[i];
                    if (z < 0 || z > 2 || tabla[z] == null || p >>> 24 == 0) continue;
                    int luz = ((p >> 16) & 255) * 299 + ((p >> 8) & 255) * 587 + (p & 255) * 114;
                    px[i] = (p & 0xFF000000) | tabla[z][Math.max(0, Math.min(255, (luz - LO[z]) * 255 / (HI[z] - LO[z])))];
                }
                b.setPixels(px, 0, w, 0, y, w, alto);
            }
        } catch (Exception e) { android.util.Log.w("MochiPlayer", "look de Airi: " + e.getClass().getSimpleName()); }
        return b;
    }

    private static int[] degradado(int[] s) {
        int[] l = new int[256];
        for (int i = 0; i < 256; i++) {
            float t = i / 255f * (s.length - 1); int a = Math.min((int) t, s.length - 2); float f = t - a; int c = 0;
            for (int k = 16; k >= 0; k -= 8) c |= (int) (((s[a] >> k) & 255) * (1 - f) + ((s[a + 1] >> k) & 255) * f) << k;
            l[i] = c;
        }
        return l;
    }
}
