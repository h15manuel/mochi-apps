package com.mochi.guide.ui

import androidx.compose.ui.graphics.asAndroidBitmap

import androidx.compose.ui.draw.alpha

import androidx.compose.ui.draw.blur

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.Covers
import kotlinx.coroutines.launch
import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Status

/** Cuánto crece lo que tiene el control encima: las tarjetas con imagen, entero; los botones, menos; las filas largas, apenas. */
enum class Crece(val parte: Float) { TARJETA(1f), BOTON(0.7f), FILA(0.2f) }

/** De 0 a 1, lo que va entrando el foco del control. Solo se lee al dibujar: no rehace la pantalla en cada cuadro. */
@Composable
private fun entrada(enfocado: Boolean): androidx.compose.runtime.State<Float> =
    androidx.compose.animation.core.animateFloatAsState(if (enfocado) 1f else 0f, androidx.compose.animation.core.tween(LocalMotion.current.ms(MedidasTele.RAPIDEZ)), label = "foco")

private fun Modifier.crecer(a: androidx.compose.runtime.State<Float>, cuanto: Crece, enfocado: Boolean): Modifier =
    zIndex(if (enfocado) 1f else 0f).graphicsLayer { val e = 1f + (MedidasTele.AGRANDA - 1f) * cuanto.parte * a.value; scaleX = e; scaleY = e }

/**
 * Un halo alrededor de la forma, nunca encima de ella. Se difumina una sola vez, chico, la primera vez que se necesita; después
 * la pantalla solo estira esa imagen. Difuminarlo en cada cuadro mientras crecía trababa la tele.
 */
private fun Modifier.resplandor(shape: androidx.compose.ui.graphics.Shape, a: androidx.compose.runtime.State<Float>): Modifier = drawWithCache {
    val sale = 34.dp.toPx()
    var halo: androidx.compose.ui.graphics.ImageBitmap? = null
    fun pintar(): androidx.compose.ui.graphics.ImageBitmap {
        val chico = 0.25f
        val b = android.graphics.Bitmap.createBitmap(
            ((size.width + 2 * sale) * chico).toInt().coerceAtLeast(1), ((size.height + 2 * sale) * chico).toInt().coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888,
        )
        val c = android.graphics.Canvas(b).apply { scale(chico, chico); translate(sale, sale) }
        val forma = androidx.compose.ui.graphics.Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }.asAndroidPath()
        val p = android.graphics.Paint().apply {
            isAntiAlias = true; color = Pal.Brillo.toArgb(); style = android.graphics.Paint.Style.FILL_AND_STROKE; strokeWidth = 10.dp.toPx()
            maskFilter = android.graphics.BlurMaskFilter(22.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        c.drawPath(forma, p)
        // El hueco de la forma: sin él, un fondo transparente se vería gris.
        c.drawPath(forma, android.graphics.Paint().apply { isAntiAlias = true; xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR) })
        return b.asImageBitmap()
    }
    onDrawBehind {
        if (a.value <= 0.01f || size.width < 1f || size.height < 1f) return@onDrawBehind
        val h = halo ?: pintar().also { halo = it }
        drawImage(
            h, dstOffset = androidx.compose.ui.unit.IntOffset(-sale.toInt(), -sale.toInt()),
            dstSize = androidx.compose.ui.unit.IntSize((size.width + 2 * sale).toInt(), (size.height + 2 * sale).toInt()), alpha = a.value * 0.55f,
        )
    }
}

/**
 * Lo que tiene el control encima: crece y brilla alrededor; las filas además se aclaran con la luz de siempre al tocarlas. Es
 * como lo eligió Nacho en la muestra (1/1/2027). Va antes de recortar y de pintar el fondo, para que crezca todo
 * junto y el halo no se corte. En el teléfono, un borde fino (solo se ve con teclado).
 */
@Composable
fun Modifier.focusRing(
    source: androidx.compose.foundation.interaction.InteractionSource,
    shape: androidx.compose.ui.graphics.Shape,
    cuanto: Crece = Crece.FILA,
): Modifier {
    val focused by source.collectIsFocusedAsState()
    if (!anchoTele()) return if (focused) this.border(MedidasTele.Aro, Pal.Text, shape) else this
    val a = entrada(focused)
    return this.crecer(a, cuanto, focused).resplandor(shape, a)
}

