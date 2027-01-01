package com.mochi.guide.ui

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Mantener apretado: sobre qué temporada se actúa y qué capítulo se ofrece marcar. */
class OpcionesTest {
    private fun obra(id: Long, ep: Int? = null, total: Int? = 12, cuando: Long = 0, kind: Kind = Kind.SEASON, estado: String? = null, proximo: Int? = null) = Production(
        id = id, franchiseId = 1, kind = kind, title = "T$id", sortOrder = 0, totalEpisodes = total, relation = Relation.ORIGINAL, relatedTo = null, coverPath = null, tint = null,
        tracking = ep?.let { Tracking(Status.WATCHING, it, null, "", false, null, null, cuando) }, airingStatus = estado, nextAiringAt = proximo?.let { 1L }, nextEpisode = proximo,
    )

    @Test fun ofreceElSiguienteCapitulo() = assertEquals(4, porMarcar(obra(1, ep = 3)))
    @Test fun noOfreceMarcarLoQueNoSigues() = assertNull(porMarcar(obra(1)))
    @Test fun noOfreceMasQueElTotal() = assertNull(porMarcar(obra(1, ep = 12)))
    @Test fun noOfreceUnoQueNoSale() { assertNull(porMarcar(obra(1, ep = 4, proximo = 5))); assertEquals(4, porMarcar(obra(1, ep = 3, proximo = 5))) }
    @Test fun noOfreceMarcarAntesDelEstreno() = assertNull(porMarcar(obra(1, ep = 0, estado = "NOT_YET_RELEASED")))
    @Test fun unaPeliculaSeMarcaConSuEstado() = assertNull(porMarcar(obra(1, ep = 0, total = 1, kind = Kind.MOVIE)))

    @Test fun deUnaFranquiciaEligeLaUltimaQueTocaste() {
        assertEquals(2L, principal(listOf(obra(1, ep = 12, cuando = 5), obra(2, ep = 3, cuando = 9), obra(3)))!!.id)
        assertEquals(1L, principal(listOf(obra(1), obra(2)))!!.id)
        assertNull(principal(emptyList()))
    }

    /** Con media cabecera todavía en pantalla, se tiene que ver: antes quedaba un hueco negro. */
    @Test fun laCabeceraNoDejaMediaPantallaVacia() {
        assertEquals(1f, cabeceraVisible(0f), 0.001f); assertEquals(1f, cabeceraVisible(0.5f), 0.001f); assertEquals(0f, cabeceraVisible(0.95f), 0.001f)
    }

    @Test fun unaTemporadaLargaNoSeArmaEntera() {
        assertEquals(0 until 24, ventanaDeCapitulos(24, 5, 16))        // las normales, enteras
        assertEquals(20 until 36, ventanaDeCapitulos(167, 24, 16))     // desde un poco antes del que toca
        assertEquals(0 until 16, ventanaDeCapitulos(167, 0, 16))
        for (toca in listOf(-1, 0, 80, 165, 166)) ventanaDeCapitulos(167, toca, 16).let { v ->
            assertTrue("$toca: $v", v.first >= 0 && v.last <= 166 && v.count() <= 17 && (if (toca < 0) 166 else toca) in v)
        }
    }

    /** Todas las tarjetas que abren algo tienen sus opciones: así mantener apretado funciona igual en toda la app. */
    @Test fun todasLasTarjetasTienenOpciones() {
        val ui = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src/main/java/com/mochi/guide/ui") }.first { it.isDirectory }
        val sin = ui.listFiles()!!.filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().filter { "tarjetaClic(source" in it && "Opciones.abrir" !in it && "onLargo" !in it }.map { "${f.name}: ${it.trim().take(100)}" }
        }
        assertTrue(sin.joinToString("\n"), sin.isEmpty())
    }

    /** Acercada, la imagen no se pierde de vista; sin portada propia se ve la de la franquicia, y sin ninguna no se ofrece. */
    @Test fun laImagenEnGrande() {
        assertEquals(0f, topeVisor(1000, 1f), 0f); assertEquals(750f, topeVisor(1000, 2.5f), 0.01f)
        assertNull(Visor.de(obra(1), null))
        Visor.de(obra(1).copy(coverPath = "/x.webp"), null)!!()
        assertEquals("/x.webp", Visor.imagen!!.ruta); assertEquals("T1", Visor.imagen!!.nombre)
        Visor.imagen = null
    }
}
