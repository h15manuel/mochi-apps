package com.mochi.twitch

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import org.json.JSONObject
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

@Composable
fun MochiRoot(act: MainActivity) = MochiTheme(act.look, wall = act.wall != null) {
    val dark = LocalPal.current.dark
    val view = LocalView.current
    SideEffect {
        val ic = WindowCompat.getInsetsController(act.window, view)
        ic.isAppearanceLightStatusBars = !dark
        ic.isAppearanceLightNavigationBars = !dark
    }
    MochiScreen(act)
}

/** Colores, letra y tamaño elegidos en Ajustes, para la app entera y para las hojas que se abren desde otras apps. */
@Composable
internal fun MochiTheme(look: Look, wall: Boolean = false, content: @Composable () -> Unit) {
    val dark = look.mochy || isAppDark(look.mode)   // el estilo Mochy es siempre oscuro
    val c = ctx()
    Fonts.mochy = look.mochy
    val base = if (look.mochy) mochyPalette(COLORS[look.color])
        else (if (look.materialYou) systemPalette(c, dark) else null) ?: palette(COLORS[look.color], dark)
    val pal = base.copy(wall = wall)
    val d = LocalDensity.current
    val scaled = Density(d.density * look.ui / 100f, d.fontScale)
    CompositionLocalProvider(LocalPal provides pal, LocalDensity provides scaled) {
        MaterialTheme(colorScheme = pal.scheme(), content = content)
    }
}

private val TITLES = arrayOf("Mochi TV", "Canales", "Control", "Ajustes")

@Composable
private fun MochiScreen(act: MainActivity) {
    val p = LocalPal.current
    val app = act.app
    val look = act.look

    val pickWall = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) act.saveWall(uri) }
    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) app.receiveApk(uri) }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) app.writeBackup(uri) else app.backupPass = null }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) app.readBackup(uri) else app.backupPass = null }
    val actions = remember {
        Actions(
            pickWall = { pickWall.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            pickApk = { pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
            saveBackup = { saveBackup.launch("mochi-tv-copia.json") },
            openBackup = { openBackup.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
        )
    }

    BackHandler(app.sheet != null || app.showWall || app.tab != 0) {
        when {
            app.showWall -> app.showWall = false
            app.sheet != null -> app.closeSheet()
            else -> app.tab = 0
        }
    }

    // Estado cada 10 s por Wi‑Fi o 30 s por Telegram, solo con la app a la vista.
    LaunchedEffect(act.resumed) {
        if (!act.resumed) return@LaunchedEffect
        app.checkUpdates()
        if (!app.configured) return@LaunchedEffect
        // La captura se pide junto con el estado (antes esperaba a que llegara el estado: por Telegram, segundos de más).
        // 4.12: estado primero; captura solo de las teles que están en un directo (las dos, no solo la elegida)
        app.shotsOnOpen()
        while (true) { delay(if (app.route == "telegram") 30_000 else 10_000); app.refresh() }
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        val wall = act.wall
        if (wall != null) {
            Image(
                wall, null,
                Modifier.fillMaxSize().then(if (look.blur > 0 && !app.showWall && Build.VERSION.SDK_INT >= 31) Modifier.blur(look.blur.dp) else Modifier),
                contentScale = ContentScale.Crop,
            )
            val dim by animateFloatAsState(if (app.showWall) 0f else look.dim / 100f, tween(350), label = "dim")
            Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = dim)))
            if (look.mochy) {
                // estilo Mochy: la foto queda «más al fondo», arriba, y se funde con el negro hacia abajo
                val fade by animateFloatAsState(if (app.showWall) 0f else 1f, tween(350), label = "fade")
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black.copy(alpha = .35f), .32f to Color.Black.copy(alpha = .78f), .62f to Color.Black)
                ))
            }
        }
        val uiAlpha by animateFloatAsState(if (app.showWall) 0f else 1f, tween(300), label = "ui")
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = uiAlpha }) {
            Header(app, TITLES[app.tab])
            DeviceSwitcher(app)
            Box(Modifier.weight(1f)) {
                if (!app.configured) {
                    Onboarding(app)
                } else if (app.state == null) {
                    Gate(if (app.error != null) app.error + "\nToca para reintentar" else "Conectando con la tele…") { app.error = null; app.launch { app.refresh() } }
                } else AnimatedContent(
                    app.tab, label = "tab",
                    transitionSpec = {
                        if (Fonts.mochy) {
                            // Mochy: las pestañas cambian con un fundido (entra 250 ms, sale 200 ms), sin deslizar
                            fadeIn(tween(250)) togetherWith fadeOut(tween(200))
                        } else {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(springSpatial()) { it / 5 * dir } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(200)) { -it / 6 * dir } + fadeOut(tween(140)))
                        }
                    },
                ) { tab ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (look.mochy) 190.dp else 28.dp),
                    ) {
                        when (tab) {
                            0 -> HomeScreen(app, actions)
                            1 -> ChannelsScreen(app)
                            2 -> ControlScreen(app)
                            else -> SettingsScreen(act, actions)
                        }
                    }
                }
            }
            if (!look.mochy) NavBar(app)
        }
        if (look.mochy && app.configured) {
            // estilo Mochy: mini reproductor de la tele y barra flotante solo con íconos
            Column(Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = uiAlpha }.windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp, vertical = 10.dp)) {
                if (app.tab != 0) TvMini(app)
                Gap(10.dp)
                FloatingNav(app)
            }
        }
        if (app.showWall) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { app.showWall = false })

        SheetHost(app, actions)

        SnackbarHost(app.snacks, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = if (look.mochy) 104.dp else 80.dp)) { d ->
            Text(
                d.visuals.message,
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().shadow(16.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp))
                    .background(p.on).padding(horizontal = 18.dp, vertical = 15.dp),
                color = p.bg, fontFamily = Fonts.semi, fontSize = 15.sp,
            )
        }
    }
}

