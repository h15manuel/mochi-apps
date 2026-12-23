package com.mochi.guide.domain

import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import java.text.Normalizer

/**
 * Qué serie y qué temporada de tu biblioteca pide la IA. Sin adivinar: el nombre tiene que ser uno de los títulos de la
 * serie (sin importar mayúsculas, tildes ni signos), y si dos series calzan, no se elige ninguna. La IA manda los títulos
 * reales (español, inglés y japonés en letras latinas), como ya hace con «player_ver_anime».
 */
object PedidoIA {
    fun normalizar(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ").trim()

    sealed interface Serie {
        data class Una(val franquicia: Franchise) : Serie
        data class Varias(val titulos: List<String>) : Serie
        data object Ninguna : Serie
    }

    fun serie(franquicias: List<Franchise>, nombres: List<String>): Serie {
        val pedidos = nombres.map(::normalizar).filter { it.length >= 2 }.toSet()
        if (pedidos.isEmpty()) return Serie.Ninguna
        val calzan = franquicias.filter { f ->
            (listOf(f.title) + f.altTitles.split(",")).map(::normalizar).any { it in pedidos }
        }
        return when (calzan.size) {
            0 -> Serie.Ninguna
            1 -> Serie.Una(calzan[0])
            else -> Serie.Varias(calzan.map { it.title })
        }
    }

    /**
     * La temporada: la [temporada]-ésima (1 = la primera) si se pidió; si no, la que estás viendo; si no hay, la única
     * temporada. null si hay que preguntar cuál.
     */
    fun produccion(deLaSerie: List<Production>, temporada: Int?): Production? {
        val temporadas = deLaSerie.filter { it.kind == Kind.SEASON }.sortedBy { it.sortOrder }
        if (temporada != null) return temporadas.getOrNull(temporada - 1)
        if (temporadas.isEmpty()) return deLaSerie.singleOrNull()   // solo una película u OVA: esa
        // La temporada que estás viendo; si ves dos a la vez, no se adivina: se pregunta (null)
        val viendo = temporadas.filter { it.tracking?.status == Status.WATCHING || it.tracking?.status == Status.REWATCHING }
        if (viendo.isNotEmpty()) return viendo.singleOrNull()
        return temporadas.singleOrNull()
    }
}
