package com.mochi.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Lo que muestra el inicio: listas de TMDB (si hay clave) y la cartelera de Muvix Talca.
 * Arranca con lo guardado en disco (se ve al instante) y refresca en segundo plano:
 * TMDB cada 6 h, Muvix cada 30 min. Avisa en el hilo principal cuando hay algo nuevo.
 */
final class HomeFeed {
    /** Listas de TMDB: clave → ruta de la API. */
    static final String[][] LISTS = {
        { "trend", "trending/all/week" },
        { "now", "movie/now_playing" },
        { "soon", "movie/upcoming" },
        { "tv", "trending/tv/week" },
        { "pelis", "trending/movie/week" },
    };
    static final long TMDB_TTL = 6 * 3600_000L;

    interface Listener { void changed(); }
    /** Avisa cuando llegan los horarios de una película (solo cambia el texto de su carátula). */
    Listener onSummary;

    final Context c;
    final Map<String, List<Catalog.Title>> lists = new LinkedHashMap<>();
    long tmdbTime;
    Muvix.Home muvix;
    /** Últimos capítulos de las fuentes de anime (cada 20 min). */
    volatile List<FuenteWeb.Serie> anime = new ArrayList<>();
    private long animeTime;
    private boolean animeAndando;
    /** Cartelera agrupada (una película = todas sus versiones) y sus funciones ya unidas (clave: Movie.key). */
    List<MuvixParse.Movie> nowMovies = new ArrayList<>(), soonMovies = new ArrayList<>();
    final Map<String, MuvixParse.Detail> merged = new java.util.concurrent.ConcurrentHashMap<>();
    String muvixError, tmdbError;
    boolean loading;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    HomeFeed(Context c) {
        this.c = c.getApplicationContext();
        readCache();
        muvix = Muvix.cached();
        MuvixTmdb.apply(c, muvix);
        regroup();
    }

    void regroup() {
        if (muvix == null) return;
        nowMovies = MuvixParse.group(muvix.now);
        soonMovies = MuvixParse.group(muvix.soon);
    }

    /** Resumen de funciones para la carátula (null si todavía no se cargaron). */
    String summary(MuvixParse.Movie m) {
        MuvixParse.Detail d = merged.get(m.key);
        if (d == null) return null;
        String s = MuvixParse.summary(d, java.util.Calendar.getInstance());
        return s != null ? s : m.presale ? "Preventa · sin horarios aún" : "Sin funciones en Talca";
    }

    /** Ficha unida de una película (todas sus versiones). Fuera del hilo principal. */
    MuvixParse.Detail load(MuvixParse.Movie m) throws Exception {
        MuvixParse.Detail d = Cine.unir(c, m);
        merged.put(m.key, d);
        return d;
    }

    List<Catalog.Title> list(String key) { List<Catalog.Title> l = lists.get(key); return l == null ? new ArrayList<>() : l; }

    /** ¿Hay clave de TMDB, propia de la tele o incluida al compilar? */
    boolean hasTmdb() { return com.mochi.guide.net.Secrets.de(c).has(com.mochi.guide.net.Secrets.TMDB); }

