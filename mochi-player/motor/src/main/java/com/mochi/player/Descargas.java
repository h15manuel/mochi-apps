package com.mochi.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.AtomicFile;
import android.util.Log;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Dueño de los capítulos descargados para ver sin internet: la lista, dónde quedan y los ajustes. Van en su propia carpeta, aparte de la
 * caché de {@link Media}: ni salir del video, ni «Liberar espacio», ni Android los borran; solo la persona (o desinstalar la app).
 * Cada capítulo es una carpeta con sus trozos y una lista HLS local, así que no depende de enlaces que vencen. Baja {@link Bajada}.
 */
public final class Descargas {
    private Descargas() { }

    public enum Estado { COLA, BAJANDO, PAUSADA, FALLO, LISTA }

    /** Un capítulo. Copia: cambiarla no cambia nada. */
    public static final class Item {
        public long mal; public int numero; public String serie = "", imagen = "", calidad = "", motivo = "";
        /** "" = memoria del celular; si no, qué tarjeta. */
        public String volumen = "";
        public Estado estado = Estado.COLA;
        public long bytes; public int hechos, total;
        /** La calidad máxima que se pidió: cambiar el ajuste después no bota lo que ya bajó. */
        int alto = 1080;
        /** Cuándo se terminó de ver ESTE archivo aquí (0 = no): hora, reloj de encendido y número de encendido. Marcarlo a mano o verlo en la tele no cuenta. */
        public long vistoEn; long vistoQuieto; int vistoVez;
        /** La persona pidió que no se borre sola. */
        public boolean conservar;
        /** Cortes seguidos de este capítulo, no de la cola. */
        int intentos;
        String pagina = "", audio = "", plan = "";
        JSONObject datos;   // lo que dijo la página del capítulo: nombre, siguiente…
        public String titulo() { return serie + " · " + numero; }
        public int porciento() { return total <= 0 ? 0 : (int) (hechos * 100L / total); }
        String clave() { return mal + "_" + numero; }

        JSONObject json() throws JSONException {
            return new JSONObject().put("m", mal).put("n", numero).put("s", serie).put("i", imagen).put("q", calidad).put("x", motivo).put("v", volumen).put("e", estado.name())
                .put("b", bytes).put("h", hechos).put("t", total).put("u", pagina).put("a", audio).put("p", plan).put("z", alto).put("w", vistoEn).put("wq", vistoQuieto).put("wv", vistoVez).put("k", conservar).putOpt("d", datos);
        }
        static Item de(JSONObject j) {
            Item i = new Item();
            i.mal = j.optLong("m"); i.numero = j.optInt("n"); i.serie = j.optString("s"); i.imagen = j.optString("i"); i.calidad = j.optString("q"); i.motivo = j.optString("x");
            i.volumen = j.optString("v"); i.bytes = Math.max(0, j.optLong("b")); i.hechos = Math.max(0, j.optInt("h")); i.total = Math.max(0, j.optInt("t"));
            i.pagina = j.optString("u"); i.audio = j.optString("a"); i.plan = j.optString("p"); i.datos = j.optJSONObject("d"); i.alto = Math.max(1, j.optInt("z", 1080));
            i.vistoEn = Math.max(0, j.optLong("w")); i.vistoQuieto = j.optLong("wq"); i.vistoVez = j.optInt("wv", -1); i.conservar = j.optBoolean("k");
            try { i.estado = Estado.valueOf(j.optString("e")); } catch (IllegalArgumentException e) { i.estado = Estado.PAUSADA; }
            if (i.estado == Estado.BAJANDO) i.estado = Estado.COLA;   // la app se cerró a medias: sigue donde iba
            return i;
        }
        Item copia() { try { return de2(json()); } catch (JSONException e) { throw new IllegalStateException(e); } }
        private Item de2(JSONObject j) { Item i = de(j); i.estado = estado; i.intentos = intentos; return i; }
    }

    // ---------------------------------------------------------------- la lista

    private static LinkedHashMap<String, Item> lista;
    private static volatile Runnable aviso;

