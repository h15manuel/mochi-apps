package com.mochi.guide.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FichaAv1Test {
    private val cinco = listOf("1", "2", "3", "4", "5")

    @Test fun sinVerNadaOfreceElPrimero() = assertEquals("1" to "Reproducir ep. 1", elQueToca(cinco, emptySet(), null))

    @Test fun loQueQuedoAMediasVaPrimero() = assertEquals("3" to "Seguir ep. 3", elQueToca(cinco, setOf("1", "2"), "3"))

    @Test fun ofreceElQueSigueAlUltimoVisto() = assertEquals("4" to "Reproducir ep. 4", elQueToca(cinco, setOf("1", "3"), null))

    @Test fun conTodoVistoOfreceElUltimoOtraVez() = assertEquals("5" to "Ver de nuevo el 5", elQueToca(cinco, cinco.toSet(), null))

    @Test fun losEspecialesConDecimalesTambienCuentan() = assertEquals("6.5" to "Reproducir ep. 6.5", elQueToca(listOf("6", "6.5", "7"), setOf("6"), null))

    @Test fun unCapituloQueYaNoEstaNoSeOfrece() = assertEquals("1" to "Reproducir ep. 1", elQueToca(cinco, emptySet(), "9"))

    @Test fun sinCapitulosNoHayBoton() = assertNull(elQueToca(emptyList(), emptySet(), null))

    @Test fun atrasNoDaVueltasEnCirculo() {
        val a = Destinos.ficha(1); val b = Destinos.ficha(2)
        assertEquals(listOf(b, a), Destinos.apilar(listOf(a, b), a))
        assertEquals(listOf(a, b), Destinos.apilar(listOf(a), b))
    }
}
