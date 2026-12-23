package com.mochi.guide.ui

import androidx.compose.ui.graphics.asAndroidBitmap

import androidx.compose.ui.draw.alpha

import androidx.compose.ui.draw.blur

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.Covers
import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Status

/**
 * Borde claro cuando el control remoto (o un teclado) está encima: en la tele es la única forma de saber dónde estás.
 * Con el dedo no hay foco, así que en el teléfono no se ve.
 */
@Composable
fun Modifier.focusRing(
    source: androidx.compose.foundation.interaction.InteractionSource,
    shape: androidx.compose.ui.graphics.Shape,
    color: Color = Pal.Text,
): Modifier {
    val focused by source.collectIsFocusedAsState()
    return if (focused) this.border(3.dp, color, shape) else this
}

/**
 * `clickable` con foco visible para el control remoto: recorta con [shape], muestra el borde al tener el foco y
 * responde a OK. En el teléfono se ve y se comporta igual que un `clickable` común.
 */
@Composable
fun Modifier.clickFoco(
    shape: androidx.compose.ui.graphics.Shape,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this.focusRing(source, shape).clip(shape)
        .clickable(interactionSource = source, indication = LocalIndication.current, enabled = enabled, onClick = onClick)
}

/** `Surface` tocable con foco visible para el control remoto (mismo aspecto que `Surface` en el teléfono). */
@Composable
fun FocoSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: androidx.compose.ui.graphics.Shape = androidx.compose.ui.graphics.RectangleShape,
    color: Color = Color.Transparent,
    contentColor: Color = Pal.Text,
    border: androidx.compose.foundation.BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick, enabled = enabled, shape = shape, color = color, contentColor = contentColor, border = border,
        interactionSource = source, modifier = modifier.focusRing(source, shape), content = content,
    )
}

/** Tarjeta translúcida, base de casi todo. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    val source = remember { MutableInteractionSource() }
    val motion = LocalMotion.current
    Column(
        modifier = modifier
            .let { if (onClick != null) it.pressScale(source) else it }
            .clip(shape)
            .background(Pal.Card)
            .border(1.dp, Pal.Border, shape)
            .let { if (onClick != null) it.focusRing(source, shape) else it }
            .let { if (onClick != null) it.clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick) else it }
            .animateContentSize(motion.bouncy()),
        content = content,
    )
}

/** Portada guardada o, si no hay, un bloque del color del anime con sus iniciales. */
@Composable
fun Cover(path: String?, tint: Int?, title: String, modifier: Modifier = Modifier, initialsSize: Int = 28) {
    val covers = LocalGraph.current.covers
    var bmp by remember(path) { mutableStateOf(path?.let { covers.cached(it) }) }
    LaunchedEffect(path) { if (path != null && bmp == null) bmp = covers.load(path) }
    Box(
        modifier = modifier.background(tint?.let { Color(it) } ?: Color(0xFF2E2A2D)),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) {
            Image(b, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                initials(title),
                color = Color.White.copy(alpha = 0.35f),
                fontSize = initialsSize.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

fun initials(title: String): String =
    title.split(' ', '-', ':').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }

@Composable
fun PrimaryButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick, shape = RoundedCornerShape(24.dp), color = Pal.Text, contentColor = Pal.Bg, interactionSource = source,
        modifier = modifier.heightIn(min = 48.dp).focusRing(source, RoundedCornerShape(24.dp), Pal.Sakura),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Box(Modifier.size(8.dp))
            }
            FitText(text, FontWeight.Bold, Pal.Bg)
        }
    }
}

@Composable
fun GhostButton(text: String?, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = text) {
    val source = remember { MutableInteractionSource() }
    Surface(
        interactionSource = source,
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        contentColor = Pal.Text,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x29FFFFFF)),
        modifier = modifier.heightIn(min = 48.dp).focusRing(source, RoundedCornerShape(24.dp)).semantics { if (label != null) contentDescription = label },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (text == null) 14.dp else 16.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            if (icon != null && text != null) Box(Modifier.size(8.dp))
            if (text != null) FitText(text, FontWeight.SemiBold, Pal.Text)
        }
    }
}

@Composable
fun RoundIconButton(icon: ImageVector, label: String, onClick: () -> Unit, background: Color = Color(0x73000000)) {
    FocoSurface(onClick = onClick, shape = CircleShape, color = background, contentColor = Pal.Text, modifier = Modifier.size(44.dp).semantics { contentDescription = label }) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) }
    }
}

