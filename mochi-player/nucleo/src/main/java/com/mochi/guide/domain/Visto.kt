package com.mochi.guide.domain

import com.mochi.guide.data.Production
import com.mochi.guide.data.Tracking

/**
 * Cuándo un capítulo que se reprodujo cuenta como visto, y en qué temporada de tu biblioteca va. Funciones puras
 * (pruebas en VistoTest). Ante cualquier duda devuelve null: es mejor no marcar que marcar mal.
 */
object Visto {
    /** Parte del video desde la que se da por terminado si no se conoce el ending. */
    const val CASI_TODO = 0.90
    /** Parte que hay que haber reproducido de verdad: adelantar hasta el final no marca. */
    const val MINIMO_REAL = 0.50

    /** Vínculo guardado con MyAnimeList. [parteAnilist] es 0 si la temporada tiene una sola parte. */
    data class Vinculo(val productionId: Long, val parteAnilist: Int, val mal: Int)

    data class Donde(val productionId: Long, val episodio: Int)

    /**
     * @param endingMs inicio del ending (AniSkip), o null. Uno antes de la mitad del video es un dato malo y se ignora.
     * @param reproducidoMs contenido reproducido de verdad (ver [Reproducido])
     */
    fun terminado(posicionMs: Long, duracionMs: Long, endingMs: Long?, reproducidoMs: Long): Boolean {
        if (duracionMs <= 0 || posicionMs < 0) return false // en vivo o sin datos
        if (reproducidoMs < duracionMs * MINIMO_REAL) return false
        val ending = endingMs?.takeIf { it >= duracionMs / 2 && it < duracionMs }
        return posicionMs >= minOf(ending ?: Long.MAX_VALUE, (duracionMs * CASI_TODO).toLong())
    }

    /**
     * Temporada y episodio de tu biblioteca para el capítulo [numero] de la serie [mal]. En una temporada partida suma
     * las partes anteriores. null si no está, si es un capítulo «12.5», o si falta un dato para estar seguro.
     */
    fun ubicar(producciones: List<Production>, vinculos: List<Vinculo>, mal: Int, numero: Double): Donde? {
        val n = numero.toInt()
        if (mal <= 0 || n < 1 || n.toDouble() != numero) return null
        val v = vinculos.filter { it.mal == mal }.distinct().singleOrNull() ?: return null
        val p = producciones.firstOrNull { it.id == v.productionId } ?: return null
        val antes: Int
        val deLaParte: Int?
        if (v.parteAnilist == 0) {
            // Con varias partes hay que saber cuál es: sin eso, el 3 podría ser el 15.
            if (p.parts.size > 1) return null
            antes = 0; deLaParte = p.totalEpisodes
        } else {
            val i = p.parts.indexOfFirst { it.anilistId == v.parteAnilist }
            if (i < 0) return null
            antes = p.parts.take(i).sumOf { it.episodes ?: return null }
            deLaParte = p.parts[i].episodes
        }
        if (deLaParte != null && deLaParte > 0 && n > deLaParte) return null
        val episodio = antes + n
        if (p.totalEpisodes != null && p.totalEpisodes > 0 && episodio > p.totalEpisodes) return null
        return Donde(p.id, episodio)
    }

    /** El seguimiento con [episodio] marcado, o null si no hay nada que subir. Nunca baja. */
    fun subir(actual: Tracking, episodio: Int, total: Int?, ahora: Long): Tracking? =
        if (episodio <= actual.episode) null
        else Progress.setEpisode(actual, episodio, total, ahora).takeIf { it.episode > actual.episode }
}

/**
 * Cuenta el contenido que se vio de verdad: suma lo que avanza el video mientras se reproduce y descarta los saltos.
 * [acumuladoMs] se guarda junto al minuto del capítulo, para que verlo en dos ratos también cuente.
 */
class Reproducido(acumuladoMs: Long = 0L) {
    var acumuladoMs: Long = acumuladoMs.coerceAtLeast(0L)
        private set
    private var posicion = -1L
    private var hora = 0L

    /** Llamar seguido (cada segundo, más o menos). [reloj] es un reloj que no retrocede (elapsedRealtime). */
    fun avance(posicionMs: Long, reloj: Long, reproduciendo: Boolean, velocidad: Float) {
        val antes = posicion
        val real = reloj - hora
        posicion = if (reproduciendo) posicionMs else -1L
        hora = reloj
        if (!reproduciendo || antes < 0 || real <= 0) return
        val paso = posicionMs - antes
        // Más de lo que el video puede avanzar en ese rato es un salto, no algo que se vio.
        if (paso in 1..(real * velocidad.coerceAtLeast(0.1f) + MARGEN_MS).toLong()) acumuladoMs += paso
    }

    private companion object { const val MARGEN_MS = 750 }
}
