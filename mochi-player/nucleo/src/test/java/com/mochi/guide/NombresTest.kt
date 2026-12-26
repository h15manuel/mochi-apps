package com.mochi.guide

import com.mochi.guide.domain.Nombres
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NombresTest {
    @Test fun protegeYRestaura() {
        val p = Nombres.proteger("Jotaro uses his Stand. Stands fight in JoJo's Bizarre Adventure.", listOf("JoJo's Bizarre Adventure", "JoJo"))
        assertEquals("Jotaro uses his ZQX2. ZQX3 fight in ZQX1.", p.texto)
        assertEquals(listOf("JoJo's Bizarre Adventure", "Stand", "Stands"), p.nombres)
        assertEquals("Jotaro usa su Stand. Los Stands pelean en JoJo's Bizarre Adventure.",
            Nombres.restaurar("Jotaro usa su ZQX2. Los ZQX3 pelean en ZQX1.", p.nombres))
    }

    @Test fun siFaltaUnaMarcaNoRestaura() {
        assertNull(Nombres.restaurar("Jotaro usa su soporte.", listOf("Stand")))
        assertEquals("Stand", Nombres.restaurar("Z QX1", listOf("Stand")))
    }

    @Test fun noCambiaPalabrasDentroDeOtras() {
        val p = Nombres.proteger("Standing by the Understand.", emptyList())
        assertEquals(emptyList<String>(), p.nombres)
    }

    @Test fun unificaSpyFamily() {
        val serie = Nombres.nombreSerie(listOf("SPY x FAMILY", "SPY×FAMILY"))!!
        assertEquals("SPY×FAMILY", serie)
        assertEquals("SPY×FAMILY Season 3", Nombres.unificar("SPY x FAMILY Season 3", serie))
        assertEquals("SPY×FAMILY CODE: White", Nombres.unificar("SPY x FAMILY CODE: White", serie))
        assertEquals("Spyware Season 1", Nombres.unificar("Spyware Season 1", serie))
        assertEquals("Bocchi the Rock!", Nombres.nombreSerie(listOf("Bocchi the Rock!", "Bocchi the Rock!")))
    }

    @Test fun unificaLoGuardado() {
        val (serie, cambios) = Nombres.unificarGuardado("SPY x FAMILY", mapOf(1L to "SPY x FAMILY", 2L to "SPY×FAMILY Season 4", 3L to "Otra cosa"))
        assertEquals("SPY×FAMILY", serie)
        assertEquals(mapOf(1L to "SPY×FAMILY"), cambios)
        val (s2, c2) = Nombres.unificarGuardado("Bocchi the Rock!", mapOf(1L to "Bocchi the Rock!"))
        assertEquals("Bocchi the Rock!", s2)
        assertEquals(emptyMap<Long, String>(), c2)
    }

    @Test fun noRepiteSignosDelFinal() {
        assertEquals("Bocchi the Rock!", Nombres.unificar("Bocchi the Rock!", "Bocchi the Rock!"))
        assertEquals("Bocchi the Rock! Movie", Nombres.unificar("Bocchi the Rock! Movie", "Bocchi the Rock!"))
        assertEquals("Bocchi the Rock!", Nombres.prefijo("Bocchi the Rock! Movie", "Bocchi the Rock!"))
        val (_, arreglo) = Nombres.unificarGuardado("Bocchi the Rock!", mapOf(1L to "Bocchi the Rock!!", 2L to "Bocchi the Rock!! Movie"))
        assertEquals(mapOf(1L to "Bocchi the Rock!", 2L to "Bocchi the Rock! Movie"), arreglo)
    }

    @Test fun sinAclaracionTv() {
        val (serie, cambios) = Nombres.unificarGuardado("JoJo's Bizarre Adventure (TV)", mapOf(1L to "JoJo's Bizarre Adventure (TV)", 2L to "JoJo's Bizarre Adventure: Stardust Crusaders"))
        assertEquals("JoJo's Bizarre Adventure", serie)
        assertEquals(mapOf(1L to "JoJo's Bizarre Adventure"), cambios)
    }

    /** El «½» se agregaba de nuevo en cada pasada: en la tele se leía «Ranma ½ ½ ½» (26/12/2026). */
    @Test fun elMedioNoSeRepite() {
        val serie = Nombres.nombreSerie(listOf("Ranma ½", "Ranma 1/2"))!!
        assertEquals("Ranma ½", serie)
        assertEquals("Ranma ½", Nombres.unificar("Ranma ½", serie))
        assertEquals("Ranma ½ (1989)", Nombres.unificar("Ranma ½ (1989)", serie))
        assertEquals("Ranma ½: Nettou-hen", Nombres.unificar("Ranma 1/2: Nettou-hen", serie))
        assertEquals("Ranma ½ (2024) Season 2", Nombres.unificar("Ranma1/2 (2024) Season 2", serie))
        assertEquals("Lucky ☆ Movie", Nombres.unificar("Lucky ☆ Movie", "Lucky ☆"))
    }

    @Test fun reparaElMedioRepetido() {
        val (serie, c) = Nombres.unificarGuardado("Ranma ½", mapOf(1L to "Ranma ½ ½ ½", 2L to "Ranma ½ ½ ½ (1989)", 3L to "Ranma ½ ½ 1/2: Akumu! Shunmin Kou"))
        assertEquals("Ranma ½", serie)
        assertEquals(mapOf(1L to "Ranma ½", 2L to "Ranma ½ (1989)", 3L to "Ranma ½: Akumu! Shunmin Kou"), c)
        assertEquals(emptyMap<Long, String>(), Nombres.unificarGuardado(serie, c).second)
    }
}
