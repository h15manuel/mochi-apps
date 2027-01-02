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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.AppGraph

/** Los únicos colores de la app: negro, tres superficies grises, texto y un detalle rosado. El resto lo ponen las imágenes. */
object Pal {
    val Bg = Color(0xFF000000)
    /** Tarjetas y filas. */
    val Card = Color(0xFF141416)
    /** Botones, filtros y campos. */
    val CardStrong = Color(0xFF1F1F23)
    /** Lo que va encima de una tarjeta. */
    val Alta = Color(0xFF2C2C31)
    /** Lo elegido (filtros, días, pestañas). El blanco lleno es solo del botón principal y del foco. */
    val Elegido = Color(0xFF4A4A52)
    /** Tele: el resplandor de lo que tiene el control encima. */
    val Brillo = Color(0xFF666666)
    /** Hojas que suben desde abajo. */
    val HojaFondo = Color(0xFF111113)
    /** Línea fina: solo donde un borde hace falta (una imagen oscura sobre negro). */
    val Linea = Color(0x1FFFFFFF)
    val Text = Color(0xFFF5F5F7)
    val Muted = Color(0xFFA6A6AE)
    /** Interruptores y deslizadores. */
    val Vidrio = Color(0xFFF5F5F7)
    /** Detalle rosado pastel: avance, fechas y enlaces. */
    val Sakura = Color(0xFFF7CFE0)
    val Ok = Color(0xFF9FE3B8)
    val Peligro = Color(0xFFFF8A80)
    val PeligroFondo = Color(0x33FF453A)
    val Track = Color(0x33FFFFFF)
    /** Barra de abajo (teléfono) y de arriba (tele). */
    val Bar = Color(0xFF161618)
    /** Botones y etiquetas sobre una imagen. */
    val SobreImagen = Color(0x8C000000)
    /** Barra de la tele con una imagen detrás: la deja ver, y lo escrito encima se lee igual en una imagen clara. */
    val BarraSobreImagen = Color(0x80101012)
    val ElegidoSobreImagen = Color(0x47FFFFFF)
    val Velo = Color(0xB3000000)
    /** Superficie sobre un fondo de color (Tu Recap, íconos de Ajustes). */
    val Cristal = Color(0x33FFFFFF)
    /** Texto tenue sobre una imagen oscura. */
    val MutedImagen = Color(0xFFE4E4EA)
}

/** Las cuatro formas de la app. */
object Forma {
    val Chica = RoundedCornerShape(12.dp)
    val Portada = RoundedCornerShape(20.dp)
    val Tarjeta = RoundedCornerShape(28.dp)
    val Completa = RoundedCornerShape(50)
}

/** Los seis tamaños de letra. En la tele nada baja de 14: se lee desde lejos. */
object Letra {
    val Pantalla = 32.sp
    val Seccion = 20.sp
    val Titulo = 17.sp
    val Texto = 15.sp
    val Detalle: TextUnit @Composable @ReadOnlyComposable get() = if (LocalConfiguration.current.screenWidthDp >= 840) 14.sp else 13.sp
    val Minimo: TextUnit @Composable @ReadOnlyComposable get() = if (LocalConfiguration.current.screenWidthDp >= 840) 14.sp else 12.sp
}

/** El estilo del lugar con lo que se le cambie: conserva la letra de la app (un `TextStyle` suelto vuelve a la letra del sistema). */
@Composable
fun letra(
    color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null, shadow: androidx.compose.ui.graphics.Shadow? = null,
    lineHeight: TextUnit = TextUnit.Unspecified, letterSpacing: TextUnit = TextUnit.Unspecified, textAlign: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Unspecified,
): TextStyle = LocalTextStyle.current.merge(
    TextStyle(color = color, fontSize = fontSize, fontWeight = fontWeight, shadow = shadow, lineHeight = lineHeight, letterSpacing = letterSpacing, textAlign = textAlign),
)

/** Quicksand (OFL, assets/fuentes): la letra redondeada de su Mochy Music, en un solo archivo variable que también usa el
 * reproductor. Lo que no trae (cirílico, japonés) lo pone la letra del sistema. */
@Composable
private fun redonda(): FontFamily {
    val assets = LocalContext.current.applicationContext.assets
    return remember(assets) {
        FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { w ->
            // La normal parte en 500: más fina no se lee desde lejos. La fuente llega a 700.
            Font("fuentes/Quicksand.ttf", assets, w, variationSettings = FontVariation.Settings(FontVariation.weight((w.weight + (700 - w.weight) / 3).coerceIn(500, 700))))
        })
    }
}

val LocalGraph = staticCompositionLocalOf<AppGraph> { error("Falta AppGraph") }

/** Los seis estilos de [Letra]. Todos con el alto de línea en sp: Material mezcla estilos al animar la etiqueta de un campo y
 * se cae si uno está en em. */
