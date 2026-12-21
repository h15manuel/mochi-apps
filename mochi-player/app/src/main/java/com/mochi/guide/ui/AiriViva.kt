package com.mochi.guide.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mochi.guide.data.Biblioteca
import com.mochi.guide.data.Status
import com.mochi.player.AiriCasa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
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
    /** Tele: sube cada vez que una tecla pudo cambiar la pantalla, y cuando la llaman. */
    internal var lectura by mutableIntStateOf(0)
    internal var llamada by mutableIntStateOf(0)
    /** ¿La app se está viendo? Con un video u otra app encima, ella no lee la pantalla ni conversa. */
    internal var alFrente by mutableStateOf(true)
    /** Celular: el último toque, en píxeles de la ventana. */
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

    /** Una tecla del control. Con una flecha apretada llegan muchas: se mira a lo más ocho veces por segundo. */
    fun tecla() {
        despierta()
        if (leer != null) return
        leer = Runnable { leer = null; lectura++ }.also { h.postDelayed(it, 120) }
    }
    /** El botón «Airi» de la tele (o la tecla MENÚ): que cuente algo. */
    fun llamar() { llamada++ }
    private fun despierta() { val ya = SystemClock.uptimeMillis(); if (ya - activo > 700) activo = ya }
}

/** La frase que mostró por última vez al llegar a Inicio: no la repite cada vez que vuelves. */
private var ultimaFrase: String? = null

