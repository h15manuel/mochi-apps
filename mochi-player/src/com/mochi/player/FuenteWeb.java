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
        String serie; double numero = -1;
        final List<Double> capitulos = new ArrayList<>();
    }

    /** El sitio respondió, pero ahí no hay un video que sepamos ver: el mensaje se le muestra a la persona. */
    static final class SinVideo extends IOException { SinVideo(String m) { super(m); } }

    static FuenteWeb de(String url) {
        if (url != null) for (FuenteWeb f : TODAS) if (f.reconoce(url)) return f;
        return null;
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
