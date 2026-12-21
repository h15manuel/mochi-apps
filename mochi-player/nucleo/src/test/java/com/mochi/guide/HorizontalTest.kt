package com.mochi.guide

import com.mochi.guide.domain.Horizontal
import com.mochi.guide.domain.Horizontal.Candidata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HorizontalTest {
    private fun c(nombre: String, anio: Int?, img: String? = nombre + anio, animacion: Boolean = true) = Candidata(listOf(nombre), anio, animacion, img)
    private fun elige(titulo: String, serie: List<String>, anio: Int?, vararg cs: Candidata) =
        Horizontal.elegir(Horizontal.nombres(titulo, serie), anio, cs.toList())?.imagen

    @Test fun `busca sin la temporada`() {
        assertEquals("The Apothecary Diaries", Horizontal.consulta("The Apothecary Diaries Season 3"))
        assertEquals("Kikansha no Mahou wa Tokubetsu desu", Horizontal.consulta("Kikansha no Mahou wa Tokubetsu desu 2nd Season"))
        assertEquals("Mob Psycho 100", Horizontal.consulta("Mob Psycho 100"))
        assertEquals("Season 2", Horizontal.consulta("Season 2"))
    }

    @Test fun `una temporada usa la de su serie`() =
        assertEquals("x", elige("The Apothecary Diaries Season 3", listOf("The Apothecary Diaries"), 2026, c("The Apothecary Diaries", 2023, "x")))

    @Test fun `no toma la de otra serie parecida`() {
        assertNull(elige("Dragon Ball Super: Beerus", listOf("Dragon Ball"), 2026, c("Dragon Ball", 1986), c("Dragon Ball Super", 2015)))
        assertNull(elige("Cowboy Bebop", listOf("Cowboy Bebop"), 1998, c("Cowboy Bebop", 2021, animacion = false)))
        assertNull(elige("Mushishi", emptyList(), 2005, c("Mushishi", 2005, null)))
    }

    @Test fun `entre dos versiones, la que corresponde al año`() {
        val a = c("Fruits Basket", 2001, "vieja"); val b = c("Fruits Basket", 2019, "nueva")
        assertEquals("vieja", elige("Fruits Basket", emptyList(), 2001, b, a))
        assertEquals("nueva", elige("Fruits Basket Season 2", listOf("Fruits Basket"), 2020, a, b))
    }

    @Test fun `sirve otro nombre de la misma serie`() =
        assertEquals("x", elige("Kusuriya no Hitorigoto Season 2", listOf("The Apothecary Diaries", "Kusuriya no Hitorigoto"), 2025, c("The Apothecary Diaries", 2023, "x")))
}
