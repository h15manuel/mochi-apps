package com.casita.hija;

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
 * Captura con Kick en pantalla: la app de Kick protege su video y «screencap» lo deja como un hueco gris oscuro
 * (píxeles exactamente 16,16,16). Se rellena ese hueco con la miniatura del directo que publica Kick (se renueva
 * cada ~1 min) y se pone un cartel «Vista previa». Lo que está encima del video (controles, chat) se respeta.
 * Si algo falla, se usa la captura normal.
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
            if (slug == null) return null;
            byte[] tb = thumbnail(slug, kick);
            if (tb == null) return null;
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
            int l = w, t = h, r = -1, b = -1, n = 0;
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    if (px[row + x] == HOLE) { n++; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y; }
                }
            }
            long area = (long) (r - l + 1) * (b - t + 1);
            if (r < 0 || n < w * h / 12 || area < (long) w * h / 6 || n < area * 6 / 10) {
                Log.i("CAPTURA", "Kick: no encontré el hueco del video");
                return null;
            }
            for (int i = 0; i < px.length; i++) if (px[i] == HOLE) px[i] = 0;   // el hueco, transparente
            masked = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
            px = null;
            work.recycle(); work = null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            prev = BitmapFactory.decodeByteArray(tb, 0, tb.length, o);
            if (prev == null) return null;
            out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(Color.BLACK);
            Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(prev, null, fitCenter(prev.getWidth(), prev.getHeight(), l, t, r + 1, b + 1), smooth);
            c.drawBitmap(masked, 0, 0, null);
            // cartel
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
            ByteArrayOutputStream bo = new ByteArrayOutputStream(256 * 1024);
            out.compress(Bitmap.CompressFormat.JPEG, 85, bo);
            Log.i("CAPTURA", "Kick: vista previa de " + slug);
            return bo.toByteArray();
        } catch (Throwable e) {
            Log.w("CAPTURA", "Kick: " + e);
            return null;
        } finally {
            for (Bitmap x : new Bitmap[]{shot, work, prev, out, masked}) if (x != null) x.recycle();
        }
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
