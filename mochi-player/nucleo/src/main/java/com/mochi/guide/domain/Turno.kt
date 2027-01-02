package com.mochi.guide.domain

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Qué hay para ver de algo de tu biblioteca: lo usan las tarjetas, el orden «Te toca» y la IA. Parte de [Progress.siguiente], pero solo
 * afirma lo que se sabe: sin total ni fecha no promete un capítulo que quizá no existe.
 */
data class Turno(val tipo: Tipo, val episodio: Int? = null, /** Segundos Unix. */ val sale: Long? = null) {
    /** En el orden en que van en «Te toca». */
    enum class Tipo { TOCA, NO_SE_SABE, ESPERA, NADA }

    /** «Te toca el 8», «Sale el jueves»; null = nada que decir, la tarjeta queda con su progreso. */
    fun texto(ahora: Long, zona: ZoneId): String? = when (tipo) {
        Tipo.TOCA -> episodio?.let { "Te toca el $it" }
        Tipo.ESPERA -> sale?.let { cuando(it, ahora, zona) }
        else -> null
    }

    companion object {
        /** [ahora] en segundos, como en [Progress.siguiente]. */
        fun de(p: Production, ahora: Long): Turno {
            val e = (p.tracking?.episode ?: 0) + 1
            val total = p.totalEpisodes?.takeIf { it > 0 }
            if (total != null && e > total) return Turno(Tipo.NADA)
            val sale = p.nextAiringAt?.takeIf { it > 0 }; val prox = p.nextEpisode?.takeIf { it > 0 }
            if (Progress.siguiente(p, ahora) == null) return if (sale != null && sale > ahora && (prox == null || prox == e)) Turno(Tipo.ESPERA, e, sale) else Turno(Tipo.NO_SE_SABE)
            val salio = prox != null && sale != null || p.airingStatus == "FINISHED" && total != null
            if (!salio) return Turno(Tipo.NO_SE_SABE)
            // Una película no tiene «el 1»: va con lo que puedes ver, sin texto.
            return Turno(Tipo.TOCA, e.takeIf { p.kind != Kind.MOVIE })
        }

        /** Primero lo que ya puedes ver (lo último que tocaste antes), después lo que no se sabe y al final lo que espera, por fecha. */
        fun ordenar(l: List<Production>, ahora: Long): List<Production> = l.map { it to de(it, ahora) }
            .sortedWith(compareBy<Pair<Production, Turno>> { it.second.tipo }.thenBy { it.second.sale ?: 0 }.thenByDescending { it.first.tracking?.updatedAt ?: 0 })
            .map { it.first }

        private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
        private val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
        internal fun cuando(sale: Long, ahora: Long, zona: ZoneId): String {
            fun dia(s: Long): LocalDate = Instant.ofEpochSecond(s).atZone(zona).toLocalDate()
            val d = dia(sale)
            return when (val faltan = ChronoUnit.DAYS.between(dia(ahora), d)) {
                0L -> "Sale hoy"; 1L -> "Sale mañana"
                else -> if (faltan in 2..6) "Sale el ${DIAS[d.dayOfWeek.value - 1]}" else "Sale el ${d.dayOfMonth} ${MESES[d.monthValue - 1]}"
            }
        }
    }
}
