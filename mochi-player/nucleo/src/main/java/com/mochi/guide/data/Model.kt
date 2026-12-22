package com.mochi.guide.data

/** Estado de seguimiento de una producción. */
enum class Status(val label: String) {
    WATCHING("Viendo"),
    PENDING("Pendiente"),
    PAUSED("En pausa"),
    COMPLETED("Completado"),
    DROPPED("Abandonado"),
    REWATCHING("Repetición");

    companion object {
        fun parse(s: String?): Status = entries.firstOrNull { it.name == s } ?: PENDING
    }
}

/** Tipo de producción dentro de una franquicia. */
enum class Kind(val label: String, val tab: String, private val one: String, private val many: String) {
    SEASON("Temporada", "Temporadas", "temporada", "temporadas"),
    MOVIE("Película", "Películas", "película", "películas"),
    OVA("OVA", "OVAs", "OVA", "OVAs"),
    SPECIAL("Especial", "Especiales", "especial", "especiales"),
    /** Cortos, chibis, spin-offs y extras que no son temporadas de la serie. */
    OTHER("Extra", "Otros", "extra", "extras");

    /** «1 OVA» con espacio que no se corta: el número y la palabra quedan en el mismo renglón. */
    fun count(n: Int) = "$n\u00A0${if (n == 1) one else many}"

    companion object {
        fun parse(s: String?): Kind = entries.firstOrNull { it.name == s } ?: SEASON
    }
}

/** Relación de una producción con el resto de la franquicia. */
enum class Relation(val label: String) {
    ORIGINAL("Original"),
    SEQUEL("Secuela"),
    PREQUEL("Precuela"),
    ADAPTATION("Adaptación"),
    RECAP("Recopilatoria"),
    SIDE_STORY("Historia paralela"),
    COMPLEMENTARY("Complementaria");

    companion object {
        fun parse(s: String?): Relation = entries.firstOrNull { it.name == s } ?: ORIGINAL
    }
}

/** Ficha principal: agrupa temporadas, películas, OVAs y especiales. */
data class Franchise(
    val id: Long,
    val title: String,
    val altTitles: String,
    val synopsis: String,
    val coverPath: String?,
    /** Color sacado de la portada (ARGB). Tiñe el fondo de la app. */
    val tint: Int?,
    /** Versión clara y legible del color de la portada, para el título y los detalles. */
    val titleColor: Int?,
    /** Logo del título (PNG con transparencia), con la tipografía propia del anime. */
    val logoPath: String?,
    val updatedAt: Long,
    /** ID de AniList de la producción principal; null = ficha creada a mano. */
    val anilistId: Int? = null,
    /** Última vez que se actualizó desde las fuentes (ms). */
    val syncedAt: Long? = null,
    val genres: String = "",
    /** ID de la serie (o película) en TMDB, para episodios en español. */
    val tmdbId: Int? = null,
)

/** Seguimiento personal de UNA producción. Nunca se propaga a otras producciones. */
data class Tracking(
    val status: Status,
    val episode: Int,
    val score: Int?,
    val notes: String,
    val favorite: Boolean,
    val startedAt: Long?,
    val finishedAt: Long?,
    val updatedAt: Long,
)

data class Production(
    val id: Long,
    val franchiseId: Long,
    val kind: Kind,
    val title: String,
    val sortOrder: Int,
    /** null = total desconocido (serie en emisión, por ejemplo). */
    val totalEpisodes: Int?,
    val relation: Relation,
    /** Producción de la misma franquicia con la que se relaciona («Secuela de Temporada 1»). */
    val relatedTo: Long?,
    /** Portada propia de esta producción; si es null se usa la de la franquicia. */
    val coverPath: String?,
    val tint: Int?,
    /** null = no está en la biblioteca. */
    val tracking: Tracking?,
    val anilistId: Int? = null,
    /** Fecha de estreno «aaaa-mm-dd» (puede venir incompleta). */
    val startDate: String? = null,
    /** Temporada de emisión, p. ej. «Otoño 2025». */
    val season: String? = null,
    /** Estado de emisión según la fuente: FINISHED, RELEASING, NOT_YET_RELEASED, CANCELLED, HIATUS. */
    val airingStatus: String? = null,
    /** Próximo episodio en Japón (segundos Unix) y su número, según la fuente. */
    val nextAiringAt: Long? = null,
    val nextEpisode: Int? = null,
    /** Sinopsis de esta temporada/película (no la de la serie). */
    val synopsis: String = "",
    /** Si la temporada salió dividida (Cour 2, Part 2…), sus partes en orden. Vacío = una sola parte. */
    val parts: List<Part> = emptyList(),
    /** Puntuaciones, una por fuente (nunca se promedian). */
    val scores: List<Score> = emptyList(),
    val studios: String = "",
    /** Clasificación por edad (según MyAnimeList). */
    val ageRating: String? = null,
)

/** Puntuación de una fuente, en su propia escala. */
data class Score(val source: String, val value: Double, val scale: Int, val votes: Int?, val rank: Int?, val fetchedAt: Long) {
    fun label(): String = when (scale) {
        100 -> "${value.toInt()} %"
        else -> String.format(java.util.Locale.forLanguageTag("es-CL"), "%.2f", value)
    }
}

/** Una parte de una temporada dividida, tal como la publica la fuente. */
data class Part(
    val anilistId: Int,
    val title: String,
    val season: String?,
    val episodes: Int?,
    val startDate: String?,
)

/** Un episodio de una producción (título, sinopsis e imagen, según la fuente). */
data class Episode(
    val number: Int,
    val title: String,
    val synopsis: String,
    val imageUrl: String?,
    val airDate: String?,
    /** De qué fuentes salió (p. ej. «Kitsu + TMDB»). */
    val source: String = "",
    /** Duración en minutos; null si ninguna fuente la da (no se inventa). */
    val minutes: Int? = null,
)
