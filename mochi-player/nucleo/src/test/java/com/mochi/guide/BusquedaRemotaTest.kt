package com.mochi.guide

import com.mochi.guide.enlace.Dispositivos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lo que otro aparato pide buscar llega limpio, en una línea y corto. */
class BusquedaRemotaTest {
    @Test fun seLimpiaYSeCorta() {
        assertEquals("Ranma ½ corazón", Dispositivos.textoDeBusqueda("  Ranma\n½\tcorazón\u200B "))
        assertEquals(100, Dispositivos.textoDeBusqueda("ñ".repeat(500))!!.length)
        assertNull(Dispositivos.textoDeBusqueda(" \n\u0007 "))
    }
}