/** Lo que necesita abrir selectores del sistema. */
class Actions(val pickWall: () -> Unit, val pickApk: () -> Unit, val saveBackup: () -> Unit = {}, val openBackup: () -> Unit = {})

@Composable
private fun Header(app: AppState, title: String) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 22.dp, end = 10.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.on, fontFamily = Fonts.display, fontSize = if (Fonts.mochy) 40.sp else 32.sp, letterSpacing = (-.02).em, maxLines = 1)
        }
        HeadButton(Ic.eye, p.on) { app.sheet = Sheet.Shot; if (app.shot == null) app.loadShot() }
        HeadButton(Ic.heart, p.heart) {
            if (app.hasWall) app.showWall = !app.showWall else app.snack("Poné un fondo en Ajustes y el corazón lo muestra completo")
        }
    }
}

/** Celular sin claves: vincular con la tele o importar la copia cifrada. Nada de adb. */
@Composable
private fun Onboarding(app: AppState) {
    val p = LocalPal.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Card(Modifier.fillMaxWidth()) {
            CardHeader(Ic.link, "Vincular")
            Gap(12.dp)
            Text("Este celular todavía no tiene las claves de tu tele.", color = p.on, fontFamily = Fonts.semi, fontSize = 17.sp)
            Gap(6.dp)
            Sub("En la tele abre Mochi Hija y toca «Vincular un celular»: aparece un código de 6 números. Después toca acá abajo y escríbelo.", maxLines = 5)
            Gap(14.dp)
            BigButton("Vincular con mi tele", Modifier.fillMaxWidth(), icon = Ic.tv) { app.openPair(give = false) }
            Gap(10.dp)
            BigButton("Importar copia cifrada", Modifier.fillMaxWidth(), icon = Ic.key, tonal = true) { app.sheet = Sheet.Backup(export = false) }
        }
    }
}