    /** Avisa (en cualquier hilo) cuando algo cambió. */
    public static void alCambiar(Runnable r) { aviso = r; }
    private static void avisar() { Runnable r = aviso; if (r != null) r.run(); }

    private static AtomicFile archivo(Context c) { return new AtomicFile(new File(c.getFilesDir(), "descargas.json")); }

    private static synchronized Map<String, Item> todas(Context c) {
        if (lista != null) return lista;
        lista = new LinkedHashMap<>();
        AtomicFile f = archivo(c);
        if (f.getBaseFile().exists()) try {
            JSONArray a = new JSONArray(new String(f.readFully(), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) { JSONObject j = a.optJSONObject(i); if (j != null && j.optLong("m") > 0) { Item x = Item.de(j); lista.put(x.clave(), x); } }
        } catch (IOException | JSONException e) {
            Log.w(PlayerActivity.TAG, "descargas: no pude leer la lista: " + e.getClass().getSimpleName());
            f.getBaseFile().renameTo(new File(c.getFilesDir(), "descargas-ilegible.json"));   // no se pisa
            rearmar(c);
        }
        return lista;
    }
    /** La lista se dañó: cada carpeta guarda su propia ficha, así los capítulos no quedan ocupando espacio sin que se vean. */
    private static void rearmar(Context c) {
        String sd = sd(c);
        for (File r : new File[] { raiz(c, ""), sd == null ? null : raiz(c, sd) }) {
            File[] l = r == null ? null : r.listFiles();
            if (l != null) for (File d : l) try {
                Item x = Item.de(new JSONObject(new String(java.nio.file.Files.readAllBytes(new File(d, FICHA).toPath()), StandardCharsets.UTF_8)));
                if (x.mal <= 0 || !x.clave().equals(d.getName())) continue;
                x.estado = new File(d, INDICE).isFile() ? Estado.LISTA : Estado.PAUSADA; if (x.estado == Estado.LISTA) x.hechos = x.total;
                lista.put(x.clave(), x);
            } catch (IOException | JSONException e) { Log.w(PlayerActivity.TAG, "descargas: una carpeta sin ficha"); }
        }
    }
    static final String FICHA = "ficha.json";
    /** Un capítulo que no pudo ahora: los demás pasan antes. */
    static void alFinal(Context c, String clave) { synchronized (Descargas.class) { Item i = todas(c).remove(clave); if (i != null) { i.estado = Estado.COLA; i.intentos++; todas(c).put(clave, i); guardar(c); } } avisar(); }

    private static synchronized void guardar(Context c) {
        AtomicFile f = archivo(c); FileOutputStream o = null;
        try {
            JSONArray a = new JSONArray();
            for (Item i : todas(c).values()) a.put(i.json());
            o = f.startWrite(); o.write(a.toString().getBytes(StandardCharsets.UTF_8)); f.finishWrite(o);
        } catch (IOException | JSONException e) { if (o != null) f.failWrite(o); Log.w(PlayerActivity.TAG, "descargas: no pude guardar la lista"); }
    }

    public static synchronized List<Item> lista(Context c) { List<Item> l = new ArrayList<>(); for (Item i : todas(c).values()) l.add(i.copia()); return l; }
    public static synchronized Item de(Context c, long mal, int numero) { Item i = todas(c).get(mal + "_" + numero); return i == null ? null : i.copia(); }

    interface Cambio { void a(Item i); }
    /** Cambia uno si sigue en la lista. false = la persona lo sacó. */
    static boolean cambiar(Context c, String clave, boolean guarda, Cambio x) {
        synchronized (Descargas.class) { Item i = todas(c).get(clave); if (i == null) return false; x.a(i); if (guarda) guardar(c); }
        avisar(); return true;
    }

    // ---------------------------------------------------------------- lo que pide la persona

    /** Agrega capítulos a la cola: [mal, número] de cada uno. Los que ya están no se repiten. Devuelve cuántos entraron. */
    public static int pedir(Context c, String serie, String imagen, List<long[]> capitulos) {
        int n = 0;
        synchronized (Descargas.class) {
            String v = enSd(c) ? sd(c) : "";
            for (long[] k : capitulos) {
                if (k[0] <= 0 || k[1] < 1) continue;
                Item i = new Item(); i.mal = k[0]; i.numero = (int) k[1]; i.serie = serie == null ? "" : serie; i.imagen = imagen == null ? "" : imagen; i.volumen = v == null ? "" : v; i.alto = calidad(c);
                if (todas(c).putIfAbsent(i.clave(), i) == null) n++;
            }
            if (n > 0) guardar(c);
        }
        avisar(); if (n > 0) Bajada.partir(c);
        return n;
    }

    public static void pausar(Context c, long mal, int numero) { cambiar(c, mal + "_" + numero, true, i -> { if (i.estado != Estado.LISTA) { i.estado = Estado.PAUSADA; i.motivo = ""; } }); }
    public static void seguir(Context c, long mal, int numero) { cambiar(c, mal + "_" + numero, true, i -> { if (i.estado != Estado.LISTA) { i.estado = Estado.COLA; i.motivo = ""; i.intentos = 0; } }); Bajada.partir(c); }
    public static void pausarTodo(Context c, boolean si) {
        synchronized (Descargas.class) {
            for (Item i : todas(c).values()) {
                if (si && (i.estado == Estado.COLA || i.estado == Estado.BAJANDO)) { i.estado = Estado.PAUSADA; i.motivo = ""; }
                else if (!si && (i.estado == Estado.PAUSADA || i.estado == Estado.FALLO)) { i.estado = Estado.COLA; i.motivo = ""; i.intentos = 0; }
            }
            guardar(c);
        }
        avisar(); if (!si) Bajada.partir(c);
    }
    /** Lo que tiene puesto el reproductor ahora: ese capítulo no se borra. */
    static volatile String sonando;
    private static boolean suena(File d) { String s = sonando; return s != null && s.startsWith(android.net.Uri.fromFile(d).toString() + "/"); }

    /** La saca y borra sus archivos. null = listo; si no, por qué no se pudo, y queda en la lista. Fuera del hilo principal. */
    public static String borrar(Context c, long mal, int numero) {
        Item i = de(c, mal, numero);
        if (i == null) return null;
        File d = carpeta(c, i);
        if (d == null) return "Pon la SD para poder borrarlo";
        if (suena(d)) return "Lo estás viendo: ciérralo primero";
        synchronized (Descargas.class) { todas(c).remove(i.clave()); guardar(c); }
        vaciar(d); d.delete(); avisar(); return null;
    }
    static void vaciar(File d) { File[] l = d.listFiles(); if (l != null) for (File f : l) f.delete(); }

    // ---------------------------------------------------------------- borrar solos los ya vistos (apagado de fábrica)

    static final long UN_DIA = 24 * 3600_000L;
    public static boolean borraSolas(Context c) { return p(c).getBoolean("solas", false); }
    /** Al encenderlo, el día empieza a contar de nuevo: nada se borra en ese momento. */
    public static void ponerBorraSolas(Context c, boolean si) {
        p(c).edit().putBoolean("solas", si).apply();
        if (si) synchronized (Descargas.class) { for (Item i : todas(c).values()) if (i.vistoEn > 0) marcar(c, i); guardar(c); }
        avisar(); Limpieza.programar(c);
    }
    public static void conservar(Context c, long mal, int numero, boolean si) { cambiar(c, mal + "_" + numero, true, i -> i.conservar = si); }
    private static void marcar(Context c, Item i) { i.vistoEn = System.currentTimeMillis(); i.vistoQuieto = android.os.SystemClock.elapsedRealtime(); i.vistoVez = encendido(c); }
    private static int encendido(Context c) { return android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.BOOT_COUNT, 0); }

