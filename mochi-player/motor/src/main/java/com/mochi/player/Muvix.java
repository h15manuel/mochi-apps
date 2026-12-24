package com.mochi.player;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cartelera de Muvix Go Florida Talca: descarga las páginas públicas de muvix.cl y las lee con {@link MuvixParse}.
 * Cuida al sitio: la portada se pide como mucho cada 30 min y cada ficha cada 15 min; lo último que se leyó queda en
 * disco para mostrarlo al instante (y si no hay internet). Todo fuera del hilo principal.
 */
final class Muvix {
    private Muvix() { }

    static final String CINEMA = "02", CINEMA_NAME = "Muvix Go Florida Talca";
    static final long HOME_TTL = 30 * 60_000L, DETAIL_TTL = 30 * 60_000L;

    static final class Home {
        final List<MuvixParse.Film> now, soon;
        final long time;
        Home(List<MuvixParse.Film> now, List<MuvixParse.Film> soon, long time) { this.now = now; this.soon = soon; this.time = time; }
    }

    private static Home home;
    private static final Map<String, MuvixParse.Detail> details = new HashMap<>();
    private static final Map<String, Long> detailTime = new HashMap<>();

    static synchronized Home cached() { return home; }

    /** La última cartelera guardada (en memoria o en el teléfono), sin usar la red. null si nunca se leyó. */
    static Home guardada(Context c) {
        synchronized (Muvix.class) {
            if (home == null) {
                String html = readCache(c, "home");
                if (html != null) home = parseHome(html, new File(dir(c), "home.html").lastModified());
            }
            return home;
        }
    }

    /** Portada (cartelera de Talca + próximos). force: ignora el tiempo mínimo entre pedidos. */
    static Home home(Context c, boolean force) throws Exception {
        synchronized (Muvix.class) {
            if (home == null) {
                String html = readCache(c, "home");
                if (html != null) home = parseHome(html, new File(dir(c), "home.html").lastModified());
            }
            if (!force && home != null && System.currentTimeMillis() - home.time < HOME_TTL) return home;
        }
        // la lista la arma el JavaScript de la página: se lee ya armada (las fichas sí vienen completas del servidor)
        String html = MuvixRender.homeHtml(c, 45000);
        Home h = parseHome(html, System.currentTimeMillis());
        if (h.now.isEmpty() && h.soon.isEmpty()) throw new Exception("La página de Muvix no trajo películas");
        writeCache(c, "home", html);
        synchronized (Muvix.class) { home = h; }
        return h;
    }

    private static Home parseHome(String html, long t) {
        return new Home(MuvixParse.nowShowing(html, CINEMA), MuvixParse.comingSoon(html), t);
    }

    /** Ficha con horarios de Talca. Si no hay internet, devuelve la última leída (si hay). */
    /** Los horarios ya leídos de una película, sin red; null si no hay. */
    static MuvixParse.Detail guardado(Context c, MuvixParse.Film f) {
        synchronized (Muvix.class) { MuvixParse.Detail d = details.get(f.code); if (d != null) return d; }
        try {
            String html = readCache(c, "d2_" + f.code.replaceAll("[^A-Za-z0-9-]", ""));
            return html == null ? null : MuvixParse.detail(html, f.code, CINEMA);
        } catch (Exception e) { return null; }
    }

    static MuvixParse.Detail detail(Context c, MuvixParse.Film f) throws Exception {
        String key = "d2_" + f.code.replaceAll("[^A-Za-z0-9-]", "");
        synchronized (Muvix.class) {
            Long t = detailTime.get(f.code);
            if (t != null && System.currentTimeMillis() - t < DETAIL_TTL) return details.get(f.code);
        }
        try {
            String html = get(f.url);
            MuvixParse.Detail d = MuvixParse.detail(html, f.code, CINEMA);
            if (d.days.isEmpty() && f.date == null) {
                // en cartelera pero sin funciones en el HTML: puede que las arme el JavaScript → se lee armada
                try {
                    String r = MuvixRender.html(c, f.url, MuvixRender.DETAIL_COUNT, 20000);
                    MuvixParse.Detail d2 = MuvixParse.detail(r, f.code, CINEMA);
                    if (!d2.days.isEmpty() || d.title == null) { d = d2; html = r; }
                } catch (Exception ignored) { }
            }
            if (d.title == null) throw new Exception("La ficha de Muvix vino vacía");
            writeCache(c, key, html);
            synchronized (Muvix.class) { details.put(f.code, d); detailTime.put(f.code, System.currentTimeMillis()); }
            return d;
        } catch (Exception e) {
            String html = readCache(c, key);
            if (html == null) throw e;
            return MuvixParse.detail(html, f.code, CINEMA);
        }
    }

    // ---------------------------------------------------------------- red y caché

