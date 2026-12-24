package com.mochi.player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Un sitio cuyo video se ve en nuestro reproductor. Para sumar otro: una clase como {@link FuenteAv1} y agregarla a TODAS;
 * con eso entra al reproductor, el buscador, la ficha, «Capítulos nuevos», los avisos y la IA. Nada fuera de esa clase
 * pregunta por un sitio en particular.
 * El historial guarda la PÁGINA (no el enlace del video, que cambia y depende del audio). Cada serie tiene una CLAVE:
 * la de AnimeAV1 es su nombre a secas (como se guardó desde la 5.1) y la de los demás, «sitio:nombre».
 */
abstract class FuenteWeb {
    static final FuenteWeb[] TODAS = todas(new FuenteAv1());

    /** Las de siempre y, solo en la compilación de pruebas (build.sh con QA=1), la fuente falsa de qa/. */
    private static FuenteWeb[] todas(FuenteWeb... f) {
        if (BuildKeys.FUENTE_QA.isEmpty()) return f;
        try {
            FuenteWeb[] x = java.util.Arrays.copyOf(f, f.length + 1);
            x[f.length] = (FuenteWeb) Class.forName(BuildKeys.FUENTE_QA).getDeclaredConstructor().newInstance();
            return x;
        } catch (Exception e) { return f; }
    }

    /** Lo que se puede ver en una página. */
    static final class Video {
        String pagina, titulo;
        /** Enlaces del mismo capítulo por audio, en orden de preferencia: clave (SUB, DUB…) → enlace. */
        final Map<String, String> audios = new LinkedHashMap<>();
        final Map<String, String> headers = new LinkedHashMap<>();
        /** Otros capítulos, si el sitio los publica: páginas, o null. */
        String anterior, siguiente;
        String id, serie, imagen, captura; double numero = -1;   // id: la clave de la serie; captura: imagen de este capítulo
        long mal;      // número de MyAnimeList (para los tiempos del opening); 0 = no se sabe
        String mime;   // tipo del video si se sabe (null = se averigua)
        final List<Double> capitulos = new ArrayList<>();
    }

    /** Una serie del sitio, o un capítulo recién salido (numero >= 0). */
    static final class Serie {
        String id, idSitio, titulo, imagen, fondo, inicio = "", resumen = "";
        long mal;      // número de MyAnimeList; 0 = la página no lo dice
        boolean emision;
        /** Otras temporadas: {id, título, año}. */
        final List<String[]> otras = new ArrayList<>();
        double numero = -1;
        /** Cuándo se publicó ese capítulo en el sitio (segundos Unix); 0 = no lo dice. */
        long salio;
        boolean tv = true;   // serie de televisión (no película, especial ni corto)
        final List<Double> capitulos = new ArrayList<>();
        double ultimo() { double u = -1; for (double d : capitulos) u = Math.max(u, d); return u; }
    }

    /** El sitio respondió, pero ahí no hay un video que sepamos ver: el mensaje se le muestra a la persona. */
    static final class SinVideo extends IOException { SinVideo(String m) { super(m); } }

    static FuenteWeb de(String url) {
        if (url != null) for (FuenteWeb f : TODAS) if (f.reconoce(url)) return f;
        return null;
    }

    // ---------------------------------------------------------------- claves

    final String clave(String nombre) { return sitio().isEmpty() ? nombre : sitio() + ":" + nombre; }
    static FuenteWeb deClave(String clave) {
        int k = clave == null ? -1 : clave.indexOf(':');
        String s = k < 0 ? "" : clave.substring(0, k);
        if (clave != null) for (FuenteWeb f : TODAS) if (f.sitio().equals(s)) return f;
        return null;
    }
    static String nombreDe(String clave) { return clave.substring(clave.indexOf(':') + 1); }
    static boolean claveValida(String c) { return c != null && c.matches("(?:[a-z0-9]{2,12}:)?[a-z0-9-]{1,255}") && deClave(c) != null; }

