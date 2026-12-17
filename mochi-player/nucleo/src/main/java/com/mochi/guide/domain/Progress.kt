package com.mochi.guide.domain

import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking

/**
 * Reglas del progreso. Funciones puras (sin Android) para poder probarlas.
 * - Cada producción tiene su propio progreso: nada de acá toca otras producciones.
 * - El progreso se puede corregir hacia atrás.
 * - Con total desconocido nunca se marca «Completado» solo.
 */
object Progress {

    fun fresh(now: Long) = Tracking(Status.PENDING, 0, null, "", false, null, null, now)

    fun setEpisode(current: Tracking?, episode: Int, total: Int?, now: Long): Tracking {
        val base = current ?: fresh(now)
        val max = total?.takeIf { it > 0 }
        val ep = episode.coerceAtLeast(0).let { if (max != null) it.coerceAtMost(max) else it }
        var status = base.status
        var started = base.startedAt
        var finished = base.finishedAt
        if (ep > 0 && started == null) started = now
        when {
            max != null && ep == max -> {
                if (status != Status.COMPLETED) finished = now
                status = Status.COMPLETED
            }
            status == Status.COMPLETED -> {
                status = Status.WATCHING
                finished = null
            }
            ep > base.episode && status in setOf(Status.PENDING, Status.PAUSED, Status.DROPPED) ->
                status = Status.WATCHING
        }
        return base.copy(status = status, episode = ep, startedAt = started, finishedAt = finished, updatedAt = now)
    }

    fun setStatus(current: Tracking?, status: Status, total: Int?, now: Long): Tracking {
        val base = current ?: fresh(now)
        val max = total?.takeIf { it > 0 }
        var ep = base.episode
        var started = base.startedAt
        var finished = base.finishedAt
        when (status) {
            Status.COMPLETED -> {
                if (max != null) ep = max
                if (base.status != Status.COMPLETED || finished == null) finished = now
                if (started == null) started = now
            }
            Status.WATCHING -> {
                if (started == null) started = now
                if (max != null && ep >= max) ep = max - 1
                finished = null
            }
            // Repetir: vuelve al episodio 0 y conserva la fecha en que se terminó la primera vez.
            Status.REWATCHING -> ep = 0
            else -> Unit
        }
        return base.copy(status = status, episode = ep, startedAt = started, finishedAt = finished, updatedAt = now)
    }

    /** Fracción 0..1, o null si no se conoce el total. */
    fun fraction(t: Tracking?, total: Int?): Float? {
        val max = total?.takeIf { it > 0 } ?: return null
        return ((t?.episode ?: 0).toFloat() / max).coerceIn(0f, 1f)
    }

    /** Resumen de la franquicia: solo lee, nunca cambia registros individuales. */
    data class Summary(val total: Int, val completed: Int, val inLibrary: Int, val current: Production?)

    fun summary(items: List<Production>): Summary = Summary(
        total = items.size,
        completed = items.count { it.tracking?.status == Status.COMPLETED },
        inLibrary = items.count { it.tracking != null },
        current = items
            .filter { it.tracking?.status == Status.WATCHING || it.tracking?.status == Status.REWATCHING }
            .maxByOrNull { it.tracking!!.updatedAt },
    )

    /**
     * El capítulo que toca ver: el que sigue al último visto (el 1 si no empezaste). null si ya viste todos o si todavía
     * no sale, con la misma regla que marcar ([Marcar.noSale]; [ahora] en segundos). Lo usan «Reproducir» de la ficha y
     * la IA: una sola regla.
     */
    fun siguiente(p: Production, ahora: Long): Int? {
        val e = (p.tracking?.episode ?: 0) + 1
        val total = p.totalEpisodes
        if (total != null && total > 0 && e > total) return null
        if (Marcar.noSale(p, e, ahora * 1000) != null) return null
        // Aunque la hora del próximo ya pasó (datos sin actualizar), del siguiente a ese no se sabe nada todavía
        val sale = p.nextEpisode
        if (sale != null && sale > 0 && e > sale) return null
        return e
    }

    fun episodeLabel(t: Tracking?, total: Int?): String {
        val ep = t?.episode ?: 0
        // Sin total conocido y sin empezar: «Sin empezar» en vez de un «Ep. 0» seco.
        return if (total != null && total > 0) "$ep de $total" else if (ep == 0) "Sin empezar" else "Ep. $ep"
    }
}
