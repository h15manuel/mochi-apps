@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mochi.guide

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.remember
import com.mochi.guide.ui.focusRing
import com.mochi.guide.domain.intentar
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.AppGraph
import com.mochi.guide.ui.AnimeBackground
import com.mochi.guide.ui.AppIcons
import com.mochi.guide.ui.AppTheme
import com.mochi.guide.ui.CalendarScreen
import com.mochi.guide.ui.RecapScreen
import com.mochi.guide.ui.SyncProgressDialog
import com.mochi.guide.ui.Destinos
import com.mochi.guide.ui.DetailScreen
import com.mochi.guide.ui.CanalesScreen
import com.mochi.guide.ui.CapitulosNuevosScreen
import com.mochi.guide.ui.DescargasScreen
import com.mochi.guide.ui.EnVivoScreen
import com.mochi.guide.ui.FichaAv1
import com.mochi.guide.ui.FichaTitulo
import com.mochi.guide.ui.FichaCine
import com.mochi.guide.ui.Focos
import com.mochi.guide.ui.LocalFocos
import com.mochi.guide.ui.rememberDestinos
import com.mochi.guide.ui.ExploreScreen
import com.mochi.guide.ui.HomeScreen
import com.mochi.guide.ui.LibraryScreen
import com.mochi.guide.ui.LocalGraph
import com.mochi.guide.ui.LocalMotion
import com.mochi.guide.ui.Motion
import com.mochi.guide.ui.Pal
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import com.mochi.guide.ui.Letra
import com.mochi.guide.ui.TextoJusto
import com.mochi.guide.ui.Forma
import com.mochi.guide.ui.AvisoCorto
import com.mochi.guide.ui.tonoLimpio
import com.mochi.guide.ui.rememberToque
import com.mochi.guide.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    /** Un aviso tocado pide abrir algo (una ficha o «Próximamente»). */
    private fun handleOpen(i: android.content.Intent?) {
        val pedido = i?.getStringExtra(com.mochi.guide.notif.Avisos.EXTRA_OPEN) ?: return
        AppGraph.get(this).ui.pendingOpen = pedido
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleOpen(intent)
    }

    /** Anota la última flecha del control (para que «elegir al pasar» solo actúe con ← →). */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        // MENÚ llama a Airi desde cualquier pantalla, también donde no está la barra.
        if (event.keyCode == android.view.KeyEvent.KEYCODE_MENU && com.mochi.player.AiriCasa.modo(this) != com.mochi.player.AiriCasa.SIN) { if (event.action == android.view.KeyEvent.ACTION_UP) com.mochi.guide.ui.AiriEventos.llamar(); return true }
        if (event.action == android.view.KeyEvent.ACTION_DOWN) { com.mochi.guide.ui.TeclaTele.registrar(event.keyCode); com.mochi.guide.ui.AiriEventos.tecla() }
        return super.dispatchKeyEvent(event)
    }

    /** Airi mira dónde tocas. Solo se anota: el toque sigue su camino. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) com.mochi.guide.ui.AiriEventos.toco(ev.x, ev.y)
        return super.dispatchTouchEvent(ev)
    }

    override fun onStart() {
        super.onStart()
        com.mochi.guide.ui.AiriEventos.alFrente = true
    }

    override fun onStop() {
        super.onStop()
        com.mochi.guide.ui.AiriEventos.alFrente = false
        com.mochi.player.AiriCasa.soltar()
        // Al salir de la app: copia en Drive en un minuto, por si cambiaste algo (si nada cambió, no escribe).
        com.mochi.guide.data.CopiaNube.pronto(this)
    }

    override fun onDestroy() {
        if (isFinishing) com.mochi.player.Canales.dejarDeRevisar()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = AppGraph.get(this)
        com.mochi.guide.notif.Avisos.schedule(this)
        com.mochi.guide.data.CopiaNube.programar(this)
        lifecycleScope.launch { intentar { graph.sync.unificarNombres() }; intentar { graph.sync.separarDerivadas() } }
        // Logos de los títulos (tipografía de cada serie): si hay clave de TMDB (tuya o la que viene con la app) y alguna
        // ficha no tiene logo, se buscan solos una vez al día. Así la tele los tiene igual que el teléfono.
        lifecycleScope.launch {
            val marca = getSharedPreferences("tareas", MODE_PRIVATE)
            val hoy = java.time.LocalDate.now().toString()
            if (graph.sync.hasTmdb() && marca.getString("logos", "") != hoy) {
                kotlinx.coroutines.delay(8000)
                intentar { graph.sync.fillLogos() }
                marca.edit().putString("logos", hoy).apply()
            }
            // Una vez al día: portadas que falten de tu biblioteca.
            if (marca.getString("portadas", "") != hoy) {
                kotlinx.coroutines.delay(4000)
                graph.sync.portadasBiblioteca()
                intentar { graph.sync.recortarPortadas() }
                marca.edit().putString("portadas", hoy).apply()
            }
        }
        handleOpen(intent)
        setContent {
            CompositionLocalProvider(LocalGraph provides graph) {
                AppTheme { AnimeApp(graph) }
            }
        }
    }
}

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Inicio", AppIcons.Home),
    EXPLORE("Explorar", AppIcons.Explore),
    CALENDAR("Calendario", AppIcons.Calendar),
    LIBRARY("Biblioteca", AppIcons.Library),
}

@Composable
fun AnimeApp(graph: AppGraph) {
    val store = graph.store
    val prefs = graph.prefs
    LaunchedEffect(Unit) { store.refresh() }

    // Permiso de avisos (Android 13+): se pide una sola vez.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Lo que viste en el reproductor y no se había contado pasa a tu biblioteca (y se avisa qué fue).
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(4000)   // primero la portada
        val hechos = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.mochi.guide.domain.intentar { graph.alDia.ponerAlDia(com.mochi.player.Historial.terminados(ctx)) { com.mochi.player.Historial.malDeLaPagina(it) } }.getOrNull()
        }.orEmpty()
        if (hechos.isNotEmpty()) com.mochi.guide.ui.toast(ctx, "Puse al día tu biblioteca: " + hechos.take(3).joinToString(", ") { "${it.titulo} (ep. ${it.episodio})" } + if (hechos.size > 3) " y ${hechos.size - 3} más" else "")
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(12_000)
        com.mochi.guide.domain.intentar { graph.actualizador.alAbrir() }.getOrNull()?.let { com.mochi.guide.ui.toast(ctx, "Hay una versión nueva de Mochi Play: Ajustes › Actualizar") }
    }
    val askNotif = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok -> if (ok) com.mochi.guide.notif.Avisos.checkNow(ctx) }
    LaunchedEffect(Unit) {
        val sp = ctx.getSharedPreferences("ajustes", android.content.Context.MODE_PRIVATE)
        if (android.os.Build.VERSION.SDK_INT >= 33 && !com.mochi.guide.notif.Avisos.canNotify(ctx) && !sp.getBoolean("notif_asked", false)) {
            sp.edit().putBoolean("notif_asked", true).apply()
            askNotif.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    // Al Calendario se llegó desde «Capítulos nuevos»: Atrás vuelve ahí. Al pasar a otra sección se olvida.
    var volverANuevos by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(tab) { if (tab != Tab.CALENDAR) volverANuevos = false }
    // Todo lo que se abre encima de las secciones va en una sola pila: Atrás es igual en todas partes.
    val destinos = rememberDestinos()
    val focos = remember { Focos() }
    val detailId = destinos.ficha
    val settings = destinos.cima == Destinos.AJUSTES
    val pantalla: () -> String = { destinos.cima ?: tab.name }
    // Si la tarjeta de donde se salió ya no está, el pedido de foco se olvida (si no, saltaría más tarde).
    LaunchedEffect(focos.alVolver) { if (focos.alVolver != null) { kotlinx.coroutines.delay(1500); focos.alVolver = null } }
    val abrirDestino: (String) -> Unit = { d -> focos.salir(pantalla()); destinos.abrir(d) }
    val atras: () -> Unit = { destinos.atras(); focos.volver(pantalla()) }

    // Color del fondo: el de la ficha abierta o, si no, el del anime que estás viendo.
    val detailTint = detailId?.let { store.franchise(it)?.tint }
    val watchingTint = store.continueWatching()?.let { it.tint ?: store.franchise(it.franchiseId)?.tint }
    val homeTint = if (destinos.cima == null && tab == Tab.HOME) graph.ui.homeTint else null
    // Tono del fondo (Personalización): el del anime, uno fijo o dinámico. En la ficha manda siempre el color de su anime.
    val dinamico = com.mochi.guide.ui.tonoDinamico(prefs.tonoModo == 1, store.coloresViendo(), prefs.tonoCada)
    val general = when (prefs.tonoModo) {
        1 -> dinamico ?: homeTint ?: watchingTint
        2 -> prefs.tonoFijo
        else -> homeTint ?: watchingTint
    }
    // Siempre limpio: el color crudo de una portada, oscurecido, se ve café. Uno elegido a mano conserva su tono.
    val aMano = detailTint == null && prefs.tonoModo == 2
    val tint = Color(tonoLimpio(detailTint ?: general ?: 0xFFF7CFE0.toInt(), elegido = aMano))
    val intensity = if (prefs.tintEnabled) prefs.intensity else 0f

    // Tele: en Inicio bajado, Atrás primero sube al carrusel con el foco en «Ficha» (como las apps de tele); el
    // siguiente Atrás ya sale de la app.
    val teleAtras = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    BackHandler(enabled = teleAtras && tab == Tab.HOME && destinos.cima == null && graph.ui.homeScrolled) {
        graph.ui.subirInicio++
        graph.ui.bajarInicio++
    }
    BackHandler(enabled = destinos.cima != null || tab != Tab.HOME) {
        when {
            settings && graph.ui.settingsPage != null -> graph.ui.settingsPage = null
            destinos.cima != null -> atras()
            volverANuevos && tab == Tab.CALENDAR -> { tab = Tab.HOME; destinos.abrir(Destinos.NUEVOS) }
            else -> tab = Tab.HOME
        }
    }

    // Tele: si no se pidió una temporada en particular, en la ficha queda elegida la pestaña de la que estás viendo.
    val teleAbrir = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    val open: (Long) -> Unit = { fid ->
        if (teleAbrir && graph.ui.produccionPedida == null) {
            graph.ui.produccionPedida = store.productionsOf(fid)
                .filter { it.tracking?.status == com.mochi.guide.data.Status.WATCHING || it.tracking?.status == com.mochi.guide.data.Status.REWATCHING }
                .maxByOrNull { it.tracking!!.updatedAt }?.id
        }
        abrirDestino(Destinos.ficha(fid))
    }

    // Lo que pidió abrir un aviso.
    val pending = graph.ui.pendingOpen
    var compartido by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pending) {
        when {
            pending == null -> {}
            // «ficha:F» o «ficha:F:P» (desde un aviso de episodio: en la tele se abre directo en esa temporada P).
            pending.startsWith("ficha:") -> pending.removePrefix("ficha:").split(":").let { partes ->
                partes.getOrNull(1)?.toLongOrNull()?.let { graph.ui.produccionPedida = it }
                partes.firstOrNull()?.toLongOrNull()?.let { destinos.cerrarTodo(); destinos.abrir(Destinos.ficha(it)) }
            }
            // Una serie de AnimeAV1 (desde el reproductor): su ficha de siempre, o la simple si no está en tu catálogo.
            pending.startsWith(Destinos.AV1) -> pending.takeIf { com.mochi.player.Motor.claveDeSerie(it.removePrefix(Destinos.AV1)) }?.let { abrirDestino(it) }
            // Una película o serie desde la portada anterior del reproductor.
            pending.startsWith(Destinos.TITULO) -> pending.takeIf { com.mochi.player.Titulos.claveValida(it.removePrefix(Destinos.TITULO)) }?.let { abrirDestino(it) }
            // Una película de la cartelera (desde el reproductor).
            pending.startsWith(Destinos.CINE) -> pending.takeIf { com.mochi.player.Cine.claveValida(it.removePrefix(Destinos.CINE)) }?.let { abrirDestino(it) }
            // Una lista de canales (desde el reproductor o recién agregada): Atrás pasa por «En vivo y videos» y Biblioteca.
            pending.startsWith(Destinos.CANALES) -> pending.takeIf { com.mochi.player.Canales.idValido(it.removePrefix(Destinos.CANALES)) }?.let {
                if (it !in destinos.pila) { destinos.cerrarTodo(); tab = Tab.LIBRARY; destinos.abrir(Destinos.EN_VIVO) }
                destinos.abrir(it)
            }
            pending == Destinos.NUEVOS -> { destinos.cerrarTodo(); tab = Tab.HOME; destinos.abrir(Destinos.NUEVOS) }
            pending == Destinos.EN_VIVO -> { destinos.cerrarTodo(); tab = Tab.LIBRARY; destinos.abrir(Destinos.EN_VIVO) }
            pending == Destinos.DESCARGAS -> { destinos.cerrarTodo(); tab = Tab.LIBRARY; destinos.abrir(Destinos.DESCARGAS) }
            pending == "proximamente" -> { destinos.cerrarTodo(); graph.ui.calendarTab = 2; tab = Tab.CALENDAR }
            // Para las capturas automáticas (y accesos directos): abrir una pestaña, un grupo de Ajustes o el Calendario.
            pending.startsWith("tab:") -> Tab.entries.firstOrNull { it.name == pending.removePrefix("tab:") }?.let {
                destinos.cerrarTodo(); tab = it
            }
            pending == "ajustes" || pending.startsWith("ajustes:") -> {
                destinos.cerrarTodo(); destinos.abrir(Destinos.AJUSTES)
                graph.ui.settingsPage = pending.substringAfter("ajustes:", "").ifBlank { null }
            }
            pending == RecibirActivity.PEDIDO -> compartido = true
            pending == "recap" -> { destinos.cerrarTodo(); destinos.abrir(Destinos.RECAP) }
            pending.startsWith("buscar:") -> {
                destinos.cerrarTodo()
                graph.ui.pendingSearch = pending.removePrefix("buscar:"); tab = Tab.EXPLORE
            }
            pending.startsWith("calendario:") -> pending.removePrefix("calendario:").toIntOrNull()?.let {
                destinos.cerrarTodo(); graph.ui.calendarTab = it; tab = Tab.CALENDAR
            }
        }
        graph.ui.pendingOpen = null
    }

    // «Quitar animaciones» de Android vale igual que el ajuste de la app.
    val quieta = prefs.reduceMotion || remember { !android.animation.ValueAnimator.areAnimatorsEnabled() }
    val motion = Motion(prefs.animSpeed, quieta)
    // Tele: Android TV mueve las listas para dejar lo elegido a un tercio de la pantalla («pivote»), lo que corría
    // Inicio y la ficha apenas tenían foco. Acá solo se mueve lo justo, dejando lugar arriba para la barra.
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val contexto = androidx.compose.ui.platform.LocalContext.current
    val conAiri = remember(com.mochi.guide.ui.AiriEventos.cambio) { com.mochi.player.AiriCasa.modo(contexto) != com.mochi.player.AiriCasa.SIN }
    val desplazamiento = remember(densidad) {
        val arriba = with(densidad) { 96.dp.toPx() }
        val abajo = with(densidad) { 48.dp.toPx() }
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val inicio = offset - arriba
                val fin = offset + size - (containerSize - abajo)
                return when {
                    size + arriba + abajo > containerSize -> if (inicio < 0f || fin > 0f) inicio else 0f
                    inicio < 0f -> inicio
                    fin > 0f -> fin
                    else -> 0f
                }
            }
        }
    }
    CompositionLocalProvider(LocalMotion provides motion, LocalFocos provides focos, androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides desplazamiento) {
    AnimeBackground(
        tint, intensity, quieta, transicionMs = if (prefs.tonoModo == 1 && detailId == null) 3000 else 700,
        // Donde arriba hay una imagen grande, el color sigue por debajo de ella y termina más abajo.
        alto = if (detailId != null || (destinos.cima == null && tab == Tab.HOME)) 0.75f else 0.45f, pantalla = pantalla(), sigueAbierta = { p -> p in destinos.pila || Tab.entries.any { it.name == p } },
    ) {
        // Pantalla ancha (tele, tablet): menú al costado en vez de la barra de abajo.
        val ancho = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
        val conMenu = destinos.cima == null
        val screen = pantalla()
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                val fade = motion.ms(260)
                val tabs = Tab.entries.map { it.name }
                val from = tabs.indexOf(initialState)
                val to = tabs.indexOf(targetState)
                when {
                    // Ficha y ajustes suben desde abajo, como una hoja.
                    // De ficha en ficha también; al volver, la de abajo estaba esperando.
                    to < 0 && !(from < 0 && destinos.volviendo) -> (slideInVertically(motion.intOffset()) { it / 4 } + fadeIn(tween(fade))) togetherWith
                        (fadeOut(tween(fade)) + scaleOut(tween(fade), targetScale = 0.94f))
                    from < 0 -> (fadeIn(tween(fade)) + scaleIn(tween(fade), initialScale = 0.94f)) togetherWith
                        (slideOutVertically(motion.intOffset()) { it / 4 } + fadeOut(tween(fade)))
                    // Entre pestañas se desliza hacia el lado de la pestaña elegida.
                    else -> {
                        val dir = if (to > from) 1 else -1
                        (slideInHorizontally(motion.intOffset()) { dir * it / 5 } + fadeIn(tween(fade))) togetherWith
                            (slideOutHorizontally(motion.intOffset()) { -dir * it / 5 } + fadeOut(tween(fade)))
                    }
                }
            },
            label = "screen",
            // Tele: la barra va arriba. En Inicio el carrusel pasa por debajo; en las demás el contenido empieza bajo la barra.
            // y margen de seguridad a los costados (muchas teles recortan el borde de la imagen).
            modifier = Modifier.fillMaxSize().padding(
                top = if (ancho && conMenu && tab != Tab.HOME) 84.dp else 0.dp,
                start = if (ancho && conMenu && tab != Tab.HOME) ladoTele else 0.dp,
                end = if (ancho && conMenu && tab != Tab.HOME) ladoTele else 0.dp,
            ).then(
                // Tele: lo que sube por debajo de la barra se desvanece (sin corte duro ni franja). En Inicio, solo
                // cuando bajaste: así las filas no se leen detrás de «Mochi Guide» y de las pestañas.
                if (ancho && conMenu && (tab != Tab.HOME || graph.ui.homeScrolled)) Modifier
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (tab == Tab.HOME) {
                            val desde = 72.dp.toPx() / size.height
                            val hasta = 112.dp.toPx() / size.height
                            drawRect(Brush.verticalGradient(0f to Color.Transparent, desde to Color.Transparent, hasta to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                        } else {
                            val borde = 28.dp.toPx() / size.height
                            drawRect(Brush.verticalGradient(0f to Color.Transparent, borde to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                        }
                    }
                else Modifier
            ),
        ) { s ->
            // Cada pantalla guarda su posición mientras siga abierta debajo de otra.
            destinos.guardado.SaveableStateProvider(s) {
                when {
                    s == Destinos.AJUSTES -> SettingsScreen(onBack = { graph.ui.settingsPage = null; atras() })
                    s == Destinos.RECAP -> RecapScreen(onBack = atras, onOpen = open)
                    s.startsWith(Destinos.FICHA) -> s.removePrefix(Destinos.FICHA).toLongOrNull()?.let { id ->
                        DetailScreen(id, onBack = { if (destinos.cima == s) atras() }, onOpenOther = { abrirDestino(Destinos.ficha(it)) })
                    }
                    s.startsWith(Destinos.AV1) -> FichaAv1(
                        s.removePrefix(Destinos.AV1), onBack = { if (destinos.cima == s) atras() },
                        onFicha = { f, p -> if (destinos.cima == s) { graph.ui.produccionPedida = p; destinos.reemplazar(Destinos.ficha(f)) } },
                        onOtra = { abrirDestino(Destinos.AV1 + it) },
                        onBuscar = { graph.ui.pendingOpen = "buscar:$it" },
                    )
                    s.startsWith(Destinos.TITULO) -> FichaTitulo(s.removePrefix(Destinos.TITULO), onBack = { if (destinos.cima == s) atras() })
                    s.startsWith(Destinos.CINE) -> FichaCine(s.removePrefix(Destinos.CINE), onBack = { if (destinos.cima == s) atras() })
                    s == Destinos.NUEVOS -> CapitulosNuevosScreen(
                        onBack = { if (destinos.cima == s) atras() }, onSerie = { if (destinos.cima == s) abrirDestino(Destinos.AV1 + it) },
                        onCalendario = { if (destinos.cima == s) { destinos.cerrarTodo(); graph.ui.calendarTab = 0; tab = Tab.CALENDAR; volverANuevos = true } },
                    )
                    s == Destinos.DESCARGAS -> DescargasScreen(onBack = { if (destinos.cima == s) atras() })
                    s == Destinos.EN_VIVO -> EnVivoScreen(onBack = { if (destinos.cima == s) atras() }, onPagina = { if (destinos.cima == s) abrirDestino(Destinos.CANALES + it) })
                    s.startsWith(Destinos.CANALES) -> CanalesScreen(
                        s.removePrefix(Destinos.CANALES), onBack = { if (destinos.cima == s) atras() }, onOtroId = { if (destinos.cima == s) destinos.reemplazar(Destinos.CANALES + it) },
                    )
                    s == Tab.HOME.name -> HomeScreen(onOpen = open, onExplore = { tab = Tab.EXPLORE }, onSettings = { abrirDestino(Destinos.AJUSTES) }, onLibrary = { tab = Tab.LIBRARY }, onPelicula = { if (destinos.cima == null) abrirDestino(Destinos.CINE + it) },
                        onNuevos = { if (destinos.cima == null) abrirDestino(Destinos.NUEVOS) }, onTitulo = { if (destinos.cima == null) abrirDestino(Destinos.TITULO + it) })
                    s == Tab.EXPLORE.name -> ExploreScreen(
                        // Dos toques casi juntos: el segundo cae mientras se abre la primera ficha y no debe abrir otra encima.
                        onOpen = { if (destinos.cima == null) open(it) }, onTitulo = { if (destinos.cima == null) abrirDestino(Destinos.TITULO + it) },
                    )
                    s == Tab.CALENDAR.name -> CalendarScreen(onOpen = open, onPelicula = { if (destinos.cima == null) abrirDestino(Destinos.CINE + it) })
                    else -> LibraryScreen(onOpen = open, onRecap = { abrirDestino(Destinos.RECAP) }, onEnVivo = { abrirDestino(Destinos.EN_VIVO) }, onDescargas = { abrirDestino(Destinos.DESCARGAS) })
                }
            }
        }
        AvisoCorto(Modifier.align(Alignment.TopCenter).zIndex(2f))
        // Mantener apretado una tarjeta, en cualquier pantalla.
        com.mochi.guide.ui.OpcionesMantener(onFicha = { abrirDestino(Destinos.ficha(it)) })
        com.mochi.guide.ui.VisorDeImagen()
        // Lo que compartiste desde Telegram: se pregunta antes de sumarlo.
        if (compartido) com.mochi.guide.ui.HojaCompartido { compartido = false }
        // Cápsula «Armando la franquicia»: no bloquea, va sobre la barra de abajo.
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp)) { SyncProgressDialog() }
        if (ancho) {
            androidx.compose.animation.AnimatedVisibility(
                visible = conMenu,
                enter = slideInVertically(motion.intOffset()) { -it } + fadeIn(),
                exit = slideOutVertically(motion.intOffset()) { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                TvTopBar(tab, conAiri, solid = tab != Tab.HOME || graph.ui.homeScrolled, onSelect = { tab = it }, onSettings = { abrirDestino(Destinos.AJUSTES) }, onEntrar = { if (tab == Tab.HOME) graph.ui.subirInicio++ }, onBajarInicio = { graph.ui.bajarInicio++ })
            }
        } else {
            androidx.compose.animation.AnimatedVisibility(
                visible = conMenu,
                enter = slideInVertically(motion.intOffset()) { it } + fadeIn(),
                exit = slideOutVertically(motion.intOffset()) { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                BottomBar(tab, onSelect = { tab = it })
            }
        }
        if (conAiri) com.mochi.guide.ui.AiriViva(pantalla(), Tab.entries.indexOf(tab), Tab.entries.size, conMenu, Modifier.matchParentSize())
    }
    }
}

/** Las pantallas ya traen 20 de margen propio: lo que falta para llegar al de la tele. */
private val ladoTele = com.mochi.guide.ui.MedidasTele.Margen - 20.dp