/** Tele: el elemento de una lista que tiene el control se dibuja encima de sus vecinos, porque crece. */
@Composable
fun Modifier.alFrente(): Modifier {
    if (!anchoTele()) return this
    var dentro by remember { mutableStateOf(false) }
    return this.onFocusChanged { dentro = it.hasFocus }.zIndex(if (dentro) 1f else 0f)
}

/** Medidas de la tele que eligió Nacho en la muestra de diseño (1/1/2027). Se cambian aquí y valen en toda la app. */
object MedidasTele {
    /** Cuánto se agranda una tarjeta con el control encima, y cuánto demora. */
    const val AGRANDA = 1.16f
    const val RAPIDEZ = 400
    /** Grosor del borde de lo elegido, donde se usa borde. */
    val Aro = 1.dp
    /** De los costados de la pantalla al contenido, el mismo en todas las pantallas. */
    val Margen = 21.dp
    /** Entre las tarjetas de una fila que se desliza. */
    val Entre = 18.dp
    /** Ancho de un video («Seguir viendo»). */
    val Video = 232.dp
    /** Portada de Inicio: desde qué parte del ancho aparece la imagen y en cuánto termina de verse. */
    const val IMAGEN_DESDE = 0.22f
    const val IMAGEN_SUAVE = 0.38f
}

/** Separación entre las tarjetas de una fila que se desliza. */
@Composable
fun entreTarjetas(): Dp = if (anchoTele()) MedidasTele.Entre else 12.dp

/**
 * `clickable` con foco visible para el control remoto: recorta con [shape], muestra el borde al tener el foco y
 * responde a OK. En el teléfono se ve y se comporta igual que un `clickable` común.
 */
@Composable
fun Modifier.clickFoco(
    shape: androidx.compose.ui.graphics.Shape,
    enabled: Boolean = true,
    /** Mantener apretado (u OK en la tele): las opciones. */
    onLargo: (() -> Unit)? = null,
    cuanto: Crece = Crece.FILA,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this.focusRing(source, shape, cuanto).clip(shape)
        .combinedClickable(interactionSource = source, indication = LocalIndication.current, enabled = enabled, onLongClickLabel = OPCIONES.takeIf { onLargo != null }, onLongClick = onLargo, onClick = onClick)
}

/**
 * Fila de texto tocable, sin fondo propio. La esquina redonda del toque queda por fuera del texto: si va justo encima, le
 * corta la punta a la primera letra. Sobresale un poco a los lados sin mover nada de su lugar.
 */
@Composable
fun Modifier.filaFoco(onClick: () -> Unit): Modifier = layout { m, c ->
    val x = 8.dp.roundToPx(); val y = 4.dp.roundToPx()
    val p = m.measure(c.offset(2 * x, 2 * y))
    layout((p.width - 2 * x).coerceAtLeast(0), (p.height - 2 * y).coerceAtLeast(0)) { p.place(-x, -y) }
}.clickFoco(Forma.Chica, onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp)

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
    /** Es un botón: con el control encima se pone blanco con letra negra (su contenido usa el color que recibe). */
    boton: Boolean = false,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val lleno = boton && focused && anchoTele()
    Surface(
        onClick = onClick, enabled = enabled, shape = shape, color = if (lleno) Pal.Text else color, contentColor = if (lleno) Pal.Bg else contentColor, border = border,
        interactionSource = source, modifier = modifier.focusRing(source, shape, if (boton) Crece.BOTON else Crece.FILA), content = content,
    )
}

/** Lo que dice el lector de pantalla al mantener apretado. */
internal const val OPCIONES = "Opciones"

/** Tarjeta gris lisa, base de casi todo. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
    onLargo: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    val source = remember { MutableInteractionSource() }
    val motion = LocalMotion.current
    Column(
        modifier = modifier.esPanel()
            .let { if (onClick != null) it.pressScale(source).focusRing(source, shape) else it }
            .clip(shape)
            .background(Pal.Card)
            .let { if (onClick != null) it.combinedClickable(interactionSource = source, indication = LocalIndication.current, onLongClickLabel = OPCIONES.takeIf { onLargo != null }, onLongClick = onLargo, onClick = onClick) else it }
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
        modifier = modifier.esImagen().background(tint?.let { Color(it) } ?: Pal.CardStrong),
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
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

fun initials(title: String): String =
    title.split(' ', '-', ':').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }

/** El botón principal: blanco, uno por pantalla. */
@Composable
fun PrimaryButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Boton(text, icon, onClick, modifier, Pal.Text, Pal.Bg, text, principal = true)