@Composable
private fun Gate(text: String, onClick: () -> Unit = {}) {
    val p = LocalPal.current
    CenterBox(Modifier.fillMaxSize().clickable(onClick = onClick).padding(32.dp)) {
        Card(color = p.card) {
            Text(text, color = p.onVar, fontFamily = Fonts.medium, fontSize = 16.sp, lineHeight = 22.sp)
        }
    }
}

/**
 * Estilo Mochy: barra flotante de 64 dp (vidrio 131313, borde blanco 5 %) solo con íconos. El indicador (blanco 10 %)
 * se desliza de una pestaña a otra y se puede arrastrar con el dedo por la barra, como en Mochy Music.
 */
@Composable
private fun FloatingNav(app: AppState) {
    val icons = listOf(Ic.home to "Inicio", Ic.tv to "Canales", Ic.remote to "Control", Ic.gear to "Ajustes")
    fun go(i: Int) { if (i != app.tab) { app.tab = i; if (i == 1 && app.followed == null) app.loadFollowed() } }
    val haptic = rememberHaptic()
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(64.dp).press3D(maxTilt = 4f, pressedScale = .985f)
            .shadow(8.dp, RoundedCornerShape(50), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(50)).background(Color(0xFF131313)).border(1.dp, Color.White.copy(alpha = .05f), RoundedCornerShape(50)),
    ) {
        val pad = 6.dp
        val itemW = (maxWidth - pad * 2) / icons.size
        val d = LocalDensity.current
        var drag by remember { mutableStateOf<Float?>(null) }   // posición del dedo mientras arrastra el indicador
        val target = drag ?: app.tab.toFloat()
        val pos by animateFloatAsState(target, if (drag != null) spring(stiffness = 2000f) else spring(dampingRatio = .78f, stiffness = 420f), label = "pill")
        Box(
            Modifier.padding(horizontal = pad, vertical = 8.dp).width(itemW).fillMaxHeight()
                .graphicsLayer { translationX = pos * with(d) { itemW.toPx() } }
                .padding(horizontal = 2.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .1f)),
        )
        Row(
            Modifier.fillMaxSize().padding(horizontal = pad).pointerInput(Unit) {
                val wPx = itemW.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = ((o.x - pad.toPx()) / wPx - .5f).coerceIn(0f, icons.size - 1f) },
                    onHorizontalDrag = { ch, _ -> drag = ((ch.position.x - pad.toPx()) / wPx - .5f).coerceIn(0f, icons.size - 1f) },
                    onDragEnd = { drag?.let { val i = Math.round(it); haptic(false); go(i) }; drag = null },
                    onDragCancel = { drag = null },
                )
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icons.forEachIndexed { i, (ic, label) ->
                val lit = 1f - kotlin.math.abs(pos - i).coerceIn(0f, 1f)
                Box(Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) { haptic(false); go(i) }, contentAlignment = Alignment.Center) {
                    Icon(ic, label, Modifier.size(if (i == 0) 22.dp else 24.dp), tint = Color.White.copy(alpha = .7f + .3f * lit))
                }
            }
        }
    }
}

