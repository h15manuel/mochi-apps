package com.mochi.guide.domain

/** Mensajes para Nacho en lenguaje simple (sin nombres técnicos ni códigos). Funciones puras, con pruebas. */
object Mensajes {
    /** Mensajes de las fuentes («AniList respondió 503», «Kitsu respondió 500»…) en lenguaje simple. */
    fun amable(m: String?): String = when {
        m == null -> "No pude traer los datos 😵 Prueba de nuevo en un ratito."
        m.contains("limitando", true) -> "Muchas búsquedas seguidas 😅 Espera un minuto y prueba de nuevo."
        m.contains("no encontró", true) -> "No encontré ese anime 🤔"
        m.contains("rechazó", true) -> "La clave guardada no funciona 🔑 Revísala en Ajustes → Fuentes y claves."
        m.contains("sin conexión", true) -> "Parece que no hay conexión 📡 Prueba de nuevo en un ratito."
        m.contains("respondió", true) || m.contains(":") || m.contains("no devolvió", true) ->
            "La fuente de datos no responde ahora 😵 Prueba de nuevo en un ratito."
        else -> m
    }
}
