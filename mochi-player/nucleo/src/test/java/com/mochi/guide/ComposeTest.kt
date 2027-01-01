package com.mochi.guide

import com.mochi.guide.domain.EpSource
import com.mochi.guide.domain.EpisodeComposer
import com.mochi.guide.domain.Layer
import com.mochi.guide.domain.MatchBy
import com.mochi.guide.domain.Origen
import org.junit.Assert.assertEquals
import org.junit.Test

class ComposeTest {
    private val kitsu = listOf(
        EpSource(1, "Kitsu 1", "en 1", "k1.jpg", "2026-10-03"),
        EpSource(2, "Kitsu 2", "en 2", null, "2026-10-10"),
        EpSource(3, "", "", null, "2026-10-17"),
    )

    @Test fun completaSoloLosQueCoincidenEnFecha() {
        val tmdb = listOf(
            EpSource(49, "Título 1", "es 1", "t1.jpg", "2026-10-04"), // un día después (diferencia horaria): vale
            EpSource(50, "Título 2", "es 2", "t2.jpg", "2026-10-10"),
            EpSource(5, "De otra temporada", "x", "x.jpg", "2024-01-10"), // nunca se mezcla
        )
        val out = EpisodeComposer.compose(kitsu, "Kitsu", tmdb, "TMDB")
        assertEquals(3, out.size) // la cantidad la manda la base
        assertEquals(listOf(1, 2, 3), out.map { it.number })
        assertEquals("Título 1", out[0].title)
        assertEquals("t1.jpg", out[0].image)
        assertEquals("Kitsu + TMDB", out[1].source)
        assertEquals("", out[2].title) // sin coincidencia ni título: queda «por confirmar»
        assertEquals("Kitsu", out[2].source)
    }

    @Test fun sinExtraQuedaLaBase() {
        val out = EpisodeComposer.compose(kitsu, "Kitsu", emptyList(), "TMDB")
        assertEquals("Kitsu 1", out[0].title)
        assertEquals("k1.jpg", out[0].image)
    }

    @Test fun unEpisodioExtraNoSeUsaDosVeces() {
        val base = listOf(EpSource(1, "A", "", null, "2026-01-01"), EpSource(2, "B", "", null, "2026-01-01"))
        val extra = listOf(EpSource(9, "X", "", null, "2026-01-01"))
        val out = EpisodeComposer.compose(base, "Kitsu", extra, "TMDB")
        assertEquals(listOf("X", "B"), out.map { it.title })
    }

    @Test fun sinFechasSeUsaElOrdenYMalComoRespaldo() {
        // Base sin fechas ni títulos (lo que pasaba con Boticaria T3).
        val base = (1..3).map { EpSource(it, "", "", null, null) }
        val tmdbParte = listOf(EpSource(25, "Uno", "s1", "a.jpg", "2026-01-01"), EpSource(26, "Dos", "s2", null, "2026-01-08"))
        val mal = listOf(EpSource(1, "One", "", "m1.jpg", null), EpSource(2, "Two", "", "m2.jpg", null), EpSource(3, "Three", "", "m3.jpg", null))
        val out = EpisodeComposer.compose(
            base, "Kitsu",
            listOf(Layer("TMDB", tmdbParte, MatchBy.ORDER), Layer("MyAnimeList", mal, MatchBy.NUMBER)),
        )
        assertEquals(listOf("Uno", "Dos", "Three"), out.map { it.title })
        assertEquals("a.jpg", out[0].image)
        assertEquals("m2.jpg", out[1].image) // TMDB no tenía imagen: la pone MAL
        assertEquals("2026-01-08", out[1].airDate)
        assertEquals("Kitsu + MyAnimeList", out[2].source)
    }

