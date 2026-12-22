package com.mochi.player;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Listas IPTV (M3U): descarga, lectura y guardado de varias listas. */
final class Iptv {
    static final class Ch {
        String name = "", group = "", logo = "", url = "";
        String key; // nombre normalizado para buscar
        String list; // de qué lista guardada viene
        Map<String, String> headers;
    }

    static final Pattern ATTR = Pattern.compile("([a-zA-Z0-9-]+)=\"([^\"]*)\"");

    /** ¿Es una lista de canales (y no una lista HLS de un solo video)? */
    static boolean looksLikeList(String head) {
        return head.contains("#EXTINF") && !head.contains("#EXT-X-TARGETDURATION") && !head.contains("#EXT-X-STREAM-INF")
                && !head.contains("#EXT-X-MEDIA-SEQUENCE");
    }

    /** Con la lista entera ya bajada: ¿son canales y no los trozos de un solo video? */
    static boolean esListaDeCanales(String text) { return text.contains("#EXTINF") && !text.contains("#EXT-X-TARGETDURATION") && !text.contains("#EXT-X-STREAM-INF"); }

    static List<Ch> parse(String text) {
        List<Ch> out = new ArrayList<>();
        Ch cur = null;
        for (String raw : text.split("\n")) {
            String l = raw.trim();
            if (l.isEmpty()) continue;
            if (l.startsWith("#EXTINF")) {
                cur = new Ch();
                Matcher m = ATTR.matcher(l);
                int lastAttr = 0;
                while (m.find()) {
                    String k = m.group(1).toLowerCase();
                    if (k.equals("group-title")) cur.group = m.group(2).trim();
                    else if (k.equals("tvg-logo")) cur.logo = m.group(2).trim();
                    else if (k.equals("tvg-name") && cur.name.isEmpty()) cur.name = m.group(2).trim();
                    lastAttr = m.end();
                }
                int comma = l.indexOf(',', lastAttr);
                if (comma >= 0 && comma + 1 < l.length()) cur.name = l.substring(comma + 1).trim();
            } else if (l.startsWith("#EXTGRP:")) {
                if (cur != null && cur.group.isEmpty()) cur.group = l.substring(8).trim();
            } else if (l.startsWith("#EXTVLCOPT:")) {
                if (cur == null) continue;
                String o = l.substring(11);
                int eq = o.indexOf('=');
                if (eq < 0) continue;
                String k = o.substring(0, eq).trim().toLowerCase(), v = o.substring(eq + 1).trim();
                if (cur.headers == null) cur.headers = new LinkedHashMap<>();
                if (k.equals("http-user-agent")) cur.headers.put("User-Agent", v);
                else if (k.equals("http-referrer") || k.equals("http-referer")) cur.headers.put("Referer", v);
                else if (k.equals("http-origin")) cur.headers.put("Origin", v);
            } else if (!l.startsWith("#")) {
                // 4.2 (revisión de seguridad): solo direcciones de red; nada de file://, content:// ni rutas locales
                if (!l.matches("(?i)^(https?|rtsp|rtmps?|ftp|udp|rtp)://.+")) { cur = null; continue; }
                if (cur == null) cur = new Ch();
                cur.url = l;
                if (cur.name.isEmpty()) cur.name = "Canal " + (out.size() + 1);
                if (cur.group.isEmpty()) cur.group = autoGroup(cur.name);
                out.add(cur);
                cur = null;
            }
        }
        return out;
    }

