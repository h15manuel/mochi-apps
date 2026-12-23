package com.mochi.player;

import android.content.Context;
import android.content.Intent;

/** Lo único que las pantallas (:app) conocen del motor. El resto del paquete es interno. */
public final class Motor {
    private Motor() { }

    /**
     * Portada anterior del reproductor (listas IPTV, cartelera, anime y enlaces). Provisional: se retira en la etapa 5,
     * cuando Explorar y Biblioteca reemplacen cada parte y estén probadas.
     */
    public static void abrirPortada(Context c) { c.startActivity(new Intent(c, PlayerActivity.class)); }

    /** Algo que quedó a medias en el reproductor, para «Seguir viendo» de Inicio. Solo datos para mostrar. */
    public static final class Reciente {
        public final String id, titulo, imagen; public final long posMs, durMs;
        /** El capítulo que sigue al que terminaste (todavía sin empezar). */
        public final boolean siguiente;
        Reciente(String id, String titulo, String imagen, long posMs, long durMs, boolean siguiente) { this.id = id; this.titulo = titulo; this.imagen = imagen; this.posMs = posMs; this.durMs = durMs; this.siguiente = siguiente; }
    }

    /**
     * La regla de «Seguir viendo», la misma de la portada: lo último de cada serie ({@link FuenteWeb#porSerie}) y recién
     * después se filtra. Fuera lo terminado («fin») y lo no empezado, salvo el capítulo siguiente que dejó listo el
     * reproductor al terminar el anterior («sig»). Así, al terminar el 8 aparece el 9, nunca un capítulo viejo.
     */
    static java.util.List<org.json.JSONObject> paraSeguir(java.util.List<org.json.JSONObject> recientes) {
        java.util.List<org.json.JSONObject> out = new java.util.ArrayList<>();
        for (org.json.JSONObject x : FuenteWeb.porSerie(recientes)) {
            if (x.optString("u").isEmpty() || x.optBoolean("fin")) continue;
            if (x.optLong("p") <= 0 && !x.optBoolean("sig")) continue;
            out.add(x);
        }
        return out;
    }

