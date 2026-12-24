package com.mochi.player;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** AnimeAV1: la página de cada capítulo publica el subtitulado (SUB) y, si existe, el doblado (DUB) como videos separados. */
final class FuenteAv1 extends FuenteWeb {
    private static final Pattern PAGINA = Pattern.compile("https://(?:www\\.)?animeav1\\.com/media/([a-z0-9-]+)/(\\d+(?:\\.\\d+)?)/?(?:[?#].*)?", Pattern.CASE_INSENSITIVE);
    private static final String SITIO = "player.zilla-networks.com";

    @Override String nombre() { return "AnimeAV1"; }
    @Override String sitio() { return ""; }
    @Override String serieDelEnlace(String u) { Matcher m = PAGINA.matcher(u.trim()); return m.matches() ? m.group(1).toLowerCase(java.util.Locale.ROOT) : null; }
    @Override double capituloDelEnlace(String u) { Matcher m = PAGINA.matcher(u.trim()); return m.matches() ? Double.parseDouble(m.group(2)) : -1; }
    @Override String pagina(String n, double c) { return enlace(n, c); }
    @Override String imagenDe(Serie s, double n) { return s.idSitio == null ? s.imagen : CDN + "/screenshots/" + s.idSitio + "/" + numero(n) + ".jpg"; }
    @Override boolean reconoce(String url) { return PAGINA.matcher(url.trim()).matches(); }
    @Override String nombreAudio(String k) { return WebVideoActivity.nombreAudio(k); }
    @Override String audioDeRespaldo(String k) { return "DUB".equals(k) ? "SUB" : null; }
    @Override String sitioDelVideo() { return SITIO; }

    @Override Video leer(String url) throws IOException {
        Matcher u = PAGINA.matcher(url.trim());
        if (!u.matches()) throw new SinVideo("Ese enlace no es de un capítulo de AnimeAV1");
        String slug = u.group(1).toLowerCase(java.util.Locale.ROOT), num = u.group(2);
        String html;
        try { html = AnimeAv1.bajar("/media/" + slug + "/" + num); }
        catch (Catalog.CatalogException e) { throw new IOException(e.getMessage(), e); }
        if (html == null) throw new SinVideo("AnimeAV1 no tiene ese capítulo");
        return armar(html, slug, num);
    }

