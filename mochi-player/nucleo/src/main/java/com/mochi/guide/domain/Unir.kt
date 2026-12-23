package com.mochi.guide.domain

import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking

/**
 * Progreso de una temporada que llega partida (AniList publica «parte 1» y «parte 2») al unirla en una sola fila.
 * Antes se recorría parte por parte y se cortaba en el primer hueco: si seguías solo la parte 2, o si la temporada ya
 * estaba unida y llegaba una parte nueva, tu progreso se perdía. Ahora cada fila aporta lo que sabe y gana lo más avanzado.
 */
object Unir {
    /**
     * Lo que se sabe de una fila. [indice] es su parte (0 = la primera). [yaUnida]: la fila ya cubría varias partes, así
     * que su episodio cuenta desde el inicio de la temporada.
     */
    data class Fila(val indice: Int, val t: Tracking, val yaUnida: Boolean)

    data class Progreso(val status: Status, val episode: Int, val startedAt: Long?, val finishedAt: Long?, val updatedAt: Long)

    /** [episodios]: capítulos de cada parte, en orden (null si no se sabe). null si no hay ninguna fila con seguimiento. */
    fun progreso(episodios: List<Int?>, filas: List<Fila>): Progreso? {
        if (filas.isEmpty()) return null
        fun antes(i: Int): Int? = episodios.take(i).let { l -> if (l.all { it != null }) l.sumOf { it!! } else null }
        val total = antes(episodios.size)
        // Episodio contado desde el inicio de la temporada; null si falta el total de una parte anterior.
        val desdeInicio = filas.map { f ->
            // Una parte sin empezar no dice que viste las anteriores: no suma (si no, «pendiente» daría 12 vistos).
            if (!f.yaUnida && f.indice > 0 && f.t.episode == 0 && f.t.status != Status.COMPLETED) return@map f to null
            val base = if (f.yaUnida) 0 else antes(f.indice)
            val propio = if (!f.yaUnida && f.t.status == Status.COMPLETED) episodios.getOrNull(f.indice) ?: f.t.episode else f.t.episode
            f to base?.let { it + propio }
        }
        val conDato = desdeInicio.filter { it.second != null }
        // Sin forma de sumar: se queda con lo que dice la fila más avanzada, que es lo menos que viste.
        val (mejor, episodio) = conDato.maxByOrNull { it.second!! }?.let { it.first to it.second!! }
            ?: filas.maxBy { it.t.episode }.let { it to it.t.episode }
        val completa = (total != null && total > 0 && episodio >= total) ||
            // Una fila ya unida y terminada cubría las partes de antes: si llegó una nueva, la temporada sigue abierta.
            (mejor.t.status == Status.COMPLETED && !mejor.yaUnida && mejor.indice == episodios.lastIndex)
        val status = when {
            completa -> Status.COMPLETED
            mejor.t.status == Status.COMPLETED -> Status.WATCHING // terminó una parte, no la temporada
            else -> mejor.t.status
        }
        return Progreso(
            status = status,
            episode = if (completa && total != null && total > 0) maxOf(episodio, total) else episodio,
            startedAt = filas.mapNotNull { it.t.startedAt }.minOrNull(),
            finishedAt = if (completa) filas.mapNotNull { it.t.finishedAt }.maxOrNull() else null,
            updatedAt = filas.maxOf { it.t.updatedAt },
        )
    }
}
