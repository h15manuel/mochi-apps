package com.mochi.player;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Único dueño de lo que viste en el reproductor: videos y canales recientes, el nombre que les pusiste y su foto.
 * «Seguir viendo» de Inicio, «En vivo y videos», el reproductor y la IA leen lo mismo. A las pantallas no les llega el enlace.
 */
public final class Historial {
    private Historial() { }

    // prefs "recents" (videos) y "chrecents" (canales): [{u, t, p, d, fin, sig, im, h, w}], lo último primero

    static List<JSONObject> leer(SharedPreferences p, String clave) {
        List<JSONObject> out = new ArrayList<>();
        try { JSONArray a = new JSONArray(p.getString(clave, "[]")); for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) out.add(o); } } catch (Exception ignored) { }
        return out;
    }

    /** Avisa a tus otros aparatos que cambió «Seguir viendo» (lo pone App). */
    static volatile Runnable alCambiar;

    static void guardar(SharedPreferences p, String clave, JSONArray a) {
        p.edit().putString(clave, a.toString()).apply();
        Runnable r = alCambiar;
        if (r != null && "recents".equals(clave)) r.run();
    }

    static void guardar(SharedPreferences p, String clave, List<JSONObject> l) {
        JSONArray a = new JSONArray();
        for (JSONObject o : l) a.put(o);
        guardar(p, clave, a);
    }

    // prefs "meta" = {enlace: {s: serie, e: capítulo, t: título de la página, src, tries}}

    private static JSONObject todosLosDatos(SharedPreferences p) { try { return new JSONObject(p.getString("meta", "{}")); } catch (Exception e) { return new JSONObject(); } }

    static JSONObject datos(SharedPreferences p, String u) { JSONObject m = todosLosDatos(p).optJSONObject(u); return m == null ? new JSONObject() : m; }

    static synchronized void ponerDatos(SharedPreferences p, String u, JSONObject m) {
        try { JSONObject t = todosLosDatos(p); t.put(u, m); p.edit().putString("meta", t.toString()).apply(); } catch (Exception ignored) { }
    }

    /** Lo que respondió trace.moe queda anotado; [r] null = no lo reconoció. */
    static void anotarReconocido(SharedPreferences p, String u, JSONObject r) {
        try {
            JSONObject m = datos(p, u);
            m.put("tries", m.optInt("tries", 0) + 1);
            if (r != null) { m.put("s", r.optString("s")).put("src", "trace.moe"); if (r.has("e")) m.put("e", r.optInt("e")); else m.remove("e"); }
            ponerDatos(p, u, m);
        } catch (Exception ignored) { }
    }

    /** El nombre que le pusiste o se reconoció, o el de la página. null = no se sabe. */
    static String nombreEn(JSONObject m) {
        String s = m.optString("s", "");
        if (!s.isEmpty()) return s + (m.optInt("e", 0) > 0 ? " · Cap. " + m.optInt("e") : "");
        String t = m.optString("t", "");
        return t.isEmpty() ? null : t;
    }

    /** Nombre para mostrar: el tuyo manda; si es de un sitio conocido, serie y capítulo; si no, lo que se sepa. */
    static String nombre(SharedPreferences p, String u, String guardado) {
        JSONObject m = datos(p, u);
        boolean tuyo = "tú".equals(m.optString("src"));
        if (!tuyo && FuenteWeb.de(u) != null && guardado != null && !guardado.isEmpty()) return FuenteWeb.titulo(u, guardado);
        String n = nombreEn(m);
        return n != null ? n : guardado == null || guardado.isEmpty() ? null : guardado;
    }

    static File foto(Context c, String u) { return archivo(new File(c.getFilesDir(), "shots"), u); }
    static File miniatura(Context c, String u) { return archivo(new File(c.getCacheDir(), "thumbs"), u); }
    private static File archivo(File d, String u) { d.mkdirs(); return new File(d, Integer.toHexString(u.hashCode()) + ".jpg"); }

    static Bitmap imagen(Context c, String u) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        for (File f : new File[] { foto(c, u), miniatura(c, u) }) {
            Bitmap b = f.exists() ? BitmapFactory.decodeFile(f.getPath(), o) : null;
            if (b != null && !Images.oscura(b)) return b;
        }
        return null;
    }

    // ---------------------------------------------------------------- lo que ven las pantallas

    /** Un video del historial, uno por serie. [aMedias]: se puede seguir (empezado, o el capítulo que toca). */
    public static final class Video {
        final String u;
        public final String id, titulo, imagen; public final long posMs, durMs; public final boolean terminado, siguiente, aMedias;
        /** La serie en su sitio («Capítulos»), o null si es un enlace suelto. */
        public final String serie;
        Video(String u, String titulo, String imagen, long posMs, long durMs, boolean terminado, boolean siguiente) {
            this.u = u; this.id = PuenteProvider.id("r", u); String s = FuenteWeb.serieDe(u); this.serie = FuenteWeb.claveValida(s) ? s : null; this.titulo = titulo; this.imagen = imagen; this.posMs = posMs; this.durMs = durMs;
            this.terminado = terminado; this.siguiente = siguiente; this.aMedias = !terminado && (posMs > 0 || siguiente);
        }
    }

    private static SharedPreferences prefs(Context c) { return PuenteProvider.prefs(c); }

    /** Los videos que viste, lo último primero. Solo lee. Fuera del hilo de la pantalla. */
    public static List<Video> videos(Context c) {
        List<Video> out = new ArrayList<>();
        for (JSONObject x : FuenteWeb.porSerie(leer(prefs(c), "recents"))) {
            String u = x.optString("u"), im = x.optString("im");
            if (u.isEmpty()) continue;
            out.add(new Video(u, Motor.tituloDe(c, u, x.optString("t", "")), im.startsWith("https://") ? im : null, x.optLong("p"), x.optLong("d"), x.optBoolean("fin"), x.optBoolean("sig")));
        }
        return out;
    }

    /**
     * Lo último que terminaste de cada serie de un sitio: el capítulo entero más alto que quedó como visto o pasado el 90 %.
     * Los que dejaste a medias no cuentan. [vistos] da lo marcado como visto de una serie.
     */
    static List<com.mochi.guide.data.AlDia.Visto> terminados(List<JSONObject> recientes, java.util.function.Function<String, java.util.Set<String>> vistos) {
        java.util.Map<String, long[]> max = new java.util.LinkedHashMap<>();   // serie → {capítulo, cuándo}
        for (JSONObject x : recientes) {
            String u = x.optString("u");
            FuenteWeb f = FuenteWeb.de(u);
            String s = f == null ? null : FuenteWeb.serieDe(u);
            if (s == null || !FuenteWeb.claveValida(s)) continue;
            long w = x.optLong("w"), p = x.optLong("p"), d = x.optLong("d");
            long[] m = max.get(s);
            if (m == null) {
                max.put(s, m = new long[] { 0, w });
                for (String v : vistos.apply(s)) if (v.matches("\\d{1,5}")) m[0] = Math.max(m[0], Long.parseLong(v));
            }
            double n = f.capituloDelEnlace(u);
            if (n >= 1 && n == Math.rint(n) && !x.optBoolean("sig") && (x.optBoolean("fin") || d > 300000 && p >= d * 0.9)) m[0] = Math.max(m[0], (long) n);
            m[1] = Math.max(m[1], w);
        }
        List<com.mochi.guide.data.AlDia.Visto> out = new ArrayList<>();
        for (java.util.Map.Entry<String, long[]> e : max.entrySet())
            if (e.getValue()[0] > 0) out.add(new com.mochi.guide.data.AlDia.Visto(e.getKey(), (int) e.getValue()[0], e.getValue()[1] > 0 ? e.getValue()[1] : System.currentTimeMillis()));
        return out;
    }

    /** Para poner al día la biblioteca al abrir la app. Fuera del hilo de la pantalla. */
    public static List<com.mochi.guide.data.AlDia.Visto> terminados(Context c) {
        com.mochi.guide.data.Biblioteca b = com.mochi.guide.data.AppGraph.Companion.get(c).getBiblioteca();
        return terminados(leer(prefs(c), "recents"), b::vistosEnSitio);
    }

    /** El número de MyAnimeList que trae la página de una serie (0 si no lo trae). Usa la red. */
    public static long malDeLaPagina(String serie) throws java.io.IOException { FuenteWeb.Serie s = FuenteWeb.serie(serie); return s == null ? 0 : s.mal; }

    /** La foto que sacó el reproductor. null = no hay (en la tele no se sacan): se usa [imagen]. Lee un archivo. */
    public static Bitmap foto(Context c, Video v) { return imagen(c, v.u); }

    static String enlace(Context c, String id) {
        for (JSONObject x : leer(prefs(c), "recents")) if (PuenteProvider.id("r", x.optString("u")).equals(id)) return x.optString("u");
        return null;
    }

    /** Lo abre desde el comienzo. */
    public static void verDesdeElPrincipio(Context c, String id) {
        String u = enlace(c, id);
        if (u == null) return;
        List<JSONObject> l = leer(prefs(c), "recents");
        for (JSONObject x : l) if (u.equals(x.optString("u"))) try { x.put("p", 0).put("w", System.currentTimeMillis()); } catch (Exception ignored) { }
        guardar(prefs(c), "recents", l);
        Motor.abrirReciente(c, id);
    }

    public static void ponerNombre(Context c, String id, String nombre) {
        String u = enlace(c, id);
        if (u == null || nombre == null || nombre.trim().isEmpty()) return;
        try { JSONObject m = datos(prefs(c), u); m.put("s", nombre.trim()).put("src", "tú").remove("e"); ponerDatos(prefs(c), u, m); } catch (Exception ignored) { }
    }

    /** Busca qué anime es con la foto del video (trace.moe; solo se envía la foto). null = lo reconoció. Usa la red. */
    public static String averiguar(Context c, String id) {
        String u = enlace(c, id);
        if (u == null) return "Ese video ya no está en tu historial";
        File f = foto(c, u).exists() ? foto(c, u) : miniatura(c, u);
        if (!f.exists()) return "Todavía no hay una foto de ese video. Míralo un ratito y vuelve a probar";
        JSONObject r = Ident.fromShot(f);
        anotarReconocido(prefs(c), u, r);
        return r == null ? "No lo reconocí: solo funciona con anime" : null;
    }

    /** Lo quita del historial. La tarjeta es la serie: se van todos sus capítulos. Lo marcado como visto no cambia. */
    public static void quitar(Context c, String id) {
        String u = enlace(c, id);
        if (u == null) return;
        List<JSONObject> queda = new ArrayList<>();
        List<String> fuera = new ArrayList<>();
        String serie = FuenteWeb.serieDe(u);
        for (JSONObject x : leer(prefs(c), "recents")) {
            String xu = x.optString("u");
            if (serie.equals(FuenteWeb.serieDe(xu))) { foto(c, xu).delete(); if (RecientesSync.viaja(xu)) fuera.add(xu); } else queda.add(x);
        }
        if (!fuera.isEmpty()) com.mochi.guide.data.AppGraph.Companion.get(c).getBiblioteca().recientesQuitados(fuera);   // que no vuelvan desde otro aparato
        guardar(prefs(c), "recents", queda);
    }

    // ---------------------------------------------------------------- la cola de enlaces del reproductor (solo se lee; es suya)

    /** Tu lista de capítulos: los enlaces que fuiste agregando en el reproductor. Vacía si hay menos de dos. */
    public static List<Video> cola(Context c) {
        List<Video> out = new ArrayList<>();
        List<JSONObject> l = leer(prefs(c), "queue");
        if (l.size() < 2) return out;
        for (int i = 0; i < l.size(); i++) {
            String u = l.get(i).optString("u"), n = nombre(prefs(c), u, l.get(i).optString("t", ""));
            if (n == null) n = FuenteWeb.tituloDe(u);
            out.add(new Video(u, n == null ? "Capítulo " + (i + 1) : n, null, 0, l.get(i).optLong("d"), false, false));
        }
        return out;
    }

    public static void verDeLaCola(Context c, Video v) {
        c.startActivity(new Intent(c, PlayerActivity.class).putExtra("cola_id", v.id).putExtra(PlayerActivity.DESDE_INICIO, true));
    }
}