/** El botón secundario: gris liso. */
@Composable
fun GhostButton(text: String?, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = text) =
    Boton(text, icon, onClick, modifier, Pal.CardStrong, Pal.Text, label)

@Composable
private fun Boton(text: String?, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier, normal: Color, suya: Color, label: String?, principal: Boolean = false) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // Tele: el gris se pone blanco y el blanco, rosado: con los dos juntos se distingue cuál tiene el control.
    val lleno = focused && anchoTele()
    val fondo = if (!lleno) normal else if (principal) Pal.Sakura else Pal.Text
    val letra = if (lleno) Pal.Bg else suya
    Surface(
        onClick = onClick, shape = Forma.Completa, color = fondo, contentColor = letra, interactionSource = source,
        modifier = modifier.heightIn(min = 48.dp).pressScale(source).focusRing(source, Forma.Completa, Crece.BOTON).semantics { if (label != null) contentDescription = label },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (text == null) 14.dp else 20.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            if (icon != null && text != null) Box(Modifier.size(8.dp))
            if (text != null) FitText(text, FontWeight.SemiBold, letra)
        }
    }
}

@Composable
fun RoundIconButton(icon: ImageVector, label: String, onClick: () -> Unit, background: Color = Pal.SobreImagen, modifier: Modifier = Modifier) {
    FocoSurface(onClick = onClick, boton = true, shape = CircleShape, color = background, contentColor = Pal.Text, modifier = modifier.size(48.dp).semantics { contentDescription = label }) {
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
    // Al pasar de una fila a otra de adentro, el foco se suelta y vuelve en el mismo instante: eso no es entrar. Sin esta
    // diferencia, en los capítulos de una ficha ↑ y ↓ devolvían siempre al que te tocaba.
    var teniaFoco by remember { androidx.compose.runtime.mutableStateOf(false) }
    var solto by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val alcance = androidx.compose.runtime.rememberCoroutineScope()
    return this.onFocusChanged {
        val ahora = android.os.SystemClock.uptimeMillis()
        if (it.hasFocus && !teniaFoco && ahora - solto > 60 && TeclaTele.vertical()) {
            runCatching { elegido.requestFocus() }
            // Pedido a mitad del cambio de foco, a veces lo pisa el que venía entrando: se repite apenas termina.
            alcance.launch { runCatching { elegido.requestFocus() } }
        }
        if (!it.hasFocus && teniaFoco) solto = ahora
        teniaFoco = it.hasFocus
    }
}

/** Filtro o pestaña: gris oscuro; lo elegido, gris claro. [alEnfocar]: en la tele se elige con solo pasar el foco. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null, icono: ImageVector? = null, abre: Boolean = false, alEnfocar: Boolean = false) {
    val fondo by androidx.compose.animation.animateColorAsState(if (selected) elegidoFondo() else Pal.CardStrong, androidx.compose.animation.core.tween(LocalMotion.current.ms(180)), label = "filtro")
    val letra = if (selected) elegidoTexto() else Pal.Text
    val toque = rememberToque()
    FocoSurface(
        onClick = { toque(); onClick() },
        shape = Forma.Completa,
        color = fondo,
        contentColor = letra,
        boton = true,
        modifier = (if (alEnfocar) modifier.elegirAlEnfocar(selected, onClick) else modifier).height(40.dp).semantics { this.selected = selected },
    ) {
        Row(Modifier.padding(horizontal = 16.dp).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            if (icono != null) Icon(icono, contentDescription = null, modifier = Modifier.padding(end = 7.dp).size(16.dp))
            Text(text, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (count != null) Text("$count", fontSize = Letra.Detalle, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp), color = androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.65f))
            // Abre un menú en vez de elegirse.
            if (abre) Icon(AppIcons.Chevron, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(16.dp))
        }
    }
}

/** Una vibración corta al elegir. Usa la del sistema: si la vibración al tocar está apagada en Android, no vibra. */
@Composable
fun rememberToque(): () -> Unit {
    val v = androidx.compose.ui.platform.LocalView.current
    return remember(v) { { v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) } }
}

