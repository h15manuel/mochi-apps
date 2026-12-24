package com.mochi.guide

import com.mochi.guide.domain.Kawaii
import org.junit.Assert.assertTrue
import org.junit.Test

class KawaiiTest {
    @Test fun usaElApodo() {
        for (h in 0..23) assertTrue(Kawaii.greeting("Diego", h).let { it.title + it.subtitle }.contains("Diego"))
    }
    @Test fun trasnochadorDeMadrugada() {
        val all = (0..2).map { Kawaii.greeting("Nacho", 3, it).title }
        assertTrue(all.any { it.contains("trasnochador") })
    }
    @Test fun apodoVacioNoQuedaRaro() {
        val g = Kawaii.greeting("  ", 10)
        assertTrue(g.title.contains("nakama"))
    }
    @Test fun semillaNegativaNoRompe() {
        Kawaii.greeting("Nacho", 15, -7)
    }
}
