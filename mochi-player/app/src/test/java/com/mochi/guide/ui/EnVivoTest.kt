package com.mochi.guide.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EnVivoTest {
    private val ahora = 1_000_000_000_000L

    @Test fun lineaDeUnaLista() {
        assertEquals("sin canales", senalDe(0, 0, 0, ahora))
        assertEquals("500 canales · señal sin revisar", senalDe(500, 500, 0, ahora))
        assertEquals("412 de 500 con señal · revisada hace 3 h", senalDe(500, 412, ahora - 3 * 3_600_000, ahora))
    }

    @Test fun dondeQuedoUnVideo() {
        assertEquals("Visto ✓", detalleDe(0, 1_440_000, terminado = true, siguiente = false))
        assertEquals("Vas en 12:05 de 24:00", detalleDe(725_000, 1_440_000, terminado = false, siguiente = false))
        assertEquals("Vas en 0:40", detalleDe(40_000, 0, terminado = false, siguiente = false))
        assertEquals("Siguiente capítulo", detalleDe(0, 0, terminado = false, siguiente = true))
        assertEquals("Desde el comienzo · dura 1:02:05", detalleDe(0, 3_725_000, terminado = false, siguiente = false))
        assertEquals("Ver otra vez", detalleDe(0, 0, terminado = false, siguiente = false))
    }
}