    /** Aparte de la red, para poder probarlo con una página guardada. */
    static Video armar(String html, String slug, String num) throws SinVideo {
        Video v = new Video();
        v.pagina = AnimeAv1.WEB + "/media/" + slug + "/" + num;
        v.numero = Double.parseDouble(num); v.id = slug; v.mime = "application/x-mpegURL";
        int a = html.indexOf("embeds:{");
        if (a < 0) throw new SinVideo("La página de AnimeAV1 no trae el video");
        int b = html.indexOf("downloads:", a);
        String e = html.substring(a, b < 0 ? html.length() : b);
        for (String k : new String[] { "SUB", "DUB" }) {
            Matcher l = Pattern.compile("\\b" + k + ":\\[([^\\]]*)\\]").matcher(e);
            if (!l.find()) continue;
            Matcher m = Pattern.compile("player\\.zilla-networks\\.com/play/([0-9a-f]{32})").matcher(l.group(1));
            if (m.find()) v.audios.put(k, "https://" + SITIO + "/m3u8/" + m.group(1));
        }
        if (v.audios.isEmpty()) throw new SinVideo("Este capítulo no está en el servidor que sabemos ver");
        Matcher t = Pattern.compile("media:\\{id:\\d+,categoryId:\\d+,title:\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(html);
        if (t.find()) v.serie = texto(t.group(1));
        String n = num.endsWith(".0") ? num.substring(0, num.length() - 2) : num;
        v.titulo = v.serie == null ? tituloDe(v.pagina) : v.serie + " · " + n;
        v.mal = malDe(html, slug);
        capitulos(html, v.capitulos);
        Matcher id = Pattern.compile("media:\\{id:(\\d+),").matcher(html);
        if (id.find()) { v.imagen = CDN + "/backdrops/" + id.group(1) + ".jpg"; v.captura = CDN + "/screenshots/" + id.group(1) + "/" + numero(v.numero) + ".jpg"; }
        double ant = -1, sig = Double.MAX_VALUE;
        for (double d : v.capitulos) { if (d < v.numero && d > ant) ant = d; if (d > v.numero && d < sig) sig = d; }
        if (ant >= 0) v.anterior = enlace(slug, ant);
        if (sig < Double.MAX_VALUE) v.siguiente = enlace(slug, sig);
        return v;
    }

    private static void capitulos(String html, java.util.List<Double> out) {
        Matcher c = Pattern.compile("episodes:\\[((?:\\{[^{}]*\\},?)*)\\]").matcher(html);
        if (!c.find()) return;
        Matcher x = Pattern.compile("number:(\\d*\\.?\\d+)").matcher(c.group(1));
        while (x.find()) out.add(Double.parseDouble(x.group(1)));
    }

    static final String CDN = "https://cdn.animeav1.com";
    private static final String T = "((?:[^\"\\\\]|\\\\.)*)";   // texto entre comillas, con escapes

    private static String bajar(String ruta) throws IOException {
        try { return AnimeAv1.bajar(ruta); } catch (Catalog.CatalogException e) { throw new IOException(e.getMessage(), e); }
    }

    /** Los últimos capítulos subidos (portada del sitio), del más nuevo al más viejo. */
    @Override java.util.List<Serie> recientes() throws IOException { return nuevos(bajar("/")); }
    static java.util.List<Serie> nuevos(String html) {
        java.util.List<Serie> l = new java.util.ArrayList<>();
        Matcher m = Pattern.compile("media:\\{id:(\\d+),slug:\"([a-z0-9-]+)\",title:\"" + T + "\"\\},number:(\\d*\\.?\\d+)(?:,publishedAt:\"([^\"]{10,40})\")?").matcher(html == null ? "" : html);
        while (m.find() && l.size() < 24) {
            Serie s = new Serie();
            s.id = m.group(2); s.titulo = texto(m.group(3)); s.numero = Double.parseDouble(m.group(4));
            s.imagen = CDN + "/screenshots/" + m.group(1) + "/" + numero(s.numero) + ".jpg";
            s.salio = hora(m.group(5));
            l.add(s);
        }
        return l;
    }

    /** «2026-12-23 17:45:52.72+00» (hora universal) a segundos Unix; 0 si no se entiende. */
    static long hora(String s) {
        Matcher m = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})[ T](\\d{2}:\\d{2}:\\d{2})(?:\\.\\d+)?(?:\\+00(?::?00)?|Z)").matcher(s == null ? "" : s);
        if (!m.matches()) return 0;
        try { return java.time.LocalDateTime.parse(m.group(1) + "T" + m.group(2)).toEpochSecond(java.time.ZoneOffset.UTC); } catch (Exception e) { return 0; }
    }

    /** Busca series por nombre (el sitio usa los nombres japoneses en letras latinas). */
    @Override java.util.List<Serie> buscarSeries(String q) throws IOException {
        String e;
        try { e = java.net.URLEncoder.encode(q, "UTF-8"); } catch (java.io.UnsupportedEncodingException x) { return new java.util.ArrayList<>(); }
        return resultados(bajar("/catalogo?search=" + e));
    }
    static java.util.List<Serie> resultados(String html) {
        java.util.List<Serie> l = new java.util.ArrayList<>();
        int a = html == null ? -1 : html.indexOf("results:[");
        if (a < 0) return l;
        Matcher m = Pattern.compile("\\{id:\"(\\d+)\",title:\"" + T + "\",synopsis:(?:\"" + T + "\"|null),categoryId:\\d+,slug:\"([a-z0-9-]+)\"").matcher(html.substring(a));
        while (m.find() && l.size() < 12) {
            Serie s = new Serie();
            s.id = m.group(4); s.titulo = texto(m.group(2)); s.imagen = CDN + "/covers/" + m.group(1) + ".jpg";
            l.add(s);
        }
        return l;
    }

    /** Capítulos y fecha de estreno de una serie. null si no existe. */
    @Override Serie leerSerie(String slug) throws IOException {
        if (slug == null || !slug.matches("[a-z0-9-]{1,120}")) return null;
        String html = bajar("/media/" + slug);
        return html == null ? null : serie(html, slug);
    }
    static Serie serie(String html, String slug) {
        Serie s = new Serie(); s.id = slug; s.titulo = slug.replace('-', ' ');
        Matcher t = Pattern.compile("media:\\{id:(\\d+),categoryId:\\d+,title:\"" + T + "\"").matcher(html);
        if (t.find()) {
            s.titulo = texto(t.group(2)); s.idSitio = t.group(1);
            s.imagen = CDN + "/covers/" + s.idSitio + ".jpg"; s.fondo = CDN + "/backdrops/" + s.idSitio + ".jpg";
        }
        int m0 = Math.max(0, html.indexOf("media:{id:"));
        s.mal = malDe(html, slug);
        Matcher r = Pattern.compile("synopsis:\"" + T + "\"").matcher(html);
        if (r.find(m0)) s.resumen = texto(r.group(1)).trim();
        Matcher st = Pattern.compile("status:(\\d),").matcher(html);
        if (st.find(m0)) s.emision = st.group(1).equals("2");
        Matcher o = Pattern.compile("destination:\\{id:\\d+,slug:\"([a-z0-9-]+)\",title:\"" + T + "\",startDate:(?:\"(\\d{4})[^\"]*\"|null)").matcher(html);
        while (o.find()) s.otras.add(new String[] { o.group(1), texto(o.group(2)), o.group(3) == null ? "" : o.group(3) });
        Matcher d = Pattern.compile("startDate:\"(\\d{4}-\\d{2}-\\d{2})\"").matcher(html);
        if (d.find()) s.inicio = d.group(1);
        Matcher k = Pattern.compile("media:\\{id:\\d+,categoryId:(\\d+),").matcher(html);
        if (k.find()) s.tv = k.group(1).equals("1");
        capitulos(html, s.capitulos);
        return s;
    }

    /** El número de MyAnimeList que trae la página de una serie o de un capítulo; 0 si no lo dice. */
    static long malDe(String html, String slug) {   // con su propio slug: la página también nombra otras series
        Matcher m = Pattern.compile("slug:\"" + Pattern.quote(slug) + "\",malId:(\\d+)").matcher(html);
        return m.find() ? Long.parseLong(m.group(1)) : 0;
    }

    static String enlace(String slug, double n) { return AnimeAv1.WEB + "/media/" + slug + "/" + numero(n); }

    /** «Kusuriya no Hitorigoto 3rd Season» → «Temporada 3»; «… Part 2» → «Parte 2»; vacío si el nombre no lo dice. */
    static String temporada(String titulo) {
        Matcher m = Pattern.compile("(?i)\\b(?:(\\d+)(?:st|nd|rd|th) season|season (\\d+)|(?:part|cour) (\\d+))").matcher(titulo == null ? "" : titulo);
        String t = "";
        while (m.find()) t += (t.isEmpty() ? "" : " · ") + (m.group(3) != null ? "Parte " + m.group(3) : "Temporada " + (m.group(1) != null ? m.group(1) : m.group(2)));
        return t;
    }

    /** Texto escapado de JavaScript a texto normal. */
    static String texto(String s) {
        try { return new org.json.JSONArray("[\"" + s + "\"]").getString(0); } catch (Exception e) { return s; }
    }
}
