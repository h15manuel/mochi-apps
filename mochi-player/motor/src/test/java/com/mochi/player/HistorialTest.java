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
}
