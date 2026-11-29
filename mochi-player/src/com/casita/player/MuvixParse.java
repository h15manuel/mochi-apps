package com.casita.player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lee las páginas públicas de muvix.cl (sistema de boletería Vista, el mismo que usa su web) y saca:
 * cartelera de UN cine (Talca = «02»), preventas, próximos estrenos y, por película, ficha y horarios con su enlace
 * de compra. Java puro (sin Android), para poder probarlo con páginas guardadas.
 *
 * Estructura que lee (ver CINE.md):
 * - /Browsing: #home-now-showing → div.movie-container[data-cinema] (div.pre-buy = preventa, img poster, h4 título,
 *   enlace /Browsing/Movies/Details/{código}, .experiences-view con AERA/MX4D); #home-coming-soon → fecha en h2.
 * - /Browsing/Movies/Details/{código}: h2.movie-title, h4 «N Minutos | GÉNERO | ícono de clasificación», tráiler
 *   (data-href), Director / Fecha de Estreno / Actores, p.boxout-blurb (sinopsis); #show-times → film-item[data-cinema]
 *   → div.session[data-date] → session-group (imagen de sala + span.format) → a.session-time (href de compra, time datetime).
 */
final class MuvixParse {
    private MuvixParse() { }

    static final String BASE = "https://muvix.cl";

    /** Película de la cartelera o de próximos estrenos. */
    static final class Film {
        String code, title, poster, url, date;   // date: solo en próximos estrenos («jueves, 03 de diciembre de 2026»)
        boolean presale;
        final List<String> rooms = new ArrayList<>();   // salas especiales: «AERA», «MX4D»
        /** De TMDB, si se encontró la película (carátula y fondo más rápidos y con más datos). */
        String tPoster, tBackdrop, tOverview;
        double tRating;
        long tId;
        String poster() { return tPoster != null ? tPoster : poster; }
    }

    static final class Show { String time, iso, buyUrl; }

    static final class Group {
        String room, format;   // «Tradicional» / «Aera Dolby Atmos» / «MX4D» · «2D | DOBLADA»
        final List<Show> shows = new ArrayList<>();
    }

    static final class Day {
        String date, label;    // «16-12-2026» · «miércoles 16»
        final List<Group> groups = new ArrayList<>();
    }

    static final class Detail {
        String code, title, poster, backdrop, genre, rating, director, actors, release, synopsis, trailer;
        int minutes;
        final List<Day> days = new ArrayList<>();
    }

    // ---------------------------------------------------------------- portada

    /** Cartelera del cine pedido (incluye las preventas, marcadas). Sin repetir. */
    static List<Film> nowShowing(String html, String cinema) {
        List<Film> out = new ArrayList<>();
        String sec = between(html, "id=\"home-now-showing\"", "id=\"menu1\"");
        if (sec == null) return out;
        Matcher m = Pattern.compile("<div data-cinema=\"([^\"]*)\" class=\"movie-container\"").matcher(sec);
        List<int[]> starts = new ArrayList<>();
        List<String> cines = new ArrayList<>();
        while (m.find()) { starts.add(new int[] { m.start(), m.end() }); cines.add(m.group(1)); }
        Map<String, Film> seen = new LinkedHashMap<>();
        for (int i = 0; i < starts.size(); i++) {
            if (!cinema.equals(cines.get(i))) continue;
            String chunk = sec.substring(starts.get(i)[1], i + 1 < starts.size() ? starts.get(i + 1)[0] : sec.length());
            Film f = card(chunk);
            if (f == null || seen.containsKey(f.code)) continue;
            f.presale = chunk.contains("class=\"pre-buy\"");
            String exp = between(chunk, "class=\"experiences-view\"", "</div>");
            if (exp != null) {
                if (exp.contains("MX4D")) f.rooms.add("MX4D");
                if (exp.contains("AERA")) f.rooms.add("AERA");
            }
            seen.put(f.code, f);
        }
        out.addAll(seen.values());
        return out;
    }

