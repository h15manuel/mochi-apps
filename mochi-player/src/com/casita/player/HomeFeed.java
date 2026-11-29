package com.casita.player;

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

    final Context c;
    final Map<String, List<Catalog.Title>> lists = new LinkedHashMap<>();
    long tmdbTime;
    Muvix.Home muvix;
    String muvixError, tmdbError;
    boolean loading;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    HomeFeed(Context c) {
        this.c = c.getApplicationContext();
        readCache();
        muvix = Muvix.cached();
        MuvixTmdb.apply(c, muvix);
    }

    List<Catalog.Title> list(String key) { List<Catalog.Title> l = lists.get(key); return l == null ? new ArrayList<>() : l; }

    boolean hasTmdb() { return Secrets.has(c, Secrets.TMDB); }

    /** Refresca lo que esté vencido (o todo, con force). */
    void refresh(final boolean force, final Listener l) {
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
