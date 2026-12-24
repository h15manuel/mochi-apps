package com.mochi.guide

import com.mochi.guide.domain.Respaldo
import com.mochi.guide.domain.Respaldo.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class RespaldoTest {
    private fun e(id: Int?, st: String?, ep: Int = 0, fr: String = "F", pr: String = "P", score: Int? = null, notes: String = "") =
        Respaldo.Entry(fr, pr, "SEASON", id, st, ep, 12, score, false, notes)

    @Test fun csvIdaYVuelta() {
        val list = listOf(e(1, "WATCHING", 3, fr = "Frieren, la maga", notes = "dice \"hola\"\nsegunda línea"), e(null, "COMPLETED", 12, fr = "Mía", pr = "T1", score = 9))
        val back = Respaldo.fromCsv(Respaldo.toCsv(list))
        assertEquals(list, back)
    }

    /** Las imágenes del ZIP vuelven, pero nunca pisan una que elegiste en este aparato. */
    @Test fun lasPortadasVuelvenSinPisarLasTuyas() {
        assertEquals("no hay ninguna", true, Respaldo.tocaImagen(null, "p1-9.webp", false))
        assertEquals("la tuya gana a la automática", true, Respaldo.tocaImagen("p1-5.webp", "m7-9.webp", false))
        assertEquals("dos automáticas: da lo mismo", false, Respaldo.tocaImagen("p1-5.webp", "p1-9.webp", false))
        assertEquals("ya elegiste otra aquí", false, Respaldo.tocaImagen("m3-5.webp", "m7-9.webp", false))
        assertEquals("ni siquiera si la serie es nueva", false, Respaldo.tocaImagen("m3-5.webp", "m7-9.webp", true))
        assertEquals("serie recién traída: vuelve la del respaldo", true, Respaldo.tocaImagen("f3-5.webp", "f8-9.webp", true))
        assertEquals("la que elegiste para la serie también vuelve", true, Respaldo.tocaImagen("f3-5.webp", "mf8-9.webp", false))
        assertEquals("y el logo", true, Respaldo.tocaImagen("logo-f3-5.webp", "logo-mf8-9.webp", false))
        assertEquals("un logo tuyo no se pisa", false, Respaldo.tocaImagen("logo-mf3-5.webp", "logo-mf8-9.webp", true))
        assertEquals("serie que ya tenías: se queda la tuya", false, Respaldo.tocaImagen("f3-5.webp", "f8-9.webp", false))
    }

    @Test fun csvConPuntoYComaYEspañol() {
        val csv = "franquicia;produccion;estado;episodio;favorito\nBoticaria;T3;Viendo;10;sí\n"
        val r = Respaldo.fromCsv(csv).single()
        assertEquals("WATCHING", r.status); assertEquals(10, r.episode); assertEquals(true, r.favorite)
    }

    @Test fun ordenImportarPrimeroLoQueEstasViendo() {
        fun en(id: Int, st: String?, at: Long) = Respaldo.Entry("F$id", "P$id", "SEASON", id, st, 0, 12, null, false, "", updatedAt = at)
        val backup = listOf(en(1, "COMPLETED", 900), en(2, "WATCHING", 100), en(3, "PENDING", 500), en(4, "WATCHING", 300), en(5, "REWATCHING", 200))
        val orden = Respaldo.ordenImportar(Respaldo.plan(emptyList(), backup)).map { it.backup.anilistId }
        assertEquals(listOf(4, 5, 2, 3, 1), orden)
    }

    @Test fun plan() {
        val local = listOf(e(1, null), e(2, "WATCHING", 5), e(3, "WATCHING", 5))
        val backup = listOf(e(1, "WATCHING", 2), e(2, "WATCHING", 5), e(3, "WATCHING", 9), e(4, "PENDING"), e(null, "COMPLETED", fr = "Manual"), e(5, null))
        assertEquals(
            listOf(Action.APPLY, Action.SAME, Action.CONFLICT, Action.IMPORT_REMOTE, Action.CREATE_MANUAL, Action.SKIP),
            Respaldo.plan(local, backup).map { it.action },
        )
    }

    @Test fun nuncaGanaElMasAlto() {
        // Local en 5, respaldo en 9: es conflicto, no se sube a 9 solo.
        assertEquals(Action.CONFLICT, Respaldo.plan(listOf(e(1, "WATCHING", 5)), listOf(e(1, "WATCHING", 9))).single().action)
    }
}
