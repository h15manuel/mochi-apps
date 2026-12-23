package com.mochi.player;

import static org.junit.Assert.*;
import org.json.JSONObject;
import org.junit.Test;

/** Películas y series: por dónde vas, con qué fuente y qué cuenta como anime. */
public class ReproducirTest {
    @Test public void recuerdaElUltimoDeCadaSerie() {
        String s = Reproducir.conUltimo("{\"1396\":[1,3]}", "1399", 2, 5);
        assertArrayEquals(new int[] { 1, 3 }, Reproducir.ultimoEn(s, "1396"));
        assertArrayEquals(new int[] { 2, 5 }, Reproducir.ultimoEn(s, "1399"));
        s = Reproducir.conUltimo(s, "1396", 4, 1);
        assertArrayEquals(new int[] { 4, 1 }, Reproducir.ultimoEn(s, "1396"));
        assertNull(Reproducir.ultimoEn(s, "7"));
    }

    @Test public void conDemasiadasSeriesNoSeBorranTodas() throws Exception {
        String s = "{}";
        for (int i = 1; i <= 205; i++) s = Reproducir.conUltimo(s, String.valueOf(i), 1, 1);
        assertEquals(200, new JSONObject(s).length());
        assertNotNull(Reproducir.ultimoEn(s, "205"));
    }

    @Test public void loDanadoNoRompe() {
        assertNull(Reproducir.ultimoEn("no es json", "1"));
        assertArrayEquals(new int[] { 1, 2 }, Reproducir.ultimoEn(Reproducir.conUltimo("no es json", "1", 1, 2), "1"));
    }

    @Test public void soloElAnimeVaPorAnimeAv1() {
        assertTrue(Reproducir.porAnimeAv1(true, Reproducir.AUTO));
        assertFalse(Reproducir.porAnimeAv1(true, Reproducir.BINGE));
        assertFalse(Reproducir.porAnimeAv1(false, Reproducir.AUTO));
        assertFalse(Reproducir.porAnimeAv1(false, AnimeAv1.SRC));   // una película no está ahí aunque quede elegida de antes
    }

    @Test public void queEsAnime() throws Exception {
        assertTrue(Catalog.Tmdb.esAnime(new JSONObject("{\"original_language\":\"ja\",\"genre_ids\":[10759,16]}")));
        assertTrue(Catalog.Tmdb.esAnime(new JSONObject("{\"original_language\":\"ja\",\"genres\":[{\"id\":16,\"name\":\"Animación\"}]}")));
        assertFalse(Catalog.Tmdb.esAnime(new JSONObject("{\"original_language\":\"en\",\"genre_ids\":[16]}")));   // Shrek
        assertFalse(Catalog.Tmdb.esAnime(new JSONObject("{\"original_language\":\"ja\",\"genre_ids\":[18]}")));   // drama japonés
    }

    @Test public void clavesDeTitulo() {
        assertTrue(Titulos.claveValida("pelicula:299536"));
        assertTrue(Titulos.claveValida("serie:1396"));
        for (String m : new String[] { null, "", "serie:", "serie:0", "serie:12a", "otra:1", "serie:1/../2", "pelicula:1234567890" }) assertFalse(Titulos.claveValida(m));
    }

    @Test public void unNumeroSoloEsUnNombre() {
        assertFalse(Titulos.esId("1917"));
        assertFalse(Titulos.esId("86"));
        assertFalse(Titulos.esId("Los Vengadores"));
        assertTrue(Titulos.esId("tt0903747"));
        assertTrue(Titulos.esId("tmdb 1396"));
    }
}
