package com.mochi.guide.ui

import androidx.compose.ui.input.key.type

import androidx.compose.ui.input.key.key

import androidx.compose.ui.input.key.onKeyEvent

import androidx.compose.foundation.focusable

import androidx.compose.ui.focus.focusRequester

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.domain.Recap
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private val ZONE: ZoneId = ZoneId.of("America/Santiago")
private val ES_CL: Locale = Locale.forLanguageTag("es-CL")
private const val PAGE_MS = 6500

private enum class Page { INTRO, EPISODES, TOP, TOP5, GENRE, RHYTHM, COMPLETED, OPINION, OUTRO, EMPTY }

private val PAGE_COLORS = listOf(
    0xFF8FD3FF, 0xFFFF6FA8, 0xFFFFB86B, 0xFF4FD1C5, 0xFF6BA8FF, 0xFFFF7A59, 0xFF7FD6A6, 0xFFE86FD0, 0xFF5CC8FF, 0xFFFF8FB1,
).map { Color(it) }

private fun genreEs(g: String?) = when (g) {
    "Action" -> "acción"; "Adventure" -> "aventura"; "Comedy" -> "comedia"; "Drama" -> "drama"; "Fantasy" -> "fantasía"
    "Mystery" -> "misterio"; "Psychological" -> "psicológico"; "Romance" -> "romance"; "Sci-Fi" -> "ciencia ficción"
    "Slice of Life" -> "slice of life"; "Sports" -> "deportes"; "Supernatural" -> "sobrenatural"; "Horror" -> "terror"
    "Music" -> "música"; "Thriller" -> "suspenso"; "Mecha" -> "mecha"; "Ecchi" -> "ecchi"
    else -> g?.lowercase() ?: "de todo"
}

/**
 * Tu Recap: historias a pantalla completa (estilo Recap de YouTube Music) con lo que viste en un período.
 * Pasa solo cada 6,5 s; tocá a la derecha para seguir, a la izquierda para volver; mantené apretado para pausar.
 */
