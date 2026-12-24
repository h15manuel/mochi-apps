package com.mochi.twitch

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EstiloYSesionTest {
    @Test fun `lo guardado con Cajita pasa a Mochi sin perder el fondo`() {
        val l = Look.leer("""{"style":"cajita","mode":"light","color":3,"materialYou":true,"ui":100,"dim":35,"blur":4}""")
        assertEquals(100, l.ui); assertEquals(35, l.dim); assertEquals(4, l.blur)
        assertEquals(Look().negro, l.negro)
        assertEquals(Look(), Look.leer("esto no es json"))
    }

    @Test fun `con negro en cero se ve la foto completa y mas negro nunca aclara`() {
        assertTrue(degradadoNegro(0).all { it.second == 0f })
        for (n in 0..100) degradadoNegro(n).let { g ->
            assertTrue(g.all { it.first in 0f..1f && it.second in 0f..1f })
            assertEquals(g.sortedBy { it.first }, g)
        }
        assertTrue(degradadoNegro(100).last().second >= degradadoNegro(40).last().second)
    }

    @Test fun `una sola sesion de Twitch`() {
        assertFalse(TwitchSesion.permite(tele = true, enCelular = false))
        assertFalse(TwitchSesion.permite(tele = true, enCelular = true))
        assertTrue(TwitchSesion.permite(tele = false, enCelular = true))
        assertFalse(TwitchSesion.permite(tele = null, enCelular = true))   // no contesta: no se pisa la guardada
        assertTrue(TwitchSesion.permite(tele = null, enCelular = false))
        assertTrue(TwitchSesion.enTele(JSONObject("""{"twitch_web":{"logged":false,"pending":true}}""")))
        assertFalse(TwitchSesion.enTele(JSONObject("""{"twitch_web":{"logged":false}}""")))
        assertFalse(TwitchSesion.enTele(null))
    }

    private fun rel(vararg n: Updater.Nota) = Updater.Rel("tv", "5.16", 30, "u", "n", 5.0, n.toList())

    @Test fun `las novedades juntan las versiones saltadas y no confian en el texto`() {
        val r = rel(Updater.Nota("5.14", 10, "5.14\n- a"), Updater.Nota("5.16", 30, "5.16\n- **c**\n\nCommit abc"), Updater.Nota("5.15", 20, ""))
        val p = Updater.pendientes(r) { it.build <= 10 }
        assertEquals(listOf("5.16", "5.15"), p.map { it.first })
        assertEquals(listOf("c"), p[0].second)
        assertTrue(p[1].second.isEmpty())
        val largo = Updater.cambios("- " + "x".repeat(5000) + "\n" + "- y\n".repeat(50))
        assertEquals(12, largo.size); assertEquals(180, largo[0].length)
    }
}
