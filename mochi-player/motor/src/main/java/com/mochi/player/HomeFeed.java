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
        List<MuvixParse.Detail> ds = new ArrayList<>();
        Exception last = null;
        for (MuvixParse.Film f : m.variants) {
            try { ds.add(Muvix.detail(c, f)); } catch (Exception e) { ds.add(null); last = e; }
        }
        boolean any = false;
        for (MuvixParse.Detail d : ds) any |= d != null;
        if (!any) throw last != null ? last : new Exception("Sin ficha");
        MuvixParse.Detail d = MuvixParse.merge(m, ds);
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
                    final List<FuenteWeb.Serie> a = FuenteWeb.nuevos();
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
                Map<String, List<Catalog.Title>> got = new LinkedHashMap<>();
                try {
                    for (String[] x : LISTS) got.put(x[0], ((Catalog.Tmdb) p).list(x[1]));
                    tmdbError = null;
                    final Map<String, List<Catalog.Title>> g = got;
                    main.post(() -> { lists.clear(); lists.putAll(g); });
                    tmdbTime = System.currentTimeMillis();
                    writeCache(got);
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

    private File file() { return new File(c.getCacheDir(), "home_tmdb.json"); }

    private void readCache() {
        try {
            File f = file();
            if (!f.exists()) return;
            JSONObject o = new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            tmdbTime = o.optLong("time");
            for (String[] x : LISTS) {
                JSONArray a = o.optJSONArray(x[0]);
                List<Catalog.Title> l = new ArrayList<>();
                if (a != null) for (int i = 0; i < a.length(); i++) l.add(Catalog.Title.from(a.getJSONObject(i)));
                lists.put(x[0], l);
            }
        } catch (Exception ignored) { }
    }

    private void writeCache(Map<String, List<Catalog.Title>> got) {
        try {
            JSONObject o = new JSONObject().put("time", System.currentTimeMillis());
            for (Map.Entry<String, List<Catalog.Title>> e : got.entrySet()) {
                JSONArray a = new JSONArray();
                for (Catalog.Title t : e.getValue()) a.put(t.json());
                o.put(e.getKey(), a);
            }
            File tmp = new File(c.getCacheDir(), "home_tmdb.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(o.toString().getBytes("UTF-8")); }
            tmp.renameTo(file());
        } catch (Exception ignored) { }
    }

    /** Al cambiar la clave de TMDB: se olvida lo guardado. */
    void reset() { lists.clear(); tmdbTime = 0; file().delete(); }
}
