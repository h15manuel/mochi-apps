package com.mochi.player;

import android.content.Context;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Catálogo de películas y series: modelo de datos y la capa {@link CatalogProvider} (solo METADATOS: buscar,
 * temporadas y episodios). La reproducción no pasa por aquí: {@link BingeApi} arma el enlace público del embed
 * y {@link EmbedActivity} lo abre en un WebView. Nada de este paquete extrae ni guarda enlaces de video.
 *
 * Proveedores:
 * - {@link Tmdb}: API oficial de TMDB, si hay una clave cargada en el aparato ({@link Secrets}).
 * - {@link Manual}: sin clave; acepta IDs IMDb (tt…) o TMDB (números) escritos a mano.
 * Todos los métodos de red se llaman fuera del hilo principal.
 */
final class Catalog {
    private Catalog() { }

    enum Kind { MOVIE, SERIES }

    static String tipo(Kind k) { return k == Kind.SERIES ? "Serie" : "Película"; }
    /** «2018 · Película». */
    static String linea(Title t) { return (t.year > 0 ? t.year + " · " : "") + tipo(t.kind); }

    /** Una película o serie. id: el identificador externo tal cual (IMDb «tt…» o TMDB numérico). */
    static final class Title {
        final String id, idSource, name, imageUrl, overview;   // idSource: "imdb" o "tmdb"
        final int year;      // 0 = no se sabe
        final Kind kind;
        final boolean manual;
        String backdropUrl, date;   // fondo grande (w1280) y fecha de estreno «2026-12-17», si TMDB los trae
        double rating;              // nota de TMDB (0 = no hay)
        boolean anime;              // animación japonesa: la busca AniList y se ve en AnimeAV1
        long tmdbId;                // ID numérico de TMDB (0 = no se sabe)
        Title(String id, String idSource, String name, int year, Kind kind, String imageUrl, String overview, boolean manual) {
            this.id = id; this.idSource = idSource; this.name = name; this.year = year; this.kind = kind;
            this.imageUrl = imageUrl; this.overview = overview; this.manual = manual;
        }

        org.json.JSONObject json() {
            org.json.JSONObject o = new org.json.JSONObject();
            try {
                o.put("id", id).put("src", idSource).put("n", name).put("y", year).put("k", kind.name()).put("i", imageUrl).put("o", overview)
                        .put("b", backdropUrl).put("d", date).put("r", rating).put("t", tmdbId).put("a", anime);
            } catch (Exception ignored) { }
            return o;
        }

        static Title from(org.json.JSONObject o) {
            Title t = new Title(o.optString("id"), o.optString("src", "tmdb"), o.optString("n"), o.optInt("y"), Kind.valueOf(o.optString("k", "MOVIE")),
                    o.isNull("i") ? null : o.optString("i", null), o.optString("o", ""), false);
            t.backdropUrl = o.isNull("b") ? null : o.optString("b", null);
            t.date = o.isNull("d") ? null : o.optString("d", null);
            t.rating = o.optDouble("r", 0);
            t.tmdbId = o.optLong("t", 0);
            t.anime = o.optBoolean("a", false);
            if (t.tmdbId > 0) Tmdb.TMDB_IDS.put(t, t.tmdbId);
            return t;
        }
    }

    static final class Season {
        final int number, episodes;   // episodes: 0 = no se sabe
        final String name;
        Season(int number, String name, int episodes) { this.number = number; this.name = name; this.episodes = episodes; }
    }

    static final class Episode {
        final int season, number;
        final String name;
        final long durationMs;   // 0 = no se sabe
        String airDate;          // «2026-12-17», si TMDB la trae
        String still, overview;  // imagen del capítulo y su resumen (TMDB), si hay
        Episode(int season, int number, String name, long durationMs) { this.season = season; this.number = number; this.name = name; this.durationMs = durationMs; }
    }

    /** Error para mostrar en pantalla. */
    static class CatalogException extends Exception {   // AnimeAv1.Todavia la extiende
        CatalogException(String userMessage) { super(userMessage); }
        CatalogException(String userMessage, Throwable cause) { super(userMessage, cause); }
    }

    /** Fuente de metadatos. La pantalla no sabe cuál es. */
    interface CatalogProvider {
        String name();
        /** Busca por título (o por ID). Lista vacía = sin resultados. */
        List<Title> search(String query) throws CatalogException;
        List<Season> seasons(Title series) throws CatalogException;
        List<Episode> episodes(Title series, Season season) throws CatalogException;
    }

    /** TMDB con la clave del aparato (Ajustes/ADB) o, si no hay, la que vino al compilar; si ninguna, búsqueda manual por ID. */
    static CatalogProvider current(Context c) {
        // La caja única de claves: la propia del aparato o, si no hay, la incluida al compilar.
        String key = com.mochi.guide.net.Secrets.de(c).get(com.mochi.guide.net.Secrets.TMDB);
        return key == null || key.isEmpty() ? new Manual() : new Tmdb(key);
    }

