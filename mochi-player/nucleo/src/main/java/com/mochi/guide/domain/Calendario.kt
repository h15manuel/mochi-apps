package com.mochi.guide.domain

import java.time.LocalDate

/** Reglas del calendario (funciones puras, con pruebas en CalendarioTest). */
object Calendario {
    val SEASONS = listOf("WINTER", "SPRING", "SUMMER", "FALL")
    const val FIRST_YEAR = 1970

    /** Plataformas que cuentan para incluir animación que no es japonesa (donghua, coreana…). */
    private val BIG_SITES = listOf("crunchyroll", "netflix")

    /** Desde cuánta popularidad en AniList se incluye animación no japonesa aunque no figure en esas plataformas. */
    const val POPULAR = 15_000

    /**
     * ¿Va en el calendario? Anime japonés: todo menos videos musicales. Animación china, coreana, etc.: solo la popular
     * o la que transmiten Crunchyroll o Netflix (no toda).
     */
    fun include(m: SourceMedia): Boolean {
        if (m.format == "MUSIC") return false
        val country = m.country ?: "JP"
        if (country == "JP") return true
        val onBig = m.sites.any { s -> BIG_SITES.any { s.lowercase().contains(it) } }
        return onBig || (m.popularity ?: 0) >= POPULAR
    }

    /** Temporada de anime de una fecha: invierno = ene–mar, primavera = abr–jun, verano = jul–sep, otoño = oct–dic. */
    fun seasonOf(date: LocalDate): Pair<String, Int> = SEASONS[(date.monthValue - 1) / 3] to date.year

    fun next(season: String, year: Int): Pair<String, Int> {
        val i = SEASONS.indexOf(season)
        return if (i == 3) SEASONS[0] to year + 1 else SEASONS[i + 1] to year
    }

    fun previous(season: String, year: Int): Pair<String, Int> {
        val i = SEASONS.indexOf(season)
        return if (i == 0) SEASONS[3] to year - 1 else SEASONS[i - 1] to year
    }

    /** Primer día de la temporada (para «faltan N días»). */
    fun startOf(season: String, year: Int): LocalDate = LocalDate.of(year, SEASONS.indexOf(season) * 3 + 1, 1)

    /**
     * Si está por terminar: le quedan como mucho [margin] episodios por emitir. Devuelve cuántos faltan después del
     * próximo (0 = el próximo es el último), o null si no está terminando o no se sabe.
     */
    fun remainingAfterNext(m: SourceMedia, margin: Int = 2): Int? {
        val total = m.episodes ?: return null
        val next = m.nextEpisode ?: return null
        if (m.status != "RELEASING" || next > total) return null
        val left = total - next
        return if (left in 0 until margin) left else null
    }

    /** Fecha estimada del último episodio (semanal), en segundos Unix. */
    fun estimatedEnd(m: SourceMedia): Long? {
        val at = m.nextAiringAt ?: return null
        val left = remainingAfterNext(m, Int.MAX_VALUE) ?: return null
        return at + left * 7L * 24 * 3600
    }

    /** Estreno como fecha, si la fuente da al menos año y mes. */
    fun startDate(m: SourceMedia): LocalDate? {
        val y = m.startYear ?: return null
        val mo = m.startMonth ?: return null
        return LocalDate.of(y, mo, m.startDay ?: 1)
    }

    /** Orden para «Próximamente»: con fecha exacta primero por fecha; con solo mes, después; sin fecha, al final. */
    fun upcomingOrder(list: List<SourceMedia>): List<SourceMedia> =
        list.sortedWith(compareBy<SourceMedia>({ startDate(it) == null }, { startDate(it) }, { it.startDay == null }, { -(it.popularity ?: 0) }))

    /** Tipo en palabras. */
    fun formatLabel(format: String?): String = when (format) {
        "TV" -> "Serie"
        "TV_SHORT" -> "Corto"
        "MOVIE" -> "Película"
        "OVA" -> "OVA"
        "ONA" -> "Web"
        "SPECIAL" -> "Especial"
        else -> "Anime"
    }

    /** Bandera chica del país, para distinguir donghua y otras. */
    fun countryTag(country: String?): String? = when (country) {
        null, "JP" -> null
        "CN" -> "🇨🇳 Donghua"
        "KR" -> "🇰🇷 Coreana"
        "TW" -> "🇹🇼 Taiwanesa"
        else -> country
    }
}
