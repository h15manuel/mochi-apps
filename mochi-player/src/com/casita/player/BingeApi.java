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
    /** Servidor que indica la documentación. Es solo una preferencia: el número no dice nada de la calidad. */
    static final String DEFAULT_SERVER = "94";

    /**
     * @param spanishSubs true agrega sub_lang=spa
     * @param server      número de servidor preferido; null o vacío = no se pide ninguno (lo elige el sitio)
     * @return el URL, o null si el ID, la temporada o el episodio no son válidos
     */
    static String movie(String id, boolean spanishSubs, String server) {
        if (!Catalog.validId(id)) return null;
        return params(Uri.parse(BASE).buildUpon().appendPath("movie").appendPath(id), spanishSubs, server);
    }

    static String episode(String id, int season, int episode, boolean spanishSubs, String server) {
        if (!Catalog.validId(id) || season < 0 || episode < 1) return null;
        return params(Uri.parse(BASE).buildUpon().appendPath("tv").appendPath(id)
                .appendPath(String.valueOf(season)).appendPath(String.valueOf(episode)), spanishSubs, server);
    }

    private static String params(Uri.Builder b, boolean subs, String server) {
        if (subs) b.appendQueryParameter("sub_lang", "spa");
        if (server != null && server.matches("\\d{1,4}")) b.appendQueryParameter("servers", server);
        return b.build().toString();
    }

    /** true si el URL es del sitio de BingeAPI (o un subdominio suyo). */
    static boolean isOwn(Uri u) {
        if (u == null || !"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) return false;
        String h = u.getHost().toLowerCase(java.util.Locale.ROOT);
        return h.equals(HOST) || h.endsWith("." + HOST);
    }
}
