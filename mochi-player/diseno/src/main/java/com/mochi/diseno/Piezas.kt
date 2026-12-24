package com.mochi.diseno

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** ¿Pantalla ancha (tele, tablet)? Desde 840 dp el diseño usa columnas y menú al costado. */
@Composable
fun anchoTele(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840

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
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick, enabled = enabled, shape = shape, color = color, contentColor = contentColor, border = border,
        interactionSource = source, modifier = modifier.focusRing(source, shape), content = content,
    )
}

/** Tarjeta gris lisa, base de casi todo. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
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
            .let { if (onClick != null) it.focusRing(source, shape) else it }
            .let { if (onClick != null) it.clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick) else it }
            .animateContentSize(motion.bouncy()),
        content = content,
    )
}

/** El botón principal: blanco, uno por pantalla. */
@Composable
fun PrimaryButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Boton(text, icon, onClick, modifier, Pal.Text, Pal.Bg, Pal.Sakura, text)

/** El botón secundario: gris liso. */
@Composable
fun GhostButton(text: String?, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = text) =
    Boton(text, icon, onClick, modifier, Pal.CardStrong, Pal.Text, Pal.Text, label)

@Composable
private fun Boton(text: String?, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier, fondo: Color, letra: Color, aro: Color, label: String?) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick, shape = Forma.Completa, color = fondo, contentColor = letra, interactionSource = source,
        modifier = modifier.heightIn(min = 48.dp).pressScale(source).focusRing(source, Forma.Completa, aro).semantics { if (label != null) contentDescription = label },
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
    FocoSurface(onClick = onClick, shape = CircleShape, color = background, contentColor = Pal.Text, modifier = modifier.size(48.dp).semantics { contentDescription = label }) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) }
    }
}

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
    val fondo = if (peligro) Pal.PeligroFondo else if (principal) Pal.Text else Pal.Alta
    val letra = if (peligro) Pal.Peligro else if (principal) Pal.Bg else Pal.Text
    androidx.compose.material3.TextButton(
        onClick = onClick, enabled = enabled, interactionSource = source, shape = Forma.Completa,
        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
            containerColor = fondo, contentColor = letra, disabledContainerColor = Pal.CardStrong, disabledContentColor = Pal.Muted.copy(alpha = 0.6f),
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 48.dp).focusRing(source, Forma.Completa, if (principal) Pal.Sakura else Pal.Text), content = content,
    )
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
        modifier = (if (alEnfocar) modifier.elegirAlEnfocar(selected, onClick) else modifier).height(40.dp).semantics { this.selected = selected },
    ) {
        Row(Modifier.padding(horizontal = 16.dp).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            if (icono != null) Icon(icono, contentDescription = null, modifier = Modifier.padding(end = 7.dp).size(16.dp))
            Text(text, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (count != null) Text("$count", fontSize = Letra.Detalle, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp), color = letra.copy(alpha = 0.65f))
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
    return this.focusRequester(foco).onFocusChanged { if (it.hasFocus && (fila.dentro || !TeclaTele.vertical())) fila.ultimo = clave }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color = acento(), height: Dp = 6.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height)).background(Pal.Track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(height)).background(color))
    }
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

