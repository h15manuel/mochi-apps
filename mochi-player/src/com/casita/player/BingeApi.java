package com.casita.player;

import android.net.Uri;

/**
 * Enlaces públicos de embed de BingeAPI, con las rutas documentadas:
 *   película: https://bingeapi.st/embed/movie/{id}?sub_lang=spa&servers=94
 *   serie:    https://bingeapi.st/embed/tv/{id}/{season}/{episode}?sub_lang=spa&servers=94
 * {id}: IMDb (tt…) o TMDB numérico, tal cual.
 *
 * Solo arma el URL del embed: no lo descarga, no lee su contenido ni busca los videos que hay dentro.
 * El dominio es fijo: no se cambia ni se prueba otro automáticamente, y no pasa por ningún proxy.
 */
final class BingeApi {
    private BingeApi() { }

    static final String HOST = "bingeapi.st";
    static final String BASE = "https://" + HOST + "/embed/";
    /** Por defecto: todos los servidores que la documentación declara 4K, en orden (si uno falla, prueba el siguiente). */
    static final String FOUR_K = "94,80,84,87,88";
    /** Los que la documentación declara HD: más livianos, se traban menos en la TCL. Es el predeterminado. */
    static final String HD = "81,82,85,86,91,92,93";
    static final String DEFAULT_SERVER = HD;

    /** Nombre corto de una preferencia de servidores para mostrar. */
    static String prefName(String s) {
        if (s == null || s.isEmpty()) return "orden del sitio";
        if (FOUR_K.equals(s)) return "4K primero";
        if (HD.equals(s)) return "HD primero";
        return s.contains(",") ? s.replace(",", " → ") : serverName(s);
    }

    /** Servidores que lista la documentación (bingeapi.com/docs, «servers»): número, nombre y calidad declarada. */
    static final String[][] SERVERS = {
        { "94", "Tarazed", "4K" }, { "80", "Sirius", "4K" }, { "84", "Wezen", "4K" }, { "87", "Yildun", "4K" }, { "88", "Nashira", "4K" },
        { "81", "Aldebaran", "HD" }, { "82", "Fomalhaut", "HD" }, { "85", "Markab", "HD" }, { "86", "Vega", "HD" },
        { "91", "Ogma", "HD" }, { "92", "Botein", "HD" }, { "93", "Mira", "HD" },
    };

    /** «servers»: uno o varios números separados por coma; se prueban en ese orden. */
    static boolean validServers(String s) { return s != null && s.matches("\\d{1,4}(,\\d{1,4}){0,11}"); }

    /** Calidad declarada por la documentación para un nombre de servidor («Tarazed» → «4K»); null si no está. */
    static String qualityOfName(String name) {
        if (name == null) return null;
        for (String[] x : SERVERS) if (name.toLowerCase(java.util.Locale.ROOT).contains(x[1].toLowerCase(java.util.Locale.ROOT))) return x[2];
        return null;
    }

    /** «94 · Tarazed · 4K» si está en la documentación; si no, el número. */
    static String serverName(String n) {
        for (String[] x : SERVERS) if (x[0].equals(n)) return x[0] + " · " + x[1] + " · " + x[2];
        return n;
    }

    /**
     * @param spanishSubs true agrega sub_lang=spa
     * @param server      servidores preferidos («94» o «94,88»); null o vacío = el orden del sitio
     * @return el URL, o null si el ID, la temporada o el episodio no son válidos
     */
    static String movie(String id, boolean spanishSubs, String server) {
        if (!Catalog.validId(id)) return null;
        return params(Uri.parse(BASE).buildUpon().appendPath("movie").appendPath(id), spanishSubs, server);
    }

    static String episode(String id, int season, int episode, boolean spanishSubs, String server) {
        if (!Catalog.validId(id) || season < 1 || episode < 1) return null;   // temporada y episodio desde 1
        return params(Uri.parse(BASE).buildUpon().appendPath("tv").appendPath(id)
                .appendPath(String.valueOf(season)).appendPath(String.valueOf(episode)), spanishSubs, server);
    }

    private static String params(Uri.Builder b, boolean subs, String server) {
        if (subs) {
            b.appendQueryParameter("sub_lang", "spa");
            b.appendQueryParameter("sub_os", "1");   // si el video no trae subtítulos en español, los busca en OpenSubtitles
        }
        if (validServers(server)) b.appendQueryParameter("servers", server);
        return b.build().toString();
    }

    /** true si el URL es del sitio de BingeAPI (o un subdominio suyo). */
    static boolean isOwn(Uri u) {
        if (u == null || !"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) return false;
        String h = u.getHost().toLowerCase(java.util.Locale.ROOT);
        return h.equals(HOST) || h.endsWith("." + HOST);
    }
}
