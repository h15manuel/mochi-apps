package com.mochi.guide

import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import com.mochi.guide.domain.Unir
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnirTest {
    private fun t(s: Status, ep: Int, upd: Long = 1, ini: Long? = null, fin: Long? = null) = Tracking(s, ep, null, "", false, ini, fin, upd)

    @Test fun sinFilasNoHayNada() = assertNull(Unir.progreso(listOf(12, 13), emptyList()))

    @Test fun primeraTerminadaYSegundaEnCurso() {
        val r = Unir.progreso(listOf(12, 13), listOf(Unir.Fila(0, t(Status.COMPLETED, 12), false), Unir.Fila(1, t(Status.WATCHING, 4), false)))!!
        assertEquals(16, r.episode); assertEquals(Status.WATCHING, r.status)
    }

    @Test fun soloLaSegundaNoSePierde() {
        // Antes: el bucle cortaba en la parte 1 sin fila, no escribía nada y borraba la parte 2.
        val r = Unir.progreso(listOf(12, 13), listOf(Unir.Fila(1, t(Status.WATCHING, 3), false)))!!
        assertEquals(15, r.episode); assertEquals(Status.WATCHING, r.status)
    }

    @Test fun soloLaSegundaSinTotalDeLaPrimera() {
        val r = Unir.progreso(listOf(null, 13), listOf(Unir.Fila(1, t(Status.WATCHING, 3), false)))!!
        assertEquals(3, r.episode) // no se puede sumar: queda lo seguro
    }

    @Test fun temporadaYaUnidaMasParteNueva() {
        // Antes: la fila unida (25) se contaba como si fuera la parte 1 de 12 y quedaba en 12.
        val r = Unir.progreso(listOf(12, 13, 12), listOf(Unir.Fila(0, t(Status.COMPLETED, 25, fin = 9), true)))!!
        assertEquals(25, r.episode); assertEquals(Status.WATCHING, r.status)
    }

    @Test fun yaUnidaTerminadaSigueTerminada() {
        val r = Unir.progreso(listOf(12, 13), listOf(Unir.Fila(0, t(Status.COMPLETED, 25, fin = 9), true)))!!
        assertEquals(25, r.episode); assertEquals(Status.COMPLETED, r.status); assertEquals(9L, r.finishedAt)
    }

    @Test fun todasTerminadas() {
        val r = Unir.progreso(listOf(12, 13), listOf(
            Unir.Fila(0, t(Status.COMPLETED, 12, upd = 5, ini = 1, fin = 2), false),
            Unir.Fila(1, t(Status.COMPLETED, 13, upd = 8, ini = 3, fin = 7), false),
        ))!!
        assertEquals(25, r.episode); assertEquals(Status.COMPLETED, r.status)
        assertEquals(1L, r.startedAt); assertEquals(7L, r.finishedAt); assertEquals(8L, r.updatedAt)
    }

    @Test fun enPausaSeRespeta() {
        val r = Unir.progreso(listOf(12, 13), listOf(Unir.Fila(0, t(Status.PAUSED, 5), false)))!!
        assertEquals(5, r.episode); assertEquals(Status.PAUSED, r.status)
    }

    @Test fun parteSiguienteSinEmpezarNoInventaVistos() {
        val r = Unir.progreso(listOf(12, 13), listOf(Unir.Fila(0, t(Status.WATCHING, 5), false), Unir.Fila(1, t(Status.PENDING, 0), false)))!!
        assertEquals(5, r.episode); assertEquals(Status.WATCHING, r.status)
    }

    @Test fun soloLaSegundaPendiente() {
        val r = Unir.progreso(listOf(12, 13), listOf(Unir.Fila(1, t(Status.PENDING, 0), false)))!!
        assertEquals(0, r.episode); assertEquals(Status.PENDING, r.status)
    }

    @Test fun ganaLoMasAvanzado() {
        val r = Unir.progreso(listOf(12, 13), listOf(Unir.Fila(0, t(Status.WATCHING, 7), false), Unir.Fila(1, t(Status.WATCHING, 2), false)))!!
        assertEquals(14, r.episode)
    }
}
