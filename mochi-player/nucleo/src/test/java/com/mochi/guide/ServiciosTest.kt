package com.mochi.guide

import com.mochi.guide.domain.Servicios
import org.junit.Assert.assertEquals
import org.junit.Test

class ServiciosTest {
    @Test fun soloDondeEstaDeVerdad() {
        val p = listOf(
            "Crunchyroll" to "Suscripción",
            "Crunchyroll Amazon Channel" to "Suscripción",
            "Netflix" to "Suscripción",
            "Apple TV" to "Arriendo",
            "Google Play Movies" to "Compra",
        )
        assertEquals(listOf("crunchyroll", "netflix"), Servicios.disponibles(p).map { it.id })
        assertEquals(listOf("netflix"), Servicios.disponibles(p, setOf("crunchyroll")).map { it.id })
    }

    @Test fun arriendoOCompraNoCuentan() {
        assertEquals(emptyList<String>(), Servicios.disponibles(listOf("Netflix" to "Compra")).map { it.id })
    }

    @Test fun busquedaConEspacios() {
        val s = Servicios.TODOS.first { it.id == "netflix" }
        assertEquals("https://www.netflix.com/search?q=SPY%C3%97FAMILY%20Season%203", s.urlBusqueda("SPY×FAMILY Season 3"))
    }
}
