package com.mochi.guide.domain

/**
 * Capítulos que ya salieron en Japón y esperan llegar a AnimeAV1 para avisar (el aviso sale cuando se puede ver).
 * Reglas puras, sin Android: cada cuánto se vuelve a mirar y cuándo se deja de esperar.
 *  - Las primeras 6 horas, cada 30 minutos; después, cada 3 horas; a las 48 horas se avisa una vez que no llegó.
 */
object Espera {
    const val MIN = 60_000L
    const val HORA = 60 * MIN
    const val PRIMERAS = 6 * HORA
    const val TOPE = 48 * HORA

    /**
     * [salio]: cuándo sale o salió en Japón (ms). [proxima]: cuándo volver a mirar (ms). [dudoso]: la última vez no se
     * pudo comprobar (sin red, sitio caído o sin certeza), que no es lo mismo que «todavía no llega».
     */
    data class Pendiente(val produccion: Long, val episodio: Int, val salio: Long, val proxima: Long, val dudoso: Boolean = false) {
        val clave get() = "$produccion-$episodio"
    }

    /** Cuándo volver a mirar después de no encontrarlo [ahora]; null si ya pasaron 48 horas (dejar de esperar). */
    fun proxima(salio: Long, ahora: Long): Long? {
        val edad = ahora - salio
        if (edad >= TOPE) return null
        val paso = if (edad < PRIMERAS) 30 * MIN else 3 * HORA
        return minOf(ahora + paso, salio + TOPE)
    }

    /** Se guarda como texto: una línea por capítulo, «producción|episodio|salió|próxima». Lo que no se entiende se ignora. */
    fun codificar(l: List<Pendiente>): String =
        l.takeLast(MAX).joinToString("\n") { "${it.produccion}|${it.episodio}|${it.salio}|${it.proxima}" + if (it.dudoso) "|?" else "" }

    fun leer(s: String?): List<Pendiente> = s.orEmpty().split('\n').mapNotNull { linea ->
        val p = linea.split('|')
        if (p.size != 4 && !(p.size == 5 && p[4] == "?")) return@mapNotNull null
        val prod = p[0].toLongOrNull(); val ep = p[1].toIntOrNull(); val salio = p[2].toLongOrNull(); val prox = p[3].toLongOrNull()
        if (prod == null || ep == null || ep < 1 || salio == null || prox == null) null else Pendiente(prod, ep, salio, prox, p.size == 5)
    }.distinctBy { it.clave }

    /** Suma lo que acaba de salir, sin repetir lo que ya espera. Se mira al tiro ([ahora]). */
    fun sumar(l: List<Pendiente>, produccion: Long, episodio: Int, salio: Long, ahora: Long): List<Pendiente> =
        if (l.any { it.produccion == produccion && it.episodio == episodio }) l else l + Pendiente(produccion, episodio, salio, ahora)

    /**
     * Anota un capítulo que todavía no sale ([salio] en el futuro), para mirarlo a esa hora aunque la ficha cambie
     * antes el «próximo capítulo» al siguiente. Si ya estaba anotado y aún no sale, se corrige la hora (se atrasó o adelantó).
     */
    fun anotar(l: List<Pendiente>, produccion: Long, episodio: Int, salio: Long, ahora: Long): List<Pendiente> {
        val ya = l.firstOrNull { it.produccion == produccion && it.episodio == episodio }
            ?: return l + Pendiente(produccion, episodio, salio, salio)
        if (ya.salio <= ahora || ya.salio == salio) return l
        return l.map { if (it === ya) it.copy(salio = salio, proxima = salio) else it }
    }

    /** Cuántos se guardan como máximo (los más viejos salen primero). */
    const val MAX = 60
}
