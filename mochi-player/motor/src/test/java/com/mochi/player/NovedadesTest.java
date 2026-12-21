package com.mochi.player;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class NovedadesTest {
    private static FuenteWeb.Serie s(String id, double n, long salio) { FuenteWeb.Serie x = new FuenteWeb.Serie(); x.id = id; x.numero = n; x.salio = salio; return x; }

    @Test public void leeCadaCapituloConSuHora() {
        List<FuenteWeb.Serie> l = FuenteAv1.nuevos("latestEpisodes:[{commentsCount:36,createdAt:\"2026-12-23 17:44:46.370363+00\",id:61097,media:{id:4485,slug:\"kikansha-2\",title:\"Kikansha 2\"},number:12,publishedAt:\"2026-12-23 17:45:52.72+00\"},"
                + "{commentsCount:1,createdAt:\"x\",id:2,media:{id:9,slug:\"otra\",title:\"Otra\"},number:6.5}]");
        assertEquals(2, l.size());
        assertEquals(1798047952L, l.get(0).salio);
        assertEquals("sin hora no se inventa", 0, l.get(1).salio);
        assertEquals(6.5, l.get(1).numero, 0);
    }

    @Test public void unaHoraRaraNoSeAdivina() {
        assertEquals(0, FuenteAv1.hora(null)); assertEquals(0, FuenteAv1.hora("ayer")); assertEquals(0, FuenteAv1.hora("2026-12-23 17:45:52+05"));
        assertEquals(0, FuenteAv1.hora("2026-13-40 17:45:52+00"));
    }

    @Test public void seJuntanSinRepetirYSoloDosSemanas() {
        long ahora = 2_000_000_000L;
        List<FuenteWeb.Serie> nuevas = new ArrayList<>(), antes = new ArrayList<>();
        nuevas.add(s("a", 2, ahora - 100)); nuevas.add(s("sinhora", 1, 0));
        antes.add(s("a", 2, ahora - 500)); antes.add(s("a", 1, ahora - 7 * 86400)); antes.add(s("vieja", 1, ahora - 20 * 86400)); antes.add(s("otra", 1, 0));
        List<FuenteWeb.Serie> l = Novedades.unir(nuevas, antes, ahora);
        assertEquals(3, l.size());
        assertEquals("sinhora", l.get(0).id);
        assertEquals("manda lo recién leído", ahora - 100, l.get(1).salio);
        assertEquals(1, l.get(2).numero, 0);
    }

    /** Hay series con nombres de más de 200 letras («Chii Fuyo» tiene 215): con un tope de 120 no se abrían. */
    @Test public void unNombreMuyLargoTambienSeAbre() {
        assertTrue(FuenteWeb.claveValida(new String(new char[215]).replace('\0', 'a')));
        assertFalse(FuenteWeb.claveValida(new String(new char[300]).replace('\0', 'a')));
        assertFalse(FuenteWeb.claveValida("../otra"));
    }
}