/** Estilo Mochy: «mini reproductor» de la tele (qué muestra, foto de la captura y Pausa). Toca para ver la captura. */
@Composable
private fun TvMini(app: AppState) {
    val p = LocalPal.current
    val now = app.state?.optJSONObject("now") ?: JSONObject()
    val info = now.optJSONObject("info") ?: JSONObject()
    val ch = now.optString("channel").takeUnless { it == "null" }.orEmpty()
    val playing = now.optBoolean("playing")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(64.dp).shadow(8.dp, RoundedCornerShape(50), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(50)).background(Color(0xFF131313)).border(1.dp, Color.White.copy(alpha = .05f), RoundedCornerShape(50))
            .tap(pressed = .985f) { app.sheet = Sheet.Shot; if (app.shot == null) app.loadShot() }
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 84.dp, height = 52.dp).clip(RoundedCornerShape(50)).background(p.surfHigh)) {
            app.shot?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(info.optString("name").ifEmpty { ch.ifEmpty { "Nada abierto" } }, color = p.on, fontFamily = Fonts.title, fontSize = 17.sp, maxLines = 1)
            Text(
                if (playing) (info.optString("game").ifEmpty { "En vivo" } + if (info.optInt("viewers") > 0) " · " + fmtViewers(info.optInt("viewers")) else "") else "Sin video en la tele",
                color = p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp, maxLines = 1,
            )
        }
        Box(Modifier.size(48.dp).clip(CircleShape).tap { app.key("play_pause") }, contentAlignment = Alignment.Center) {
            Icon(Ic.playPause, "Pausa", Modifier.size(28.dp), tint = p.on)
        }
    }
}

/** Barra de navegación: indicador en píldora alrededor del ícono y la etiqueta abajo, como Cajita. */
@Composable
private fun NavBar(app: AppState) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().background(p.nav).windowInsetsPadding(WindowInsets.navigationBars).padding(top = 10.dp, bottom = 8.dp),
    ) {
        NavItem(Ic.home, "Inicio", app.tab == 0) { app.tab = 0 }
        NavItem(Ic.tv, "Canales", app.tab == 1) { app.tab = 1; if (app.followed == null) app.loadFollowed() }
        NavItem(Ic.remote, "Control", app.tab == 2) { app.tab = 2 }
        NavItem(Ic.gear, "Ajustes", app.tab == 3) { app.tab = 3 }
    }
}

@Composable
private fun RowScope.NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val sx by animateFloatAsState(if (selected) 1f else .4f, springSpatial(), label = "ind")
    val a by animateFloatAsState(if (selected) 1f else 0f, springSoft(), label = "a")
    Column(
        Modifier.weight(1f).tap(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(64.dp, 36.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = sx; alpha = a }.clip(RoundedCornerShape(50)).background(p.secCont))
            Icon(icon, label, Modifier.size(22.dp), tint = if (selected) p.onSecCont else p.onVar)
        }
        Text(label, color = if (selected) p.on else p.onVar, fontFamily = Fonts.semi, fontSize = 13.sp)
    }
}

// ── hojas desde abajo ────────────────────────────────────────────────────────
@Composable
private fun SheetHost(app: AppState, actions: Actions) {
    var last by remember { mutableStateOf<Sheet?>(null) }
    if (app.sheet != null) last = app.sheet
    BottomSheet(app.sheet != null, { app.closeSheet(); app.sheet == null }) {
        val s = app.sheet ?: last
        if (s != null) AnimatedContent(
            s, label = "sheet",
            contentKey = { sheetKey(it) },
            transitionSpec = {
                val fwd = sheetDepth(targetState) - sheetDepth(initialState)
                if (fwd != 0) {
                    (slideInHorizontally(springSpatial()) { it / 3 * fwd } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(200)) { -it / 4 * fwd } + fadeOut(tween(150))) using SizeTransform(clip = false)
                } else {
                    (fadeIn(tween(260, delayMillis = 60)) + scaleIn(springSpatial(), initialScale = .97f)) togetherWith
                        fadeOut(tween(120)) using SizeTransform(clip = false)
                }
            },
        ) { st -> Column { SheetContent(app, st, actions) } }
    }
}

/**
 * Hoja que sube desde abajo: fondo oscurecido, se baja con el dedo y se cierra tocando afuera. [close] devuelve false si
 * todavía no se puede cerrar. La usan la app y «Compartir» ([ShareActivity]).
 */
