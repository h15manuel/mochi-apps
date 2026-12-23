package com.mochi.guide.ui

import com.mochi.guide.domain.SePuedeVer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FichaTituloTest {
    private val tres = listOf(1 to 7, 2 to 13, 3 to 10)

    @Test fun sinHaberVistoNadaParteEnLaPrimera() = assertEquals(1, temporadaInicial(tres, null, emptySet()))
    @Test fun vuelveALaTemporadaQueIbasViendo() = assertEquals(2, temporadaInicial(tres, 2 to 5, setOf("2x5")))
    @Test fun terminadaUnaTemporadaAbreLaQueSigue() = assertEquals(3, temporadaInicial(tres, 2 to 13, setOf("2x13")))
    @Test fun elUltimoSinTerminarNoSalta() = assertEquals(2, temporadaInicial(tres, 2 to 13, emptySet()))
    @Test fun terminadaTodaQuedaEnLaUltima() = assertEquals(3, temporadaInicial(tres, 3 to 10, setOf("3x10")))
    @Test fun unaTemporadaQueYaNoEstaVuelveALaPrimera() = assertEquals(1, temporadaInicial(tres, 9 to 1, emptySet()))
    @Test fun sinTemporadasNoHayCual() = assertNull(temporadaInicial(emptyList(), 1 to 1, emptySet()))

    @Test fun loQueNoSaleNoLlevaBoton() {
        assertEquals(SePuedeVer.NoSale("2027-05-01"), sePuedeVer("2027-05-01", "2026-12-23"))
        assertEquals(SePuedeVer.Si, sePuedeVer("2026-12-23", "2026-12-23"))
        assertEquals(SePuedeVer.Si, sePuedeVer(null, "2026-12-23"))
        assertEquals(SePuedeVer.Si, sePuedeVer("", "2026-12-23"))
    }

    // «a…» = anime
    private val lista = listOf("aNaruto", "Los Vengadores")
    private fun ver(porId: Boolean = false, hay: Boolean = false, buscando: Boolean = false) = sinAnimeRepetido(lista, porId, hay, buscando) { it.startsWith("a") }

    @Test fun elAnimeNoSeRepite() = assertEquals(listOf("Los Vengadores"), ver(hay = true))
    @Test fun mientrasAniListRespondeNoAparece() = assertEquals(listOf("Los Vengadores"), ver(buscando = true))
    @Test fun siAniListNoEncontroNadaSeMuestra() = assertEquals(lista, ver())
    @Test fun buscadoPorIdSiempreSeMuestra() = assertEquals(lista, ver(porId = true, hay = true))
}
