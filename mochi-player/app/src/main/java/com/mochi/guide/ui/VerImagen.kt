package com.mochi.guide.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Production

/**
 * Ver una portada en grande: la de la franquicia, una temporada, una película o una OVA. Un solo visor, en la raíz de la app.
 * Muestra la imagen guardada (AniList no publica una mayor), así abre al instante y sin internet.
 */
object Visor {
    internal class Imagen(val ruta: String, val nombre: String)
    internal var imagen by mutableStateOf<Imagen?>(null)

    /** La portada de la franquicia, o null si no tiene: entonces no se ofrece. */
    fun de(f: Franchise): (() -> Unit)? = f.coverPath?.let { r -> { imagen = Imagen(r, f.title) } }
    /** La de una temporada, película u OVA. Si usa la de su franquicia, es esa la que se abre. */
    fun de(p: Production, f: Franchise?): (() -> Unit)? = p.coverPath?.let { r -> { imagen = Imagen(r, p.title) } } ?: f?.let { de(it) }
}

/** Hasta dónde se puede correr la imagen acercada: nunca se pierde de vista. */
internal fun topeVisor(lado: Int, escala: Float): Float = (lado * (escala - 1f) / 2f).coerceAtLeast(0f)

@Composable
fun VisorDeImagen() {
    val i = Visor.imagen ?: return
    val cerrar = { if (Visor.imagen === i) Visor.imagen = null }
    val covers = LocalGraph.current.covers
    val context = LocalContext.current
    var bmp by remember(i) { mutableStateOf(covers.cached(i.ruta)) }
    LaunchedEffect(i) {
        if (bmp == null) bmp = covers.load(i.ruta)
        if (bmp == null) { toast(context, "No pude abrir esa imagen"); cerrar() }
    }
    DisposableEffect(Unit) { AiriEventos.hojas++; onDispose { AiriEventos.hojas-- } }
    Dialog(onDismissRequest = cerrar, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val ventana = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { ventana?.setDimAmount(0f) }
        val foco = remember { FocusRequester() }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { foco.requestFocus() } }
        var escala by remember { mutableFloatStateOf(1f) }
        var corrida by remember { mutableStateOf(Offset.Zero) }
        var lugar by remember { mutableStateOf(IntSize.Zero) }
        var okNuevo by remember { mutableStateOf(false) }
        fun poner(e: Float, c: Offset) {
            escala = e.coerceIn(1f, 4f)
            val x = topeVisor(lugar.width, escala); val y = topeVisor(lugar.height, escala)
            corrida = Offset(c.x.coerceIn(-x, x), c.y.coerceIn(-y, y))
        }
        val gesto = rememberTransformableState { zoom, mover, _ -> poner(escala * zoom, corrida + mover) }
        Box(
            Modifier.fillMaxSize().background(Pal.Bg)
                // Celular: tocar cierra, dos toques acercan o alejan. Tele: OK o Atrás cierran.
                .pointerInput(i) { detectTapGestures(onDoubleTap = { if (escala > 1f) poner(1f, Offset.Zero) else poner(2.5f, Offset.Zero) }, onTap = { cerrar() }) }
                .transformable(gesto)
                .semantics { onClick("Cerrar") { cerrar(); true } }
                .onPreviewKeyEvent { k ->
                    // Si se abrió con OK todavía apretado, soltarlo no la cierra.
                    if (!esOk(k.key)) return@onPreviewKeyEvent false
                    if (k.type == KeyEventType.KeyDown) { if (k.nativeKeyEvent.repeatCount == 0) okNuevo = true } else if (okNuevo) cerrar()
                    true
                }
                .focusRequester(foco).focusable(),
        ) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { lugar = it }, contentAlignment = Alignment.Center) {
                    bmp?.let {
                        Image(
                            it, contentDescription = "Portada de ${i.nombre}", contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = escala; scaleY = escala; translationX = corrida.x; translationY = corrida.y },
                        )
                    }
                }
                Text(i.nombre, color = Pal.Text, fontSize = Letra.Texto, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