@Composable
fun RecapScreen(onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val g = LocalGraph.current
    val store = g.store
    val prefs = g.prefs
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)

    val periods = remember { Recap.periods(LocalDate.now(ZONE), ZONE) }
    var periodIdx by rememberSaveable { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<Recap.Row>?>(null) }
    LaunchedEffect(Unit) { rows = store.read { it.history() } }

    val prods = store.productions
    val byId: Map<Long, Production> = remember(prods) { prods.associateBy { it.id } }
    val items = remember(prods) {
        prods.associate { p ->
            val f = store.franchise(p.franchiseId)
            p.id to Recap.Item(
                p.id, p.franchiseId, f?.title ?: p.title,
                f?.genres.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() },
                p.kind == Kind.MOVIE,
            )
        }
    }
    val result = remember(rows, periodIdx, items) { rows?.let { Recap.compute(it, items, periods[periodIdx], ZONE) } }
    val name = prefs.userName.ifBlank { "nakama" }
    val label = periods[periodIdx].label.let { if (it == "siempre") "siempre" else it }
    val scored = prods.mapNotNull { it.tracking?.score }
    val favs = prods.count { it.tracking?.favorite == true }

    val pages: List<Page> = remember(result, scored.size, favs) {
        val r = result
        if (r == null || r.isEmpty) listOf(Page.EMPTY) else buildList {
            add(Page.INTRO); add(Page.EPISODES)
            if (r.top.isNotEmpty()) add(Page.TOP)
            if (r.top.size >= 3) add(Page.TOP5)
            if (r.topGenre != null) add(Page.GENRE)
            if (r.activeDays > 0) add(Page.RHYTHM)
            if (r.completed.isNotEmpty()) add(Page.COMPLETED)
            if (scored.isNotEmpty() || favs > 0) add(Page.OPINION)
            add(Page.OUTRO)
        }
    }
    val pager = rememberPagerState { pages.size }
    var paused by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    var animatedKey by remember { mutableStateOf("") }
    val pageKey = "${pager.currentPage}-$periodIdx-${pages.size}"
    LaunchedEffect(pageKey, paused) {
        if (pageKey != animatedKey) { progress.snapTo(0f); animatedKey = pageKey }
        if (paused || motion.reduce) return@LaunchedEffect
        val left = ((1f - progress.value) * PAGE_MS).toInt().coerceAtLeast(1)
        // El tiempo de cada historia no depende de la velocidad de animaciones del sistema: con «Quitar animaciones»
        // (o con animaciones apagadas) duraba 0 s y el Recap saltaba directo a la última historia.
        kotlinx.coroutines.withContext(object : androidx.compose.ui.MotionDurationScale { override val scaleFactor = 1f }) {
            progress.animateTo(1f, tween(left, easing = LinearEasing))
        }
        if (pager.currentPage < pages.size - 1) pager.animateScrollToPage(pager.currentPage + 1)
    }
    LaunchedEffect(periodIdx) { pager.scrollToPage(0) }

    // ───── Música: los openings de tu top (avances de 30 s de Deezer), encadenados; en línea, no se guarda ─────
    val context = androidx.compose.ui.platform.LocalContext.current
    var playlist by remember { mutableStateOf<List<com.mochi.guide.net.Deezer.Track>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    val track = playlist.getOrNull(index)
    var muted by rememberSaveable { mutableStateOf(false) }
    val mutedNow by androidx.compose.runtime.rememberUpdatedState(muted)
    val player = remember { android.media.MediaPlayer() }
    var prepared by remember { mutableStateOf(false) }
    val topIds = result?.top?.take(5)?.map { it.first }.orEmpty()
    LaunchedEffect(topIds) {
        if (topIds.isEmpty()) return@LaunchedEffect
        val list = g.sync.recapPlaylist(topIds.mapNotNull { byId[it] })
        if (list.isNotEmpty()) { index = 0; playlist = list }
    }
    LaunchedEffect(track) {
        val t = track ?: return@LaunchedEffect
        prepared = false
        runCatching {
            player.reset()
            player.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            player.setDataSource(t.preview)
            player.setOnPreparedListener { mp ->
                prepared = true
                val v = if (mutedNow) 0f else 0.85f
                mp.setVolume(v, v)
                mp.start()
            }
            // Al terminar un avance, sigue el próximo opening (y vuelve al primero al final).
            player.setOnCompletionListener { mp ->
                if (playlist.size <= 1) runCatching { mp.seekTo(0); mp.start() } else index = (index + 1) % playlist.size
            }
            player.setOnErrorListener { _, _, _ -> if (playlist.size > 1) index = (index + 1) % playlist.size; true }
            player.prepareAsync()
        }
    }
    LaunchedEffect(muted, prepared) { if (prepared) runCatching { val v = if (muted) 0f else 0.85f; player.setVolume(v, v) } }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val lifecycle = (context as? androidx.activity.ComponentActivity)?.lifecycle
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> runCatching { if (player.isPlaying) player.pause() }
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> runCatching { if (prepared) player.start() }
                else -> {}
            }
        }
        lifecycle?.addObserver(obs)
        onDispose {
            lifecycle?.removeObserver(obs)
            runCatching { player.stop() }
            player.release()
        }
    }

    val topTint = result?.top?.firstOrNull()?.first?.let { byId[it] }?.let { p -> p.tint ?: store.franchise(p.franchiseId)?.tint }?.let { Color(it) }

    val recapFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { recapFocus.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Pal.Bg)
            .focusRequester(recapFocus).focusable()
            .onKeyEvent { e ->
                // Control remoto: ← historia anterior; → u OK, la siguiente.
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onKeyEvent false
                val from = pager.currentPage
                when (e.key) {
                    androidx.compose.ui.input.key.Key.DirectionLeft -> { scope.launch { if (from > 0) pager.animateScrollToPage(from - 1) else progress.snapTo(0f) }; true }
                    androidx.compose.ui.input.key.Key.DirectionRight, androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.Enter ->
                        { scope.launch { if (from < pages.size - 1) pager.animateScrollToPage(from + 1) }; true }
                    else -> false
                }
            }
            .pointerInput(pages.size) {
            detectTapGestures(
                onPress = { paused = true; tryAwaitRelease(); paused = false },
                onTap = { o ->
                    val from = pager.currentPage
                    val back = o.x < size.width * 0.3f
                    scope.launch {
                        // Al soltar, el carrusel se reacomoda solo (y cancelaría el cambio): primero se espera a que termine.
                        kotlinx.coroutines.delay(40)
                        while (pager.isScrollInProgress) kotlinx.coroutines.delay(16)
                        if (back) { if (from > 0) pager.animateScrollToPage(from - 1) else progress.snapTo(0f) }
                        else if (from < pages.size - 1) pager.animateScrollToPage(from + 1)
                    }
                },
            )
        },
    ) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { i ->
            val page = pages[i]
            val color = if (page == Page.TOP && topTint != null) topTint else PAGE_COLORS[i % PAGE_COLORS.size]
            StoryBackground(color, motion.reduce) {
                val current = pager.currentPage == i
                when (page) {
                    Page.INTRO -> IntroPage(name, label, periods.map { it.label }, periodIdx) { periodIdx = it }
                    Page.EMPTY -> EmptyPage(name, label, periods.map { it.label }, periodIdx) { periodIdx = it }
                    Page.EPISODES -> EpisodesPage(result!!, current)
                    Page.TOP -> TopPage(result!!, byId, label, current, onOpen)
                    Page.TOP5 -> Top5Page(result!!, byId, onOpen)
                    Page.GENRE -> GenrePage(result!!)
                    Page.RHYTHM -> RhythmPage(result!!, current)
                    Page.COMPLETED -> CompletedPage(result!!, byId, current)
                    Page.OPINION -> OpinionPage(prods, scored, favs)
                    Page.OUTRO -> OutroPage(name, onBack)
                }
            }
        }
        track?.let { t ->
            Text(
                "♪ ${t.title} — ${t.artist}" + (t.anime?.let { " · opening de $it" } ?: "") + " · Deezer",
                color = Color.White.copy(alpha = 0.7f), fontSize = Letra.Minimo, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
        }
        // Barritas de avance y cerrar.
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = if (anchoTele()) 40.dp else 12.dp, vertical = if (anchoTele()) 20.dp else 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pages.indices.forEach { i ->
                    val fill = when {
                        i < pager.currentPage -> 1f
                        i == pager.currentPage -> if (motion.reduce) 1f else progress.value
                        else -> 0f
                    }
                    Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x55FFFFFF))) {
                        Box(Modifier.fillMaxWidth(fill).height(3.dp).background(Color.White))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tu Recap ✨ · ${if (label == "siempre") "desde siempre" else label}", color = Color.White, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (track != null) {
                    FocoSurface(onClick = { muted = !muted }, shape = Forma.Completa, color = Color(0x33000000), contentColor = Color.White) {
                        androidx.compose.material3.Icon(if (muted) AppIcons.SinSonido else AppIcons.Sonido, contentDescription = if (muted) "Poner la música" else "Callar la música", modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp).size(20.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                }
                FocoSurface(onClick = onBack, shape = Forma.Completa, color = Color(0x33000000), contentColor = Color.White) {
                    androidx.compose.material3.Icon(AppIcons.Cerrar, contentDescription = "Cerrar", modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp).size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun StoryBackground(color: Color, reduce: Boolean, content: @Composable () -> Unit) {
    // El degradé se mueve leyendo el valor solo al dibujar (antes rearmaba toda la historia en cada cuadro). En la tele,
    // quieto: en la TV-Box cualquier animación continua a pantalla completa la pone lenta.
    val quieto = reduce || anchoTele()
    val shift: androidx.compose.runtime.State<Float>? = if (quieto) null else {
        val t = rememberInfiniteTransition(label = "fondo")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "shift")
    }
    val colores = listOf(color, androidx.compose.ui.graphics.lerp(color, Pal.Bg, 0.55f), Pal.Bg)
    Box(
        Modifier.fillMaxSize().drawBehind {
            val s = shift?.value ?: 0.5f
            drawRect(Brush.linearGradient(colores, start = Offset(0f, 300f * s), end = Offset(900f + 400f * s, 2600f)))
        },
    ) {
        Box(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = if (anchoTele()) 56.dp else 28.dp, end = if (anchoTele()) 56.dp else 28.dp, top = 80.dp, bottom = 40.dp),
            contentAlignment = Alignment.CenterStart,
        ) { content() }
    }
}

@Composable
private fun Big(text: String, size: Int = 64) = Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Black, lineHeight = (size * 1.05f).sp)