@Composable
fun PillRow(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(0.dp), content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(padding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/**
 * Tele: ← y → se quedan dentro de la fila. En la última tarjeta, → no encontraba nada al lado y el foco saltaba al menú de
 * arriba (y la pantalla se iba con él).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.quedaEnLaFila(): Modifier = this.focusProperties {
    onExit = {
        if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Left || requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Right) cancelFocusChange()
    }
}.focusGroup()

/** Dónde quedó el foco en una fila de tarjetas de la tele. */
class MemoriaFila internal constructor(private val guardado: androidx.compose.runtime.MutableState<String?>) {
    internal val focos = HashMap<String, androidx.compose.ui.focus.FocusRequester>()
    internal var dentro = false
    internal var ultimo: String? by guardado
}

@Composable
fun rememberMemoriaFila(): MemoriaFila {
    val guardado = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    return remember { MemoriaFila(guardado) }
}

/**
 * Tele: al entrar a la fila con ↑ ↓ el foco cae en la tarjeta donde estabas o, la primera vez, en la primera. Antes caía en
 * la que quedara más cerca de lo anterior: bajando desde la portada, se saltaba las primeras.
 */
@Composable
fun Modifier.entraDondeEstaba(fila: MemoriaFila, primera: String): Modifier {
    if (!anchoTele()) return this
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return this.onFocusChanged {
        val entra = it.hasFocus && !fila.dentro && TeclaTele.vertical()
        fila.dentro = it.hasFocus
        if (entra) {
            val destino = fila.ultimo?.takeIf { u -> u in fila.focos } ?: primera
            // En el cuadro siguiente: pedido aquí mismo, el movimiento que está terminando lo pisaba.
            scope.launch { androidx.compose.runtime.withFrameNanos { }; if (fila.dentro) runCatching { fila.focos[destino]?.requestFocus() } }
        }
    }
}

/** Cada tarjeta de una fila con [entraDondeEstaba]. */
@Composable
fun Modifier.enFila(fila: MemoriaFila, clave: String): Modifier {
    if (!anchoTele()) return this
    val foco = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.DisposableEffect(fila, clave) {
        fila.focos[clave] = foco
        onDispose { if (fila.focos[clave] === foco) fila.focos.remove(clave) }
    }
    // Donde cae al entrar no cuenta: la fila lo manda a su lugar.
    return this.alFrente().focusRequester(foco).onFocusChanged { if (it.hasFocus && (fila.dentro || !TeclaTele.vertical())) fila.ultimo = clave }
}

/** Una fila que se desliza llega hasta el borde de la pantalla, aunque la lista donde está tenga margen. */
fun Modifier.hastaElBorde(margen: Dp): Modifier = this.layout { medible, c ->
    val m = margen.roundToPx()
    val p = medible.measure(c.copy(minWidth = 0, maxWidth = c.maxWidth + 2 * m))
    layout(c.maxWidth, p.height) { p.place(-m, 0) }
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
        Status.COMPLETED -> Pal.Alta to Pal.Ok
        // «Viendo» en vidrio con letra sakura (antes, lila).
        Status.WATCHING, Status.REWATCHING -> Pal.Alta to Pal.Sakura
        Status.DROPPED -> Pal.PeligroFondo to Pal.Peligro
        null -> Color.Transparent to Pal.Muted
        else -> Pal.Alta to Pal.Text
    }
    Text(
        status?.label ?: "Fuera de la biblioteca",
        color = fg,
        fontSize = Letra.Minimo,
        fontWeight = FontWeight.Bold,
        modifier = modifier.clip(Forma.Chica).background(bg).padding(horizontal = 10.dp, vertical = 6.dp),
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
                fontSize = Letra.Detalle,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickFoco(Forma.Chica, onClick = onAction).padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

/** Mientras carga: siluetas con la forma de lo que viene, latiendo suave. [texto] lo dice el lector de pantalla. */
@Composable
fun Siluetas(texto: String, modifier: Modifier = Modifier, filas: Int = 5, ancho: Dp = 128.dp, alto: Dp = 72.dp) {
    androidx.compose.runtime.DisposableEffect(Unit) { AiriEventos.cargando++; onDispose { AiriEventos.cargando-- } }
    val quieto = LocalMotion.current.reduce
    val late = androidx.compose.animation.core.rememberInfiniteTransition(label = "siluetas")
    val a by late.animateFloat(
        0.5f, if (quieto) 0.5f else 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "late",
    )
    Column(modifier.fillMaxWidth().semantics { contentDescription = texto }.graphicsLayer { alpha = a }, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(filas) { i ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(width = ancho, height = alto).clip(Forma.Chica).background(Pal.CardStrong))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(Modifier.fillMaxWidth(if (i % 2 == 0) 0.85f else 0.65f).height(13.dp).clip(Forma.Completa).background(Pal.CardStrong))
                    Box(Modifier.fillMaxWidth(0.4f).height(11.dp).clip(Forma.Completa).background(Pal.Card))
                }
            }
        }
    }
}