    /** El reproductor terminó de ver ese enlace. Solo cuenta si era el archivo descargado. */
    static void terminado(Context c, String enlace) {
        Item i = delArchivo(c, enlace);
        if (i != null) { cambiar(c, i.clave(), true, x -> marcar(c, x)); Limpieza.programar(c); }
    }
    /** Se abrió de nuevo uno que ya se había terminado: el día empieza otra vez, para que no se borre a medio volver a verlo. */
    static void abierto(Context c, String enlace) {
        Item i = delArchivo(c, enlace);
        if (i != null && i.vistoEn > 0) cambiar(c, i.clave(), true, x -> { if (x.vistoEn > 0) marcar(c, x); });
    }
    private static Item delArchivo(Context c, String enlace) {
        if (esLocal(enlace)) for (Item i : lista(c)) {
            File d = carpeta(c, i);
            if (i.estado == Estado.LISTA && d != null && enlace.startsWith(android.net.Uri.fromFile(d).toString() + "/")) return i;
        }
        return null;
    }

    /** ¿Ya pasó un día entero? Con el mismo encendido manda ese reloj, así adelantar la hora no borra nada antes de tiempo; con la hora hacia atrás se espera. */
    static boolean toca(Item i, long ahora, long quieto, int vez) {
        if (i.estado != Estado.LISTA || i.conservar || i.vistoEn <= 0) return false;
        return i.vistoVez == vez && quieto >= i.vistoQuieto ? quieto - i.vistoQuieto >= UN_DIA : ahora - i.vistoEn >= UN_DIA;
    }

