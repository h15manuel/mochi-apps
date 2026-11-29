package com.casita.player;

import android.net.Uri;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Averigua qué serie y capítulo es un video:
 *  1) por el nombre del archivo del enlace («Serie - 05.mp4»), y
 *  2) por una foto del video, preguntándole a trace.moe (buscador de anime por imagen).
 * Solo se envía la miniatura; nunca el enlace ni datos de la tele.
 */
final class Ident {
    static final Pattern EP = Pattern.compile("^(.*?)[\\s\\-–]+(?:ep(?:isodio|isode)?|cap(?:itulo)?|e)?\\s*0*(\\d{1,4})$", Pattern.CASE_INSENSITIVE);

    /** {s: serie, e: capítulo} o null si el nombre no dice nada. */
    static JSONObject fromName(String url) {
        try {
            String seg = Uri.parse(url).getLastPathSegment();
            if (seg == null) return null;
            String n = Uri.decode(seg).replaceAll("\\.[a-zA-Z0-9]{2,4}$", "");
            if (n.toLowerCase().matches("(index|master|playlist|chunklist|manifest|video|stream|media|output|file|v|hls).*")) return null;
            n = n.replaceAll("\\[[^\\]]*\\]|\\([^)]*\\)", " ").replace('_', ' ').replace('.', ' ');
            n = n.replaceAll("(?i)\\b(2160p|1080p|720p|480p|360p|x26[45]|h26[45]|hevc|web(-?dl|rip)?|bd(rip)?|bluray|aac|sub(s|titulado|esp)?|latino|castellano|dual|hd|fhd|v\\d)\\b", " ");
            n = n.replaceAll("\\s+", " ").trim();
            Matcher m = EP.matcher(n);
            if (!m.matches()) return null;
            String s = m.group(1).replaceAll("[\\s\\-–]+$", "").trim();
            if (s.length() < 2 || !s.matches(".*\\p{L}.*")) return null;
            return new JSONObject().put("s", s).put("e", Integer.parseInt(m.group(2))).put("src", "nombre");
        } catch (Exception e) { return null; }
    }

    /** Busca la foto en trace.moe. {s, e, sim} si la reconoce con buena seguridad; null si no. */
    static JSONObject fromShot(File jpg) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://api.trace.moe/search?anilistInfo&cutBorders").openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(20000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "image/jpeg");
            c.setRequestProperty("User-Agent", "MochiPlayer");
            c.setFixedLengthStreamingMode((int) jpg.length());
            try (OutputStream o = c.getOutputStream(); FileInputStream in = new FileInputStream(jpg)) {
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
            }
            if (c.getResponseCode() != 200) return null;
            JSONArray r = new JSONObject(Iptv.read(c.getInputStream(), 2 * 1024 * 1024)).optJSONArray("result");
            if (r == null || r.length() == 0) return null;
            JSONObject best = r.getJSONObject(0);
            double sim = best.optDouble("similarity", 0);
            if (sim < 0.88) return null;
            JSONObject t = best.optJSONObject("anilist");
            JSONObject title = t == null ? null : t.optJSONObject("title");
            if (title == null) return null;
            String s = title.isNull("english") ? "" : title.optString("english", "");
            if (s.isEmpty()) s = title.isNull("romaji") ? "" : title.optString("romaji", "");
            if (s.isEmpty()) return null;
            JSONObject out = new JSONObject().put("s", s).put("sim", sim).put("src", "trace.moe");
            Object ep = best.opt("episode");
            if (ep instanceof Number) out.put("e", ((Number) ep).intValue());
            return out;
        } catch (Throwable e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