/** Mensaje para cuando no hay nada que mostrar. */
@Composable
fun EmptyNote(title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    // Airi reacciona: con pena si algo falló, pensando si no hay nada.
    LaunchedEffect(title) { AiriEventos.pasa(if (title.startsWith("No pude") || title.startsWith("No se pudo") || title.startsWith("Uy")) Momento.ERROR else Momento.VACIO) }
    GlassCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, color = Pal.Muted, fontSize = Letra.Detalle, lineHeight = 19.sp)
            if (action != null) {
                Box(Modifier.padding(top = 6.dp)) { action() }
            }
        }
    }
}

/** [avisar] = false si enseguida se abre otra app y el aviso lo da ella. */
fun copyText(context: Context, text: String, avisar: Boolean = true) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Título", text))
    if (avisar) toast(context, "Copiado: $text")
}

/** Aviso para cuando se está abriendo otra app: el propio quedaría tapado por ella. */
fun toastEnOtraApp(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

/** Aviso corto. Con Mochi Play a la vista es el de la app; si encima hay un video u otra app, el de Android. */
fun toast(context: Context, text: String) {
    if (Avisador.aLaVista) Avisador.mostrar(text) else Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}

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
        fontWeight = FontWeight.Bold,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** Texto de botón en un renglón: con letra grande se achica (hasta 10 sp) en vez de cortarse con «…». */
/** Un texto de una línea que con la letra grande de Android se achica en vez de cortarse. */
@Composable
fun TextoJusto(text: String, estilo: androidx.compose.ui.text.TextStyle, maximo: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier) =
    androidx.compose.foundation.text.BasicText(
        text, modifier = modifier, maxLines = 1, softWrap = false, style = estilo.copy(lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified),
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = maximo),
    )