    /** Refresca lo que esté vencido (o todo, con force). */
    void refresh(final boolean force, final Listener l) {
        if (!animeAndando && (force || anime.isEmpty() || System.currentTimeMillis() - animeTime > 20 * 60_000L)) {
            animeAndando = true;   // aparte: si el sitio no responde, no atrasa la portada
            new Thread(() -> {
                try {
                    List<FuenteWeb.Serie> todos = Novedades.leer(c, force);
                    final List<FuenteWeb.Serie> a = new ArrayList<>(todos.subList(0, Math.min(24, todos.size())));
                    if (!a.isEmpty()) main.post(() -> { animeTime = System.currentTimeMillis(); anime = a; if (l != null) l.changed(); });
                } catch (Exception ignored) { }   // sin la fila, nada más
                main.post(() -> animeAndando = false);
            }, "anime-nuevo").start();
        }
        if (loading) return;
        loading = true;
        io.execute(() -> {
            boolean changed = false;
            // Muvix
            try {
                Muvix.Home h = Muvix.home(c, force);
                if (h != muvix) { muvix = h; changed = true; }
                muvixError = null;
            } catch (Exception e) {
                if (muvix == null) muvix = Muvix.cached();
                muvixError = "No pude leer la cartelera de Muvix" + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")");
                changed = true;
            }
            // TMDB (también da las carátulas y datos de la cartelera de Muvix)
            Catalog.CatalogProvider p = Catalog.current(c);
            MuvixTmdb.apply(c, muvix);
            if (p instanceof Catalog.Tmdb && muvix != null && MuvixTmdb.resolve(c, muvix, (Catalog.Tmdb) p)) changed = true;
            // cartelera agrupada y horarios de cada película (para el resumen de la carátula)
            if (muvix != null) {
                final List<MuvixParse.Movie> now = MuvixParse.group(muvix.now), soon = MuvixParse.group(muvix.soon);
                main.post(() -> { nowMovies = now; soonMovies = soon; });
                for (MuvixParse.Movie m : now) {
                    try { load(m); } catch (Exception ignored) { }
                    if (onSummary != null) main.post(onSummary::changed);   // se van mostrando de a una, sin redibujar todo
                }
            }
            if (p instanceof Catalog.Tmdb && (force || System.currentTimeMillis() - tmdbTime > TMDB_TTL || lists.isEmpty())) {
                try {
                    final Listas g = alDia(c, (Catalog.Tmdb) p, force);
                    tmdbError = null;
                    main.post(() -> { lists.clear(); lists.putAll(g.de); });
                    tmdbTime = g.hora;
                    changed = true;
                } catch (Catalog.CatalogException e) {
                    tmdbError = e.getMessage();
                    changed = true;
                }
            }
            final boolean ch = changed;
            main.post(() -> { loading = false; if (ch && l != null) l.changed(); });
        });
    }

    // ---------------------------------------------------------------- caché en disco

    /** Las listas de TMDB y cuándo se leyeron. Las usan la portada anterior y las tendencias de Inicio. */
    static final class Listas { long hora; final Map<String, List<Catalog.Title>> de = new LinkedHashMap<>(); }

    private static File file(Context c) { return new File(c.getCacheDir(), "home_tmdb.json"); }

    /** Lo guardado (al instante). Vacío si nunca se leyó. */
    static Listas guardadas(Context c) {
        Listas g = new Listas();
        try {
            File f = file(c);
            if (!f.exists()) return g;
            JSONObject o = new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            g.hora = o.optLong("time");
            for (String[] x : LISTS) {
                JSONArray a = o.optJSONArray(x[0]);
                if (a == null) g.hora = 0;   // lo guardó una versión sin esa lista: se vuelve a pedir
                List<Catalog.Title> l = new ArrayList<>();
                if (a != null) for (int i = 0; i < a.length(); i++) l.add(Catalog.Title.from(a.getJSONObject(i)));
                g.de.put(x[0], l);
            }
        } catch (Exception e) { return new Listas(); }
        return g;
    }

    /** Las listas al día: lo guardado si tiene menos de 6 h; si no, se piden a TMDB y se guardan. Red. */
    static synchronized Listas alDia(Context c, Catalog.Tmdb p, boolean force) throws Catalog.CatalogException {
        Listas g = guardadas(c);
        if (!force && g.hora > 0 && System.currentTimeMillis() - g.hora < TMDB_TTL) return g;
        Listas n = new Listas();
        for (String[] x : LISTS) n.de.put(x[0], p.list(x[1]));
        n.hora = System.currentTimeMillis();
        try {
            JSONObject o = new JSONObject().put("time", n.hora);
            for (Map.Entry<String, List<Catalog.Title>> e : n.de.entrySet()) {
                JSONArray a = new JSONArray();
                for (Catalog.Title t : e.getValue()) a.put(t.json());
                o.put(e.getKey(), a);
            }
            File tmp = new File(c.getCacheDir(), "home_tmdb.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(o.toString().getBytes("UTF-8")); }
            tmp.renameTo(file(c));
        } catch (Exception ignored) { }
        return n;
    }

    private void readCache() { Listas g = guardadas(c); tmdbTime = g.hora; lists.putAll(g.de); }

    /** Al cambiar la clave de TMDB: se olvida lo guardado. */
    void reset() { lists.clear(); tmdbTime = 0; file(c).delete(); }
}
