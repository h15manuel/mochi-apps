package com.mochi.guide.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Un episodio tal como lo da una fuente (sin JSON). */
data class EpSource(
    val number: Int,
    val title: String,
    val synopsis: String,
    val image: String?,
    val airDate: String?,
    val minutes: Int? = null,
)

/** Episodio final con la procedencia de sus datos. */
data class ComposedEpisode(
    val number: Int,
    val title: String,
    val synopsis: String,
    val image: String?,
    val airDate: String?,
    val source: String,
    val minutes: Int? = null,
)

/** Cómo se empareja una capa con la base. */
enum class MatchBy {
    /** Mismo número de episodio (solo si es la MISMA entrada, p. ej. Jikan con el ID exacto de MAL). */
    NUMBER,
    /** Misma fecha de emisión (±1 día). */
    DATE,
    /** Mismo orden (solo si la capa ya está recortada a esta parte, p. ej. TMDB alineado por fecha de estreno). */
    ORDER,
}

data class Layer(val name: String, val episodes: List<EpSource>, val matchBy: MatchBy)

/**
 * Motor de composición de episodios. La BASE manda en cuántos episodios hay y su número. Las capas solo completan
 * título, sinopsis, imagen y fecha, en orden de prioridad (la primera que tenga el dato gana) y nunca agregan
 * episodios. Así no se mezcla un episodio de otra temporada.
 */
object EpisodeComposer {
    /** Atajo: una sola capa emparejada por fecha. */
    fun compose(base: List<EpSource>, baseName: String, extra: List<EpSource>, extraName: String) =
        compose(base, baseName, listOf(Layer(extraName, extra, MatchBy.DATE)))

    /** Renumera [list] para que empiece en el mismo número que [base] (MAL y Kitsu a veces numeran distinto una parte). */
    fun alignNumbers(list: List<EpSource>, base: List<EpSource>): List<EpSource> {
        val a = list.minOfOrNull { it.number } ?: return list
        val b = base.minOfOrNull { it.number } ?: return list
        return if (a == b) list else list.map { it.copy(number = it.number - a + b) }
    }

    fun compose(base: List<EpSource>, baseName: String, layers: List<Layer>): List<ComposedEpisode> {
        val sorted = base.sortedBy { it.number }
        // Para cada capa, qué episodio suyo corresponde a cada episodio de la base.
        val matches: List<Map<Int, EpSource>> = layers.map { layer ->
            when (layer.matchBy) {
                MatchBy.NUMBER -> {
                    val byN = layer.episodes.associateBy { it.number }
                    sorted.mapNotNull { b -> byN[b.number]?.let { b.number to it } }.toMap()
                }
                MatchBy.ORDER -> {
                    val list = layer.episodes
                    sorted.withIndex().mapNotNull { (i, b) -> list.getOrNull(i)?.let { b.number to it } }.toMap()
                }
                MatchBy.DATE -> {
                    val used = HashSet<Int>()
                    sorted.mapNotNull { b ->
                        val d = b.airDate ?: return@mapNotNull null
                        val m = layer.episodes.withIndex()
                            .filter { it.index !in used && it.value.airDate != null }
                            .mapNotNull { iv -> days(d, iv.value.airDate!!)?.let { iv to it } }
                            .filter { it.second <= 1 }
                            .minByOrNull { it.second }?.first ?: return@mapNotNull null
                        used += m.index
                        b.number to m.value
                    }.toMap()
                }
            }
        }
        return sorted.map { b ->
            val hits = layers.indices.mapNotNull { i -> matches[i][b.number]?.let { layers[i].name to it } }
            fun <T> pick(get: (EpSource) -> T?, ok: (T) -> Boolean): Pair<String?, T?> {
                hits.forEach { (name, e) -> get(e)?.takeIf(ok)?.let { return name to it } }
                return null to get(b)?.takeIf(ok)
            }
            val title = pick({ it.title }, { it.isNotBlank() })
            val synopsis = pick({ it.synopsis }, { it.isNotBlank() })
            val image = pick({ it.image }, { it.isNotBlank() })
            val used = listOfNotNull(title.first, synopsis.first, image.first).distinct()
            ComposedEpisode(
                number = b.number,
                title = title.second.orEmpty(),
                synopsis = synopsis.second.orEmpty(),
                image = image.second,
                airDate = b.airDate ?: hits.firstNotNullOfOrNull { it.second.airDate },
                source = (listOf(baseName) + used.filter { it != baseName }).joinToString(" + "),
                minutes = pick({ it.minutes }, { it > 0 }).second,
            )
        }
    }

    private fun days(a: String, b: String): Long? = runCatching {
        abs(ChronoUnit.DAYS.between(LocalDate.parse(a.take(10)), LocalDate.parse(b.take(10))))
    }.getOrNull()
}
