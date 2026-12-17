package com.mochi.twitch

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import org.json.JSONObject

/** Apariencia guardada (igual que en Cajita: tema, Material You, color, tamaño de cifras, fondo). */
@Immutable
data class Look(
    val mode: String = "dark",          // system | light | dark
    val materialYou: Boolean = false,
    val color: Int = 2,                 // índice de COLORS
    val ui: Int = 90,                   // tamaño de la interfaz, 70..120 %
    val dim: Int = 45,                  // oscurecer el fondo, 0..90 %
    val blur: Int = 0,                  // desenfoque del fondo, 0..25 dp
    val style: String = "mochy",        // mochy (negro, letra redondeada, estilo Mochy Music) | cajita (el de antes)
) {
    val mochy get() = style != "cajita"
    fun json(): String = JSONObject().put("mode", mode).put("materialYou", materialYou).put("color", color)
        .put("ui", ui).put("dim", dim).put("blur", blur).put("style", style).toString()

    companion object {
        fun load(ctx: Context): Look {
            val s = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).getString("look", null) ?: return Look()
            return try {
                val o = JSONObject(s)
                Look(
                    o.optString("mode", "dark"), o.optBoolean("materialYou"), o.optInt("color", 2).coerceIn(0, COLORS.size - 1),
                    o.optInt("ui", 90).coerceIn(70, 120), o.optInt("dim", 45).coerceIn(0, 90), o.optInt("blur", 0).coerceIn(0, 25),
                    o.optString("style", "mochy"),
                )
            } catch (e: Exception) { Look() }
        }

        fun save(ctx: Context, l: Look) = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).edit().putString("look", l.json()).apply()
    }
}

/** Los mismos ocho colores que Cajita: verde agua, azul, lavanda, rojo, naranja, verde, frambuesa, celeste. */
val COLORS = intArrayOf(165, 222, 262, 4, 32, 135, 342, 192)

/** Paleta tonal al estilo Material 3 (contenedores, superficies y acentos). */
@Immutable
data class Pal(
    val dark: Boolean,
    val bg: Color, val surf: Color, val surfHigh: Color, val surfHighest: Color,
    val on: Color, val onVar: Color, val outline: Color, val outlineVar: Color,
    val pri: Color, val onPri: Color, val priCont: Color, val onPriCont: Color,
    val secCont: Color, val onSecCont: Color, val ter: Color,
    val amber: Color, val blue: Color, val violet: Color, val heart: Color,
    val live: Color, val ok: Color, val vivid: Color,
    /** hay fondo de pantalla: las tarjetas se vuelven translúcidas */
    val wall: Boolean = false,
) {
    /** Tarjeta normal: sólida sin fondo, vidrio oscuro con fondo. */
    val card get() = if (wall) surf.copy(alpha = if (bg == Color(0xFF000000)) .78f else if (dark) .62f else .72f) else surf
    /** Tarjeta destacada (como «Sobrante» en Cajita). */
    val hero get() = if (wall) priCont.copy(alpha = if (bg == Color(0xFF000000)) .8f else if (dark) .55f else .7f) else priCont
    val nav get() = surf
}

fun hsl(h: Number, s: Number, l: Number, a: Float = 1f): Color =
    Color.hsl(((h.toFloat() % 360f) + 360f) % 360f, (s.toFloat() / 100f).coerceIn(0f, 1f), (l.toFloat() / 100f).coerceIn(0f, 1f), a)

fun palette(h: Int, dark: Boolean): Pal = if (dark) Pal(
    true,
    bg = hsl(h, 10, 7), surf = hsl(h, 11, 13), surfHigh = hsl(h, 11, 18), surfHighest = hsl(h, 11, 23),
    on = hsl(h, 20, 92), onVar = hsl(h, 10, 78), outline = hsl(h, 8, 58), outlineVar = hsl(h, 10, 30),
    pri = hsl(h, 90, 84), onPri = hsl(h, 60, 20), priCont = hsl(h, 30, 32), onPriCont = hsl(h, 90, 92),
    secCont = hsl(h, 18, 30), onSecCont = hsl(h, 45, 90), ter = hsl(h + 60, 70, 82),
    amber = Color(0xFFF6C453), blue = Color(0xFFA8C7FA), violet = hsl(h, 85, 82), heart = Color(0xFFFFA9A0),
    live = Color(0xFFFF6B81), ok = Color(0xFF8FE3B8), vivid = hsl(h, 72, 46),
) else Pal(
    false,
    bg = hsl(h, 40, 98), surf = hsl(h, 30, 95), surfHigh = hsl(h, 25, 91), surfHighest = hsl(h, 22, 87),
    on = hsl(h, 15, 11), onVar = hsl(h, 8, 30), outline = hsl(h, 6, 47), outlineVar = hsl(h, 12, 80),
    pri = hsl(h, 55, 42), onPri = Color.White, priCont = hsl(h, 90, 90), onPriCont = hsl(h, 60, 15),
    secCont = hsl(h, 35, 88), onSecCont = hsl(h, 30, 15), ter = hsl(h + 60, 50, 40),
    amber = Color(0xFFA86B00), blue = Color(0xFF2B5DB8), violet = hsl(h, 55, 45), heart = Color(0xFFE5534B),
    live = Color(0xFFD7263D), ok = Color(0xFF2E9D6B), vivid = hsl(h, 70, 50),
)

/**
 * Estilo Mochy Music (idea visual de Mochy Music, de realidkroo, GPL-3.0; código propio): fondo negro puro, tarjetas
 * casi negras, textos blancos y grises, píldoras grises y foco blanco. El color elegido queda solo para detalles.
 */
