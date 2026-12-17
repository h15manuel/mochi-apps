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
}
