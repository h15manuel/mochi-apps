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
    /** Su temporada y número en esa fuente, si los da: con eso se reconoce el mismo capítulo aunque llegue por dos capas. */
    val origen: Origen? = null,
)

data class Origen(val temporada: Int, val numero: Int)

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
        // Lo que ya se usó de cada fuente: un capítulo suyo nunca sirve para dos de la base, aunque llegue por dos capas.
        val usados = HashMap<String, HashSet<Origen>>()
        // Por fuente, qué capítulo suyo le tocó por fecha a cada posición de la base.
        val porFecha = HashMap<String, Map<Int, Origen>>()
        // Para cada capa, qué episodio suyo corresponde a cada episodio de la base.
        val matches: List<Map<Int, EpSource>> = layers.map { layer ->
            when (layer.matchBy) {
                MatchBy.NUMBER -> {
                    val byN = layer.episodes.associateBy { it.number }
                    sorted.mapNotNull { b -> byN[b.number]?.let { b.number to it } }.toMap()
                }
                MatchBy.ORDER -> {
                    val list = layer.episodes
                    val fechas = porFecha[layer.name].orEmpty()
                    val ya = usados.getOrPut(layer.name) { HashSet() }
                    // El orden solo vale donde no contradice a los vecinos que calzaron por fecha.
                    fun calza(i: Int) = fechas[i]?.let { o -> list.getOrNull(i)?.origen.let { it == null || it == o } } ?: true
                    val conocidas = fechas.keys.sorted()
                    sorted.withIndex().mapNotNull { (i, b) ->
                        val e = list.getOrNull(i) ?: return@mapNotNull null
                        if (i !in fechas) {
                            if (e.origen != null && e.origen in ya) return@mapNotNull null
                            if (conocidas.lastOrNull { it < i }?.let(::calza) == false || conocidas.firstOrNull { it > i }?.let(::calza) == false) return@mapNotNull null
                        } else if (!calza(i)) return@mapNotNull null
                        b.number to e
                    }.toMap()
                }
                MatchBy.DATE -> {
                    val used = HashSet<Int>()
                    val propios = HashMap<Int, EpSource>()
                    sorted.forEachIndexed { i, b ->
                        val d = b.airDate ?: return@forEachIndexed
                        val m = layer.episodes.withIndex()
                            .filter { it.index !in used && it.value.airDate != null }
                            .mapNotNull { iv -> days(d, iv.value.airDate!!)?.let { iv to it } }
                            .filter { it.second <= 1 }
                            .minByOrNull { it.second }?.first ?: return@forEachIndexed
                        used += m.index
                        propios[i] = m.value
                    }
                    llenarHuecos(propios, layer.episodes)
                    porFecha[layer.name] = propios.mapNotNull { (i, e) -> e.origen?.let { i to it } }.toMap()
                    usados.getOrPut(layer.name) { HashSet() } += propios.values.mapNotNull { it.origen }
                    propios.map { (i, e) -> sorted[i].number to e }.toMap()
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

    /**
     * Una fecha mal puesta en la fuente deja un hueco (Ranma ½: el 15 dice 15 de agosto y salió el 26). Se llena solo si los
     * vecinos de los dos lados calzaron, son de la misma temporada y entre ellos falta justo esa cantidad de capítulos.
     */
    private fun llenarHuecos(propios: HashMap<Int, EpSource>, todos: List<EpSource>) {
        val porOrigen = todos.filter { it.origen != null }.associateBy { it.origen!! }
        val usados = propios.values.mapNotNullTo(HashSet()) { it.origen }
        propios.keys.sorted().zipWithNext().forEach { (a, b) ->
            val x = propios[a]?.origen ?: return@forEach
            val y = propios[b]?.origen ?: return@forEach
            if (b - a < 2 || x.temporada != y.temporada || y.numero - x.numero != b - a) return@forEach
            val faltan = (1 until b - a).map { k -> porOrigen[Origen(x.temporada, x.numero + k)]?.takeIf { it.origen !in usados } ?: return@forEach }
            faltan.forEachIndexed { k, e -> propios[a + 1 + k] = e; usados += e.origen!! }
        }
    }

    /**
     * Los capítulos elegidos por fecha, cada temporada en su orden: un capítulo con la fecha mal puesta no se cuela antes que
     * el anterior. Lo intercalado de otra temporada (un especial) queda en su lugar.
     */
    fun <T> enOrden(porFecha: List<T>, origen: (T) -> Origen): List<T> {
        val colas = porFecha.groupBy { origen(it).temporada }.mapValues { (_, l) -> ArrayDeque(l.sortedBy { origen(it).numero }) }
        return porFecha.map { colas.getValue(origen(it).temporada).removeFirst() }
    }

    /** Capítulos que muestran lo mismo que el anterior: mismo nombre y misma imagen. */
    fun repetidos(eps: List<com.mochi.guide.data.Episode>): Int =
        eps.sortedBy { it.number }.zipWithNext().count { (a, b) -> a.title.isNotBlank() && a.title == b.title && a.imageUrl != null && a.imageUrl == b.imageUrl }

    private fun days(a: String, b: String): Long? = runCatching {
        abs(ChronoUnit.DAYS.between(LocalDate.parse(a.take(10)), LocalDate.parse(b.take(10))))
    }.getOrNull()
}
