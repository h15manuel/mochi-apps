package com.mochi.guide

import com.mochi.guide.domain.AvisoEnApp
import org.junit.Assert.assertEquals
import org.junit.Test

class AvisoEnAppTest {
    private fun a(ep: Int, enlace: String = "https://animeav1.com/media/frieren/$ep", t: Long = 1000) =
        AvisoEnApp(5, 2, ep, "Frieren\tcon\ttabs", "Temporada 2", enlace, t)

    @Test fun seGuardaYSeLee() {
        val l = listOf(a(8), a(9, ""))
        val leido = AvisoEnApp.leer(AvisoEnApp.codificar(l))
        assertEquals(2, leido.size)
        assertEquals("Frieren con tabs", leido[0].titulo)   // los tabs no rompen el formato
        assertEquals("", leido[1].enlace)
    }

    @Test fun soloEnlacesDeAnimeAv1() =
        assertEquals(0, AvisoEnApp.leer("5\t2\t8\tX\tY\thttps://otro.sitio/x\t1").size)

    @Test fun elMismoCapituloNoSeRepite() {
        val l = AvisoEnApp.sumar(AvisoEnApp.sumar(emptyList(), a(8, "")), a(8))
        assertEquals(1, l.size)
        assertEquals("https://animeav1.com/media/frieren/8", l[0].enlace)
    }

    @Test fun comoMaximoOcho() {
        var l = emptyList<AvisoEnApp>()
        for (ep in 1..12) l = AvisoEnApp.sumar(l, a(ep))
        assertEquals(8, l.size)
        assertEquals(12, l.last().episodio)
    }

    @Test fun seVanLoVistoYLoViejo() {
        val l = listOf(a(8, t = 0), a(9, t = 8L * 24 * 3_600_000))
        val ahora = 8L * 24 * 3_600_000 + 1
        assertEquals(listOf(9), AvisoEnApp.vigentes(l, ahora) { _, _ -> true }.map { it.episodio })
        assertEquals(0, AvisoEnApp.vigentes(l, ahora) { _, ep -> ep > 9 }.size)
    }
}
