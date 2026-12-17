package com.mochi.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;

import java.io.DataInputStream;
import java.io.InputStream;
import java.util.zip.InflaterInputStream;

/**
 * Looks de Airi: cambia el color del pelo, las mechas y el polerón sobre la misma hoja de animaciones.
 * No guarda hojas extra: res/raw/airi_mask.bin dice qué es cada píxel (0 nada, 1 pelo, 2 mechas, 3 polerón)
 * y cada look es un degradado de 4 colores (sombra → luz) por zona. La hoja se recolorea en su lugar,
 * por franjas, así que gastar memoria extra es solo ~3 MB mientras se cambia.
 */
public class AiriLook {
    /** Modos automáticos (valores negativos de la preferencia «look»). */
    public static final int SURPRISE = -1;   // cada día (antes «Sorpresa»)
    public static final int RANDOM = -2;     // cada vez que se abre el panel
    public static final int HOURLY = -3;     // cada hora
    public static final int WEATHER = -4;    // según el clima de ahora
    static final int[] AUTO = {SURPRISE, RANDOM, HOURLY, WEATHER};
    /** Los 8 looks de diario (sin los de fiestas). */
    static final int DAILY = 8;

    static final String[] NAMES = {"Original", "Sakura", "Rubia", "Noche", "Plateada", "Océano", "Pelirroja", "Menta",
            "Fiestas Patrias", "Navidad", "Halloween"};
    static final String[] DESC = {"castaño y lila", "rosado y menta", "dorado y celeste", "negro y rojo", "plateado y rosado",
            "azul y amarillo", "cobrizo y verde", "verde agua y lila", "rojo, azul y blanco", "rojo y verde", "negro, morado y naranja"};
    static final int PATRIA = 8, NAVIDAD = 9, HALLOWEEN = 10;

    // {pelo, mechas, polerón}: 4 colores cada uno, de la sombra a la luz (null = sin cambio)
    static final int[][][] STYLES = {
            {null, null, null}, // Original
            {{0x4A1A2E, 0xC25A84, 0xF29BBB, 0xFFE0EC}, {0x2A2A3A, 0x8D8FB0, 0xE8EAF8, 0xFFFFFF}, {0x3D5E52, 0x7FB8A3, 0xBFE8D6, 0xEFFFF8}}, // Sakura
            {{0x4A2A0E, 0xC48A32, 0xF2CF78, 0xFFF5D6}, {0x4A1030, 0xC2457F, 0xFF8EC0, 0xFFD2E6}, {0x1E3A66, 0x4A7CC4, 0x9CC2F2, 0xE3F0FF}}, // Rubia
            {{0x0B0B12, 0x24242F, 0x4A4A5C, 0x8D8DA6}, {0x3A0710, 0xA3172C, 0xFF4A5C, 0xFFB0B8}, {0x121216, 0x2C2C33, 0x55555F, 0x9A9AA6}}, // Noche
            {{0x3C3C48, 0x9A9AAC, 0xD9D9E6, 0xFFFFFF}, {0x2C1A4A, 0x7A4EC2, 0xB48CFF, 0xE8DCFF}, {0x5A1E3C, 0xC4507F, 0xF09AB8, 0xFFE0EC}}, // Plateada
            {{0x0C1838, 0x1F4A96, 0x4E8AE0, 0xA8D0FF}, {0x3A2A00, 0xC99A10, 0xFFD84A, 0xFFF4C0}, {0x5A4400, 0xD1A514, 0xFFE066, 0xFFF8D6}}, // Océano
            {{0x3A0E06, 0xA8321A, 0xE8673A, 0xFFC09A}, {0x4A2A00, 0xE08A10, 0xFFC04A, 0xFFE8B8}, {0x1A3A1E, 0x3F8A4A, 0x86C98F, 0xDFF5E2}}, // Pelirroja
            {{0x0E3A34, 0x2A8A7A, 0x6AD1BC, 0xD0FFF4}, {0x3A0E3A, 0xA8329E, 0xEC7AE0, 0xFFD4FA}, {0x3A1E4A, 0x7A4AA8, 0xB88AE8, 0xEFE0FF}}, // Menta
            {null, {0x0A1A4A, 0x1F45B8, 0x5C86F0, 0xD8E4FF}, {0x4A0610, 0xA8101E, 0xE0303C, 0xFF9AA0}}, // Fiestas Patrias
            {null, {0x0E3A1A, 0x1F8A3C, 0x5CD17A, 0xE0FFE8}, {0x4A0610, 0xA8101E, 0xE0303C, 0xFF9AA0}}, // Navidad
            {{0x0B0B12, 0x24242F, 0x4A4A5C, 0x8D8DA6}, {0x2C0E4A, 0x7A2CC2, 0xB46CFF, 0xEAD8FF}, {0x5A2800, 0xD1600E, 0xFF9A3C, 0xFFE2C4}}, // Halloween
    };

