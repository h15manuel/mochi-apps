package com.mochi.player;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Películas y series, sin pantalla: con qué fuente se ven, con qué servidor y subtítulos, y cuál fue el último capítulo
 * abierto. Es el único que guarda esos datos y el único camino para abrir un título: lo usan la ficha de Mochi Play y,
 * mientras exista, la búsqueda anterior (CatalogScreen).
 */
final class Reproducir {
    private Reproducir() { }

    /** «auto» (lo normal): el anime japonés en AnimeAV1; lo demás, o lo que ahí no esté, en BingeAPI. */
    static final String AUTO = "auto", BINGE = "binge";
    private static final int MAX_SERIES = 200;

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("p", 0); }

    // ---------------------------------------------------------------- lo que elegiste

    static String fuente(Context c) { return p(c).getString("emb_src", AUTO); }
    static void ponerFuente(Context c, String s) { p(c).edit().putString("emb_src", s).apply(); }

    static boolean subtitulos(Context c) { return p(c).getBoolean("emb_subs", true); }
    static void ponerSubtitulos(Context c, boolean si) { p(c).edit().putBoolean("emb_subs", si).apply(); }

    /** "" = el orden del sitio. */
    static String servidor(Context c) {
        SharedPreferences p = p(c);
        // 1.6: si nunca elegiste servidor a mano (lo de antes lo puso la app), pasa al predeterminado «HD primero»
        if (!p.getBoolean("emb_srv_mig2", false)) {
            SharedPreferences.Editor e = p.edit().putBoolean("emb_srv_mig2", true);
            if (!p.getBoolean("emb_srv_user", false)) e.remove("emb_server");
            e.apply();
        }
        return p.getString("emb_server", BingeApi.DEFAULT_SERVER);
    }
    /** Lo que no es una lista de números ni «el orden del sitio» no se guarda. */
    static boolean ponerServidor(Context c, String s) {
        if (s == null || !(s.isEmpty() || BingeApi.validServers(s))) return false;
        p(c).edit().putString("emb_server", s).putBoolean("emb_srv_user", true).apply();
        return true;
    }

    // ---------------------------------------------------------------- por dónde vas

    /** El último capítulo que abriste de esa serie: {temporada, número}; null si ninguno. */
    static int[] ultimo(Context c, String id) { return ultimoEn(p(c).getString("series_ult", "{}"), id); }

    static void recordar(Context c, String id, int temporada, int numero) {
        String s = conUltimo(p(c).getString("series_ult", "{}"), id, temporada, numero);
        if (s != null) p(c).edit().putString("series_ult", s).apply();
    }

    static int[] ultimoEn(String guardado, String id) {
        try {
            org.json.JSONArray x = new org.json.JSONObject(guardado).optJSONArray(id);
            return x == null ? null : new int[] { x.getInt(0), x.getInt(1) };
        } catch (Exception e) { return null; }
    }

    /** Lo guardado más ese capítulo. Con demasiadas series sale una, no todas. */
    static String conUltimo(String guardado, String id, int temporada, int numero) {
        try {
            org.json.JSONObject o;
            try { o = new org.json.JSONObject(guardado); } catch (Exception e) { o = new org.json.JSONObject(); }
            o.remove(id);
            while (o.length() >= MAX_SERIES) o.remove(o.keys().next());
            return o.put(id, new org.json.JSONArray().put(temporada).put(numero)).toString();
        } catch (Exception e) { return null; }
    }

    // ---------------------------------------------------------------- abrir

    static String nombre(Catalog.Title t, Catalog.Episode ep) {
        return ep == null ? t.name : t.name + " · T" + ep.season + " E" + ep.number + (ep.name != null && !ep.name.isEmpty() ? " · " + ep.name : "");
    }

    /** El enlace de BingeAPI con tu servidor y tus subtítulos; null si el ID o el capítulo no sirven. */
    static String enlaceBinge(Context c, Catalog.Title t, Catalog.Episode ep) {
        return ep == null ? BingeApi.movie(t.id, subtitulos(c), servidor(c)) : BingeApi.episode(t.id, ep.season, ep.number, subtitulos(c), servidor(c));
    }

    /** ¿Se busca primero en AnimeAV1? Solo el anime japonés, y si no elegiste BingeAPI. */
    static boolean porAnimeAv1(boolean anime, String fuente) { return anime && !BINGE.equals(fuente); }

    /** Abre la película ([ep] null) o el capítulo desde una pantalla de Mochi Play; al salir se vuelve a ella. */
    static void abrir(Context c, Catalog.CatalogProvider pv, Catalog.Title t, Catalog.Episode ep, Motor.AlAbrir r) {
        final String nombre = nombre(t, ep);
        final String fuente = fuente(c);
        if (!porAnimeAv1(t.anime, fuente) || !(pv instanceof Catalog.Tmdb)) { abrirBinge(c, t, ep, nombre, r); return; }
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            String u = null;
            try { u = AnimeAv1.enlace((Catalog.Tmdb) pv, t, ep, () -> { }); }
            catch (Exception e) { android.util.Log.i("Reproducir", "no está en AnimeAV1: va por BingeAPI"); }
            final String fu = u;
            h.post(() -> {
                if (fu == null) { abrirBinge(c, t, ep, nombre, r); return; }
                c.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(fu)).setClass(c, PlayerActivity.class).putExtra(PlayerActivity.DESDE_INICIO, true));
                anotar(c, t, ep);
                r.listo(true, null);
            });
        }, "reproducir-titulo").start();
    }

    private static void abrirBinge(Context c, Catalog.Title t, Catalog.Episode ep, String nombre, Motor.AlAbrir r) {
        String u = enlaceBinge(c, t, ep);
        if (u == null) { r.listo(false, "BingeAPI no puede abrir este título"); return; }
        EmbedActivity.start(c, u, nombre);
        anotar(c, t, ep);
        r.listo(true, null);
    }

    private static void anotar(Context c, Catalog.Title t, Catalog.Episode ep) { if (ep != null) recordar(c, t.id, ep.season, ep.number); }
}