    /** Borra los que ya tocan. Tienen que seguir vistos en tu biblioteca: si los desmarcaste, se quedan. Fuera del hilo principal. */
    static void limpiarVistas(Context c) {
        if (!borraSolas(c)) return;
        List<Item> l = new ArrayList<>(); List<com.mochi.guide.domain.Visto.EnSitio> s = new ArrayList<>();
        for (Item i : lista(c)) if (toca(i, System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime(), encendido(c))) { l.add(i); s.add(new com.mochi.guide.domain.Visto.EnSitio((int) i.mal, i.numero)); }
        if (l.isEmpty()) return;
        java.util.Set<com.mochi.guide.domain.Visto.EnSitio> v = com.mochi.guide.data.Capitulos.vistosAhora(c, s);
        for (int k = 0; k < l.size(); k++) if (v.contains(s.get(k)) && borraSolas(c)) borrar(c, l.get(k).mal, l.get(k).numero);   // el que suena o está en una SD afuera, se queda
    }

    /** Revisa cada seis horas mientras esté encendido. */
    public static final class Limpieza extends androidx.work.Worker {
        public Limpieza(@androidx.annotation.NonNull Context c, @androidx.annotation.NonNull androidx.work.WorkerParameters p) { super(c, p); }
        @androidx.annotation.NonNull @Override public Result doWork() { limpiarVistas(getApplicationContext()); return Result.success(); }
        static void programar(Context c) {
            androidx.work.WorkManager w = androidx.work.WorkManager.getInstance(c);
            if (borraSolas(c)) w.enqueueUniquePeriodicWork("descargas-vistas", androidx.work.ExistingPeriodicWorkPolicy.KEEP, new androidx.work.PeriodicWorkRequest.Builder(Limpieza.class, 6, java.util.concurrent.TimeUnit.HOURS).setInitialDelay(6, java.util.concurrent.TimeUnit.HOURS).build());
            else w.cancelUniqueWork("descargas-vistas");
        }
    }

    // ---------------------------------------------------------------- dónde quedan

    /** La tarjeta SD puesta ahora (su nombre interno), o null. */
    public static String sd(Context c) { for (File f : c.getExternalFilesDirs(null)) { String u = nombre(c, f); if (u != null) return u; } return null; }
    private static String nombre(Context c, File f) {
        if (f == null) return null;
        StorageVolume v = c.getSystemService(StorageManager.class).getStorageVolume(f);
        return v == null || v.isPrimary() || !v.isRemovable() || !"mounted".equals(v.getState()) ? null : v.getUuid();
    }
    /** La carpeta de las descargas en ese lugar; null si la tarjeta no está. */
    private static File raiz(Context c, String volumen) {
        if (volumen.isEmpty()) return new File(c.getFilesDir(), "descargas");
        for (File f : c.getExternalFilesDirs(null)) if (volumen.equals(nombre(c, f))) return new File(f, ".descargas");   // con punto y .nomedia: la galería no la mira
        return null;
    }
    static File carpeta(Context c, Item i) { File r = raiz(c, i.volumen); return r == null ? null : new File(r, i.clave()); }
    static File preparar(Context c, Item i) throws IOException {
        File d = carpeta(c, i);
        if (d == null) throw new SinTarjeta();
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("no se pudo crear la carpeta");
        File n = new File(d.getParentFile(), ".nomedia");
        if (!n.exists()) n.createNewFile();
        return d;
    }
    static final class SinTarjeta extends IOException { SinTarjeta() { super("SD no conectada"); } }
    public static boolean conectada(Context c, Item i) { return i.volumen.isEmpty() || raiz(c, i.volumen) != null; }

