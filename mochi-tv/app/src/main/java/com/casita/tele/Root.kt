package com.casita.tele

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

@Composable
fun MochiRoot(act: MainActivity) {
    val look = act.look
    val dark = isAppDark(look.mode)
    val c = ctx()
    val base = (if (look.materialYou) systemPalette(c, dark) else null) ?: palette(COLORS[look.color], dark)
    val pal = base.copy(wall = act.wall != null)
    val view = LocalView.current
    SideEffect {
        val ic = WindowCompat.getInsetsController(act.window, view)
        ic.isAppearanceLightStatusBars = !dark
        ic.isAppearanceLightNavigationBars = !dark
    }
    CompositionLocalProvider(LocalPal provides pal, LocalNumScale provides look.numbers / 100f) {
        MaterialTheme(colorScheme = pal.scheme()) { MochiScreen(act) }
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
    val actions = remember {
        Actions(
            pickWall = { pickWall.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            pickApk = { pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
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
        if (!act.resumed || !app.configured) return@LaunchedEffect
        val first = !app.fresh
        app.refresh()
        if (first && app.state != null) app.loadShot()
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
        }
        val uiAlpha by animateFloatAsState(if (app.showWall) 0f else 1f, tween(300), label = "ui")
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = uiAlpha }) {
            Header(app, TITLES[app.tab], if (app.tab == 0) "Tele · " + longDate() else longDate())
            Box(Modifier.weight(1f)) {
                if (!app.configured) {
                    Gate("Falta configurar la app (clave del buzón).\nSe hace una vez por adb, como siempre.")
                } else if (app.state == null) {
                    Gate(if (app.error != null) app.error + "\nTocá para reintentar" else "Conectando con la tele…") { app.error = null; app.launch { app.refresh() } }
                } else AnimatedContent(
                    app.tab, label = "tab",
                    transitionSpec = { (fadeIn(tween(160)) + scaleIn(springSpatial(), initialScale = .98f)) togetherWith fadeOut(tween(90)) },
                ) { tab ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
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
            NavBar(app)
        }
        if (app.showWall) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { app.showWall = false })

        SheetHost(app, actions)

        SnackbarHost(app.snacks, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 96.dp)) { d ->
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
class Actions(val pickWall: () -> Unit, val pickApk: () -> Unit)

@Composable
private fun Header(app: AppState, title: String, subtitle: String) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 24.dp, end = 14.dp, top = 18.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.on, fontFamily = Fonts.display, fontSize = 40.sp, letterSpacing = (-.02).em, maxLines = 1)
            Text(subtitle, color = p.onVar, fontFamily = Fonts.medium, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        HeadButton(Ic.eye, p.on) { app.sheet = Sheet.Shot; if (app.shot == null) app.loadShot() }
        HeadButton(Ic.heart, p.heart) {
            if (app.hasWall) app.showWall = !app.showWall else app.snack("Poné un fondo en Ajustes y el corazón lo muestra completo")
        }
        HeadButton(Ic.cam, p.violet, filled = true) { app.tab = 0; app.loadShot() }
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

/** Barra de navegación: indicador en píldora alrededor del ícono y la etiqueta abajo, como Cajita. */
@Composable
private fun NavBar(app: AppState) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().background(p.nav).windowInsetsPadding(WindowInsets.navigationBars).padding(top = 12.dp, bottom = 10.dp),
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
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(80.dp, 44.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = sx; alpha = a }.clip(RoundedCornerShape(50)).background(p.secCont))
            Icon(icon, label, Modifier.size(28.dp), tint = if (selected) p.onSecCont else p.onVar)
        }
        Text(label, color = if (selected) p.on else p.onVar, fontFamily = Fonts.semi, fontSize = 16.sp)
    }
}

// ── hojas desde abajo ────────────────────────────────────────────────────────
@Composable
private fun SheetHost(app: AppState, actions: Actions) {
    val p = LocalPal.current
    val open = app.sheet != null
    var last by remember { mutableStateOf<Sheet?>(null) }
    if (app.sheet != null) last = app.sheet
    val scrim by animateFloatAsState(if (open) .5f else 0f, tween(220), label = "scrim")
    if (scrim > 0.01f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim)).clickable(remember { MutableInteractionSource() }, null) { app.closeSheet() })
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            open,
            enter = slideInVertically(springSpatial()) { it } + fadeIn(tween(120)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 720.dp).clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)).background(p.surf)
                    .clickable(remember { MutableInteractionSource() }, null) { }
                    .windowInsetsPadding(WindowInsets.navigationBars).imePadding()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).clip(RoundedCornerShape(50)).background(p.outlineVar))
                Gap(10.dp)
                val s = app.sheet ?: last
                if (s != null) SheetContent(app, s, actions)
            }
        }
    }
}
