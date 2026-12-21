package com.mochi.player;

import static org.junit.Assert.*;

import org.junit.Test;

public class HistorialTest {
    private static Historial.Video video(String u) { return new Historial.Video(u, "Prueba", null, 1, 2, false, false); }

    @Test public void unEnlaceSueltoNoTieneSerieNiSale() {
        assertNull(video("https://ejemplo.cl/video.mp4").serie);
        assertNull(video("https://usuario:clave@ejemplo.cl/v.m3u8").serie);
    }

    @Test public void unCapituloDeUnSitioLlevaASuSerie() {
        String s = video(FuenteWeb.enlace("one-piece", 3)).serie;
        assertNotNull(s); assertTrue(s, FuenteWeb.claveValida(s)); assertTrue(s, s.endsWith("one-piece"));
    }

    private static org.json.JSONObject r(String serie, int n, long p, boolean fin, boolean sig) throws Exception {
        return new org.json.JSONObject().put("u", FuenteWeb.enlace(serie, n)).put("p", p).put("d", 1_440_000).put("fin", fin).put("sig", sig).put("w", 1000L + n);
    }
    private static int hasta(String serie, java.util.Set<String> vistos, org.json.JSONObject... l) {
        for (com.mochi.guide.data.AlDia.Visto v : Historial.terminados(java.util.Arrays.asList(l), s -> vistos)) if (v.getSerie().endsWith(serie)) return v.getNumero();
        return 0;
    }

    /** InuYasha 15 a medias cuenta hasta el 14; Steel Ball Run 12 con un minuto por ver, hasta el 12. */
    @Test public void loTerminadoDeCadaSerie() throws Exception {
        java.util.Set<String> nada = java.util.Collections.emptySet();
        assertEquals(14, hasta("inuyasha", nada, r("inuyasha", 15, 780_000, false, false), r("inuyasha", 14, 0, true, false)));
        assertEquals(12, hasta("steel", nada, r("steel", 12, 1_380_000, false, false)));
        assertEquals(1, hasta("lagoon", nada, r("lagoon", 2, 0, false, true), r("lagoon", 1, 0, true, false)));   // el 2 solo quedó listo
        assertEquals(3, hasta("serie", new java.util.HashSet<>(java.util.Arrays.asList("3", "2.5")), r("serie", 4, 60_000, false, false)));
        assertEquals(0, hasta("empezada", nada, r("empezada", 1, 60_000, false, false)));
    }
}
