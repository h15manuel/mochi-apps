package com.mochi.guide

import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import com.mochi.guide.domain.PedidoIA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PedidoIATest {
    private fun f(id: Long, t: String, alt: String = "") = Franchise(id, t, alt, "", null, null, null, null, 0)
    private fun p(id: Long, orden: Int, kind: Kind = Kind.SEASON, t: Tracking? = null) = Production(
        id = id, franchiseId = 1, kind = kind, title = "T$id", sortOrder = orden, totalEpisodes = 12,
        relation = Relation.ORIGINAL, relatedTo = null, coverPath = null, tint = null, tracking = t,
    )
    private fun t(s: Status, upd: Long = 1) = Tracking(s, 3, null, "", false, null, null, upd)

    private val lista = listOf(f(1, "Spy x Family", "SPY×FAMILY, Supai Famirī"), f(2, "Kusuriya no Hitorigoto", "The Apothecary Diaries, Los diarios de la boticaria"))

    @Test fun calzaSinTildesNiMayusculas() {
        assertEquals(PedidoIA.Serie.Una(lista[1]), PedidoIA.serie(lista, listOf("los diarios de la BOTICARIA")))
        assertEquals(PedidoIA.Serie.Una(lista[0]), PedidoIA.serie(lista, listOf("Supai Famiri")))
    }

    @Test fun parecidoNoCuenta() {
        assertEquals(PedidoIA.Serie.Ninguna, PedidoIA.serie(lista, listOf("boticaria")))
        assertEquals(PedidoIA.Serie.Ninguna, PedidoIA.serie(lista, listOf("Spy")))
        assertEquals(PedidoIA.Serie.Ninguna, PedidoIA.serie(lista, emptyList()))
    }

    @Test fun dosSeriesNoSeElige() {
        val dos = lista + f(3, "Spy x Family Code White", "Spy x Family")
        assertTrue(PedidoIA.serie(dos, listOf("Spy x Family")) is PedidoIA.Serie.Varias)
    }

    @Test fun temporadaPedida() {
        val l = listOf(p(10, 2), p(11, 1), p(12, 3, Kind.MOVIE))
        assertEquals(11L, PedidoIA.produccion(l, 1)?.id)
        assertEquals(10L, PedidoIA.produccion(l, 2)?.id)
        assertNull(PedidoIA.produccion(l, 3)) // la película no es temporada
    }

    @Test fun sinTemporadaLaQueEstasViendo() {
        val l = listOf(p(10, 1, t = t(Status.COMPLETED)), p(11, 2, t = t(Status.WATCHING)))
        assertEquals(11L, PedidoIA.produccion(l, null)?.id)
    }

    @Test fun sinTemporadasYUnaSolaPeliculaEsEsa() {
        assertEquals(12L, PedidoIA.produccion(listOf(p(12, 1, Kind.MOVIE)), null)?.id)
        assertNull(PedidoIA.produccion(listOf(p(12, 1, Kind.MOVIE), p(13, 2, Kind.MOVIE)), null))
    }

    @Test fun dosTemporadasViendoHayQuePreguntar() {
        assertNull(PedidoIA.produccion(listOf(p(10, 1, t = t(Status.WATCHING)), p(11, 2, t = t(Status.WATCHING))), null))
    }

    @Test fun unaPeliculaViendoNoCuentaComoTemporada() {
        assertEquals(10L, PedidoIA.produccion(listOf(p(10, 1, t = t(Status.WATCHING)), p(12, 3, Kind.MOVIE, t = t(Status.WATCHING))), null)?.id)
    }

    @Test fun sinTemporadaYVariasHayQuePreguntar() {
        assertNull(PedidoIA.produccion(listOf(p(10, 1), p(11, 2)), null))
        assertEquals(10L, PedidoIA.produccion(listOf(p(10, 1)), null)?.id)
    }
}