    /** Cookies solo de muvix.cl (la boletería ASP.NET prueba si se aceptan cookies antes de mostrar la página). */
    private static final Map<String, String> cookies = new java.util.LinkedHashMap<>();

    private static String get(String url) throws Exception {
        String u = url;
        for (int hop = 0; hop < 6; hop++) {
            URL x = new URL(u);
            if (!"https".equals(x.getProtocol()) || !"muvix.cl".equals(x.getHost())) throw new Exception("Muvix redirigió a otro sitio");
            HttpURLConnection c = (HttpURLConnection) x.openConnection();
            try {
                c.setConnectTimeout(9000); c.setReadTimeout(15000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", Media.UA);
                c.setRequestProperty("Accept", "text/html");
                c.setRequestProperty("Accept-Language", "es-CL,es;q=0.9");
                synchronized (cookies) {
                    if (!cookies.isEmpty()) {
                        StringBuilder b = new StringBuilder();
                        for (Map.Entry<String, String> e : cookies.entrySet()) b.append(b.length() == 0 ? "" : "; ").append(e.getKey()).append('=').append(e.getValue());
                        c.setRequestProperty("Cookie", b.toString());
                    }
                }
                int code = c.getResponseCode();
                List<String> set = c.getHeaderFields().get("Set-Cookie");
                if (set != null) synchronized (cookies) {
                    for (String sc : set) {
                        String kv = sc.split(";", 2)[0];
                        int eq = kv.indexOf('=');
                        if (eq > 0) cookies.put(kv.substring(0, eq).trim(), kv.substring(eq + 1).trim());
                    }
                }
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new Exception("Muvix redirigió sin destino");
                    u = new URL(x, loc).toString();
                    continue;
                }
                if (code >= 400) throw new Exception("Muvix respondió " + code);
                try (InputStream in = c.getInputStream()) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) > 0 && b.size() < 6 * 1024 * 1024) b.write(buf, 0, n);
                    return b.toString("UTF-8");
                }
            } finally {
                c.disconnect();
            }
        }
        throw new Exception("Muvix redirigió demasiadas veces");
    }

    private static File dir(Context c) { File d = new File(c.getCacheDir(), "muvix"); d.mkdirs(); return d; }

    private static String readCache(Context c, String name) {
        File f = new File(dir(c), name + ".html");
        if (!f.exists()) return null;
        try { return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"); } catch (Exception e) { return null; }
    }

    private static void writeCache(Context c, String name, String html) {
        File f = new File(dir(c), name + ".html"), tmp = new File(dir(c), name + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(html.getBytes("UTF-8")); } catch (Exception e) { return; }
        tmp.renameTo(f);
    }

    /** Fechas de próximos estrenos como texto corto: «jueves, 03 de diciembre de 2026» → «jue 3 dic». */
    private static final String[] MESES = { "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre" };

    /** 6.0: «jueves, 03 de diciembre de 2026» → día (epochDay), para el calendario; -1 si no se entiende. */
    static long dia(String s) {
        if (s == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}) de (\\p{L}+)(?: de (\\d{4}))?").matcher(s.toLowerCase(java.util.Locale.ROOT));
        if (!m.find()) return -1;
        int mes = -1;
        for (int i = 0; i < MESES.length; i++) if (MESES[i].equals(m.group(2)) || ("setiembre".equals(m.group(2)) && i == 8)) mes = i + 1;
        if (mes < 0) return -1;
        try {
            int d = Integer.parseInt(m.group(1));
            java.time.LocalDate hoy = java.time.LocalDate.now();
            int y = m.group(3) != null ? Integer.parseInt(m.group(3)) : (mes < hoy.getMonthValue() - 6 ? hoy.getYear() + 1 : hoy.getYear());
            return java.time.LocalDate.of(y, mes, d).toEpochDay();
        } catch (Exception e) { return -1; }
    }

    static String shortDate(String s) {
        if (s == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\w+), (\\d+) de (\\w+)").matcher(s);
        if (!m.find()) return s;
        String d = m.group(1), mo = m.group(3);
        return d.substring(0, Math.min(3, d.length())) + " " + Integer.parseInt(m.group(2)) + " " + mo.substring(0, Math.min(3, mo.length()));
    }

    /** Une los horarios de todos los grupos en una lista ordenada (para mostrar por día). */
    static List<Object[]> timeline(MuvixParse.Day d) {
        List<Object[]> out = new ArrayList<>();
        for (MuvixParse.Group g : d.groups) for (MuvixParse.Show s : g.shows) out.add(new Object[] { s, g });
        java.util.Collections.sort(out, (x, y) -> ((MuvixParse.Show) x[0]).iso.compareTo(((MuvixParse.Show) y[0]).iso));
        return out;
    }
}