@Composable
private fun Small(text: String, alpha: Float = 0.85f, size: Int = 18) =
    Text(text, color = Color.White.copy(alpha = alpha), fontSize = size.sp, lineHeight = (size * 1.35f).sp)

/** Número que sube desde 0 cuando la historia aparece. */
@Composable
private fun counted(target: Int, active: Boolean): Int {
    val v by animateIntAsState(if (active) target else 0, tween(if (active) 1400 else 0), label = "num")
    return v
}

@Composable
private fun PeriodChips(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val names = labels.mapIndexed { i, l -> when (i) { 0 -> "Este mes"; 1 -> "Esta temporada"; 2 -> "Este año"; else -> "Desde siempre" } }
    // Dos rieles, con lo elegido más claro: igual que en el resto de la app.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        names.chunked(2).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth().clip(Forma.Completa).background(Pal.SobreImagen).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEachIndexed { c, n ->
                    val i = r * 2 + c
                    FocoSurface(
                        onClick = { onSelect(i) }, shape = Forma.Completa,
                        // Tele: pasar por un período ya lo elige (sin OK).
                        modifier = Modifier.weight(1f).elegirAlEnfocar(i == selected) { onSelect(i) },
                        color = if (i == selected) elegidoFondo() else Color.Transparent,
                        contentColor = Color.White,
                    ) { Text(n, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 11.dp), textAlign = TextAlign.Center, fontSize = Letra.Texto, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun IntroPage(name: String, label: String, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Small("¡Hola, $name! 🍡", size = 20)
        Big(if (label == "siempre") "Tu Recap de siempre ✨" else "Tu Recap de $label ✨", 46)
        Small(if (anchoTele()) "Mira todo el anime que viste. Aprieta → para seguir 👉" else "Mira todo el anime que viste. Toca a la derecha para seguir 👉")
        Spacer(Modifier.height(8.dp))
        PeriodChips(labels, selected, onSelect)
    }
}

@Composable
private fun EmptyPage(name: String, label: String, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Big("🥺", 72)
        Big("Todavía no hay mucho para tu Recap${if (label == "siempre") "" else " de $label"}", 34)
        Small("$name, marca episodios en tus series y vuelve: aquí te espero~")
        PeriodChips(labels, selected, onSelect)
    }
}

