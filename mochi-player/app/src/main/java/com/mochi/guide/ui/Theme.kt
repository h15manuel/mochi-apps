package com.mochi.guide.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.AppGraph

/** Colores base del sistema de diseño (tema oscuro). */
object Pal {
    val Bg = Color(0xFF0D0E13)
    val Card = Color(0x0FFFFFFF)
    val CardStrong = Color(0x17FFFFFF)
    val Border = Color(0x14FFFFFF)
    val Text = Color(0xFFF2F1F7)
    val Muted = Color(0xFFB9B5CC)
    val Accent = Color(0xFFC4B2FF)
    /** Vidrio lechoso (interruptores, deslizadores e íconos de Ajustes): en vez del lila relleno. */
    val Vidrio = Color(0xE6FFF4F8)
    /** Detalle rosado pastel (fechas, enlaces) en la tele, en vez del lila. */
    val Sakura = Color(0xFFF7CFE0)
    val OnAccent = Color(0xFF1A1530)
    val Ok = Color(0xFF9FE3B8)
    val Track = Color(0x1AFFFFFF)
    val Bar = Color(0xC81E1E2A)
}

val LocalGraph = staticCompositionLocalOf<AppGraph> { error("Falta AppGraph") }

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = darkColorScheme(
            // Botones de las ventanas, cursores y menús en vidrio claro, no en lila (teléfono y tele).
            primary = Pal.Vidrio,
            onPrimary = Pal.Bg,
            background = Pal.Bg,
            onBackground = Pal.Text,
            surface = Color(0xFF1A1B22),
            onSurface = Pal.Text,
            surfaceVariant = Color(0xFF24252E),
            onSurfaceVariant = Pal.Muted,
            secondaryContainer = Color(0x33FFFFFF),
            onSecondaryContainer = Pal.Text,
            outline = Color(0x40FFFFFF),
        ),
        typography = base.copy(
            headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
            headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold),
            titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        ),
    ) {
        // Sin esto, el texto fuera de una Surface sale negro.
        CompositionLocalProvider(LocalContentColor provides Pal.Text, content = content)
    }
}

/**
 * Fondo que toma, suave, el color de la portada del anime actual.
 * intensity 0 = fondo oscuro normal. El cambio de color se anima (salvo con «Reducir animaciones»).
 */
@Composable
fun AnimeBackground(
    tint: Color,
    intensity: Float,
    reduceMotion: Boolean,
    /** Duración del cambio de color (el tono dinámico usa uno lento, como un fundido). */
    transicionMs: Int = 700,
    content: @Composable BoxScope.() -> Unit,
) {
    val c by animateColorAsState(tint, tween(if (reduceMotion) 0 else transicionMs), label = "tint")
    val k by animateFloatAsState(intensity, tween(if (reduceMotion) 0 else 400), label = "intensity")
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Pal.Bg)
            .drawBehind {
                if (k > 0.001f) {
                    drawRect(c.copy(alpha = (k * 0.2f).coerceIn(0f, 1f)))
                    drawRect(
                        Brush.radialGradient(
                            listOf(c.copy(alpha = k.coerceIn(0f, 1f)), Color.Transparent),
                            center = Offset(size.width * 0.15f, 0f),
                            radius = size.width * 1.2f,
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            listOf(c.copy(alpha = (k * 0.45f).coerceIn(0f, 1f)), Color.Transparent),
                            center = Offset(size.width, size.height * 0.55f),
                            radius = size.width * 0.9f,
                        )
                    )
                }
            },
        content = content,
    )
}

/** Íconos de trazo propios (sin depender de la librería de íconos). */
object AppIcons {
    private fun icon(name: String, vararg paths: String, filled: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = if (filled) SolidColor(Color.White) else null,
                    stroke = if (filled) null else SolidColor(Color.White),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Home = icon("home", "M3 10.5L12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z")
    val Explore = icon("explore", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M15.5 8.5l-2 5-5 2 2-5z")
    val Calendar = icon("calendar", "M6 5h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z", "M3 10h18M8 3v4M16 3v4")
    val Library = icon("library", "M4 4h4v16H4zM10 4h4v16h-4zM16 5l3.5-1 2 15.5-3.5 1z")
    val Search = icon("search", "M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14z", "M20 20l-3.5-3.5")
    val Plus = icon("plus", "M12 5v14M5 12h14")
    val More = icon("more", "M12 3.3a1.7 1.7 0 1 0 0 3.4a1.7 1.7 0 1 0 0-3.4zM12 10.3a1.7 1.7 0 1 0 0 3.4a1.7 1.7 0 1 0 0-3.4zM12 17.3a1.7 1.7 0 1 0 0 3.4a1.7 1.7 0 1 0 0-3.4z", filled = true)
    val Minus = icon("minus", "M5 12h14")
    val Check = icon("check", "M5 12l5 5 9-10")
    val Back = icon("back", "M15 5l-7 7 7 7")
    val Copy = icon("copy", "M11 8h7a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-7a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2z", "M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2")
    val Image = icon("image", "M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z", "M3 16l5-5 4 4 3-3 6 6", "M15.5 7.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3z")
    val Edit = icon("edit", "M4 20h4L19 9l-4-4L4 16z", "M13.5 6.5l4 4")
    val Settings = icon("settings", "M4 7h10M18 7h2M4 17h4M12 17h8", "M16 5a2 2 0 1 0 0 4a2 2 0 1 0 0-4zM10 15a2 2 0 1 0 0 4a2 2 0 1 0 0-4z")
    val Chevron = icon("chevron", "M7 10l5 5 5-5")
    val Refresh = icon("refresh", "M20 12a8 8 0 1 1-2.34-5.66", "M20 4v5h-5")
    val Play = icon("play", "M7 4v16l13-8z", filled = true)
}
