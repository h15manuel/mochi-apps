package com.mochi.guide

import com.mochi.guide.domain.Calendario
import com.mochi.guide.domain.SourceMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarioTest {
    private fun m(country: String? = "JP", sites: List<String> = emptyList(), pop: Int? = 100, format: String? = "TV",
                  episodes: Int? = null, next: Int? = null, status: String? = null, at: Long? = null) =
        SourceMedia(1, "x", null, null, format = format, country = country, sites = sites, popularity = pop,
            episodes = episodes, nextEpisode = next, status = status, nextAiringAt = at)

    @Test fun animeJaponesEntraSiempre() = assertTrue(Calendario.include(m()))
    @Test fun musicaNo() = assertFalse(Calendario.include(m(format = "MUSIC")))
    @Test fun donghuaEnCrunchyrollEntra() = assertTrue(Calendario.include(m(country = "CN", sites = listOf("Crunchyroll"))))
    @Test fun donghuaDesconocidoNo() = assertFalse(Calendario.include(m(country = "CN", sites = listOf("Bilibili"), pop = 900)))
    @Test fun donghuaPopularEntra() = assertTrue(Calendario.include(m(country = "CN", pop = 40_000)))
    @Test fun coreanaEnNetflixEntra() = assertTrue(Calendario.include(m(country = "KR", sites = listOf("Netflix"))))

    @Test fun temporadas() {
        assertEquals("FALL" to 2026, Calendario.seasonOf(LocalDate.of(2026, 12, 3)))
        assertEquals("WINTER" to 2027, Calendario.next("FALL", 2026))
        assertEquals("FALL" to 2007, Calendario.previous("WINTER", 2008))
        assertEquals(LocalDate.of(2008, 4, 1), Calendario.startOf("SPRING", 2008))
    }

    @Test fun terminando() {
        assertEquals(0, Calendario.remainingAfterNext(m(episodes = 12, next = 12, status = "RELEASING")))
        assertEquals(1, Calendario.remainingAfterNext(m(episodes = 12, next = 11, status = "RELEASING")))
        assertNull(Calendario.remainingAfterNext(m(episodes = 12, next = 5, status = "RELEASING")))
        assertNull(Calendario.remainingAfterNext(m(episodes = null, next = 5, status = "RELEASING")))
        assertEquals(1000L + 2 * 7 * 24 * 3600, Calendario.estimatedEnd(m(episodes = 12, next = 10, status = "RELEASING", at = 1000L)))
    }

    @Test fun ordenProximamente() {
        val a = SourceMedia(1, "a", null, null, format = "TV", startYear = 2027, startMonth = 1, startDay = 10)
        val b = SourceMedia(2, "b", null, null, format = "TV", startYear = 2027, startMonth = 1, startDay = 5)
        val c = SourceMedia(3, "c", null, null, format = "TV")
        assertEquals(listOf(2, 1, 3), Calendario.upcomingOrder(listOf(c, a, b)).map { it.id })
    }
}
