package com.casita.player;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * Empareja cada película de la cartelera de Muvix con TMDB para usar sus carátulas y fondos (más rápidos y de mejor
 * calidad) y su nota y sinopsis. Lo encontrado (o no encontrado) queda guardado: cada título se busca una sola vez
 * (los no encontrados se vuelven a probar a los 3 días).
 */
final class MuvixTmdb {
    private MuvixTmdb() { }

    static final long RETRY_MISS = 3 * 24 * 3600_000L;
    private static JSONObject map;

    private static File file(Context c) { return new File(c.getCacheDir(), "muvix_tmdb.json"); }

    private static synchronized JSONObject map(Context c) {
        if (map == null) {
            try { File f = file(c); map = f.exists() ? new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8")) : new JSONObject(); }
            catch (Exception e) { map = new JSONObject(); }
        }
        return map;
    }

    private static synchronized void save(Context c) {
        try {
            File tmp = new File(c.getCacheDir(), "muvix_tmdb.tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(map.toString().getBytes("UTF-8")); }
            tmp.renameTo(file(c));
        } catch (Exception ignored) { }
    }

    /** Pone en cada película lo que ya se sabe de TMDB (rápido, sin red). */
    static void apply(Context c, Muvix.Home h) {
        if (h == null) return;
        JSONObject m = map(c);
        for (List<MuvixParse.Film> l : lists(h)) for (MuvixParse.Film f : l) {
            JSONObject o = m.optJSONObject(key(f.title));
            if (o == null || o.optBoolean("x")) continue;
            f.tPoster = o.isNull("p") ? null : o.optString("p", null);
            f.tBackdrop = o.isNull("b") ? null : o.optString("b", null);
            f.tOverview = o.optString("o", null);
            f.tRating = o.optDouble("r", 0);
            f.tId = o.optLong("id", 0);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<MuvixParse.Film>[] lists(Muvix.Home h) { return new List[] { h.now, h.soon }; }

    /** Busca en TMDB los títulos que falten (fuera del hilo principal). true si encontró algo nuevo. */
    static boolean resolve(Context c, Muvix.Home h, Catalog.Tmdb tmdb) {
        if (h == null) return false;
        JSONObject m = map(c);
        boolean found = false, dirty = false;
        Set<String> done = new HashSet<>();
        for (List<MuvixParse.Film> l : lists(h)) for (MuvixParse.Film f : l) {
            String k = key(f.title);
            if (!done.add(k)) continue;
            JSONObject o = m.optJSONObject(k);
            if (o != null && !(o.optBoolean("x") && System.currentTimeMillis() - o.optLong("t") > RETRY_MISS)) continue;
            String[] q = clean(f.title);
            JSONObject best = null;
            try {
                int year = q[1].isEmpty() ? 0 : Integer.parseInt(q[1]);
                for (JSONObject r : tmdb.searchMovie(q[0], year)) if (similar(q[0], r.optString("title")) || similar(q[0], r.optString("original_title"))) { best = r; break; }
            } catch (Exception e) { continue; }   // sin red o TMDB ocupado: se prueba la próxima vez
            try {
                JSONObject v = new JSONObject().put("t", System.currentTimeMillis());
                if (best == null) v.put("x", true);
                else {
                    String p = best.optString("poster_path", ""), b = best.optString("backdrop_path", "");
                    v.put("p", p.isEmpty() || p.equals("null") ? JSONObject.NULL : Catalog.Tmdb.IMG + p)
                     .put("b", b.isEmpty() || b.equals("null") ? JSONObject.NULL : Catalog.Tmdb.BACKDROP + b)
                     .put("o", best.optString("overview", "")).put("r", best.optDouble("vote_average", 0)).put("id", best.optLong("id"));
                    found = true;
                }
                synchronized (MuvixTmdb.class) { m.put(k, v); }
                dirty = true;
            } catch (Exception ignored) { }
        }
        if (dirty) save(c);
        apply(c, h);
        return found;
    }

    static String key(String t) { return norm(t); }

    /** «AVENGERS: DOOMSDAY (INFINITY VISION)» → «AVENGERS: DOOMSDAY»; «DUNA: PARTE 1 (2021)» → [«DUNA: PARTE 1», «2021»]. */
    static String[] clean(String t) {
        String year = "";
        Matcher y = Pattern.compile("\\((\\d{4})\\)").matcher(t);
        if (y.find()) year = y.group(1);
        String s = t.replaceAll("\\([^)]*\\)", " ")
                .replaceAll("(?i)\\b(3D|2D|IMAX|4DX|MX4D|AERA|DOBLADA|SUBTITULADA|PREESTRENO|REESTRENO)\\b", " ")
                .replaceAll("\\s+", " ").trim();
        return new String[] { s.isEmpty() ? t : s, year };
    }

    static String norm(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Mismo título: igual, uno contiene al otro, o comparten al menos la mitad de las palabras. */
    static boolean similar(String a, String b) {
        String x = norm(a), y = norm(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        if (x.equals(y)) return true;
        if (Math.min(x.length(), y.length()) >= 6 && (x.contains(y) || y.contains(x))) return true;
        Set<String> sa = new HashSet<>(java.util.Arrays.asList(x.split(" "))), sb = new HashSet<>(java.util.Arrays.asList(y.split(" ")));
        Set<String> inter = new HashSet<>(sa);
        inter.retainAll(sb);
        return inter.size() * 2 >= Math.max(sa.size(), sb.size());
    }
}