/**
 * Tele: pasar el foco por una pestaña o un filtro ya lo elige (como en las apps de tele), sin apretar OK. Menos botones.
 * En el teléfono no hace nada.
 */
@Composable
fun Modifier.elegirAlEnfocar(selected: Boolean, onSelect: () -> Unit): Modifier {
    if (!anchoTele()) return this
    val actual by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val elegido by androidx.compose.runtime.rememberUpdatedState(selected)
    // Solo si llegaste con ← → (moviéndote dentro de la fila). Bajar o subir de pasada nunca cambia nada: en el
    // Calendario, bajar desde la barra elegía «Temporadas» y cambiaba el filtro de tipo sin querer.
    return this.onFocusChanged { if (it.hasFocus && !elegido && TeclaTele.horizontal()) actual() }
}

/** Última flecha del control (la anota MainActivity.dispatchKeyEvent), para saber cómo llegó el foco. */
object TeclaTele {
    @Volatile private var codigo = 0
    @Volatile private var cuando = 0L
    fun registrar(keyCode: Int) { codigo = keyCode; cuando = android.os.SystemClock.uptimeMillis() }
    private fun reciente() = android.os.SystemClock.uptimeMillis() - cuando < 700
    fun horizontal() = reciente() && (codigo == android.view.KeyEvent.KEYCODE_DPAD_LEFT || codigo == android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
    fun vertical() = reciente() && (codigo == android.view.KeyEvent.KEYCODE_DPAD_UP || codigo == android.view.KeyEvent.KEYCODE_DPAD_DOWN)
}

/**
 * Tele: al entrar a una fila con ↑ ↓ el foco cae en lo elegido ([elegido]) y no en lo que quede más cerca en pantalla;
 * al volver, en lo último que tuvo foco.
 */
@Composable
fun Modifier.volverAlElegido(elegido: androidx.compose.ui.focus.FocusRequester): Modifier {
    if (!anchoTele()) return this
    // Hecho a mano (focusRestorer no lo hacía al venir desde otra fila): si la fila recibe el foco con ↑ ↓, se lo
    // pasa a lo elegido. Moverse adentro con ← → no cambia nada.
    var teniaFoco by remember { androidx.compose.runtime.mutableStateOf(false) }
    return this.onFocusChanged {
        if (it.hasFocus && !teniaFoco && TeclaTele.vertical()) runCatching { elegido.requestFocus() }
        teniaFoco = it.hasFocus
    }
}

/** Chip seleccionable (filtros, pestañas, tipos). [alEnfocar]: en la tele se elige con solo pasar el foco. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null, accent: Color = Pal.Accent, alEnfocar: Boolean = false) {
    FocoSurface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) elegidoFondo(accent) else Color.Transparent,
        contentColor = if (selected) elegidoTexto() else Pal.Text,
        border = if (selected) elegidoBorde() else androidx.compose.foundation.BorderStroke(1.dp, Color(0x2EFFFFFF)),
        modifier = (if (alEnfocar) modifier.elegirAlEnfocar(selected, onClick) else modifier).height(40.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (count != null) {
                Text(" $count", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 2.dp), color = (if (selected) elegidoTexto() else Pal.Text).copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
fun PillRow(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(0.dp), content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(padding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color = acento(), height: Dp = 6.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height)).background(Pal.Track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(height)).background(color))
    }
}

@Composable
fun StatusBadge(status: Status?, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        Status.COMPLETED -> Color(0x246ED296) to Pal.Ok
        // «Viendo» en vidrio con letra sakura (antes, lila).
        Status.WATCHING, Status.REWATCHING -> Color(0x33FFFFFF) to Pal.Sakura
        Status.DROPPED -> Color(0x24FF7A7A) to Color(0xFFFFB4B4)
        null -> Color.Transparent to Pal.Muted
        else -> Color(0x14FFFFFF) to Color(0xFFD6D1E6)
    }
    Text(
        status?.label ?: "Fuera de la biblioteca",
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(
                action,
                color = acento(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickFoco(RoundedCornerShape(12.dp), onClick = onAction).padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

/** Mensaje para cuando no hay nada que mostrar. */
@Composable
fun EmptyNote(title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    GlassCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, color = Pal.Muted, fontSize = 13.sp, lineHeight = 19.sp)
            if (action != null) {
                Box(Modifier.padding(top = 6.dp)) { action() }
            }
        }
    }
}