/**
 * Airi, viva en toda la app: una sola, chica, con los pies en el suelo de la pantalla.
 *
 * - Celular: parada sobre la barra de abajo. Va a saltitos hasta la sección que eliges; si no la necesitas se agacha y asoma la
 *   cabeza, curiosea de vez en cuando y al deslizar solo se le ve el pelo. Tocarla hace que te cuente algo.
 * - Tele: se para en un espacio vacío ([AiriLugar]), de preferencia a la derecha: nunca sobre un texto, una portada o lo elegido.
 *   Camina, salta de una altura a otra o, si queda lejos, se esconde y aparece allá. El control pasa por su botón de la barra, no por ella.
 *
 * Comenta lo que tienes elegido, cuenta curiosidades y hace adivinanzas. Lo cuida [AiriCasa.puedeHablar], y nunca habla junto a un
 * aviso, con una hoja abierta, escribiendo o deslizando.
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
    val vistaRaiz = LocalView.current
    val medidor = rememberTextMeasurer()
    val letraGlobo = LocalTextStyle.current.merge(TextStyle(fontSize = Letra.Detalle))

    val teclado = WindowInsets.ime.getBottom(d) > 0
    val oculta = pantalla == Destinos.AJUSTES || pantalla == Destinos.RECAP || teclado || (!tele && g.sync.progress != null)

    BoxWithConstraints(modifier) {
        val total = constraints.maxWidth.toFloat(); val altoPantalla = constraints.maxHeight.toFloat()
        val anchoDp = if (tele) Sitio.ANCHO.dp else 44.dp; val altoDp = if (tele) Sitio.ALTO.dp else 70.dp
        val ancho = with(d) { anchoDp.toPx() }; val alto = with(d) { altoDp.toPx() }
        val abajoSistema = WindowInsets.navigationBars.getBottom(d)
        val suelo = with(d) { abajoSistema + (if (conBarra) 72.dp else 2.dp).toPx() }
        val margen = with(d) { 14.dp.toPx() }
        val anchoT = total / d.density; val altoT = altoPantalla / d.density   // la pantalla, en dp

        // ── dónde le toca estar
        val casa = with(d) { if (conBarra) 30.dp.toPx() + (total - 60.dp.toPx()) / cuantas * (lugar + 0.5f) - ancho / 2 else total - margen - ancho }
        // Tele: el espacio vacío que eligió, lo que había en la pantalla cuando miró y si ya llegó.
        var sitio by remember { mutableStateOf<Sitio?>(null) }
        var escena by remember { mutableStateOf<Escena?>(null) }
        var llego by remember { mutableStateOf(false) }

        // ── cuánto se ve: 1 de pie, la mitad asomada, 0 escondida
        var deslizando by remember { mutableStateOf(false) }
        var atenta by remember { mutableStateOf(true) }   // de pie; si no, agachada
        LaunchedEffect(AiriEventos.movio) { if (AiriEventos.movio > 0) { deslizando = true; atenta = false; delay(1100); deslizando = false } }
        var llamada by remember { mutableIntStateOf(0) }
        LaunchedEffect(pantalla, llamada) { atenta = true; delay(2600); atenta = false }
        var curiosa by remember { mutableStateOf(false) }   // agachada, estira el cuello un momento
        var evento by remember { mutableStateOf(false) }
        var globo by remember { mutableStateOf<String?>(null) }
        var respondiendo by remember { mutableStateOf(false) }
        // Celular: en las secciones del centro no cabe un globo ancho a su lado. Se agacha y habla con el globo sobre la cabeza.
        val encima = !tele && conBarra && maxOf(casa, total - casa - ancho) < with(d) { 262.dp.toPx() }
        val vista = when {
            oculta -> 0f
            tele -> if (!llego) 0f else if (sitio?.asomada == true) Sitio.ASOMADA / Sitio.ALTO else 1f
            deslizando -> if (conBarra) 0.17f else 0f
            globo != null && encima -> 0.46f
            globo != null || evento -> 1f
            conBarra -> if (atenta) 1f else if (curiosa) 0.6f else 0.46f
            else -> 0f
        }
        val altura = remember { Animatable(0f) }
        LaunchedEffect(vista) { if (sinMover) altura.snapTo(vista) else altura.animateTo(vista, tween(if (vista < altura.value) 180 else 320, easing = FastOutSlowInEasing)) }

        // ── moverse
        val x = remember { Animatable(casa) }
        val y = remember { Animatable(0f) }   // solo en la tele: borde de arriba de su caja
        val brinco = remember { Animatable(0f) }
        fun lento(px: Float) = (px / d.density * 5.2f).toInt().coerceIn(260, 1500)
        LaunchedEffect(casa, tele, figura) {
            if (tele) return@LaunchedEffect
            val lejos = abs(casa - x.value)
            if (lejos < 2f) return@LaunchedEffect
            // Escondida o sin animaciones no camina: aparece donde toca.
            if (sinMover || altura.value < 0.1f) { x.snapTo(casa); return@LaunchedEffect }
            val de = x.value; val saltos = (lejos / with(d) { 46.dp.toPx() }).toInt().coerceIn(1, 4); val alza = with(d) { 9.dp.toPx() }
            try {
                x.animateTo(casa, tween((lento(lejos) * 0.6f).toInt().coerceIn(220, 520), easing = LinearEasing)) {
                    val va = abs(value - de)
                    AiriCasa.camina(figura, casa > de, va)
                    scope.launch { brinco.snapTo(-alza * abs(sin(Math.PI * saltos * va / lejos)).toFloat()) }
                }
            } finally { AiriCasa.gesto(figura, AiriCasa.REPOSO, 2); withContext(NonCancellable) { brinco.snapTo(0f) } }
        }
        /** Tele: dónde va su caja para que lo que se ve termine en el piso. */
        fun arriba(s: Sitio) = (s.y + s.alto - Sitio.ALTO) * d.density
        fun aqui(): Zona { val alto2 = sitio?.alto ?: Sitio.ALTO; val abajo = y.value / d.density + Sitio.ALTO; return Zona(x.value / d.density, abajo - alto2, x.value / d.density + Sitio.ANCHO, abajo) }
        suspend fun ir(a: Sitio, e: Escena) {
            val de = sitio; sitio = a
            val ax = a.x * d.density; val ay = arriba(a)
            val lejos = hypot(ax - x.value, ay - y.value)
            if (lejos < 2f) { llego = true; return }
            val aLaVista = llego && altura.value > 0.3f && !sinMover
            val x0 = x.value; val y0 = y.value
            when {
                aLaVista && de != null && abs(ay - y0) < 2f && AiriLugar.caminando(de, a, e) ->
                    try { x.animateTo(ax, tween(lento(lejos), easing = FastOutSlowInEasing)) { AiriCasa.camina(figura, ax > x0, abs(value - x0)) } } finally { AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) }
                // Un salto en arco si queda cerca; si no, se esconde y aparece allá: nunca cruza volando por encima de lo que lees.
                aLaVista && lejos < 240 * d.density && de?.asomada == a.asomada && !cruza(aqui(), a.zona, e) -> {
                    AiriCasa.gesto(figura, AiriCasa.SALTA, 1)
                    val t = Animatable(0f)
                    t.animateTo(1f, tween(460, easing = FastOutSlowInEasing)) { val v = value; scope.launch { x.snapTo(x0 + (ax - x0) * v); y.snapTo(y0 + (ay - y0) * v - 44 * d.density * 4 * v * (1 - v)) } }
                    x.snapTo(ax); y.snapTo(ay)
                }
                else -> { llego = false; withTimeoutOrNull(500) { snapshotFlow { altura.value }.first { it < 0.03f } }; x.snapTo(ax); y.snapTo(ay) }
            }
            llego = true
        }
        /** Una vueltecita feliz. */
        suspend fun girar(veces: Int) { repeat(16 * veces) { AiriCasa.vuelta(figura, it); delay(42) } }
        suspend fun quietos() { if (x.isRunning) snapshotFlow { x.isRunning }.first { !it } }

        // ── hablar
        val libre = !oculta && (tele || !deslizando) && AiriEventos.hojas == 0 && Avisador.texto == null
        val puede by rememberUpdatedState(libre && (!tele || llego && sitio?.globo != null))
        val puedeResponder by rememberUpdatedState(libre)
        var turno by remember { mutableStateOf<Job?>(null) }
        var dondeGlobo by remember { mutableStateOf<Zona?>(null) }   // tele: dónde quedó el globo, en dp
        /** Lo que mide el globo con ese texto, en dp. */
        fun mide(t: String): Pair<Float, Float> {
            val m = medidor.measure(t, letraGlobo, constraints = Constraints(maxWidth = with(d) { 388.dp.roundToPx() }))
            return m.size.width / d.density + 34f to m.size.height / d.density + 26f
        }
        /** [pedida]: la tocaron; responde aunque haya hablado recién. */
        fun decir(texto: String?, pedida: Boolean = false, dura: Long = 0L): Boolean {
            if (texto == null || !(if (pedida) puedeResponder else puede)) return false
            if (tele) {
                val (w, h) = mide(texto)
                val cabe = escena?.limpia(anchoT, altoT)?.let { e -> if (llego) AiriLugar.donde(w to h, aqui(), e, anchoT, altoT) else null }
                // Si la llamaste te responde igual, aunque no quede un hueco: abajo a la derecha y por un momento.
                val (gx, gy) = cabe ?: if (pedida) (anchoT - 28f - w) to (altoT - 12f - h) else return false
                dondeGlobo = Zona(gx, gy, gx + w, gy + h)
            }
            if (!pedida) AiriCasa.hablo()
            turno?.cancel()
            turno = scope.launch { respondiendo = pedida; globo = texto; delay(if (dura > 0) dura else (2200L + 60L * texto.length).coerceIn(4200L, 8500L)); globo = null }
            return true
        }
        var secreto by remember { mutableStateOf<String?>(null) }   // la respuesta de la adivinanza que está en el aire
        var laPidio by remember { mutableStateOf(false) }           // y si la pediste tú
        fun callar() { turno?.cancel(); globo = null; if (secreto != null) { secreto = null; AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) } }
        fun responde(pedida: Boolean) {
            val r = secreto ?: return; secreto = null; AiriCasa.gesto(figura, AiriCasa.SALTA, 2)
            // La que salió sola no se pone encima de nada: si ya no hay un hueco, no insiste.
            if (pedida || puede) decir(r, pedida || !tele)
        }
        /** Hace una adivinanza y, si nadie pregunta antes, da la respuesta. */
        suspend fun adivina(pedida: Boolean) {
            val (pregunta, respuesta) = withContext(Dispatchers.IO) { AiriCasa.adivinanza(context) }
            if (!decir(pregunta, pedida, ADIVINA + 400)) return
            secreto = respuesta; laPidio = pedida; AiriCasa.gesto(figura, AiriCasa.ESPERA, 0)
            delay(ADIVINA)
            if (secreto == respuesta) { withTimeoutOrNull(4000) { snapshotFlow { Avisador.texto }.first { it == null } }; responde(laPidio) }
        }
        LaunchedEffect(pantalla, deslizando, oculta, AiriEventos.hojas > 0) { if (globo != null) callar() }

        // ── tele: buscar un espacio vacío
        LaunchedEffect(AiriEventos.lectura, pantalla, oculta, conBarra, AiriEventos.hojas > 0, AiriEventos.cargando > 0, AiriEventos.alFrente) {
            if (!tele || AiriEventos.hojas > 0 || !AiriEventos.alFrente) return@LaunchedEffect
            if (oculta) { llego = false; return@LaunchedEffect }
            delay(50)
            // Al tiro: si lo que se movió la pisa, se esconde. Recién cuando todo se queda quieto busca otro lugar.
            leerEscena(vistaRaiz, d.density)?.limpia(anchoT, altoT)?.let { e ->
                if (e.choca(aqui())) llego = false
                if (globo != null && dondeGlobo?.let { e.choca(it) } == true && !respondiendo) callar()
            }
            delay(300)
            while (true) {
                // La lista puede seguir deslizándose: espera a leer dos veces lo mismo, o pisaría una portada que todavía sube.
                var e = leerEscena(vistaRaiz, d.density)
                for (i in 1..8) { delay(120); val otra = leerEscena(vistaRaiz, d.density); val igual = otra == e; e = otra; if (igual) break }
                escena = e
                val estorba = e == null || e.limpia(anchoT, altoT).choca(aqui())
                if (globo == null || estorba) {
                    val ahora = sitio?.takeIf { llego }
                    val vio = e
                    val a = if (vio == null) null else withContext(Dispatchers.Default) { AiriLugar.elegir(vio, anchoT, altoT, if (conBarra) 72f else 8f, ahora, GLOBO) }
                    if (a == null || e == null) llego = false else ir(a, e)
                }
                delay(4000)   // el carrusel avanza solo y las listas terminan de cargar
            }
        }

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
                pantalla.startsWith(Destinos.FICHA) -> if (AiriCasa.puedeHablar(context)) {
                    val id = pantalla.removePrefix(Destinos.FICHA).toLongOrNull()
                    val t = id?.let { f -> g.store.franchise(f)?.let { temaDe(it, g.store.productionsOf(f)) } }
                    val dice = t?.let { withContext(Dispatchers.IO) { AiriCasa.sobre(context, it.tipo, it.clave, it.titulo, it.datos) } }
                    if (dice != null) try { evento = true; delay(350); if (decir(dice)) AiriCasa.gesto(figura, AiriCasa.SALUDA, 1); delay(300) } finally { evento = false }
                }
                pantalla == "EXPLORE" || pantalla == "CALENDAR" || pantalla == "LIBRARY" || pantalla == Destinos.EN_VIVO -> {
                    AiriCasa.gesto(figura, AiriCasa.REVISA, 1)
                    if (puede && AiriCasa.puedeHablar(context)) decir(withContext(Dispatchers.IO) { AiriCasa.llega(context, listOf("EXPLORE", "CALENDAR", "LIBRARY", Destinos.EN_VIVO).indexOf(pantalla)) })
                }
                pantalla.startsWith(Destinos.CINE) -> if (AiriCasa.puedeHablar(context)) {
                    val consejo = withContext(Dispatchers.IO) { AiriCasa.enCine(context) }
                    if (consejo != null) try { evento = true; delay(350); if (decir(consejo)) AiriCasa.gesto(figura, AiriCasa.SALUDA, 2) } finally { evento = false }
                }
                else -> AiriCasa.gesto(figura, AiriCasa.REVISA, 1)
            }
        }
        // Tele: te quedaste en algo; si sabe algo de eso, lo cuenta.
        val elegido = escena?.textos
        LaunchedEffect(elegido) {
            if (!tele || !normal || elegido.isNullOrEmpty()) return@LaunchedEffect
            delay(2600)
            // Si está hablando o recién habló, espera su turno mientras sigas en lo mismo.
            withTimeoutOrNull(40_000) { while (!puede || globo != null || !AiriCasa.puedeHablar(context, true)) delay(1000); true } ?: return@LaunchedEffect
            // Las tarjetas dicen «InuYasha · 15»: el nombre es lo de antes.
            val nombres = elegido.flatMap { listOf(it, it.substringBefore(" · ")) }.distinct()
            val t = temaDe(nombres, g.store.franchises, g.store.productions)
            val dice = withContext(Dispatchers.IO) { if (t != null) AiriCasa.sobre(context, t.tipo, t.clave, t.titulo, t.datos) else AiriCasa.sobreTitulo(context, nombres) }
            if (dice != null && globo == null && decir(dice)) AiriCasa.gesto(figura, AiriCasa.SALUDA, 1)
        }
        var pensando by remember { mutableStateOf(false) }
        var ronda by remember { mutableIntStateOf(0) }
        val tocarla: () -> Unit = tocar@{
            if (oculta) return@tocar
            llamada++
            if (secreto != null) responde(true)   // «¿y la respuesta?»
            else if (!pensando) {
                pensando = true
                scope.launch {
                    try {
                        val cosquillas = AiriCasa.cosquillas()
                        if (cosquillas != null) { AiriCasa.gesto(figura, AiriCasa.REVISA, 1); decir(cosquillas, pedida = true); return@launch }
                        AiriCasa.gesto(figura, AiriCasa.SALTA, 1)
                        // Por turnos: lo tuyo, una curiosidad, una adivinanza y otra curiosidad.
                        when (ronda++ % 4) {
                            0 -> {
                                val hoy = deHoy(g.store, System.currentTimeMillis())
                                val dicho = withContext(Dispatchers.IO) { AiriCasa.enInicio(context, tele, hoy, true) }
                                if (decir(dicho.texto, pedida = true)) ultimaFrase = dicho.texto
                            }
                            2 -> scope.launch { adivina(true) }
                            else -> decir(withContext(Dispatchers.IO) { AiriCasa.curiosidad(context) }, pedida = true)
                        }
                    } finally { pensando = false }
                }
            }
        }

        val llamadas = remember { AiriEventos.llamada }
        LaunchedEffect(AiriEventos.llamada) { if (AiriEventos.llamada != llamadas) tocarla() }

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
        fun mira(px: Float, py: Float) = AiriCasa.mirar(figura, px - (x.value + ancho / 2), py - if (tele) y.value + alto * 0.2f else altoPantalla - suelo - alto * 0.8f)
        val foco = escena?.foco
        LaunchedEffect(foco, AiriEventos.punto.takeIf { !tele }) {
            val donde = if (tele) foco?.let { Offset((it.x1 + it.x2) / 2 * d.density, (it.y1 + it.y2) / 2 * d.density) } else AiriEventos.punto
            if (donde == null || sinMover || AiriEventos.cargando > 0) return@LaunchedEffect
            delay(60); quietos()
            mira(donde.x, donde.y); delay(2400); AiriCasa.gesto(figura, AiriCasa.REPOSO, 2)
        }
        var dormida by remember { mutableStateOf(false) }
        LaunchedEffect(AiriEventos.activo, normal, sinMover, figura, AiriEventos.alFrente) {
            if (!AiriEventos.alFrente) return@LaunchedEffect
            curiosa = false
            if (dormida) { dormida = false; AiriCasa.gesto(figura, AiriCasa.SALTA, 1); if (puede) decir(AiriCasa.dormida(context)) }
            if (sinMover) { AiriCasa.quieta(figura, false); return@LaunchedEffect }
            val desde = SystemClock.uptimeMillis()
            while (true) {
                delay(Random.nextLong(8_000, 17_000))
                if (SystemClock.uptimeMillis() - desde > SUENO) { quietos(); AiriCasa.quieta(figura, true); dormida = true; return@LaunchedEffect }
                if (altura.value < 0.3f || globo != null || AiriEventos.cargando > 0 || AiriEventos.hojas > 0 || x.isRunning) continue
                val callados = SystemClock.uptimeMillis() - desde
                // Un rato sin que nadie toque nada: conversa.
                if (normal && callados > 11_000 && (tele || conBarra) && puede && AiriCasa.puedeHablar(context) && Random.nextInt(10) < 6) {
                    val que = Random.nextInt(10)
                    if (que < 3) { scope.launch { adivina(false) }; continue }
                    val dice = withContext(Dispatchers.IO) { if (tele && que == 3 && callados > 25_000) AiriCasa.rato(context) else AiriCasa.curiosidad(context) }
                    if (decir(dice)) AiriCasa.gesto(figura, if (Random.nextBoolean()) AiriCasa.SALUDA else AiriCasa.REVISA, 1)
                    continue
                }
                val dado = Random.nextInt(10)
                when {
                    // Celular: agachada estira el cuello, mira a un lado y vuelve.
                    !tele && altura.value < 0.9f -> { curiosa = true; AiriCasa.mirar(figura, Random.nextFloat() - 0.5f, -Random.nextFloat() * 0.6f); delay(1100); curiosa = false; delay(300); AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) }
                    !normal || dado in 2..3 -> { AiriCasa.mirar(figura, Random.nextFloat() - 0.5f, -Random.nextFloat() * 0.6f); delay(1500); AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) }
                    // Tele: unos pasos por el mismo piso, solo si el camino está vacío.
                    tele && (dado < 2 || dado in 4..5) -> {
                        val de = sitio; val e = escena?.limpia(anchoT, altoT)
                        if (de != null && e != null && llego) {
                            val a = de.copy(x = (de.x + Random.nextInt(-80, 81)).coerceIn(28f, anchoT - 28f - Sitio.ANCHO))
                            val g2 = AiriLugar.donde(GLOBO, a.zona, e, anchoT, altoT)
                            if (g2 != null && AiriLugar.caminando(de, a, e)) ir(a.copy(globo = g2), e)
                        }
                    }
                    dado < 8 -> AiriCasa.gesto(figura, AiriCasa.REVISA, 1)
                    dado < 9 -> if (Random.nextBoolean()) AiriCasa.gesto(figura, AiriCasa.SALUDA, 1) else { girar(1); AiriCasa.gesto(figura, AiriCasa.REPOSO, 2) }
                    else -> AiriCasa.gesto(figura, AiriCasa.SALTA, 1)
                }
            }
        }

        // ── dibujarla
        Box(
            Modifier.offset { IntOffset(x.value.toInt(), (if (tele) y.value else altoPantalla - suelo - alto + brinco.value).toInt()) }.size(anchoDp, altoDp).esAiri().clipToBounds(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AndroidView({ android.widget.FrameLayout(it) }, Modifier.fillMaxSize().graphicsLayer { translationY = (1f - altura.value) * size.height }, update = { caja ->
                if (figura.parent !== caja) { (figura.parent as? ViewGroup)?.removeView(figura); caja.removeAllViews(); caja.addView(figura) }
                caja.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            })
            // Solo se toca la parte que se ve. En la tele no recibe nada: se la llama con su botón de la barra o con MENÚ.
            if (!tele && vista > 0f) Box(
                Modifier.fillMaxWidth().fillMaxHeight(vista).pointerInput(Unit) { detectTapGestures { tocarla() } }
                    .semantics { contentDescription = "Airi"; onClick("Que te cuente algo") { tocarla(); true } },
            )
        }
        // ── su globo: en la tele, donde cabe; en el celular, al lado con más espacio
        val alaDerecha = casa + ancho / 2 < total / 2
        var ultimoGlobo by remember { mutableStateOf("") }
        globo?.let { ultimoGlobo = it }
        AnimatedVisibility(
            globo != null,
            (if (tele) Modifier.align(Alignment.TopStart).offset { dondeGlobo.let { z -> if (z == null) IntOffset.Zero else IntOffset((z.x1 * d.density).toInt(), (z.y1 * d.density).toInt()) } }
            else Modifier.align(if (alaDerecha) Alignment.BottomStart else Alignment.BottomEnd).padding(
                start = if (encima) 14.dp else if (alaDerecha) with(d) { (casa + ancho).toDp() } + 4.dp else 14.dp,
                end = if (encima || alaDerecha) 14.dp else with(d) { (total - casa).coerceAtLeast(0f).toDp() } + 4.dp,
                bottom = with(d) { suelo.toDp() } + if (encima) 38.dp else 12.dp,
            )).esAiri(),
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
/** Cuánto deja pensar una adivinanza antes de dar la respuesta. */
private const val ADIVINA = 9_000L
/** Lo que mide un globo de dos líneas, en dp: busca lugar para ella contando con él. */
private val GLOBO = 372f to 64f

/** Un salto de [de] a [a], ¿pasaría por encima de algo? Se mira a mitad de camino, en lo alto del arco. */
private fun cruza(de: Zona, a: Zona, e: Escena): Boolean {
    val mx = (de.x1 + a.x1) / 2; val my = (de.y1 + a.y1) / 2 - 44f
    return e.choca(Zona(mx, my, mx + de.ancho, my + de.alto))
}