/** Aviso corto. Con la app a la vista es el de la app; si encima hay un video u otra app, el de Android. */
fun toast(context: Context, text: String) {
    if (Avisador.aLaVista) Avisador.mostrar(text) else Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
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

/** Clic de una tarjeta con portada: en el teléfono se hunde un poco. Sin recorte: las esquinas cortaban el texto de abajo. */
@Composable
fun Modifier.tarjetaClic(
    source: androidx.compose.foundation.interaction.MutableInteractionSource,
    @Suppress("UNUSED_PARAMETER") shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
): Modifier =
    (if (anchoTele()) this else this.pressScale(source)).clickable(interactionSource = source, indication = null, onClick = onClick)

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

/** Lo elegido (filtros, pestañas, días): gris claro con letra blanca, igual en toda la app. */
fun elegidoFondo(): Color = Pal.Elegido

fun elegidoTexto(): Color = Color.White

/** Color de los detalles (fechas, enlaces, puntitos): rosa sakura (antes, lila en el teléfono). */
@Composable
fun acento(): Color = Pal.Sakura

/** Fila con interruptor: se toca entera y con el control es un solo lugar (antes la fila y el interruptor eran dos). */
@Composable
fun ToggleRow(title: String, body: String?, checked: Boolean, punto: Color? = null, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().filaFoco { onChange(!checked) }.heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                role = androidx.compose.ui.semantics.Role.Switch
                toggleableState = androidx.compose.ui.state.ToggleableState(checked)
            },
    ) {
        if (punto != null) Box(Modifier.padding(end = 12.dp).size(10.dp).clip(CircleShape).background(if (checked) punto else Pal.Alta))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto)
            if (body != null) Text(body, color = Pal.Muted, fontSize = Letra.Detalle)
        }
        MochiSwitch(checked, null)
    }
}

@Composable
fun MochiSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?) {
    // Con el control remoto se ve un aro alrededor del interruptor elegido.
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Switch(
        checked = checked, onCheckedChange = onChange, interactionSource = source,
        modifier = Modifier.focusRing(source, Forma.Completa),
        colors = SwitchDefaults.colors(
            checkedTrackColor = Pal.Vidrio, checkedThumbColor = Pal.Bg, checkedBorderColor = Color.Transparent,
            uncheckedTrackColor = Pal.Alta, uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Pal.Text,
        ),
    )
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

/** Una sección de la barra de abajo. */
class Seccion(val label: String, val icon: ImageVector)

/** La barra del teléfono: de tres a cinco secciones, con una píldora que se desliza a la elegida. */
@Composable
fun BarraAbajo(secciones: List<Seccion>, actual: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val toque = rememberToque()
    val motion = LocalMotion.current
    val lugar = actual
    // La píldora se desliza hasta la sección elegida: el borde de adelante llega primero y el de atrás la sigue.
    var antes by remember { androidx.compose.runtime.mutableIntStateOf(lugar) }
    val aLaDerecha = lugar >= antes
    LaunchedEffect(lugar) { antes = lugar }
    val rapido = androidx.compose.animation.core.spring<Float>(0.82f, 700f)
    val lento = androidx.compose.animation.core.spring<Float>(0.9f, 380f)
    val quieto = androidx.compose.animation.core.snap<Float>()
    val izq by androidx.compose.animation.core.animateFloatAsState(lugar.toFloat(), if (motion.reduce) quieto else if (aLaDerecha) lento else rapido, label = "izq")
    val der by androidx.compose.animation.core.animateFloatAsState(lugar + 1f, if (motion.reduce) quieto else if (aLaDerecha) rapido else lento, label = "der")
    // El contenido se apaga bajo la barra: nada se lee detrás de ella.
    Box(modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.75f), 1f to Color.Black))) {
        Row(
            Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 10.dp).fillMaxWidth().height(64.dp)
                .clip(Forma.Completa).background(Pal.Bar).padding(6.dp)
                .drawBehind {
                    val w = size.width / secciones.size
                    drawRoundRect(
                        Pal.Alta, topLeft = androidx.compose.ui.geometry.Offset(izq * w, 0f),
                        size = androidx.compose.ui.geometry.Size((der - izq).coerceAtLeast(0.4f) * w, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
                    )
                },
        ) {
            secciones.forEachIndexed { i, t ->
                val selected = i == actual
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(Forma.Completa)
                        .selectable(selected, role = androidx.compose.ui.semantics.Role.Tab) { if (!selected) toque(); onSelect(i) }
                        .semantics { contentDescription = t.label },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    val color = if (selected) Pal.Text else Pal.Muted
                    Icon(t.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                    TextoJusto(t.label, androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(color = color, fontWeight = FontWeight.SemiBold), Letra.Minimo, Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp))
                }
            }
        }
    }
}