    /** Próximos estrenos (no dependen del cine), con su fecha. */
    static List<Film> comingSoon(String html) {
        List<Film> out = new ArrayList<>();
        int a = html.indexOf("id=\"home-coming-soon\"");
        if (a < 0) return out;
        String sec = html.substring(a);
        String[] parts = sec.split("class=\"movie-container\"");
        Map<String, Film> seen = new LinkedHashMap<>();
        for (int i = 1; i < parts.length; i++) {
            Film f = card(parts[i]);
            if (f == null || seen.containsKey(f.code)) continue;
            Matcher d = Pattern.compile("<h2><a [^>]*>([^<]+)</a></h2>").matcher(parts[i]);
            if (d.find()) f.date = text(d.group(1));
            seen.put(f.code, f);
        }
        out.addAll(seen.values());
        return out;
    }

    private static Film card(String chunk) {
        Matcher u = Pattern.compile("href=\"(?:https://muvix\\.cl)?(/Browsing/Movies/Details/([A-Za-z0-9-]+))\"").matcher(chunk);
        Matcher t = Pattern.compile("<h4>([^<]+)</h4>").matcher(chunk);
        if (!u.find() || !t.find()) return null;
        Film f = new Film();
        f.url = BASE + u.group(1);
        f.code = u.group(2);
        f.title = text(t.group(1));
        Matcher p = Pattern.compile("<img src=\"([^\"]*FilmPosterGraphic[^\"]*)\"").matcher(chunk);
        f.poster = p.find() ? abs(p.group(1)) : null;
        return f;
    }

    // ---------------------------------------------------------------- ficha y horarios

    static Detail detail(String html, String code, String cinema) {
        Detail d = new Detail();
        d.code = code;
        d.title = text(group(html, "<h2 class=\"movie-title\">([^<]+)</h2>"));
        String info = group(html, "class=\"movie-title\">[^<]*</h2>\\s*<h4>(.*?)</h4>");
        if (info != null) {
            String m = group(info, "(\\d+)\\s*Minutos");
            if (m != null) d.minutes = Integer.parseInt(m);
            d.genre = cap(text(group(info, "<span class=\"mayus\">([^<]*)</span>")));
            String r = group(info, "RatingIconGraphic/([^?\"]+)");
            if (r != null && !r.equalsIgnoreCase("TBC")) d.rating = r.replace('+', ' ');
        }
        d.poster = abs(group(html, "class=\"header-movie-info\">\\s*<div class=\"poster\">\\s*<img src=\"([^\"]+)\""));
        d.backdrop = abs(group(html, "<div id=\"trailer-wrapper\">\\s*<img src=\"([^\"]+)\""));
        String tr = group(html, "class=\"user-action trailer-button\" data-href=\"([^\"]+)\"");
        d.trailer = tr == null || tr.isEmpty() ? null : tr.startsWith("//") ? "https:" + tr : tr;
        d.director = field(html, "Director");
        d.release = field(html, "Fecha de Estreno");
        d.actors = field(html, "Actores");
        d.synopsis = text(group(html, "<p class=\"boxout-blurb[^\"]*\">(.*?)</p>"));

        // etiquetas de los días de este cine
        Map<String, String> labels = new LinkedHashMap<>();
        String filt = between(html, "<div data-cinema=\"" + cinema + "\" class=\"film-item", "class=\"filter-arrows\"><i class=\"fas fa-caret-right\"");
        if (filt != null) {
            Matcher b = Pattern.compile("filter-date=\"([^\"]+)\"[^>]*>([^<]+)<").matcher(filt);
            while (b.find()) labels.put(b.group(1), text(b.group(2)));
        }
        // horarios: el bloque film-item del cine que contiene film-showtimes
        int at = -1;
        Matcher fi = Pattern.compile("<div data-cinema=\"" + Pattern.quote(cinema) + "\" class=\"film-item[^\"]*\"[^>]*>\\s*<div class=\"film-showtimes\">").matcher(html);
        if (fi.find()) at = fi.end();
        if (at > 0) {
            int end = html.indexOf("<div data-cinema=", at);
            String sec = html.substring(at, end < 0 ? html.length() : end);
            String[] ds = sec.split("<div class=\"session\" data-date=\"");
            for (int i = 1; i < ds.length; i++) {
                Day day = new Day();
                day.date = ds[i].substring(0, ds[i].indexOf('"'));
                day.label = labels.containsKey(day.date) ? labels.get(day.date) : day.date;
                String[] gs = ds[i].split("<div class=\"session-group\">");
                for (int j = 1; j < gs.length; j++) {
                    Group g = new Group();
                    String img = group(gs[j], "Images/muvix/([A-Za-z0-9]+)-Color");
                    g.room = roomName(img);
                    g.format = text(group(gs[j], "<span class=\"format\">([^<]*)</span>"));
                    Matcher s = Pattern.compile("<a href=\"([^\"]+)\" class=\"session-time[^\"]*\">\\s*<time datetime=\"([^\"]+)\">([^<]+)</time>").matcher(gs[j]);
                    while (s.find()) {
                        Show sh = new Show();
                        sh.buyUrl = unescape(s.group(1));
                        sh.iso = s.group(2);
                        sh.time = sh.iso.length() >= 16 ? sh.iso.substring(11, 16) : text(s.group(3));
                        g.shows.add(sh);
                    }
                    if (!g.shows.isEmpty()) day.groups.add(g);
                }
                if (!day.groups.isEmpty()) d.days.add(day);
            }
        }
        return d;
    }

