package com.mochi.player;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AnimeAV1 como fuente del catálogo. AnimeAV1 separa cada temporada en una ficha con nombre japonés y numera desde 1;
 * TMDB no. El puente es AniList: del título de TMDB sale la ficha (por fecha de emisión) y su número de MyAnimeList,
 * y AnimeAV1 publica ese mismo número en su página. Si no coincide, no se abre nada: nunca «uno parecido».
 * Solo se mandan nombres de anime e IDs. Todo esto usa la red: fuera del hilo principal.
 */
final class AnimeAv1 {
    static final String WEB = "https://animeav1.com";
    private static final int MAX_VUELTAS = 6, MAX_PAGINAS = 12;

    private AnimeAv1() { }

    private static final class Ficha {
        long id, mal;
        String romaji, nativo, formato;
        int capitulos;       // 0 = no se sabe
        Long inicio;         // día contado desde 1970 (java.time pide Android 8); null = sin fecha completa
        boolean expandida;
        final Set<Long> cadena = new LinkedHashSet<>();   // temporadas anteriores y siguientes
        boolean serie() { return "TV".equals(formato) || "ONA".equals(formato) || "TV_SHORT".equals(formato); }
    }

    /** Lanza CatalogException si ya no interesa la respuesta (el usuario pidió otra cosa). */
    interface Sigue { void revisar() throws Catalog.CatalogException; }

    /** La serie está en AnimeAV1, pero ese capítulo todavía no llega (los avisos esperan y vuelven a mirar). */
    static final class Todavia extends Catalog.CatalogException { Todavia(String m) { super(m); } }

    /** Se buscó bien y AnimeAV1 no tiene esa serie (distinto de «no pude preguntar»). */
    static final class NoEsta extends Catalog.CatalogException { NoEsta(String m) { super(m); } }

    /** Enlace del capítulo (o de la película) en AnimeAV1. Si no hay certeza, CatalogException con el motivo. */
    static String enlace(Catalog.Tmdb tmdb, Catalog.Title t, Catalog.Episode ep, Sigue sigue) throws Catalog.CatalogException {
        boolean peli = ep == null;
        JSONObject d = tmdb.ficha(t);
        if (!"ja".equals(d.optString("original_language"))) throw error("AnimeAV1 solo tiene anime japonés. Prueba con otra fuente.");
        String original = d.optString(peli ? "original_title" : "original_name", "");
        Long estreno = fecha(d.optString(peli ? "release_date" : "first_air_date", ""));
        if (estreno == null) throw error("TMDB no trae la fecha de estreno: no puedo saber qué ficha de AnimeAV1 es.");
        Map<Long, Ficha> todas = new HashMap<>();
        Ficha f = base(buscar(original, todas), original, estreno, peli);
        if (f == null) f = base(buscar(t.name, todas), original, estreno, peli);
        if (f == null) throw error("No lo encontré en AniList, así que no puedo ubicarlo en AnimeAV1.");
        int numero = 1;
        if (!peli) {
            if (fecha(ep.airDate) == null) throw error("Este capítulo no tiene fecha de emisión: no puedo saber cuál es en AnimeAV1.");
            Ubicado u = ubicar(tmdb, t, ep, f, cadena(f, todas, sigue), sigue);
            f = u.ficha; numero = u.numero;
            if (f.capitulos > 0 && numero > f.capitulos) throw error("La numeración de TMDB no calza con la de AnimeAV1 en este capítulo.");
        }
        if (f.mal <= 0) throw error("AniList no trae el número de MyAnimeList de este anime.");
        return pagina(f, numero, sigue);
    }

