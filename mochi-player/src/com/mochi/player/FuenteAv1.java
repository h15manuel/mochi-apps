package com.mochi.player;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** AnimeAV1: la página de cada capítulo publica el subtitulado (SUB) y, si existe, el doblado (DUB) como videos separados. */
final class FuenteAv1 extends FuenteWeb {
    private static final Pattern PAGINA = Pattern.compile("https://(?:www\\.)?animeav1\\.com/media/([a-z0-9-]+)/(\\d+(?:\\.\\d+)?)/?(?:[?#].*)?", Pattern.CASE_INSENSITIVE);
    private static final String SITIO = "player.zilla-networks.com";

    @Override String nombre() { return "AnimeAV1"; }
    @Override boolean reconoce(String url) { return PAGINA.matcher(url.trim()).matches(); }
    @Override String nombreAudio(String k) { return WebVideoActivity.nombreAudio(k); }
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
        v.numero = Double.parseDouble(num);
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
        v.titulo = v.serie == null ? PlayerActivity.tituloAv1(v.pagina) : v.serie + " · " + n;
        Matcher c = Pattern.compile("episodes:\\[((?:\\{[^{}]*\\},?)*)\\]").matcher(html);
        if (c.find()) {
            Matcher x = Pattern.compile("number:(\\d*\\.?\\d+)").matcher(c.group(1));
            while (x.find()) v.capitulos.add(Double.parseDouble(x.group(1)));
        }
        double ant = -1, sig = Double.MAX_VALUE;
        for (double d : v.capitulos) { if (d < v.numero && d > ant) ant = d; if (d > v.numero && d < sig) sig = d; }
        if (ant >= 0) v.anterior = enlace(slug, ant);
        if (sig < Double.MAX_VALUE) v.siguiente = enlace(slug, sig);
        return v;
    }

    static String enlace(String slug, double n) { return AnimeAv1.WEB + "/media/" + slug + "/" + numero(n); }
    @Override String capitulo(Video v, double n) {
        Matcher m = PAGINA.matcher(v.pagina);
        return m.matches() ? enlace(m.group(1), n) : null;
    }

    /** Texto escapado de JavaScript a texto normal. */
    static String texto(String s) {
        try { return new org.json.JSONArray("[\"" + s + "\"]").getString(0); } catch (Exception e) { return s; }
    }
}