fun copyText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Título", text))
    Toast.makeText(context, "Copiado: $text", Toast.LENGTH_SHORT).show()
}

fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

/** Color del título de una franquicia: el sacado de la portada, o blanco. */
fun Franchise.titleColorOrDefault(): Color =
    titleColor?.let { Color(it) } ?: tint?.let { Color(Covers.readable(it)) } ?: Pal.Text

/** El logo del anime (su tipografía) si lo tiene; si no, el nombre escrito con el color de la portada. */
@Composable
fun TitleLogo(f: Franchise, maxHeight: Dp, fontSize: Int, modifier: Modifier = Modifier, maxLines: Int = 2) {
    val logo = f.logoPath
    if (logo != null) {
        val covers = LocalGraph.current.covers
        var bmp by remember(logo) { mutableStateOf(covers.cached(logo)) }
        LaunchedEffect(logo) { if (bmp == null) bmp = covers.load(logo) }
        val b = bmp
        if (b != null) {
            // Logos oscuros (TONIKAWA, Tsurezure…) se pierden sobre el fondo oscuro: llevan un halo claro detrás.
            val dark = remember(b) { logoIsDark(b) }
            Box(modifier.heightIn(max = maxHeight).fillMaxWidth(0.85f)) {
                if (dark) {
                    // Dos capas del logo en blanco: una difusa (resplandor) y otra casi nítida (contorno). Sin recortar en
                    // rectángulo (Unbounded), para que no se vea una caja gris.
                    for ((r, a) in listOf(10.dp to 0.7f, 2.5.dp to 0.95f)) {
                        Image(
                            b, contentDescription = null, contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White),
                            modifier = Modifier.matchParentSize().blur(r, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded).alpha(a),
                        )
                    }
                }
                Image(
                    b, contentDescription = f.title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier.heightIn(max = maxHeight).fillMaxWidth(),
                )
            }
            return
        }
    }
    Text(
        f.title,
        color = f.titleColorOrDefault(),
        fontSize = fontSize.sp,
        lineHeight = (fontSize * 1.1f).sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** Texto de botón en un renglón: con letra grande se achica (hasta 10 sp) en vez de cortarse con «…». */
@Composable
private fun FitText(text: String, weight: FontWeight, color: Color) {
    androidx.compose.foundation.text.BasicText(
        text, maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(color = color, fontWeight = weight),
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp),
    )
}

/** ¿El logo es oscuro? Promedio de luminancia de sus píxeles visibles (los transparentes no cuentan). */
private fun logoIsDark(img: androidx.compose.ui.graphics.ImageBitmap): Boolean = runCatching {
    val bmp = img.asAndroidBitmap()
    val stepX = (bmp.width / 48).coerceAtLeast(1)
    val stepY = (bmp.height / 24).coerceAtLeast(1)
    var sum = 0.0
    var n = 0
    var y = 0
    while (y < bmp.height) {
        var x = 0
        while (x < bmp.width) {
            val c = bmp.getPixel(x, y)
            if ((c ushr 24) > 128) {
                sum += (0.2126 * ((c shr 16) and 0xFF) + 0.7152 * ((c shr 8) and 0xFF) + 0.0722 * (c and 0xFF)) / 255.0
                n++
            }
            x += stepX
        }
        y += stepY
    }
    n > 0 && sum / n < 0.3
}.getOrDefault(false)

/** Colores de texto que se leen sobre una imagen, según qué tan clara es. */
data class Legible(val text: Color, val muted: Color, val shadow: androidx.compose.ui.graphics.Shadow)

/**
 * Para textos sobre una portada (no el título ni el logo, que ya están hechos para verse): blanco con sombra si la
 * imagen es oscura; casi negro con un halo claro si es muy clara.
 */
@Composable
fun rememberLegible(path: String?): Legible {
    val covers = LocalGraph.current.covers
    var lum by remember(path) { mutableStateOf(path?.let { covers.cachedLuminance(it) }) }
    LaunchedEffect(path) { if (path != null && lum == null) lum = covers.luminance(path) }
    val light = (lum ?: 0f) > 0.62f
    return if (light) {
        Legible(Color(0xFF15131C), Color(0xFF2E2A3A), androidx.compose.ui.graphics.Shadow(Color(0x99FFFFFF), androidx.compose.ui.geometry.Offset(0f, 1f), 8f))
    } else {
        Legible(Color.White, Color(0xFFE4E0F0), androidx.compose.ui.graphics.Shadow(Color(0xB3000000), androidx.compose.ui.geometry.Offset(0f, 1.5f), 10f))
    }
}