internal fun tipos(familia: FontFamily): Typography {
    fun estilo(tam: Int, alto: Int, peso: FontWeight, junta: Float) =
        TextStyle(fontFamily = familia, fontSize = tam.sp, lineHeight = alto.sp, fontWeight = peso, letterSpacing = junta.em)
    val pantalla = estilo(32, 38, FontWeight.Bold, -0.03f)
    val seccion = estilo(20, 25, FontWeight.Bold, -0.015f)
    val titulo = estilo(17, 22, FontWeight.SemiBold, 0f)
    val texto = estilo(15, 21, FontWeight.Normal, 0f)
    val detalle = estilo(13, 18, FontWeight.Normal, 0f)
    val minimo = estilo(12, 16, FontWeight.Medium, 0f)
    return Typography(
        displayLarge = pantalla, displayMedium = pantalla, displaySmall = pantalla,
        headlineLarge = pantalla, headlineMedium = pantalla, headlineSmall = seccion,
        titleLarge = seccion, titleMedium = titulo, titleSmall = titulo,
        bodyLarge = texto, bodyMedium = texto, bodySmall = detalle,
        labelLarge = texto.copy(fontWeight = FontWeight.SemiBold), labelMedium = detalle, labelSmall = minimo,
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val familia = redonda()
    val tipos = remember(familia) { tipos(familia) }
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.Vidrio,
            onPrimary = Pal.Bg,
            background = Pal.Bg,
            onBackground = Pal.Text,
            surface = Pal.Card,
            onSurface = Pal.Text,
            surfaceVariant = Pal.CardStrong,
            onSurfaceVariant = Pal.Muted,
            surfaceContainer = Pal.CardStrong,
            surfaceContainerHigh = Pal.CardStrong,
            surfaceContainerHighest = Pal.Alta,
            secondaryContainer = Pal.Alta,
            onSecondaryContainer = Pal.Text,
            outline = Pal.Linea,
            outlineVariant = Pal.Linea,
            error = Pal.Peligro,
        ),
        typography = tipos,
    ) {
        // Sin esto, el texto fuera de una Surface sale negro y con la letra del sistema. El alto de línea va en proporción:
        // así también queda bien en los textos que piden otro tamaño.
        CompositionLocalProvider(LocalContentColor provides Pal.Text, LocalTextStyle provides tipos.bodyLarge.copy(lineHeight = 1.4.em), content = content)
    }
}

/**
 * El fondo: un poco del color de la portada arriba, que va disminuyendo de a poco hasta el negro. Una sola capa y nada
 * abajo. [tint] llega limpio de [tonoLimpio]. [alto]: hasta qué parte de la pantalla baja el color. Al bajar por el
 * contenido se apaga, y vuelve al llegar arriba.
 */
@Composable
fun AnimeBackground(
    tint: Color,
    intensity: Float,
    reduceMotion: Boolean,
    /** Duración del cambio de color (el tono dinámico usa uno lento, como un fundido). */
    transicionMs: Int = 700,
    alto: Float = 0.45f,
    /** Qué pantalla es: al abrir otra, el color vuelve; al regresar a una que quedó bajada, sigue apagado. */
    pantalla: String = "",
    /** ¿Esa pantalla sigue abierta debajo? Las cerradas se olvidan: al abrirlas de nuevo parten arriba. */
    sigueAbierta: (String) -> Boolean = { false },
    content: @Composable BoxScope.() -> Unit,
) {
    val c by animateColorAsState(tint, tween(if (reduceMotion) 0 else transicionMs), label = "tint")
    val k by animateFloatAsState(if (intensity <= 0f) 0f else (0.25f + 1.07f * intensity).coerceAtMost(1f), tween(if (reduceMotion) 0 else 400), label = "intensity")
    val hasta by animateFloatAsState(alto, tween(if (reduceMotion) 0 else 500), label = "alto")
    val quedo = remember { HashMap<String, Float>() }
    var bajado by remember(pantalla) { quedo.keys.retainAll { it == pantalla || sigueAbierta(it) }; mutableFloatStateOf(quedo[pantalla] ?: 0f) }
    val sigue = remember(pantalla) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Lo que sobra al subir quiere decir que ya se llegó arriba.
                bajado = if (available.y > 0.5f) 0f else (bajado - consumed.y).coerceAtLeast(0f)
                quedo[pantalla] = bajado
                if (consumed.y != 0f) AiriEventos.deslizo()
                return Offset.Zero
            }
        }
    }
    val apaga = with(androidx.compose.ui.platform.LocalDensity.current) { 280.dp.toPx() }
    Box(Modifier.fillMaxSize().background(Pal.Bg).nestedScroll(sigue)) {
        // Capa aparte: al bajar solo cambia su transparencia, sin volver a dibujar nada.
        Box(Modifier.matchParentSize().graphicsLayer { alpha = (1f - bajado / apaga).coerceIn(0f, 1f) }.drawWithCache {
                val h = size.height * hasta
                val color = c
                val fuerza = k
                // Curva suave (r²·(3−2r)): baja parejo, sin un corte donde termina. Con tramado (dither): un color tan oscuro
                // tiene pocos escalones hasta el negro y sin él se ven franjas.
                val pasos = FloatArray(17) { it / 16f }
                val tonos = IntArray(17) { i -> val r = 1f - pasos[i]; val a = fuerza * r * r * (3f - 2f * r); androidx.compose.ui.graphics.lerp(Color.Black, color, a).toArgb() }
                val pincel = android.graphics.Paint().apply {
                    isDither = true
                    shader = android.graphics.LinearGradient(0f, 0f, 0f, h.coerceAtLeast(1f), tonos, pasos, android.graphics.Shader.TileMode.CLAMP)
                }
                onDrawBehind { if (fuerza > 0.001f) drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, h, pincel) } }
        })
        content()
    }
}

