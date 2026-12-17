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

    @Test fun lasTandasSeSumanSinRepetir() {
        val una = Tandas<String>("batman").mas(listOf("a", "b"), true) { it }
        assertEquals(Tandas("batman", listOf("a", "b"), 1, true), una)
        assertEquals(Tandas("batman", listOf("a", "b", "c"), 2, false), una.mas(listOf("b", "c"), false) { it })
        // Una tanda vacía (eran personas) no corta la búsqueda
        assertEquals(Tandas("batman", listOf("a", "b"), 2, true), una.mas(emptyList(), true) { it })
    }

    @Test fun columnasDeExplorar() {
        assertEquals(listOf(1, 2, 3), (1..3).map { columnas(it, false) })
        assertEquals(listOf(2, 5, 7), (1..3).map { columnas(it, true) })
    }

    @Test fun elMotivoEsCortoYSinClaves() {
        assertEquals("Clave rechazada", motivoDe(com.mochi.guide.net.SourceException("TMDB rechazó la clave")))
        assertEquals("Falta la clave", motivoDe(com.mochi.guide.net.SourceException("Falta la clave")))
        assertEquals("Error 503", motivoDe(com.mochi.guide.net.SourceException("Kitsu respondió 503")))
        assertEquals("Pide esperar un minuto", motivoDe(com.mochi.guide.net.Http.RateLimited(60)))
        assertEquals("Sin conexión", motivoDe(java.net.UnknownHostException("api.ejemplo?api_key=x")))
        assertEquals("No responde", motivoDe(java.net.SocketTimeoutException("https://x?api_key=y")))
    }
}