/**
 * Cápsula mientras se arma o actualiza una franquicia: chica, abajo, sin bloquear nada (podés seguir usando la app).
 * Va una sola vez, en la raíz de la app.
 */
@Composable
fun SyncProgressDialog() {
    val text = LocalGraph.current.sync.progress
    androidx.compose.animation.AnimatedVisibility(
        visible = text != null,
        enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut(),
    ) {
        var last by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
        if (text != null) last = text
        Surface(
            shape = RoundedCornerShape(50),
            color = Color(0xF21E1B2A),
            contentColor = Pal.Text,
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x22FFFFFF)),
            shadowElevation = 8.dp,
        ) {
            Row(
                Modifier.padding(start = 14.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = acento())
                Column {
                    Text("Armando la franquicia ✨", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(last, fontSize = 11.sp, color = Pal.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** ¿Pantalla ancha (tele, tablet)? Desde 840 dp el diseño usa columnas y menú al costado. */
@Composable
fun anchoTele(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840

/** Una fila de [cols] elementos del mismo ancho (con una sola columna, uno debajo del otro). */
@Composable
fun <T> FilaDe(cols: Int, row: List<T>, gap: Dp = 14.dp, content: @Composable (T) -> Unit) {
    if (cols <= 1) { row.forEach { content(it) }; return }
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        row.forEach { Box(Modifier.weight(1f)) { content(it) } }
        repeat(cols - row.size) { Box(Modifier.weight(1f)) }
    }
}

/**
 * Abre un selector de Android (archivos, Drive, fotos). Muchas teles no lo traen: en vez de cerrarse la app, avisa.
 */
fun abrirSelector(context: Context, abrir: () -> Unit) {
    try {
        abrir()
    } catch (e: android.content.ActivityNotFoundException) {
        toast(context, "Este aparato no tiene selector de archivos 😿 Hacelo desde el teléfono 📱")
    }
}

/**
 * Campos de texto en la tele: el teclado no aparece al pasar con las flechas (molesta y tapa la pantalla), sale al
 * apretar OK. En el teléfono, igual que siempre.
 */
@Composable
fun tecladoOpciones(
    ime: androidx.compose.ui.text.input.ImeAction = androidx.compose.ui.text.input.ImeAction.Default,
): androidx.compose.foundation.text.KeyboardOptions =
    androidx.compose.foundation.text.KeyboardOptions(imeAction = ime, showKeyboardOnFocus = !anchoTele())

/** OK del control sobre un campo de texto (tele): abre el teclado. Va junto con [tecladoOpciones]. */
@Composable
fun Modifier.tecladoConOk(): Modifier {
    if (!anchoTele()) return this
    val teclado = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    return this.onPreviewKeyEvent { e ->
        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp &&
            (e.key == androidx.compose.ui.input.key.Key.DirectionCenter || e.key == androidx.compose.ui.input.key.Key.Enter)
        ) { teclado?.show(); true } else false
    }
}

/** Clic de una tarjeta con portada: en el teléfono con recorte y ondita, como siempre. */
@Composable
fun Modifier.tarjetaClic(
    source: androidx.compose.foundation.interaction.MutableInteractionSource,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
): Modifier =
    // Tele: sin recorte ni sombreado de toda la tarjeta (recortaba el aro agrandado de la portada y la última línea).
    if (anchoTele()) this.clickable(interactionSource = source, indication = null, onClick = onClick)
    else this.clip(shape).clickable(interactionSource = source, indication = androidx.compose.foundation.LocalIndication.current, onClick = onClick)

/** Aro y leve agrandado de una portada cuando su tarjeta tiene el foco (tele). El texto de abajo no queda tapado. */
@Composable
fun Modifier.anilloPortada(
    source: androidx.compose.foundation.interaction.InteractionSource,
    shape: androidx.compose.ui.graphics.Shape,
): Modifier {
    val focused by source.collectIsFocusedAsState()
    val escala by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.04f else 1f, label = "portada")
    return this.graphicsLayer { scaleX = escala; scaleY = escala }.let { if (focused) it.border(3.dp, Pal.Text, shape) else it }
}

/**
 * Campo de texto en la tele: con las flechas se pasa por encima sin entrar (ni teclado ni foco atrapado); OK entra y
 * abre el teclado; ↑ ↓ (con el teclado cerrado) o «Buscar» salen. En el teléfono el campo queda igual que siempre.
 */
@Composable
fun CampoTele(shape: androidx.compose.ui.graphics.Shape, campo: @Composable (Modifier) -> Unit) {
    if (!anchoTele()) { campo(Modifier); return }
    var editando by remember { mutableStateOf(false) }
    var tuvoFoco by remember { mutableStateOf(false) }
    val req = remember { androidx.compose.ui.focus.FocusRequester() }
    val teclado = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focos = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(editando) {
        if (editando) { kotlinx.coroutines.delay(60); runCatching { req.requestFocus() }; teclado?.show() }
    }
    Box(if (editando) Modifier else Modifier.clickFoco(shape) { editando = true }) {
        campo(
            Modifier
                .focusRequester(req)
                .focusProperties { canFocus = editando }
                .onFocusChanged { if (it.isFocused) tuvoFoco = true else if (tuvoFoco) { tuvoFoco = false; editando = false } }
                .onPreviewKeyEvent { e ->
                    val abajo = e.key == androidx.compose.ui.input.key.Key.DirectionDown
                    val arriba = e.key == androidx.compose.ui.input.key.Key.DirectionUp
                    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && (abajo || arriba)) {
                        teclado?.hide()
                        focos.moveFocus(if (abajo) androidx.compose.ui.focus.FocusDirection.Down else androidx.compose.ui.focus.FocusDirection.Up)
                        true
                    } else false
                },
        )
    }
}

/** Opción de menú desplegable con aro de foco (tele); en el teléfono, igual que la de Material. */
@Composable
fun MenuItemFoco(text: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.DropdownMenuItem(
        text = text, onClick = onClick, interactionSource = source,
        modifier = modifier.focusRing(source, RoundedCornerShape(8.dp)),
    )
}

/**
 * Deslizador manejable con el control (tele): ↑ ↓ pasan a lo de arriba/abajo (antes el deslizador se quedaba con todas
 * las flechas y no se podía salir sin Atrás) y ← → bajan/suben el valor de a un paso (1/20 del rango).
 */
@Composable
fun Modifier.deslizadorConControl(value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, pasoFijo: Float? = null): Modifier {
    if (!anchoTele()) return this
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    val paso = pasoFijo ?: ((range.endInclusive - range.start) / 20f)
    return this.onPreviewKeyEvent { e ->
        val k = e.key
        val flecha = k == androidx.compose.ui.input.key.Key.DirectionUp || k == androidx.compose.ui.input.key.Key.DirectionDown ||
            k == androidx.compose.ui.input.key.Key.DirectionLeft || k == androidx.compose.ui.input.key.Key.DirectionRight
        if (!flecha) return@onPreviewKeyEvent false
        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) when (k) {
            androidx.compose.ui.input.key.Key.DirectionUp -> fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)
            androidx.compose.ui.input.key.Key.DirectionDown -> fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
            androidx.compose.ui.input.key.Key.DirectionLeft -> onChange((value - paso).coerceIn(range.start, range.endInclusive))
            else -> onChange((value + paso).coerceIn(range.start, range.endInclusive))
        }
        true
    }
}

