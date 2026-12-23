package com.mochi.guide.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * El color de una portada, listo para el brillo de arriba: oscuro y sin saturar de más, para que baje hasta el negro sin
 * verse sucio. Los naranjos y amarillos oscuros se ven café u oliva, así que se corren al rosado; una portada casi gris deja
 * un gris tenue. [elegido]: un tono que alguien escogió a mano conserva su color (más claro, para que no se vea café).
 * No cambia el color guardado: solo se usa al dibujar.
 */
internal fun tonoLimpio(argb: Int, elegido: Boolean = false): Int {
    val (h, s, l) = aHsl(argb)
    if (s < 0.12f || l < 0.04f || l > 0.97f) return deHsl(0f, 0f, 0.15f)
    val claro = l.coerceIn(0.22f, 0.32f)
    return when {
        h in 18f..72f && elegido -> deHsl(h, min(s, 0.72f), 0.40f)
        h in 18f..72f -> deHsl(350f, min(s, 0.45f), claro)
        // Los rojos anaranjados, oscuros, también tiran a café: se acercan de a poco al rosado, sin un salto.
        h < 18f && !elegido -> deHsl((345f + h * 5f / 18f), min(s, 0.55f), claro)
        else -> deHsl(h, min(s, 0.60f), claro)
    }
}

/** Matiz (0..360), saturación y luz (0..1). */
internal fun aHsl(argb: Int): Triple<Float, Float, Float> {
    val r = (argb shr 16 and 0xFF) / 255f
    val g = (argb shr 8 and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val mayor = max(r, max(g, b))
    val menor = min(r, min(g, b))
    val d = mayor - menor
    val l = (mayor + menor) / 2f
    if (d < 0.0001f) return Triple(0f, 0f, l)
    val h = when (mayor) {
        r -> ((g - b) / d + 6f) % 6f
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return Triple(h, d / (1f - abs(2f * l - 1f)), l)
}

internal fun deHsl(h: Float, s: Float, l: Float): Int {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when ((h / 60f).toInt() % 6) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun canal(v: Float) = ((v + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (canal(r) shl 16) or (canal(g) shl 8) or canal(b)
}
