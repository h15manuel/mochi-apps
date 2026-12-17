package com.mochi.guide.domain

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Part
import com.mochi.guide.data.Relation

/** Una obra tal como la entrega la fuente (AniList), ya sin JSON. Funciones puras: se prueban sin Android. */
data class SourceMedia(
    val id: Int,
    val romaji: String?,
    val english: String?,
    val native: String?,
    val synonyms: List<String> = emptyList(),
    /** TV, TV_SHORT, MOVIE, SPECIAL, OVA, ONA, MUSIC. */
    val format: String?,
    val episodes: Int? = null,
    /** Minutos por episodio. */
    val duration: Int? = null,
    val status: String? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val startYear: Int? = null,
    val startMonth: Int? = null,
    val startDay: Int? = null,
    val coverUrl: String? = null,
    /** Color de la portada según la fuente («#e4a15d»). */
    val coverColor: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val nextAiringAt: Long? = null,
    val nextEpisode: Int? = null,
    val isAnime: Boolean = true,
    val edges: List<Edge> = emptyList(),
    /** ID de MyAnimeList que informa AniList (identificador cruzado oficial). */
    val malId: Int? = null,
    /** Puntuación media de AniList (0–100). */
    val score: Int? = null,
    /** País de origen (JP, CN, KR, TW…). */
    val country: String? = null,
    /** Cuánta gente la tiene en su lista en AniList. */
    val popularity: Int? = null,
    /** Sitios donde se transmite según AniList («Crunchyroll», «Netflix»…). */
    val sites: List<String> = emptyList(),
) {
    data class Edge(val type: String, val targetId: Int, val targetIsAnime: Boolean)

    /** Nombre para mostrar: el inglés si existe (el más reconocible), si no el romaji. */
    val displayTitle: String get() = english?.takeIf { it.isNotBlank() } ?: romaji?.takeIf { it.isNotBlank() } ?: native ?: "Sin título"

    /** Clave para ordenar por fecha de estreno; sin fecha va al final. */
    val startKey: Int get() = (startYear ?: 9999) * 10000 + (startMonth ?: 12) * 100 + (startDay ?: 31)

    val startDate: String?
        get() = startYear?.let { y ->
            buildString {
                append(y)
                startMonth?.let { append("-%02d".format(it)) }
                if (startMonth != null) startDay?.let { append("-%02d".format(it)) }
            }
        }
}

/** Producción lista para guardar. */
data class RemoteProduction(
    val anilistId: Int,
    val title: String,
    val kind: Kind,
    val totalEpisodes: Int?,
    val relation: Relation,
    val relatedAnilistId: Int?,
    val startDate: String?,
    val season: String?,
    val airingStatus: String?,
    val nextAiringAt: Long?,
    val nextEpisode: Int?,
    val coverUrl: String?,
    val coverColor: String?,
    val synopsis: String = "",
    /** Partes, si la temporada salió dividida (vacío = una sola). */
    val parts: List<Part> = emptyList(),
    /** IDs de MyAnimeList de esta producción y sus partes (AniList ID → MAL ID). */
    val malIds: Map<Int, Int> = emptyMap(),
    /** Puntuación de AniList (0–100) de la producción (de la primera parte si está dividida). */
    val anilistScore: Int? = null,
)

data class RemoteFranchise(
    val anilistId: Int,
    val title: String,
    val altTitles: String,
    val synopsis: String,
    val genres: String,
    val coverUrl: String?,
    val coverColor: String?,
    /** Para buscar el logo en TMDB. */
    val searchTitles: List<String>,
    val year: Int?,
    val isMovie: Boolean,
    val productions: List<RemoteProduction>,
)

object Franchising {
    /** Relaciones que forman la misma franquicia y que se siguen recorriendo. */
    val MAIN = setOf("SEQUEL", "PREQUEL", "PARENT", "SIDE_STORY", "SUMMARY", "COMPILATION", "CONTAINS")

    /** Se incluyen en la franquicia pero no se sigue desde ellas (evita arrastrar obras ajenas por cruces). */
    val LEAF = setOf("SPIN_OFF", "ALTERNATIVE")

    const val MAX_SIZE = 60

    /** Episodios de esta duración o menos son cortos (chibis, minis): van a «Otros de la franquicia». */
    const val SHORT_MINUTES = 12

