package com.mochi.guide.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Tu Recap (estilo historias): qué viste en un período, calculado del historial que la app guarda al marcar episodios.
 * Funciones puras (pruebas en RecapTest).
 */
object Recap {
    /** Una línea del historial: la producción quedó en [episode] con [status] en [at] (ms). */
    data class Row(val productionId: Long, val status: String, val episode: Int, val at: Long)

    /** Lo mínimo de cada producción para el Recap. */
    data class Item(val id: Long, val franchiseId: Long, val title: String, val genres: List<String>, val isMovie: Boolean)

    data class Period(val label: String, val from: Long, val to: Long)

    data class Result(
        val period: Period,
        val episodes: Int,
        val minutes: Int,
        /** (producción, episodios en el período), de más a menos. */
        val top: List<Pair<Long, Int>>,
        val topGenre: String?,
        val genreShare: Int,
        val activeDays: Int,
        val longestStreak: Int,
        val favoriteWeekday: DayOfWeek?,
        /** Hora del día (0–23) en la que más marcaste. */
        val favoriteHour: Int?,
        val completed: List<Long>,
    ) {
        val isEmpty get() = episodes == 0 && completed.isEmpty()
    }

    const val MINUTES_PER_EPISODE = 24
    const val MINUTES_PER_MOVIE = 110

    /** Períodos: este mes, esta temporada de anime, este año y desde siempre. */
    fun periods(today: LocalDate, zone: ZoneId): List<Period> {
        fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = ms(today.plusDays(1))
        val (season, year) = Calendario.seasonOf(today)
        val seasonName = Franchising.seasonLabel(season, year) ?: ""
        val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
        return listOf(
            Period(months[today.monthValue - 1], ms(today.withDayOfMonth(1)), end),
            Period(seasonName, ms(Calendario.startOf(season, year)), end),
            Period(today.year.toString(), ms(today.withDayOfYear(1)), end),
            Period("siempre", 0L, end),
        )
    }

    fun compute(rows: List<Row>, items: Map<Long, Item>, period: Period, zone: ZoneId): Result {
        val perProd = HashMap<Long, Int>()
        val perDay = HashMap<LocalDate, Int>()
        val perWeekday = HashMap<DayOfWeek, Int>()
        val perHour = HashMap<Int, Int>()
        val completed = LinkedHashSet<Long>()
        var minutes = 0
        rows.groupBy { it.productionId }.forEach { (pid, list) ->
            // Se cuenta solo lo NUEVO: hasta qué episodio llegaste. Bajar y volver a subir (corregir) no suma dos veces;
            // empezar una repetición desde 0 sí vuelve a contar.
            var reached = 0
            list.sortedBy { it.at }.forEach { r ->
                if (r.status == "REWATCHING" && r.episode == 0) reached = 0
                val delta = r.episode - reached
                if (r.episode > reached) reached = r.episode
                if (r.at !in period.from until period.to) return@forEach
                if (r.status == "COMPLETED") completed += pid
                if (delta <= 0) return@forEach
                perProd[pid] = (perProd[pid] ?: 0) + delta
                val t = Instant.ofEpochMilli(r.at).atZone(zone)
                perDay.merge(t.toLocalDate(), delta, Int::plus)
                perWeekday.merge(t.dayOfWeek, delta, Int::plus)
                perHour.merge(t.hour, delta, Int::plus)
                minutes += delta * if (items[pid]?.isMovie == true) MINUTES_PER_MOVIE else MINUTES_PER_EPISODE
            }
        }
        val genres = HashMap<String, Int>()
        perProd.forEach { (pid, n) -> items[pid]?.genres?.forEach { g -> genres.merge(g, n, Int::plus) } }
        val total = perProd.values.sum()
        val topGenre = genres.maxByOrNull { it.value }
        return Result(
            period = period,
            episodes = total,
            minutes = minutes,
            top = perProd.entries.sortedByDescending { it.value }.map { it.key to it.value },
            topGenre = topGenre?.key,
            genreShare = if (total > 0 && topGenre != null) (topGenre.value * 100 / total).coerceAtMost(100) else 0,
            activeDays = perDay.size,
            longestStreak = longestStreak(perDay.keys),
            favoriteWeekday = perWeekday.maxByOrNull { it.value }?.key,
            favoriteHour = perHour.maxByOrNull { it.value }?.key,
            completed = completed.toList(),
        )
    }

    fun longestStreak(days: Collection<LocalDate>): Int {
        val sorted = days.toSortedSet()
        var best = 0
        var run = 0
        var last: LocalDate? = null
        for (d in sorted) {
            run = if (last != null && d == last.plusDays(1)) run + 1 else 1
            best = maxOf(best, run)
            last = d
        }
        return best
    }

    /** «Personalidad» otaku según el género que más viste. */
    fun persona(genre: String?): Pair<String, String> = when (genre) {
        "Action" -> "Guerrero shōnen ⚔️" to "Lo tuyo son las peleas épicas y los power-ups."
        "Adventure" -> "Aventurero sin mapa 🗺️" to "Siempre listo para un viaje nuevo."
        "Comedy" -> "Rey de la comedia 😂" to "Si no te ríes, no cuenta."
        "Drama" -> "Corazón de cristal 💧" to "Te gustan las historias que pegan fuerte."
        "Fantasy" -> "Isekai lover 🧙" to "Otro mundo, otra vida, otro capítulo."
        "Mystery" -> "Detective de misterios 🕵️" to "Nadie te esconde una pista."
        "Psychological" -> "Mente maestra 🧠" to "Te encanta que la cabeza te explote."
        "Romance" -> "Alma romántica 💞" to "Shippeas más de lo que admites."
        "Sci-Fi" -> "Viajero del futuro 🚀" to "Mechas, ciberpunk y el espacio son tu casa."
        "Slice of Life" -> "Maestro del slice of life 🍵" to "Lo cotidiano también es mágico."
        "Sports" -> "Capitán del equipo 🏆" to "¡Ganbatte! Nunca te rindes."
        "Supernatural" -> "Cazador de lo sobrenatural 👻" to "Espíritus, maldiciones y Stands."
        "Horror" -> "Valiente de medianoche 🩸" to "El miedo no te asusta."
        "Music" -> "Idol en potencia 🎤" to "Tu vida tiene opening y ending."
        else -> "Otaku todoterreno 🍡" to "Ves de todo y todo te gusta."
    }

    /** «Sos de noche», etc. */
    fun hourLabel(hour: Int?): String = when (hour) {
        null -> "Sin horario favorito todavía"
        in 5..11 -> "Eres de mañana ☀️"
        in 12..18 -> "Eres de tarde 🍙"
        in 19..23 -> "Eres de noche 🌙"
        else -> "Eres de madrugada 🦉"
    }
}
