package com.mochi.guide.ui

import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import com.mochi.player.AiriCasa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** En la tele, Airi y su globo solo ocupan espacio vacío. Medidas de las pantallas de verdad, en dp de 960x540. */
class AiriLugarTest {
    private val globo = 420f to 62f
    private fun r(x: Int, y: Int, w: Int, h: Int) = Zona(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
    private fun va(duros: List<Zona>, foco: Zona? = null, paneles: List<Zona> = emptyList(), actual: Sitio? = null, g: Pair<Float, Float>? = null) =
        AiriLugar.elegir(Escena(duros, paneles, foco), 960f, 540f, 72f, actual, g)
    private fun en(x: Int, y: Int, s: Sitio?) { assertNotNull(s); assertEquals("$s", x.toFloat(), s!!.x, 10f); assertEquals("$s", y.toFloat(), s.y, 6f) }

    private val calendario = listOf(r(52, 112, 263, 51), r(52, 173, 856, 43), r(52, 378, 360, 40), r(52, 431, 152, 16), r(112, 459, 361, 81), r(547, 459, 361, 81)) +
        (0..6).map { r(52 + it * 123, 288, 117, 78) }
    private val explorar = listOf(r(52, 96, 856, 56), r(52, 168, 224, 20)) + (0..6).flatMap { listOf(r(52 + it * 123, 205, 116, 230), r(52 + it * 123, 448, 116, 92)) }

    @Test fun sinNadaAbajoALaDerecha() = en(876, 446, va(emptyList()))
    @Test fun loQueNoSeVeNoCuenta() = en(876, 446, va(listOf(r(5, 5, 0, 50), r(2000, 10, 50, 50))))
    @Test fun hoyEnCines() {
        val s = va(listOf(r(40, 221, 126, 239), r(178, 221, 126, 239), r(40, 492, 172, 40)), r(314, 218, 131, 220), g = globo)
        en(876, 446, s); assertEquals(452f to 460f, s!!.globo)
    }
    @Test fun capitulosNuevosEnInicio() = en(767, 200, va(listOf(r(504, 72, 220, 126), r(736, 72, 220, 126), r(40, 238, 158, 24), r(839, 238, 72, 24), r(40, 513, 76, 16)), r(40, 290, 880, 202)))
    @Test fun calendarioSobreLosDiasOLosFiltros() {
        en(852, 83, va(calendario, r(455, 19, 144, 48), g = globo))
        val jueves = r(422, 288, 117, 78)
        en(852, 369, va(calendario, jueves, g = globo))
        en(852, 83, va(calendario, jueves, actual = Sitio(852f, 83f, false)))   // si su lugar sigue libre, no se mueve
    }
    @Test fun explorarNoCabeEnteraYAsomaSinHablar() {
        val s = va(explorar, r(421, 201, 116, 174), g = globo)
        assertTrue("$s", s!!.asomada); assertNull(s.globo); assertEquals(164f, s.y, 1f)
    }
    @Test fun dentroDeUnaTarjetaSoloDondeEstaVacia() {
        val paneles = listOf(r(118, 113, 802, 166), r(118, 290, 802, 166), r(118, 468, 802, 72))
        val duros = listOf(113, 290).flatMap { y -> listOf(r(130, y + 12, 240, 142), r(388, y + 14, 300, 20), r(388, y + 36, 200, 16)) } + listOf(r(130, 396, 74, 48), r(210, 396, 74, 48))
        val s = va(duros, r(130, 396, 74, 48), paneles, g = globo)!!
        assertTrue("$s", s.zona.dentroDe(paneles[1]) && s.globo != null)
    }
    /** Vista en la TCL: los filtros a medio esconder le rozaban el globo y se quedaba callada todo el rato. */
    @Test fun enBibliotecaTambienPuedeHablar() {
        val duros = listOf(r(52, 88, 510, 24), r(52, 138, 65, 21), r(768, 128, 140, 40)) + (0..4).flatMap { listOf(r(52 + it * 174, 184, 160, 205), r(52 + it * 174, 400, 160, 90)) }
        val s = va(duros, r(226, 184, 160, 205), actual = Sitio(676f, 94f, false), g = 372f to 64f)
        assertNotNull("$s", s?.globo)
    }
    @Test fun sinLugarSeEsconde() = assertNull(va(listOf(r(0, 72, 960, 468))))
    @Test fun siLoElegidoLlegaASuLugarSeCorre() {
        val foco = r(820, 430, 140, 110)
        assertFalse(va(emptyList(), foco, actual = Sitio(876f, 446f, false))!!.zona.toca(foco))
    }
    @Test fun nuncaTapaNadaEnPantallasAlAzar() {
        val azar = Random(3)
        repeat(300) {
            val duros = List(azar.nextInt(16)) { r(azar.nextInt(900), azar.nextInt(520), azar.nextInt(10, 380), azar.nextInt(10, 200)) }
            val foco = duros.randomOrNull(azar)
            val s = va(duros, foco, g = globo) ?: return@repeat
            assertTrue(s.x >= 28f && s.zona.x2 <= 932.1f && s.y >= 72f && s.zona.y2 <= 540f)
            assertFalse("$s $duros", duros.any { it.toca(s.zona) })
            s.globo?.let { (x, y) -> val g = Zona(x, y, x + globo.first, y + globo.second); assertFalse(g.toca(s.zona)); assertFalse(duros.any { it.toca(g) }) }
            assertEquals("se queda", s, va(duros, foco, actual = s, g = globo))
        }
    }

    // ── de qué habla
    private fun f(id: Long, t: String) = Franchise(id = id, title = t, altTitles = "", synopsis = "", coverPath = null, tint = null, titleColor = null, logoPath = null, updatedAt = 0)
    private fun p(id: Long, f: Long, s: Status?, ep: Int, total: Int?, sale: Int? = null) = Production(
        id = id, franchiseId = f, kind = Kind.entries.first(), title = "T$id", sortOrder = 0, totalEpisodes = total, relation = Relation.entries.first(), relatedTo = null, coverPath = null, tint = null,
        tracking = s?.let { Tracking(it, ep, null, "", false, null, null, 0) }, nextEpisode = sale,
    )
    private fun Tema.dato(k: String) = datos.first { it[0] == k }[1]

    @Test fun cuentaPorDondeVas() {
        val t = temaDe(listOf("Quedan 3 min", "mao"), listOf(f(1, "MAO")), listOf(p(1, 1, Status.WATCHING, 4, 12)))!!
        assertEquals(AiriCasa.VIENDO, t.tipo); assertEquals("5", t.dato("n")); assertEquals("8", t.dato("quedan"))
    }
    @Test fun soloDiceLoSeguro() {
        val mao = listOf(f(1, "MAO"))
        assertNull("«T2» es de dos series", temaDe(listOf("T2"), listOf(f(1, "A"), f(2, "B")), listOf(p(2, 1, Status.WATCHING, 4, 12), p(2, 2, Status.WATCHING, 1, 12))))
        assertNull("no es de la biblioteca", temaDe(listOf("Otra"), mao, emptyList()))
        assertNull("al día", temaDe(mao[0], listOf(p(1, 1, Status.WATCHING, 4, 12, sale = 5))))
        assertNull("sin verla entera", temaDe(mao[0], listOf(p(1, 1, Status.COMPLETED, 12, 12), p(2, 1, null, 0, 12))))
        assertNull("sin total no se inventa", temaDe(mao[0], listOf(p(1, 1, Status.WATCHING, 4, null)))!!.dato("total"))
        assertEquals(AiriCasa.TERMINADA, temaDe(mao[0], listOf(p(1, 1, Status.COMPLETED, 12, 12)))!!.tipo)
    }
}
