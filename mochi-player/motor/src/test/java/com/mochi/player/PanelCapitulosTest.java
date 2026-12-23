package com.mochi.player;

import static org.junit.Assert.*;
import org.junit.Test;

public class PanelCapitulosTest {
    @Test public void elEncabezadoNoDejaPuntosSueltos() {
        assertEquals("2nd Season · Capítulo 5 · La prueba", PanelCapitulos.unir("2nd Season", "Capítulo 5", " La prueba "));
        assertEquals("Capítulo 5", PanelCapitulos.unir("", "Capítulo 5", null));
        assertEquals("", PanelCapitulos.unir("", null));
    }

    @Test public void laCapturaDeOtroCapituloCambiaSoloElNumero() {
        FuenteWeb.Video v = new FuenteWeb.Video();
        assertNull(PanelCapitulos.captura(v, 3));
        v.captura = "https://cdn.animeav1.com/screenshots/123/7.jpg";
        assertEquals("https://cdn.animeav1.com/screenshots/123/12.jpg", PanelCapitulos.captura(v, 12));
        assertEquals("https://cdn.animeav1.com/screenshots/123/6.5.jpg", PanelCapitulos.captura(v, 6.5));
    }

    /** La página también nombra otras series: solo vale el número que acompaña a su propio nombre. */
    @Test public void elNumeroDeMyAnimeListEsElDeEsaSerie() {
        String html = "destination:{id:9,slug:\"psyren-2\",malId:222},media:{id:5,categoryId:1,title:\"Psyren\",slug:\"psyren\",malId:111}";
        assertEquals(111, FuenteAv1.malDe(html, "psyren"));
        assertEquals(222, FuenteAv1.malDe(html, "psyren-2"));
        assertEquals(0, FuenteAv1.malDe(html, "otra"));
    }
}
