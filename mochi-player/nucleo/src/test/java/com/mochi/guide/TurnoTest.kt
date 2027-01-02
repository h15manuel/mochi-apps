package com.mochi.guide

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.domain.Progress
import com.mochi.guide.domain.Turno
import com.mochi.guide.domain.Turno.Tipo
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TurnoTest {
    private val zona = ZoneId.of("America/Santiago")
    /** Viernes 1 de enero de 2027, 20:00 en Chile. */
    private val ahora = ZonedDateTime.of(2027, 1, 1, 20, 0, 0, 0, zona).toEpochSecond()
    private val dia = 86_400L

    private fun p(ep: Int, total: Int?, sale: Int? = null, a: Long? = null, estado: String? = "RELEASING", kind: Kind = Kind.SEASON, id: Long = 5, tocado: Long = 1) =
        Production(id, 9, kind, "Temporada 1", 1, total, Relation.ORIGINAL, null, null, null, Progress.setEpisode(null, ep, total, tocado), nextEpisode = sale, nextAiringAt = a, airingStatus = estado)
    private fun texto(p: Production) = Turno.de(p, ahora).texto(ahora, zona)

    @Test fun loQueYaSalio() {
        assertEquals("Te toca el 7", texto(p(6, 24, 8, ahora + dia)))
        assertEquals("su hora ya pasó", "Te toca el 8", texto(p(7, 24, 8, ahora - 60)))
        assertEquals("serie terminada", "Te toca el 4", texto(p(3, 12, estado = "FINISHED")))
    }

    @Test fun loQueEsperaDiceCuando() {
        assertEquals(Turno(Tipo.ESPERA, 8, ahora + 3600), Turno.de(p(7, 24, 8, ahora + 3600), ahora))
        assertEquals("Sale hoy", texto(p(7, 24, 8, ahora + 3600)))
        assertEquals("pasada la medianoche ya es mañana", "Sale mañana", texto(p(7, 24, 8, ahora + 5 * 3600)))
        assertEquals("Sale el jueves", texto(p(7, 24, 8, ahora + 6 * dia)))
        assertEquals("en una semana, con la fecha: «el viernes» sería hoy", "Sale el 8 ene", texto(p(7, 24, 8, ahora + 7 * dia)))
    }

    @Test fun loQueNoSeSabeNoPromete() {
        for (x in listOf(p(12, null), p(5, 24), p(8, 24, 8, ahora - 60), p(0, 12, estado = "NOT_YET_RELEASED"))) { assertEquals(Tipo.NO_SE_SABE, Turno.de(x, ahora).tipo); assertNull(texto(x)) }
    }

    @Test fun terminadaYPelicula() {
        assertEquals(Tipo.NADA, Turno.de(p(12, 12, estado = "FINISHED"), ahora).tipo)
        val peli = p(0, 1, estado = "FINISHED", kind = Kind.MOVIE); assertEquals(Tipo.TOCA, Turno.de(peli, ahora).tipo); assertNull(texto(peli))
    }

    @Test fun primeroLoQuePuedesVer() {
        val l = listOf(
            p(7, 24, 8, ahora + 5 * dia, id = 1, tocado = 90), p(7, 24, 8, ahora + dia, id = 2, tocado = 10), p(5, 24, id = 3, tocado = 80),
            p(3, 12, estado = "FINISHED", id = 4, tocado = 20), p(3, 12, estado = "FINISHED", id = 5, tocado = 30), p(12, 12, estado = "FINISHED", id = 6, tocado = 99))
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L, 6L), Turno.ordenar(l, ahora).map { it.id })
    }
}
