package com.casita.player;

import android.net.Uri;
import java.util.Locale;

/**
 * Enlaces públicos de embed de PlayLatin, con las rutas documentadas (playlatinsrc.co/docs):
 *   película: https://playlatinsrc.co/custom/movie/{id}?lang=latino
 *   capítulo: https://playlatinsrc.co/custom/serial/{id}/{season}/{episode}?lang=latino
 * {id}: IMDb (tt…) o numérico (la documentación dice que los numéricos los convierte a IMDb; no habla de TMDB, por eso
 * la app le pide a TMDB el ID de IMDb antes de abrir). «lang»: latino, castellano o subtitulado (si el título no tiene
 * esa versión, el sitio usa la primera que tenga). Por defecto el sitio parte silenciado: se pide «muted=0».
 *
 * Igual que BingeApi: solo arma el URL del embed; el dominio es fijo y no pasa por ningún proxy.
 */
final class PlayLatin {
    private PlayLatin() { }

    static final String HOST = "playlatinsrc.co";
    static final String BASE = "https://" + HOST + "/custom/";
    static final String[] LANGS = { "latino", "castellano", "subtitulado" };

    static String langName(String l) {
        if ("castellano".equals(l)) return "Castellano";
        if ("subtitulado".equals(l)) return "Subtitulado";
        return "Latino";
    }

    static String movie(String id, String lang) {
        if (!Catalog.validId(id)) return null;
        return params(Uri.parse(BASE).buildUpon().appendPath("movie").appendPath(id), lang);
    }

    static String episode(String id, int season, int episode, String lang) {
        if (!Catalog.validId(id) || season < 1 || episode < 1) return null;
        return params(Uri.parse(BASE).buildUpon().appendPath("serial").appendPath(id)
                .appendPath(String.valueOf(season)).appendPath(String.valueOf(episode)), lang);
    }

    private static String params(Uri.Builder b, String lang) {
        String l = lang == null ? "latino" : lang.toLowerCase(Locale.ROOT);
        boolean ok = false;
        for (String x : LANGS) ok |= x.equals(l);
        b.appendQueryParameter("lang", ok ? l : "latino");
        b.appendQueryParameter("autoplay", "1");
        b.appendQueryParameter("muted", "0");
        return b.build().toString();
    }

    /**
     * Mismo enlace con los controles propios del sitio visibles u ocultos (parámetro documentado «controls=0»).
     * Ocultos, la imagen queda limpia y se maneja con la cruceta desde Mochi Player.
     */
    static String withControls(String url, boolean show) {
        Uri u = Uri.parse(url);
        if (!isOwn(u)) return url;
        Uri.Builder b = u.buildUpon().clearQuery();
        for (String n : u.getQueryParameterNames()) if (!n.equals("controls")) for (String v : u.getQueryParameters(n)) b.appendQueryParameter(n, v);
        if (!show) b.appendQueryParameter("controls", "0");
        return b.build().toString();
    }

    static boolean isOwn(Uri u) {
        if (u == null || !"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) return false;
        String h = u.getHost().toLowerCase(Locale.ROOT);
        return h.equals(HOST) || h.endsWith("." + HOST);
    }
}
