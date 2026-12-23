package com.mochi.guide

import com.mochi.guide.domain.Recap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class RecapTest {
    private val z: ZoneId = ZoneOffset.UTC
    private fun at(d: String, h: Int = 20) = LocalDate.parse(d).atStartOfDay(z).plusHours(h.toLong()).toInstant().toEpochMilli()
    private val all = Recap.Period("siempre", 0, Long.MAX_VALUE)
    private val items = mapOf(
        1L to Recap.Item(1, 10, "A", listOf("Mystery", "Drama"), false),
        2L to Recap.Item(2, 20, "B", listOf("Action"), false),
        3L to Recap.Item(3, 30, "Peli", listOf("Drama"), true),
    )

    @Test fun cuentaEpisodiosPorDiferencia() {
        val rows = listOf(
            Recap.Row(1, "WATCHING", 1, at("2026-11-01")),
            Recap.Row(1, "WATCHING", 3, at("2026-11-02")),
            Recap.Row(1, "WATCHING", 2, at("2026-11-03")), // corrección hacia atrás: no suma
            Recap.Row(2, "WATCHING", 5, at("2026-11-03")),
        )
        val r = Recap.compute(rows, items, all, z)
        assertEquals(8, r.episodes)
        assertEquals(2L to 5, r.top.first())
        assertEquals(8 * Recap.MINUTES_PER_EPISODE, r.minutes)
    }

    @Test fun periodoFiltraPeroUsaElAnteriorComoBase() {
        val rows = listOf(Recap.Row(1, "WATCHING", 10, at("2026-10-31")), Recap.Row(1, "WATCHING", 12, at("2026-11-02")))
        val nov = Recap.Period("noviembre", at("2026-11-01", 0), at("2026-12-01", 0))
        assertEquals(2, Recap.compute(rows, items, nov, z).episodes)
    }

    @Test fun rachaYTerminadas() {
        val rows = listOf(
            Recap.Row(1, "WATCHING", 1, at("2026-11-01")),
            Recap.Row(1, "WATCHING", 2, at("2026-11-02")),
            Recap.Row(1, "WATCHING", 3, at("2026-11-03")),
            Recap.Row(1, "COMPLETED", 4, at("2026-11-05")),
            Recap.Row(3, "COMPLETED", 1, at("2026-11-05")),
        )
        val r = Recap.compute(rows, items, all, z)
        assertEquals(3, r.longestStreak)
        assertEquals(listOf(1L, 3L), r.completed)
        assertEquals("Drama", r.topGenre) // 4 (A) + 1 (Peli)
        assertEquals(4 * Recap.MINUTES_PER_EPISODE + Recap.MINUTES_PER_MOVIE, r.minutes)
    }

    @Test fun corregirNoCuentaDosVeces() {
        val rows = listOf(
            Recap.Row(1, "COMPLETED", 24, at("2026-11-01")),
            Recap.Row(1, "WATCHING", 23, at("2026-11-02")),
            Recap.Row(1, "COMPLETED", 24, at("2026-11-02")),
        )
        assertEquals(24, Recap.compute(rows, items, all, z).episodes)
    }

    @Test fun repeticionVuelveAContar() {
        val rows = listOf(
            Recap.Row(1, "COMPLETED", 12, at("2026-11-01")),
            Recap.Row(1, "REWATCHING", 0, at("2026-11-02")),
            Recap.Row(1, "REWATCHING", 3, at("2026-11-03")),
        )
        assertEquals(15, Recap.compute(rows, items, all, z).episodes)
    }

    @Test fun vacio() = assertTrue(Recap.compute(emptyList(), items, all, z).isEmpty)

    @Test fun periodos() {
        val p = Recap.periods(LocalDate.of(2026, 12, 3), z)
        assertEquals(listOf("diciembre", "Otoño 2026", "2026", "siempre"), p.map { it.label })
    }
}