    /**
     * Mochi Play: enlace del capítulo [numero] (contado desde 1 en esa ficha, como lo numera AnimeAV1) de la serie [mal]
     * de MyAnimeList. Es lo que usa «Reproducir» de la ficha de tu biblioteca. El nombre se pide a AniList por el número,
     * y la página de AnimeAV1 tiene que publicar ese mismo número: si no, no se abre nada.
     */
    static String enlacePorMal(long mal, int numero, Sigue sigue) throws Catalog.CatalogException {
        if (mal <= 0 || numero < 1) throw error("Falta el número de MyAnimeList o del capítulo.");
        String sabido = SLUGS.get(mal);
        if (sabido != null) {   // la ficha ya la ubicó: sin volver a preguntarle a AniList, parte antes
            String[] x = verificar(java.util.Collections.singleton(sabido), mal, sigue);
            if (x != null) return capitulo(x, numero, sabido.replace('-', ' '));
        }
        Ficha f = fichaPorMal(mal);
        // El sitio puede juntar dos temporadas en una página (Ranma ½: 18 + 143): manda lo que la página publica.
        try { return pagina(f, numero, sigue); }
        catch (Todavia e) {
            if (f.capitulos > 0 && numero > f.capitulos) throw error("Esta temporada tiene " + f.capitulos + " capítulos en AnimeAV1.");
            throw e;
        }
    }

    /**
     * 6.0: la serie [mal] tal como está publicada en AnimeAV1 (sus capítulos y su clave), para saber cuáles llevan ▶ en la
     * ficha. {@link NoEsta} si el sitio no la tiene; otra CatalogException si no se pudo preguntar. La misma verificación
     * que {@link #enlacePorMal}: la página tiene que publicar ese número de MyAnimeList.
     */
    static FuenteWeb.Serie seriePorMal(long mal, Sigue sigue) throws Catalog.CatalogException {
        if (mal <= 0) throw error("Falta el número de MyAnimeList.");
        String sabido = SLUGS.get(mal);
        String[] x = null;
        if (sabido != null) x = verificar(java.util.Collections.singleton(sabido), mal, sigue);   // sin volver a preguntarle a AniList
        if (x == null) x = ubicarPagina(fichaPorMal(mal), sigue);
        return FuenteAv1.serie(x[1], x[0]);
    }

    private static Ficha fichaPorMal(long mal) throws Catalog.CatalogException {
        Map<Long, Ficha> todas = new HashMap<>();
        List<Ficha> l = anilist("query($m:Int){Page(perPage:1){media(idMal:$m,type:ANIME){" + CAMPOS + " relations{edges{relationType(version:2) node{type " + CAMPOS + "}}}}}}", "m", mal, todas);
        Ficha f = l.isEmpty() ? null : l.get(0);
        if (f == null || f.mal != mal) throw error("No lo encontré en AniList, así que no puedo ubicarlo en AnimeAV1.");
        return f;
    }

    // ---------------------------------------------------------------- qué ficha es (AniList)

    private static final String CAMPOS = "id idMal format episodes countryOfOrigin title{romaji native} startDate{year month day}";

    private static List<Ficha> buscar(String q, Map<Long, Ficha> todas) throws Catalog.CatalogException {
        if (q == null || q.trim().isEmpty()) return new ArrayList<>();
        return anilist("query($s:String){Page(perPage:20){media(search:$s,type:ANIME){" + CAMPOS + " relations{edges{relationType(version:2) node{type " + CAMPOS + "}}}}}}", "s", q, todas);
    }

    /**
     * Nombres japoneses (en letras latinas) de lo que en AniList se llama como lo pedido, en cualquier idioma: tiene que calzar
     * alguno de sus títulos o sinónimos. Lo parecido no sirve. Sin repetir la misma serie.
     */
    static List<String> romaji(String q) throws Catalog.CatalogException {
        Set<String> out = new LinkedHashSet<>();
        try {
            String body = new JSONObject().put("query", "query($s:String){Page(perPage:10){media(search:$s,type:ANIME,countryOfOrigin:JP){title{romaji english native} synonyms}}}")
                    .put("variables", new JSONObject().put("s", q)).toString();
            JSONArray a = new JSONObject(http("https://graphql.anilist.co", body, "AniList")).getJSONObject("data").getJSONObject("Page").getJSONArray("media");
            for (int i = 0; i < a.length(); i++) {
                JSONObject t = a.getJSONObject(i).getJSONObject("title");
                String r = t.isNull("romaji") ? "" : t.optString("romaji");
                if (r.isEmpty()) continue;
                boolean es = ProveedorIA.calza(r, q) || (!t.isNull("english") && ProveedorIA.calza(t.optString("english"), q)) || q.trim().equals(t.optString("native"));
                JSONArray y = a.getJSONObject(i).optJSONArray("synonyms");
                for (int k = 0; !es && y != null && k < y.length(); k++) es = ProveedorIA.calza(y.optString(k), q);
                if (!es) continue;
                String b = ProveedorIA.base(r);
                boolean esta = false;
                for (String x : out) esta |= ProveedorIA.base(x).equals(b);
                if (!esta) out.add(r);
            }
        } catch (org.json.JSONException e) { throw new Catalog.CatalogException("AniList respondió algo que no entiendo.", e); }
        return new ArrayList<>(out);
    }

