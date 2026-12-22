package com.mochi.player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 5.0: una página web cuyo video se ve en nuestro reproductor. Para sumar un sitio: una clase como {@link FuenteAv1} y
 * agregarla a TODAS. Lo que se guarda en el historial es la PÁGINA (no el enlace del video, que cambia y depende del
 * audio), así «Seguir viendo», la lista y el siguiente capítulo funcionan igual para todos los sitios.
 */
abstract class FuenteWeb {
    static final FuenteWeb[] TODAS = { new FuenteAv1() };

    /** Lo que se puede ver en una página. */
    static final class Video {
        String pagina, titulo;
        /** Enlaces del mismo capítulo por audio, en orden de preferencia: clave (SUB, DUB…) → enlace. */
        final Map<String, String> audios = new LinkedHashMap<>();
        final Map<String, String> headers = new LinkedHashMap<>();
        /** Otros capítulos, si el sitio los publica: páginas, o null. */
        String anterior, siguiente;
        String id, serie, imagen; double numero = -1;   // id: el de la serie en el sitio
        final List<Double> capitulos = new ArrayList<>();
    }

    /** Una serie del sitio, o un capítulo recién salido (numero >= 0). */
    static final class Serie {
        String id, idSitio, titulo, imagen, fondo, inicio = "", resumen = "";
        boolean emision;
        /** Otras temporadas: {id, título, año}. */
        final List<String[]> otras = new ArrayList<>();
        double numero = -1;
        boolean tv = true;   // serie de televisión (no película, especial ni corto)
        final List<Double> capitulos = new ArrayList<>();
        double ultimo() { double u = -1; for (double d : capitulos) u = Math.max(u, d); return u; }
    }

    /** El sitio respondió, pero ahí no hay un video que sepamos ver: el mensaje se le muestra a la persona. */
    static final class SinVideo extends IOException { SinVideo(String m) { super(m); } }

    static FuenteWeb de(String url) {
        if (url != null) for (FuenteWeb f : TODAS) if (f.reconoce(url)) return f;
        return null;
    }

    /** Clave de la serie a la que pertenece un enlace: agrupa sus capítulos en una sola tarjeta. Los demás videos, cada uno la suya. */
    static String serieDe(String url) { return de(url) == null ? url : url.substring(0, url.lastIndexOf('/') + 1); }
    /** De una lista de recientes (lo último primero) deja solo lo último de cada serie. */
    static List<org.json.JSONObject> porSerie(List<org.json.JSONObject> l) {
        List<org.json.JSONObject> out = new ArrayList<>();
        java.util.Set<String> v = new java.util.HashSet<>();
        for (org.json.JSONObject o : l) if (v.add(serieDe(o.optString("u")))) out.add(o);
        return out;
    }

    abstract String nombre();
    abstract boolean reconoce(String url);
    /** Lee la página. Usa la red: fuera del hilo principal. */
    abstract Video leer(String url) throws IOException;
    /** Cómo se llama cada audio en el menú. */
    abstract String nombreAudio(String clave);
    /** Página de otro capítulo de la misma serie. */
    abstract String capitulo(Video v, double numero);
    static String numero(double n) { return n == Math.rint(n) ? String.valueOf((long) n) : String.valueOf(n); }
    /** Sitio que conviene tener listo en el navegador antes de partir; null si no hace falta. */
    String sitioDelVideo() { return null; }
}