@Composable
internal fun BottomSheet(open: Boolean, close: () -> Boolean, maxWidth: Dp = Dp.Unspecified, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    val cerrar by rememberUpdatedState(close)
    val scope = rememberCoroutineScope()
    var drag by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(open) { if (open) drag = 0f }

    /** Al soltar: si bajó bastante o con fuerza, se cierra; si no, vuelve con muelle. */
    fun settle(velocity: Float) {
        scope.launch {
            if (drag > 260f || velocity > 1600f) {
                if (!cerrar()) animate(drag, 0f, animationSpec = springSpatial()) { v, _ -> drag = v }
            } else animate(drag, 0f, animationSpec = springSpatial()) { v, _ -> drag = v }
        }
    }
    // La lista de adentro se desplaza primero; cuando llega arriba, el gesto baja la hoja entera.
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0 && drag > 0f) { val c = maxOf(available.y, -drag); drag += c; return Offset(0f, c) }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0 && source == NestedScrollSource.UserInput) { drag += available.y; return Offset(0f, available.y) }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag > 0f) { settle(available.y); return available }
                return Velocity.Zero
            }
        }
    }

    val scrim by animateFloatAsState(if (open) .5f else 0f, tween(260), label = "scrim")
    val shown = (scrim * (1f - drag / 1400f)).coerceIn(0f, .5f)
    if (scrim > 0.01f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shown)).clickable(remember { MutableInteractionSource() }, null) { cerrar() }.semantics { contentDescription = "Cerrar" })
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            open,
            // Mochy: abre con resorte suave (0,88 / 150) y cierra con su curva de 560 ms (sale rápido, aterriza suave)
            enter = if (Fonts.mochy) slideInVertically(spring(dampingRatio = 0.88f, stiffness = 150f)) { it } + fadeIn(tween(200))
                    else slideInVertically(spring(dampingRatio = 0.82f, stiffness = 260f)) { it } + fadeIn(tween(160)),
            exit = if (Fonts.mochy) slideOutVertically(tween(560, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.1f, 1f))) { it } + fadeOut(tween(400))
                   else slideOutVertically(tween(240)) { it } + fadeOut(tween(240)),
        ) {
            Column(
                Modifier.widthIn(max = maxWidth).fillMaxWidth().offset { IntOffset(0, drag.roundToInt()) }
                    .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.9f).dp).clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)).background(p.surf)
                    .pointerInput(Unit) { detectTapGestures { } }   // que el toque no pase al fondo (sin volver toda la hoja un solo botón para TalkBack)
                    .nestedScroll(nested)
                    .draggable(
                        rememberDraggableState { d -> drag = (drag + d).coerceAtLeast(0f) }, Orientation.Vertical,
                        onDragStopped = { v -> settle(v) },
                    )
                    .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 300f))
                    .windowInsetsPadding(WindowInsets.navigationBars).imePadding()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).clip(RoundedCornerShape(50)).background(p.outlineVar))
                Gap(10.dp)
                content()
            }
        }
    }
}

/** Mismo contenido = misma clave (así las actualizaciones no reinician la animación). */
private fun sheetKey(s: Sheet): String = when (s) {
    is Sheet.Apps -> "apps:" + s.kind + ":" + (s.data != null)
    is Sheet.AppInfo -> "info:" + s.app.optString("package")
    is Sheet.Apk -> "apk"
    Sheet.Alarm -> "alarm"
    Sheet.Keyboard -> "kb"
    Sheet.Shot -> "shot"
    Sheet.PlutoPick -> "pluto"
    is Sheet.Pair -> "pair:" + s.give
    is Sheet.Backup -> "backup:" + s.export
    Sheet.AddAdb -> "adb"
    Sheet.Bot -> "bot"
    is Sheet.Tele -> "tele:" + s.slot
    Sheet.Devices -> "devices"
    Sheet.PegarEnlace -> "enlace"
}

/** Profundidad para saber si se entra (→) o se vuelve (←). */
private fun sheetDepth(s: Sheet): Int = if (s is Sheet.AppInfo || s is Sheet.PlutoPick) 1 else 0
