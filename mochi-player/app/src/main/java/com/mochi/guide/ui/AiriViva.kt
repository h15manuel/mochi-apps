package com.mochi.guide.ui

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mochi.guide.data.Biblioteca
import com.mochi.guide.data.Status
import com.mochi.player.AiriCasa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.random.Random

/** Algo a lo que Airi reacciona. */
enum class Momento { VACIO, ERROR, BIEN, TERMINADA }

/** Lo que pasa en la app y a Airi le interesa. Las pantallas solo avisan: ella decide si hace algo. */
object AiriEventos {
    /** Cambió su modo o su look en Ajustes. */
    var cambio by mutableIntStateOf(0)
    /** Cuántas siluetas de carga hay a la vista. */
    var cargando by mutableIntStateOf(0)
    /** Hojas abiertas: con una encima no habla. */
    var hojas by mutableIntStateOf(0)
    /** Tele: dónde está el foco. Celular: el último toque. En píxeles de la ventana. */
    internal var foco by mutableStateOf<Rect?>(null)
    internal var punto by mutableStateOf<Offset?>(null)
    internal var ultimo by mutableStateOf<Triple<Int, Momento, Long>?>(null)
    /** Cuándo se deslizó y cuándo se tocó algo por última vez. */
    internal var movio by mutableLongStateOf(0L)
    internal var activo by mutableLongStateOf(0L)
    private val h = Handler(Looper.getMainLooper())
    private var leer: Runnable? = null

    fun pasa(m: Momento, produccion: Long = 0L) { ultimo = Triple((ultimo?.first ?: 0) + 1, m, produccion) }

    /** Marcaste un capítulo, cambiaste un estado… Si con eso terminaste la serie, lo celebra. */
    fun anotado(m: Biblioteca.Marca) {
        val antes = m.antes; val ahora = m.despues
        if (ahora == null) return
        val termino = ahora.status == Status.COMPLETED && antes?.status != Status.COMPLETED
        if (termino || antes == null || ahora.episode > antes.episode) pasa(if (termino) Momento.TERMINADA else Momento.BIEN, m.productionId)
    }

    fun deslizo() { val ya = SystemClock.uptimeMillis(); if (ya - movio > 150) movio = ya }
    fun toco(x: Float, y: Float) { punto = Offset(x, y); despierta() }

    /** Una tecla del control: cuando el foco se queda quieto, se mira dónde quedó. */
    fun tecla(w: Window) {
        despierta()
        leer?.let(h::removeCallbacks)
        leer = Runnable {
            val v = w.currentFocus
            foco = if (v == null) null else runCatching {
                Rect().also { r -> v.getFocusedRect(r); (w.decorView as ViewGroup).offsetDescendantRectToMyCoords(v, r) }.takeIf { it.width() > 0 && it.height() > 0 }
            }.getOrNull()
        }.also { h.postDelayed(it, 230) }
    }
    private fun despierta() { val ya = SystemClock.uptimeMillis(); if (ya - activo > 700) activo = ya }
}

/** La frase que mostró por última vez al llegar a Inicio: no la repite cada vez que vuelves. */
private var ultimaFrase: String? = null

/**
 * Dónde se para para no tapar lo elegido. [casa]: donde le gustaría estar (borde izquierdo). [foco]: lo elegido, si llega a
 * su altura. Si lo pisa, se corre al lado con espacio más cercano; null = no cabe a ningún lado, mejor se esconde.
 */
internal fun esquivar(casa: Float, ancho: Float, foco: ClosedFloatingPointRange<Float>?, total: Float, margen: Float): Float? {
    val x = casa.coerceIn(margen, (total - margen - ancho).coerceAtLeast(margen))
    if (foco == null || x + ancho <= foco.start || x >= foco.endInclusive) return x
    val izquierda = (foco.start - ancho).takeIf { it >= margen }
    val derecha = foco.endInclusive.takeIf { it + ancho <= total - margen }
    return listOfNotNull(izquierda, derecha).minByOrNull { abs(it - x) }
}

