package com.mochi.twitch.tele;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Captura con Kick en pantalla: el video de Kick va por la capa de video del chip (decodificador de hardware) y
 * «screencap» lo deja como un hueco gris oscuro (píxeles exactamente 16,16,16). Ese hueco se rellena con un
 * **fotograma real del directo** (desde 2.21): se baja el último trozo de ~2 s del mismo directo (HLS, hasta 720p) y
 * se decodifica su primera imagen, así la captura muestra lo que se ve en ese momento, como con Twitch.
 * Si eso falla, se usa la miniatura que publica Kick (se renueva cada ~1 min) con el cartel «Vista previa».
 * Lo que está encima del video (controles, chat) se respeta. Si todo falla, se usa la captura normal.
 */
final class KickShot {
    private static final int HOLE = 0xFF101010;     // 16,16,16
    /** Miniatura por canal: [bytes, hora]. Una sola entrada chica, se reemplaza. */
    private static String thumbSlug;
    private static byte[] thumb;
    private static long thumbAt;

    private KickShot() { }

    /** Devuelve un JPEG con la vista previa de Kick, o null para usar la captura normal. */
    static byte[] compose(Device d, Kick kick, Store store, byte[] screen, int maxW) {
        Bitmap shot = null, work = null, prev = null, out = null, masked = null;
        try {
            String pkg = d.kickPkg();
            String slug = channel(pkg, store);
            if (slug == null) { Log.i("CAPTURA", "Kick: no sé qué canal está abierto; captura normal"); return null; }
            shot = BitmapFactory.decodeByteArray(screen, 0, screen.length);
            if (shot == null) return null;
            // se trabaja a ≤ maxW de ancho, sin suavizar (así el gris del hueco queda exacto)
            int w = shot.getWidth(), h = shot.getHeight();
            if (w > maxW) {
                work = Bitmap.createScaledBitmap(shot, maxW, Math.round(h * maxW / (float) w), false);
                shot.recycle(); shot = null;
            } else { work = shot; shot = null; }
            w = work.getWidth(); h = work.getHeight();
            int[] px = new int[w * h];
            work.getPixels(px, 0, w, 0, 0, w, h);
            // El hueco es el color oscuro que más se repite: 16,16,16 cuando el decodificador entrega imágenes vacías,
            // o el fondo de la app (p. ej. 7,8,9) cuando el video va entero por la capa del chip y no deja nada.
            int hole = HOLE;
            {
                HashMap<Integer, int[]> count = new HashMap<>();
                int top = 0, topC = 0;
                for (int y = 0; y < h; y += 4) {
                    int row = y * w;
                    for (int x = 0; x < w; x += 4) {
                        int[] k = count.get(px[row + x]);
                        if (k == null) { k = new int[1]; count.put(px[row + x], k); }
                        if (++k[0] > topC) { topC = k[0]; top = px[row + x]; }
                    }
                }
                if (topC > 0 && Color.red(top) <= 24 && Color.green(top) <= 24 && Color.blue(top) <= 24) hole = top;
            }
            int l = w, t = h, r = -1, b = -1, n = 0;
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    if (px[row + x] == hole) { n++; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y; }
                }
            }
            long area = (long) (r - l + 1) * (b - t + 1);
            if (r < 0 || n < w * h / 12 || area < (long) w * h / 6 || n < area * 6 / 10) {
                Log.i("CAPTURA", "Kick: no encontré el hueco del video (color " + Color.red(hole) + "," + Color.green(hole) + "," + Color.blue(hole) + ", " + (n * 100L / (w * h)) + "% de la pantalla)");
                return null;
            }
            for (int i = 0; i < px.length; i++) if (px[i] == hole) px[i] = 0;   // el hueco, transparente
            masked = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
            px = null;
            work.recycle(); work = null;
            prev = frame(slug);
            boolean real = prev != null;
            if (!real) {
                byte[] tb = thumbnail(slug, kick);
                if (tb == null) return null;
                prev = BitmapFactory.decodeByteArray(tb, 0, tb.length);
                if (prev == null) return null;
            }
            out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(Color.BLACK);
            Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(prev, null, fitCenter(prev.getWidth(), prev.getHeight(), l, t, r + 1, b + 1), smooth);
            c.drawBitmap(masked, 0, 0, null);
            // cartel (solo si es la miniatura: el fotograma del directo no lo necesita)
            if (!real) {
            boolean sound = d.playing(pkg);
            String label = "Vista previa (~1 min) · " + (sound ? "🔊" : "🔇");
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(Color.WHITE);
            tp.setTextSize(Math.max(14f, (b - t) / 22f));
            float pad = tp.getTextSize() * .55f;
            float tw = tp.measureText(label);
            RectF box = new RectF(l + pad, t + pad, l + pad + tw + pad * 2, t + pad + tp.getTextSize() + pad * 1.6f);
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(0xB3000000);
            c.drawRoundRect(box, box.height() / 2, box.height() / 2, bg);
            c.drawText(label, box.left + pad, box.bottom - pad * 1.05f, tp);
            }
            ByteArrayOutputStream bo = new ByteArrayOutputStream(256 * 1024);
            out.compress(Bitmap.CompressFormat.JPEG, 85, bo);
            Log.i("CAPTURA", "Kick: " + (real ? "fotograma del directo de " : "vista previa de ") + slug);
            return bo.toByteArray();
        } catch (Throwable e) {
            Log.w("CAPTURA", "Kick: " + e);
            return null;
        } finally {
            for (Bitmap x : new Bitmap[]{shot, work, prev, out, masked}) if (x != null) x.recycle();
        }
    }

    // ── fotograma real del directo ──
    private static final String HLS_HOST = "https://[a-z0-9.-]+\\.live-video\\.net/.*";

    /**
     * Una imagen del directo tal como sale ahora: último trozo del HLS (hasta 720p, ~1 MB) y su primer fotograma.
     * Todo en memoria y se suelta al terminar. null si algo no sale (se usa la miniatura).
     */
    private static Bitmap frame(String slug) {
        long t0 = android.os.SystemClock.elapsedRealtime();
        android.media.MediaMetadataRetriever mr = null;
        try {
            Map<String, String> h = new HashMap<>();
            h.put("Accept", "application/json");
            h.put("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36");
            JSONObject data = Net.json("GET", "https://kick.com/api/v2/channels/" + slug + "/livestream", h, null, null, 10000).optJSONObject("data");
            String master = data == null ? "" : data.optString("playback_url");
            if (!master.matches(HLS_HOST)) return null;
            String variant = variant(new String(Net.raw("GET", master, null, null, null, 10000), "UTF-8"), master);
            if (variant == null) return null;
            String seg = lastSegment(new String(Net.raw("GET", variant, null, null, null, 10000), "UTF-8"), variant);
            if (seg == null) return null;
            byte[] ts = Net.raw("GET", seg, null, null, null, 15000);
            if (ts.length < 20_000 || ts.length > 6_000_000) { Log.w("CAPTURA", "Kick directo: trozo de " + ts.length + " bytes"); return null; }
            mr = new android.media.MediaMetadataRetriever();
            mr.setDataSource(new Mem(ts));
            Bitmap b = mr.getFrameAtTime();
            String how = "predeterminado";
            if (b == null) { b = mr.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_NEXT_SYNC); how = "primer fotograma clave"; }
            if (b == null) { Log.w("CAPTURA", "Kick directo: no pude decodificar el trozo (" + (ts.length >> 10) + " kB)"); return null; }
            Log.i("CAPTURA", "Kick directo: " + b.getWidth() + "x" + b.getHeight() + " de un trozo de " + (ts.length >> 10) + " kB en "
                    + (android.os.SystemClock.elapsedRealtime() - t0) + " ms (" + how + ")");
            return b;
        } catch (Throwable e) {
            Log.w("CAPTURA", "Kick directo: " + e);
            return null;
        } finally {
            if (mr != null) try { mr.release(); } catch (Throwable ignored) { }
        }
    }

    /** De la lista maestra, la calidad más alta que no pase de 720 de alto (o la más chica si todas pasan). */
    private static String variant(String m3u8, String base) throws Exception {
        String best = null, small = null;
        int bestH = -1, smallH = Integer.MAX_VALUE, h = 0;
        boolean inf = false;
        for (String line : m3u8.split("\n")) {
            line = line.trim();
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("RESOLUTION=\\d+x(\\d+)").matcher(line);
                h = m.find() ? Integer.parseInt(m.group(1)) : 0;
                inf = true;
            } else if (inf && !line.isEmpty() && !line.startsWith("#")) {
                inf = false;
                String u = new java.net.URL(new java.net.URL(base), line).toString();
                if (!u.matches(HLS_HOST)) continue;
                if (h <= 720 && h > bestH) { bestH = h; best = u; }
                if (h < smallH) { smallH = h; small = u; }
            }
        }
        return best != null ? best : small;
    }

    /** El último trozo completo de la lista (los «PREFETCH» todavía no terminaron). */
    private static String lastSegment(String m3u8, String base) throws Exception {
        String last = null;
        for (String line : m3u8.split("\n")) {
            line = line.trim();
            if (!line.isEmpty() && !line.startsWith("#")) last = line;
        }
        if (last == null) return null;
        String u = new java.net.URL(new java.net.URL(base), last).toString();
        return u.matches(HLS_HOST) ? u : null;
    }

    /** El trozo en memoria, para el decodificador (sin archivos). */
    private static final class Mem extends android.media.MediaDataSource {
        private final byte[] d;
        Mem(byte[] d) { this.d = d; }
        @Override public int readAt(long pos, byte[] buf, int off, int size) {
            if (pos >= d.length) return -1;
            int n = (int) Math.min(size, d.length - pos);
            System.arraycopy(d, (int) pos, buf, off, n);
            return n;
        }
        @Override public long getSize() { return d.length; }
        @Override public void close() { }
    }

    private static Rect fitCenter(int sw, int sh, int l, int t, int r, int b) {
        float s = Math.min((r - l) / (float) sw, (b - t) / (float) sh);
        int dw = Math.round(sw * s), dh = Math.round(sh * s);
        int x = l + (r - l - dw) / 2, y = t + (b - t - dh) / 2;
        return new Rect(x, y, x + dw, y + dh);
    }

    /** Qué canal muestra la app de Kick: lo último que pidió la app (registro), o el que abrió la Hija. */
    private static String chanCache;
    private static long chanAt;

    /** Igual que [channel] pero recordado 20 s (el estado se pide seguido). */
    static synchronized String channelCached(String pkg, Store store) {
        if (chanCache != null && System.currentTimeMillis() - chanAt < 20_000) return chanCache;
        chanCache = channel(pkg, store);
        chanAt = System.currentTimeMillis();
        return chanCache;
    }

    /**
     * Qué canal pidió la app de Kick DESPUÉS de [sinceMs] (según su registro), o null si todavía no pidió ninguno.
     * Sirve para comprobar que Kick abrió el canal pedido y no su inicio u otro directo que se reproduce solo.
     */
    static String channelSince(String pkg, long sinceMs, String want) {
        String t = new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US).format(new java.util.Date(sinceMs));
        String q = Shell.run("p=$(pidof " + Shell.q(pkg) + "); [ -n \"$p\" ] && logcat -d -T " + Shell.q(t) + " --pid=$p 2>/dev/null"
                + " | grep -oE 'api/v[12]/channels/[A-Za-z0-9_-]+/(livestream|info)' | tail -n 20", 12).text();
        String found = null;
        for (String line : q.split("\n")) {
            String[] parts = line.trim().split("/");
            if (parts.length >= 4 && !parts[3].matches("\\d+") && Kick.CHANNEL.matcher(parts[3]).matches()) {
                found = parts[3];
                // si pidió el canal buscado alguna vez, alcanza (el reproductor también consulta otros canales sugeridos)
                if (found.equalsIgnoreCase(want)) return want.toLowerCase();
            }
        }
        return found == null ? null : found.toLowerCase();
    }

    static String channel(String pkg, Store store) {
        String q = Shell.run("p=$(pidof " + Shell.q(pkg) + "); [ -n \"$p\" ] && logcat -d -t 6000 --pid=$p 2>/dev/null"
                + " | grep -oE 'api/v[12]/channels/[A-Za-z0-9_-]+/(livestream|info)' | tail -n 20", 12).text();
        String found = null;
        for (String line : q.split("\n")) {
            String[] parts = line.trim().split("/");
            if (parts.length >= 4) {
                String s = parts[3];
                if (!s.matches("\\d+") && Kick.CHANNEL.matcher(s).matches()) found = s;
            }
        }
        if (found != null) return found.toLowerCase();
        String s = store.st.optString("kick_confirmed", "");
        if (s.isEmpty()) s = store.st.optString("kick_last_channel", "");
        return s.isEmpty() ? null : s.toLowerCase();
    }

    /** Miniatura del directo (Kick la renueva cada ~60-90 s): se guarda 45 s para no bajarla en cada captura. */
    private static synchronized byte[] thumbnail(String slug, Kick kick) {
        if (slug.equals(thumbSlug) && thumb != null && System.currentTimeMillis() - thumbAt < 45_000) return thumb;
        String url = null;
        try {
            Map<String, String> h = new HashMap<>();
            h.put("Accept", "application/json");
            h.put("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36");
            JSONObject j = Net.json("GET", "https://kick.com/api/v2/channels/" + slug + "/livestream", h, null, null, 10000);
            JSONObject data = j.optJSONObject("data");
            JSONObject th = data == null ? null : data.optJSONObject("thumbnail");
            if (th != null) url = pick(th.optString("srcset"), th.optString("src", th.optString("url")));
        } catch (Exception e) { Log.w("CAPTURA", "Kick miniatura: " + e.getMessage()); }
        if (url == null && kick.hasKeys()) {
            try { url = kick.thumbnailUrl(slug); } catch (Exception ignored) { }
        }
        if (url == null || !url.matches("https://[a-z0-9.-]+\\.kick\\.com/.*")) return null;
        try {
            byte[] img = Net.raw("GET", url, null, null, null, 12000);
            if (img == null || img.length < 1000 || img.length > 3_000_000) return null;
            thumbSlug = slug; thumb = img; thumbAt = System.currentTimeMillis();
            return img;
        } catch (Exception e) { Log.w("CAPTURA", "Kick miniatura: " + e.getMessage()); return null; }
    }

    /** De «url 480w, url 1080w…» elige la de 1080 (o la más grande), sin «?versionId». */
    private static String pick(String srcset, String src) {
        String best = null;
        int bestW = -1;
        for (String part : srcset.split(",")) {
            String[] x = part.trim().split("\\s+");
            if (x.length == 0 || !x[0].startsWith("https://")) continue;
            int wv = 0;
            if (x.length > 1) try { wv = Integer.parseInt(x[1].replaceAll("\\D", "")); } catch (Exception ignored) { }
            if (x[0].contains("1080")) { wv = 100_000; }
            if (wv > bestW) { bestW = wv; best = x[0]; }
        }
        if (best == null && src.startsWith("https://")) best = src;
        if (best == null) return null;
        int q = best.indexOf('?');
        return q > 0 ? best.substring(0, q) : best;
    }
}
