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

    @Test fun endingAntesDelSetentaYCincoSeIgnora() = assertFalse(Visto.terminado(17 * min, dur, 17 * min, 17 * min))

    // ── paso ──
    @Test fun elSiguienteSeMarcaYSiSaltasSePregunta() {
        assertEquals(Visto.Paso.MARCAR, Visto.paso(3, 4))
        assertEquals(Visto.Paso.PREGUNTAR, Visto.paso(3, 8))
        assertEquals(Visto.Paso.NADA, Visto.paso(3, 3))
        assertEquals(Visto.Paso.NADA, Visto.paso(3, 1))
        assertEquals(Visto.Paso.MARCAR, Visto.paso(0, 1))
        // Sin cuenta previa (empezó en otra parte) cuenta igual, y los del medio vistos en el reproductor no son un salto.
        assertEquals(Visto.Paso.MARCAR, Visto.paso(0, 14))
        assertEquals(Visto.Paso.MARCAR, Visto.paso(3, 8, setOf(4, 5, 6, 7, 8)))
        assertEquals(Visto.Paso.PREGUNTAR, Visto.paso(3, 8, setOf(4, 5, 7, 8)))
    }

    // ── Reproducido ──
    @Test fun sumaLoQueSeVe() {
        val r = Reproducido()
        for (i in 0..60) r.avance(i * 1000L, i * 1000L, true, 1f)
        assertEquals(60_000L, r.vistoMs)
    }
    @Test fun losSaltosNoSuman() {
        val r = Reproducido()
        r.avance(0, 0, true, 1f); r.avance(1000, 1000, true, 1f)
        r.avance(20 * min, 2000, true, 1f)   // adelantó
        r.avance(20 * min + 1000, 3000, true, 1f)
        r.avance(5 * min, 4000, true, 1f)    // retrocedió
        r.avance(5 * min + 1000, 5000, true, 1f)
        assertEquals(3000L, r.vistoMs)
    }
    @Test fun verDosVecesLoMismoNoSuma() {
        val r = Reproducido()
        for (i in 0..30) r.avance(i * 1000L, i * 1000L, true, 1f)
        r.avance(0, 31_000, true, 1f)        // volvió al principio
        for (i in 1..30) r.avance(i * 1000L, 31_000 + i * 1000L, true, 1f)
        assertEquals(30_000L, r.vistoMs)
    }
    @Test fun enPausaNoSumaNiCuentaElSaltoAlVolver() {
        val r = Reproducido()
        r.avance(0, 0, true, 1f); r.avance(1000, 1000, true, 1f)
        r.avance(1000, 2000, false, 1f)
        r.avance(10 * min, 700_000, true, 1f); r.avance(10 * min + 1000, 701_000, true, 1f)
        assertEquals(2000L, r.vistoMs)
    }
    @Test fun aDobleVelocidadSumaElContenido() {
        val r = Reproducido()
        for (i in 0..30) r.avance(i * 2000L, i * 1000L, true, 2f)
        assertEquals(60_000L, r.vistoMs)
    }
    @Test fun sigueDesdeLoGuardado() {
        val r = Reproducido("0-600000")
        r.avance(0, 0, true, 1f); r.avance(1000, 1000, true, 1f)
        assertEquals(600_000L, r.vistoMs)
        r.avance(700_000, 2000, true, 1f); r.avance(701_000, 3000, true, 1f)
        assertEquals("0-600000,700000-701000", r.texto())
        assertEquals(601_000L, Reproducido(r.texto()).vistoMs)
    }
    @Test fun loGuardadoDanadoSeIgnora() {
        assertEquals(0L, Reproducido("x,5-2,-3-9,7").vistoMs)
        assertEquals(10L, Reproducido("0-10,basura").vistoMs)
    }
    @Test fun muchosHuecosNoCrecenSinFin() {
        val r = Reproducido()
        for (i in 0 until 200) { r.avance(i * 10_000L, i * 3000L, true, 1f); r.avance(i * 10_000L + 1000, i * 3000L + 1000, true, 1f); r.avance(0, i * 3000L + 2000, false, 1f) }
        assertTrue(r.texto().split(',').size <= 64)
        assertTrue(r.vistoMs >= 200_000L)
    }

    // ── enSitio: de tu biblioteca al capítulo en AnimeAV1 ──
    @Test fun enSitioUnaParte() {
        val p = serie(1, 12)
        assertEquals(Visto.EnSitio(100, 5), Visto.enSitio(p, listOf(Visto.Vinculo(1, 0, 100)), 5))
        assertNull(Visto.enSitio(p, listOf(Visto.Vinculo(1, 0, 100)), 13))
        assertNull(Visto.enSitio(p, emptyList(), 5))
        assertNull(Visto.enSitio(p, listOf(Visto.Vinculo(2, 0, 100)), 5)) // de otra producción
    }
    @Test fun enSitioTemporadaPartida() {
        val p = serie(1, 25, 11 to 12, 22 to 13)
        val v = listOf(Visto.Vinculo(1, 11, 100), Visto.Vinculo(1, 22, 200))
        assertEquals(Visto.EnSitio(100, 12), Visto.enSitio(p, v, 12))
        assertEquals(Visto.EnSitio(200, 1), Visto.enSitio(p, v, 13))
        assertEquals(Visto.EnSitio(200, 13), Visto.enSitio(p, v, 25))
        assertNull(Visto.enSitio(p, v, 26))
    }
    @Test fun enSitioSinTotalDeUnaParteAnterior() {
        val p = serie(1, null, 11 to null, 22 to 13)
        assertNull(Visto.enSitio(p, listOf(Visto.Vinculo(1, 11, 100), Visto.Vinculo(1, 22, 200)), 15))
    }
    @Test fun enSitioUltimaParteEnEmision() {
        val p = serie(1, null, 11 to 12, 22 to null)
        assertEquals(Visto.EnSitio(200, 3), Visto.enSitio(p, listOf(Visto.Vinculo(1, 11, 100), Visto.Vinculo(1, 22, 200)), 15))
    }
    @Test fun enSitioYUbicarSonInversos() {
        val p = serie(1, 25, 11 to 12, 22 to 13)
        val v = listOf(Visto.Vinculo(1, 11, 100), Visto.Vinculo(1, 22, 200))
        for (ep in 1..25) {
            val s = Visto.enSitio(p, v, ep)!!
            assertEquals(Visto.Donde(1, ep), Visto.ubicar(listOf(p), v, s.mal, s.numero.toDouble()))
        }
    }

    // ── continua: el sitio junta dos temporadas (Ranma ½ de 1989: 18 + 143 = 161) ──
    private val t1 = serie(1, 18).copy(airingStatus = "FINISHED")
    private val t2 = serie(2, 143).copy(airingStatus = "FINISHED", relation = Relation.SEQUEL, relatedTo = 1)
    private val ranma = listOf(t1, t2)
    private fun nums(vararg v: Visto.Vinculo): (Long) -> List<Visto.Vinculo> = { id -> v.filter { it.productionId == id } }
    private val solo1 = nums(Visto.Vinculo(1, 0, 210))

    @Test fun laSegundaSigueDespuesDeLaPrimera() {
        val c = Visto.continua(t2, ranma, solo1)
        assertEquals(Visto.Continua(210, 18, 161), c)
        assertEquals(Visto.EnSitio(210, 19), Visto.enSitio(t2, emptyList(), 1, c))
        assertEquals(Visto.EnSitio(210, 161), Visto.enSitio(t2, emptyList(), 143, c))
        assertNull(Visto.enSitio(t2, emptyList(), 144, c))
        assertNull(Visto.continua(t1, ranma, solo1))
    }
    @Test fun continuaDeVuelta() {
        val v = listOf(Visto.Vinculo(1, 0, 210))
        assertEquals(Visto.Donde(1, 18), Visto.ubicar(ranma, v, 210, 18.0, 161, solo1))
        assertEquals(Visto.Donde(2, 1), Visto.ubicar(ranma, v, 210, 19.0, 161, solo1))
        assertEquals(Visto.Donde(2, 143), Visto.ubicar(ranma, v, 210, 161.0, 0, solo1))
        assertNull(Visto.ubicar(ranma, v, 210, 162.0, 0, solo1))
        assertNull(Visto.ubicar(ranma, v, 210, 19.0, 19, solo1))   // el sitio no tiene la suma: ese 19 es otra cosa
    }
    @Test fun sinCertezaNoContinua() {
        assertNull(Visto.continua(t2, ranma, nums(Visto.Vinculo(1, 0, 210), Visto.Vinculo(2, 0, 300))))   // tiene su propio número
        assertNull(Visto.continua(t2, ranma, nums()))                                                     // la anterior tampoco lo tiene
        assertNull(Visto.continua(t2.copy(airingStatus = "RELEASING"), listOf(t1, t2), solo1))
        assertNull(Visto.continua(t2, listOf(t1.copy(totalEpisodes = null), t2), solo1))
        assertNull(Visto.continua(t2.copy(relation = Relation.ORIGINAL), ranma, solo1))
        assertNull(Visto.continua(t2.copy(kind = Kind.MOVIE), ranma, solo1))
    }
}