    // ---------------------------------------------------------------- ajustes

    public static final int[] CALIDADES = { 1080, 720, 480 }, TOPES_GB = { 5, 10, 20, 50, 100 };
    private static SharedPreferences p(Context c) { return c.getSharedPreferences("descargas", 0); }
    public static int calidad(Context c) { return p(c).getInt("calidad", 1080); }
    public static int topeGb(Context c) { return p(c).getInt("tope", 10); }
    public static boolean conDatos(Context c) { return p(c).getBoolean("datos", false); }
    public static boolean enSd(Context c) { return p(c).getBoolean("sd", false) && sd(c) != null; }
    /** Un solo lugar escribe. Lo que ya está descargado no se mueve ni se baja de nuevo. */
    public static void ajustar(Context c, int calidad, int topeGb, boolean conDatos, boolean enSd) {
        boolean otraRed = conDatos != conDatos(c);
        p(c).edit().putInt("calidad", calidad).putInt("tope", topeGb).putBoolean("datos", conDatos).putBoolean("sd", enSd).apply();
        avisar(); if (otraRed) Bajada.reprogramar(c);
    }

    public static synchronized long usados(Context c) { long n = 0; for (Item i : todas(c).values()) n += i.bytes; return n; }
    static final long LIBRE = 2L * 1024 * Media.MB;
    /** Por qué no se puede seguir bajando ahora, o null. */
    static String tope(long usados, int topeGb, long libre) {
        if (usados >= topeGb * 1024L * Media.MB) return "Llegaste al tope de " + topeGb + " GB";
        return libre < LIBRE ? "Queda poco espacio: dejo 2 GB libres" : null;
    }
    /** Cuánto pesaría más o menos: lo que han pesado los tuyos o, si no hay, lo habitual en un capítulo de 24 minutos. */
    public static long estimado(Context c, int cuantos) {
        long b = 0; int n = 0; String q = calidad(c) + "p";
        for (Item i : lista(c)) if (i.estado == Estado.LISTA && i.calidad.equals(q)) { b += i.bytes; n++; }
        long uno = n > 0 ? b / n : (calidad(c) >= 1080 ? 330 : calidad(c) >= 720 ? 190 : 100) * Media.MB;
        return uno * cuantos;
    }

    // ---------------------------------------------------------------- para el reproductor

