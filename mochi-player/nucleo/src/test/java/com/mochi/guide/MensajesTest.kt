package com.mochi.guide

import com.mochi.guide.domain.Mensajes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MensajesTest {
    @Test fun sinCodigosNiNombresTecnicos() {
        listOf("AniList respondió 503", "Kitsu respondió 500", "AniList: Internal error", "AniList no devolvió datos").forEach {
            val m = Mensajes.amable(it)
            assertFalse(m, m.contains("AniList") || m.contains("Kitsu") || m.any { c -> c.isDigit() })
        }
    }

    @Test fun casosConocidos() {
        assertEquals("No encontré ese anime 🤔", Mensajes.amable("AniList no encontró esa obra"))
        assertEquals("Parece que no hay conexión 📡 Prueba de nuevo en un ratito.", Mensajes.amable("sin conexión (se reintenta en unos minutos)"))
        assertEquals("Mensaje propio", Mensajes.amable("Mensaje propio"))
    }
}
