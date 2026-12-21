package com.mochi.guide

import com.mochi.guide.domain.Espera
import com.mochi.guide.domain.Espera.HORA
import com.mochi.guide.domain.Espera.MIN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EsperaTest {
    private val salio = 1_000_000_000L

    @Test fun lasPrimerasSeisHorasCadaMediaHora() {
        assertEquals(salio + 30 * MIN, Espera.proxima(salio, salio))
        assertEquals(salio + 5 * HORA + 59 * MIN + 30 * MIN, Espera.proxima(salio, salio + 5 * HORA + 59 * MIN))
    }

    @Test fun despuesCadaTresHoras() = assertEquals(salio + 9 * HORA, Espera.proxima(salio, salio + 6 * HORA))

    @Test fun noPasaDeLas48Horas() {
        assertEquals(salio + 48 * HORA, Espera.proxima(salio, salio + 47 * HORA))
        assertNull(Espera.proxima(salio, salio + 48 * HORA))
    }

    @Test fun seGuardaYSeLee() {
        val l = listOf(Espera.Pendiente(5, 8, salio, salio + 1), Espera.Pendiente(7, 1, salio, salio + 2))
        assertEquals(l, Espera.leer(Espera.codificar(l)))
    }

    @Test fun loRaroSeIgnora() {
        assertEquals(emptyList<Espera.Pendiente>(), Espera.leer(null))
        assertEquals(1, Espera.leer("5|8|1|2\nbasura\n1|0|1|2\n5|8|3|4\n|||").size)   // sin repetir, sin episodio 0
    }

    @Test fun sumarNoRepite() {
        val l = Espera.sumar(emptyList(), 5, 8, salio, salio)
        assertEquals(l, Espera.sumar(l, 5, 8, salio, salio + 99))
        assertEquals(2, Espera.sumar(l, 5, 9, salio, salio).size)
    }

    @Test fun guardaComoMaximoSesenta() {
        val l = (1..80).map { Espera.Pendiente(it.toLong(), 1, salio, salio) }
        assertEquals(60, Espera.leer(Espera.codificar(l)).size)
        assertEquals(80L, Espera.leer(Espera.codificar(l)).last().produccion)
    }

    @Test fun loDudosoSeRecuerda() {
        val l = listOf(Espera.Pendiente(5, 8, salio, salio + 1, dudoso = true))
        assertEquals(l, Espera.leer(Espera.codificar(l)))
        assertEquals(0, Espera.leer("5|8|1|2|x").size)
    }

    @Test fun anotarLoQueVaASalir() {
        val l = Espera.anotar(emptyList(), 5, 9, salio + HORA, salio)
        assertEquals(salio + HORA, l.single().proxima)   // se mira a la hora en que sale
        val atrasado = Espera.anotar(l, 5, 9, salio + 2 * HORA, salio)
        assertEquals(salio + 2 * HORA, atrasado.single().salio)
        // si ya salió, no se toca: sigue su espera
        assertEquals(atrasado, Espera.anotar(atrasado, 5, 9, salio + 5 * HORA, salio + 3 * HORA))
    }
}
