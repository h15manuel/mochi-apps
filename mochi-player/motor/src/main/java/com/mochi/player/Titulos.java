package com.mochi.player;

import android.content.Context;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Películas y series de TMDB para las pantallas de Mochi Play: buscar, leer su ficha y sus capítulos, elegir con qué se
 * ven y reproducir. Solo datos y acciones; la pantalla es FichaTitulo. Lo que dice «red» va fuera del hilo principal, y
 * si falla lanza IOException con el motivo listo para mostrar.
 */
public final class Titulos {
    private Titulos() { }

    /** [clave]: «pelicula:299536» o «serie:1396» (número de TMDB). */
    public static final class Titulo {
        public final String clave, nombre, imagen, fondo, resumen, fecha;
        public final int anio; public final double nota; public final boolean serie, anime;
        final Catalog.Title t;
        Titulo(Catalog.Title t) {
            this.t = t; serie = t.kind == Catalog.Kind.SERIES; clave = clave(serie, t.tmdbId); nombre = t.name; imagen = t.imageUrl; fondo = t.backdropUrl;
            resumen = t.overview == null ? "" : t.overview; fecha = t.date; anio = t.year; nota = t.rating; anime = t.anime;
        }
    }
    public static final class Temporada {
        public final int numero, capitulos; public final String nombre;
        Temporada(Catalog.Season s) { numero = s.number; capitulos = s.episodes; nombre = s.name; }
    }
    public static final class Capitulo {
        public final int temporada, numero, minutos; public final String nombre, resumen, imagen, fecha;
        final Catalog.Episode e;
        Capitulo(Catalog.Episode e) {
            this.e = e; temporada = e.season; numero = e.number; minutos = (int) (e.durationMs / 60000L); nombre = e.name == null ? "" : e.name;
            resumen = e.overview == null ? "" : e.overview; imagen = e.still; fecha = e.airDate;
        }
    }
    public static final class Ficha {
        public final Titulo titulo; public final int minutos; public final String generos;
        public final List<Temporada> temporadas = new ArrayList<>();
        Ficha(Titulo t, org.json.JSONObject o) {
            titulo = t; minutos = o.optInt("runtime", 0);
            StringBuilder g = new StringBuilder();
            org.json.JSONArray a = o.optJSONArray("genres");
            for (int i = 0; a != null && i < a.length() && i < 3; i++) {
                String n = a.optJSONObject(i) == null ? "" : a.optJSONObject(i).optString("name", "");
                if (!n.isEmpty()) g.append(g.length() > 0 ? ", " : "").append(n);
            }
            generos = g.toString();
            for (Catalog.Season s : Catalog.Tmdb.temporadas(o)) temporadas.add(new Temporada(s));
        }
    }

    static String clave(boolean serie, long id) { return (serie ? "serie:" : "pelicula:") + id; }
    /** Lo que llega en un pedido de abrir se revisa antes de usarlo. */
    public static boolean claveValida(String c) { return c != null && c.matches("(pelicula|serie):[1-9]\\d{0,8}"); }

