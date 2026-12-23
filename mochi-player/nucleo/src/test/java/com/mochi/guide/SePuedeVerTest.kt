package com.mochi.guide

import com.mochi.guide.data.Episode
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.domain.SePuedeVer
import com.mochi.guide.domain.Visto
import org.junit.Assert.assertEquals
import org.junit.Test

class SePuedeVerTest {
    private val hoy = "2026-12-23"
    private val ahora = 1_798_000_000_000L
    private val p = Production(
        id = 1, franchiseId = 1, kind = Kind.SEASON, title = "T1", sortOrder = 1, totalEpisodes = 12,
        relation = Relation.ORIGINAL, relatedTo = null, coverPath = null, tint = null, tracking = null,
    )
    private fun ep(n: Int, fecha: String?) = Episode(n, "Uno", "", null, fecha)
    private fun de(n: Int, fecha: String?, sitio: Visto.EnSitio?, hay: Set<Int>?, prod: Production = p) =
        SePuedeVer.de(prod, ep(n, fecha), sitio, hay, hoy, ahora)

    @Test fun emitidoYPublicadoSeVe() = assertEquals(SePuedeVer.Si, de(3, "2026-10-20", Visto.EnSitio(9, 3), setOf(1, 2, 3)))
    @Test fun sinSaberSiEstaSeOfreceIgual() = assertEquals(SePuedeVer.Si, de(3, "2026-10-20", Visto.EnSitio(9, 3), null))
    @Test fun emitidoSinLlegarLoDice() = assertEquals(SePuedeVer.NoLlega, de(4, "2026-12-22", Visto.EnSitio(9, 4), setOf(1, 2, 3)))
    @Test fun futuroDiceLaFecha() = assertEquals(SePuedeVer.NoSale("2026-12-30"), de(4, "2026-12-30", Visto.EnSitio(9, 4), setOf(1, 2, 3)))
    @Test fun siAnimeAv1YaLoTieneMandaEso() = assertEquals(SePuedeVer.Si, de(4, "2026-12-24", Visto.EnSitio(9, 4), setOf(4)))
    @Test fun sinMyAnimeListNoSeAdivina() = assertEquals(SePuedeVer.SinDato, de(3, "2026-10-20", null, null))
    @Test fun temporadaSinEstrenar() =
        assertEquals(SePuedeVer.NoSale(null), de(1, null, Visto.EnSitio(9, 1), null, p.copy(airingStatus = "NOT_YET_RELEASED")))
    /** La segunda parte se numera desde 1 en el sitio: se compara con el número del sitio, no con el de la temporada. */
    @Test fun comparaConElNumeroDelSitio() {
        assertEquals(SePuedeVer.Si, de(14, "2026-10-20", Visto.EnSitio(9, 2), setOf(1, 2), p.copy(totalEpisodes = 24)))
        assertEquals(SePuedeVer.NoLlega, de(15, "2026-10-20", Visto.EnSitio(9, 3), setOf(1, 2), p.copy(totalEpisodes = 24)))
    }
}