    /** Clave de la serie a la que pertenece un enlace: agrupa sus capítulos en una sola tarjeta. Los demás videos, cada uno la suya. */
    static String serieDe(String url) {
        FuenteWeb f = de(url);
        String n = f == null ? null : f.serieDelEnlace(url);
        return n == null ? url : f.clave(n);
    }
    /** «Psyren · 9» sacado del enlace, sin red; null si no es de un sitio conocido. */
    static String tituloDe(String url) {
        FuenteWeb f = de(url);
        String n = f == null ? null : f.serieDelEnlace(url);
        if (n == null || n.isEmpty()) return null;
        n = n.replace('-', ' ').trim();
        return Character.toUpperCase(n.charAt(0)) + n.substring(1) + " · " + numero(f.capituloDelEnlace(url));
    }

    /** El título guardado, o el que dice el enlace si quedó genérico: antes de la 5.0 todos se llamaban «Capítulo 1». */
    static String titulo(String url, String guardado) {
        if (guardado != null && !guardado.isEmpty() && !guardado.matches("Capítulo \\d+")) return guardado;
        String t = tituloDe(url);
        return t == null ? guardado : t;
    }

    // ---------------------------------------------------------------- todas las fuentes a la vez

    static String enlace(String clave, double n) { FuenteWeb f = deClave(clave); return f == null ? null : f.pagina(nombreDe(clave), n); }
    /** null si el sitio no la tiene. Usa la red. */
    static Serie serie(String clave) throws IOException { FuenteWeb f = claveValida(clave) ? deClave(clave) : null; return f == null ? null : f.leerSerie(nombreDe(clave)); }
    static String nombreSitio(String clave) { FuenteWeb f = deClave(clave); return f == null ? "" : f.nombre(); }

    private interface Pedir { List<Serie> a(FuenteWeb f) throws IOException; }
    /** Junta lo de cada sitio, uno y uno. Un sitio caído no tumba a los demás; si fallan todos, el error. */
    private static List<Serie> juntar(Pedir p) throws IOException {
        List<List<Serie>> l = new ArrayList<>(); IOException err = null;
        for (FuenteWeb f : TODAS) try { l.add(p.a(f)); } catch (IOException e) { err = e; }
        if (l.isEmpty() && err != null) throw err;
        List<Serie> out = new ArrayList<>();
        for (int i = 0, mas = 1; mas > 0; i++) { mas = 0; for (List<Serie> x : l) if (i < x.size()) { out.add(x.get(i)); mas++; } }
        return out;
    }
    static List<Serie> nuevos() throws IOException { return juntar(FuenteWeb::recientes); }
    /** Busca tal cual en cada sitio y deja solo lo que calza. */
    static List<Serie> buscar(final String q) throws IOException {
        return juntar(f -> { List<Serie> r = new ArrayList<>(); for (Serie s : f.buscarSeries(q)) if (ProveedorIA.calza(s.titulo, q)) r.add(s); return r; });
    }
    /**
     * Como buscar(), pero entiende nombres en español: si hay poco, AniList dice cómo se llama en japonés y se busca con eso.
     * Solo se manda el texto buscado.
     */
    static List<Serie> buscarBien(String q) throws IOException {
        List<Serie> l = new ArrayList<>(buscar(q));
        if (l.size() >= 2) return l;
        java.util.Set<String> ya = new java.util.HashSet<>();
        for (Serie s : l) ya.add(s.id);
        List<String> nombres;
        try { nombres = AnimeAv1.romaji(q); } catch (Catalog.CatalogException e) { nombres = new ArrayList<>(); }
        for (int i = 0; i < nombres.size() && i < 2; i++) for (Serie s : buscar(ProveedorIA.base(nombres.get(i)))) if (ya.add(s.id)) l.add(s);
        return l;
    }

