package com.mochi.guide.domain

import java.net.URLEncoder

/**
 * Servicios de streaming con botón en la ficha. Solo aparecen si JustWatch (vía TMDB) dice que el anime ESTÁ en ese
 * servicio en Chile, por suscripción o gratis: nunca un botón que no lleve a nada. Funciones puras.
 */
object Servicios {
    data class Servicio(
        val id: String,
        val nombre: String,
        /** Apps del servicio, de teléfono y de tele (la primera instalada es la que se abre). */
        val paquetes: List<String>,
        /** Búsqueda en la web del servicio (o en su app, si la acepta). */
        private val busqueda: String,
        private val coincide: (String) -> Boolean,
    ) {
        fun urlBusqueda(titulo: String): String = busqueda + URLEncoder.encode(titulo, "UTF-8").replace("+", "%20")
        fun es(nombreProveedor: String): Boolean = coincide(nombreProveedor.trim().lowercase())
    }

    /** Formas de verlo que cuentan como «está ahí» (no arriendo ni compra). */
    val TIPOS = setOf("Suscripción", "Gratis", "Gratis con anuncios")

    /** «Crunchyroll Amazon Channel» y parecidos: piden otra suscripción dentro de otra app; no cuentan. */
    private fun canal(n: String) = "channel" in n

    val TODOS: List<Servicio> = listOf(
        Servicio("crunchyroll", "Crunchyroll", listOf("com.crunchyroll.crunchyroid"), "https://www.crunchyroll.com/search?q=") { it.startsWith("crunchyroll") && !canal(it) },
        Servicio("netflix", "Netflix", listOf("com.netflix.mediaclient", "com.netflix.ninja"), "https://www.netflix.com/search?q=") { it.startsWith("netflix") },
        Servicio("disney", "Disney+", listOf("com.disney.disneyplus"), "https://www.disneyplus.com/search?q=") { it.startsWith("disney") && !canal(it) },
        Servicio("prime", "Prime Video", listOf("com.amazon.avod.thirdpartyclient", "com.amazon.amazonvideo.livingroom"), "https://www.primevideo.com/search?phrase=") {
            it == "amazon prime video" || it == "prime video" || it.startsWith("amazon prime video with")
        },
        Servicio("max", "Max", listOf("com.wbd.stream", "com.hbo.hbonow"), "https://play.max.com/search?q=") { it == "max" || it == "hbo max" || it.startsWith("max ") && !canal(it) },
        Servicio("paramount", "Paramount+", listOf("com.cbs.app", "com.cbs.ott"), "https://www.paramountplus.com/search/?q=") { it.startsWith("paramount") && !canal(it) },
        Servicio("apple", "Apple TV+", listOf("com.apple.atve.androidtv.appletv", "com.apple.android.tv"), "https://tv.apple.com/search?term=") {
            it == "apple tv+" || it == "apple tv plus"
        },
        Servicio("pluto", "Pluto TV", listOf("tv.pluto.android"), "https://pluto.tv/latam/search/details?query=") { it.startsWith("pluto") },
    )

    /** Servicios donde está disponible, en el orden de [TODOS], sin repetir y sin los que escondiste. */
    fun disponibles(proveedores: List<Pair<String, String>>, ocultos: Set<String> = emptySet()): List<Servicio> {
        val ok = proveedores.filter { (_, tipo) -> tipo in TIPOS }.map { it.first }
        return TODOS.filter { s -> s.id !in ocultos && ok.any(s::es) }
    }
}