/** Íconos de trazo propios (sin depender de la librería de íconos). */
object AppIcons {
    val Micro by lazy { icon("micro", "M12 3a3 3 0 0 0-3 3v6a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3z", "M5 11a7 7 0 0 0 14 0M12 18v3") }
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
    val Tv = icon("tv", "M5 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z", "M8 3l4 4 4-4")
    val Video = icon("video", "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M10 9v6l5-3z")
    val Cine = icon("cine", "M4 10h16v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z", "M4 10l-.6-3.2L18.6 3.6 19.3 7z", "M8.2 5.9l2.4 3M13.4 4.8l2.4 3")
    val Estrella = icon("estrella", "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9L3.5 9.7l5.9-.8z")
    val EstrellaLlena = icon("estrella-llena", "M12 3l2.8 5.7 6.2.9-4.5 4.4 1.1 6.2L12 17.3l-5.6 2.9 1.1-6.2L3 9.6l6.2-.9z", filled = true)
    val Corazon = icon("corazon", "M12 20.3S3.5 15.4 3.5 9.2A4.7 4.7 0 0 1 12 6.4a4.7 4.7 0 0 1 8.5 2.8c0 6.2-8.5 11.1-8.5 11.1z", filled = true)
    val Borrar = icon("borrar", "M4 7h16M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M6 7l1 12a1 1 0 0 0 1 1h8a1 1 0 0 0 1-1l1-12", "M10 11v5M14 11v5")
    val Carpeta = icon("carpeta", "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val Antena = icon("antena", "M12 13v7M8.5 20h7", "M12 9a2 2 0 1 0 0 4a2 2 0 1 0 0-4z", "M7.8 6.8a6 6 0 0 0 0 8.4M16.2 6.8a6 6 0 0 1 0 8.4M4.9 4a10 10 0 0 0 0 14M19.1 4a10 10 0 0 1 0 14")
    val Senal = icon("senal", "M3 12h4l3-7 4 14 3-7h4")
    val Subir = icon("subir", "M12 19V6M6 11l6-6 6 6M5 3h14")
    val Inicio = icon("inicio", "M6 5v14M19 5L9 12l10 7z")
    val Reloj = icon("reloj", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M12 7v5l3.5 2")
    val Avance = icon("avance", "M4 19V12M10 19V5M16 19v-9M21 19H3")
    val Letras = icon("letras", "M4 18l4.5-12L13 18M5.6 14h5.8", "M20.5 11v7M20.5 14.5a2.8 2.8 0 1 1-5.6 0a2.8 2.8 0 1 1 5.6 0z")
    val Orden = icon("orden", "M4 7h16M7 12h10M10 17h4")
    val Cerrar = icon("cerrar", "M6 6l12 12M18 6L6 18")
    val Campana = icon("campana", "M6 16v-5a6 6 0 0 1 12 0v5l1.5 2h-15z", "M10 21h4")
    val CampanaNo = icon("campana-no", "M6 16v-5a6 6 0 0 1 9.5-4.9M18 11v5l1.5 2H8", "M10 21h4M4 4l16 16")
    val Nota = icon("nota", "M5 4h14a1 1 0 0 1 1 1v10l-5 5H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M8 9h8M8 13h5M15 20v-5h5")
    val Nube = icon("nube", "M7 18a4 4 0 0 1-.5-7.97A6 6 0 0 1 18 9.5a4.3 4.3 0 0 1-.5 8.5z")
    val Bajar = icon("bajar", "M12 4v11M7 11l5 5 5-5M5 20h14")
    val Limpiar = icon("limpiar", "M14 4l6 6-9 9H6l-3-3z", "M9 9l6 6M11 19h9")
    val Guardado = icon("guardado", "M5 4h11l4 4v11a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M8 4v5h7V4M8 20v-6h8v6")
    val Sonido = icon("sonido", "M4 9.5h3.5L12 5.5v13l-4.5-4H4z", "M15.5 9a4.2 4.2 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11")
    val SinSonido = icon("sin-sonido", "M4 9.5h3.5L12 5.5v13l-4.5-4H4z", "M16 9.5l5 5M21 9.5l-5 5")
    val Avanza = icon("avanza", "M9 5l7 7-7 7")
    val Historia = icon("historia", "M7 4h10a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z", "M12 8.2l1.1 2.4 2.6.3-1.9 1.8.5 2.6-2.3-1.3-2.3 1.3.5-2.6-1.9-1.8 2.6-.3z")
}
