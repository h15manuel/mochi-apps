package com.mochi.guide.domain

import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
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
    /** Un ending que empieza antes de esto es un dato malo. */
    const val ENDING_MINIMO = 0.75

    enum class Paso { MARCAR, PREGUNTAR, NADA }

    /**
     * Qué hacer al terminar [episodio] si ibas en [actual]. Se marca solo si es el siguiente, si los del medio están en
     * [vistos] (los viste en el reproductor) o si no llevabas cuenta: empezaste antes en otra parte. Yendo en el 3, ver el 8
     * no marca solo: diría que viste del 4 al 7.
     */
    fun paso(actual: Int, episodio: Int, vistos: Set<Int> = emptySet()): Paso = when {
        episodio <= actual -> Paso.NADA
        actual == 0 || (actual + 1 until episodio).all { it in vistos } -> Paso.MARCAR
        else -> Paso.PREGUNTAR
    }

    /** Vínculo guardado con MyAnimeList. [parteAnilist] es 0 si la temporada tiene una sola parte. */
    data class Vinculo(val productionId: Long, val parteAnilist: Int, val mal: Int)

    data class Donde(val productionId: Long, val episodio: Int)

    /**
     * Una temporada que el sitio no separa: sus capítulos siguen después de los [antes] de la anterior, en la serie [mal], que
     * entonces tiene [total] (Ranma ½ de 1989: 18 + 143 = 161; idea de Nacho, 26/12).
     */
    data class Continua(val mal: Int, val antes: Int, val total: Int)

    /** Capítulos de una temporada terminada y de una sola parte: solo así la suma es segura. */
    private fun cerrada(p: Production): Int? =
        p.totalEpisodes?.takeIf { it > 0 && p.kind == Kind.SEASON && p.airingStatus == "FINISHED" && p.parts.size <= 1 }

    /**
     * ¿Va [p] a continuación de su anterior? Solo si no tiene número de MyAnimeList, es la secuela directa de una temporada
     * que sí lo tiene y las dos terminaron. Que la suma sea la del sitio lo comprueba [SePuedeVer].
     */
    fun continua(p: Production, producciones: List<Production>, vinculosDe: (Long) -> List<Vinculo>): Continua? {
        val propios = cerrada(p) ?: return null
        if (p.relation != Relation.SEQUEL || p.relatedTo == null) return null
        val a = producciones.firstOrNull { it.id == p.relatedTo && it.franchiseId == p.franchiseId } ?: return null
        val antes = cerrada(a) ?: return null
        if (vinculosDe(p.id).any { it.mal > 0 }) return null
        val mal = vinculosDe(a.id).map { it.mal }.filter { it > 0 }.distinct().singleOrNull() ?: return null
        return Continua(mal, antes, antes + propios)
    }

    /** La temporada que sigue a [a] dentro de la misma serie del sitio, o null (también si hay más de una posible). */
    fun siguiente(a: Production, producciones: List<Production>, vinculosDe: (Long) -> List<Vinculo>): Pair<Production, Continua>? =
        producciones.filter { it.relatedTo == a.id }.mapNotNull { q -> continua(q, producciones, vinculosDe)?.let { q to it } }.singleOrNull()

    /**
     * @param endingMs inicio del ending (AniSkip), o null. Uno antes del 75 % del video es un dato malo y se ignora.
     * @param reproducidoMs contenido reproducido de verdad (ver [Reproducido])
     */
    fun terminado(posicionMs: Long, duracionMs: Long, endingMs: Long?, reproducidoMs: Long): Boolean {
        if (duracionMs <= 0 || posicionMs < 0) return false // en vivo o sin datos
        if (reproducidoMs < duracionMs * MINIMO_REAL) return false
        val ending = endingMs?.takeIf { it >= duracionMs * ENDING_MINIMO && it < duracionMs }
        return posicionMs >= minOf(ending ?: Long.MAX_VALUE, (duracionMs * CASI_TODO).toLong())
    }

    /**
     * Temporada y episodio de tu biblioteca para el capítulo [numero] de la serie [mal]. En una temporada partida suma
     * las partes anteriores. null si no está, si es un capítulo «12.5», o si falta un dato para estar seguro.
     * Con [vinculosDe], un número que pasa del total puede ser de la temporada que sigue ([continua]). [ultimo]: el último
     * capítulo que publica el sitio; si se sabe (mayor que 0), tiene que ser justo la suma de las dos.
     */
    fun ubicar(
        producciones: List<Production>, vinculos: List<Vinculo>, mal: Int, numero: Double, ultimo: Int = 0,
        vinculosDe: ((Long) -> List<Vinculo>)? = null,
    ): Donde? {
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
        if (deLaParte != null && deLaParte > 0 && n > deLaParte) {
            val (q, c) = vinculosDe?.let { siguiente(p, producciones, it) } ?: return null
            return if (n <= c.total && (ultimo <= 0 || ultimo == c.total)) Donde(q.id, n - c.antes) else null
        }
        val episodio = antes + n
        if (p.totalEpisodes != null && p.totalEpisodes > 0 && episodio > p.totalEpisodes) return null
        return Donde(p.id, episodio)
    }

    /** Dónde ver un capítulo en un sitio que numera cada parte desde 1 (AnimeAV1): serie [mal] y su capítulo [numero]. */
    data class EnSitio(val mal: Int, val numero: Int)

    /**
     * Lo inverso de [ubicar]: el [episodio] de tu biblioteca (contado desde el inicio de la temporada) en el sitio.
     * null si falta un dato para estar seguro (el total de una parte anterior o el número de MyAnimeList de la parte).
     * [sigue]: si la temporada va a continuación de la anterior ([continua]).
     */
    fun enSitio(p: Production, vinculos: List<Vinculo>, episodio: Int, sigue: Continua? = null): EnSitio? {
        if (episodio < 1) return null
        val propios = vinculos.filter { it.productionId == p.id && it.mal > 0 }
        if (propios.isEmpty() && sigue != null) {
            return if (episodio <= sigue.total - sigue.antes) EnSitio(sigue.mal, sigue.antes + episodio) else null
        }
        if (p.parts.size <= 1) {
            val v = propios.filter { it.parteAnilist == 0 }.distinctBy { it.mal }.singleOrNull()
                ?: propios.distinctBy { it.mal }.singleOrNull() ?: return null
            if (p.totalEpisodes != null && p.totalEpisodes > 0 && episodio > p.totalEpisodes) return null
            return EnSitio(v.mal, episodio)
        }
        var antes = 0
        for ((i, parte) in p.parts.withIndex()) {
            val e = parte.episodes
            // Sin el total de esta parte solo se sabe si es la última: si no, el capítulo podría estar en la siguiente.
            if (e == null && i < p.parts.lastIndex) return null
            if (e == null || episodio <= antes + e) {
                val v = propios.firstOrNull { it.parteAnilist == parte.anilistId } ?: return null
                return EnSitio(v.mal, episodio - antes)
            }
            antes += e
        }
        return null
    }

    /** El seguimiento con [episodio] marcado, o null si no hay nada que subir. Nunca baja. */
    fun subir(actual: Tracking, episodio: Int, total: Int?, ahora: Long): Tracking? =
        if (episodio <= actual.episode) null
        else Progress.setEpisode(actual, episodio, total, ahora).takeIf { it.episode > actual.episode }
}

