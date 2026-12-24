package com.mochi.guide

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Part
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import com.mochi.guide.domain.Marcar
import com.mochi.guide.domain.Marcar.Decision
import com.mochi.guide.domain.Marcar.Origen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarcarTest {
    private val ahora = 1_000_000_000L   // ms
    private fun t(ep: Int, s: Status = Status.WATCHING) = Tracking(s, ep, 8, "linda", true, 5L, null, 10L)
    private fun p(t: Tracking?, total: Int? = 12, estado: String? = "FINISHED", prox: Int? = null, alas: Long? = null, partes: Int = 1) = Production(
        id = 1, franchiseId = 1, kind = Kind.SEASON, title = "X", sortOrder = 1, totalEpisodes = total, relation = Relation.ORIGINAL,
        relatedTo = null, coverPath = null, tint = null, tracking = t, airingStatus = estado, nextEpisode = prox, nextAiringAt = alas,
        parts = List(partes) { Part(it + 1, "P", null, 6, null) },
    )
    private fun guardado(d: Decision) = (d as Decision.Guardar).nuevo!!

    @Test fun subeYNuncaBaja() {
        assertEquals(6, guardado(Marcar.subir(p(t(5)), 6, Origen.AUTOMATICO, false, ahora)).episode)
        assertEquals(Decision.SinCambio, Marcar.subir(p(t(5)), 5, Origen.USUARIO, false, ahora))
        assertEquals(Decision.SinCambio, Marcar.subir(p(t(5)), 2, Origen.IA, false, ahora))
    }
    @Test fun fueraDeLaBibliotecaAgregaTuToqueOLoQueVisteEntero() {
        assertEquals(Decision.NoEnBiblioteca, Marcar.subir(p(null), 1, Origen.IA, true, ahora))
        assertEquals(Decision.NoEnBiblioteca, Marcar.subir(p(null), 1, Origen.AUTOMATICO, false, ahora))
        val solo = guardado(Marcar.subir(p(null), 2, Origen.AUTOMATICO, true, ahora))
        assertEquals(2, solo.episode); assertEquals(Status.WATCHING, solo.status)
        assertEquals(Decision.NoEnBiblioteca, Marcar.subir(p(null), 1, Origen.USUARIO, false, ahora))
        val n = guardado(Marcar.subir(p(null), 3, Origen.USUARIO, true, ahora))
        assertEquals(3, n.episode); assertEquals(Status.WATCHING, n.status)
    }
    @Test fun terminadaNoVuelveSolaAViendo() {
        assertEquals(Decision.SinCambio, Marcar.subir(p(t(12, Status.COMPLETED), total = null), 13, Origen.AUTOMATICO, false, ahora))
        assertEquals(Decision.SinCambio, Marcar.subir(p(t(12, Status.COMPLETED), total = null), 13, Origen.IA, false, ahora))
    }
    @Test fun llegarAlTotalCompleta() {
        val n = guardado(Marcar.subir(p(t(11)), 12, Origen.AUTOMATICO, false, ahora))
        assertEquals(Status.COMPLETED, n.status); assertEquals(ahora, n.finishedAt)
    }
    @Test fun sobreElTotal() {
        assertEquals(Decision.SinDato, Marcar.subir(p(t(5)), 13, Origen.AUTOMATICO, false, ahora))
        assertEquals(12, guardado(Marcar.subir(p(t(5)), 40, Origen.USUARIO, false, ahora)).episode)
    }
    @Test fun loQueNoSaleNoSeMarca() {
        val futuro = ahora / 1000 + 3600
        assertTrue(Marcar.subir(p(t(5), estado = "RELEASING", prox = 6, alas = futuro), 6, Origen.USUARIO, false, ahora) is Decision.NoSalio)
        assertTrue(Marcar.subir(p(t(0), estado = "NOT_YET_RELEASED"), 1, Origen.USUARIO, false, ahora) is Decision.NoSalio)
        // Ya pasó la hora: la fuente viene atrasada, se permite.
        assertEquals(6, guardado(Marcar.subir(p(t(5), estado = "RELEASING", prox = 6, alas = ahora / 1000 - 60), 6, Origen.USUARIO, false, ahora)).episode)
        // Con partes ya emitidas, «sin estrenar» no bloquea.
        assertEquals(1, guardado(Marcar.subir(p(t(0), estado = "NOT_YET_RELEASED", partes = 2), 1, Origen.USUARIO, false, ahora)).episode)
    }
    @Test fun subirConservaTuOpinion() {
        val n = guardado(Marcar.subir(p(t(5)), 6, Origen.AUTOMATICO, false, ahora))
        assertEquals(8, n.score); assertEquals("linda", n.notes); assertTrue(n.favorite); assertEquals(5L, n.startedAt)
    }
    @Test fun corregirBajaYDesdeTerminadaVuelveAViendo() {
        val n = guardado(Marcar.corregir(p(t(12, Status.COMPLETED)), 10, ahora))
        assertEquals(10, n.episode); assertEquals(Status.WATCHING, n.status); assertNull(n.finishedAt)
        assertEquals(Decision.SinCambio, Marcar.corregir(p(t(4)), 4, ahora))
        assertEquals(0, guardado(Marcar.corregir(p(t(4)), -3, ahora)).episode)
    }
    @Test fun losBotonesUsanLoGuardado() {
        assertEquals(6, guardado(Marcar.paso(p(t(5)), +1, ahora)).episode)
        assertEquals(4, guardado(Marcar.paso(p(t(5)), -1, ahora)).episode)
        assertEquals(Decision.SinCambio, Marcar.paso(p(t(0)), -1, ahora))
        assertEquals(Decision.SinCambio, Marcar.paso(p(t(12, Status.COMPLETED)), +1, ahora))
        assertEquals(Decision.NoEnBiblioteca, Marcar.paso(p(null), +1, ahora))
    }
    @Test fun verViendoNoTocaLoTerminado() {
        assertEquals(Decision.SinCambio, Marcar.verViendo(p(t(12, Status.COMPLETED)), ahora))
        assertEquals(Decision.SinCambio, Marcar.verViendo(p(t(3)), ahora))
        assertEquals(Status.WATCHING, guardado(Marcar.verViendo(p(t(0, Status.PENDING)), ahora)).status)
        assertEquals(Status.WATCHING, guardado(Marcar.verViendo(p(null), ahora)).status)
    }
    @Test fun estadoYAgregarYQuitar() {
        assertEquals(Decision.SinCambio, Marcar.estado(p(t(3)), Status.WATCHING, ahora))
        assertEquals(Status.PAUSED, guardado(Marcar.estado(p(t(3)), Status.PAUSED, ahora)).status)
        assertEquals(Status.PENDING, guardado(Marcar.agregar(p(null), ahora)).status)
        assertEquals(Decision.SinCambio, Marcar.agregar(p(t(3)), ahora))
        assertEquals(Decision.Guardar(null), Marcar.quitar(p(t(3))))
        assertEquals(Decision.SinCambio, Marcar.quitar(p(null)))
    }
    @Test fun opinarNoTocaElProgresoNiLaFecha() {
        val n = guardado(Marcar.opinar(p(t(3)), 10, false, "  wow  "))
        assertEquals(3, n.episode); assertEquals(10L, n.updatedAt); assertEquals("wow", n.notes); assertEquals(10, n.score)
        assertNull(guardado(Marcar.opinar(p(t(3)), 0, true, "")).score)
        assertEquals(Decision.SinCambio, Marcar.opinar(p(t(3)), 8, true, "linda"))
    }
}
