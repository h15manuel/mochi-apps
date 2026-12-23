package com.mochi.guide.domain

import com.mochi.guide.data.Episode
import com.mochi.guide.data.Production

/**
 * ¿Lleva ▶ este capítulo? Una sola regla para la ficha y el panel «Capítulos» del reproductor (pruebas en SePuedeVerTest).
 * Si no se puede, dice por qué: nunca un botón que no hace nada.
 */
sealed interface SePuedeVer {
    data object Si : SePuedeVer
    /** Todavía no se emite; [fecha] «aaaa-mm-dd» si se sabe. */
    data class NoSale(val fecha: String?) : SePuedeVer
    /** Ya se emitió, pero AnimeAV1 todavía no lo tiene. */
    data object NoLlega : SePuedeVer
    /** Falta el número de MyAnimeList (o el total de una parte): no se adivina. */
    data object SinDato : SePuedeVer

    companion object {
        /**
         * @param sitio dónde va en AnimeAV1 ([Visto.enSitio]), o null
         * @param publicados capítulos que AnimeAV1 tiene de esa serie; null = todavía no se sabe (se ofrece igual: al
         *   tocar se comprueba y se dice el motivo)
         */
        fun de(p: Production, e: Episode, sitio: Visto.EnSitio?, publicados: Set<Int>?, hoy: String, ahoraMs: Long): SePuedeVer {
            // Si AnimeAV1 ya lo publicó, manda eso: las fechas de Japón pueden venir un día corridas.
            if (sitio != null && publicados != null && sitio.numero in publicados) return Si
            val fecha = e.airDate?.take(10)
            if (Marcar.noSale(p, e.number, ahoraMs) != null || (fecha != null && fecha.length == 10 && fecha > hoy)) return NoSale(fecha?.takeIf { it > hoy })
            if (sitio == null) return SinDato
            return if (publicados != null) NoLlega else Si
        }
    }
}