    @Test fun renumeraMalSiLaParteEmpiezaEnOtroNumero() {
        val base = listOf(EpSource(13, "", "", null, null), EpSource(14, "", "", null, null))
        val mal = listOf(EpSource(1, "A", "", null, null), EpSource(2, "B", "", null, null))
        val out = EpisodeComposer.compose(base, "Kitsu", listOf(Layer("MyAnimeList", EpisodeComposer.alignNumbers(mal, base), MatchBy.NUMBER)))
        assertEquals(listOf("A", "B"), out.map { it.title })
    }

    /** 6.0: la duración sale de la fuente que la tenga; sin ninguna queda vacía. */
    @Test
    fun laDuracionSeCompletaYNoSeInventa() {
        val base = listOf(EpSource(1, "A", "", null, "2026-01-01"), EpSource(2, "B", "", null, "2026-01-08"))
        val tmdb = listOf(EpSource(1, "Uno", "", null, "2026-01-01", 24), EpSource(2, "Dos", "", null, "2026-01-08"))
        assertEquals(listOf(24, null), EpisodeComposer.compose(base, "Kitsu", tmdb, "TMDB").map { it.minutes })
    }

    // ── Ranma ½ (1989): TMDB dice que el 15 salió el 15 de agosto; salió el 26. Se veía el 14 dos veces (1/1/2027). ──
    private val ranmaKitsu = listOf("07-29", "08-19", "08-26", "09-02", "09-09").mapIndexed { i, d -> EpSource(13 + i, "K${13 + i}", "", null, "1989-$d") }
    private val ranmaTmdb = listOf("07-28", "08-18", "08-15", "09-01", "09-08").mapIndexed { i, d ->
        EpSource(13 + i, "T${13 + i}", "s", "t${13 + i}.jpg", "1989-$d", 24, Origen(1, 13 + i))
    }
    private fun porFecha(l: List<EpSource>) = l.sortedBy { it.airDate }
    private fun conLasDos(tmdb: List<EpSource>) = EpisodeComposer.compose(
        ranmaKitsu, "Kitsu", listOf(Layer("TMDB", tmdb, MatchBy.DATE), Layer("TMDB", porFecha(tmdb), MatchBy.ORDER)),
    ).map { it.title }

    @Test fun unaFechaMalaNoRepiteElAnterior() = assertEquals(listOf("T13", "T14", "T15", "T16", "T17"), conLasDos(ranmaTmdb))

    /** Si falta el capítulo que iba en el hueco no se adivina: queda el de la base. */
    @Test fun sinCertezaQuedaLaBase() = assertEquals(listOf("T13", "T14", "K15", "T16", "T17"), conLasDos(ranmaTmdb.filter { it.number != 15 }))

    /** En la punta no hay vecino de los dos lados. */
    @Test fun enLaPuntaNoSeRepite() {
        val t = conLasDos(ranmaTmdb.map { if (it.number == 17) it.copy(airDate = "1989-08-20") else it })
        assertEquals(t.size, t.distinct().size)
        assertEquals(listOf("T13", "T14", "T15", "T16", "K17"), t)
    }

    @Test fun cadaTemporadaEnSuOrden() {
        assertEquals((13..17).toList(), EpisodeComposer.enOrden(porFecha(ranmaTmdb)) { it.origen!! }.map { it.number })
        // Un especial intercalado queda donde estaba.
        val l = listOf(Origen(1, 1), Origen(0, 3), Origen(1, 3), Origen(1, 2))
        assertEquals(listOf(Origen(1, 1), Origen(0, 3), Origen(1, 2), Origen(1, 3)), EpisodeComposer.enOrden(l) { it })
    }

    @Test fun cuentaLosRepetidos() {
        fun e(n: Int, t: String, i: String?) = com.mochi.guide.data.Episode(n, t, "", i, null)
        val f = EpisodeComposer::repetidos
        assertEquals(1, f(listOf(e(1, "A", "a"), e(2, "B", "b"), e(3, "B", "b"))))
        assertEquals(0, f(listOf(e(1, "", "a"), e(2, "", "a"), e(3, "B", null), e(4, "B", null), e(5, "B", "c"))))
    }
}
