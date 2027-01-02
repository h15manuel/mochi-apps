package com.mochi.player;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.C;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 5.0: la puerta de Mochi Puente para que tus IA manejen Mochi Player en el celular (regla MCP de las Mochi Apps).
 * Solo Mochi Puente (permiso de firma + paquete), solo si activaste «Permitir que la IA controle esta app», y una lista
 * cerrada de acciones. Nunca salen enlaces, claves ni listas: solo nombres e ids que esta app inventa. Abrir algo son
 * dos pasos: aquí se prepara y se entrega un id, y Mochi Puente abre el reproductor con ese id (puente_id).
 */
public class ProveedorIA extends ContentProvider {
    static final String PERMISO = "com.mochi.player.permission.PUENTE", IA = "ia";
    private static final Set<String> METODOS = new HashSet<>(Arrays.asList("estado", "buscar_anime", "ver_anime", "anime_nuevo", "canales", "recientes", "ver", "control", "cartelera", "avisarme",
        "guia_viendo", "guia_proximos", "guia_marcar",
        "gustos", "descargas", "descargar", "descargas_pausar"));   // Mochi Play: tu biblioteca (solo leer y marcar hacia arriba)
    /** Lo que se preparó para abrir (id → datos). Solo en memoria: vale por un rato. */
    private static final Map<String, JSONObject> PREPARADO = new LinkedHashMap<String, JSONObject>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, JSONObject> e) { return size() > 40; }
    };

    static JSONObject preparado(String id) { synchronized (PREPARADO) { return PREPARADO.get(id); } }
    static boolean permitida(Context c) { return PuenteProvider.prefs(c).getBoolean(IA, false); }

    /** 6.0: el permiso lo escribe solo su dueño (este proveedor); Ajustes › IA llega aquí por Motor.ponerIa. */
    static boolean poner(Context c, boolean si) { return PuenteProvider.prefs(c).edit().putBoolean(IA, si).commit(); }

    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String metodo, String arg, Bundle extras) {
        Bundle out = new Bundle();
        try {
            Context c = getContext();
            // Android no aplica android:permission a call(): se revisa aquí, junto con el paquete
            c.enforceCallingPermission(PERMISO, "Solo apps con la llave mochi");
            if (!"com.mochi.puente".equals(getCallingPackage())) throw new SecurityException("Solo Mochi Puente");
            if (!permitida(c)) throw new SecurityException("En Mochi Play › Ajustes › IA, activa «Permitir que la IA controle esta app»");
            if (!METODOS.contains(metodo)) throw new SecurityException("Acción no permitida");
            String raw = extras == null ? "{}" : extras.getString("args", "{}");
            if (raw.length() > 2000) throw new IllegalArgumentException("Pedido demasiado largo");
            out.putString("json", hacer(c, metodo, new JSONObject(raw)).toString());
        } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
            out.putString("error", e.getMessage() == null ? "No se pudo" : e.getMessage());
        } catch (java.io.IOException e) {
            out.putString("error", "Sin conexión con el sitio de anime");
        } catch (Exception e) {   // mensaje fijo: el de una excepción podría traer un enlace
            android.util.Log.w("ProveedorIA", metodo, e);
            out.putString("error", "Mochi Play no pudo hacerlo");
        }
        return out;
    }

    static JSONObject hacer(Context c, String metodo, JSONObject a) throws Exception {
        switch (metodo) {
            case "estado": return estado();
            case "canales": return new JSONObject().put("canales", PuenteProvider.canales(c, a.optString("buscar")));
            case "recientes": return new JSONObject().put("recientes", PuenteProvider.recientes(c));
            case "ver": {   // un canal o un reciente, por su id
                String id = a.optString("id");
                if (!id.matches("[cr][0-9a-f]{16}")) throw new IllegalArgumentException("Id inválido");
                JSONObject r = PuenteProvider.resolver(c, id);
                if (r == null) throw new IllegalArgumentException("Ya no encuentro ese canal o video");
                return new JSONObject().put("abrir", id).put("titulo", PuenteProvider.tituloSeguro(r.optString("title")));
            }
            case "anime_nuevo": {
                JSONArray l = new JSONArray();
                for (FuenteWeb.Serie s : Novedades.leer(c, false)) if (l.length() < 24) l.put(new JSONObject().put("serie", s.id).put("titulo", s.titulo).put("capitulo", s.numero));
                return new JSONObject().put("capitulos", l);
            }
            case "buscar_anime": {
                JSONArray l = new JSONArray();
                for (FuenteWeb.Serie s : candidatas(nombres(a))) l.put(ficha(s));
                return new JSONObject().put("series", l);
            }
            case "ver_anime": return verAnime(c, a);
            case "control": return control(a);
            case "avisarme": return avisarme(c, a);
            case "cartelera": return cartelera(c);
            case "guia_viendo": return com.mochi.guide.data.GuiaIA.viendo(c);
            case "guia_proximos": return com.mochi.guide.data.GuiaIA.proximos(c, (int) Math.max(1, Math.min(14, a.optLong("dias", 7))));
            case "guia_marcar": {
                List<String> n = nombres(a);
                long ep = a.optLong("capitulo", 0), temp = a.optLong("temporada", 0);
                if (n.isEmpty()) throw new IllegalArgumentException("Falta el nombre del anime");
                if (ep < 1 || ep > 3000) throw new IllegalArgumentException("Falta el capítulo");
                if (temp < 0 || temp > 50) throw new IllegalArgumentException("Temporada no válida");
                return com.mochi.guide.data.GuiaIA.marcar(c, n, temp == 0 ? null : (int) temp, (int) ep);
            }
            case "gustos": return gustos(c, a);
            case "descargas": return descargas(c);
            case "descargar": return descargar(c, a);
            case "descargas_pausar": Descargas.pausarTodo(c, a.optBoolean("pausar", true)); return descargas(c);
            default: throw new SecurityException("Acción no permitida");
        }
    }

    // ---------------------------------------------------------------- sonido, subtítulos y descargas

    /** Volumen estable y aspecto de los subtítulos. Lo que no viene queda como está; sin nada, solo cuenta cómo están. */
    private static JSONObject gustos(Context c, JSONObject a) throws Exception {
        if (a.has("volumen_estable")) {
            if (!GustosVideo.admiteVolumen()) throw new IllegalStateException("Este aparato no permite el volumen estable");
            GustosVideo.ponerVolumen(c, a.getBoolean("volumen_estable"));
        }
        int t = opcion(a, "tamano", GustosVideo.tamano(c), "chicos", "normales", "grandes"), f = opcion(a, "fondo", GustosVideo.fondo(c), "con", "sin"), h = opcion(a, "altura", GustosVideo.altura(c), "abajo", "arriba");
        if (a.length() > 0) {
            GustosVideo.ponerSubtitulos(c, t, f, h);
            enPantalla(p -> { if (p != null) { p.emparejar(); GustosVideo.vestir(p, p.subs); } return new JSONObject(); });
        }
        return new JSONObject().put("volumen_estable", GustosVideo.volumen(c)).put("tamano", GustosVideo.TAMANOS[t].toLowerCase(java.util.Locale.ROOT)).put("fondo", f == 0 ? "con" : "sin").put("altura", h == 0 ? "abajo" : "arriba");
    }
    /** La posición de lo pedido en una lista cerrada. */
    static int opcion(JSONObject a, String k, int ahora, String... valen) {
        if (!a.has(k)) return ahora;
        int i = Arrays.asList(valen).indexOf(a.optString(k));
        if (i < 0) throw new IllegalArgumentException(k + ": " + String.join(", ", valen));
        return i;
    }

    private static JSONObject descargas(Context c) throws Exception {
        JSONArray l = new JSONArray();
        for (Descargas.Item i : Descargas.lista(c)) if (l.length() < 60)
            l.put(new JSONObject().put("titulo", PuenteProvider.tituloSeguro(i.titulo())).put("estado", i.estado.name().toLowerCase(java.util.Locale.ROOT)).put("porciento", i.estado == Descargas.Estado.LISTA ? 100 : i.porciento()).put("motivo", i.motivo));
        return new JSONObject().put("descargas", l).put("usados_mb", Descargas.usados(c) / Media.MB).put("tope_gb", Descargas.topeGb(c));
    }

    /** Un capítulo por pedido. Una temporada entera se pide en la app, donde se ve cuánto pesa. Borrar, también solo ahí. */
    private static JSONObject descargar(Context c, JSONObject a) throws Exception {
        if (c.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) throw new IllegalStateException("Las descargas son solo en el celular");
        double cap = a.optDouble("capitulo", -1);
        if (cap < 1 || cap != Math.rint(cap)) throw new IllegalArgumentException("Falta el capítulo");
        List<FuenteWeb.Serie> con = new ArrayList<>();
        if (!a.optString("serie").isEmpty()) { FuenteWeb.Serie s = FuenteWeb.serie(a.optString("serie")); if (s != null && s.capitulos.contains(cap)) con.add(s); }
        else for (FuenteWeb.Serie s : candidatas(nombres(a))) if (s.capitulos.contains(cap)) con.add(s);
        if (con.isEmpty()) throw new IllegalArgumentException("No encontré ese capítulo");
        if (con.size() > 1) return elegir(con);
        FuenteWeb.Serie s = con.get(0);
        if (s.mal <= 0) throw new IllegalStateException("No pude ubicar esa serie con certeza");
        int n = Descargas.pedir(c, s.titulo, null, java.util.Collections.singletonList(new long[] { s.mal, (long) cap }));
        return new JSONObject().put("titulo", s.titulo + " · " + FuenteWeb.numero(cap)).put("ya_estaba", n == 0);
    }

    // ---------------------------------------------------------------- anime

    private static List<String> nombres(JSONObject a) {
        List<String> l = new ArrayList<>();
        JSONArray n = a.optJSONArray("nombres");
        for (int i = 0; n != null && i < n.length() && l.size() < 5; i++) {
            String s = n.optString(i).replaceAll("\\p{Cntrl}", " ").trim();
            if (s.length() > 1 && s.length() <= 80) l.add(s);
        }
        if (l.isEmpty()) throw new IllegalArgumentException("Falta el nombre del anime");
        return l;
    }

    /** Todas las temporadas que aparecen con el primer nombre que da resultados, con sus capítulos. */
    private static List<FuenteWeb.Serie> candidatas(List<String> nombres) throws java.io.IOException {
        List<FuenteWeb.Serie> out = new ArrayList<>();
        for (String n : nombres) {
            for (FuenteWeb.Serie s : FuenteWeb.buscar(n)) {
                if (out.size() >= 10) break;
                if (!calza(s.titulo, n)) continue;
                FuenteWeb.Serie f = FuenteWeb.serie(s.id);
                if (f != null) out.add(f);
            }
            if (!out.isEmpty()) break;
        }
        if (out.isEmpty()) for (FuenteWeb.Serie s : FuenteWeb.buscarBien(nombres.get(0))) {   // nombre en español o apodo conocido
            if (out.size() >= 10) break;
            FuenteWeb.Serie f = FuenteWeb.serie(s.id);
            if (f != null) out.add(f);
        }
        return out;
    }
    /** Cada palabra del nombre pedido está en el título (la búsqueda del sitio a veces trae cosas parecidas). */
    static boolean calza(String titulo, String pedido) {
        String t = " " + plano(titulo) + " ";
        for (String p : plano(pedido).split(" ")) if (!t.contains(" " + p + " ")) return false;   // palabras completas: «Mao» no es «Maou»
        return true;
    }
    /** El nombre sin lo que solo marca la temporada: «Kusuriya no Hitorigoto 3rd Season» → «kusuriya no hitorigoto». */
    static String base(String s) {
        StringBuilder b = new StringBuilder();
        for (String p : plano(s).split(" ")) if (b.length() == 0 || !p.matches("\\d+(st|nd|rd|th)?|season|temporada|part|parte|cour|final|the|ii|iii|iv|v|vi")) b.append(p).append(' ');
        return b.toString().trim();
    }
    /** La serie que corresponde a «el último capítulo de…»: la temporada más nueva. null si hay otra más nueva con otro nombre (que se elija). */
    static FuenteWeb.Serie ultimaTemporada(List<FuenteWeb.Serie> l, List<String> nombres) {
        List<FuenteWeb.Serie> con = new ArrayList<>();
        for (FuenteWeb.Serie x : l) if (!x.capitulos.isEmpty() && x.tv) con.add(x);
        if (con.isEmpty()) for (FuenteWeb.Serie x : l) if (!x.capitulos.isEmpty()) con.add(x);
        if (con.size() == 1) return con.get(0);
        FuenteWeb.Serie mia = null, nueva = null;
        for (FuenteWeb.Serie x : con) {
            boolean es = false;
            for (String n : nombres) es |= base(x.titulo).equals(base(n));
            if (es && (mia == null || x.inicio.compareTo(mia.inicio) > 0)) mia = x;
            if (nueva == null || x.inicio.compareTo(nueva.inicio) > 0) nueva = x;
        }
        return mia == nueva ? mia : null;
    }
    private static JSONObject elegir(List<FuenteWeb.Serie> l) throws Exception {
        JSONArray o = new JSONArray(); for (FuenteWeb.Serie x : l) o.put(ficha(x));
        return new JSONObject().put("elegir", o);
    }

    private static String plano(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim(); }

    private static JSONObject ficha(FuenteWeb.Serie s) throws Exception {
        return new JSONObject().put("serie", s.id).put("sitio", FuenteWeb.nombreSitio(s.id)).put("titulo", s.titulo).put("estreno", s.inicio).put("capitulos", s.capitulos.size()).put("ultimo", s.ultimo());
    }

    private static JSONObject verAnime(Context c, JSONObject a) throws Exception {
        if (a.optBoolean("en_que_voy", false) || a.optLong("temporada", 0) != 0) return verDeBiblioteca(c, a);
        String slug = a.optString("serie");
        double cap = a.has("capitulo") ? a.optDouble("capitulo", -1) : -1;
        FuenteWeb.Serie s = null;
        if (!slug.isEmpty()) {
            s = FuenteWeb.serie(slug);
            if (s == null) throw new IllegalArgumentException("Esa serie no está");
        } else {
            List<String> n = nombres(a);
            List<FuenteWeb.Serie> l = candidatas(n);
            if (l.isEmpty()) throw new IllegalArgumentException("No lo encontré. Prueba con el nombre japonés en letras latinas");
            if (cap < 0) {   // «el último capítulo»: la temporada más nueva que ya tenga alguno
                s = ultimaTemporada(l, n);
                if (s == null && l.size() > 1) return elegir(l);
            } else {
                List<FuenteWeb.Serie> con = new ArrayList<>();
                for (FuenteWeb.Serie x : l) if (x.capitulos.contains(cap)) con.add(x);
                if (con.size() > 1) {   // hay varias temporadas con ese número: que elija la persona, no se adivina
                    return elegir(con);
                }
                if (con.size() == 1) s = con.get(0);
            }
        }
        if (s == null || s.capitulos.isEmpty()) throw new IllegalArgumentException("Todavía no hay capítulos");
        if (cap < 0) cap = s.ultimo();
        if (!s.capitulos.contains(cap)) throw new IllegalArgumentException("«" + s.titulo + "» no tiene el capítulo " + FuenteWeb.numero(cap) + " (va en el " + FuenteWeb.numero(s.ultimo()) + ")");
        String audio = a.optString("audio");
        boolean faltaDoblado = false;
        if (audio.equals("doblado")) faltaDoblado = !FuenteWeb.deClave(s.id).leer(FuenteWeb.enlace(s.id, cap)).audios.containsKey("DUB");   // se avisa antes de abrir
        if (!faltaDoblado && (audio.equals("doblado") || audio.equals("subtitulado"))) Preferencias.ponerAudio(c, FuenteWeb.deClave(s.id).prefAudio(), audio.equals("doblado") ? Preferencias.DUB : Preferencias.SUB);
        String u = FuenteWeb.enlace(s.id, cap), t = s.titulo + " · " + FuenteWeb.numero(cap), id = PuenteProvider.id("a", u);
        synchronized (PREPARADO) { PREPARADO.put(id, new JSONObject().put("url", u).put("title", t).put("arte", s.fondo != null ? s.fondo : s.imagen == null ? "" : s.imagen)); }
        return new JSONObject().put("abrir", id).put("titulo", t).put("sin_doblaje", faltaDoblado);
    }

    /**
     * «El que me toca de X» o «el 10 de la temporada 2 de X»: se ubica con tu biblioteca de Mochi Play (temporada y
     * número de MyAnimeList) y se busca en AnimeAV1 por ese número, igual que «Reproducir» de la ficha. Nunca por parecido.
     */
    private static JSONObject verDeBiblioteca(Context c, JSONObject a) throws Exception {
        List<String> n = nombres(a);
        if (n.isEmpty()) throw new IllegalArgumentException("Falta el nombre del anime");
        long temp = a.optLong("temporada", 0);
        if (temp < 0 || temp > 50) throw new IllegalArgumentException("Temporada no válida");
        Integer ep = null;
        if (!a.optBoolean("en_que_voy", false) && a.has("capitulo")) {
            double d = a.optDouble("capitulo", -1);
            if (d < 1 || d > 3000 || d != Math.floor(d)) throw new IllegalArgumentException("Capítulo no válido");
            ep = (int) d;
        }
        JSONObject donde = com.mochi.guide.data.GuiaIA.dondeVer(c, n, temp == 0 ? null : (int) temp, ep);
        String u;
        try {
            u = AnimeAv1.enlacePorMal(donde.getLong("mal"), donde.getInt("numero"), () -> { });
        } catch (Catalog.CatalogException e) {
            throw new IllegalArgumentException(e.getMessage() == null ? "No está en AnimeAV1" : e.getMessage());
        }
        // El audio, igual que en verAnime: si pide doblado y el capítulo no lo trae, se avisa y no se cambia la preferencia
        String audio = a.optString("audio");
        FuenteWeb fw = FuenteWeb.de(u);
        boolean faltaDoblado = audio.equals("doblado") && (fw == null || !fw.leer(u).audios.containsKey("DUB"));
        if (!faltaDoblado && (audio.equals("doblado") || audio.equals("subtitulado")))
            Preferencias.ponerAudio(c, fw == null ? "av1_audio" : fw.prefAudio(), audio.equals("doblado") ? Preferencias.DUB : Preferencias.SUB);
        String t = donde.getString("titulo") + " · " + donde.getInt("capitulo"), id = PuenteProvider.id("a", u);
        synchronized (PREPARADO) { PREPARADO.put(id, new JSONObject().put("url", u).put("title", t).put("arte", "")); }
        return new JSONObject().put("abrir", id).put("titulo", t).put("sin_doblaje", faltaDoblado);
    }

    /** Activa o quita el aviso de capítulos nuevos de una serie. */
    private static JSONObject avisarme(Context c, JSONObject a) throws Exception {
        boolean on = a.optBoolean("activar", true);
        if (!on) {   // quitar no usa la red: funciona aunque el sitio ya no tenga la serie
            StringBuilder t = new StringBuilder();
            // Lo que está en «Viendo» se silencia: sigue en tu biblioteca, con su avance.
            com.mochi.guide.data.Avisador av = com.mochi.guide.data.AppGraph.Companion.get(c).getAvisador();
            if (a.optString("serie").isEmpty()) for (com.mochi.guide.data.Avisador.Seguida x : av.listaYa()) {
                boolean es = false;
                for (String n : nombres(a)) es |= calza(x.getSerie(), n) || calza(x.getTemporada(), n);
                if (!es || x.getSilenciada()) continue;
                av.silenciarYa(x.getId(), true); t.append(t.length() > 0 ? ", " : "").append(x.getTitulo());
            }
            if (!a.optString("serie").isEmpty()) {
                String clave = a.optString("serie");
                long mal = com.mochi.guide.data.AppGraph.Companion.get(c).getBiblioteca().malDeSitio(clave);
                if (mal <= 0) try { FuenteWeb.Serie x = FuenteWeb.serie(clave); if (x != null) mal = x.mal; } catch (Exception ignored) { }   // sin red, quedan los avisos de antes
                com.mochi.guide.data.Avisador.Seguida x = av.deMalYa((int) mal);
                if (x != null && !x.getSilenciada()) { av.silenciarYa(x.getId(), true); t.append(x.getTitulo()); }
            }
            List<Motor.AvisoAv1> con = new ArrayList<>();
            for (Motor.AvisoAv1 x : Avisos.lista(c)) {
                boolean es = x.clave.equals(a.optString("serie"));
                if (a.optString("serie").isEmpty()) for (String n : nombres(a)) es |= calza(x.titulo, n);
                if (es) con.add(x);
            }
            if (con.isEmpty() && t.length() == 0) throw new IllegalArgumentException("No tenías un aviso con ese nombre");
            for (Motor.AvisoAv1 x : con) { Avisos.seguir(c, x.clave, x.titulo, 0, false); t.append(t.length() > 0 ? ", " : "").append(x.titulo); }
            return new JSONObject().put("titulo", t.toString()).put("activo", false);
        }
        FuenteWeb.Serie s = null;
        if (!a.optString("serie").isEmpty()) s = FuenteWeb.serie(a.optString("serie"));
        else {   // sirven las que están saliendo o por estrenar, no la última que ya terminó
            List<FuenteWeb.Serie> todas = candidatas(nombres(a)), viva = new ArrayList<>();
            for (FuenteWeb.Serie x : todas) if (x.emision || x.capitulos.isEmpty()) viva.add(x);
            if (viva.size() > 1) return elegir(viva);
            s = !viva.isEmpty() ? viva.get(0) : todas.isEmpty() ? null : todas.get(0);
        }
        if (s == null) throw new IllegalArgumentException("No lo encontré. Prueba con el nombre japonés en letras latinas");
        if (!s.emision && !s.capitulos.isEmpty()) throw new IllegalArgumentException("«" + s.titulo + "» ya terminó y no veo una temporada nueva anunciada");
        if (android.os.Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            throw new IllegalStateException("Falta el permiso de notificaciones: en Mochi Play abre la ficha de un anime en emisión y toca «Avisarme» una vez");
        // Queda en «Viendo», que es de lo que se avisa. Sin su número no se puede ubicar: queda el aviso de antes.
        if (s.mal > 0) {
            try { com.mochi.guide.data.AppGraph.Companion.get(c).getAvisador().avisarmeYa((int) s.mal); }
            catch (Exception e) {   // solo las frases de la app, que dicen por qué; de la red no se cuenta nada
                throw new IllegalStateException(e instanceof com.mochi.guide.net.SourceException ? e.getMessage() : "No pude ponerla en «Viendo». Revisa la conexión y prueba otra vez");
            }
        }
        else Avisos.seguir(c, s.id, s.titulo, s.ultimo(), true);
        return new JSONObject().put("titulo", s.titulo).put("activo", true);
    }

    // ---------------------------------------------------------------- lo que se está viendo

    private interface Hacer { JSONObject con(PlayerActivity p) throws Exception; }

    /** El reproductor vive en el hilo principal: se le pregunta ahí, con un tope de espera. */
    private static JSONObject enPantalla(final Hacer x) throws Exception {
        final JSONObject[] r = new JSONObject[1]; final Exception[] err = new Exception[1];
        final CountDownLatch l = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            try { PlayerActivity p = PlayerActivity.viva == null ? null : PlayerActivity.viva.get(); r[0] = x.con(p == null || p.isDestroyed() ? null : p); }
            catch (Exception e) { err[0] = e; }
            l.countDown();
        });
        if (!l.await(4, TimeUnit.SECONDS)) throw new IllegalStateException("Mochi Play no responde");
        if (err[0] != null) throw err[0];
        return r[0];
    }

    private static JSONObject estado() throws Exception { return enPantalla(ProveedorIA::describir); }

    private static JSONObject describir(PlayerActivity p) throws Exception {
        if (p == null || p.player == null || p.url == null || p.privateNow) return new JSONObject().put("viendo", false);
        JSONObject o = new JSONObject().put("viendo", true).put("titulo", PuenteProvider.tituloSeguro(p.title == null ? "" : p.title))
                .put("en_vivo", p.live).put("pausado", !p.player.getPlayWhenReady()).put("cargando", p.player.getPlaybackState() == androidx.media3.common.Player.STATE_BUFFERING)
                .put("en_pantalla", p.visible).put("hay_siguiente", p.hayEnLista(1)).put("hay_anterior", p.hayEnLista(-1));
        if (!p.live && p.player.getDuration() != C.TIME_UNSET) o.put("va_seg", p.player.getCurrentPosition() / 1000).put("dura_seg", p.player.getDuration() / 1000);
        if (p.webVideo != null) {
            o.put("sitio", p.fuente.nombre()).put("audio", "DUB".equals(p.webAudio) ? "doblado" : "subtitulado").put("tiene_doblado", p.webVideo.audios.containsKey("DUB"));
        }
        return o;
    }

    private static JSONObject control(final JSONObject a) throws Exception {
        final String q = a.optString("accion");
        final long seg = Math.max(1, Math.min(3 * 3600, a.optLong("segundos", 10)));
        return enPantalla(p -> {
            if (p == null || p.player == null || p.url == null) throw new IllegalStateException("No hay nada puesto en Mochi Play");
            switch (q) {
                case "pausa": p.player.setPlayWhenReady(false); break;
                case "seguir":
                    if (!p.visible) throw new IllegalStateException("Mochi Play está atrás: pídeme «sigue viendo» para abrirlo");
                    if (p.failed) p.retryNow(); else p.player.setPlayWhenReady(true);
                    break;
                case "siguiente": case "anterior": {
                    int d = q.equals("siguiente") ? 1 : -1;
                    if (!p.visible) throw new IllegalStateException("Mochi Play está atrás: pídeme «sigue viendo» para abrirlo");
                    if (!p.hayEnLista(d)) throw new IllegalStateException(d > 0 ? "No hay otro después de este" : "No hay otro antes de este");
                    p.saltoLista(d);
                    return new JSONObject().put("ok", true).put("titulo", p.privateNow ? "" : PuenteProvider.tituloSeguro(p.title == null ? "" : p.title));
                }
                case "adelantar": case "retroceder": case "ir_a": {
                    if (p.live || !p.player.isCurrentMediaItemSeekable()) throw new IllegalStateException("Esto no se puede adelantar ni retroceder");
                    if (q.equals("ir_a")) p.player.seekTo(Math.max(0, Math.min(a.optLong("segundos", 0) * 1000, Math.max(0, p.player.getDuration() - 1000))));
                    else p.seekBy(seg * (q.equals("adelantar") ? 1000 : -1000));
                    break;
                }
                case "doblado": case "subtitulado": {
                    String k = q.equals("doblado") ? "DUB" : "SUB";
                    if (p.webVideo == null) throw new IllegalStateException("Este video no tiene otro audio que yo pueda cambiar");
                    if (!p.webVideo.audios.containsKey(k)) throw new IllegalStateException("Este capítulo no está " + q);
                    p.cambiarAudioWeb(k, true);
                    break;
                }
                case "saltar": {
                    Saltos.Oferta o = p.oferta(true);
                    if (o == null || o.que == Saltos.SIGUIENTE) throw new IllegalStateException(o == null ? "Ahora no hay opening ni ending que saltar" : "Ya está terminando: pide el siguiente");
                    p.usarOferta(o); break;
                }
                case "velocidad": {
                    double v = a.optDouble("velocidad", 1);
                    if (p.live) throw new IllegalStateException("En vivo no se cambia la velocidad");
                    if (v != 0.5 && v != 0.75 && v != 1 && v != 1.25 && v != 1.5 && v != 2) throw new IllegalArgumentException("Velocidades: 0,5 · 0,75 · 1 · 1,25 · 1,5 · 2");
                    p.ponerVelocidad((float) v); break;
                }
                case "dormir": p.ponerDormir((int) Math.max(0, Math.min(180, a.optLong("minutos", 30)))); break;
                case "dormir_al_terminar": p.ponerDormir(-1); break;
                default: throw new IllegalArgumentException("Acción no permitida");
            }
            return describir(p).put("ok", true);
        });
    }

    // ---------------------------------------------------------------- cartelera

    private static JSONObject cartelera(Context c) throws Exception {
        // la portada de Muvix puede tardar 45 s: se responde con lo guardado y se refresca por detrás
        Muvix.Home h = Muvix.cached();
        final CountDownLatch listo = new CountDownLatch(1);
        new Thread(() -> { try { Muvix.home(c, false); } catch (Exception ignored) { } listo.countDown(); }, "cartelera-ia").start();
        if (h == null) { listo.await(14, TimeUnit.SECONDS); h = Muvix.cached(); }
        if (h == null) throw new IllegalStateException("Estoy leyendo la cartelera de Muvix: pregúntame de nuevo en un minuto");
        JSONArray hoy = new JSONArray(), pronto = new JSONArray();
        long hasta = android.os.SystemClock.elapsedRealtime() + 6000;   // los horarios que alcancen a llegar
        if (h != null) for (MuvixParse.Movie m : MuvixParse.group(h.now)) {
            JSONObject o = new JSONObject().put("titulo", m.title).put("preventa", m.presale);
            if (android.os.SystemClock.elapsedRealtime() < hasta) {
                List<MuvixParse.Detail> ds = new ArrayList<>();
                for (MuvixParse.Film f : m.variants) try { ds.add(Muvix.detail(c, f)); } catch (Exception e) { ds.add(null); }
                boolean hay = false; for (MuvixParse.Detail d : ds) hay |= d != null;
                String s = hay ? MuvixParse.summary(MuvixParse.merge(m, ds), java.util.Calendar.getInstance()) : null;
                if (s != null) o.put("funciones", s);
            }
            hoy.put(o);
        }
        if (h != null) for (MuvixParse.Movie m : MuvixParse.group(h.soon)) pronto.put(new JSONObject().put("titulo", m.title).put("estreno", String.valueOf(m.date)));
        return new JSONObject().put("cine", "Muvix").put("cartelera", hoy).put("proximamente", pronto);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
