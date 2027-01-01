package com.mochi.guide

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Relation
import com.mochi.guide.domain.Franchising
import com.mochi.guide.domain.SourceMedia
import com.mochi.guide.domain.SourceMedia.Edge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FranchisingTest {
    private fun m(id: Int, format: String, year: Int, vararg edges: Edge) =
        SourceMedia(id, romaji = "Obra $id", english = null, native = null, format = format, startYear = year, edges = edges.toList())

    // Franquicia de prueba: 1 (serie) → 2 (secuela) → 3 (película secuela); 4 historia paralela de 1; 9 = manga.
    private val s1 = m(1, "TV", 2013, Edge("SEQUEL", 2, true), Edge("SIDE_STORY", 4, true), Edge("ADAPTATION", 9, false))
    private val s2 = m(2, "TV", 2017, Edge("PREQUEL", 1, true), Edge("SEQUEL", 3, true))
    private val mv = m(3, "MOVIE", 2019, Edge("PREQUEL", 2, true))
    private val ova = m(4, "OVA", 2014, Edge("PARENT", 1, true))
    private val other = SourceMedia(50, "Otra serie distinta", null, null, format = "TV", startYear = 2020)
    private val all = listOf(s1, s2, mv, ova).associateBy { it.id }

    @Test fun agrupaResultadosRelacionadosYSeparaLosAjenos() {
        val groups = Franchising.group(listOf(s2, other, s1))
        assertEquals(2, groups.size)
        assertEquals(setOf(1, 2), groups.first { g -> g.any { it.id == 1 } }.map { it.id }.toSet())
    }

    @Test fun recorreTodaLaFranquiciaSinElManga() = runBlocking {
        val found = Franchising.crawl(listOf(s2), { ids -> ids.mapNotNull { all[it] } })
        assertEquals(setOf(1, 2, 3, 4), found.keys)
        assertFalse(found.containsKey(9))
    }

    @Test fun armaRaizTiposYRelaciones() = runBlocking {
        val found = Franchising.crawl(listOf(mv), { ids -> ids.mapNotNull { all[it] } })
        val f = Franchising.build(found)
        assertEquals(1, f.anilistId) // la serie más antigua es la raíz, aunque se empezó por la película
        val byId = f.productions.associateBy { it.anilistId }
        assertEquals(Relation.ORIGINAL, byId[1]!!.relation)
        assertNull(byId[1]!!.relatedAnilistId)
        assertEquals(Kind.MOVIE, byId[3]!!.kind)
        assertEquals(Kind.OVA, byId[4]!!.kind)
        assertEquals(listOf(1, 4, 2, 3), f.productions.map { it.anilistId }) // por fecha de estreno
    }

    @Test fun laDerivadaNoEntra() = runBlocking {
        val a = m(10, "TV", 2010, Edge("SPIN_OFF", 11, true))
        val b = m(11, "TV", 2012, Edge("SEQUEL", 12, true))
        val c = m(12, "TV", 2014)
        val db = listOf(a, b, c).associateBy { it.id }
        val found = Franchising.crawl(listOf(a), { ids -> ids.mapNotNull { db[it] } })
        assertEquals(setOf(10), found.keys)
    }

    @Test fun losCortosVanAOtrosYLaDerivadaAparte() = runBlocking {
        val main = SourceMedia(20, "Serie", null, null, format = "TV", duration = 24, startYear = 2020,
            edges = listOf(Edge("SIDE_STORY", 21, true), Edge("SEQUEL", 22, true), Edge("SPIN_OFF", 23, true)))
        val chibi = SourceMedia(21, "Chibi", null, null, format = "ONA", duration = 3, startYear = 2021, edges = listOf(Edge("PARENT", 20, true)))
        val s2 = SourceMedia(22, "Serie 2", null, null, format = "TV", duration = 24, startYear = 2022, edges = listOf(Edge("PREQUEL", 20, true)))
        val spin = SourceMedia(23, "Spin", null, null, format = "TV", duration = 24, startYear = 2023)
        val db = listOf(main, chibi, s2, spin).associateBy { it.id }
        val f = Franchising.build(Franchising.crawl(listOf(chibi), { ids -> ids.mapNotNull { db[it] } }))
        val byId = f.productions.associateBy { it.anilistId }
        assertEquals(20, f.anilistId) // el chibi no es la raíz aunque se empezó por él
        assertEquals(Kind.SEASON, byId[20]!!.kind)
        assertEquals(Kind.SEASON, byId[22]!!.kind)
        assertEquals(Relation.SEQUEL, byId[22]!!.relation)
        assertEquals(20, byId[22]!!.relatedAnilistId)
        assertEquals(Kind.OTHER, byId[21]!!.kind)
        assertNull(byId[23])
    }

    @Test fun unePartesDeUnaTemporadaDividida() {
        val c1 = SourceMedia(30, "SPY x FAMILY", "SPY x FAMILY", null, format = "TV", episodes = 12, duration = 24, startYear = 2022, startMonth = 4,
            season = "SPRING", seasonYear = 2022, edges = listOf(Edge("SEQUEL", 31, true)))
        val c2 = SourceMedia(31, "SPY x FAMILY Part 2", "SPY x FAMILY Cour 2", null, format = "TV", episodes = 13, duration = 24, startYear = 2022, startMonth = 10,
            season = "FALL", seasonYear = 2022, edges = listOf(Edge("PREQUEL", 30, true), Edge("SEQUEL", 32, true)))
        val s2 = SourceMedia(32, "SPY x FAMILY Season 2", "SPY x FAMILY Season 2", null, format = "TV", episodes = 12, duration = 24, startYear = 2023,
            edges = listOf(Edge("PREQUEL", 31, true)))
        val found = listOf(c1, c2, s2).associate { it.id to Franchising.Found(it, null, null) }
        val f = Franchising.build(found)
        assertEquals(2, f.productions.size)
        val first = f.productions.first { it.anilistId == 30 }
        assertEquals(25, first.totalEpisodes)
        assertEquals(listOf("Primavera 2022", "Otoño 2022"), first.parts.map { it.season })
        val second = f.productions.first { it.anilistId == 32 }
        assertEquals(Relation.SEQUEL, second.relation)
        assertEquals(30, second.relatedAnilistId) // secuela de la temporada unida, no de la parte
        assertTrue(second.parts.isEmpty())
    }

    @Test fun temporadasDistintasNoSeUnen() {
        val a = SourceMedia(40, "Kusuriya no Hitorigoto", "The Apothecary Diaries", null, format = "TV", episodes = 24, duration = 24, startYear = 2023,
            edges = listOf(Edge("SEQUEL", 41, true)))
        val b = SourceMedia(41, "Kusuriya no Hitorigoto 2nd Season", "The Apothecary Diaries Season 2", null, format = "TV", episodes = 24, duration = 24,
            startYear = 2025, edges = listOf(Edge("PREQUEL", 40, true)))
        val f = Franchising.build(listOf(a, b).associate { it.id to Franchising.Found(it, null, null) })
        assertEquals(2, f.productions.size)
    }

    @Test fun reconoceLaMismaSeriePorNombre() {
        val s2 = SourceMedia(50, "Cyberpunk: Edgerunners 2", "Cyberpunk: Edgerunners 2", null, format = "ONA", startYear = 2026)
        val s1 = SourceMedia(51, "Cyberpunk: Edgerunners", "Cyberpunk: Edgerunners", null, format = "ONA", startYear = 2022)
        val ajena = SourceMedia(52, "Cyberpunk Kids", null, null, format = "TV", startYear = 2020)
        assertEquals(listOf(51), Franchising.sameSeries(s2, listOf(s1, ajena)).map { it.id })
        assertEquals(1, Franchising.group(listOf(s2, s1)).size)
        // Unida por nombre, la primera temporada pasa a ser la raíz.
        val found = mapOf(50 to Franchising.Found(s2, null, null), 51 to Franchising.Found(s1, null, Franchising.TITLE))
        val f = Franchising.build(found)
        assertEquals(51, f.anilistId)
        assertTrue(f.productions.all { it.kind == Kind.SEASON })
    }

    @Test fun limpiaLaDescripcion() {
        val d = Franchising.cleanDescription("Hola<br><br>mundo <i>bonito</i> &amp; más\n(Source: Crunchyroll)")
        assertEquals("Hola\n\nmundo bonito & más", d)
    }

    @Test fun colorDeLaFuente() {
        assertEquals(0xFFE4A15D.toInt(), Franchising.parseColor("#e4a15d"))
        assertNull(Franchising.parseColor(null))
        assertTrue(Franchising.seasonLabel("FALL", 2026) == "Otoño 2026")
    }

    @Test fun unNombreParaLaSerie() {
        val s3 = SourceMedia(50, "SPY×FAMILY Season 3", "SPY x FAMILY Season 3", null, format = "TV", episodes = 13, duration = 24, startYear = 2025,
            edges = listOf(Edge("SEQUEL", 51, true)))
        val s4 = SourceMedia(51, "SPY×FAMILY Season 4", null, null, format = "TV", episodes = 12, duration = 24, startYear = 2027,
            edges = listOf(Edge("PREQUEL", 50, true)))
        val root = SourceMedia(49, "SPY×FAMILY", "SPY x FAMILY", null, format = "TV", episodes = 25, duration = 24, startYear = 2022,
            edges = listOf(Edge("SEQUEL", 50, true)))
        val f = Franchising.build(listOf(root, s3, s4).associate { it.id to Franchising.Found(it, null, null) })
        assertEquals("SPY×FAMILY", f.title)
        assertEquals(setOf("SPY×FAMILY", "SPY×FAMILY Season 3", "SPY×FAMILY Season 4"), f.productions.map { it.title }.toSet())
        assertTrue(f.altTitles.split(", ").none { it == "SPY x FAMILY" || it == "SPY×FAMILY" })
    }

    // ── Series derivadas: lo que dice AniList de Index y Railgun (1/1/2027) ──
    private fun t(id: Int, titulo: String, formato: String, anio: Int?, vararg e: Pair<String, Int>) =
        SourceMedia(id, titulo, titulo, null, format = formato, duration = if (formato == "TV") 24 else 5, startYear = anio, edges = e.map { Edge(it.first, it.second, true) })
    private val toaru = listOf(
        t(4654, "A Certain Magical Index", "TV", 2008, "SEQUEL" to 8937, "SIDE_STORY" to 5955, "SPIN_OFF" to 104463, "SPIN_OFF" to 6213),
        t(8937, "A Certain Magical Index II", "TV", 2010, "PREQUEL" to 4654, "SIDE_STORY" to 11743, "SEQUEL" to 100185),
        t(100185, "A Certain Magical Index III", "TV", 2018, "PREQUEL" to 8937),
        t(5955, "A Certain Magical Index Specials", "SPECIAL", 2009, "PARENT" to 4654),
        t(11743, "A Certain Magical Index: The Miracle of Endymion", "MOVIE", 2013, "PARENT" to 8937),
        t(6213, "A Certain Scientific Railgun", "TV", 2009, "SEQUEL" to 16049, "SIDE_STORY" to 9047, "SPIN_OFF" to 8023, "PARENT" to 4654),
        t(16049, "A Certain Scientific Railgun S", "TV", 2013, "PREQUEL" to 6213, "SIDE_STORY" to 19697, "SEQUEL" to 104462),
        t(104462, "A Certain Scientific Railgun T", "TV", 2020, "PREQUEL" to 16049, "SEQUEL" to 186743),
        t(186743, "Toaru Kagaku no Railgun F", "TV", null, "PREQUEL" to 104462),
        t(8023, "Motto Marutto Railgun", "SPECIAL", 2010, "PARENT" to 6213, "SEQUEL" to 19697),
        t(19697, "Railgun S Specials", "SPECIAL", 2013, "PARENT" to 16049, "PREQUEL" to 8023),
        t(9047, "Railgun OVA", "OVA", 2010, "PARENT" to 6213),
        t(104463, "A Certain Scientific Accelerator", "TV", 2019, "PARENT" to 4654),
    ).associateBy { it.id }
    private val index = setOf(4654, 8937, 100185, 5955, 11743)
    private val railgun = setOf(6213, 16049, 104462, 186743, 8023, 19697, 9047)
    private fun recorre(vararg ids: Int): Pair<Map<Int, Franchising.Found>, MutableMap<Int, SourceMedia>> = runBlocking {
        val fuera = LinkedHashMap<Int, SourceMedia>()
        Franchising.crawl(ids.map { toaru.getValue(it) }, { l -> l.mapNotNull { toaru[it] } }, ajenas = fuera) to fuera
    }

    @Test fun railgunEIndexSonDosResultados() {
        val g = Franchising.group(toaru.values.toList()).map { l -> l.map { it.id }.toSet() }
        assertTrue("$g", g.none { it.any(index::contains) && it.any(railgun::contains) })
        assertEquals(index, g.first { 4654 in it }); assertEquals(railgun, g.first { 6213 in it })
    }

    @Test fun cadaUnaTraeSoloLoSuyo() {
        for (desde in railgun) assertEquals("desde $desde", railgun, recorre(desde).first.keys)
        for (desde in index) assertEquals("desde $desde", index, recorre(desde).first.keys)
        val (found, _) = recorre(104462)
        val f = Franchising.build(found)
        assertEquals(6213, f.anilistId)
        assertEquals(setOf(6213, 16049, 104462, 186743), f.productions.filter { it.kind == Kind.SEASON }.map { it.anilistId }.toSet())
    }

    @Test fun seConocenLasDelMismoMundo() {
        recorre(4654).let { (f, a) -> assertEquals(listOf(6213, 104463), Franchising.mismoMundo(f, a.values).map { it.id }) }
        recorre(6213).let { (f, a) -> assertEquals(listOf(4654), Franchising.mismoMundo(f, a.values).map { it.id }) }
    }

    /** Lo guardado antes de separar: Index con Railgun 1 y Accelerator adentro, como extras. */
    @Test fun loGuardadoDentroDeIndexSeReconoce() {
        val (found, fuera) = recorre(4654, 6213, 8937, 104463)
        assertEquals(index, found.keys); assertTrue(6213 in fuera && 104463 in fuera)
        val antes = mapOf(4654 to 1L, 8937 to 1L, 6213 to 1L, 104463 to 1L)
        val raices = mapOf<Long, Int?>(1L to 4654, 2L to 6213)
        assertEquals(1L, Franchising.duena(found.keys, fuera.keys, antes, raices))
        recorre(6213).let { (f, a) ->
            assertNull("Railgun no es de la ficha de Index", Franchising.duena(f.keys, a.keys, antes, raices))
            assertEquals(2L, Franchising.duena(f.keys, a.keys, antes + (16049 to 2L) + (6213 to 2L), raices))
        }
        // Una ficha vieja cuya raíz cambió sigue siendo la misma.
        assertEquals(7L, Franchising.duena(setOf(1, 2), emptySet(), mapOf(2 to 7L), mapOf(7L to 99)))
    }

    /** «My Hero Academia 5 (ONA)» apunta con PARENT a la temporada 5, pero es un extra; Vigilante es otra serie. */
    @Test fun unExtraNoEsUnaDerivada() {
        val m5 = t(1, "MHA 5", "TV", 2021, "SIDE_STORY" to 2); val ona = t(2, "MHA 5 (ONA)", "TV", 2022, "PARENT" to 1)
        assertFalse(Franchising.derivada(m5, ona))
        val m1 = t(3, "MHA", "TV", 2016, "SPIN_OFF" to 4); val vig = t(4, "Vigilante", "TV", 2025, "PARENT" to 3)
        assertTrue(Franchising.derivada(m1, vig) && Franchising.derivada(vig, m1))
        // Una versión nueva de la misma historia sigue junta (Ranma 2024), y un corto derivado también.
        assertFalse(Franchising.derivada(t(5, "Ranma", "TV", 1989, "ALTERNATIVE" to 6), t(6, "Ranma 2024", "TV", 2024)))
        assertFalse(Franchising.derivada(t(7, "A", "TV", 2000, "SPIN_OFF" to 8), t(8, "B", "ONA", 2001)))
    }
}