@Composable
private fun EpisodesPage(r: Recap.Result, active: Boolean) {
    val n = counted(r.episodes, active)
    val hours = r.minutes / 60
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Small("Viste", size = 24)
        Big("$n", 110)
        Big(if (r.episodes == 1) "episodio" else "episodios", 40)
        Spacer(Modifier.height(8.dp))
        Small("≈ ${if (hours > 0) "$hours h ${r.minutes % 60} min" else "${r.minutes} min"} de anime 🍿", size = 20)
        Small(
            when {
                r.minutes >= 24 * 60 -> "¡Eso es más de un día entero! 😳"
                r.minutes >= 600 -> "¡Toda una maratón! 🏃"
                else -> "¡Nada mal! Vamos por más ✨"
            } + " En ${r.activeDays} ${if (r.activeDays == 1) "día" else "días distintos"}.",
        )
    }
}

@Composable
private fun PCover(p: Production?, modifier: Modifier) {
    val store = LocalGraph.current.store
    val f = p?.let { store.franchise(it.franchiseId) }
    Cover(p?.coverPath ?: f?.coverPath, p?.tint ?: f?.tint, f?.title ?: p?.title ?: "?", modifier, initialsSize = 30)
}

@Composable
private fun TopPage(r: Recap.Result, byId: Map<Long, Production>, label: String, active: Boolean, onOpen: (Long) -> Unit) {
    val (pid, n) = r.top.first()
    val p = byId[pid]
    val f = p?.let { LocalGraph.current.store.franchise(it.franchiseId) }
    val scale by androidx.compose.animation.core.animateFloatAsState(if (active) 1f else 0.85f, tween(700), label = "zoom")
    if (anchoTele()) {
        // Tele: la pantalla es baja y ancha; portada a la izquierda y todo el texto al lado (no se corta «Ver ficha»).
        Row(horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            PCover(p, Modifier.height(340.dp).aspectRatio(0.7f).graphicsLayer { scaleX = scale; scaleY = scale }.clip(Forma.Portada))
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.weight(1f)) {
                Small(if (label == "siempre") "Tu anime de siempre 👑" else "Tu anime de $label 👑", size = 22)
                Text(f?.title ?: p?.title ?: "", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black, lineHeight = 38.sp)
                if (p != null && f != null && p.title != f.title) Small(p.title, size = 15)
                Small("$n episodios · ¡no lo podías soltar! 💖", size = 18)
                if (f != null) FocoSurface(onClick = { onOpen(f.id) }, shape = Forma.Completa, color = Pal.Cristal, contentColor = Color.White) {
                    Text("Ver ficha", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Small(if (label == "siempre") "Tu anime de siempre 👑" else "Tu anime de $label 👑", size = 22)
        PCover(p, Modifier.width(220.dp).aspectRatio(0.7f).graphicsLayer { scaleX = scale; scaleY = scale }.clip(Forma.Portada))
        Text(f?.title ?: p?.title ?: "", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, lineHeight = 32.sp)
        if (p != null && f != null && p.title != f.title) Small(p.title, size = 15)
        Small("$n episodios · ¡no lo podías soltar! 💖", size = 18)
        if (f != null) FocoSurface(onClick = { onOpen(f.id) }, shape = Forma.Completa, color = Pal.Cristal, contentColor = Color.White) {
            Text("Ver ficha", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Top5Page(r: Recap.Result, byId: Map<Long, Production>, onOpen: (Long) -> Unit) {
    val store = LocalGraph.current.store
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Big("Tu top ${minOf(5, r.top.size)} 🏆", 40)
        r.top.take(5).forEachIndexed { i, (pid, n) ->
            val p = byId[pid]
            val f = p?.let { store.franchise(it.franchiseId) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${i + 1}", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(30.dp))
                // En la tele (540 dp de alto) las cinco filas tienen que entrar sin cortarse.
                PCover(p, Modifier.width(if (anchoTele()) 40.dp else 48.dp).height(if (anchoTele()) 54.dp else 66.dp).clip(Forma.Chica))
                Column(Modifier.weight(1f)) {
                    Text(f?.title ?: p?.title ?: "", color = Color.White, fontWeight = FontWeight.Bold, fontSize = Letra.Titulo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // Si la temporada se llama igual que la serie, se dice de cuándo es (antes dos filas iguales: «The
                    // Apothecary Diaries» y «The Apothecary Diaries», sin saber cuál era cuál).
                    val season = p?.title?.takeIf { f != null && it != f.title } ?: p?.season
                    Text(listOfNotNull("$n ep.", season).joinToString(" · "), color = Color.White.copy(alpha = 0.75f), fontSize = Letra.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun GenrePage(r: Recap.Result) {
    val (title, line) = Recap.persona(r.topGenre)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Small("Tu personalidad otaku es…", size = 22)
        Big(title, 42)
        Small(line, size = 20)
        Small("El ${r.genreShare} % de lo que viste fue ${genreEs(r.topGenre)}.", alpha = 0.7f)
    }
}

@Composable
private fun RhythmPage(r: Recap.Result, active: Boolean) {
    val streak = counted(r.longestStreak, active)
    val day = r.favoriteWeekday?.getDisplayName(TextStyle.FULL, ES_CL)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Small("Tu racha más larga", size = 22)
        Big("$streak 🔥", 96)
        Big(if (r.longestStreak == 1) "día" else "días seguidos", 34)
        Spacer(Modifier.height(10.dp))
        Small(Recap.hourLabel(r.favoriteHour) + (r.favoriteHour?.let { " · la mayoría a las $it h" } ?: ""), size = 20)
        if (day != null) Small("Tu día favorito: ${day.replaceFirstChar { it.uppercase() }}" + if (r.favoriteWeekday == DayOfWeek.SATURDAY || r.favoriteWeekday == DayOfWeek.SUNDAY) " 🛋️" else " 📅", size = 20)
    }
}

@Composable
private fun CompletedPage(r: Recap.Result, byId: Map<Long, Production>, active: Boolean) {
    val n = counted(r.completed.size, active)
    if (anchoTele()) {
        // Tele: el número a la izquierda y las portadas a la derecha (en columna no entraban y «¡Otsukare!» tocaba la música).
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Small("Terminaste", size = 22)
                Big("$n 🏁", 90)
                Big(if (r.completed.size == 1) "temporada o película" else "temporadas y películas", 28)
                Small("¡Otsukare! 🙌")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.width(420.dp)) {
                r.completed.take(4).forEach { pid -> PCover(byId[pid], Modifier.weight(1f).aspectRatio(0.7f).clip(Forma.Chica)) }
                repeat((4 - r.completed.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Small("Terminaste", size = 22)
        Big("$n 🏁", 90)
        Big(if (r.completed.size == 1) "temporada o película" else "temporadas y películas", 28)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = if (anchoTele()) 520.dp else 2000.dp)) {
            r.completed.take(4).forEach { pid -> PCover(byId[pid], Modifier.weight(1f).aspectRatio(0.7f).clip(Forma.Chica)) }
            repeat((4 - r.completed.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
        }
        Small("¡Otsukare! 🙌")
    }
}

@Composable
private fun OpinionPage(prods: List<Production>, scored: List<Int>, favs: Int) {
    val store = LocalGraph.current.store
    val best = prods.filter { it.tracking?.score != null }.maxByOrNull { it.tracking!!.score!! }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (scored.isNotEmpty()) {
            Small("Tu nota promedio", size = 22)
            Big("★ ${String.format(ES_CL, "%.1f", scored.average())}", 80)
        }
        if (favs > 0) Small("$favs ${if (favs == 1) "favorito" else "favoritos"} ⭐", size = 22)
        if (best != null) {
            val f = store.franchise(best.franchiseId)
            Small("Tu mejor nota: ${f?.title ?: best.title} (★ ${best.tracking!!.score}) 😭💖", size = 18)
        }
    }
}

@Composable
private fun OutroPage(name: String, onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Big("🍡", 80)
        Big("¡Gracias por ver anime conmigo, $name!", 38)
        Small("Nos vemos en el próximo Recap~ ✨")
        FocoSurface(onClick = onBack, shape = Forma.Completa, color = Color.White, contentColor = Pal.Bg) {
            Text("Volver a la biblioteca", Modifier.padding(horizontal = 18.dp, vertical = 10.dp), fontWeight = FontWeight.Bold)
        }
    }
}