/**
 * Avance de la importación de un respaldo (corre en segundo plano): «Importando 3 de 35 · Frieren» mientras dura y el
 * resumen al terminar. Se ve al volver a Respaldo aunque hayas salido de la app.
 */
@Composable
fun AvanceImportacion(soloEnCurso: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val flujo = remember { com.mochi.guide.data.Importar.estado(context) }
    val info by flujo.collectAsState(initial = null)
    val i = info ?: return
    when (i.state) {
        androidx.work.WorkInfo.State.RUNNING, androidx.work.WorkInfo.State.ENQUEUED -> Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Pal.Sakura)
            Text(
                "Importando " + (i.progress.getString(com.mochi.guide.data.Importar.AVANCE) ?: "…") + " 🌸",
                fontSize = 12.sp, color = Pal.Muted,
            )
        }
        androidx.work.WorkInfo.State.SUCCEEDED -> if (!soloEnCurso) i.outputData.getString(com.mochi.guide.data.Importar.RESUMEN)?.let {
            Text("Última importación: $it", fontSize = 12.sp, color = Pal.Muted, lineHeight = 16.sp)
        }
        androidx.work.WorkInfo.State.FAILED -> if (!soloEnCurso) i.outputData.getString(com.mochi.guide.data.Importar.ERROR)?.let {
            Text(it, fontSize = 12.sp, color = Color(0xFFFFB4B4), lineHeight = 16.sp)
        }
        else -> {}
    }
}