fun mochyPalette(h: Int): Pal = palette(h, true).copy(
    // valores de Mochy Music (su Theme.kt): primary E0E0E0, primaryContainer 333333, secondaryContainer 2C2C2C,
    // surfaceVariant 1A1A1A, fondo negro, gris secundario 8E8E93 / B0B0B0
    bg = Color(0xFF000000), surf = Color(0xFF1A1A1A), surfHigh = Color(0xFF222222), surfHighest = Color(0xFF2C2C2C),
    on = Color(0xFFFFFFFF), onVar = Color(0xFFB0B0B0), outline = Color(0xFF8E8E93), outlineVar = Color(0xFF2C2C2C),
    pri = Color(0xFFE0E0E0), onPri = Color(0xFF000000), priCont = Color(0xFF333333), onPriCont = Color(0xFFFFFFFF),
    secCont = Color(0xFF2C2C2C), onSecCont = Color(0xFFFFFFFF),
)

/** Material You: colores del fondo de pantalla de Android (12+). */
fun systemPalette(ctx: Context, dark: Boolean): Pal? {
    if (Build.VERSION.SDK_INT < 31) return null
    fun c(id: Int) = Color(ctx.getColor(id))
    val base = palette(262, dark)
    return if (dark) base.copy(
        bg = c(android.R.color.system_neutral1_900), surf = c(android.R.color.system_neutral1_800),
        surfHigh = c(android.R.color.system_neutral2_800), surfHighest = c(android.R.color.system_neutral2_700),
        on = c(android.R.color.system_neutral1_100), onVar = c(android.R.color.system_neutral2_200),
        outline = c(android.R.color.system_neutral2_400), outlineVar = c(android.R.color.system_neutral2_700),
        pri = c(android.R.color.system_accent1_200), onPri = c(android.R.color.system_accent1_800),
        priCont = c(android.R.color.system_accent1_700), onPriCont = c(android.R.color.system_accent1_100),
        secCont = c(android.R.color.system_accent2_700), onSecCont = c(android.R.color.system_accent2_100),
        ter = c(android.R.color.system_accent3_200), violet = c(android.R.color.system_accent1_200), vivid = c(android.R.color.system_accent1_600),
    ) else base.copy(
        bg = c(android.R.color.system_neutral1_10), surf = c(android.R.color.system_neutral1_50),
        surfHigh = c(android.R.color.system_neutral2_100), surfHighest = c(android.R.color.system_neutral2_200),
        on = c(android.R.color.system_neutral1_900), onVar = c(android.R.color.system_neutral2_700),
        outline = c(android.R.color.system_neutral2_500), outlineVar = c(android.R.color.system_neutral2_200),
        pri = c(android.R.color.system_accent1_600), onPri = Color.White,
        priCont = c(android.R.color.system_accent1_100), onPriCont = c(android.R.color.system_accent1_900),
        secCont = c(android.R.color.system_accent2_100), onSecCont = c(android.R.color.system_accent2_900),
        ter = c(android.R.color.system_accent3_600), violet = c(android.R.color.system_accent1_600), vivid = c(android.R.color.system_accent1_500),
    )
}

/** Para que Switch, Slider y compañía usen los mismos colores. */
fun Pal.scheme(): ColorScheme = if (dark) darkColorScheme(
    primary = pri, onPrimary = onPri, primaryContainer = priCont, onPrimaryContainer = onPriCont,
    secondaryContainer = secCont, onSecondaryContainer = onSecCont, background = bg, onBackground = on,
    surface = surf, onSurface = on, surfaceVariant = surfHigh, onSurfaceVariant = onVar,
    surfaceContainerHighest = surfHighest, outline = outline, outlineVariant = outlineVar,
) else lightColorScheme(
    primary = pri, onPrimary = onPri, primaryContainer = priCont, onPrimaryContainer = onPriCont,
    secondaryContainer = secCont, onSecondaryContainer = onSecCont, background = bg, onBackground = on,
    surface = surf, onSurface = on, surfaceVariant = surfHigh, onSurfaceVariant = onVar,
    surfaceContainerHighest = surfHighest, outline = outline, outlineVariant = outlineVar,
)

val LocalPal = staticCompositionLocalOf { palette(262, true) }
val LocalNumScale = staticCompositionLocalOf { 1f }

/** Roboto Flex variable: títulos anchos y gruesos como en Cajita. */
@OptIn(ExperimentalTextApi::class)
private fun flex(w: Int, width: Float = 100f, grade: Int = 0) = FontFamily(
    Font(
        R.font.roboto_flex, FontWeight(w),
        variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(width), FontVariation.grade(grade)),
    )
)

/** Quicksand variable (redondeada, como Mochy Music; licencia SIL OFL, en assets/licencias). */
@OptIn(ExperimentalTextApi::class)
private fun quick(w: Int) = FontFamily(Font(R.font.quicksand, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))))

/** Letras de la app. `mochy` las cambia a Quicksand (se fija al arrancar, según la apariencia guardada). */
object Fonts {
    var mochy = true
    private val qDisplay = quick(700); private val qSemi = quick(650); private val qMedium = quick(600); private val qBody = quick(550)
    private val fDisplay = flex(800, 104f, 20); private val fNumber = flex(750, 100f, 10); private val fTitle = flex(700)
    private val fSemi = flex(600); private val fMedium = flex(500); private val fBody = flex(400)
    val display get() = if (mochy) qDisplay else fDisplay
    val number get() = if (mochy) qDisplay else fNumber
    val title get() = if (mochy) qDisplay else fTitle
    val semi get() = if (mochy) qSemi else fSemi
    val medium get() = if (mochy) qMedium else fMedium
    val body get() = if (mochy) qBody else fBody
}