    // ---------------------------------------------------------------- IDs escritos a mano

    static final Pattern IMDB = Pattern.compile("(?i)\\b(tt\\d{5,10})\\b");
    /** Un número solo (o «tmdb 1396»), con temporada y episodio opcionales detrás. */
    static final Pattern TMDB_NUM = Pattern.compile("(?i)(?:tmdb[:\\s]*)?(\\d{1,9})(?:\\s.*)?");
    /** «… 2 5», «… S02E05», «… 2x5»: temporada y episodio al final. */
    static final Pattern SE = Pattern.compile("(?i)(?:s(\\d{1,3})\\s*e(\\d{1,4})|(\\d{1,3})\\s*x\\s*(\\d{1,4})|\\s(\\d{1,3})\\s+(\\d{1,4}))\\s*$");

    static boolean validId(String id) { return id != null && id.matches("tt\\d{5,10}|\\d{1,9}"); }

    /** Lo que se escribió como ID: [id, fuente] o null si no es un ID. */
    static String[] parseId(String q) {
        Matcher m = IMDB.matcher(q);
        if (m.find()) return new String[] { m.group(1).toLowerCase(Locale.ROOT), "imdb" };
        m = TMDB_NUM.matcher(q.trim());
        if (m.matches()) return new String[] { m.group(1), "tmdb" };
        return null;
    }

    /** Temporada y episodio al final de lo escrito: [t, e] o null. */
    static int[] parseSE(String q) {
        Matcher m = SE.matcher(" " + q.trim());
        if (!m.find()) return null;
        for (int g = 1; g <= 5; g += 2) if (m.group(g) != null) return new int[] { Integer.parseInt(m.group(g)), Integer.parseInt(m.group(g + 1)) };
        return null;
    }

    /** Sin clave de TMDB: un ID se ofrece como película y como serie (no hay forma de saber cuál es). */
    static final class Manual implements CatalogProvider {
        static final int MAX_SEASONS = 30, MAX_EPISODES = 50;
        @Override public String name() { return "búsqueda por ID (sin TMDB)"; }
        @Override public List<Title> search(String q) throws CatalogException {
            String[] id = parseId(q);
            if (id == null) throw new CatalogException("Aquí se busca por ID.\nEscribe un ID de IMDb (tt0903747) o de TMDB (1396).\nPara series puedes sumar temporada y episodio: «tt0903747 2 5».");
            List<Title> out = new ArrayList<>();
            String src = id[1].equals("imdb") ? "IMDb " : "TMDB ";
            out.add(new Title(id[0], id[1], src + id[0], 0, Kind.MOVIE, null, "Película con el ID " + src + id[0] + ".", true));
            out.add(new Title(id[0], id[1], src + id[0], 0, Kind.SERIES, null, "Serie con el ID " + src + id[0] + ".", true));
            return out;
        }
        @Override public List<Season> seasons(Title s) {
            List<Season> out = new ArrayList<>();
            for (int i = 1; i <= MAX_SEASONS; i++) out.add(new Season(i, "Temporada " + i, 0));
            return out;
        }
        @Override public List<Episode> episodes(Title s, Season x) {
            List<Episode> out = new ArrayList<>();
            for (int i = 1; i <= MAX_EPISODES; i++) out.add(new Episode(x.number, i, null, 0));
            return out;
        }
    }

    // ---------------------------------------------------------------- TMDB (API oficial v3)

    /**
     * Endpoints documentados en developer.themoviedb.org: /search/multi, /find/{imdb_id}, /tv/{id},
     * /tv/{id}/season/{n} e imágenes en image.tmdb.org. La clave puede ser la «API Key» (v3, va como api_key)
     * o el «API Read Access Token» (v4, va como Authorization: Bearer). Nunca se registra.
     */
    static final class Tmdb implements CatalogProvider {
        static final String API = "https://api.themoviedb.org/3", IMG = "https://image.tmdb.org/t/p/w342",
                BACKDROP = "https://image.tmdb.org/t/p/w1280", LANG = "es-MX";
        private final String key;
        Tmdb(String key) { this.key = key.trim(); }
        private boolean bearer() { return key.startsWith("eyJ"); }

        @Override public String name() { return "TMDB"; }

