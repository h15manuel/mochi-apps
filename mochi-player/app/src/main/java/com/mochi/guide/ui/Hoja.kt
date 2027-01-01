package com.mochi.guide.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.mochi.guide.R

internal fun esOk(k: Key) = k == Key.DirectionCenter || k == Key.Enter || k == Key.NumPadEnter

/** Dentro de una hoja, el botón que confirma es el blanco (uno por hoja). */
internal val LocalPrincipal = compositionLocalOf { false }

/**
 * Lo único que se abre encima de una pantalla: menús, preguntas y formularios. En el teléfono sube desde abajo y se cierra
 * arrastrándola, tocando afuera o con Atrás; en la tele (y con el teléfono acostado) aparece centrada. Es una ventana
 * propia: el foco del control no se escapa y al cerrar vuelve a donde estaba.
 */
@Composable
fun Hoja(
    onDismissRequest: () -> Unit,
    /** Hay algo que escribir: ni tocar afuera ni arrastrar la cierran (se perdería). Se sale con Cancelar o con Atrás. */
    escribe: Boolean = false,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit = {},
    dismissButton: (@Composable () -> Unit)? = null,
) {
    val tele = anchoTele()
    val conf = LocalConfiguration.current
    val centrada = tele || conf.screenWidthDp > conf.screenHeightDp
    val quieta = LocalMotion.current.reduce
    val cerrar by rememberUpdatedState(onDismissRequest)
    androidx.compose.runtime.DisposableEffect(Unit) { AiriEventos.hojas++; onDispose { AiriEventos.hojas-- } }
    Dialog(onDismissRequest = { cerrar() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val ventana = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            ventana?.setDimAmount(0.62f)
            ventana?.setWindowAnimations(if (quieta) R.style.HojaQuieta else if (centrada) android.R.style.Animation_Dialog else R.style.Hoja)
        }
        val foco = remember { FocusRequester() }
        // Tele: el foco parte en la primera opción (en una pregunta, la que no cambia nada).
        LaunchedEffect(Unit) { if (tele) { kotlinx.coroutines.delay(120); runCatching { foco.requestFocus() } } }
        var okNuevo by remember { mutableStateOf(false) }
        var bajada by remember { mutableFloatStateOf(0f) }
        var alto by remember { mutableFloatStateOf(1f) }
        val arrastre = rememberDraggableState { d -> bajada = (bajada + d).coerceAtLeast(0f) }
        Box(
            Modifier.fillMaxSize()
                // Tocar afuera cierra. No es una parada del control ni del lector de pantalla: para eso está Atrás.
                .then(if (escribe) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { cerrar() } })
                .statusBarsPadding().imePadding(),
            contentAlignment = if (centrada) Alignment.Center else Alignment.BottomCenter,
        ) {
            // Un aviso con la hoja abierta tiene que verse por encima de ella.
            AvisoVisible(Modifier.align(Alignment.TopCenter).zIndex(1f))
            val forma = if (centrada) Forma.Tarjeta else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                Modifier
                    .padding(top = 24.dp, bottom = if (centrada) 24.dp else 0.dp)
                    .widthIn(max = if (tele) 520.dp else 560.dp).fillMaxWidth()
                    .onSizeChanged { alto = it.height.toFloat().coerceAtLeast(1f) }
                    .graphicsLayer { translationY = bajada }
                    .clip(forma).background(Pal.HojaFondo)
                    // Lo de adentro no cierra la hoja al tocarlo.
                    .pointerInput(Unit) { detectTapGestures { } }
                    .then(
                        if (centrada) Modifier else Modifier.draggable(
                            arrastre, Orientation.Vertical, enabled = !escribe,
                            onDragStopped = { v ->
                                if (v > 1200f || bajada > alto * 0.3f) cerrar() else bajada = 0f
                            },
                        ).navigationBarsPadding(),
                    )
                    .onPreviewKeyEvent { k ->
                        // Se abrió manteniendo OK: hasta soltarlo y apretar de nuevo, esa tecla no elige nada.
                        if (!esOk(k.key)) return@onPreviewKeyEvent false
                        if (k.type == KeyEventType.KeyDown && k.nativeKeyEvent.repeatCount == 0) okNuevo = true
                        !okNuevo
                    }
                    .focusRequester(foco).focusGroup()
                    .padding(start = 20.dp, end = 20.dp, top = if (centrada) 24.dp else 10.dp, bottom = 20.dp),
            ) {
                if (!centrada && !escribe) Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).size(width = 36.dp, height = 4.dp).clip(Forma.Completa).background(Pal.Alta).clearAndSetSemantics {})
                CompositionLocalProvider(LocalContentColor provides Pal.Text, LocalTextStyle provides MaterialTheme.typography.titleLarge, content = title)
                CompositionLocalProvider(LocalContentColor provides Pal.Text) {
                    Box(Modifier.weight(1f, fill = false).padding(top = 14.dp)) { text() }
                }
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    dismissButton?.invoke()
                    CompositionLocalProvider(LocalPrincipal provides (dismissButton != null), content = confirmButton)
                }
            }
        }
    }
}

/** Una opción de un menú. [peligro]: borra algo (va al final, en rojo suave, y siempre pregunta). */
class Accion(val texto: String, val icono: ImageVector? = null, val elegida: Boolean = false, val peligro: Boolean = false, val detalle: String? = null, val hacer: () -> Unit)

/** El menú de ⋮ y de mantener apretado: el mismo en toda la app. */
@Composable
fun HojaMenu(titulo: String, acciones: List<Accion>, onCerrar: () -> Unit) = Hoja(
    onDismissRequest = onCerrar,
    title = { Text(titulo, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    text = {
        LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { items(acciones) { a -> FilaAccion(a) } }
    },
    confirmButton = { BotonTexto(onClick = onCerrar, modifier = Modifier.fillMaxWidth()) { Text("Cerrar") } },
)

@Composable
private fun FilaAccion(a: Accion) {
    FocoSurface(
        onClick = a.hacer, shape = Forma.Portada, modifier = Modifier.fillMaxWidth().semantics { selected = a.elegida },
        color = if (a.peligro) Pal.PeligroFondo else if (a.elegida) Pal.Elegido else Pal.CardStrong, contentColor = if (a.peligro) Pal.Peligro else Pal.Text,
    ) {
        Row(Modifier.heightIn(min = if (anchoTele()) 44.dp else 54.dp).padding(horizontal = 16.dp, vertical = if (anchoTele()) 6.dp else 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (a.icono != null) Icon(a.icono, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(a.texto, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (a.detalle != null) Text(a.detalle, color = Pal.Muted, fontSize = Letra.Detalle)
            if (a.elegida) Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

/** La pregunta antes de borrar. El foco parte en «No». */
@Composable
fun HojaConfirmar(titulo: String, texto: String, boton: String, onCerrar: () -> Unit, onSi: () -> Unit) = Hoja(
    onDismissRequest = onCerrar,
    title = { Text(titulo) },
    text = { Text(texto, color = Pal.Muted) },
    confirmButton = { BotonTexto(onClick = onSi, peligro = true) { Text(boton) } },
    dismissButton = { BotonTexto(onClick = onCerrar) { Text("No, dejarlo") } },
)
