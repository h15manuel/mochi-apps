package com.mochi.guide.domain

/**
 * Qué obra de TMDB le corresponde a una temporada, para usar su imagen horizontal oficial en la tele. Solo se acepta si el
 * nombre coincide y es animación: antes que mostrar la imagen de otra serie, no se elige ninguna.
 */
object Horizontal {
    data class Candidata(val nombres: List<String>, val anio: Int?, val animacion: Boolean, val imagen: String?)

    private val TEMPORADA = Regex("(?i)[\\s:,-]*\\b((season|part|cour|temporada|parte)\\s*\\d+|\\d+(st|nd|rd|th)\\s+(season|part|cour)|(second|third|fourth|final)\\s+season)\\b.*$")

    /** El nombre como se busca: «The Apothecary Diaries Season 3» → «The Apothecary Diaries». */
    fun consulta(titulo: String): String = titulo.replace(TEMPORADA, "").trim().ifEmpty { titulo.trim() }

    /** Los demás nombres de la serie solo sirven si la temporada se llama igual: «Dragon Ball Super» no es «Dragon Ball». */
    fun nombres(titulo: String, deLaSerie: List<String>): List<String> {
        val base = llave(titulo)
        return (listOf(consulta(titulo)) + if (deLaSerie.any { llave(it) == base }) deLaSerie.map(::consulta) else emptyList())
            .filter { it.length >= 2 }.distinct()
    }

    /** Con varias del mismo nombre (una nueva versión), la que empezó antes que esta temporada y más cerca de ella. */
    fun elegir(nombres: List<String>, anio: Int?, candidatas: List<Candidata>): Candidata? {
        val buscados = nombres.map(::llave).filter { it.isNotEmpty() }.toSet()
        val iguales = candidatas.filter { c -> c.animacion && c.imagen != null && c.nombres.any { llave(it) in buscados } }
        if (anio == null) return iguales.firstOrNull()
        return iguales.filter { it.anio != null && it.anio <= anio + 1 }.maxByOrNull { it.anio!! }
    }

    private fun llave(t: String): String = consulta(t).lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "")
}