        @Override public List<Title> search(String q) throws CatalogException {
            List<Title> out = new ArrayList<>();
            String[] id = parseId(q);
            if (id != null && id[1].equals("imdb")) {
                JSONObject r = get("/find/" + id[0], "external_source", "imdb_id");
                addAll(out, r.optJSONArray("movie_results"), Kind.MOVIE, id[0], "imdb");
                addAll(out, r.optJSONArray("tv_results"), Kind.SERIES, id[0], "imdb");
                return out;
            }
            if (id != null) {   // número: puede ser película o serie en TMDB
                for (Kind k : Kind.values()) {
                    try { JSONObject o = get((k == Kind.MOVIE ? "/movie/" : "/tv/") + id[0]); Title t = title(o, k, null, null); if (t != null) out.add(t); }
                    catch (CatalogException notFound) { /* no existe con ese tipo */ }
                }
            }
            porNombre(q, 1, out);
            return out;
        }

        /** Películas y series con ese nombre, en el orden de TMDB, de a una página. Devuelve cuántas páginas hay en total. */
        int porNombre(String q, int pagina, List<Title> out) throws CatalogException {
            JSONObject r = get("/search/multi", "query", q, "include_adult", "false", "page", String.valueOf(pagina));
            JSONArray a = r.optJSONArray("results");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String mt = o.optString("media_type");
                Title t = mt.equals("movie") ? title(o, Kind.MOVIE, null, null) : mt.equals("tv") ? title(o, Kind.SERIES, null, null) : null;
                if (t != null && !has(out, t)) out.add(t);
            }
            return r.optInt("total_pages", 1);
        }

        private static boolean has(List<Title> l, Title t) {
            for (Title x : l) if (x.kind == t.kind && x.id.equals(t.id)) return true;
            return false;
        }

