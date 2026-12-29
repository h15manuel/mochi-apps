package com.mochi.guide.domain

/** Nombres propios: que la traducción no los toque y que una misma serie se escriba siempre igual. Funciones puras. */
object Nombres {
    /** Términos que la traducción automática rompe aunque no sean títulos («Stands» → «Soportes»). */
    private val GLOSARIO = listOf(Regex("\\bStands?\\b"))

    /** Texto con los nombres cambiados por marcas que el traductor deja intactas, y los nombres en orden. */
    data class Protegido(val texto: String, val nombres: List<String>)

    private fun marca(i: Int) = "ZQX${i + 1}"

    fun proteger(texto: String, terminos: Collection<String>): Protegido {
        val nombres = ArrayList<String>()
        var out = texto
        fun cambiar(re: Regex) {
            out = re.replace(out) { m ->
                val i = nombres.indexOf(m.value).takeIf { it >= 0 } ?: nombres.size.also { nombres += m.value }
                marca(i)
            }
        }
        terminos.map { it.trim() }.filter { it.length >= 3 && it.any(Char::isLetter) }.distinct()
            .sortedByDescending { it.length }
            .forEach { t -> cambiar(Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(t) + "(?![\\p{L}\\p{N}])")) }
        GLOSARIO.forEach(::cambiar)
        return Protegido(out, nombres)
    }

    /** Vuelve a poner los nombres. null si el traductor perdió o cambió alguna marca (entonces se traduce sin proteger). */
    fun restaurar(traducido: String, nombres: List<String>): String? {
        var out = traducido
        for (i in nombres.indices.reversed()) {
            val re = Regex("(?i)\\bZ\\s?Q\\s?X\\s?${i + 1}\\b")
            if (!re.containsMatchIn(out)) return null
            out = re.replace(out) { Regex.escapeReplacement(nombres[i]) }
        }
        return if (Regex("(?i)ZQX\\d").containsMatchIn(out)) null else out
    }

    /** Cómo cuenta cada carácter al comparar; vacío si no cuenta. «½» vale lo mismo que «1/2» («Ranma ½», «Ranma 1/2»). */
    private fun clave(c: Char): String = when {
        c == '×' -> "x"
        c == '½' -> "12"
        c.isLetterOrDigit() -> c.lowercase()
        else -> ""
    }
    private fun clave(s: String) = s.map(::clave).joinToString("")

    private val MEDIO_REPETIDO = Regex("^(\\s*(½|1/2)(?![\\p{L}\\p{N}]))+")

    /** Signos al final del nombre, con el espacio que los separe (el «!» de «Bocchi the Rock!», el « ☆» de «Lucky ☆»). */
    private fun cola(s: String) = s.trimEnd().takeLastWhile { clave(it).isEmpty() }

    /** ¿Es el mismo nombre escrito distinto (solo cambian «x»/«×», espacios, signos o mayúsculas)? */
    fun mismoNombre(a: String, b: String): Boolean = clave(a).isNotEmpty() && clave(a) == clave(b)

    /**
     * Forma única del nombre de la serie: de las variantes que son lo mismo salvo «x»/«×», espacios o mayúsculas,
     * se prefiere la que usa «×» (la oficial: «SPY×FAMILY»); si no, la primera.
     */
    fun nombreSerie(variantes: List<String?>): String? {
        val vs = variantes.filterNotNull().filter { it.isNotBlank() }
        val first = vs.firstOrNull() ?: return null
        return vs.filter { clave(it) == clave(first) }.firstOrNull { '×' in it } ?: first
    }

    /** Sin la aclaración «(TV)» que AniList pone al final de algunos títulos («JoJo's Bizarre Adventure (TV)»). */
    fun sinTv(titulo: String): String = titulo.replace(Regex("\\s*\\(TV\\)\\s*$", RegexOption.IGNORE_CASE), "").ifBlank { titulo }

    /** Cómo está escrito el nombre de la serie al principio de [titulo] («SPY×FAMILY» en «SPY×FAMILY Season 4»), o null. */
    fun prefijo(titulo: String, serie: String): String? {
        val k = clave(serie)
        if (k.length < 3) return null
        val acc = StringBuilder()
        for ((i, c) in titulo.withIndex()) {
            acc.append(clave(c))
            if (acc.length > k.length || !k.startsWith(acc)) return null
            if (acc.length == k.length) {
                if (titulo.getOrNull(i + 1)?.let { clave(it).isNotEmpty() } == true) return null
                val cola = cola(serie)
                val resto = titulo.substring(i + 1)
                return titulo.substring(0, i + 1) + (if (cola.isNotEmpty() && resto.startsWith(cola)) cola else "")
            }
        }
        return null
    }

    /**
     * Para lo ya guardado: el nombre de la ficha y de sus producciones con una sola forma. Devuelve el nombre nuevo de la
     * ficha y los títulos que cambian (por id); vacío si ya está todo igual.
     */
    fun unificarGuardado(ficha: String, producciones: Map<Long, String>): Pair<String, Map<Long, String>> {
        val base = sinTv(ficha)
        val variantes = listOf(base) + producciones.values.mapNotNull { prefijo(sinTv(it), base) }
        val serie = nombreSerie(variantes) ?: base
        val cambios = producciones.mapNotNull { (id, t) -> unificar(sinTv(t), serie).takeIf { it != t }?.let { id to it } }.toMap()
        return serie to cambios
    }

    /** Si [titulo] empieza con el nombre de la serie escrito de otra forma («SPY x FAMILY Season 3»), lo unifica. */
    fun unificar(titulo: String, serie: String): String {
        val k = clave(serie)
        if (k.length < 3) return titulo
        val acc = StringBuilder()
        for ((i, c) in titulo.withIndex()) {
            acc.append(clave(c))
            if (acc.length > k.length || !k.startsWith(acc)) return titulo
            if (acc.length == k.length) {
                var resto = titulo.substring(i + 1)
                if (resto.firstOrNull()?.let { clave(it).isNotEmpty() } == true) return titulo
                // Los signos del final del nombre («!» de «Bocchi the Rock!») ya van en [serie]: no se repiten.
                val cola = cola(serie)
                // También repara lo que la 0.16–0.22 haya guardado con el signo repetido («Bocchi the Rock!!»).
                if (cola.isNotEmpty()) while (resto.startsWith(cola)) resto = resto.removePrefix(cola)
                // Hasta la b204 el «½» se agregaba otra vez en cada pasada («Ranma ½ ½ ½»): se quitan los que sobran.
                if (serie.trimEnd().endsWith('½')) resto = resto.replace(MEDIO_REPETIDO, "")
                return serie + resto
            }
        }
        return titulo
    }
}
