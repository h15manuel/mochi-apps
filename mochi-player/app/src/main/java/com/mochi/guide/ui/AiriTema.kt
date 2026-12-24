package com.mochi.guide.ui

import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.player.AiriCasa

/** De qué puede hablar Airi. En [datos], lo que no se sabe va en null y ella no lo dice. */
internal class Tema(val tipo: Int, val clave: String, val titulo: String, val datos: Array<Array<String?>>)

/** De qué serie de la biblioteca habla lo elegido, por su nombre exacto. null = no es de la biblioteca o no hay nada seguro que decir. */
internal fun temaDe(textos: List<String>, franquicias: List<Franchise>, producciones: List<Production>): Tema? {
    for (t in textos) {
        if (t.length < 3) continue
        val f = franquicias.firstOrNull { it.title.equals(t, ignoreCase = true) }
            // Una «Temporada 2» puede ser de cualquiera: por el nombre de la temporada, solo si es de una sola serie.
            ?: producciones.filter { it.title.equals(t, ignoreCase = true) }.map { it.franchiseId }.distinct().singleOrNull()?.let { id -> franquicias.firstOrNull { it.id == id } } ?: continue
        return temaDe(f, producciones.filter { it.franchiseId == f.id })
    }
    return null
}

internal fun temaDe(f: Franchise, suyas: List<Production>): Tema? {
    val viendo = suyas.firstOrNull { it.tracking?.status == Status.WATCHING || it.tracking?.status == Status.REWATCHING }
    if (viendo != null) {
        val vistos = viendo.tracking!!.episode; val total = viendo.totalEpisodes?.takeIf { it > 1 }
        // Al día (o ya sin capítulos): no hay uno que «toque».
        if (total != null && vistos >= total || viendo.nextEpisode?.let { vistos + 1 >= it } == true) return null
        val nota = viendo.scores.firstOrNull { it.scale == 10 }?.let { String.format(java.util.Locale.forLanguageTag("es-CL"), "%.1f", it.value) }
        return Tema(AiriCasa.VIENDO, "p${viendo.id}", f.title, arrayOf(
            arrayOf("n", "${vistos + 1}"), arrayOf("total", total?.toString()), arrayOf("quedan", total?.let { "${it - vistos}" }), arrayOf("nota", nota),
        ))
    }
    if (suyas.isEmpty() || suyas.any { it.tracking?.status != Status.COMPLETED }) return null
    val total = suyas.singleOrNull()?.totalEpisodes?.takeIf { it > 1 }
    return Tema(AiriCasa.TERMINADA, "f${f.id}", f.title, arrayOf(arrayOf("total", total?.toString())))
}