@Composable
private fun FitText(text: String, weight: FontWeight, color: Color) {
    androidx.compose.foundation.text.BasicText(
        text, maxLines = 1,
        style = letra(color = color, fontWeight = weight),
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

/** Texto claro con sombra, para la parte de abajo de una imagen que se funde con el fondo oscuro. */
@Composable
fun sobreOscuro(): Legible = remember {
    Legible(Color.White, Pal.MutedImagen, androidx.compose.ui.graphics.Shadow(Color(0xCC000000), androidx.compose.ui.geometry.Offset(0f, 1.5f), 12f))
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
            shape = Forma.Completa,
            color = Pal.Alta,
            contentColor = Pal.Text,
        ) {
            Row(
                Modifier.padding(start = 14.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = acento())
                Column {
                    Text("Armando la franquicia", fontSize = Letra.Detalle, fontWeight = FontWeight.Bold)
                    Text(last, fontSize = Letra.Minimo, color = Pal.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    androidx.compose.foundation.layout.Row(Modifier.alFrente(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        row.forEach { Box(Modifier.weight(1f).alFrente()) { content(it) } }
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
        toast(context, "Este aparato no tiene selector de archivos. Hazlo desde el teléfono")
    }
}

/** Campo para escribir: gris y redondeado, con la etiqueta adentro. Al usarlo se aclara. Todos los de la app. */
@Composable
fun coloresCampo() = androidx.compose.material3.TextFieldDefaults.colors(
    focusedContainerColor = Pal.Alta, unfocusedContainerColor = Pal.CardStrong, errorContainerColor = Pal.PeligroFondo, disabledContainerColor = Pal.Card,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
    focusedLabelColor = Pal.Muted, unfocusedLabelColor = Pal.Muted, cursorColor = Pal.Text,
)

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

/** Clic de una tarjeta con portada: en el teléfono se hunde un poco. Sin recorte: las esquinas cortaban el texto de abajo. */
@Composable
fun Modifier.tarjetaClic(
    source: androidx.compose.foundation.interaction.MutableInteractionSource,
    @Suppress("UNUSED_PARAMETER") shape: androidx.compose.ui.graphics.Shape,
    onLargo: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier =
    (if (anchoTele()) this.tarjetaCrece(source) else this.pressScale(source)).combinedClickable(interactionSource = source, indication = null, onLongClickLabel = OPCIONES.takeIf { onLargo != null }, onLongClick = onLargo, onClick = onClick)

@Composable
private fun Modifier.tarjetaCrece(source: androidx.compose.foundation.interaction.InteractionSource): Modifier {
    val focused by source.collectIsFocusedAsState()
    return this.crecer(entrada(focused), Crece.TARJETA, focused)
}

/** El brillo de una portada cuando su tarjeta tiene el control (tele). La tarjeta entera, con su texto, crece en [tarjetaClic]. */
@Composable
fun Modifier.anilloPortada(
    source: androidx.compose.foundation.interaction.InteractionSource,
    shape: androidx.compose.ui.graphics.Shape,
): Modifier {
    if (!anchoTele()) return this
    val focused by source.collectIsFocusedAsState()
    return this.resplandor(shape, entrada(focused))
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

/** El deslizador de toda la app: línea fina y bolita redonda, sin los puntos de Material. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun Deslizador(
    value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, steps: Int = 0,
    source: MutableInteractionSource = remember { MutableInteractionSource() },
) = androidx.compose.material3.Slider(
    value = value, onValueChange = onChange, valueRange = range, steps = steps, interactionSource = source, modifier = modifier,
    thumb = { Box(Modifier.size(22.dp).clip(CircleShape).background(Pal.Text)) },
    track = { ProgressLine((value - range.start) / (range.endInclusive - range.start), height = 5.dp, color = Pal.Text) },
)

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
                "Importando " + (i.progress.getString(com.mochi.guide.data.Importar.AVANCE) ?: "…"),
                fontSize = Letra.Detalle, color = Pal.Muted,
            )
        }
        androidx.work.WorkInfo.State.SUCCEEDED -> if (!soloEnCurso) i.outputData.getString(com.mochi.guide.data.Importar.RESUMEN)?.let {
            Text("Última importación: $it", fontSize = Letra.Detalle, color = Pal.Muted)
        }
        androidx.work.WorkInfo.State.FAILED -> if (!soloEnCurso) i.outputData.getString(com.mochi.guide.data.Importar.ERROR)?.let {
            Text(it, fontSize = Letra.Detalle, color = Pal.Peligro)
        }
        else -> {}
    }
}

/**
 * Tono dinámico del fondo: pasa por los colores de las portadas de lo que estás viendo, uno cada [cadaMin] minutos
 * (el fondo ya cambia de color con una transición suave). Va con el reloj: al abrir la app sigue donde iba, en vez de
 * partir siempre del mismo color. null si está apagado o no hay colores.
 */
@Composable
fun tonoDinamico(on: Boolean, colores: List<Int>, cadaMin: Int): Int? {
    if (!on || colores.isEmpty()) return null
    val cada = cadaMin.coerceAtLeast(1) * 60_000L
    var turno by remember(cada) { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis() / cada) }
    // Al volver a la app se pone al día: con el celular dormido la espera se detiene.
    val vuelta = vueltas()
    LaunchedEffect(cada, vuelta) {
        turno = System.currentTimeMillis() / cada
        while (true) { kotlinx.coroutines.delay(cada - System.currentTimeMillis() % cada + 50); turno = System.currentTimeMillis() / cada }
    }
    val tonos = remember(colores) { tonosDinamicos(colores) }
    return tonos[(turno % tonos.size).toInt()]
}

/** Tonos fijos para elegir (kawaii, sin lila): sakura, durazno, limón, matcha, menta, cielo, coral y noche. */
val TONOS_FIJOS = listOf(
    0xFFF7CFE0.toInt() to "Sakura", 0xFFFFC8A2.toInt() to "Durazno", 0xFFFFE89A.toInt() to "Limón",
    0xFFA8E6B8.toInt() to "Matcha", 0xFF9FE8D8.toInt() to "Menta", 0xFF9ED8FF.toInt() to "Cielo",
    0xFFFF9E9E.toInt() to "Coral", 0xFF7D8CC4.toInt() to "Noche",
)

/** Botón de una hoja o dentro de una tarjeta: gris; el que confirma, blanco; el que borra, rojo suave. */
@Composable
fun BotonTexto(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    peligro: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val principal = LocalPrincipal.current && !peligro
    val focused by source.collectIsFocusedAsState()
    val lleno = focused && anchoTele()
    val fondo = if (lleno) (if (peligro) Pal.Peligro else if (principal) Pal.Sakura else Pal.Text) else if (peligro) Pal.PeligroFondo else if (principal) Pal.Text else Pal.Alta
    val letra = if (lleno) Pal.Bg else if (peligro) Pal.Peligro else if (principal) Pal.Bg else Pal.Text
    androidx.compose.material3.TextButton(
        onClick = onClick, enabled = enabled, interactionSource = source, shape = Forma.Completa,
        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
            containerColor = fondo, contentColor = letra, disabledContainerColor = Pal.CardStrong, disabledContentColor = Pal.Muted.copy(alpha = 0.6f),
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 48.dp).focusRing(source, Forma.Completa, Crece.BOTON), content = content,
    )
}

/**
 * Tele: la imagen panorámica (banner de AniList) de una temporada, de fondo, ocupando el ancho de arriba y fundida
 * hacia abajo y hacia la izquierda (ahí va el texto). Si la obra no tiene, no dibuja nada y queda el fondo de siempre.
 */
@Composable
fun FondoPanoramico(fondo: FondoTele, modifier: Modifier = Modifier) {
    val b = fondo.imagen ?: return
    Image(
        b, contentDescription = null, contentScale = ContentScale.Crop,
        // Ya viene recortada a esta forma y con el fundido pintado (Covers.fondo): aquí solo se dibuja, sin capa extra.
        alignment = Alignment.BottomCenter,
        modifier = modifier.graphicsLayer { alpha = fondo.visible },
    )
}

/** La imagen horizontal de una temporada y cuánto se ve ya. Lo de atrás se apaga a la par: nunca dos imágenes a la vez. */
class FondoTele internal constructor(inicial: ImageBitmap?) {
    internal var imagen by mutableStateOf(inicial)
    internal val aparece = androidx.compose.animation.core.Animatable(if (inicial != null) 1f else 0f)
    val visible: Float get() = aparece.value
}

/** [suave]: qué parte de su ancho, desde la izquierda, se va fundiendo con el fondo (0 = solo una sombra). [forma]: ancho dividido por alto del lugar donde va. En el teléfono no se busca nada. */
@Composable
fun rememberFondoTele(anilistId: Int?, forma: Float, suave: Float = 0f): FondoTele {
    val covers = LocalGraph.current.covers
    val id = anilistId?.takeIf { anchoTele() }
    val fondo = remember(id, forma, suave) { FondoTele(id?.let { covers.fondoEnCache(it, forma, suave) }) }
    LaunchedEffect(fondo) {
        if (id != null && fondo.imagen == null) fondo.imagen = covers.fondo(id, forma, suave)
        if (fondo.imagen != null) fondo.aparece.animateTo(1f, androidx.compose.animation.core.tween(700))
    }
    return fondo
}

/** Lo elegido (filtros, pestañas, días): gris claro con letra blanca, igual en toda la app. */
fun elegidoFondo(): Color = Pal.Elegido

fun elegidoTexto(): Color = Color.White

/** Color de los detalles (fechas, enlaces, puntitos): rosa sakura (antes, lila en el teléfono). */
@Composable
fun acento(): Color = Pal.Sakura
