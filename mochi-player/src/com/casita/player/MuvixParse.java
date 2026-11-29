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
        String diag;   // si no se encontraron funciones: qué traía la página (para avisar)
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
        if (d.days.isEmpty()) d.days.addAll(sessionsByLinks(html, cinema, labels));
        if (d.days.isEmpty()) {
            Map<String, Integer> n = linkCount(html);
            d.diag = n.isEmpty() ? "la página no trajo enlaces de compra" : "enlaces de compra por cine: " + n;
        }
        return d;
    }

    /**
     * Respaldo que no depende de cómo esté envuelta la página: cada función es un enlace de compra
     * «visSelectTickets.aspx?cinemacode=02&txtSessionId=…» con su «time datetime». La sala y el formato son la última
     * imagen de sala y el último «span.format» que aparecen antes del enlace; el día sale de la fecha de la función.
     */
    static List<Day> sessionsByLinks(String html, String cinema, Map<String, String> labels) {
        Pattern link = Pattern.compile("<a[^>]+href=\"([^\"]*visSelectTickets\\.aspx\\?[^\"]*)\"[^>]*>\\s*<time datetime=\"([^\"]+)\"[^>]*>([^<]*)</time>");
        Pattern room = Pattern.compile("Images/muvix/([A-Za-z0-9]+)-Color");
        Pattern fmt = Pattern.compile("<span class=\"format\">([^<]*)</span>");
        Map<String, Day> byDate = new java.util.TreeMap<>();
        Matcher m = link.matcher(html);
        int lastEnd = 0;
        String curRoom = null, curFmt = null;
        while (m.find()) {
            // lo que hay entre el enlace anterior y este: si cambió la sala o el formato, aparece aquí
            String between = html.substring(lastEnd, m.start());
            Matcher r = room.matcher(between); while (r.find()) curRoom = r.group(1);
            Matcher f = fmt.matcher(between); while (f.find()) curFmt = text(f.group(1));
            lastEnd = m.end();
            String url = unescape(m.group(1));
            String code = group(url, "[?&]cinemacode=([^&]+)");
            if (code == null || !code.equals(cinema)) continue;
            Show sh = new Show();
            sh.buyUrl = url.startsWith("http") ? url : abs(url);
            sh.iso = m.group(2);
            sh.time = sh.iso.length() >= 16 ? sh.iso.substring(11, 16) : text(m.group(3));
            if (sh.iso.length() < 10) continue;
            String date = sh.iso.substring(8, 10) + "-" + sh.iso.substring(5, 7) + "-" + sh.iso.substring(0, 4);
            String key = sortKey(date);
            Day day = byDate.get(key);
            if (day == null) { day = new Day(); day.date = date; day.label = labels != null && labels.containsKey(date) ? labels.get(date) : date; byDate.put(key, day); }
            String rn = roomName(curRoom), fm = curFmt == null ? "" : curFmt;
            Group g = null;
            for (Group x : day.groups) if (x.room.equals(rn) && String.valueOf(x.format).equals(fm)) g = x;
            if (g == null) { g = new Group(); g.room = rn; g.format = fm; day.groups.add(g); }
            boolean dup = false;
            for (Show x : g.shows) dup |= x.buyUrl.equals(sh.buyUrl);
            if (!dup) g.shows.add(sh);
        }
        return new ArrayList<>(byDate.values());
    }

    /** Cuántos enlaces de compra hay en la página, por cine (para avisar qué pasó si no aparece Talca). */
    static Map<String, Integer> linkCount(String html) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        Matcher m = Pattern.compile("visSelectTickets\\.aspx\\?[^\"]*?cinemacode=([^&\"]+)").matcher(html);
        while (m.find()) { Integer n = out.get(m.group(1)); out.put(m.group(1), n == null ? 1 : n + 1); }
        return out;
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

    // ---------------------------------------------------------------- una película = todas sus versiones

    /** Una película con todas sus versiones de Muvix (2D, 3D, Infinity Vision…), que se muestran juntas. */
    static final class Movie {
        String key, title;
        final List<Film> variants = new ArrayList<>();
        boolean presale;
        final List<String> rooms = new ArrayList<>();
        String date;   // próximos estrenos
        Film main() { return variants.get(0); }
        String poster() { for (Film f : variants) if (f.tPoster != null) return f.tPoster; return main().poster; }
    }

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
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Lo que distingue a una versión: «Infinity Vision», «3D»… (null si es la normal). */
    static String variantTag(String title) {
        List<String> tags = new ArrayList<>();
        Matcher m = Pattern.compile("\\(([^)]*)\\)").matcher(title);
        while (m.find()) if (!m.group(1).matches("\\d{4}")) tags.add(MuvixParse.title(m.group(1).trim()));
        Matcher w = Pattern.compile("(?i)\\b(3D|IMAX|4DX)\\b").matcher(title.replaceAll("\\([^)]*\\)", " "));
        while (w.find()) tags.add(w.group(1).toUpperCase(java.util.Locale.ROOT));
        return tags.isEmpty() ? null : String.join(" ", tags);
    }

    /** Agrupa las versiones de una misma película (mismo título sin «(…)», «3D», etc.), en el orden en que aparecen. */
    static List<Movie> group(List<Film> films) {
        Map<String, Movie> by = new LinkedHashMap<>();
        for (Film f : films) {
            String[] c = clean(f.title);
            String key = norm(c[0]) + (c[1].isEmpty() ? "" : " " + c[1]);
            Movie m = by.get(key);
            if (m == null) {
                m = new Movie();
                m.key = key;
                m.title = title(c[0] + (c[1].isEmpty() ? "" : " (" + c[1] + ")"));
                m.date = f.date;
                by.put(key, m);
            }
            // la versión normal va primero (de ella salen la carátula y los datos)
            if (variantTag(f.title) == null) m.variants.add(0, f); else m.variants.add(f);
            m.presale |= f.presale;
            for (String r : f.rooms) if (!m.rooms.contains(r)) m.rooms.add(r);
        }
        return new ArrayList<>(by.values());
    }

    /** Une las fichas de todas las versiones: mismos días, todas las funciones (con su versión en el formato). */
    static Detail merge(Movie m, List<Detail> ds) {
        Detail out = new Detail();
        java.util.TreeMap<String, Day> days = new java.util.TreeMap<>();
        for (int i = 0; i < ds.size() && i < m.variants.size(); i++) {
            Detail d = ds.get(i);
            if (d == null) continue;
            if (out.title == null) {
                out.code = d.code; out.title = d.title; out.poster = d.poster; out.backdrop = d.backdrop; out.genre = d.genre;
                out.rating = d.rating; out.director = d.director; out.actors = d.actors; out.release = d.release;
                out.synopsis = d.synopsis; out.trailer = d.trailer; out.minutes = d.minutes;
            }
            if (d.diag != null && out.diag == null) out.diag = d.diag;
            String tag = variantTag(m.variants.get(i).title);
            for (Day day : d.days) {
                String k = sortKey(day.date);
                Day into = days.get(k);
                if (into == null) { into = new Day(); into.date = day.date; into.label = day.label; days.put(k, into); }
                for (Group g : day.groups) {
                    String fmt = g.format == null ? "" : g.format;
                    if (tag != null) fmt = fmt.isEmpty() ? tag : fmt + " | " + tag;
                    Group target = null;
                    for (Group x : into.groups) if (x.room.equals(g.room) && String.valueOf(x.format).equals(fmt)) target = x;
                    if (target == null) { target = new Group(); target.room = g.room; target.format = fmt; into.groups.add(target); }
                    target.shows.addAll(g.shows);
                }
            }
        }
        if (out.title == null) out.title = m.title;
        out.days.addAll(days.values());
        return out;
    }

    /** «16-12-2026» → «20261216» (para ordenar). */
    static String sortKey(String d) {
        String[] p = d.split("-");
        return p.length == 3 ? p[2] + p[1] + p[0] : d;
    }

    /** Fecha de hoy y de mañana como «dd-MM-yyyy». */
    static String dayString(java.util.Calendar c) {
        return String.format(java.util.Locale.ROOT, "%02d-%02d-%04d", c.get(java.util.Calendar.DAY_OF_MONTH), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.YEAR));
    }

    /** «Hoy», «Mañana» o «mié 16 dic». */
    static String dayName(String ddMMyyyy, java.util.Calendar now) {
        java.util.Calendar t = (java.util.Calendar) now.clone();
        if (ddMMyyyy.equals(dayString(t))) return "Hoy";
        t.add(java.util.Calendar.DAY_OF_MONTH, 1);
        if (ddMMyyyy.equals(dayString(t))) return "Mañana";
        try {
            java.util.Date d = new java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.ROOT).parse(ddMMyyyy);
            return new java.text.SimpleDateFormat("EEE d MMM", new java.util.Locale("es")).format(d).replace(".", "");
        } catch (Exception e) { return ddMMyyyy; }
    }

    /** Todas las funciones de un día, ordenadas por hora (cada una con su sala y formato). */
    static List<Object[]> timeline(Day d) {
        List<Object[]> out = new ArrayList<>();
        for (Group g : d.groups) for (Show s : g.shows) out.add(new Object[] { s, g });
        java.util.Collections.sort(out, (x, y) -> ((Show) x[0]).iso.compareTo(((Show) y[0]).iso));
        return out;
    }

    /** Resumen para la carátula: «Hoy 16:00 · 19:40 · 22:00», «Mañana desde 11:00», «Desde jue 17 dic» o null. */
    static String summary(Detail d, java.util.Calendar now) {
        if (d == null || d.days.isEmpty()) return null;
        String nowIso = String.format(java.util.Locale.ROOT, "%04d-%02d-%02dT%02d:%02d", now.get(java.util.Calendar.YEAR), now.get(java.util.Calendar.MONTH) + 1,
                now.get(java.util.Calendar.DAY_OF_MONTH), now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE));
        for (Day day : d.days) {
            List<String> times = new ArrayList<>();
            for (Object[] x : timeline(day)) { Show s = (Show) x[0]; if (s.iso.compareTo(nowIso) > 0 && !times.contains(s.time)) times.add(s.time); }
            if (times.isEmpty()) continue;
            String name = dayName(day.date, now);
            if (name.equals("Hoy")) return "Hoy " + String.join(" · ", times.subList(0, Math.min(3, times.size())));
            return (name.equals("Mañana") ? "Mañana" : "Desde " + name) + " " + times.get(0);
        }
        return "Sin más funciones esta semana";
    }

    /** «del mié 16 al mié 23 dic» con las fechas que tienen funciones. */
    static String range(Detail d, java.util.Calendar now) {
        if (d == null || d.days.isEmpty()) return null;
        String a = dayName(d.days.get(0).date, now).toLowerCase(java.util.Locale.ROOT), b = dayName(d.days.get(d.days.size() - 1).date, now).toLowerCase(java.util.Locale.ROOT);
        return d.days.size() == 1 ? a : a + " → " + b;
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