    private static List<Ficha> anilist(String query, String var, Object valor, Map<Long, Ficha> todas) throws Catalog.CatalogException {
        List<Ficha> out = new ArrayList<>();
        try {
            String body = new JSONObject().put("query", query).put("variables", new JSONObject().put(var, valor)).toString();
            JSONArray a = new JSONObject(http("https://graphql.anilist.co", body, "AniList")).getJSONObject("data").getJSONObject("Page").getJSONArray("media");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Ficha f = ficha(o, todas);
                f.expandida = true;
                JSONArray r = o.getJSONObject("relations").getJSONArray("edges");
                for (int j = 0; j < r.length(); j++) {
                    JSONObject e = r.getJSONObject(j), n = e.getJSONObject("node");
                    String rel = e.optString("relationType");
                    if (!"ANIME".equals(n.optString("type")) || !(rel.equals("SEQUEL") || rel.equals("PREQUEL"))) continue;
                    f.cadena.add(ficha(n, todas).id);
                }
                if ("JP".equals(o.optString("countryOfOrigin"))) out.add(f);
            }
        } catch (org.json.JSONException e) {
            throw new Catalog.CatalogException("AniList respondió algo que no entiendo.", e);
        }
        return out;
    }

    private static Ficha ficha(JSONObject o, Map<Long, Ficha> todas) {
        long id = o.optLong("id");
        Ficha f = todas.get(id);
        if (f != null) return f;
        f = new Ficha();
        f.id = id; f.mal = o.optLong("idMal"); f.formato = o.optString("format"); f.capitulos = o.optInt("episodes");
        JSONObject n = o.optJSONObject("title"), s = o.optJSONObject("startDate");
        if (n != null) { f.romaji = n.isNull("romaji") ? "" : n.optString("romaji"); f.nativo = n.isNull("native") ? "" : n.optString("native"); }
        if (s != null && s.optInt("year") > 0 && s.optInt("month") > 0 && s.optInt("day") > 0) f.inicio = fecha(String.format(Locale.ROOT, "%04d-%02d-%02d", s.optInt("year"), s.optInt("month"), s.optInt("day")));
        todas.put(id, f);
        return f;
    }

    /** La ficha que se estrenó en la misma fecha (±10 días por preestrenos); a igualdad, la del mismo nombre japonés. */
    private static Ficha base(List<Ficha> l, String original, Long estreno, boolean peli) {
        Ficha mejor = null;
        long nota = Long.MAX_VALUE;
        for (Ficha f : l) {
            if (f.inicio == null || (peli ? !"MOVIE".equals(f.formato) : !f.serie())) continue;
            long dias = Math.abs(f.inicio - estreno);
            if (dias > 10) continue;
            long n = dias + (plano(f.nativo).equals(plano(original)) ? 0 : 100) + ("ONA".equals(f.formato) ? 1 : 0);
            if (n < nota) { nota = n; mejor = f; }
        }
        return mejor;
    }

    /** Todas las temporadas enlazadas (anteriores y siguientes) de una ficha, incluida ella. */
    private static List<Ficha> cadena(Ficha base, Map<Long, Ficha> todas, Sigue sigue) throws Catalog.CatalogException {
        Set<Long> vistas = new LinkedHashSet<>();
        vistas.add(base.id);
        for (int v = 0; v < MAX_VUELTAS; v++) {
            sigue.revisar();
            JSONArray faltan = new JSONArray();
            for (boolean crece = true; crece; ) {
                crece = false;
                for (Long id : new ArrayList<>(vistas)) crece |= vistas.addAll(todas.get(id).cadena);
            }
            for (Long id : vistas) if (!todas.get(id).expandida) faltan.put(id.longValue());
            if (faltan.length() == 0) break;
            anilist("query($s:[Int]){Page(perPage:50){media(id_in:$s,type:ANIME){" + CAMPOS + " relations{edges{relationType(version:2) node{type " + CAMPOS + "}}}}}}", "s", faltan, todas);
            for (int i = 0; i < faltan.length(); i++) todas.get(faltan.optLong(i)).expandida = true;
        }
        List<Ficha> out = new ArrayList<>();
        for (Long id : vistas) { Ficha f = todas.get(id); if (f.serie() && f.inicio != null) out.add(f); }
        return out;
    }

    private static final class Ubicado { Ficha ficha; int numero; }

    /**
     * Ficha y número del capítulo. Se busca con qué capítulo de TMDB empezó cada ficha y manda la última que empezó
     * antes (o en) el pedido; el número es la distancia hasta ese comienzo. Si la temporada de TMDB no contiene ningún
     * comienzo (numeración corrida), se suma la anterior.
     */
    private static Ubicado ubicar(Catalog.Tmdb tmdb, Catalog.Title t, Catalog.Episode ep, Ficha base, List<Ficha> fichas, Sigue sigue) throws Catalog.CatalogException {
        List<Catalog.Episode> l = new ArrayList<>();
        for (int s = ep.season; s >= 1; s--) {
            sigue.revisar();
            List<Catalog.Episode> x = new ArrayList<>();
            for (Catalog.Episode e : tmdb.episodes(t, new Catalog.Season(s, "", 0))) if (s < ep.season || e.number <= ep.number) x.add(e);
            l.addAll(0, x);
            Ubicado u = null;
            int mejor = -1;
            for (Ficha f : fichas) {
                int c = comienzo(l, f, base);
                if (c < 0 || c < mejor || (c == mejor && !"TV".equals(f.formato))) continue;
                mejor = c;
                u = new Ubicado();
                u.ficha = f; u.numero = l.size() - c;
            }
            if (u != null) return u;
        }
        throw error("Las fechas de TMDB y AniList no calzan: no puedo saber qué capítulo es en AnimeAV1.");
    }

    /** Posición del capítulo con que empezó la ficha, o -1. Las fechas pueden diferir unos días (preestrenos, zona horaria). */
    private static int comienzo(List<Catalog.Episode> l, Ficha f, Ficha base) {
        int arranque = -1, cercano = -1;
        long da = 11, dc = 11;
        for (int i = 0; i < l.size(); i++) {
            Long d = fecha(l.get(i).airDate);
            if (d == null) continue;
            long dif = Math.abs(d - f.inicio);
            Long antes = i == 0 ? null : fecha(l.get(i - 1).airDate);
            boolean primero = l.get(i).number == 1 || (antes != null && d - antes >= 14);   // temporada nueva o vuelta de una pausa
            if (primero && dif < da) { da = dif; arranque = i; }
            if (dif < dc) { dc = dif; cercano = i; }
        }
        if (dc <= 1 && f.formato.equals(base.formato)) return cercano;
        return arranque;   // sin fecha casi exacta ni comienzo claro no se adivina
    }

    // ---------------------------------------------------------------- la página en AnimeAV1

    private static final Map<Long, String> SLUGS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Pattern EN_LISTA = Pattern.compile("href=\"/media/([a-z0-9-]+)\"");

    private static String pagina(Ficha f, int numero, Sigue sigue) throws Catalog.CatalogException {
        return capitulo(ubicarPagina(f, sigue), numero, f.romaji);
    }

    /** El enlace del capítulo si la página {clave, html} lo publica; si no, {@link Todavia}. */
    private static String capitulo(String[] x, int numero, String nombre) throws Catalog.CatalogException {
        String s = x[0], html = x[1];
        if (!html.contains("href=\"/media/" + s + "/" + numero + "\"") && !Pattern.compile("[{,]number:" + numero + "[},]").matcher(html).find())
            throw new Todavia("AnimeAV1 todavía no tiene el capítulo " + numero + " de «" + nombre + "».");
        return WEB + "/media/" + s + "/" + numero;
    }

    /** {clave, página} de esa ficha en AnimeAV1. */
    private static String[] ubicarPagina(Ficha f, Sigue sigue) throws Catalog.CatalogException {
        Set<String> posibles = new LinkedHashSet<>();
        String sabido = SLUGS.get(f.mal);
        if (sabido != null) posibles.add(sabido);
        else {
            String s = slug(f.romaji);
            if (!s.isEmpty()) posibles.add(s);
        }
        String[] r = verificar(posibles, f.mal, sigue);
        if (r != null) return r;
        String html = bajar("/catalogo?search=" + enc(f.romaji));
        Matcher m = EN_LISTA.matcher(html == null ? "" : html);
        List<String> lista = new ArrayList<>();
        while (m.find()) if (!posibles.contains(m.group(1)) && !lista.contains(m.group(1))) lista.add(m.group(1));
        r = verificar(new LinkedHashSet<>(cercanas(lista, slug(f.romaji))), f.mal, sigue);
        if (r != null) return r;
        throw new NoEsta("No encontré «" + f.romaji + "» en AnimeAV1. Prueba con otra fuente.");
    }

    /**
     * Las páginas que vale la pena mirar, de la más parecida a la menos. El buscador del sitio las da en cualquier orden: con
     * una franquicia grande, la serie quedaba después del corte y se decía que no estaba (Ranma ½, que ahí se llama «ranma»).
     */
    static List<String> cercanas(List<String> claves, String buscada) {
        List<String> l = new ArrayList<>(claves);
        java.util.Collections.sort(l, (a, b) -> Integer.compare(distancia(a, buscada), distancia(b, buscada)));   // a igualdad, el orden del sitio
        return l.size() > MAX_PAGINAS ? new ArrayList<>(l.subList(0, MAX_PAGINAS)) : l;
    }
    /** Cuántas letras hay que cambiar, poner o sacar para pasar de una clave a la otra. */
    private static int distancia(String a, String b) {
        int[] d = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) d[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int antes = d[0]; d[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int t = d[j];
                d[j] = Math.min(Math.min(d[j], d[j - 1]) + 1, antes + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                antes = t;
            }
        }
        return d[b.length()];
    }

    /** La primera página que publica ese número de MyAnimeList; null si ninguna. */
    private static String[] verificar(Set<String> slugs, long mal, Sigue sigue) throws Catalog.CatalogException {
        for (String s : slugs) {
            sigue.revisar();
            String html = bajar("/media/" + s);
            if (html == null) continue;
            Matcher m = Pattern.compile("slug:\"" + Pattern.quote(s) + "\",malId:(\\d+)").matcher(html);
            if (!m.find() || !m.group(1).equals(String.valueOf(mal))) continue;
            SLUGS.put(mal, s);
            return new String[] { s, html };
        }
        return null;
    }

    /** null si la página no existe (404). */
    static String bajar(String ruta) throws Catalog.CatalogException {
        return http(WEB + ruta, null, "AnimeAV1");
    }

    // ---------------------------------------------------------------- utilidades

    static String slug(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("['’`]", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    private static String plano(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static Long fecha(String s) {
        if (s == null || !s.matches("\\d{4}-\\d{2}-\\d{2}.*")) return null;
        java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.clear();
        c.set(Integer.parseInt(s.substring(0, 4)), Integer.parseInt(s.substring(5, 7)) - 1, Integer.parseInt(s.substring(8, 10)));
        return (long) Math.floor(c.getTimeInMillis() / 86400000d);
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (java.io.UnsupportedEncodingException e) { return ""; }
    }

    private static Catalog.CatalogException error(String s) { return new Catalog.CatalogException(s); }

    private static String http(String u, String post, String quien) throws Catalog.CatalogException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(12000);
            if (post != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Accept", "application/json");
                try (OutputStream o = c.getOutputStream()) { o.write(post.getBytes("UTF-8")); }
            }
            int code = c.getResponseCode();
            if (code == 404 && post == null) return null;
            if (code == 429) throw error(quien + " pide esperar un minuto (demasiadas consultas).");
            if (code >= 400) throw error(quien + " respondió con error " + code + ".");
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0 && bo.size() < 4 * 1024 * 1024) bo.write(buf, 0, n);
                return bo.toString("UTF-8");
            }
        } catch (java.io.IOException e) {
            throw new Catalog.CatalogException("Sin conexión con " + quien + ". Revisa el internet.", e);
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
