package com.mochi.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Qué páginas de AnimeAV1 se miran para ubicar una serie. Sin red. */
public class AnimeAv1Test {
    /** Lo que respondió el sitio al buscar «Ranma 1/2» (26/12/2026): la serie venía octava y se decía que no estaba. */
    private static final List<String> RANMA = Arrays.asList("ranma-yomigaeru-kioku", "ranma-kessen-tougenkyou-hanayome-wo-torimodose", "ranma-2024",
            "ranma-2024-3rd-season", "ranma-2024-2nd-season", "ranma-super", "ranma-ova", "ranma",
            "ranma-chuugoku-nekonron-daikessen-okite-yaburi-no-gekitou-hen", "ranma-chou-musabetsu-kessen-ranma-team-vs-densetsu-no-houou", "appare-ranman", "neo-ranga");

    @Test public void laSerieVaEntreLasPrimeras() {
        List<String> l = AnimeAv1.cercanas(RANMA, AnimeAv1.slug("Ranma 1/2"));
        assertTrue(l.toString(), l.indexOf("ranma") >= 0 && l.indexOf("ranma") < 4);
        assertTrue(l.indexOf("ranma-ova") < 4);
        assertEquals("se miran todas", RANMA.size(), l.size());
    }

    @Test public void laDelMismoNombreVaPrimera() {
        assertEquals("one-piece", AnimeAv1.cercanas(Arrays.asList("one-piece-film-red", "one-piece-fan-letter", "one-piece"), "one-piece").get(0));
    }

    @Test public void noSeMiranPaginasSinFin() {
        List<String> muchas = new ArrayList<>();
        for (int i = 0; i < 40; i++) muchas.add("serie-" + i);
        assertEquals(12, AnimeAv1.cercanas(muchas, "serie").size());
    }
}
