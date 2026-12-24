package com.mochi.player;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Las listas de TMDB que usan Inicio (tendencias) y Airi: se guardan en disco y se piden de nuevo cada 6 horas. */
final class HomeFeed {
    private HomeFeed() { }
    /** Clave → ruta de la API. */
    static final String[][] LISTS = {
        { "trend", "trending/all/week" },
        { "soon", "movie/upcoming" },
        { "tv", "trending/tv/week" },
        { "pelis", "trending/movie/week" },
    };
    static final long TMDB_TTL = 6 * 3600_000L;

    /** Las listas de TMDB y cuándo se leyeron.  */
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
}
