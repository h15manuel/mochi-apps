package com.mochi.guide

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Status
import com.mochi.guide.domain.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressTest {
    private val now = 1_000L

    @Test fun etiquetaDeEpisodios() {
        fun t(ep: Int) = com.mochi.guide.data.Tracking(Status.WATCHING, ep, null, "", false, null, null, 0)
        assertEquals("3 de 12", Progress.episodeLabel(t(3), 12))
        assertEquals("Sin empezar", Progress.episodeLabel(t(0), null))
        assertEquals("Sin empezar", Progress.episodeLabel(null, null))
        assertEquals("Ep. 5", Progress.episodeLabel(t(5), null))
    }

    @Test fun primerEpisodioPasaAViendoYGuardaInicio() {
        val t = Progress.setEpisode(null, 1, 12, now)
        assertEquals(Status.WATCHING, t.status)
        assertEquals(1, t.episode)
        assertEquals(now, t.startedAt)
    }

    @Test fun llegarAlTotalCompleta() {
        val t = Progress.setEpisode(Progress.setEpisode(null, 11, 12, now), 12, 12, now + 1)
        assertEquals(Status.COMPLETED, t.status)
        assertEquals(now + 1, t.finishedAt)
    }

    @Test fun corregirHaciaAtrasDesdeCompletadoVuelveAViendo() {
        val done = Progress.setStatus(null, Status.COMPLETED, 12, now)
        val back = Progress.setEpisode(done, 10, 12, now + 1)
        assertEquals(Status.WATCHING, back.status)
        assertEquals(10, back.episode)
        assertNull(back.finishedAt)
    }

    @Test fun elEpisodioNoSaleDelRango() {
        assertEquals(12, Progress.setEpisode(null, 40, 12, now).episode)
        assertEquals(0, Progress.setEpisode(null, -3, 12, now).episode)
    }

    @Test fun sinTotalNuncaSeCompletaSolo() {
        val t = Progress.setEpisode(null, 500, null, now)
        assertEquals(Status.WATCHING, t.status)
        assertEquals(500, t.episode)
        assertNull(t.finishedAt)
    }

    @Test fun completarConTotalLlenaLosEpisodios() {
        val t = Progress.setStatus(Progress.setEpisode(null, 3, 24, now), Status.COMPLETED, 24, now + 1)
        assertEquals(24, t.episode)
        assertNotNull(t.finishedAt)
    }

    @Test fun repetirEmpiezaDeCeroYConservaFechaDeTermino() {
        val done = Progress.setStatus(null, Status.COMPLETED, 12, now)
        val again = Progress.setStatus(done, Status.REWATCHING, 12, now + 1)
        assertEquals(0, again.episode)
        assertEquals(now, again.finishedAt)
        val mid = Progress.setEpisode(again, 5, 12, now + 2)
        assertEquals(Status.REWATCHING, mid.status)
    }

    @Test fun pausadoQueAvanzaVuelveAViendo() {
        val paused = Progress.setStatus(Progress.setEpisode(null, 2, 12, now), Status.PAUSED, 12, now + 1)
        assertEquals(Status.WATCHING, Progress.setEpisode(paused, 3, 12, now + 2).status)
    }

    @Test fun elResumenNoMezclaProducciones() {
        val movie = Production(1, 9, Kind.MOVIE, "Película", 1, 1, Relation.RECAP, null, null, null, Progress.setStatus(null, Status.COMPLETED, 1, now))
        val season = Production(2, 9, Kind.SEASON, "Temporada 1", 1, 25, Relation.ORIGINAL, null, null, null, null)
        val s = Progress.summary(listOf(movie, season))
        assertEquals(2, s.total)
        assertEquals(1, s.completed)
        assertEquals(1, s.inLibrary)
        assertNull(season.tracking) // ver la película no toca la temporada
    }

    private fun viendo(ep: Int, total: Int?, sale: Int? = null, a: Long? = null) =
        Production(5, 9, Kind.SEASON, "Temporada 1", 1, total, Relation.ORIGINAL, null, null, null,
            if (ep < 0) null else Progress.setEpisode(null, ep, total, 1), nextEpisode = sale, nextAiringAt = a)

    @Test fun siguienteEsElQueSigue() {
        assertEquals(4, Progress.siguiente(viendo(3, 12), 100))
        assertEquals(1, Progress.siguiente(viendo(-1, 12), 100))   // sin empezar: el 1
        assertEquals(13, Progress.siguiente(viendo(12, null), 100)) // sin total ni fecha: se ofrece
    }

    @Test fun siguienteNoPasaDelTotal() = assertNull(Progress.siguiente(viendo(12, 12), 100))

    @Test fun siguienteNoOfreceLoQueNoSale() {
        assertNull(Progress.siguiente(viendo(7, 24, sale = 8, a = 500), 100))   // el 8 sale después
        assertEquals(7, Progress.siguiente(viendo(6, 24, sale = 8, a = 500), 100))
        assertEquals(8, Progress.siguiente(viendo(7, 24, sale = 8, a = 50), 100))  // su hora ya pasó: salió
        assertNull(Progress.siguiente(viendo(8, 24, sale = 8, a = 50), 100))      // del 9 no se sabe nada
    }

    @Test fun siguienteNoOfreceLoQueNoSeEstrena() {   // la misma regla que marcar (Marcar.noSale)
        val p = viendo(-1, 12).copy(airingStatus = "NOT_YET_RELEASED")
        assertNull(Progress.siguiente(p, 100))
    }
}
