package com.mochi.player;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sitio de mentira, solo para pruebas (build.sh con QA=1): demuestra que sumar una página es escribir una clase. Tiene una
 * serie que se llama igual que una de AnimeAV1 («psyren») para comprobar que no se mezclan. El video es uno público de prueba.
 */
final class FuentePrueba extends FuenteWeb {
    private static final Pattern P = Pattern.compile("https://prueba\\.mochi\\.invalid/([a-z0-9-]+)/(\\d+)");
    private static final String VIDEO = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8";
    @Override String nombre() { return "Prueba"; }
    @Override String sitio() { return "prueba"; }
    @Override boolean reconoce(String u) { return P.matcher(u).matches(); }
    @Override String serieDelEnlace(String u) { Matcher m = P.matcher(u); return m.matches() ? m.group(1) : null; }
    @Override double capituloDelEnlace(String u) { Matcher m = P.matcher(u); return m.matches() ? Double.parseDouble(m.group(2)) : -1; }
    @Override String pagina(String n, double c) { return "https://prueba.mochi.invalid/" + n + "/" + numero(c); }
    @Override String nombreAudio(String k) { return k.equals("LAT") ? "Latino" : "Original"; }
    private Serie psyren() {
        Serie s = new Serie(); s.id = clave("psyren"); s.titulo = "Psyren de prueba"; s.inicio = "2020-01-01"; s.emision = true; s.resumen = "Serie falsa.";
        for (int i = 1; i <= 3; i++) s.capitulos.add((double) i);
        return s;
    }
    @Override Serie leerSerie(String n) { return n.equals("psyren") ? psyren() : null; }
    @Override List<Serie> buscarSeries(String q) { List<Serie> l = new ArrayList<>(); l.add(psyren()); return l; }
    @Override List<Serie> recientes() { List<Serie> l = new ArrayList<>(); Serie s = psyren(); s.numero = 3; l.add(s); return l; }
    @Override Video leer(String u) throws java.io.IOException {
        double c = capituloDelEnlace(u);
        if (c < 1 || c > 3) throw new SinVideo("No existe");
        Video v = new Video(); v.pagina = u; v.id = clave("psyren"); v.serie = "Psyren de prueba"; v.numero = c; v.titulo = v.serie + " · " + numero(c);
        // capítulo 3: lista HLS sin extensión y sin decir qué es, para que el reproductor lo averigüe
        if (c == 3) { v.audios.put("ORI", "https://player.zilla-networks.com/m3u8/e1997029822b09d918c9633d8a1f8416"); v.anterior = pagina("psyren", 2); for (int i = 1; i <= 3; i++) v.capitulos.add((double) i); return v; }
        v.audios.put("ORI", VIDEO); v.audios.put("LAT", VIDEO);
        for (int i = 1; i <= 3; i++) v.capitulos.add((double) i);
        if (c > 1) v.anterior = pagina("psyren", c - 1);
        if (c < 3) v.siguiente = pagina("psyren", c + 1);
        return v;
    }
}