/**
 * Lo que se vio de verdad, como tramos del video: los saltos no cuentan y ver dos veces lo mismo no suma.
 * Los tramos se guardan junto al minuto del capítulo ([texto]), para que verlo en dos ratos también cuente.
 * Al marcar el capítulo hay que empezar de cero, para que repetir la serie no herede lo visto.
 */
class Reproducido(guardado: String? = null) {
    private val tramos = ArrayList<LongArray>()
    private var posicion = -1L
    private var hora = 0L

    init {
        guardado?.split(',')?.forEach { t ->
            val ab = t.split('-')
            val a = ab.getOrNull(0)?.toLongOrNull(); val b = ab.getOrNull(1)?.toLongOrNull()
            if (a != null && b != null && a in 0 until b) agregar(a, b)
        }
    }

    /** Milisegundos distintos del video que se reprodujeron. */
    val vistoMs: Long get() = tramos.sumOf { it[1] - it[0] }

    /** Para guardar: «inicio-fin,inicio-fin». */
    fun texto(): String = tramos.joinToString(",") { "${it[0]}-${it[1]}" }

    /** Llamar seguido (cada segundo, más o menos). [reloj] es un reloj que no retrocede (elapsedRealtime). */
    fun avance(posicionMs: Long, reloj: Long, reproduciendo: Boolean, velocidad: Float) {
        val antes = posicion
        val real = reloj - hora
        posicion = if (reproduciendo) posicionMs else -1L
        hora = reloj
        if (!reproduciendo || antes < 0 || real <= 0) return
        val paso = posicionMs - antes
        // Más de lo que el video puede avanzar en ese rato es un salto, no algo que se vio.
        if (paso in 1..(real * velocidad.coerceAtLeast(0.1f) + MARGEN_MS).toLong()) agregar(antes, posicionMs)
    }

    private fun agregar(a: Long, b: Long) {
        var ini = a; var fin = b
        val it = tramos.iterator()
        while (it.hasNext()) {
            val t = it.next()
            if (t[1] < ini || t[0] > fin) continue   // no se tocan
            ini = minOf(ini, t[0]); fin = maxOf(fin, t[1]); it.remove()
        }
        val i = tramos.indexOfFirst { it[0] > ini }.let { if (it < 0) tramos.size else it }
        tramos.add(i, longArrayOf(ini, fin))
        // Con muchos huecos chicos se juntan los dos tramos más cercanos: el texto guardado no crece sin fin.
        while (tramos.size > MAX_TRAMOS) {
            val k = (0 until tramos.size - 1).minBy { tramos[it + 1][0] - tramos[it][1] }
            tramos[k] = longArrayOf(tramos[k][0], tramos[k + 1][1]); tramos.removeAt(k + 1)
        }
    }

    private companion object { const val MARGEN_MS = 750; const val MAX_TRAMOS = 64 }
}