        /**
         * Listas para el inicio: «trending/all/week», «trending/movie/week», «trending/tv/week»,
         * «movie/now_playing» y «movie/upcoming» (estas dos con region=CL: lo que está y lo que llega a los cines de Chile).
         */
        List<Title> list(String path) throws CatalogException {
            JSONObject r = path.startsWith("movie/") ? get("/" + path, "region", "CL") : get("/" + path);
            List<Title> out = new ArrayList<>();
            JSONArray a = r.optJSONArray("results");
            Kind fixed = path.startsWith("movie/") || path.startsWith("trending/movie") ? Kind.MOVIE : path.startsWith("trending/tv") ? Kind.SERIES : null;
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String mt = o.optString("media_type", "");
                Kind k = fixed != null ? fixed : mt.equals("movie") ? Kind.MOVIE : mt.equals("tv") ? Kind.SERIES : null;
                if (k == null) continue;
                Title t = title(o, k, null, null);
                if (t != null && !has(out, t)) out.add(t);
            }
            return out;
        }

        /** Ficha completa (idioma y nombre originales, fecha de estreno). */
        JSONObject ficha(Title t) throws CatalogException { return ficha(t.kind, tmdbId(t)); }
        JSONObject ficha(Kind k, long id) throws CatalogException { return get((k == Kind.MOVIE ? "/movie/" : "/tv/") + id); }

        /** Búsqueda de películas para emparejar la cartelera de Muvix (resultados tal cual vienen de TMDB). */
        List<JSONObject> searchMovie(String q, int year) throws CatalogException {
            JSONObject r = year > 0 ? get("/search/movie", "query", q, "include_adult", "false", "year", String.valueOf(year))
                    : get("/search/movie", "query", q, "include_adult", "false", "region", "CL");
            List<JSONObject> out = new ArrayList<>();
            JSONArray a = r.optJSONArray("results");
            if (a != null) for (int i = 0; i < a.length() && i < 8; i++) { JSONObject o = a.optJSONObject(i); if (o != null) out.add(o); }
            return out;
        }

        private void addAll(List<Title> out, JSONArray a, Kind k, String keepId, String keepSrc) {
            if (a != null) for (int i = 0; i < a.length(); i++) { Title t = title(a.optJSONObject(i), k, keepId, keepSrc); if (t != null) out.add(t); }
        }

        /** keepId: si se buscó por IMDb, se conserva ese ID externo para el embed. */
        static Title title(JSONObject o, Kind k, String keepId, String keepSrc) {
            if (o == null || !o.has("id")) return null;
            String name = o.optString(k == Kind.MOVIE ? "title" : "name", "");
            if (name.isEmpty()) name = o.optString(k == Kind.MOVIE ? "original_title" : "original_name", "");
            if (name.isEmpty()) return null;
            String date = o.optString(k == Kind.MOVIE ? "release_date" : "first_air_date", "");
            int year = 0;
            if (date.length() >= 4) try { year = Integer.parseInt(date.substring(0, 4)); } catch (NumberFormatException ignored) { }
            String poster = o.optString("poster_path", "");
            String id = keepId != null ? keepId : String.valueOf(o.optLong("id"));
            String src = keepSrc != null ? keepSrc : "tmdb";
            Title t = new Title(id, src, name, year, k, poster.isEmpty() || poster.equals("null") ? null : IMG + poster, o.optString("overview", ""), false);
            String bd = o.optString("backdrop_path", "");
            t.backdropUrl = bd.isEmpty() || bd.equals("null") ? null : BACKDROP + bd;
            t.date = date.isEmpty() ? null : date;
            t.rating = o.optDouble("vote_average", 0);
            t.tmdbId = o.optLong("id");
            t.anime = esAnime(o);
            TMDB_IDS.put(t, t.tmdbId);
            return t;
        }

        /** Animación (género 16) hecha en japonés. La búsqueda trae «genre_ids»; la ficha, «genres». */
        static boolean esAnime(JSONObject o) {
            if (!"ja".equals(o.optString("original_language"))) return false;
            JSONArray ids = o.optJSONArray("genre_ids"), g = o.optJSONArray("genres");
            for (int i = 0; ids != null && i < ids.length(); i++) if (ids.optInt(i) == 16) return true;
            for (int i = 0; g != null && i < g.length(); i++) if (g.optJSONObject(i) != null && g.optJSONObject(i).optInt("id") == 16) return true;
            return false;
        }

        /** ID numérico de TMDB de cada resultado (para pedir temporadas aunque el ID externo sea de IMDb). */
        static final java.util.WeakHashMap<Title, Long> TMDB_IDS = new java.util.WeakHashMap<>();

        private static long tmdbId(Title t) throws CatalogException {
            if (t.tmdbId > 0) return t.tmdbId;
            Long n = TMDB_IDS.get(t);
            if (n != null) return n;
            if (t.id.matches("\\d+")) return Long.parseLong(t.id);
            throw new CatalogException("No tengo el ID de TMDB de esta serie.");
        }

        @Override public List<Season> seasons(Title s) throws CatalogException { return temporadas(get("/tv/" + tmdbId(s))); }

        /** Las temporadas que trae la ficha de una serie. */
        static List<Season> temporadas(JSONObject o) {
            List<Season> out = new ArrayList<>();
            JSONArray a = o.optJSONArray("seasons");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null) continue;
                int n = x.optInt("season_number", -1);
                if (n < 1) continue;   // BingeAPI no tiene la temporada 0 (especiales)
                String name = x.optString("name", "");
                out.add(new Season(n, name.isEmpty() ? "Temporada " + n : name, x.optInt("episode_count", 0)));
            }
            return out;
        }

        @Override public List<Episode> episodes(Title s, Season x) throws CatalogException {
            JSONObject o = get("/tv/" + tmdbId(s) + "/season/" + x.number);
            List<Episode> out = new ArrayList<>();
            JSONArray a = o.optJSONArray("episodes");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject e = a.optJSONObject(i);
                if (e == null) continue;
                int n = e.optInt("episode_number", 0);
                if (n <= 0) continue;
                Episode ep = new Episode(x.number, n, e.optString("name", null), e.optInt("runtime", 0) * 60000L);
                String st = e.optString("still_path", "");
                ep.still = st.isEmpty() || st.equals("null") ? null : "https://image.tmdb.org/t/p/w300" + st;
                ep.overview = e.optString("overview", "");
                ep.airDate = e.isNull("air_date") ? null : e.optString("air_date", null);
                out.add(ep);
            }
            return out;
        }

        /** GET con la clave; los pares son parámetros extra. Errores con texto para la pantalla. */
        private JSONObject get(String path, String... kv) throws CatalogException {
            Uri.Builder b = Uri.parse(API + path).buildUpon().appendQueryParameter("language", LANG);
            for (int i = 0; i + 1 < kv.length; i += 2) b.appendQueryParameter(kv[i], kv[i + 1]);
            if (!bearer()) b.appendQueryParameter("api_key", key);
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(b.build().toString()).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(10000);
                c.setRequestProperty("Accept", "application/json");
                if (bearer()) c.setRequestProperty("Authorization", "Bearer " + key);
                int code = c.getResponseCode();
                if (code == 401) throw new CatalogException("TMDB no aceptó la consulta (401). Prueba más tarde.");
                if (code == 404) throw new CatalogException("TMDB no tiene ese título.");
                if (code == 429) throw new CatalogException("TMDB pide esperar un poco (demasiadas consultas).");
                if (code >= 400) throw new CatalogException("TMDB respondió con error " + code + ".");
                try (InputStream in = c.getInputStream()) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0 && bo.size() < 4 * 1024 * 1024) bo.write(buf, 0, n);
                    return new JSONObject(bo.toString("UTF-8"));
                }
            } catch (CatalogException e) {
                throw e;
            } catch (java.net.UnknownHostException | java.net.SocketTimeoutException e) {
                throw new CatalogException("Sin conexión con TMDB. Revisa el internet.", e);
            } catch (Exception e) {
                throw new CatalogException("No pude leer la respuesta de TMDB.", e);   // sin la URL: lleva la clave
            } finally {
                if (c != null) c.disconnect();
            }
        }
    }
}