/**
 * Barra de la tele, arriba como en las apps de tele: el nombre a la izquierda, las pestañas al centro y Ajustes a la
 * derecha. Todo se maneja con las flechas (foco visible) y deja libre el ancho de la pantalla para el contenido.
 */
@Composable
private fun TvTopBar(current: Tab, conAiri: Boolean, solid: Boolean, onSelect: (Tab) -> Unit, onSettings: () -> Unit, onEntrar: () -> Unit, onBajarInicio: () -> Unit) {
    // Sobre la portada de Inicio la barra es un degradado; con contenido pasando por debajo, un vidrio oscuro parejo.
    val fondo by androidx.compose.animation.core.animateFloatAsState(if (solid) 1f else 0f, label = "barra")
    // Con la imagen detrás, las cápsulas (pestañas, Airi y Ajustes) la dejan ver; al bajar vuelven a ser lisas.
    val capsula = androidx.compose.ui.graphics.lerp(Pal.BarraSobreImagen, Pal.Bar, fondo)
    val abierta = androidx.compose.ui.graphics.lerp(Pal.ElegidoSobreImagen, Pal.Alta, fondo)
    // Las pestañas guardan su foco: si la pestaña abierta cambia (por ejemplo, desde un aviso), el foco la sigue.
    val focos = remember { Tab.entries.associateWith { androidx.compose.ui.focus.FocusRequester() } }
    val ajustesFoco = remember { androidx.compose.ui.focus.FocusRequester() }
    val airiFoco = remember { androidx.compose.ui.focus.FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var barraConFoco by remember { mutableStateOf(false) }
    val barraScope = androidx.compose.runtime.rememberCoroutineScope()
    var salida by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // Al entrar a la barra (o si la pestaña cambia estando ahí) el foco cae en la pestaña abierta.
    var entrada by remember { mutableStateOf(false) }
    LaunchedEffect(current, entrada) { if (barraConFoco) runCatching { focos.getValue(current).requestFocus() } }
    // Al cambiar de pestaña desde afuera de la barra (un atajo, «Atrás», un aviso) el foco se perdería con la pantalla
    // vieja: queda en la pestaña nueva, así ↓ entra al contenido. Inicio pone el foco en su carrusel.
    LaunchedEffect(current) {
        if (current != Tab.HOME && !barraConFoco) { kotlinx.coroutines.delay(300); if (!barraConFoco) runCatching { focos.getValue(current).requestFocus() } }
    }
    Box(
        Modifier.fillMaxWidth()
            // Sin franja: solo una sombra suave arriba para que se lea sobre la portada o la lista que pasa por debajo.
            .background(Brush.verticalGradient(listOf(Pal.Velo.copy(alpha = 0.45f + 0.35f * fondo), Color.Transparent)))
            // Al pasar de una pestaña a otra la barra pierde el foco por un instante: eso NO es salir. Antes contaba como
            // «entrar de nuevo» y devolvía el foco a la pestaña abierta, así que ← → quedaban anuladas (TV-Box real).
            // Solo cuenta como salida si sigue sin foco un momento después.
            .onFocusChanged {
                if (it.hasFocus) {
                    salida?.cancel(); salida = null
                    if (!barraConFoco) { barraConFoco = true; entrada = !entrada; onEntrar() }
                } else if (barraConFoco && salida == null) {
                    salida = barraScope.launch { kotlinx.coroutines.delay(150); barraConFoco = false; salida = null }
                }
            }
            .padding(start = com.mochi.guide.ui.MedidasTele.Margen, end = com.mochi.guide.ui.MedidasTele.Margen, top = 16.dp, bottom = 22.dp),
    ) {
        Text(
            "Mochi Play", fontWeight = FontWeight.Bold, fontSize = Letra.Seccion, color = Pal.Text,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        // Las pestañas van en una cápsula de vidrio, como la barra de abajo del teléfono.
        Row(
            Modifier.align(Alignment.Center)
                .background(capsula, Forma.Tarjeta)
                .border(1.dp, Pal.Linea, Forma.Tarjeta)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Tab.entries.forEach { t ->
                val selected = t == current
                val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                val i = Tab.entries.indexOf(t)
                val conElControl by source.collectIsFocusedAsState()
                Surface(
                    // OK sobre la pestaña que ya está abierta baja al contenido (antes no hacía nada y parecía trabada).
                    onClick = { if (!selected) onSelect(t) else if (t == Tab.HOME) onBajarInicio() else focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) },
                    shape = Forma.Portada,
                    // La pestaña abierta: vidrio claro (no el lila relleno).
                    color = if (conElControl) Pal.Text else if (selected) abierta else Color.Transparent,
                    contentColor = if (conElControl) Pal.Bg else if (selected) Color.White else Pal.Text.copy(alpha = 1f - 0.2f * fondo),
                    interactionSource = source,
                    modifier = Modifier.height(44.dp).focusRequester(focos.getValue(t))
                        // En la TV-Box real ← → no pasaban de una pestaña a otra (el foco quedaba pegado en la abierta):
                        // se mueve a mano a la de al lado, y desde la última a Ajustes.
                        .onPreviewKeyEvent { e ->
                            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                androidx.compose.ui.input.key.Key.DirectionRight -> {
                                    runCatching { if (i < Tab.entries.size - 1) focos.getValue(Tab.entries[i + 1]).requestFocus() else (if (conAiri) airiFoco else ajustesFoco).requestFocus() }; true
                                }
                                androidx.compose.ui.input.key.Key.DirectionLeft -> {
                                    if (i > 0) { runCatching { focos.getValue(Tab.entries[i - 1]).requestFocus() }; true } else false
                                }
                                // En Inicio ↓ no llegaba al carrusel (TV-Box real): se lleva el foco a «Ficha» a mano.
                                androidx.compose.ui.input.key.Key.DirectionDown -> if (current == Tab.HOME) { onBajarInicio(); true } else false
                                else -> false
                            }
                        }
                        .focusRing(source, Forma.Portada, com.mochi.guide.ui.Crece.BOTON).semantics { contentDescription = t.label },
                ) {
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(t.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                        // Solo íconos; el nombre lo lleva la pestaña abierta.
                        if (selected) Text(t.label, fontSize = Letra.Texto, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        // Airi: OK y te cuenta algo, o te hace una adivinanza (otra vez OK = la respuesta).
        if (conAiri) {
            val suya = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val enAiri by suya.collectIsFocusedAsState()
            Surface(
                onClick = { com.mochi.guide.ui.AiriEventos.llamar() }, shape = Forma.Completa, color = if (enAiri) Pal.Text else capsula, contentColor = if (enAiri) Pal.Bg else Pal.Text, interactionSource = suya,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 60.dp).height(48.dp).focusRequester(airiFoco)
                    .onPreviewKeyEvent { e ->
                        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            androidx.compose.ui.input.key.Key.DirectionLeft -> { runCatching { focos.getValue(Tab.entries.last()).requestFocus() }; true }
                            androidx.compose.ui.input.key.Key.DirectionRight -> { runCatching { ajustesFoco.requestFocus() }; true }
                            androidx.compose.ui.input.key.Key.DirectionDown -> if (current == Tab.HOME) { onBajarInicio(); true } else false
                            else -> false
                        }
                    }
                    .focusRing(suya, Forma.Completa, com.mochi.guide.ui.Crece.BOTON).semantics { contentDescription = "Airi, cuéntame algo" },
            ) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Corazon, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (enAiri) Pal.Bg else Pal.Sakura)
                    Text("Airi", fontSize = Letra.Texto, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val enAjustes by source.collectIsFocusedAsState()
        Surface(
            onClick = onSettings, shape = CircleShape, color = if (enAjustes) Pal.Text else capsula, contentColor = if (enAjustes) Pal.Bg else Pal.Text,
            interactionSource = source,
            modifier = Modifier.align(Alignment.CenterEnd).size(48.dp).focusRequester(ajustesFoco)
                .onPreviewKeyEvent { e ->
                    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.DirectionLeft) {
                        runCatching { (if (conAiri) airiFoco else focos.getValue(Tab.entries.last())).requestFocus() }; true
                    } else false
                }
                .focusRing(source, CircleShape, com.mochi.guide.ui.Crece.BOTON).semantics { contentDescription = "Ajustes" },
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(AppIcons.Settings, contentDescription = null, modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val toque = rememberToque()
    val motion = LocalMotion.current
    val lugar = Tab.entries.indexOf(current)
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
                    val w = size.width / Tab.entries.size
                    drawRoundRect(
                        Pal.Alta, topLeft = androidx.compose.ui.geometry.Offset(izq * w, 0f),
                        size = androidx.compose.ui.geometry.Size((der - izq).coerceAtLeast(0.4f) * w, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
                    )
                },
        ) {
            Tab.entries.forEach { t ->
                val selected = t == current
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(Forma.Completa)
                        .selectable(selected, role = androidx.compose.ui.semantics.Role.Tab) { if (!selected) toque(); onSelect(t) }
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