    /** Línea principal: la raíz y todo lo que se une a ella por secuelas y precuelas. */
    fun mainLine(found: Map<Int, Found>, rootId: Int): Set<Int> {
        // También las series que se unieron por nombre (la fuente no las tenía relacionadas).
        val root = found[rootId]?.media
        val keys = root?.let { r -> listOfNotNull(r.english, r.romaji).map(::baseTitle).filter { it.length >= 3 }.toSet() }.orEmpty()
        val sameName = found.values.map { it.media }.filter { m ->
            (m.format == "TV" || m.format == "ONA") && listOfNotNull(m.english, m.romaji).any { baseTitle(it) in keys }
        }.map { it.id }
        val seeds = (listOf(rootId) + found.values.filter { it.edgeType == TITLE }.map { it.media.id } + sameName).distinct()
        val main = seeds.toHashSet()
        val queue = ArrayDeque(seeds)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            found[id]?.media?.edges?.forEach { e ->
                if ((e.type == "SEQUEL" || e.type == "PREQUEL") && found.containsKey(e.targetId) && main.add(e.targetId)) {
                    queue.addLast(e.targetId)
                }
            }
        }
        return main
    }

    /** Tipo de enlace para obras unidas por nombre y no por una relación de la fuente. */
    const val TITLE = "TITLE"

    private val PART = Regex(
        "(?i)(\\b(part|cour)\\s*(2|3|4|ii|iii|iv|two|three)\\b)|(\\b(2nd|second|3rd|third)\\s+(cour|part)\\b)|(第[2二3三]クール)|(第[2二3三]部)"
    )

    /** ¿Es la continuación directa de una temporada dividida («Cour 2», «Part 2», «2nd Cour»…)? */
    fun isPart(m: SourceMedia): Boolean = listOfNotNull(m.english, m.romaji, m.native).any { PART.containsMatchIn(it) }

    /** Nombre base para reconocer obras de la misma serie: sin números, temporadas, partes ni signos. */
    fun baseTitle(title: String): String {
        val words = title.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .split(' ').filter { it.isNotBlank() }
        val drop = setOf("season", "part", "cour", "the", "final", "movie", "ii", "iii", "iv", "v",
            "2nd", "3rd", "4th", "5th", "second", "third", "fourth", "temporada", "parte")
        return words.filter { w -> w !in drop && !w.all { it.isDigit() } }.joinToString(" ")
    }

    /** Resultados de una búsqueda que son la misma serie que [root] (mismo nombre base) aunque no estén relacionados. */
    fun sameSeries(root: SourceMedia, candidates: List<SourceMedia>): List<SourceMedia> {
        val keys = listOfNotNull(root.english, root.romaji).map(::baseTitle).filter { it.length >= 3 }.toSet()
        if (keys.isEmpty()) return emptyList()
        return candidates.filter { c ->
            c.isAnime && c.id != root.id && c.format in setOf("TV", "ONA", "MOVIE", "OVA", "SPECIAL") &&
                listOfNotNull(c.english, c.romaji).any { baseTitle(it) in keys }
        }
    }

    /**
     * Tipo dentro de la ficha. «Temporada» es solo una serie de la línea principal con episodios normales;
     * cortos, chibis, spin-offs e historias paralelas en formato serie van a «Otros».
     */
    fun classify(m: SourceMedia, inMainLine: Boolean): Kind = when (m.format) {
        "MOVIE" -> Kind.MOVIE
        "OVA" -> Kind.OVA
        "SPECIAL" -> Kind.SPECIAL
        "TV", "ONA" -> if (inMainLine && (m.duration == null || m.duration > SHORT_MINUTES)) Kind.SEASON else Kind.OTHER
        else -> Kind.OTHER // TV_SHORT, MUSIC
    }

    fun kindOf(format: String?): Kind = when (format) {
        "MOVIE" -> Kind.MOVIE
        "OVA" -> Kind.OVA
        "SPECIAL", "MUSIC" -> Kind.SPECIAL
        else -> Kind.SEASON // TV, TV_SHORT, ONA
    }

    fun relationOf(edgeType: String?): Relation = when (edgeType) {
        "SEQUEL" -> Relation.SEQUEL
        "PREQUEL" -> Relation.PREQUEL
        "SIDE_STORY", "SPIN_OFF", "ALTERNATIVE" -> Relation.SIDE_STORY
        "SUMMARY", "COMPILATION" -> Relation.RECAP
        "PARENT", "CONTAINS" -> Relation.COMPLEMENTARY
        else -> Relation.ORIGINAL
    }

    fun seasonLabel(season: String?, year: Int?): String? {
        val name = when (season) {
            "WINTER" -> "Invierno"
            "SPRING" -> "Primavera"
            "SUMMER" -> "Verano"
            "FALL" -> "Otoño"
            else -> return year?.toString()
        }
        return if (year != null) "$name $year" else name
    }

    /** Raíz entre lo encontrado: la serie más antigua de duración normal (no un corto). */
    fun pickRootFull(found: Map<Int, Found>): SourceMedia = pickRoot(found.values.map { it.media })

    /** La obra que representa a la franquicia: la serie más antigua; si no hay series, la obra más antigua. */
    fun pickRoot(items: Collection<SourceMedia>): SourceMedia =
        items.filter { (it.format == "TV" || it.format == "ONA") && (it.duration == null || it.duration > SHORT_MINUTES) }
            .minByOrNull { it.startKey }
            ?: items.filter { kindOf(it.format) == Kind.SEASON }.minByOrNull { it.startKey }
            ?: items.minBy { it.startKey }

    /**
     * Agrupa resultados de búsqueda por franquicia: dos resultados van juntos si están relacionados
     * (relación principal) entre sí. Devuelve los grupos en el orden en que apareció su primer resultado.
     */
    fun group(results: List<SourceMedia>): List<List<SourceMedia>> {
        val byId = results.associateBy { it.id }
        val parent = HashMap<Int, Int>()
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != null && parent[r] != r) r = parent[r]!!
            parent[x] = r
            return r
        }
        results.forEach { parent[it.id] = it.id }
        results.forEach { m ->
            m.edges.filter { it.targetIsAnime && (it.type in MAIN || it.type in LEAF) && byId.containsKey(it.targetId) }
                .forEach { e ->
                    val a = find(m.id)
                    val b = find(e.targetId)
                    if (a != b) parent[b] = a
                }
        }
        // Series con el mismo nombre base también van juntas (la fuente a veces no las relaciona).
        val byBase = HashMap<String, Int>()
        results.filter { it.format == "TV" || it.format == "ONA" }.forEach { m ->
            listOfNotNull(m.english, m.romaji).map(::baseTitle).filter { it.length >= 3 }.forEach { k ->
                val other = byBase[k]
                if (other == null) byBase[k] = m.id else {
                    val a = find(other)
                    val b = find(m.id)
                    if (a != b) parent[b] = a
                }
            }
        }
        val groups = LinkedHashMap<Int, MutableList<SourceMedia>>()
        results.forEach { groups.getOrPut(find(it.id)) { mutableListOf() }.add(it) }
        return groups.values.toList()
    }

    /**
     * Recorre las relaciones desde [seeds] por capas, pidiendo cada capa de una vez con [fetch].
     * Cada obra recuerda quién la encontró y cómo («Secuela de …»).
     */
    suspend fun crawl(
        seeds: List<SourceMedia>,
        fetch: suspend (List<Int>) -> List<SourceMedia>,
        onProgress: (Int) -> Unit = {},
    ): Map<Int, Found> {
        val found = LinkedHashMap<Int, Found>()
        seeds.forEach { found[it.id] = Found(it, null, null) }
        var frontier: List<SourceMedia> = seeds
        val expandable = HashSet<Int>(seeds.map { it.id })
        while (frontier.isNotEmpty() && found.size < MAX_SIZE) {
            val pending = LinkedHashMap<Int, Pair<Int, String>>() // id → (quién lo encontró, relación)
            frontier.filter { it.id in expandable }.forEach { m ->
                m.edges.filter { it.targetIsAnime && (it.type in MAIN || it.type in LEAF) }.forEach { e ->
                    if (!found.containsKey(e.targetId) && !pending.containsKey(e.targetId)) {
                        pending[e.targetId] = m.id to e.type
                    }
                }
            }
            if (pending.isEmpty()) break
            val ids = pending.keys.take(MAX_SIZE - found.size)
            val fetched = fetch(ids).filter { it.isAnime }
            fetched.forEach { m ->
                val (from, type) = pending[m.id] ?: return@forEach
                found[m.id] = Found(m, from, type)
                if (type in MAIN) expandable += m.id
            }
            onProgress(found.size)
            frontier = fetched
        }
        return found
    }

    data class Found(val media: SourceMedia, val fromId: Int?, val edgeType: String?)

    /**
     * Arma la franquicia final: raíz, producciones ordenadas por estreno y relaciones. Las partes de una temporada
     * dividida («Cour 2», «Part 2») se unen a su temporada; las temporadas distintas quedan separadas.
     */
    fun build(found: Map<Int, Found>): RemoteFranchise {
        val root = pickRootFull(found)
        // Un solo nombre para la serie en toda la ficha («SPY x FAMILY» y «SPY×FAMILY» → «SPY×FAMILY»).
        val serie = Nombres.nombreSerie(listOf(root.displayTitle, root.english, root.romaji).map { it?.let(Nombres::sinTv) })
            ?: Nombres.sinTv(root.displayTitle)
        fun nombre(m: SourceMedia) = Nombres.unificar(Nombres.sinTv(m.displayTitle), serie)
        val main = mainLine(found, root.id)
        val items = found.values.sortedBy { it.media.startKey }
        val kinds = items.associate { it.media.id to classify(it.media, it.media.id in main) }

        // Cada obra apunta a la «cabeza» de su grupo (ella misma, o la temporada de la que es parte).
        val head = HashMap<Int, Int>()
        var lastSeason: Int? = null
        items.forEach { f ->
            val m = f.media
            if (kinds[m.id] == Kind.SEASON) {
                val prev = lastSeason
                if (prev != null && isPart(m)) {
                    head[m.id] = prev
                } else {
                    head[m.id] = m.id
                    lastSeason = m.id
                }
            } else {
                head[m.id] = m.id
            }
        }
        val heads = items.filter { head[it.media.id] == it.media.id }
        val mainHeads = heads.filter { it.media.id in main }.map { it.media.id }

        val productions = heads.map { f ->
            val m = f.media
            val members = items.filter { head[it.media.id] == m.id }.map { it.media }
            val isRoot = m.id == root.id
            val prevMain = mainHeads.indexOf(m.id).takeIf { it > 0 }?.let { mainHeads[it - 1] }
            val from = f.fromId?.let { head[it] ?: it }?.takeIf { it != m.id }
            val (relation, related) = when {
                isRoot -> Relation.ORIGINAL to null
                prevMain != null -> Relation.SEQUEL to prevMain
                f.edgeType == "PREQUEL" || f.edgeType == TITLE -> Relation.ORIGINAL to from
                else -> relationOf(f.edgeType) to from
            }
            val total = if (members.all { it.episodes != null && it.episodes > 0 }) members.sumOf { it.episodes!! } else null
            // Próximo episodio: el de la parte en emisión, numerado dentro de toda la temporada.
            var offset = 0
            var nextAt: Long? = null
            var nextEp: Int? = null
            for (x in members) {
                if (x.nextAiringAt != null && x.nextEpisode != null) {
                    nextAt = x.nextAiringAt
                    nextEp = offset + x.nextEpisode
                    break
                }
                offset += x.episodes ?: 0
            }
            val status = when {
                members.any { it.status == "RELEASING" } -> "RELEASING"
                members.any { it.status == "NOT_YET_RELEASED" } && members.any { it.status == "FINISHED" } -> "RELEASING"
                else -> members.last().status
            }
            RemoteProduction(
                anilistId = m.id,
                title = nombre(m),
                kind = kinds[m.id] ?: Kind.OTHER,
                totalEpisodes = if (members.size == 1) m.episodes?.takeIf { it > 0 } else total,
                relation = relation,
                relatedAnilistId = related,
                startDate = m.startDate,
                season = seasonLabel(m.season, m.seasonYear),
                airingStatus = status,
                nextAiringAt = nextAt,
                nextEpisode = nextEp,
                coverUrl = m.coverUrl,
                coverColor = m.coverColor,
                synopsis = cleanDescription(m.description),
                malIds = members.mapNotNull { x -> x.malId?.let { x.id to it } }.toMap(),
                anilistScore = m.score,
                parts = if (members.size > 1) members.map { x ->
                    Part(x.id, nombre(x), seasonLabel(x.season, x.seasonYear), x.episodes?.takeIf { it > 0 }, x.startDate)
                } else emptyList(),
            )
        }
        val alt = listOfNotNull(root.romaji, root.native).plus(root.synonyms.take(3))
            .filter { it.isNotBlank() && !Nombres.mismoNombre(it, serie) }.distinct()
        return RemoteFranchise(
            anilistId = root.id,
            title = serie,
            altTitles = alt.joinToString(", "),
            synopsis = cleanDescription(root.description),
            genres = root.genres.joinToString(", "),
            coverUrl = root.coverUrl,
            coverColor = root.coverColor,
            searchTitles = listOfNotNull(root.english, root.romaji).filter { it.isNotBlank() }.distinct(),
            year = root.startYear,
            isMovie = root.format == "MOVIE",
            productions = productions,
        )
    }

    /** Quita etiquetas HTML y la línea de «(Source: …)» de la descripción de AniList. */
    fun cleanDescription(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return text
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&quot;", "\"").replace("&amp;", "&").replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace(Regex("\\(Source:[^)]*\\)"), "")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    /** Color «#rrggbb» de la fuente a ARGB. */
    fun parseColor(hex: String?): Int? {
        val h = hex?.removePrefix("#") ?: return null
        if (h.length != 6) return null
        return h.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
    }
}