    /** El capítulo de esa página, si está entero y a mano: se ve desde el aparato. */
    static FuenteWeb.Video video(Context c, String pagina) {
        Item x = null;
        synchronized (Descargas.class) { for (Item i : todas(c).values()) if (i.estado == Estado.LISTA && !i.pagina.isEmpty() && i.pagina.equals(pagina)) x = i.copia(); }
        if (x == null) return null;
        File d = carpeta(c, x), f = d == null ? null : new File(d, INDICE);
        if (f == null || !f.isFile()) return null;
        FuenteWeb.Video v = new FuenteWeb.Video();
        JSONObject j = x.datos == null ? new JSONObject() : x.datos;
        v.pagina = pagina; v.numero = j.optDouble("n", x.numero); v.mal = x.mal; v.mime = "application/x-mpegURL"; v.titulo = j.optString("t", x.titulo());
        v.id = texto(j, "id"); v.serie = texto(j, "s"); v.imagen = texto(j, "i"); v.captura = texto(j, "c"); v.anterior = texto(j, "a"); v.siguiente = texto(j, "g");
        JSONArray k = j.optJSONArray("k");
        if (k != null) for (int i = 0; i < k.length(); i++) v.capitulos.add(k.optDouble(i));
        v.audios.put(x.audio.isEmpty() ? "SUB" : x.audio, android.net.Uri.fromFile(f).toString());
        return v;
    }
    private static String texto(JSONObject j, String k) { String s = j.optString(k); return s.isEmpty() ? null : s; }
    static JSONObject datos(FuenteWeb.Video v) throws JSONException {
        JSONArray k = new JSONArray(); for (double d : v.capitulos) k.put(d);
        return new JSONObject().put("t", v.titulo).putOpt("id", v.id).putOpt("s", v.serie).putOpt("i", v.imagen).putOpt("c", v.captura).putOpt("a", v.anterior).putOpt("g", v.siguiente).put("n", v.numero).put("k", k);
    }
    /** La página de un capítulo ya descargado: se abre sin preguntarle nada a internet. */
    static String pagina(Context c, long mal, int numero) { Item i = de(c, mal, numero); return i == null || i.estado != Estado.LISTA || video(c, i.pagina) == null ? null : i.pagina; }
    static boolean esLocal(String u) { return u != null && u.startsWith("file:") && u.endsWith("/" + INDICE); }

    // ---------------------------------------------------------------- la lista HLS local

    static final String INDICE = "index.m3u8";

    /** [duraciones] en microsegundos; [inicio] y [corte] por trozo: el archivo de arranque que usa (null = ninguno) y si hay un corte antes. */
    static String indice(String prefijo, long[] duraciones, String[] inicio, boolean[] corte) {
        long mayor = 1; for (long d : duraciones) mayor = Math.max(mayor, (d + 999_999) / 1_000_000);
        StringBuilder s = new StringBuilder("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:").append(mayor).append("\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:VOD\n");
        String va = null;
        for (int i = 0; i < duraciones.length; i++) {
            if (corte[i]) s.append("#EXT-X-DISCONTINUITY\n");
            if (inicio[i] != null && !inicio[i].equals(va)) { s.append("#EXT-X-MAP:URI=\"").append(inicio[i]).append("\"\n"); va = inicio[i]; }
            s.append(String.format(Locale.ROOT, "#EXTINF:%.6f,\n", duraciones[i] / 1e6)).append(prefijo).append(i).append(".seg\n");
        }
        return s.append("#EXT-X-ENDLIST\n").toString();
    }
    /** Con el sonido aparte, una lista que une las dos. */
    static String maestra(int bitrate, String codecs) {
        return "#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"Audio\",DEFAULT=YES,AUTOSELECT=YES,URI=\"audio.m3u8\"\n#EXT-X-STREAM-INF:BANDWIDTH=" + Math.max(1, bitrate)
            + (codecs == null || codecs.contains("\"") ? "" : ",CODECS=\"" + codecs + "\"") + ",AUDIO=\"a\"\nvideo.m3u8\n";
    }
    /** Cambia si el sitio cambió el video: entonces se parte de cero, sin mezclar trozos. */
    static String plan(HlsMediaPlaylist v, HlsMediaPlaylist a, String audio, String calidad) {
        long h = 7; for (HlsMediaPlaylist.Segment s : v.segments) h = h * 31 + s.durationUs;
        if (a != null) for (HlsMediaPlaylist.Segment s : a.segments) h = h * 31 + s.durationUs;
        return v.segments.size() + "/" + (a == null ? 0 : a.segments.size()) + "/" + Long.toHexString(h) + "/" + audio + "/" + calidad;
    }
    /** La mejor que no pase de [tope]; si todas pasan, la más chica. */
    static int elegir(int[] altos, int[] bitrates, int tope) {
        int mejor = -1;
        for (int i = 0; i < altos.length; i++) {
            if (mejor < 0) { mejor = i; continue; }
            boolean cabe = altos[i] <= tope, cabia = altos[mejor] <= tope;
            if (cabe != cabia ? cabe : altos[i] != altos[mejor] ? cabe == (altos[i] > altos[mejor]) : bitrates[i] > bitrates[mejor]) mejor = i;
        }
        return mejor;
    }
}