    /**
     * Lo que dejaste a medias (videos, no canales), lo más reciente primero, uno por serie. Solo lee el historial del
     * reproductor: no lo cambia. Puede tardar un poco (lee el archivo): llamarlo fuera del hilo de la pantalla.
     */
    public static java.util.List<Reciente> seguirViendo(Context c, int max) {
        java.util.List<Reciente> out = new java.util.ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(c.getSharedPreferences("p", 0).getString("recents", "[]"));
            java.util.List<org.json.JSONObject> todos = new java.util.ArrayList<>();
            for (int i = 0; i < a.length(); i++) { org.json.JSONObject x = a.optJSONObject(i); if (x != null) todos.add(x); }
            for (org.json.JSONObject x : paraSeguir(todos)) {
                if (out.size() >= max) break;
                String u = x.optString("u"), im = x.optString("im");
                long p = x.optLong("p");
                out.add(new Reciente(PuenteProvider.id("r", u), tituloDe(u, x.optString("t", "")), im.startsWith("https://") ? im : null,
                        p, x.optLong("d"), p <= 0 && x.optBoolean("sig")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** El nombre de la tarjeta: el de la portada si es de un sitio conocido; si no, el guardado o el sitio del enlace. */
    private static String tituloDe(String u, String t) {
        String s = FuenteWeb.titulo(u, t);
        if (s != null && !s.trim().isEmpty()) return s;
        String h = android.net.Uri.parse(u).getHost();
        return h == null || h.isEmpty() ? "Video" : h.replaceFirst("^www\\.", "");
    }

    /** Abre un «Seguir viendo» donde quedó, con el reproductor de siempre (el mismo camino que usa la IA, por id). */
    public static void abrirReciente(Context c, String id) {
        if (id == null || !id.matches("r[0-9a-f]{16}")) return;
        c.startActivity(new Intent(c, PlayerActivity.class).putExtra("puente_id", id).putExtra(PlayerActivity.DESDE_INICIO, true));
    }

    /** Respuesta de {@link #reproducirAnime}, siempre en el hilo principal. */
    public interface AlAbrir { void listo(boolean abierto, String motivo); }

    /**
     * «Reproducir» de la ficha: busca en AnimeAV1 el capítulo [numero] de la serie [mal] (MyAnimeList) y lo abre en el
     * reproductor de siempre, como un aviso o un enlace. Usa la red en otro hilo. Si AnimeAV1 no lo tiene o no hay
     * certeza de que sea esa serie, no abre nada y dice por qué.
     */
    public static void reproducirAnime(Context c, long mal, int numero, AlAbrir r) {
        final Context app = c.getApplicationContext();
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            try {
                String u = AnimeAv1.enlacePorMal(mal, numero, () -> { });
                h.post(() -> {
                    app.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)).setClass(app, PlayerActivity.class).putExtra(PlayerActivity.DESDE_INICIO, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    r.listo(true, null);
                });
            } catch (Catalog.CatalogException e) {
                h.post(() -> r.listo(false, e.getMessage()));
            } catch (Exception e) {
                h.post(() -> r.listo(false, "No pude abrirlo en AnimeAV1"));
            }
        }, "reproducir-anime").start();
    }

    /** Qué capítulos de una serie tiene AnimeAV1. [motivo] no es null si no la tiene. */
    public static final class EnSitio {
        public final java.util.Set<Integer> capitulos; public final String motivo;
        EnSitio(java.util.Set<Integer> capitulos, String motivo) { this.capitulos = capitulos; this.motivo = motivo; }
    }
    private static final java.util.Map<Long, Object[]> PUBLICADOS = new java.util.concurrent.ConcurrentHashMap<>();   // mal → {EnSitio, hora}

    /**
     * Para la ficha y el panel «Capítulos»: cuáles se pueden reproducir. null = no se pudo preguntar (sin red): se ofrecen
     * igual y al tocar se comprueba. Recuerda la respuesta 10 minutos. Usa la red: nunca en el hilo principal.
     */
    public static EnSitio publicados(long mal) {
        if (mal <= 0) return null;
        long t = android.os.SystemClock.elapsedRealtime();
        Object[] ya = PUBLICADOS.get(mal);
        if (ya != null && t - (Long) ya[1] < 10 * 60_000L) return (EnSitio) ya[0];
        EnSitio r;
        try {
            java.util.Set<Integer> s = new java.util.HashSet<>();
            for (double d : AnimeAv1.seriePorMal(mal, () -> { }).capitulos) if (d == Math.rint(d)) s.add((int) d);
            if (s.isEmpty()) return null;   // la página cambió de forma: no se afirma que no hay
            r = new EnSitio(s, null);
        } catch (AnimeAv1.NoEsta e) {
            r = new EnSitio(new java.util.HashSet<>(), "AnimeAV1 no tiene esta serie");
        } catch (Exception e) { return null; }
        PUBLICADOS.put(mal, new Object[] { r, t });
        return r;
    }

    /** Hasta dónde llegaste en un capítulo (para su barra de avance). */
    public static final class Avance {
        public final long posMs, durMs; public final boolean terminado;
        Avance(long posMs, long durMs, boolean terminado) { this.posMs = posMs; this.durMs = durMs; this.terminado = terminado; }
    }

    /**
     * Lo empezado de la serie [mal] en AnimeAV1, por número de capítulo del sitio. Sale del mismo historial que «Seguir
     * viendo»; la serie se une por el número de MyAnimeList que el reproductor anotó. Fuera del hilo principal.
     */
    public static java.util.Map<Integer, Avance> avances(Context c, long mal) {
        java.util.Map<Integer, Avance> out = new java.util.HashMap<>();
        if (mal <= 0) return out;
        com.mochi.guide.data.Biblioteca b = com.mochi.guide.data.AppGraph.Companion.get(c).getBiblioteca();
        java.util.Map<String, Long> series = new java.util.HashMap<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(c.getSharedPreferences("p", 0).getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject x = a.optJSONObject(i);
                String u = x == null ? "" : x.optString("u");
                FuenteWeb f = FuenteWeb.de(u);
                if (f == null) continue;
                String s = FuenteWeb.serieDe(u);
                Long m = series.get(s);
                if (m == null) { m = b.malDeSitio(s); series.put(s, m); }
                double n = f.capituloDelEnlace(u);
                if (m != mal || n != Math.rint(n) || out.containsKey((int) n)) continue;   // lo más reciente va primero
                if (x.optLong("p") > 0 || x.optBoolean("fin")) out.put((int) n, new Avance(x.optLong("p"), x.optLong("d"), x.optBoolean("fin")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    // ───────────── una serie de AnimeAV1 (la ficha es de las pantallas: FichaAv1) ─────────────

    /** Capítulo de una serie de AnimeAV1. [numero] tal como lo publica («7», «6.5»). */
    public static final class CapituloAv1 {
        public final String numero, imagen;
        CapituloAv1(String numero, String imagen) { this.numero = numero; this.imagen = imagen; }
    }
    /** Otra temporada o parte de la misma historia, según AnimeAV1. */
    public static final class OtraAv1 {
        public final String clave, titulo, anio;
        OtraAv1(String clave, String titulo, String anio) { this.clave = clave; this.titulo = titulo; this.anio = anio; }
    }
    public static final class SerieAv1 {
        public final String clave, titulo, imagen, fondo, resumen, anio; public final long mal; public final boolean emision;
        public final java.util.List<CapituloAv1> capitulos = new java.util.ArrayList<>();
        public final java.util.List<OtraAv1> otras = new java.util.ArrayList<>();
        final double ultimo;
        SerieAv1(FuenteWeb.Serie x) {
            clave = x.id; titulo = x.titulo; imagen = x.imagen; fondo = x.fondo; resumen = x.resumen; mal = x.mal; emision = x.emision; ultimo = x.ultimo();
            anio = x.inicio.length() >= 4 ? x.inicio.substring(0, 4) : "";
            java.util.List<Double> l = new java.util.ArrayList<>(x.capitulos); java.util.Collections.sort(l);
            FuenteWeb f = FuenteWeb.deClave(x.id);
            for (double n : l) capitulos.add(new CapituloAv1(FuenteWeb.numero(n), f == null ? null : f.imagenDe(x, n)));
            for (String[] o : x.otras) otras.add(new OtraAv1(o[0], o[1], o[2]));
        }
    }

    /** Abre la ficha de una serie de AnimeAV1 en Mochi Play: la de tu catálogo si está, o la simple. */
    static void abrirSerie(Context c, String clave) {
        if (!FuenteWeb.claveValida(clave)) return;
        enMochiPlay(c, "av1:" + clave);
    }

    /** Abre en Mochi Play la ficha de una película o serie de la portada anterior. */
    static void abrirTitulo(Context c, Catalog.Title t) {
        String clave = Titulos.recordar(t);
        if (clave != null) enMochiPlay(c, "titulo:" + clave);
    }

    /** «Buscar»: el único buscador es Explorar. */
    static void abrirExplorar(Context c) { enMochiPlay(c, "tab:EXPLORE"); }

    private static void enMochiPlay(Context c, String que) {
        c.startActivity(new Intent().setClassName(c, "com.mochi.guide.MainActivity").putExtra(com.mochi.guide.data.ImportarKt.EXTRA_ABRIR, que)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    // ───────────── ¿funcionan de verdad las fuentes para ver? (Ajustes › Fuentes) ─────────────

    /**
     * AnimeAV1: lee la portada, abre un capítulo recién publicado y revisa que traiga video, con el mismo lector que usa el
     * reproductor. null = funciona; si no, el motivo corto. Usa la red.
     */
    public static String probarAnimeAv1() {
        FuenteWeb f = FuenteWeb.TODAS[0];
        java.util.List<FuenteWeb.Serie> l;
        try { l = f.recientes(); } catch (java.io.IOException e) { return "No responde"; }
        if (l.isEmpty()) return "Cambió su página";
        String motivo = null;
        for (int i = 0; i < l.size() && i < 3; i++) {   // el más nuevo puede no tener el video subido todavía
            try { if (!f.leer(f.pagina(l.get(i).id, l.get(i).numero)).audios.isEmpty()) return null; }
            catch (FuenteWeb.SinVideo e) { motivo = "Sin video"; }
            catch (java.io.IOException e) { if (motivo == null) motivo = "No responde"; }
        }
        return motivo == null ? "Sin video" : motivo;
    }

    /** BingeAPI: pide la página de una película conocida. null = responde; no asegura que tenga cada título. Usa la red. */
    public static String probarBinge() {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(BingeApi.BASE + "movie/24428").openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(10000);
            int n = c.getResponseCode();
            return n == 200 ? null : "Error " + n;
        } catch (java.io.IOException e) { return "No responde"; }
        finally { if (c != null) c.disconnect(); }
    }

    /** Muvix (cartelera de Talca): que su sitio responda. null = responde. Usa la red. */
    public static String probarMuvix() {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL("https://muvix.cl/").openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(10000);
            int n = c.getResponseCode();
            return n < 400 ? null : "Error " + n;
        } catch (java.io.IOException e) { return "No responde"; }
        finally { if (c != null) c.disconnect(); }
    }

    /** Videos de páginas web en el reproductor: «auto» (según la red), «si» o «no». */
    public static String videosDePaginas(Context c) { return Preferencias.paginas(c); }
    /** Lo cambia y devuelve lo que quedó guardado. */
    public static String ponerVideosDePaginas(Context c, String v) { Preferencias.ponerPaginas(c, v); return Preferencias.paginas(c); }

    /** ¿Es la clave de una serie que sabemos leer? Lo que llega en un pedido de abrir se revisa antes de usarlo. */
    public static boolean claveDeSerie(String clave) { return FuenteWeb.claveValida(clave); }

    /** Lee la serie en AnimeAV1. null = ya no está. Usa la red: nunca en el hilo principal. */
    public static SerieAv1 serieAv1(String clave) throws java.io.IOException {
        FuenteWeb.Serie x = FuenteWeb.serie(clave);
        return x == null ? null : new SerieAv1(x);
    }

    /** Lo empezado o terminado de una serie de AnimeAV1, por número de capítulo; lo último que viste va primero. */
    public static java.util.Map<String, Avance> avancesDe(Context c, String clave) {
        java.util.Map<String, Avance> out = new java.util.LinkedHashMap<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(c.getSharedPreferences("p", 0).getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject x = a.optJSONObject(i);
                String u = x == null ? "" : x.optString("u");
                FuenteWeb f = FuenteWeb.de(u);
                if (f == null || !clave.equals(FuenteWeb.serieDe(u))) continue;
                String n = FuenteWeb.numero(f.capituloDelEnlace(u));
                if (!out.containsKey(n)) out.put(n, new Avance(x.optLong("p"), x.optLong("d"), x.optBoolean("fin")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Abre un capítulo de una serie de AnimeAV1 en el reproductor; al salir se vuelve a la ficha. */
    public static void reproducirDe(Context c, String clave, String numero) {
        String u = enlaceDe(clave, numero);
        if (u != null) c.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)).setClass(c, PlayerActivity.class).putExtra(PlayerActivity.DESDE_INICIO, true));
    }
    /** Lee antes la página del capítulo que ofrece el botón grande, para que al tocarlo parta al tiro. */
    public static void prepararDe(String clave, String numero) { String u = enlaceDe(clave, numero); if (u != null) FuenteWeb.leerAntes(u); }
    private static String enlaceDe(String clave, String numero) {
        if (!FuenteWeb.claveValida(clave) || numero == null || !numero.matches("\\d{1,5}(\\.\\d{1,2})?")) return null;
        return FuenteWeb.enlace(clave, Double.parseDouble(numero));
    }

    /** «Avisarme» de los capítulos nuevos de una serie de AnimeAV1 (celular). */
    public static boolean avisa(Context c, String clave) { return Avisos.sigue(c, clave); }
    public static boolean avisar(Context c, SerieAv1 s, boolean si) { Avisos.seguir(c, s.clave, s.titulo, s.ultimo, si); return Avisos.sigue(c, s.clave); }

    /** Una película de Muvix Talca para Inicio. Solo datos para mostrar; se abre con {@link #abrirPelicula}. */
    public static final class Pelicula {
        public final String clave, titulo, imagen, fecha; public final boolean preventa;
        /** 6.0: día del estreno (epochDay) para el calendario; -1 si no tiene o no se entiende. */
        public final long dia;
        Pelicula(String clave, String titulo, String imagen, String fecha, boolean preventa, long dia) { this.clave = clave; this.titulo = titulo; this.imagen = imagen; this.fecha = fecha; this.preventa = preventa; this.dia = dia; }
    }

    /**
     * Cartelera de hoy ([estrenos] false) o próximos estrenos (true) de Muvix Talca, la misma que usa la portada del
     * reproductor. Sin [red], solo lo guardado (al instante). Con [red], la pone al día si pasaron 30 min; si falla,
     * devuelve lo guardado. Nunca en el hilo principal.
     */
    public static java.util.List<Pelicula> cartelera(Context c, boolean estrenos, boolean red) {
        Muvix.Home h = Muvix.guardada(c);
        if (red) try { h = Muvix.home(c, false); } catch (Exception e) { android.util.Log.w("Motor", "cartelera: " + e.getMessage()); }
        java.util.List<Pelicula> out = new java.util.ArrayList<>();
        if (h == null) return out;
        MuvixTmdb.apply(c, h);
        for (MuvixParse.Movie m : MuvixParse.group(estrenos ? h.soon : h.now)) {
            if (m.key == null || m.title == null) continue;
            out.add(new Pelicula(m.key, m.title, m.poster(), m.date == null ? null : Muvix.shortDate(m.date), m.presale, Muvix.dia(m.date)));
            if (out.size() >= 20) break;
        }
        return out;
    }

    /** Abre la ficha de esa película (horarios y salas) en el reproductor. Atrás vuelve a donde estabas. */
    public static void abrirPelicula(Context c, String clave) {
        c.startActivity(new Intent(c, PlayerActivity.class).putExtra("cine_clave", clave).putExtra(PlayerActivity.DESDE_INICIO, true));
    }

    /** Ese capítulo todavía no llega a AnimeAV1 (la serie sí está). */
    public static final class Todavia extends Exception { Todavia(String m) { super(m); } }

    /**
     * Para los avisos: el enlace del capítulo [numero] de la serie [mal] (MyAnimeList) si AnimeAV1 ya lo tiene.
     * {@link Todavia} si la serie está pero el capítulo no; otra Exception si no se pudo saber (red, sin certeza).
     * Usa la red: nunca en el hilo principal.
     */
    public static String enAnimeAv1(long mal, int numero) throws Exception {
        try {
            return AnimeAv1.enlacePorMal(mal, numero, () -> { });
        } catch (AnimeAv1.Todavia e) {
            throw new Todavia(e.getMessage());
        }
    }

    /** Abre ese capítulo en el reproductor (el enlace viene de {@link #enAnimeAv1}): para «Ver ahora» de un aviso. */
    public static Intent verAhora(Context c, String enlace, int aviso) {
        return new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(enlace)).setClass(c, PlayerActivity.class).putExtra(PlayerActivity.DESDE_INICIO, true)
                .putExtra(PlayerActivity.CANCELAR_AVISO, aviso);
    }

    /** Un canal IPTV encontrado en tus listas, para Explorar. Solo datos para mostrar; se abre con {@link #abrirCanal}. */
    public static final class Canal {
        public final String id, nombre, grupo, lista; public final boolean favorito;
        Canal(String id, String nombre, String grupo, String lista, boolean favorito) { this.id = id; this.nombre = nombre; this.grupo = grupo; this.lista = lista; this.favorito = favorito; }
    }

    /**
     * Canales de todas tus listas cuyo nombre contiene [q] (máx. 20, favoritos y nombre exacto primero). Es la misma
     * búsqueda que usa la IA ({@link PuenteProvider#canales}), no otra. Lee las listas guardadas: fuera del hilo principal.
     */
    public static java.util.List<Canal> buscarCanales(Context c, String q) {
        if (q == null || q.trim().length() < 2) return new java.util.ArrayList<>();
        return leerCanales(c, q);
    }

    /** 6.0: tus canales favoritos de todas las listas (hasta 20), para Explorar sin escribir. Sin red. */
    public static java.util.List<Canal> canalesFavoritos(Context c) { return leerCanales(c, ""); }

    private static java.util.List<Canal> leerCanales(Context c, String q) {
        java.util.List<Canal> out = new java.util.ArrayList<>();
        try {
            org.json.JSONArray a = PuenteProvider.canales(c, q);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                out.add(new Canal(o.getString("id"), o.optString("nombre"), o.optString("grupo"), o.optString("lista"), o.optBoolean("favorito")));
            }
        } catch (Exception e) { android.util.Log.w("Motor", "canales: " + e.getMessage()); }
        return out;
    }

    /** Pone ese canal en el reproductor (por id, el mismo camino que la IA). Atrás vuelve a Mochi Play. */
    public static void abrirCanal(Context c, String id) {
        if (id == null || !id.matches("c[0-9a-f]{16}")) return;
        c.startActivity(new Intent(c, PlayerActivity.class).putExtra("puente_id", id).putExtra(PlayerActivity.DESDE_INICIO, true));
    }

    /**
     * 6.0: el enlace que hay en lo escrito o pegado en Explorar; null si no hay. Los mismos esquemas que «Abrir enlace»
     * aceptaba y que el reproductor deja abrir a cualquiera (http, https, rtsp, ftp: cámaras y servidores de la casa).
     */
    public static String enlaceEn(String texto) {
        String u = Enlace.primero(texto);
        if (u == null && texto != null) {   // «www.algo.cl/video»: «Abrir enlace» también lo aceptaba
            java.util.regex.Matcher w = java.util.regex.Pattern.compile("(?i)(?:^|\\s)(www\\.[^\\s]+\\.[^\\s]+)").matcher(texto);
            if (w.find()) u = "http://" + w.group(1);   // como «Abrir enlace»: los servidores de la casa no siempre tienen https
        }
        if (u == null) return null;
        int bar = u.indexOf('|');   // lo pegado nunca trae cabeceras ocultas, aunque la app sea de confianza
        if (bar >= 0) u = u.substring(0, bar);
        String l = u.toLowerCase(java.util.Locale.ROOT);
        return l.startsWith("http://") || l.startsWith("https://") || l.startsWith("rtsp://") || l.startsWith("ftp://") ? u : null;
    }

    /** Abre un enlace en el reproductor por el mismo camino que «compartir» (VIEW); Atrás vuelve a Explorar. */
    public static void abrirEnlace(Context c, String texto) {
        String u = enlaceEn(texto);
        if (u == null) return;
        c.startActivity(new Intent(c, PlayerActivity.class).setAction(Intent.ACTION_VIEW)
                .setData(android.net.Uri.parse(u)).putExtra(PlayerActivity.DESDE_INICIO, true));
    }

    /** 6.0: cuánto ocupa la caché de videos, para Ajustes › Respaldo › Espacio. Llamar fuera del hilo principal. */
    public static long cacheVideos(Context c) { Media.init(c); return Media.used(); }

    /** 6.0: el único lugar que la borra a mano es «Liberar espacio» (antes había tres botones). Vuelve al momento; borra aparte. */
    public static void borrarCacheVideos(Context c) { Media.init(c); Media.clear(); }

    /** 6.0: el permiso de la IA (Mochi Puente) tiene un solo dueño, ProveedorIA; Ajustes solo lo lee y lo cambia por aquí. */
    public static boolean iaPermitida(Context c) { return ProveedorIA.permitida(c); }

    /** Cambia el permiso y devuelve lo que quedó guardado de verdad (el interruptor muestra eso, no lo que se pidió). */
    public static boolean ponerIa(Context c, boolean si) {
        ProveedorIA.poner(c, si);
        return ProveedorIA.permitida(c);
    }

    // ---------------------------------------------------------------- 6.0: Biblioteca › Canales y Videos

    /** Una lista IPTV guardada: id opaco (nunca la dirección, que puede traer usuario y clave), nombre y cuántos canales. */
    public static final class Lista {
        public final String id, nombre; public final int canales;
        Lista(String id, String nombre, int canales) { this.id = id; this.nombre = nombre; this.canales = canales; }
    }

    /** Tus listas IPTV, en el orden en que las guardaste. Lee las copias en el aparato: fuera del hilo de la pantalla. */
    public static java.util.List<Lista> listas(Context c) {
        java.util.List<Lista> out = new java.util.ArrayList<>();
        for (String u : PuenteProvider.listas(c)) {
            String n = PuenteProvider.nombreLista(c, u);
            int k = cuantosCanales(c, u);
            out.add(new Lista(PuenteProvider.id("l", u), n == null || n.trim().isEmpty() ? "Lista sin nombre" : n, k));
        }
        return out;
    }

    /** Cuántos canales tiene: el número que guardó la lista al bajarse («c»), sin leerla entera (la TCL tiene poca memoria). */
    private static int cuantosCanales(Context c, String u) {
        org.json.JSONArray a = Iptv.saved(PuenteProvider.prefs(c));
        for (int i = 0; i < a.length(); i++) { org.json.JSONObject x = a.optJSONObject(i); if (x != null && u.equals(x.optString("u"))) return x.optInt("c"); }
        return 0;
    }

    /** Abre esa lista (o «fav»: tus favoritos de todas) en el navegador de canales de siempre. Atrás vuelve a Mochi Play. */
    public static void abrirLista(Context c, String id) {
        if (id == null || !(id.equals("fav") || id.matches("l[0-9a-f]{16}"))) return;
        c.startActivity(new Intent(c, PlayerActivity.class).putExtra("lista_id", id).putExtra(PlayerActivity.DESDE_INICIO, true));
    }

    /** Un video del historial: el mismo id que «Seguir viendo»; terminado = lo viste completo. */
    public static final class Visto {
        public final String id, titulo, imagen; public final long posMs, durMs; public final boolean terminado;
        Visto(String id, String titulo, String imagen, long posMs, long durMs, boolean terminado) { this.id = id; this.titulo = titulo; this.imagen = imagen; this.posMs = posMs; this.durMs = durMs; this.terminado = terminado; }
    }

    /** Tu historial de videos (no canales), lo último primero, sin repetir. Solo lee. Fuera del hilo de la pantalla. */
    public static java.util.List<Visto> historial(Context c, int max) {
        java.util.List<Visto> out = new java.util.ArrayList<>();
        java.util.Set<String> vistos = new java.util.HashSet<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(c.getSharedPreferences("p", 0).getString("recents", "[]"));
            for (int i = 0; i < a.length() && out.size() < max; i++) {
                org.json.JSONObject x = a.optJSONObject(i);
                if (x == null) continue;
                String u = x.optString("u");
                if (u.isEmpty() || !vistos.add(u)) continue;
                String im = x.optString("im");
                out.add(new Visto(PuenteProvider.id("r", u), tituloDe(u, x.optString("t", "")), im.startsWith("https://") ? im : null,
                        x.optLong("p"), x.optLong("d"), x.optBoolean("fin")));
            }
        } catch (Exception ignored) { }
        return out;
    }
}
