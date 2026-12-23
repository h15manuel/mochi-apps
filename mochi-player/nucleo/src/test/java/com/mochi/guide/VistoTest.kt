package com.mochi.guide

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Part
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import com.mochi.guide.domain.Reproducido
import com.mochi.guide.domain.Visto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VistoTest {
    private val min = 60_000L
    private val dur = 24 * min

    private fun serie(id: Long, total: Int?, vararg partes: Pair<Int, Int?>) = Production(
        id = id, franchiseId = 1, kind = Kind.SEASON, title = "T$id", sortOrder = 1, totalEpisodes = total,
        relation = Relation.ORIGINAL, relatedTo = null, coverPath = null, tint = null, tracking = null,
        parts = partes.map { Part(it.first, "P", null, it.second, null) },
    )
    private fun visto(ep: Int, s: Status = Status.WATCHING) = Tracking(s, ep, 9, "nota", true, 5L, null, 10L)

    // ── terminado ──
    @Test fun llegarAlEndingMarca() = assertTrue(Visto.terminado(21 * min, dur, 21 * min, 20 * min))
    @Test fun antesDelEndingNoMarca() = assertFalse(Visto.terminado(20 * min, dur, 21 * min, 20 * min))
    @Test fun sinEndingMarcaAlNoventa() {
        assertFalse(Visto.terminado(21 * min, dur, null, 21 * min))
        assertTrue(Visto.terminado(22 * min, dur, null, 21 * min))
    }
    @Test fun adelantarHastaElFinalNoMarca() = assertFalse(Visto.terminado(23 * min, dur, 21 * min, 3 * min))
    @Test fun endingMuyTempranoSeIgnora() = assertFalse(Visto.terminado(13 * min, dur, 2 * min, 13 * min))
    @Test fun enVivoNuncaMarca() {
        assertFalse(Visto.terminado(50 * min, 0, null, 50 * min))
        assertFalse(Visto.terminado(50 * min, -1, null, 50 * min))
    }

    // ── ubicar ──
    @Test fun temporadaSimple() =
        assertEquals(Visto.Donde(7, 3), Visto.ubicar(listOf(serie(7, 12)), listOf(Visto.Vinculo(7, 0, 100)), 100, 3.0))
    @Test fun segundaParteSumaLaPrimera() {
        val p = serie(7, 25, 11 to 12, 22 to 13)
        val v = listOf(Visto.Vinculo(7, 11, 100), Visto.Vinculo(7, 22, 200))
        assertEquals(Visto.Donde(7, 3), Visto.ubicar(listOf(p), v, 100, 3.0))
        assertEquals(Visto.Donde(7, 15), Visto.ubicar(listOf(p), v, 200, 3.0))
    }
    @Test fun parteAnteriorSinCantidadNoMarca() =
        assertNull(Visto.ubicar(listOf(serie(7, null, 11 to null, 22 to 13)), listOf(Visto.Vinculo(7, 22, 200)), 200, 3.0))
    @Test fun temporadaPartidaSinSaberLaParteNoMarca() =
        assertNull(Visto.ubicar(listOf(serie(7, 25, 11 to 12, 22 to 13)), listOf(Visto.Vinculo(7, 0, 100)), 100, 3.0))
    @Test fun numeroFueraDeLaTemporadaNoMarca() =
        assertNull(Visto.ubicar(listOf(serie(7, 12)), listOf(Visto.Vinculo(7, 0, 100)), 100, 13.0))
    @Test fun sinVinculoOAmbiguoNoMarca() {
        val dos = listOf(serie(7, 12), serie(8, 12))
        assertNull(Visto.ubicar(dos, emptyList(), 100, 1.0))
        assertNull(Visto.ubicar(dos, listOf(Visto.Vinculo(7, 0, 100), Visto.Vinculo(8, 0, 100)), 100, 1.0))
        assertNull(Visto.ubicar(dos, listOf(Visto.Vinculo(7, 0, 0)), 0, 1.0))
    }
    @Test fun capitulosEspecialesNoMarcan() {
        val v = listOf(Visto.Vinculo(7, 0, 100))
        assertNull(Visto.ubicar(listOf(serie(7, 12)), v, 100, 6.5))
        assertNull(Visto.ubicar(listOf(serie(7, 12)), v, 100, 0.0))
    }
    @Test fun enEmisionSinTotalMarca() =
        assertEquals(Visto.Donde(7, 1100), Visto.ubicar(listOf(serie(7, null)), listOf(Visto.Vinculo(7, 0, 21)), 21, 1100.0))

    // ── subir ──
    @Test fun soloSube() {
        assertNull(Visto.subir(visto(5), 5, 12, 99))
        assertNull(Visto.subir(visto(5), 4, 12, 99))
        assertNull(Visto.subir(visto(12, Status.COMPLETED), 3, 12, 99))
        assertEquals(6, Visto.subir(visto(5), 6, 12, 99)!!.episode)
    }
    @Test fun subirConservaNotaFavoritoEInicio() {
        val t = Visto.subir(visto(5), 6, 12, 99)!!
        assertEquals(9, t.score); assertEquals("nota", t.notes); assertTrue(t.favorite); assertEquals(5L, t.startedAt)
    }
    @Test fun ultimoCapituloCompleta() {
        val t = Visto.subir(visto(11), 12, 12, 99)!!
        assertEquals(Status.COMPLETED, t.status); assertEquals(99L, t.finishedAt)
    }

    // ── Reproducido ──
    @Test fun sumaLoQueSeVe() {
        val r = Reproducido()
        for (i in 0..60) r.avance(i * 1000L, i * 1000L, true, 1f)
        assertEquals(60_000L, r.acumuladoMs)
    }
    @Test fun losSaltosNoSuman() {
        val r = Reproducido()
        r.avance(0, 0, true, 1f); r.avance(1000, 1000, true, 1f)
        r.avance(20 * min, 2000, true, 1f)   // adelantó
        r.avance(20 * min + 1000, 3000, true, 1f)
        r.avance(5 * min, 4000, true, 1f)    // retrocedió
        r.avance(5 * min + 1000, 5000, true, 1f)
        assertEquals(3000L, r.acumuladoMs)
    }
    @Test fun enPausaNoSumaNiCuentaElSaltoAlVolver() {
        val r = Reproducido()
        r.avance(0, 0, true, 1f); r.avance(1000, 1000, true, 1f)
        r.avance(1000, 2000, false, 1f)
        r.avance(10 * min, 700_000, true, 1f); r.avance(10 * min + 1000, 701_000, true, 1f)
        assertEquals(2000L, r.acumuladoMs)
    }
    @Test fun aDobleVelocidadSumaElContenido() {
        val r = Reproducido()
        for (i in 0..30) r.avance(i * 2000L, i * 1000L, true, 2f)
        assertEquals(60_000L, r.acumuladoMs)
    }
    @Test fun sigueDesdeLoGuardado() {
        val r = Reproducido(10 * min)
        r.avance(0, 0, true, 1f); r.avance(1000, 1000, true, 1f)
        assertEquals(10 * min + 1000, r.acumuladoMs)
        assertEquals(0L, Reproducido(-5).acumuladoMs)
    }
}