    static String roomName(String img) {
        if (img == null) return "Sala";
        String s = img.toUpperCase();
        if (s.startsWith("AERA")) return "Aera Dolby Atmos";
        if (s.startsWith("MX4D")) return "MX4D";
        if (s.startsWith("TRADICIONAL")) return "Tradicional";
        return cap(img);
    }

    /** Solo enlaces de compra del propio muvix.cl (lo demás no se ofrece). */
    static boolean isBuyUrl(String u) {
        return u != null && u.startsWith("https://muvix.cl/Ticketing/visSelectTickets.aspx?");
    }

    // ---------------------------------------------------------------- utilidades

    private static String field(String html, String label) {
        return text(group(html, "<label>" + Pattern.quote(label) + "</label>\\s*<span>(.*?)</span>"));
    }

    static String group(String s, String re) {
        if (s == null) return null;
        Matcher m = Pattern.compile(re, Pattern.DOTALL).matcher(s);
        return m.find() ? m.group(1) : null;
    }

    static String between(String s, String a, String b) {
        int i = s.indexOf(a);
        if (i < 0) return null;
        int j = s.indexOf(b, i + a.length());
        return s.substring(i + a.length(), j < 0 ? s.length() : j);
    }

    static String abs(String u) {
        if (u == null) return null;
        u = unescape(u);
        return u.startsWith("//") ? "https:" + u : u.startsWith("/") ? BASE + u : u;
    }

    static String unescape(String s) {
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ");
    }

    /** Texto limpio: sin etiquetas, entidades resueltas, espacios normales. */
    static String text(String s) {
        if (s == null) return null;
        s = unescape(s.replaceAll("<[^>]+>", " "));
        Matcher m = Pattern.compile("&#(\\d+);").matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1)))));
        m.appendTail(b);
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    /** «ACCION» → «Accion»; «CIENCIA FICCION» → «Ciencia ficcion». */
    static String cap(String s) {
        if (s == null || s.isEmpty()) return s;
        String l = s.toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(l.charAt(0)) + l.substring(1);
    }

    /** «AVENGERS: DOOMSDAY» → «Avengers: Doomsday» (para mostrar; los títulos vienen en mayúsculas). */
    static String title(String s) {
        if (s == null) return null;
        StringBuilder b = new StringBuilder();
        boolean up = true;
        for (char c : s.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            b.append(up ? Character.toUpperCase(c) : c);
            up = c == ' ' || c == '(' || c == '-' || c == '"' || c == '/';
        }
        String r = b.toString();
        for (String w : new String[] { " De ", " Del ", " La ", " El ", " Los ", " Las ", " Y ", " En ", " Con ", " Al ", " A ", " Un ", " Una ", " Por ", " Para " })
            r = r.replace(w, w.toLowerCase(java.util.Locale.ROOT));
        return r.replace(" Ii", " II").replace(" Iii", " III").replace(" Iv", " IV");
    }
}