    /** De una lista de recientes (lo último primero) deja solo lo último de cada serie. */
    static List<org.json.JSONObject> porSerie(List<org.json.JSONObject> l) {
        List<org.json.JSONObject> out = new ArrayList<>();
        java.util.Set<String> v = new java.util.HashSet<>();
        for (org.json.JSONObject o : l) if (v.add(serieDe(o.optString("u")))) out.add(o);
        return out;
    }

    // ---------------------------------------------------------------- leer antes de que la persona toque

    private static final long VALE_MS = 10 * 60_000L;
    private static final Map<String, Object[]> ANTES = new LinkedHashMap<>();   // página → { Video, hora } ({ null, hora } = leyéndose)
    static volatile boolean sinAntes;   // solo para medir en las pruebas
    /** Lee ahora la página del capítulo que se está ofreciendo («Seguir»), para que al tocarlo parta al tiro. Solo la página, no el video. */
    static void leerAntes(final String url) {
        final FuenteWeb f = de(url);
        if (f == null || sinAntes) return;
        final long t = android.os.SystemClock.elapsedRealtime();
        synchronized (ANTES) {
            Object[] x = ANTES.get(url);
            if (x != null && t - (Long) x[1] < VALE_MS) return;
            if (ANTES.size() > 4) ANTES.clear();
            ANTES.put(url, new Object[] { null, t });
        }
        new Thread(() -> {
            Video v = null;
            try { v = f.leer(url); } catch (Exception ignored) { }   // al tocar se lee como siempre
            synchronized (ANTES) { if (v == null) ANTES.remove(url); else ANTES.put(url, new Object[] { v, t }); }
        }, "leer-antes").start();
    }
    /** Lo leído antes, una sola vez: si después falla, reintentar lee la página de nuevo. */
    static Video tomar(String url) {
        synchronized (ANTES) {
            Object[] x = ANTES.get(url);
            if (x == null || x[0] == null) return null;
            ANTES.remove(url);
            return android.os.SystemClock.elapsedRealtime() - (Long) x[1] < VALE_MS ? (Video) x[0] : null;
        }
    }

    // ---------------------------------------------------------------- lo que cada sitio tiene que saber hacer

    abstract String nombre();
    /** Prefijo corto de sus claves (letras minúsculas). Solo AnimeAV1 usa "" por lo que ya estaba guardado. */
    abstract String sitio();
    abstract boolean reconoce(String url);
    /** Lee la página. Usa la red: fuera del hilo principal. */
    abstract Video leer(String url) throws IOException;
    /** Cómo se llama cada audio en el menú. */
    abstract String nombreAudio(String clave);
    /** Si ese audio no abre, con cuál seguir; null = ninguno (se pasa al navegador). */
    String audioDeRespaldo(String clave) { return null; }
    /** Dónde se recuerda el audio elegido: cada sitio el suyo. */
    final String prefAudio() { return sitio().isEmpty() ? "av1_audio" : "audio_" + sitio(); }
    /** Página de un capítulo, por el nombre de la serie en el sitio. */
    abstract String pagina(String nombre, double numero);
    /** Nombre de la serie y número del capítulo que dice un enlace que reconoce(). */
    abstract String serieDelEnlace(String url);
    abstract double capituloDelEnlace(String url);
    /** Serie con sus capítulos; null si no existe. Las Serie llevan en id su clave(). Estas tres usan la red. */
    abstract Serie leerSerie(String nombre) throws IOException;
    abstract List<Serie> buscarSeries(String q) throws IOException;
    /** Los últimos capítulos que salieron, del más nuevo al más viejo; vacía si el sitio no los publica. */
    List<Serie> recientes() throws IOException { return new ArrayList<>(); }
    /** Imagen de un capítulo; null si el sitio no tiene. */
    String imagenDe(Serie s, double numero) { return s.imagen; }
    static String numero(double n) { return n == Math.rint(n) ? String.valueOf((long) n) : String.valueOf(n); }
    /** Sitio que conviene tener listo en el navegador antes de partir; null si no hace falta. */
    String sitioDelVideo() { return null; }
}
