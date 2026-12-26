package com.mochi.player;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Único dueño de los canales en vivo: listas IPTV, favoritos, grupos propios, vistos y señal. Lo usan el reproductor, las
 * pantallas («En vivo y videos») y la IA. Las pantallas solo reciben ids opacos: la dirección de una lista o de un canal
 * puede traer usuario y clave, y no sale de aquí. Casi todo lee archivos: llamar fuera del hilo de la pantalla.
 */
public final class Canales {
    private Canales() { }

    static final String FAV = "★";
    /** Id de «tus favoritos» como si fuera una lista más. */
    public static final String FAVORITOS = "fav";

    // ---------------------------------------------------------------- nombres

    /** Nombre limpio para mostrar: sin estrellitas ni el «| CL» del final. */
    static String limpio(String n) {
        String s = n.replaceAll("[✪★☆✦✧]", " ").replaceAll("\\s*\\|\\s*[A-Z]{2,3}\\s*$", "").replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? n : s;
    }

    static String norm(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** ¿El nombre contiene lo escrito? Sin importar tildes ni mayúsculas. */
    public static boolean coincide(Canal k, String buscado) {
        String q = norm(buscado.trim());
        if (q.isEmpty()) return true;
        if (k.ch.key == null) k.ch.key = norm(k.nombre);
        return k.ch.key.contains(q);
    }

    static String icono(String g) {
        String n = norm(g);
        return n.contains("deport") || n.contains("sport") ? "⚽" : n.contains("notic") || n.contains("news") ? "📰" : n.contains("infantil") || n.contains("kids") || n.contains("anime") ? "🧸"
                : n.contains("cine") || n.contains("serie") || n.contains("movie") || n.contains("pelicul") ? "🎬" : n.contains("relig") ? "⛪" : n.contains("radio") ? "📻"
                : n.contains("music") ? "🎵" : n.contains("cultur") || n.contains("document") ? "🎓" : "📺";
    }

    // ---------------------------------------------------------------- listas leídas (una sola copia para toda la app)

    static final class Leida {
        final long sello; final List<Iptv.Ch> canales; final Map<String, Iptv.Ch> porUrl = new HashMap<>();
        Leida(long sello, List<Iptv.Ch> canales) { this.sello = sello; this.canales = canales; for (Iptv.Ch c : canales) porUrl.put(c.url, c); }
    }
    private static final Map<String, SoftReference<Leida>> LEIDAS = new ConcurrentHashMap<>();
    private static final Map<String, Object[]> SENAL = new ConcurrentHashMap<>();   // lista → {sello, Checker.Result}

    /** La lista guardada en el aparato; se vuelve a leer solo si cambió. Si falta memoria (la TCL tiene poca), se suelta sola. */
    static Leida leer(Context c, String u) {
        long s = Iptv.file(c, u).lastModified();
        SoftReference<Leida> r = LEIDAS.get(u);
        Leida l = r == null ? null : r.get();
        if (l != null && l.sello == s) return l;
        l = new Leida(s, Iptv.load(c, u));
        LEIDAS.put(u, new SoftReference<>(l));
        return l;
    }

    /** Qué canales de la lista respondieron la última vez que se revisó. */
    static Checker.Result senal(Context c, String u) {
        long s = Checker.file(c, u).lastModified();
        Object[] ya = SENAL.get(u);
        if (ya != null && (Long) ya[0] == s) return (Checker.Result) ya[1];
        Checker.Result r = Checker.load(c, u);
        SENAL.put(u, new Object[] { s, r });
        return r;
    }

    private static SharedPreferences prefs(Context c) { return PuenteProvider.prefs(c); }

    private static String urlDe(Context c, String id) {
        if (id != null && id.matches("l[0-9a-f]{16}")) for (String u : PuenteProvider.listas(c)) if (id.equals(PuenteProvider.id("l", u))) return u;
        return null;
    }

    /** ¿Tiene forma de id de una página de canales? Lo que llega en un pedido de abrir se revisa antes de usarlo. */
    public static boolean idValido(String id) { return FAVORITOS.equals(id) || (id != null && id.matches("[lg][0-9a-f]{16}")); }

    // ---------------------------------------------------------------- favoritos y grupos: prefs "cols" = {nombre: [{l: lista, u: canal}]}

    static JSONObject colecciones(SharedPreferences p) { try { return new JSONObject(p.getString("cols", "{}")); } catch (Exception e) { return new JSONObject(); } }

    static synchronized void guardarColecciones(SharedPreferences p, JSONObject o) { p.edit().putString("cols", o.toString()).apply(); }

    static List<String> nombresDeGrupos(JSONObject cols) {
        List<String> out = new ArrayList<>();
        for (Iterator<String> it = cols.keys(); it.hasNext();) { String k = it.next(); if (!FAV.equals(k)) out.add(k); }
        return out;
    }

    static int lugar(JSONArray a, String lista, String url) {
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e != null && url.equals(e.optString("u")) && String.valueOf(lista).equals(e.optString("l"))) return i;
        }
        return -1;
    }

    /** Pone o quita el canal. true = quedó dentro. */
    static boolean alternar(JSONObject cols, String col, String lista, String url) throws org.json.JSONException {
        JSONArray a = cols.optJSONArray(col);
        if (a == null) a = new JSONArray();
        int i = lugar(a, lista, url);
        if (i >= 0) a.remove(i); else a.put(new JSONObject().put("l", lista).put("u", url));
        cols.put(col, a);
        return i < 0;
    }

    static void alFrente(JSONObject cols, String col, String lista, String url) throws org.json.JSONException {
        JSONArray a = cols.optJSONArray(col), n = new JSONArray();
        int i = lugar(a, lista, url);
        if (i < 0) return;
        n.put(a.get(i));
        for (int k = 0; k < a.length(); k++) if (k != i) n.put(a.get(k));
        cols.put(col, n);
    }

    /** null = se puede usar ese nombre; si no, por qué no. */
    static String nombreDeGrupo(JSONObject cols, String nombre) {
        if (nombre == null || nombre.trim().isEmpty()) return "Escribe un nombre";
        String n = nombre.trim();
        return FAV.equals(n) || cols.has(n) ? "Ya existe un grupo con ese nombre" : null;
    }

    /** Le cambia el nombre sin moverlo de su lugar. */
    static JSONObject renombrado(JSONObject cols, String de, String a) throws org.json.JSONException {
        JSONObject o = new JSONObject();
        for (Iterator<String> it = cols.keys(); it.hasNext();) { String k = it.next(); o.put(k.equals(de) ? a : k, cols.get(k)); }
        return o;
    }

    static List<Iptv.Ch> coleccion(Context c, String col, String soloLista) {
        List<Iptv.Ch> out = new ArrayList<>();
        JSONArray a = colecciones(prefs(c)).optJSONArray(col);
        if (a == null) return out;
        Set<String> guardadas = new HashSet<>(PuenteProvider.listas(c));
        for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            String l = e == null ? "" : e.optString("l");
            if (!guardadas.contains(l) || (soloLista != null && !soloLista.equals(l))) continue;
            Iptv.Ch ch = leer(c, l).porUrl.get(e.optString("u"));
            if (ch != null) out.add(ch);
        }
        return out;
    }

    private static String grupoDe(JSONObject cols, String id) {
        for (String g : nombresDeGrupos(cols)) if (PuenteProvider.id("g", g).equals(id)) return g;
        return null;
    }

    // ---------------------------------------------------------------- vistos

    static synchronized void visto(SharedPreferences p, String url) {
        try { JSONObject o = vistos(p); o.put(url, System.currentTimeMillis()); p.edit().putString("seen", o.toString()).apply(); } catch (Exception ignored) { }
    }

    static JSONObject vistos(SharedPreferences p) { try { return new JSONObject(p.getString("seen", "{}")); } catch (Exception e) { return new JSONObject(); } }

    /** «recién», «hace 5 min», «ayer»… o vacío si nunca. */
    public static String hace(long t, long ahora) {
        if (t <= 0) return "";
        long m = (ahora - t) / 60000;
        return m < 1 ? "recién" : m < 60 ? "hace " + m + " min" : m < 24 * 60 ? "hace " + m / 60 + " h" : m < 48 * 60 ? "ayer" : "hace " + m / 1440 + " días";
    }

    // ---------------------------------------------------------------- lo que ven las pantallas

    private static volatile String sonaba;
    /** El reproductor avisa qué canal sonaba al pasar a su lista. */
    static void dejarSonando(String url) { sonaba = url; }
    /** En qué lugar de [l] está el canal que sonaba, una sola vez; -1 si no hay o no está. */
    public static int recienVisto(List<Canal> l) {
        String u = sonaba; sonaba = null;
        if (u != null) for (int i = 0; i < l.size(); i++) if (u.equals(l.get(i).ch.url)) return i;
        return -1;
    }

    public static final class Canal {
        final Iptv.Ch ch;
        /** Única dentro de su página: para las listas de la pantalla. No dice nada del canal. */
        public final String clave;
        public final String nombre, grupo, lista; public final boolean favorito, sinSenal; public final long visto;
        Canal(Iptv.Ch ch, String clave, String lista, boolean favorito, boolean sinSenal, long visto) {
            this.ch = ch; this.clave = clave; this.nombre = limpio(ch.name); this.grupo = ch.group == null ? "" : ch.group; this.lista = lista;
            this.favorito = favorito; this.sinSenal = sinSenal; this.visto = visto;
        }
    }
    /** Una lista guardada. [revisada] = cuándo se miró la señal (0 = nunca). */
    public static final class Lista {
        public final String id, nombre; public final int canales, conSenal; public final long revisada;
        Lista(String id, String nombre, int canales, int conSenal, long revisada) { this.id = id; this.nombre = nombre; this.canales = canales; this.conSenal = conSenal; this.revisada = revisada; }
    }
    public static final class Grupo {
        public final String id, nombre, icono; public final int canales;
        Grupo(String id, String nombre, String icono, int canales) { this.id = id; this.nombre = nombre; this.icono = icono; this.canales = canales; }
    }
    public static final class Resumen {
        public final List<Canal> favoritos = new ArrayList<>(), recientes = new ArrayList<>();
        public final List<Grupo> grupos = new ArrayList<>(); public final List<Lista> listas = new ArrayList<>();
    }
    /** Los canales de una lista, de tus favoritos o de un grupo tuyo. [lista] no es null solo si es una lista. */
    public static final class Pagina {
        public final String id, titulo; public final Lista lista; public final List<Canal> canales; public final List<Grupo> grupos;
        Pagina(String id, String titulo, Lista lista, List<Canal> canales, List<Grupo> grupos) { this.id = id; this.titulo = titulo; this.lista = lista; this.canales = canales; this.grupos = grupos; }
        public boolean tuya() { return id.startsWith("g"); }
    }

    /** El canal de un id de Explorar ({@link Motor.Canal#id}), con todo lo que piden sus opciones. null si ya no está. Lee las listas: fuera del hilo de la pantalla. */
    public static Canal porId(Context c, String id) {
        if (id == null || !id.matches("c[0-9a-f]{16}")) return null;
        for (String l : PuenteProvider.listas(c)) for (Iptv.Ch ch : leer(c, l).canales)
            if (id.equals(PuenteProvider.id("c", l + "\n" + ch.url))) return paraPantalla(c, java.util.Collections.singletonList(ch)).get(0);
        return null;
    }

    private static List<Canal> paraPantalla(Context c, List<Iptv.Ch> l) {
        Set<String> fav = new HashSet<>();
        JSONArray a = colecciones(prefs(c)).optJSONArray(FAV);
        if (a != null) for (int i = 0; i < a.length(); i++) { JSONObject e = a.optJSONObject(i); if (e != null) fav.add(e.optString("l") + "\n" + e.optString("u")); }
        JSONObject seen = vistos(prefs(c));
        Map<String, Checker.Result> sen = new HashMap<>();
        Map<String, String> nombres = new HashMap<>();
        List<Canal> out = new ArrayList<>(l.size());
        for (int i = 0; i < l.size(); i++) {
            Iptv.Ch ch = l.get(i);
            Checker.Result r = sen.get(ch.list);
            if (r == null) { r = senal(c, ch.list); sen.put(ch.list, r); nombres.put(ch.list, nombre(c, ch.list)); }
            out.add(new Canal(ch, "k" + i, nombres.get(ch.list), fav.contains(ch.list + "\n" + ch.url), r.dead(ch.url), seen.optLong(ch.url, 0)));
        }
        return out;
    }

    static String nombre(Context c, String u) {
        String n = PuenteProvider.nombreLista(c, u);
        return n == null || n.trim().isEmpty() ? "Lista sin nombre" : n;
    }

    private static Lista lista(Context c, String u) {
        List<Iptv.Ch> l = leer(c, u).canales;
        Checker.Result r = senal(c, u);
        int n = 0;
        for (Iptv.Ch ch : l) if (!r.dead(ch.url)) n++;
        return new Lista(PuenteProvider.id("l", u), nombre(c, u), l.size(), n, r.time);
    }

    /** Todo lo de la pestaña Canales. */
    public static Resumen resumen(Context c) {
        Resumen r = new Resumen();
        List<String> listas = PuenteProvider.listas(c);
        for (String u : listas) r.listas.add(lista(c, u));
        r.favoritos.addAll(paraPantalla(c, coleccion(c, FAV, null)));
        JSONObject cols = colecciones(prefs(c));
        for (String g : nombresDeGrupos(cols)) {
            String i = icono(g);
            r.grupos.add(new Grupo(PuenteProvider.id("g", g), g, "📺".equals(i) ? "📁" : i, coleccion(c, g, null).size()));
        }
        List<Iptv.Ch> rec = new ArrayList<>();
        for (JSONObject o : Historial.leer(prefs(c), "chrecents")) {
            if (!listas.contains(o.optString("l"))) continue;
            Iptv.Ch ch = leer(c, o.optString("l")).porUrl.get(o.optString("u"));
            if (ch != null && !rec.contains(ch) && rec.size() < 14) rec.add(ch);
        }
        r.recientes.addAll(paraPantalla(c, rec));
        return r;
    }

    /** null = esa lista o ese grupo ya no existe. */
    public static Pagina pagina(Context c, String id) {
        if (FAVORITOS.equals(id)) return new Pagina(id, "★ Favoritos", null, paraPantalla(c, coleccion(c, FAV, null)), new ArrayList<>());
        if (!idValido(id)) return null;
        if (id.startsWith("g")) {
            String g = grupoDe(colecciones(prefs(c)), id);
            return g == null ? null : new Pagina(id, g, null, paraPantalla(c, coleccion(c, g, null)), new ArrayList<>());
        }
        String u = urlDe(c, id);
        if (u == null) return null;
        List<Canal> l = paraPantalla(c, leer(c, u).canales);
        Map<String, Integer> n = new LinkedHashMap<>();
        for (Canal k : l) { Integer x = n.get(k.grupo); n.put(k.grupo, (x == null ? 0 : x) + (k.sinSenal ? 0 : 1)); }
        List<Grupo> gs = new ArrayList<>();
        for (Map.Entry<String, Integer> e : n.entrySet()) gs.add(new Grupo(e.getKey(), e.getKey(), icono(e.getKey()), e.getValue()));
        return new Pagina(id, nombre(c, u), lista(c, u), l, gs);
    }

    private static final Set<String> SIN_LOGO = ConcurrentHashMap.newKeySet();   // no se pudo bajar: no insistir hasta reabrir la app

    /** El logo si ya está en memoria: para que la grilla no parpadee. */
    public static Bitmap logoListo(Canal k) { return k.ch.logo == null || k.ch.logo.isEmpty() ? null : Logos.mem.get(k.ch.logo); }
    /** El logo, de disco o de la red. null = no tiene o no se pudo. */
    public static Bitmap logo(Context c, Canal k) {
        String u = k.ch.logo;
        if (u == null || u.isEmpty() || SIN_LOGO.contains(u)) return null;
        Bitmap b = Logos.get(c, u);
        if (b == null) SIN_LOGO.add(u);
        return b;
    }

    // ---------------------------------------------------------------- abrir

    /** El canal tocado y con cuáles se cambia de canal (lo que estaba a la vista). */
    static final class Pedido {
        final String id; final Iptv.Ch ch; final List<Iptv.Ch> conjunto;
        Pedido(String id, Iptv.Ch ch, List<Iptv.Ch> conjunto) { this.id = id; this.ch = ch; this.conjunto = conjunto; }
    }
    private static volatile Pedido pedido;

    /** Pone el canal en el reproductor; canal siguiente y anterior recorren [aLaVista]. Atrás vuelve a donde estabas. */
    public static void ver(Context c, Canal k, List<Canal> aLaVista) {
        List<Iptv.Ch> l = new ArrayList<>(aLaVista.size());
        for (Canal x : aLaVista) l.add(x.ch);
        String id = PuenteProvider.id("c", k.ch.list + "\n" + k.ch.url);
        pedido = new Pedido(id, k.ch, l);
        c.startActivity(new Intent(c, PlayerActivity.class).putExtra("puente_id", id).putExtra(PlayerActivity.DESDE_INICIO, true));
    }

    /** Lo toma el reproductor. null si el pedido es de otro (la IA) o la app se cerró entre medio: se busca por id. */
    static Pedido tomar(String id) { Pedido p = pedido; pedido = null; return p != null && p.id.equals(id) ? p : null; }

    // ---------------------------------------------------------------- acciones de un canal

    public static synchronized boolean alternarFavorito(Context c, Canal k) { return alternarEn(c, FAV, k.ch); }

    static synchronized boolean alternarEn(Context c, String col, Iptv.Ch ch) {
        try {
            JSONObject o = colecciones(prefs(c));
            boolean dentro = alternar(o, col, ch.list, ch.url);
            guardarColecciones(prefs(c), o);
            return dentro;
        } catch (Exception e) { return false; }
    }

    /** Tus grupos y si el canal está en cada uno (en [canales]: 1 está, 0 no). */
    public static List<Grupo> gruposDe(Context c, Canal k) {
        List<Grupo> out = new ArrayList<>();
        JSONObject o = colecciones(prefs(c));
        for (String g : nombresDeGrupos(o)) out.add(new Grupo(PuenteProvider.id("g", g), g, icono(g), lugar(o.optJSONArray(g), k.ch.list, k.ch.url) >= 0 ? 1 : 0));
        return out;
    }

    public static synchronized void alternarEnGrupo(Context c, String grupo, Canal k) {
        String g = grupoDe(colecciones(prefs(c)), grupo);
        if (g != null) alternarEn(c, g, k.ch);
    }

    /** Lo deja primero en tus favoritos o en ese grupo. */
    public static synchronized void ponerPrimero(Context c, String pagina, Canal k) {
        JSONObject o = colecciones(prefs(c));
        String col = FAVORITOS.equals(pagina) ? FAV : grupoDe(o, pagina);
        if (col == null) return;
        try { alFrente(o, col, k.ch.list, k.ch.url); guardarColecciones(prefs(c), o); } catch (Exception ignored) { }
    }

    /** Crea un grupo, con ese canal adentro si no es null. Devuelve null o por qué no se pudo. */
    public static synchronized String crearGrupo(Context c, String nombre, Canal k) {
        JSONObject o = colecciones(prefs(c));
        String no = nombreDeGrupo(o, nombre);
        if (no != null) return no;
        try {
            if (k == null) o.put(nombre.trim(), new JSONArray()); else alternar(o, nombre.trim(), k.ch.list, k.ch.url);
            guardarColecciones(prefs(c), o);
            return null;
        } catch (Exception e) { return "No pude guardar el grupo"; }
    }

    /** El id cambia con el nombre: devuelve el nuevo, o null si no se pudo ([motivo] lo explica). */
    public static synchronized String renombrarGrupo(Context c, String id, String nombre, String[] motivo) {
        JSONObject o = colecciones(prefs(c));
        String g = grupoDe(o, id);
        if (g == null) { motivo[0] = "Ese grupo ya no existe"; return null; }
        if (nombre != null && g.equals(nombre.trim())) return id;
        String no = nombreDeGrupo(o, nombre);
        if (no != null) { motivo[0] = no; return null; }
        try { guardarColecciones(prefs(c), renombrado(o, g, nombre.trim())); } catch (Exception e) { motivo[0] = "No pude guardar el nombre"; return null; }
        return PuenteProvider.id("g", nombre.trim());
    }

    /** Borra el grupo; los canales siguen en sus listas. */
    public static synchronized void borrarGrupo(Context c, String id) {
        JSONObject o = colecciones(prefs(c));
        String g = grupoDe(o, id);
        if (g != null) { o.remove(g); guardarColecciones(prefs(c), o); }
    }

    // ---------------------------------------------------------------- listas: agregar, actualizar, renombrar, borrar

    /** Cómo salió: [id] de la lista guardada, o [motivo] (texto de la app: nunca trae el enlace). */
    public static final class Resultado {
        public final String id, motivo; public final int canales;
        Resultado(String id, int canales, String motivo) { this.id = id; this.canales = canales; this.motivo = motivo; }
    }

    /** No es una lista de canales: puede ser un video. El reproductor lo distingue de un corte de red. */
    static final class NoEsLista extends Exception { NoEsLista(String m) { super(m); } }

    /** Baja la lista y la guarda. Si algo falla, lo que había queda igual. Usa la red. */
    static int bajar(Context c, String u, Map<String, String> cabeceras) throws Exception {
        String text = Iptv.download(u, cabeceras);
        if (!Iptv.esListaDeCanales(text)) throw new NoEsLista("Ese enlace no es una lista de canales");
        int n = Iptv.parse(text).size();
        if (n == 0) throw new NoEsLista("Esa lista no trae canales");
        Uri x = Uri.parse(u);
        String f = x.getLastPathSegment();
        Iptv.save(c, prefs(c), u, f != null && f.toLowerCase(Locale.ROOT).contains(".m3u") ? f.replaceAll("(?i)\\.m3u8?$", "") : String.valueOf(x.getHost()), text, n);
        LEIDAS.remove(u);
        return n;
    }

    /** El motivo en palabras simples. El mensaje de una excepción de red puede traer la dirección completa: no se muestra. */
    static String motivo(Exception e) {
        if (e instanceof NoEsLista) return e.getMessage();
        if (e instanceof java.net.UnknownHostException) return "No encuentro ese servidor. Revisa el enlace o la conexión";
        if (e instanceof java.net.SocketTimeoutException) return "El servidor no responde";
        String m = String.valueOf(e.getMessage());
        return m.matches("El servidor respondió \\d+") ? m : "No pude bajar la lista";
    }

    /** Agrega una lista por su enlace. Acepta «enlace|Cabecera=valor», como el reproductor. Usa la red. */
    public static Resultado agregar(Context c, String texto, String nombre) {
        String t = texto == null ? "" : texto.trim();
        Map<String, String> h = new LinkedHashMap<>();
        int bar = t.indexOf('|');
        if (bar > 0) {
            for (String kv : t.substring(bar + 1).split("&")) { int eq = kv.indexOf('='); if (eq > 0) h.put(Uri.decode(kv.substring(0, eq)), Uri.decode(kv.substring(eq + 1))); }
            t = t.substring(0, bar);
        }
        String u = Motor.enlaceEn(t);
        if (u == null || !u.toLowerCase(Locale.ROOT).startsWith("http")) return new Resultado(null, 0, "Pega el enlace de la lista: parte con http");
        try {
            int n = bajar(c, u, h);
            if (nombre != null && !nombre.trim().isEmpty()) Iptv.rename(prefs(c), u, nombre.trim());
            return new Resultado(PuenteProvider.id("l", u), n, null);
        } catch (Exception e) { return new Resultado(null, 0, motivo(e)); }
    }

    /** Vuelve a bajar la lista. Usa la red. */
    public static Resultado actualizar(Context c, String id) {
        String u = urlDe(c, id);
        if (u == null) return new Resultado(null, 0, "Esa lista ya no está");
        try { return new Resultado(id, bajar(c, u, null), null); } catch (Exception e) { return new Resultado(null, 0, motivo(e)); }
    }

    public static void renombrar(Context c, String id, String nombre) {
        String u = urlDe(c, id);
        if (u != null && nombre != null && !nombre.trim().isEmpty()) Iptv.rename(prefs(c), u, nombre.trim());
    }

    /** Borra la lista guardada en el aparato. Sus favoritos dejan de verse; si la agregas de nuevo, vuelven. */
    public static void borrar(Context c, String id) {
        String u = urlDe(c, id);
        if (u == null) return;
        if (u.equals(Checker.running)) Checker.cancel();
        Iptv.remove(c, prefs(c), u);
        Checker.file(c, u).delete();
        LEIDAS.remove(u); SENAL.remove(u);
    }

    // ---------------------------------------------------------------- señal

    /** Una revisión en curso. */
    public static final class Revision {
        public final String lista; public final int hechos, total;
        Revision(String lista, int hechos, int total) { this.lista = lista; this.hechos = hechos; this.total = total; }
    }
    private static volatile Revision revision;
    private static volatile String revisando;
    private static final Map<String, Long> HECHAS = new ConcurrentHashMap<>();   // si el resultado no se pudo guardar, no repetirla sin parar

    /** Lo que se está revisando ahora, o null. */
    public static Revision revision() {
        String r = Checker.running;
        if (r == null) return null;
        Revision x = revision;
        return x != null && r.equals(revisando) ? x : new Revision(PuenteProvider.id("l", r), 0, 0);
    }

    /**
     * Revisa qué canales responden. Sola, una vez al día por lista; [ahora] = la pidió la persona. Mientras tanto vale el
     * resultado anterior. false = ya hay otra revisión o no hace falta.
     */
    public static synchronized boolean revisar(Context c, String id, boolean ahora) {
        String u = urlDe(c, id);
        if (u == null || Checker.running != null || (!ahora && !Checker.stale(c, u))) return false;
        Long hecha = HECHAS.get(u);
        if (!ahora && hecha != null && System.currentTimeMillis() - hecha < Checker.MAX_AGE) return false;
        List<Iptv.Ch> l = leer(c, u).canales;
        if (l.isEmpty()) return false;
        revisando = u; revision = new Revision(id, 0, l.size());
        Checker.run(c, u, l, new Checker.Listener() {
            @Override public void progress(int d, int t, int a) { revision = new Revision(id, d, t); }
            @Override public void finished(Checker.Result r) { HECHAS.put(u, System.currentTimeMillis()); revision = null; revisando = null; }
        });
        return true;
    }

    /** Al cerrar la app: que la revisión no siga sin nadie mirando. Solo corta la que se pidió desde las pantallas. */
    public static void dejarDeRevisar() { String r = revisando; if (r != null && r.equals(Checker.running)) Checker.cancel(); revisando = null; revision = null; }
}