    /** Lo último que se vio en una búsqueda: la ficha aparece al instante y se completa sola. */
    private static final Map<String, Titulo> VISTOS = new LinkedHashMap<String, Titulo>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Titulo> e) { return size() > 120; }
    };
    public static Titulo recordado(String clave) { synchronized (VISTOS) { return VISTOS.get(clave); } }
    private static Titulo guardar(Titulo t) { synchronized (VISTOS) { VISTOS.put(t.clave, t); } return t; }

    /**
     * Tendencias de la semana en TMDB: películas o series. Sin [red], lo guardado (al instante). El anime queda fuera: tiene
     * su propia ficha, con sus temporadas y tu seguimiento. Con [red] puede fallar; nunca en el hilo principal.
     */
    public static List<Titulo> tendencias(Context c, boolean series, boolean red) throws IOException {
        HomeFeed.Listas l;
        try { l = red ? HomeFeed.alDia(c, tmdb(c), false) : HomeFeed.guardadas(c); } catch (Catalog.CatalogException e) { throw new IOException(e.getMessage(), e); }
        List<Titulo> out = new ArrayList<>();
        if (l.hora == 0) return out;   // lo guardó una versión anterior: no dice qué es anime
        List<Catalog.Title> de = l.de.get(series ? "tv" : "pelis");
        if (de != null) for (Catalog.Title t : de) if (!t.anime && t.tmdbId > 0) out.add(guardar(new Titulo(t)));
        return out;
    }

    private static Catalog.Tmdb tmdb(Context c) throws IOException {
        Catalog.CatalogProvider p = Catalog.current(c);
        if (p instanceof Catalog.Tmdb) return (Catalog.Tmdb) p;
        throw new IOException("Falta la clave de TMDB (Ajustes › Fuentes y claves)");
    }

    /**
     * Películas y series con ese nombre, en el orden de TMDB. También por ID: «tt0903747» o «tmdb 1396»; un número solo es
     * primero un nombre («1917», «86») y solo si no hay ninguno, un ID. Red.
     */
    public static Pagina buscar(Context c, String q, int pagina) throws IOException {
        List<Titulo> out = new ArrayList<>();
        int total = 1;
        if (q == null || q.trim().length() < 2 || pagina < 1) return new Pagina(out, false);
        try {
            Catalog.Tmdb p = tmdb(c);
            List<Catalog.Title> l = new ArrayList<>();
            if (!esId(q)) total = p.porNombre(q.trim(), pagina, l);
            if (l.isEmpty() && pagina == 1 && total <= 1 && Catalog.parseId(q) != null) l = p.search(q.trim());
            for (Catalog.Title t : l) if (t.tmdbId > 0) out.add(guardar(new Titulo(t)));
        } catch (Catalog.CatalogException e) { throw new IOException(e.getMessage()); }
        return new Pagina(out, pagina < Math.min(total, MAX_PAGINAS));
    }

    /** Una tanda de resultados y si quedan más. Una tanda puede venir vacía (eran personas) y aun así haber más. */
    public static final class Pagina {
        public final List<Titulo> titulos; public final boolean hayMas;
        Pagina(List<Titulo> titulos, boolean hayMas) { this.titulos = titulos; this.hayMas = hayMas; }
    }
    /** TMDB no entrega más allá de la página 500. */
    private static final int MAX_PAGINAS = 500;

    /** La recuerda para que su ficha aparezca al instante, y devuelve su clave. null si no tiene número de TMDB. */
    static String recordar(Catalog.Title t) { return t == null || t.tmdbId <= 0 ? null : guardar(new Titulo(t)).clave; }

    /** ¿Lo escrito es claramente un ID? Entonces se muestra tal cual, aunque sea anime. */
    public static boolean esId(String q) { return q != null && (Catalog.IMDB.matcher(q).find() || q.trim().matches("(?i)tmdb[:\\s]*\\d{1,9}")); }

    /** La ficha completa, con sus temporadas. Red. */
    public static Ficha ficha(Context c, String clave) throws IOException {
        if (!claveValida(clave)) throw new IOException("Ese título no existe");
        boolean serie = clave.startsWith("serie:");
        try {
            Catalog.Tmdb p = tmdb(c);
            org.json.JSONObject o = p.ficha(serie ? Catalog.Kind.SERIES : Catalog.Kind.MOVIE, Long.parseLong(clave.substring(clave.indexOf(':') + 1)));
            Catalog.Title t = Catalog.Tmdb.title(o, serie ? Catalog.Kind.SERIES : Catalog.Kind.MOVIE, null, null);
            if (t == null) throw new IOException("TMDB no tiene ese título");
            return new Ficha(guardar(new Titulo(t)), o);
        } catch (Catalog.CatalogException e) { throw new IOException(e.getMessage()); }
    }

    /** Los capítulos de una temporada. Red. */
    public static List<Capitulo> capitulos(Context c, Titulo t, int temporada) throws IOException {
        List<Capitulo> out = new ArrayList<>();
        try {
            for (Catalog.Episode e : tmdb(c).episodes(t.t, new Catalog.Season(temporada, "", 0))) out.add(new Capitulo(e));
        } catch (Catalog.CatalogException e) { throw new IOException(e.getMessage()); }
        return out;
    }

    /** El último capítulo que abriste: {temporada, número}, o null. */
    public static int[] ultimo(Context c, Titulo t) { return Reproducir.ultimo(c, t.t.id); }

    /** Abre la película ([e] null) o el capítulo. [r] responde en el hilo principal. */
    public static void reproducir(Context c, Titulo t, Capitulo e, Motor.AlAbrir r) {
        Reproducir.abrir(c, Catalog.current(c), t.t, e == null ? null : e.e, r);
    }

    // ---------------------------------------------------------------- «Fuente» de la ficha

    /** Una forma de elegir servidor. [valor] es lo que se guarda. */
    public static final class Servidor {
        public final String valor, nombre, detalle;
        Servidor(String valor, String nombre, String detalle) { this.valor = valor; this.nombre = nombre; this.detalle = detalle; }
    }
    public static List<Servidor> servidores() {
        List<Servidor> out = new ArrayList<>();
        out.add(new Servidor(BingeApi.DEFAULT_SERVER, "Automática", "Prueba los servidores HD en orden: lo más fluido"));
        out.add(new Servidor(BingeApi.FOUR_K, "4K primero", "Más calidad; puede trabarse"));
        out.add(new Servidor("", "Orden del sitio", "Lo que elija BingeAPI"));
        for (String[] x : BingeApi.SERVERS) out.add(new Servidor(x[0], x[1], x[2] + " · servidor " + x[0]));
        return out;
    }
    public static String servidor(Context c) { return Reproducir.servidor(c); }
    /** false si no es válido (no se guarda). Admite varios separados por coma, en orden. */
    public static boolean ponerServidor(Context c, String valor) { return Reproducir.ponerServidor(c, valor); }
    /** Para el botón: «automática», «4K primero», «94 → 88»… */
    public static String nombreServidor(String valor) {
        return BingeApi.DEFAULT_SERVER.equals(valor) ? "automática" : valor.contains(",") || valor.isEmpty() ? BingeApi.prefName(valor) : solo(valor);
    }
    private static String solo(String n) { for (String[] x : BingeApi.SERVERS) if (x[0].equals(n)) return x[1] + " " + x[2]; return n; }
    public static boolean subtitulos(Context c) { return Reproducir.subtitulos(c); }
    public static void ponerSubtitulos(Context c, boolean si) { Reproducir.ponerSubtitulos(c, si); }
}