/**
 * Airi, viva en toda la app: una sola, chica, con los pies en el suelo de la pantalla.
 *
 * - Celular: parada sobre la barra de abajo. Camina hasta la sección que eliges; si no la necesitas se agacha y solo asoma la
 *   cabeza, y al deslizar se esconde detrás de la barra. Tocarla hace que te cuente algo.
 * - Tele: igual, en el borde de abajo a la derecha. Se levanta a pasear, mira lo que tienes elegido y se aparta si lo tapa. El control nunca pasa por ella.
 *
 * Habla poco (lo cuida [AiriCasa.puedeHablar]) y nunca junto a un aviso, con una hoja abierta, escribiendo o deslizando.
 * Callada, vive igual pero solo habla si la tocas. «Sin Airi» no llega aquí.
 */
@Composable
fun AiriViva(pantalla: String, lugar: Int, cuantas: Int, conBarra: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val g = LocalGraph.current
    val d = LocalDensity.current
    val tele = anchoTele()
    val sinMover = LocalMotion.current.reduce
    val normal = remember(AiriEventos.cambio, pantalla) { AiriCasa.modo(context) == AiriCasa.NORMAL }
    val figura = remember(AiriEventos.cambio) { AiriCasa.viva(context) }
    val scope = rememberCoroutineScope()

    val teclado = WindowInsets.ime.getBottom(d) > 0
    val oculta = pantalla == Destinos.AJUSTES || pantalla == Destinos.RECAP || teclado || (!tele && g.sync.progress != null)

    BoxWithConstraints(modifier) {
        val total = constraints.maxWidth.toFloat(); val altoPantalla = constraints.maxHeight.toFloat()
        val anchoDp = if (tele) 56.dp else 44.dp; val altoDp = if (tele) 90.dp else 70.dp
        val ancho = with(d) { anchoDp.toPx() }; val alto = with(d) { altoDp.toPx() }
        val abajoSistema = WindowInsets.navigationBars.getBottom(d)
        val suelo = with(d) { if (tele) 4.dp.toPx() else abajoSistema + (if (conBarra) 72.dp else 2.dp).toPx() }
        val margen = with(d) { (if (tele) 28.dp else 14.dp).toPx() }

        // ── dónde le toca estar
        val casa = with(d) {
            when {
                // Tele: en la mitad derecha, como en Mochi Home. A la izquierda están los títulos.
                tele -> total * (0.56f + 0.36f * lugar / (cuantas - 1).coerceAtLeast(1)) - ancho / 2
                conBarra -> 30.dp.toPx() + (total - 60.dp.toPx()) / cuantas * (lugar + 0.5f) - ancho / 2
                else -> total - margen - ancho
            }
        }
        var paseo by remember { mutableStateOf(0f) }   // se aleja un poco de su lugar cuando nadie la ocupa
        val foco = AiriEventos.foco.takeIf { tele }
        val aire = with(d) { 14.dp.toPx() }
        val aSuAltura = foco?.takeIf { it.bottom > altoPantalla - suelo - alto }?.let { (it.left - aire)..(it.right + aire) }
        val meta = esquivar(casa + paseo, ancho, aSuAltura, total, margen)

        // ── cuánto se ve: 1 de pie, la mitad asomada, 0 escondida
        var deslizando by remember { mutableStateOf(false) }
        var atenta by remember { mutableStateOf(true) }   // de pie; si no, agachada
        LaunchedEffect(AiriEventos.movio) { if (AiriEventos.movio > 0) { deslizando = true; atenta = false; delay(1100); deslizando = false } }
        var llamada by remember { mutableIntStateOf(0) }
        LaunchedEffect(pantalla, llamada) { atenta = true; delay(5000); atenta = false }
        var evento by remember { mutableStateOf(false) }
        var globo by remember { mutableStateOf<String?>(null) }
        var respondiendo by remember { mutableStateOf(false) }
        val vista = when {
            oculta || meta == null -> 0f
            deslizando && !tele -> 0f
            globo != null -> 1f
            conBarra || tele -> if (atenta || evento || paseo != 0f) 1f else 0.46f
            else -> if (evento) 1f else 0f
        }
        val altura = remember { Animatable(0f) }
        LaunchedEffect(vista) { if (sinMover) altura.snapTo(vista) else altura.animateTo(vista, tween(if (vista < altura.value) 180 else 320, easing = FastOutSlowInEasing)) }

        // ── caminar
        val x = remember { Animatable(casa) }
        LaunchedEffect(meta, figura) {
            val a = meta ?: return@LaunchedEffect
            val lejos = abs(a - x.value)
            if (lejos < 2f) return@LaunchedEffect
            // Escondida o sin animaciones no camina: aparece donde toca.
            if (sinMover || altura.value < 0.1f) { x.snapTo(a); return@LaunchedEffect }
            val de = x.value
            try { x.animateTo(a, tween((with(d) { lejos.toDp() }.value * 5.2f).toInt().coerceIn(260, 1500), easing = FastOutSlowInEasing)) { AiriCasa.camina(figura, a > de, abs(value - de)) } }
            finally { AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) }
        }
        /** Una vueltecita feliz. */
        suspend fun girar(veces: Int) { repeat(16 * veces) { AiriCasa.vuelta(figura, it); delay(42) } }
        suspend fun quietos() { if (x.isRunning) snapshotFlow { x.isRunning }.first { !it } }

        // ── hablar
        val puede by rememberUpdatedState(!oculta && meta != null && !deslizando && AiriEventos.hojas == 0 && Avisador.texto == null && (!tele || aSuAltura == null))
        var turno by remember { mutableStateOf<Job?>(null) }
        /** [pedida]: la tocaron; responde aunque haya hablado recién. */
        fun decir(texto: String?, pedida: Boolean = false): Boolean {
            if (texto == null || !puede) return false
            if (!pedida) AiriCasa.hablo()
            turno?.cancel()
            turno = scope.launch { respondiendo = pedida; globo = texto; delay((2200L + 60L * texto.length).coerceIn(4200L, 8500L)); globo = null }
            return true
        }
        fun callar() { turno?.cancel(); globo = null }
        LaunchedEffect(pantalla, deslizando, oculta, AiriEventos.hojas > 0) { if (globo != null) callar() }

        val alCelebrar by rememberUpdatedState(pantalla == "HOME")
        LaunchedEffect(pantalla, g.store.loaded) {
            if (!g.store.loaded) return@LaunchedEffect
            delay(1900); quietos()
            when {
                pantalla == "HOME" -> if (normal && (AiriCasa.porCelebrar() || AiriCasa.puedeHablar(context))) {
                    val hoy = deHoy(g.store, System.currentTimeMillis())
                    val dicho = withContext(Dispatchers.IO) { AiriCasa.enInicio(context, tele, hoy, false) }
                    if (dicho.texto != null && dicho.texto != ultimaFrase && decir(dicho.texto)) { ultimaFrase = dicho.texto; AiriCasa.gesto(figura, dicho.gesto, 2) }
                }
                pantalla.startsWith(Destinos.CINE) -> if (AiriCasa.puedeHablar(context)) {
                    val consejo = withContext(Dispatchers.IO) { AiriCasa.enCine(context) }
                    if (consejo != null) { evento = true; delay(350); if (decir(consejo)) AiriCasa.gesto(figura, AiriCasa.SALUDA, 2); evento = false }
                }
                else -> AiriCasa.gesto(figura, AiriCasa.REVISA, 1)
            }
        }
        var pensando by remember { mutableStateOf(false) }
        val tocarla: () -> Unit = {
            llamada++
            if (!pensando) {
                pensando = true
                scope.launch {
                    try {
                        val cosquillas = AiriCasa.cosquillas()
                        if (cosquillas != null) { AiriCasa.gesto(figura, AiriCasa.REVISA, 1); decir(cosquillas, pedida = true); return@launch }
                        val hoy = deHoy(g.store, System.currentTimeMillis())
                        val dicho = withContext(Dispatchers.IO) { AiriCasa.enInicio(context, tele, hoy, true) }
                        AiriCasa.gesto(figura, AiriCasa.SALTA, 1)
                        if (decir(dicho.texto, pedida = true)) ultimaFrase = dicho.texto
                    } finally { pensando = false }
                }
            }
        }

        // ── reaccionar
        val visto = remember { AiriEventos.ultimo?.first }
        LaunchedEffect(AiriEventos.ultimo?.first) {
            val (n, que, produccion) = AiriEventos.ultimo ?: return@LaunchedEffect
            if (n == visto || AiriEventos.hojas > 0) return@LaunchedEffect
            evento = true
            try {
                delay(250); quietos()
                when (que) {
                    Momento.BIEN -> AiriCasa.gesto(figura, AiriCasa.SALTA, 1)
                    Momento.TERMINADA -> {
                        if (!sinMover) girar(2)
                        AiriCasa.gesto(figura, AiriCasa.SALTA, 3)
                        AiriCasa.celebrar(g.store.production(produccion)?.let { g.store.franchise(it.franchiseId)?.title ?: it.title })
                        // Marcada en Inicio, lo celebra ahí mismo cuando se va el aviso; si no, al volver a Inicio.
                        if (alCelebrar && normal) {
                            snapshotFlow { Avisador.texto }.first { it == null }; delay(400)
                            val dicho = withContext(Dispatchers.IO) { AiriCasa.enInicio(context, tele, emptyList(), false) }
                            decir(dicho.texto)
                        }
                    }
                    Momento.ERROR -> { AiriCasa.gesto(figura, AiriCasa.PENA, 2); if (puede) decir(AiriCasa.comenta(context, AiriCasa.ERROR)) }
                    Momento.VACIO -> { AiriCasa.gesto(figura, AiriCasa.ESPERA, 2); if (pantalla == "EXPLORE" && puede) decir(AiriCasa.comenta(context, AiriCasa.VACIO)) }
                }
                delay(3200)
            } finally { evento = false }
        }
        LaunchedEffect(AiriEventos.cargando > 0) {
            if (AiriEventos.cargando > 0) { delay(900); quietos(); AiriCasa.gesto(figura, AiriCasa.TRABAJA, 0); try { snapshotFlow { AiriEventos.cargando }.first { it <= 0 } } finally { AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) } }
        }
        // El internet se fue o volvió.
        DisposableEffect(figura) {
            val red = context.getSystemService(android.net.ConnectivityManager::class.java)
            var sin = false
            val oye = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onLost(n: android.net.Network) { sin = true; scope.launch { AiriCasa.gesto(figura, AiriCasa.PENA, 2); if (puede) decir(AiriCasa.comenta(context, AiriCasa.SIN_RED)) } }
                override fun onAvailable(n: android.net.Network) { if (sin) { sin = false; scope.launch { AiriCasa.gesto(figura, AiriCasa.SALTA, 1); if (puede) decir(AiriCasa.comenta(context, AiriCasa.RED_VOLVIO)) } } }
            }
            runCatching { red?.registerDefaultNetworkCallback(oye) }
            onDispose { runCatching { red?.unregisterNetworkCallback(oye) } }
        }

        // ── mirar lo que tocas o eliges, y vivir un poco por su cuenta
        fun mira(px: Float, py: Float) = AiriCasa.mirar(figura, px - (x.value + ancho / 2), py - (altoPantalla - suelo - alto * 0.8f))
        LaunchedEffect(foco, AiriEventos.punto.takeIf { !tele }) {
            val donde = if (tele) foco?.let { Offset(it.exactCenterX(), it.exactCenterY()) } else AiriEventos.punto
            if (donde == null || sinMover || AiriEventos.cargando > 0) return@LaunchedEffect
            delay(60); quietos()
            mira(donde.x, donde.y); delay(2400); AiriCasa.gesto(figura, AiriCasa.REPOSO, 2)
        }
        var dormida by remember { mutableStateOf(false) }
        LaunchedEffect(AiriEventos.activo, normal, sinMover, figura) {
            paseo = 0f
            if (dormida) { dormida = false; AiriCasa.gesto(figura, AiriCasa.SALTA, 1); if (puede) decir(AiriCasa.dormida(context)) }
            if (sinMover) { AiriCasa.quieta(figura, false); return@LaunchedEffect }
            val desde = SystemClock.uptimeMillis()
            while (true) {
                delay(Random.nextLong(8_000, 17_000))
                if (SystemClock.uptimeMillis() - desde > SUENO) { quietos(); AiriCasa.quieta(figura, true); dormida = true; return@LaunchedEffect }
                if (altura.value < 0.3f || globo != null || AiriEventos.cargando > 0 || AiriEventos.hojas > 0 || x.isRunning) continue
                val dado = Random.nextInt(10)
                when {
                    // Agachada (celular) o callada: apenas mira alrededor y pestañea.
                    (altura.value < 0.9f && !(tele && dado < 2)) || !normal || dado in 2..3 -> { AiriCasa.mirar(figura, Random.nextFloat() - 0.5f, -Random.nextFloat() * 0.6f); delay(1500); AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) }
                    tele && (dado < 2 || dado in 4..5) -> { paseo = with(d) { Random.nextInt(-150, 150).dp.toPx() }; delay(6000); paseo = 0f }
                    dado < 8 -> AiriCasa.gesto(figura, AiriCasa.REVISA, 1)
                    dado < 9 -> if (Random.nextBoolean()) AiriCasa.gesto(figura, AiriCasa.SALUDA, 1) else { girar(1); AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) }
                    else -> AiriCasa.gesto(figura, AiriCasa.SALTA, 1)
                }
            }
        }

        // ── dibujarla
        Box(
            Modifier.offset { IntOffset(x.value.toInt(), (altoPantalla - suelo - alto).toInt()) }.size(anchoDp, altoDp).clipToBounds(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AndroidView({ android.widget.FrameLayout(it) }, Modifier.fillMaxSize().graphicsLayer { translationY = (1f - altura.value) * size.height }, update = { caja ->
                if (figura.parent !== caja) { (figura.parent as? ViewGroup)?.removeView(figura); caja.removeAllViews(); caja.addView(figura) }
                caja.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            })
            // Solo se toca la parte que se ve. En la tele no recibe nada: el control pasa de largo.
            if (!tele && vista > 0f) Box(
                Modifier.fillMaxWidth().fillMaxHeight(vista).pointerInput(Unit) { detectTapGestures { tocarla() } }
                    .semantics { contentDescription = "Airi"; onClick("Que te cuente algo") { tocarla(); true } },
            )
        }
        // ── su globo, al lado con más espacio
        val alaDerecha = (meta ?: casa) + ancho / 2 < total / 2
        var ultimoGlobo by remember { mutableStateOf("") }
        globo?.let { ultimoGlobo = it }
        AnimatedVisibility(
            globo != null, Modifier.align(if (alaDerecha) Alignment.BottomStart else Alignment.BottomEnd).padding(
                start = if (alaDerecha) with(d) { ((meta ?: casa) + ancho).toDp() } + 4.dp else 14.dp,
                end = if (alaDerecha) 14.dp else with(d) { (total - (meta ?: casa)).coerceAtLeast(0f).toDp() } + 4.dp,
                bottom = with(d) { suelo.toDp() } + 12.dp,
            ),
            enter = fadeIn(tween(LocalMotion.current.ms(180))) + slideInVertically(tween(LocalMotion.current.ms(180))) { it / 6 }, exit = fadeOut(tween(LocalMotion.current.ms(160))),
        ) {
            Globo(
                if (tele) ultimoGlobo else ultimoGlobo.replace('\n', ' '),
                Modifier.widthIn(max = if (tele) 420.dp else 320.dp).then(if (tele) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { callar() } })
                    .semantics { if (respondiendo) liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** A los cuatro minutos sin que nadie toque nada, se duerme de pie y no se vuelve a dibujar. */
private const val SUENO = 4 * 60_000L