/**
 * Tono dinámico del fondo: pasa por los colores de las portadas de lo que estás viendo, uno cada [cadaMin] minutos
 * (el fondo ya cambia de color con una transición suave). null si está apagado o no hay colores.
 */
@Composable
fun tonoDinamico(on: Boolean, colores: List<Int>, cadaMin: Int): Int? {
    if (!on || colores.isEmpty()) return null
    var i by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(on, cadaMin) {
        while (true) { kotlinx.coroutines.delay(cadaMin.coerceAtLeast(1) * 60_000L); i++ }
    }
    return colores[i % colores.size]
}

/** Tonos fijos para elegir (kawaii, sin lila): sakura, durazno, limón, matcha, menta, cielo, coral y noche. */
val TONOS_FIJOS = listOf(
    0xFFF7CFE0.toInt() to "Sakura", 0xFFFFC8A2.toInt() to "Durazno", 0xFFFFE89A.toInt() to "Limón",
    0xFFA8E6B8.toInt() to "Matcha", 0xFF9FE8D8.toInt() to "Menta", 0xFF9ED8FF.toInt() to "Cielo",
    0xFFFF9E9E.toInt() to "Coral", 0xFF7D8CC4.toInt() to "Noche",
)

/** Menú desplegable de vidrio (estado, imágenes): translúcido, con borde claro, en vez del gris oscuro de Material. */
@Composable
fun MenuVidrio(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    androidx.compose.material3.DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(20.dp),
        containerColor = Color(0xE0302A36),
        tonalElevation = 0.dp,
        shadowElevation = 16.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x47FFFFFF)),
        content = content,
    )
}

/** Botón de texto (ventanas) con aro de foco en la tele; en el teléfono, igual que el de Material. */
@Composable
fun BotonTexto(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.TextButton(
        onClick = onClick, enabled = enabled, interactionSource = source,
        modifier = modifier.focusRing(source, RoundedCornerShape(20.dp)), content = content,
    )
}

/**
 * Tele: la imagen panorámica (banner de AniList) de una temporada, de fondo, ocupando el ancho de arriba y fundida
 * hacia abajo y hacia la izquierda (ahí va el texto). Si la obra no tiene, no dibuja nada y queda el fondo de siempre.
 */
@Composable
fun FondoPanoramico(anilistId: Int?, modifier: Modifier = Modifier) {
    if (anilistId == null || !anchoTele()) return
    val covers = LocalGraph.current.covers
    var bmp by remember(anilistId) { mutableStateOf(covers.fondoEnCache(anilistId)) }
    val aparece = remember(anilistId) { androidx.compose.animation.core.Animatable(if (bmp != null) 1f else 0f) }
    LaunchedEffect(anilistId) {
        if (bmp == null) bmp = covers.fondo(anilistId)
        if (bmp != null) aparece.animateTo(1f, androidx.compose.animation.core.tween(700))
    }
    val b = bmp ?: return
    Image(
        b, contentDescription = null, contentScale = ContentScale.Crop,
        alignment = androidx.compose.ui.BiasAlignment(0f, -0.4f),
        // El fundido ya viene pintado en la imagen (Covers.fondo): aquí solo se dibuja, sin capa extra.
        modifier = modifier.graphicsLayer { alpha = aparece.value },
    )
}

/** Fondo de lo elegido (chips, pestañas, días): vidrio claro en el teléfono y en la tele (antes, lila). */
@Suppress("UNUSED_PARAMETER")
@Composable
fun elegidoFondo(accent: Color = Pal.Accent): Color = Color(0x4DFFFFFF)

/** Texto sobre lo elegido. */
@Composable
fun elegidoTexto(): Color = Color.White

/** Borde de vidrio de lo elegido. */
@Composable
fun elegidoBorde(): androidx.compose.foundation.BorderStroke? = androidx.compose.foundation.BorderStroke(1.dp, Color(0x73FFFFFF))

/** Color de los detalles (fechas, enlaces, puntitos): rosa sakura (antes, lila en el teléfono). */
@Composable
fun acento(): Color = Pal.Sakura