    /** Listas sin grupos: se ordenan solas por el nombre del canal. */
    static String autoGroup(String name) {
        String n = " " + java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase() + " ";
        if (n.matches(".*(deport|sport|futbol|gol |golf|tenis|futsal|rugby|basket|motor|racing|cdo|tnt sports|espn|fox sports).*")) return "Deportes";
        if (n.matches(".*(noticia|news|informa|24 horas|24h|cnn|prensa|diario|periodi|meganoticias|t13).*")) return "Noticias";
        if (n.matches(".*(kids|infantil|nino|cartoon|anime|junior|disney|nick|peque|geek|otaku).*")) return "Infantil y anime";
        if (n.matches(".*(cine|movie|pelicula|series|film|drama|novela|classic|clasico).*")) return "Cine y series";
        if (n.matches(".*(cristo|jesus|iglesia|evangel|catolic|adventista|gospel|dios|biblia|fe tv|esperanza|maria |bendici|pentecost|misionera|alabanza).*")) return "Religión";
        if (n.matches(".*( radio|radio | fm|fm |\\d\\.\\d).*")) return "Radios";
        if (n.matches(".*(music|musica|hits|retro|rock|metal|dance|tropical|ranchera|cumbia|folclor|jazz|pop |latina|rewind|mix).*")) return "Música";
        if (n.matches(".*(cultura|educa|document|ciencia|univers|historia|natura|arte ).*")) return "Cultura";
        return "Variados";
    }

    static String download(String u, Map<String, String> headers) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        try {
            c.setConnectTimeout(12000); c.setReadTimeout(25000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Media.UA);
            if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
            int code = c.getResponseCode();
            if (code >= 400) throw new java.io.IOException("El servidor respondió " + code);
            return read(c.getInputStream(), 40 * 1024 * 1024);
        } finally { c.disconnect(); }
    }

    static String read(InputStream in, int max) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0 && bo.size() < max) bo.write(b, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }

    // ---------- listas guardadas: prefs "lists" = [{n,u,c}] y el texto en files/lists/<hash>.m3u

    static File file(Context c, String u) {
        File d = new File(c.getFilesDir(), "lists");
        d.mkdirs();
        return new File(d, Integer.toHexString(u.hashCode()) + ".m3u");
    }

    static JSONArray saved(SharedPreferences p) {
        try { return new JSONArray(p.getString("lists", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static synchronized void save(Context c, SharedPreferences p, String u, String name, String text, int count) throws Exception {
        // 6.0: primero a un archivo aparte: si se corta a medias, la lista de antes sigue entera
        File f = file(c, u), tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(text.getBytes("UTF-8")); }
        if (!tmp.renameTo(f)) throw new java.io.IOException("No pude guardar la lista");
        JSONArray old = saved(p), neu = new JSONArray();
        String keepName = name;
        for (int i = 0; i < old.length(); i++) if (u.equals(old.getJSONObject(i).optString("u"))) keepName = old.getJSONObject(i).optString("n", name);
        neu.put(new JSONObject().put("u", u).put("n", keepName).put("c", count).put("t", System.currentTimeMillis()));
        for (int i = 0; i < old.length(); i++) if (!u.equals(old.getJSONObject(i).optString("u"))) neu.put(old.getJSONObject(i));
        p.edit().putString("lists", neu.toString()).apply();
    }

    static synchronized void rename(SharedPreferences p, String u, String name) {
        try {
            JSONArray a = saved(p);
            for (int i = 0; i < a.length(); i++) if (u.equals(a.getJSONObject(i).optString("u"))) a.getJSONObject(i).put("n", name);
            p.edit().putString("lists", a.toString()).apply();
        } catch (Exception ignored) {}
    }

    static synchronized void remove(Context c, SharedPreferences p, String u) {
        try {
            JSONArray old = saved(p), neu = new JSONArray();
            for (int i = 0; i < old.length(); i++) if (!u.equals(old.getJSONObject(i).optString("u"))) neu.put(old.getJSONObject(i));
            p.edit().putString("lists", neu.toString()).apply();
            file(c, u).delete();
        } catch (Exception ignored) {}
    }

    static List<Ch> load(Context c, String u) {
        try {
            List<Ch> l = parse(read(new FileInputStream(file(c, u)), 40 * 1024 * 1024));
            for (Ch ch : l) ch.list = u;
            return l;
        } catch (Exception e) { return new ArrayList<>(); }
    }
}
