package com.mochi.guide.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Airi nunca se para encima de lo elegido. */
class AiriVivaTest {
    private fun va(casa: Float, foco: ClosedFloatingPointRange<Float>?) = esquivar(casa, 100f, foco, 1000f, 20f)

    @Test fun sinNadaElegidoSeQuedaEnSuLugar() { assertEquals(300f, va(300f, null)!!, 0f); assertEquals("no se sale", 880f, va(990f, null)!!, 0f) }
    @Test fun loElegidoLejosNoLaMueve() = assertEquals(300f, va(300f, 500f..700f)!!, 0f)
    @Test fun seCorreAlLadoMasCercano() { assertEquals(400f, va(520f, 500f..700f)!!, 0f); assertEquals(700f, va(650f, 500f..700f)!!, 0f) }
    @Test fun siUnLadoNoCabeVaAlOtro() { assertEquals(300f, va(30f, 0f..300f)!!, 0f); assertEquals(600f, va(850f, 700f..1000f)!!, 0f) }
    @Test fun siNoCabeSeEsconde() = assertNull(va(500f, 60f..950f))
}