    // brillo (×1000) más oscuro y más claro de cada zona en la hoja original: pelo, mechas, polerón
    static final int[] LO = {16144, 23825, 75750}, HI = {150040, 141556, 207180};

    // ------------------------------------------------------------------ preferencia

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("airi", Context.MODE_PRIVATE); }

    /** Lo elegido en el menú: un look fijo o SURPRISE. */
    static int chosen(Context c) { return prefs(c).getInt("look", 0); }

    static void choose(Context c, int v) { prefs(c).edit().putInt("look", v).apply(); }

    static boolean auto(int v) { return v == SURPRISE || v == RANDOM || v == HOURLY || v == WEATHER; }

    /** El look que toca ahora según lo elegido (en los modos automáticos se disfraza en las fiestas). */
    static int today(Context c) {
        int v = chosen(c);
        if (!auto(v)) return v >= 0 && v < STYLES.length ? v : 0;
        java.util.Calendar k = java.util.Calendar.getInstance();
        int d = k.get(java.util.Calendar.DAY_OF_MONTH), m = k.get(java.util.Calendar.MONTH) + 1;
        if (m == 9 && d >= 17 && d <= 20) return PATRIA;
        if (m == 12 && d >= 20 && d <= 26) return NAVIDAD;
        if (m == 10 && d >= 29) return HALLOWEEN;
        // los 8 looks de diario, barajados para no seguir siempre el mismo orden
        int[] mix = {3, 6, 1, 5, 0, 7, 2, 4};
        if (v == RANDOM) {
            int r = prefs(c).getInt("rand", -1);
            return r >= 0 && r < DAILY ? r : 0;
        }
        if (v == WEATHER) {
            int w = byWeather(c);
            if (w >= 0) return w;
            // sin datos del clima todavía: como «cada día»
        }
        int day = k.get(java.util.Calendar.YEAR) * 400 + k.get(java.util.Calendar.DAY_OF_YEAR);
        if (v == HOURLY) {
            int hr = day * 24 + k.get(java.util.Calendar.HOUR_OF_DAY);
            return mix[(hr * 5 + hr / 8) % 8];
        }
        return mix[(day * 5 + day / 8) % 8];
    }

    /** Modo aleatorio: sortea un look nuevo (distinto del que tiene puesto). Se llama al abrir el panel. */
    static void reroll(Context c, int current) {
        java.util.Random r = new java.util.Random();
        int n;
        do { n = r.nextInt(DAILY); } while (n == current && DAILY > 1);
        prefs(c).edit().putInt("rand", n).apply();
    }

    /** Clima guardado (sin internet; lo que ya bajó el panel). null si todavía no hay. */
    static Weather.Data weather(Context c) {
        try { return Weather.load(c, false); } catch (Throwable e) { return null; }
    }

    /**
     * Look según el clima de ahora:
     * despejado y caluroso → Pelirroja (≥ 29°) o Rubia (≥ 22°); despejado → Sakura; nublado → Menta;
     * niebla o nieve → Plateada; lluvia → Océano; tormenta o noche despejada/nublada → Noche.
     */
    static int byWeather(Context c) {
        Weather.Data w = weather(c);
        if (w == null) return -1;
        int code = w.code;
        if (code >= 95) return 3;                                  // tormenta → Noche
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return 5;  // lluvia → Océano
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return 4;    // nieve → Plateada
        if (code == 45 || code == 48) return 4;                    // niebla → Plateada
        if (!w.day) return 3;                                      // noche → Noche
        if (code <= 1) return w.temp >= 29 ? 6 : w.temp >= 22 ? 2 : 1;  // sol → Pelirroja / Rubia / Sakura
        return 7;                                                  // nublado → Menta
    }

    static String label(int v) {
        if (v == SURPRISE) return "Cada día";
        if (v == RANDOM) return "Aleatorio";
        if (v == HOURLY) return "Cada hora";
        if (v == WEATHER) return "Según el clima";
        return NAMES[Math.max(0, Math.min(NAMES.length - 1, v))];
    }

    static String sub(Context c, int v) {
        if (v == SURPRISE) return "Cambia cada día · hoy: " + NAMES[today(c)];
        if (v == RANDOM) return "Cambia cada vez que abres el panel · ahora: " + NAMES[today(c)];
        if (v == HOURLY) return "Cambia cada hora · ahora: " + NAMES[today(c)];
        if (v == WEATHER) {
            Weather.Data w = weather(c);
            if (w == null) return "Según el clima (aún sin datos) · hoy: " + NAMES[today(c)];
            return "Según el clima · " + Weather.emoji(w.code, w.day) + " " + Math.round(w.temp) + "° → " + NAMES[today(c)];
        }
        return DESC[Math.max(0, Math.min(DESC.length - 1, v))];
    }

    /** Siguiente opción del menú: Original → … → Halloween → Cada día → Aleatorio → Cada hora → Según el clima → Original. */
    static int next(int v) {
        for (int i = 0; i < AUTO.length; i++) if (AUTO[i] == v) return i + 1 < AUTO.length ? AUTO[i + 1] : 0;
        return v + 1 >= STYLES.length ? AUTO[0] : v + 1;
    }

    // ------------------------------------------------------------------ pintar

    static int[][] luts(int style) {
        int[][] s = STYLES[style];
        int[][] out = new int[3][];
        for (int z = 0; z < 3; z++) {
            int[] st = s[z];
            if (st == null) continue;
            int[] l = new int[256];
            int n = st.length;
            for (int i = 0; i < 256; i++) {
                float t = i / 255f * (n - 1);
                int a = Math.min((int) t, n - 2);
                float f = t - a;
                int c0 = st[a], c1 = st[a + 1];
                int r = (int) (((c0 >> 16) & 255) * (1 - f) + ((c1 >> 16) & 255) * f);
                int g = (int) (((c0 >> 8) & 255) * (1 - f) + ((c1 >> 8) & 255) * f);
                int b = (int) ((c0 & 255) * (1 - f) + (c1 & 255) * f);
                l[i] = (r << 16) | (g << 8) | b;
            }
            out[z] = l;
        }
        return out;
    }

    static boolean identity(int style) {
        int[][] s = STYLES[style];
        return s[0] == null && s[1] == null && s[2] == null;
    }

    /** Decodifica la hoja ya con el look puesto (para el arranque). Corre en segundo plano. */
    static Bitmap decode(Context c, int style) throws Exception {
        InputStream in = c.getResources().openRawResource(R.raw.airi);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inMutable = true;
        Bitmap bm = BitmapFactory.decodeStream(in, null, o);
        in.close();
        if (bm != null && style > 0 && style < STYLES.length && !identity(style)) paint(c, bm, style, null, null, null);
        return bm;
    }

    interface Band { void write(int y, int h, int[] px); }

    /**
     * Pinta el look sobre «target». Si «fromOriginal» es true, los colores de partida se leen de la hoja
     * original del APK (para cambiar de un look a otro); si no, de la propia hoja (recién decodificada).
     * Si «sink» no es null, cada franja se entrega ahí (para escribirla en el hilo principal).
     */
    static void paint(Context c, Bitmap target, int style, BitmapRegionDecoder original, Bitmap originalFull, Band sink) throws Exception {
        final int W = target.getWidth(), H = target.getHeight();
        final int band = Math.max(1, H / 11);
        int[][] lut = luts(style);
        boolean none = identity(style);
        DataInputStream mask = new DataInputStream(new InflaterInputStream(c.getResources().openRawResource(R.raw.airi_mask), new java.util.zip.Inflater(), 32768));
        byte[] m = new byte[W * band];
        try {
            for (int y = 0; y < H; y += band) {
                int h = Math.min(band, H - y);
                int[] px = new int[W * h];
                if (original != null) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inScaled = false;
                    Bitmap src = original.decodeRegion(new Rect(0, y, W, y + h), o);
                    src.getPixels(px, 0, W, 0, 0, W, h);
                    src.recycle();
                } else if (originalFull != null) {
                    originalFull.getPixels(px, 0, W, 0, y, W, h);
                } else {
                    target.getPixels(px, 0, W, 0, y, W, h);
                }
                mask.readFully(m, 0, W * h);
                if (!none) {
                    for (int i = 0, n = W * h; i < n; i++) {
                        int z = m[i];
                        if (z <= 0 || z > 3) continue;
                        int[] l = lut[z - 1];
                        if (l == null) continue;
                        int p = px[i];
                        int a = p >>> 24;
                        if (a == 0) continue;
                        int lum = ((p >> 16) & 255) * 299 + ((p >> 8) & 255) * 587 + (p & 255) * 114;
                        int k = (lum - LO[z - 1]) * 255 / (HI[z - 1] - LO[z - 1]);
                        if (k < 0) k = 0; else if (k > 255) k = 255;
                        px[i] = (a << 24) | l[k];
                    }
                }
                if (sink != null) sink.write(y, h, px);
                else target.setPixels(px, 0, W, 0, y, W, h);
            }
        } finally {
            mask.close();
        }
    }

    // ------------------------------------------------------------------ cambiar en caliente

    static volatile boolean busy;
    static volatile int applied = -2;

    /**
     * Cambia el look de la hoja que Airi ya tiene en memoria, sin duplicarla.
     * Las franjas se escriben en el hilo principal (ahí se dibuja) y al final se llama a «done».
     */
    static void apply(final Context c, final Bitmap target, final int style, final Runnable done) {
        if (busy || target == null || target.isRecycled() || !target.isMutable()) { if (done != null) done.run(); return; }
        busy = true;
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override public void run() {
                BitmapRegionDecoder dec = null;
                Bitmap full = null;
                boolean ok = false;
                try {
                    Band sink = new Band() {
                        public void write(final int y, final int h, final int[] px) {
                            final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
                            main.post(new Runnable() {
                                public void run() {
                                    try { if (!target.isRecycled()) target.setPixels(px, 0, target.getWidth(), 0, y, target.getWidth(), h); }
                                    catch (Throwable ignored) { }
                                    l.countDown();
                                }
                            });
                            try { l.await(); } catch (InterruptedException ignored) { }
                        }
                    };
                    try {
                        InputStream in = c.getResources().openRawResource(R.raw.airi);
                        dec = BitmapRegionDecoder.newInstance(in, false);
                        in.close();
                    } catch (Throwable e) { dec = null; }
                    if (dec == null) {
                        // sin decodificador por partes: se lee la hoja original entera una vez (más memoria, solo por un momento)
                        InputStream in = c.getResources().openRawResource(R.raw.airi);
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inScaled = false;
                        full = BitmapFactory.decodeStream(in, null, o);
                        in.close();
                    }
                    paint(c, target, style, dec, full, sink);
                    ok = true;
                } catch (Throwable ignored) {
                } finally {
                    if (dec != null) dec.recycle();
                    if (full != null) full.recycle();
                    busy = false;
                    final boolean done2 = ok;
                    main.post(new Runnable() { public void run() { if (done2) applied = style; if (done != null) done.run(); } });
                }
            }
        }, "airi-look").start();
    }
}
