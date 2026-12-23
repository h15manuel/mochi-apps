package com.mochi.guide.domain

/**
 * Cómo habla Mochi Guide: cercana y juguetona, con un toque otaku (inspirada en Airi de Mochi Home), siempre en
 * rioplatense. Funciones puras para poder probarlas.
 */
object Kawaii {
    data class Greeting(val title: String, val subtitle: String)

    /** Saludo según la hora (0–23) y el apodo. [seed] elige la variante (p. ej. el día del año) para que no cambie a cada rato. */
    fun greeting(name: String, hour: Int, seed: Int = 0): Greeting {
        val n = name.trim().ifBlank { "nakama" }
        val options = when (hour) {
            in 5..11 -> listOf(
                Greeting("¡Ohayō, $n! ☀️", "¿Arrancamos el día con un capítulo?"),
                Greeting("¡Buen día, $n-chan! 🌸", "El desayuno pide un opening, ¿no?"),
                Greeting("¡Ohayō, $n! 🍙", "Hoy es un buen día para ponerse al día."),
            )
            in 12..18 -> listOf(
                Greeting("¡Konnichiwa, $n! 🍡", "¿Qué toca ver hoy?"),
                Greeting("¡Hola, $n-chan! ✨", "Tus series te estaban esperando."),
                Greeting("¡Konnichiwa, $n! 🎐", "Un capítulo a la hora del té nunca falla 🍵"),
            )
            in 19..23 -> listOf(
                Greeting("¡Konbanwa, $n! 🌙", "Hora perfecta para un maratón."),
                Greeting("¡Buenas noches, $n-chan! 🌙", "¿Uno más antes de dormir? Bueno… uno solo 😤"),
                Greeting("¡Konbanwa, $n! 🏮", "Las mejores series se ven de noche."),
            )
            else -> listOf(
                Greeting("Buenas noches, trasnochador~ 🌙", "$n, ¿otro capítulo más? No le digo a nadie 🤫"),
                Greeting("¿Todavía despierto, $n? 👀", "Un capítulo y a dormir, ¿prometido? 💤"),
                Greeting("Modo trasnochador activado, $n 🦉", "Yo te acompaño… pero mañana no me culpes 😒"),
            )
        }
        return options[Math.floorMod(seed, options.size)]
    }
}
