package com.mochi.twitch

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import org.json.JSONObject

/** Apariencia guardada. 5.14: un solo estilo (Mochi Diseño); lo que se elige es el tamaño y el fondo de pantalla. */
@Immutable
data class Look(
    val ui: Int = 90,                   // tamaño de la interfaz, 70..120 %
    val dim: Int = 20,                  // oscurecer el fondo entero, 0..90 %
    val blur: Int = 0,                  // desenfoque del fondo, 0..25 dp
    val negro: Int = NEGRO,             // hasta dónde sube el negro desde abajo, 0 (nada) .. 100 (toda la pantalla)
) {
    fun json(): String = JSONObject().put("ui", ui).put("dim", dim).put("blur", blur).put("negro", negro).toString()

    companion object {
        const val NEGRO = 45

        /** Lo guardado por versiones viejas (Cajita, tema claro, Material You, color) se ignora: todos pasan a Mochi. */
        fun leer(s: String?): Look = try {
            val o = JSONObject(s ?: "{}")
            Look(o.optInt("ui", 90).coerceIn(70, 120), o.optInt("dim", 20).coerceIn(0, 90), o.optInt("blur", 0).coerceIn(0, 25), o.optInt("negro", NEGRO).coerceIn(0, 100))
        } catch (e: Exception) { Look() }

        fun load(ctx: Context): Look = leer(ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).getString("look", null))
        fun save(ctx: Context, l: Look) = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).edit().putString("look", l.json()).apply()
    }
}

/**
 * Degradado negro sobre la foto de fondo según la barra «Negro»: posición (0 arriba, 1 abajo) → opacidad.
 * El borde del negro lleno sube desde abajo; con 0 no hay degradado y con 100 queda todo negro.
 */
fun degradadoNegro(negro: Int): List<Pair<Float, Float>> {
    val n = negro.coerceIn(0, 100) / 100f
    if (n == 0f) return listOf(0f to 0f, 1f to 0f)
    val lleno = 1f - n                            // desde aquí hacia abajo, negro completo
    val empieza = (lleno - .45f * (n / .3f).coerceAtMost(1f)).coerceAtLeast(0f) // desde aquí empieza a notarse
    val arriba = ((n - .55f) / .45f).coerceIn(0f, 1f)   // con mucho negro, también arriba
    return listOf(0f to arriba, empieza to arriba, (empieza + lleno) / 2f to (.5f + arriba / 2f), lleno to 1f, 1f to 1f)
}

/** Colores del Mochi Diseño (mochi-player/diseno/DISENO.md): fondo negro, grises y un rosado para los detalles. */
@Immutable
data class Pal(
    val bg: Color = Color(0xFF000000),
    val surf: Color = Color(0xFF141416), val surfHigh: Color = Color(0xFF1F1F23), val surfHighest: Color = Color(0xFF2C2C31),
    val on: Color = Color(0xFFF5F5F7), val onVar: Color = Color(0xFFA6A6AE), val outlineVar: Color = Color(0xFF2C2C31),
    /** blanco lleno: solo el botón principal */
    val pri: Color = Color(0xFFF5F5F7), val onPri: Color = Color(0xFF000000),
    /** lo elegido: gris claro con letra blanca */
    val sel: Color = Color(0xFF4A4A52), val onSel: Color = Color(0xFFFFFFFF),
    /** botón secundario */
    val secCont: Color = Color(0xFF2C2C31), val onSecCont: Color = Color(0xFFF5F5F7),
    val detalle: Color = Color(0xFFF7CFE0),
    val amber: Color = Color(0xFFF6C453), val live: Color = Color(0xFFFF8A80), val enVivo: Color = Color(0xFFD9364A), val ok: Color = Color(0xFF8FE3B8),
    /** hay fondo de pantalla: las tarjetas dejan ver un poco la foto */
    val wall: Boolean = false,
) {
    val card get() = if (wall) surf.copy(alpha = .8f) else surf
}

/** Para que Switch, Slider y compañía usen los mismos colores. */
fun Pal.scheme(): ColorScheme = darkColorScheme(
    primary = pri, onPrimary = onPri, primaryContainer = sel, onPrimaryContainer = onSel,
    secondaryContainer = secCont, onSecondaryContainer = onSecCont, background = bg, onBackground = on,
    surface = surf, onSurface = on, surfaceVariant = surfHigh, onSurfaceVariant = onVar,
    surfaceContainerHighest = surfHighest, outline = onVar, outlineVariant = outlineVar,
)

val LocalPal = staticCompositionLocalOf { Pal() }

/** Quicksand variable (redondeada; licencia SIL OFL, en assets/licencias). */
@OptIn(ExperimentalTextApi::class)
private fun quick(w: Int) = FontFamily(Font(R.font.quicksand, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))))

object Fonts {
    val display = quick(700)
    val number = display
    val title = display
    val semi = quick(650)
    val medium = quick(600)
    val body = quick(550)
}
