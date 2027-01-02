package com.mochi.guide.ui

import kotlinx.coroutines.isActive
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.border

import androidx.compose.foundation.layout.fillMaxHeight

import androidx.compose.foundation.layout.aspectRatio

import androidx.compose.ui.input.key.type

import androidx.compose.ui.input.key.key

import androidx.compose.ui.input.key.onPreviewKeyEvent

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.BlurEffect
import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.guide.domain.Franchising
import com.mochi.guide.domain.intentar
import com.mochi.guide.domain.Progress
import com.mochi.guide.domain.SourceMedia
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private const val CAROUSEL_MAX = 6


@Composable
fun HomeScreen(onOpen: (Long) -> Unit, onExplore: () -> Unit, onSettings: () -> Unit, onLibrary: () -> Unit, onPelicula: (String) -> Unit, onNuevos: () -> Unit, onTitulo: (String) -> Unit) {
    val g = LocalGraph.current
    val store = g.store
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Lo que estás viendo, lo último que tocaste primero.
    val watching = store.productions
        .filter { it.tracking?.status == Status.WATCHING || it.tracking?.status == Status.REWATCHING }
        .sortedByDescending { it.tracking!!.updatedAt }
    val carousel = watching.take(CAROUSEL_MAX)
    val inLibrary = store.productions.count { it.tracking != null }
    val pending = store.productions.count { it.tracking?.status == Status.PENDING }

    // 6.0: las sugerencias («Te puede gustar») pasaron a Explorar, como pide el plan: Inicio es «¿qué veo ahora?».

    // «Seguir viendo» del reproductor: se vuelve a leer al volver a la app (por ejemplo, al salir de un video).
    var vuelta by remember { mutableStateOf(0) }
    val ciclo = (context as? androidx.activity.ComponentActivity)?.lifecycle
    DisposableEffect(ciclo) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vuelta++ }
        ciclo?.addObserver(o)
        onDispose { ciclo?.removeObserver(o) }
    }
    val seguir by androidx.compose.runtime.produceState(LoUltimo.seguir, vuelta, Opciones.cambios) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.seguirViendo(context, 12) }
        LoUltimo.seguir = value
    }
    // Avisos de capítulos nuevos dentro de la app (solo los guarda la tele: ahí casi no se ven las notificaciones)
    var avisos by remember { mutableStateOf(LoUltimo.avisos) }
    LaunchedEffect(vuelta, store.productions) { avisos = com.mochi.guide.notif.Avisos.enApp(context); LoUltimo.avisos = avisos }
    // Cartelera y próximos estrenos de Muvix (los mismos del reproductor): primero lo guardado, al instante, y
    // después puesto al día si pasaron 30 min. Sin internet queda lo guardado; si nunca se leyó, la fila no aparece.
    val cines by androidx.compose.runtime.produceState(LoUltimo.cines, vuelta) {
        val io = kotlinx.coroutines.Dispatchers.IO
        value = kotlinx.coroutines.withContext(io) { com.mochi.player.Motor.cartelera(context, false, false) to com.mochi.player.Motor.cartelera(context, true, false) }
        LoUltimo.cines = value
        value = kotlinx.coroutines.withContext(io) { com.mochi.player.Motor.cartelera(context, false, true) to com.mochi.player.Motor.cartelera(context, true, false) }
        LoUltimo.cines = value
    }
    // Capítulos nuevos de AnimeAV1 y tendencias de la semana: primero lo guardado y después al día (20 min y 6 h). Si la red
    // falla queda lo guardado; el motivo se ve al abrir «Capítulos nuevos».
    val nuevos by androidx.compose.runtime.produceState(LoUltimo.nuevos, vuelta) {
        for (red in listOf(false, true)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { intentar { com.mochi.player.Motor.nuevosAv1(context, red, false) } }
            .getOrNull()?.takeIf { it.isNotEmpty() }?.let { value = it; LoUltimo.nuevos = it }
    }
    val tendencias by androidx.compose.runtime.produceState(LoUltimo.tendencias, vuelta) {
        for (red in listOf(false, true)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            intentar { com.mochi.player.Titulos.tendencias(context, false, red) to com.mochi.player.Titulos.tendencias(context, true, red) }
        }.getOrNull()?.takeIf { it.first.isNotEmpty() || it.second.isNotEmpty() }?.let { value = it; LoUltimo.tendencias = it }
    }
    // Tele: sin carrusel (biblioteca vacía), ↓ desde la barra de arriba no tenía adónde ir y el foco quedaba pegado.
    // Ahora baja a lo primero de la pantalla: «Ir a Explorar», o la primera tarjeta de «Seguir viendo» o de la cartelera.
    val primero = remember { androidx.compose.ui.focus.FocusRequester() }
    val bajarSinCarrusel = g.ui.bajarInicio
    LaunchedEffect(bajarSinCarrusel) {
        if (bajarSinCarrusel > 0 && carousel.isEmpty()) runCatching { primero.requestFocus() }
    }
    val primeroEn = when {
        avisos.isNotEmpty() -> "aviso"
        carousel.isEmpty() && store.loaded -> "explorar"
        seguir.isNotEmpty() -> "seguir"
        else -> "cine"
    }
    // Margen a los costados: en la tele, el mismo de la barra de arriba (las teles recortan el borde).
    val tele = anchoTele()
    val margen = margenFicha()
    val lista = androidx.compose.foundation.lazy.rememberLazyListState()
    val arranque = remember { booleanArrayOf(true) }   // la portada pide el foco una sola vez
    LaunchedEffect(lista) {
        androidx.compose.runtime.snapshotFlow { lista.firstVisibleItemIndex > 0 || lista.firstVisibleItemScrollOffset > 120 }
            .collect { g.ui.homeScrolled = it }
    }
    DisposableEffect(Unit) { onDispose { g.ui.homeScrolled = false } }
    // Tele: al subir a la barra desde las filas, Inicio vuelve al principio (no queda cortado a la mitad).
    val subir = g.ui.subirInicio
    // Al volver de una ficha se arma de nuevo: un pedido viejo no la sube (se perdía el lugar donde estabas).
    val subirAntes = remember { subir }
    LaunchedEffect(subir) { if (subir != subirAntes && tele) lista.animateScrollToItem(0) }
    LazyColumn(
        state = lista,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "hero") {
            if (carousel.isNotEmpty()) {
                // Tele: al volver al carrusel con ↑, Inicio sube del todo (se ve el saludo, no queda a medias).
                // Espera un poco y comprueba: el desplazamiento propio del foco la dejaba cortada bajo la barra.
                var enPortada by remember { mutableStateOf(false) }
                Box(Modifier.onFocusChanged {
                    enPortada = it.hasFocus
                    if (it.hasFocus && tele) scope.launch {
                        repeat(3) {
                            kotlinx.coroutines.delay(90)
                            if (!enPortada || (lista.firstVisibleItemIndex == 0 && lista.firstVisibleItemScrollOffset == 0)) return@launch
                            try { lista.animateScrollToItem(0) } catch (e: kotlinx.coroutines.CancellationException) { if (!isActive) throw e }
                        }
                    }
                }) {
                    HeroCarousel(carousel, onOpen, onSettings, arranque)
                }
            } else {
                // Tele: debajo de la barra de arriba (antes el saludo quedaba encima de «Mochi Guide»).
                Column(Modifier.statusBarsPadding().padding(start = margen, end = margen, top = if (tele) 92.dp else 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Greeting(onSettings, Legible(Pal.Text, Pal.Muted, Shadow(Color.Transparent)))
                    if (store.loaded) {
                        EmptyNote(
                            title = "¿Todavía nada en tu lista?",
                            body = if (tele) "Busca un anime en Explorar y marca la temporada que estés viendo. Aquí vas a tener tus series a un OK de distancia"
                            else "Busca un anime en Explorar y marca la temporada que estés viendo. Aquí vas a tener tus series para seguir con un deslizón.",
                            action = { PrimaryButton("Ir a Explorar", AppIcons.Explore, onExplore, Modifier.focusRequester(primero)) },
                        )
                    }
                }
            }
        }
        avisos.forEachIndexed { n, av ->
            item(key = "aviso-${av.clave}") {
                GlassCard(Modifier.padding(horizontal = margen).fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (av.enlace.isNotEmpty()) "¡Ya puedes ver el ep. ${av.episodio} de ${av.titulo}!" else "¡Salió el ep. ${av.episodio} de ${av.titulo}!",
                            style = MaterialTheme.typography.titleMedium)
                        Text(av.detalle, color = Pal.Muted, fontSize = Letra.Detalle)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val quitar = { com.mochi.guide.notif.Avisos.quitarEnApp(context, av.clave); avisos = avisos.filter { it.clave != av.clave }; LoUltimo.avisos = avisos }
                            val foco = if (primeroEn == "aviso" && n == 0) Modifier.focusRequester(primero) else Modifier
                            if (av.enlace.isNotEmpty()) PrimaryButton("Ver ahora", AppIcons.Play, onClick = {
                                quitar(); context.startActivity(com.mochi.player.Motor.verAhora(context, av.enlace, 0))
                            }, modifier = foco)
                            else PrimaryButton("Ver ficha", AppIcons.Play, onClick = { quitar(); onOpen(av.franquicia) }, modifier = foco)
                            GhostButton("Listo", null, onClick = quitar)
                        }
                    }
                }
            }
        }
        // Mochi Play: lo que dejaste a medias en el reproductor (no solo anime). Tocar sigue donde quedaste.
        if (seguir.isNotEmpty()) {
            item(key = "seguir-title") { SectionTitle("Seguir viendo", Modifier.padding(horizontal = margen)) }
            item(key = "seguir") {
                // Lo recién visto pasa a ser el primero: la fila vuelve al comienzo para que se vea (si nada cambió, queda donde estaba).
                val fila = androidx.compose.foundation.lazy.rememberLazyListState()
                val primera = seguir.first().id
                var antes by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(primera) }
                val memoria = rememberMemoriaFila()
                LaunchedEffect(primera) { if (antes != primera) { antes = primera; memoria.ultimo = null; fila.scrollToItem(0) } }
                LazyRow(Modifier.entraDondeEstaba(memoria, primera).quedaEnLaFila(), state = fila, contentPadding = PaddingValues(horizontal = margen, vertical = if (tele) 10.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(entreTarjetas())) {
                    items(seguir, key = { it.id }) { r -> Box(Modifier.enFila(memoria, r.id).appear(seguir.indexOf(r))) { SeguirCard(r, if (primeroEn == "seguir" && seguir.indexOf(r) == 0) Modifier.focusRequester(primero) else Modifier) { com.mochi.player.Motor.abrirReciente(context, r.id) } } }
                }
            }
        }
        // Lo último que salió, hacia abajo y con su hora. La lista completa es su propia pantalla.
        if (nuevos.isNotEmpty()) {
            item(key = "nuevos-title") { SectionTitle("Capítulos nuevos", Modifier.padding(horizontal = margen), action = "AnimeAV1 ›", onAction = onNuevos) }
            item(key = "nuevos") { NuevosCard(nuevos.take(3), Modifier.padding(horizontal = margen).recordarFoco("nuevos"), onNuevos) }
        }
        listOf("Hoy en cines" to cines.first, "Próximos estrenos" to cines.second).forEach { (titulo, pelis) ->
            if (pelis.isNotEmpty()) {
                item(key = "cine-t-$titulo") {
                    Column(Modifier.padding(horizontal = margen)) {
                        Text("Muvix", color = Pal.Muted, fontSize = Letra.Detalle)
                        Text(titulo, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                item(key = "cine-$titulo") {
                    val memoria = rememberMemoriaFila()
                    LazyRow(Modifier.entraDondeEstaba(memoria, pelis.first().clave).quedaEnLaFila(), contentPadding = PaddingValues(horizontal = margen, vertical = if (tele) 10.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(entreTarjetas())) {
                        items(pelis, key = { it.clave }) { m -> Box(Modifier.enFila(memoria, m.clave).recordarFoco("cine-${m.clave}").appear(pelis.indexOf(m))) { PeliculaCard(m, if (primeroEn == "cine" && pelis === cines.first && pelis.indexOf(m) == 0) Modifier.focusRequester(primero) else Modifier) { onPelicula(m.clave) } } }
                    }
                }
            }
        }
        // Tendencias de la semana (TMDB), como en la portada anterior del reproductor: abren su ficha.
        listOf("Películas en tendencia" to tendencias.first, "Series en tendencia" to tendencias.second).forEach { (titulo, lista) ->
            if (lista.isNotEmpty()) {
                item(key = "tend-t-$titulo") {
                    Column(Modifier.padding(horizontal = margen)) {
                        Text("Esta semana", color = Pal.Muted, fontSize = Letra.Detalle)
                        Text(titulo, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                item(key = "tend-$titulo") {
                    val memoria = rememberMemoriaFila()
                    LazyRow(Modifier.entraDondeEstaba(memoria, lista.first().clave).quedaEnLaFila(), contentPadding = PaddingValues(horizontal = margen, vertical = if (tele) 10.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(entreTarjetas())) {
                        items(lista, key = { it.clave }) { x ->
                            Box(Modifier.enFila(memoria, x.clave).recordarFoco("t${x.clave}").appear(lista.indexOf(x))) {
                                Caratula(x.imagen, x.nombre, listOfNotNull(x.anio.takeIf { it > 0 }?.toString(), x.nota.takeIf { it > 0 }?.let { "★ " + String.format(java.util.Locale.ROOT, "%.1f", it) }).joinToString(" · "), onLargo = { Opciones.abrir(Sobre.Titulo(x) { onTitulo(x.clave) }) }) { onTitulo(x.clave) }
                            }
                        }
                    }
                }
            }
        }
        if (inLibrary > 0) {
            item(key = "library") {
                GlassCard(Modifier.padding(horizontal = margen).fillMaxWidth(), onClick = onLibrary) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Tu biblioteca", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (pending == 0) "$inLibrary producciones" else "$inLibrary producciones · $pending pendientes",
                                color = Pal.Muted, fontSize = Letra.Detalle,
                            )
                        }
                        Icon(AppIcons.Library, contentDescription = null, tint = Pal.Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun Greeting(onSettings: () -> Unit, legible: Legible) {
    val today = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-CL")))
        .replaceFirstChar { it.uppercase() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(today, style = letra(color = legible.muted, fontSize = Letra.Detalle, shadow = legible.shadow))
            val prefs = LocalGraph.current.prefs
            val now = java.time.LocalDateTime.now()
            val hello = com.mochi.guide.domain.Kawaii.greeting(prefs.userName, now.hour, now.dayOfYear)
            // Con su emoji en la misma línea: si el nombre es largo se achica y, si aún no cabe, pasa a dos.
            androidx.compose.foundation.text.BasicText(
                hello.title, style = MaterialTheme.typography.headlineMedium.copy(color = legible.text, shadow = legible.shadow), maxLines = if (hello.title.length > 26) 2 else 1, overflow = TextOverflow.Ellipsis,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = Letra.Seccion, maxFontSize = Letra.Pantalla),
            )
            Text(hello.subtitle, style = letra(color = legible.muted, fontSize = Letra.Detalle, shadow = legible.shadow), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        // En la tele Ajustes está en la barra de arriba.
        if (!anchoTele()) Box(
            // Botón de vidrio (antes, lila relleno).
            modifier = Modifier.size(48.dp).clip(CircleShape).background(Pal.SobreImagen)
                .clickable(onClick = onSettings),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Settings, contentDescription = "Ajustes", tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * Carrusel a pantalla completa con lo que estás viendo (hasta 6). La portada se mueve despacio (efecto Ken Burns),
 * se desliza con parallax entre series y se funde hacia abajo con el fondo. El fondo de la app toma su color.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeroCarousel(items: List<Production>, onOpen: (Long) -> Unit, onSettings: () -> Unit, arranque: BooleanArray) {
    val g = LocalGraph.current
    val motion = LocalMotion.current
    val pager = rememberPagerState(pageCount = { items.size })
    LaunchedEffect(pager.currentPage, items) {
        val p = items.getOrNull(pager.currentPage)
        g.ui.homeTint = p?.let { it.tint ?: g.store.franchise(it.franchiseId)?.tint }
    }
    DisposableEffect(Unit) { onDispose { g.ui.homeTint = null } }
    // 600 dp en el teléfono; en la tele (540 dp de alto) no más del 80 % de la pantalla, para que se vean los botones.
    val heroH = altoPortada(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp)
    val heroScope = rememberCoroutineScope()
    // Tele: el foco arranca en «Ficha» de la serie visible y la acompaña al pasar con ← →
    // (si no, quedaba en el botón de la serie anterior, fuera de la pantalla).
    val tele = anchoTele()
    val fichas = remember(items.size) { List(items.size) { androidx.compose.ui.focus.FocusRequester() } }
    fun enfocar(i: Int) { runCatching { fichas[i].requestFocus() } }
    // Qué botón de la serie visible tiene el foco (lo avisa HeroPage): ← → pasan de serie solo desde los bordes.
    var botonPrimero by remember { mutableStateOf(true) }
    var botonUltimo by remember { mutableStateOf(true) }
    var conFoco by remember { mutableStateOf(-1) }
    // Solo al abrir Inicio: al subir por las filas la portada se arma de nuevo, y pedir el foco ahí se saltaba «Seguir viendo».
    LaunchedEffect(Unit) { if (tele && arranque[0]) { arranque[0] = false; kotlinx.coroutines.delay(350); enfocar(pager.currentPage) } }
    // ↓ u OK desde la barra de arriba: el foco baja a «Ficha» de la serie visible.
    val bajar = g.ui.bajarInicio
    val bajarAntes = remember { bajar }
    LaunchedEffect(bajar) { if (bajar != bajarAntes && tele) enfocar(pager.currentPage) }
    Box(
        Modifier.fillMaxWidth().height(heroH.dp).onPreviewKeyEvent { e ->
            // Control remoto: ← → pasan de serie. En la primera y en la última se queda ahí: antes el foco se escapaba a la barra de arriba.
            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val p = pager.currentPage
            when (e.key) {
                // Con «Marcar ep. N visto» a la izquierda de «Ficha», ← → se mueven entre los botones; solo desde el último
                // (→) o el primero (←) pasan de serie. Antes → desde «Marcar» cambiaba de serie y «Ficha» quedaba inalcanzable.
                androidx.compose.ui.input.key.Key.DirectionRight -> if (botonUltimo) { if (p < items.size - 1) heroScope.launch { pager.animateScrollToPage(p + 1); enfocar(p + 1) }; true } else false
                androidx.compose.ui.input.key.Key.DirectionLeft -> if (botonPrimero) { if (p > 0) heroScope.launch { pager.animateScrollToPage(p - 1); enfocar(p - 1) }; true } else false
                else -> false
            }
        },
    ) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            // Tele: los botones de las series de al lado, que no se ven, no reciben el foco. Con ↓ el control se iba a la
            // «Ficha» de la siguiente y la portada cambiaba sola. La que ya lo tiene lo conserva mientras se desliza.
            Box(
                if (!tele) Modifier else Modifier
                    .onFocusChanged { if (it.hasFocus) conFoco = page }
                    .focusProperties { canFocus = page == pager.currentPage || page == conFoco },
            ) {
                HeroPage(items[page], { (pager.currentPage - page) + pager.currentPageOffsetFraction }, onOpen, fichas.getOrNull(page)) { primero, ultimo ->
                    if (page == pager.currentPage) { botonPrimero = primero; botonUltimo = ultimo }
                }
            }
        }
        // En la tele el saludo va debajo de la barra de arriba.
        Box(Modifier.statusBarsPadding().padding(start = margenFicha(), end = 20.dp, top = if (anchoTele()) 92.dp else 12.dp, bottom = 12.dp)) {
            Greeting(onSettings, sobreOscuro())
        }
        if (items.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items.indices.forEach { i ->
                    val selected = i == pager.currentPage
                    Box(
                        Modifier
                            .animateContentSize(motion.bouncy())
                            .height(6.dp)
                            .width(if (selected) 22.dp else 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (selected) Pal.Text else Pal.Text.copy(alpha = 0.35f))
                    )
                }
            }
        }
    }
}

private fun altoPortada(pantalla: Int) = minOf(600, (pantalla * 0.8f).toInt())

/** Qué parte del alto de la portada ocupa la imagen horizontal en la tele. */
private const val ALTO_FONDO = 0.92f

/** Cuánto se está deslizando (0 = página quieta, 1 = a mitad de camino entre dos). */
private fun swipeAmount(off: Float): Float = (abs(off - Math.round(off)) * 4f).coerceIn(0f, 1f)

@Composable
private fun HeroPage(
    p: Production, pageOffset: () -> Float, onOpen: (Long) -> Unit, fichaFoco: androidx.compose.ui.focus.FocusRequester? = null,
    /** Tele: avisa qué botón tiene el foco (¿es el primero? ¿es el último?) para que ← → pasen de serie solo en los bordes. */
    onFocoBoton: (primero: Boolean, ultimo: Boolean) -> Unit = { _, _ -> },
) {
    val tele = anchoTele()
    val g = LocalGraph.current
    val f = g.store.franchise(p.franchiseId) ?: return
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val t = p.tracking
    val total = p.totalEpisodes
    val ep = t?.episode ?: 0
    val cover = p.coverPath ?: f.coverPath
    // Abajo la portada se funde con el fondo oscuro de la app: ahí el texto va siempre claro con sombra, aunque la
    // portada sea clara (si no, quedaba gris oscuro sobre oscuro).
    val onFade = sobreOscuro()
    val density = LocalDensity.current
    val shift = with(density) { 22.dp.toPx() }
    // Desenfoque al deslizar entre series (Android 12+): nítido en reposo, borroso en movimiento.
    val maxBlur = with(density) { (if (motion.reduce) 0f else g.prefs.effectiveBlur).dp.toPx() }
    val feather = with(density) { 96.dp.toPx() }
    val wide = anchoTele()
    val ambientBlur = with(density) { 28.dp.toPx() }

    // Tele: la horizontal oficial de fondo. La vertical difuminada solo queda si la obra no tiene horizontal.
    val pantalla = androidx.compose.ui.platform.LocalConfiguration.current
    // Ocupa desde donde eligió Nacho hasta la derecha y se funde hacia la izquierda, donde va el texto.
    val fondo = rememberFondoTele(
        p.anilistId, pantalla.screenWidthDp * (1f - MedidasTele.IMAGEN_DESDE) / (altoPortada(pantalla.screenHeightDp) * ALTO_FONDO),
        suave = MedidasTele.IMAGEN_SUAVE / (1f - MedidasTele.IMAGEN_DESDE),
    )

    // La portada «respira»: un acercamiento y desplazamiento muy lento, de ida y vuelta. En la tele NO: cada cuadro
    // volvía a desenfocar la imagen a pantalla completa y la TV-Box (2 GB) dibujaba a ~8 cuadros por segundo, con el
    // control trabado. Quieta se ve igual y se dibuja una sola vez.
    val k = if (wide) 0.5f else {
        val breathe = rememberInfiniteTransition(label = "kenburns")
        val anim by breathe.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(if (motion.reduce) 1 else (16000 / motion.speed).toInt(), easing = LinearEasing), RepeatMode.Reverse),
            label = "k",
        )
        anim
    }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                // Borde suave del lado que toca a la otra serie: no queda una línea dura en medio.
                val off = pageOffset()
                val w = feather * swipeAmount(off)
                if (w > 1f) {
                    val edge = w / size.width
                    val brush = if (off > 0f) {
                        Brush.horizontalGradient(0f to Color.Black, (1f - edge) to Color.Black, 1f to Color.Transparent)
                    } else {
                        Brush.horizontalGradient(0f to Color.Transparent, edge to Color.Black, 1f to Color.Black)
                    }
                    drawRect(brush, blendMode = BlendMode.DstIn)
                }
            }
            // En la tele la serie se abre con el botón «Ficha» (si no, el fondo entero tomaría el foco).
            .then(if (tele) Modifier else Modifier.combinedClickable(onLongClickLabel = OPCIONES, onLongClick = { Opciones.abrir(Sobre.Obra(p.id)) }) { onOpen(f.id) }),
    ) {
        Cover(
            cover, p.tint ?: f.tint, f.title,
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val off = pageOffset()
                    val kk = if (motion.reduce) 0.5f else k
                    // Parallax: la imagen se queda un poco atrás mientras deslizás.
                    translationX = off * size.width * 0.45f + (kk - 0.5f) * shift * 2
                    translationY = (0.5f - kk) * shift
                    val s = 1.08f + 0.07f * kk
                    scaleX = s
                    scaleY = s
                    alpha = 1f - fondo.visible
                    compositingStrategy = CompositingStrategy.Offscreen
                    val b = if (wide) maxOf(ambientBlur, maxBlur * swipeAmount(off)) else maxBlur * swipeAmount(off)
                    renderEffect = if (b >= 1f && Build.VERSION.SDK_INT >= 31) BlurEffect(b, b, TileMode.Clamp) else null
                }
                .drawWithContent {
                    drawContent()
                    // La imagen está agrandada (Ken Burns, hasta 1,15×) y desplazada: si el fundido terminara en el borde
                    // de la imagen, quedaría fuera del carrusel y se vería una línea dura. Termina antes (86 %).
                    drawRect(
                        Brush.verticalGradient(0f to Color.Black, 0.5f to Color.Black, 0.72f to Color.Black.copy(alpha = 0.45f), 0.86f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                },
            initialsSize = 120,
        )
        if (wide) {
            FondoPanoramico(
                fondo,
                Modifier.align(Alignment.TopEnd).fillMaxWidth(1f - MedidasTele.IMAGEN_DESDE).fillMaxHeight(ALTO_FONDO).graphicsLayer {
                    val off = pageOffset()
                    val kk = if (motion.reduce) 0.5f else k
                    translationX = off * size.width * 0.45f
                    val s = 1.02f + 0.04f * kk
                    scaleX = s
                    scaleY = s
                },
            )
        }
        // Tele: todo en proporción al ancho (32", 55" o 70": a 1080p el diseño es el mismo, solo más grande).
        val anchoPantalla = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
        // Temporada, episodio, progreso y próximo episodio. Teléfono: debajo del logo. Tele: al centro de la pantalla.
        val datos: @Composable () -> Unit = {
            val dt = onFade
                Text(
                    p.title,
                    style = letra(color = dt.text, fontSize = Letra.Texto, fontWeight = FontWeight.SemiBold, shadow = dt.shadow),
                    maxLines = if (wide) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
                // Temporada que todavía no se estrena: nada de «Vas en el episodio 0»; se dice cuándo empieza.
                val sinEstrenar = p.airingStatus == "NOT_YET_RELEASED" && ep == 0
                if (!sinEstrenar) Text(
                    when {
                        total != null && total > ep -> "Episodio $ep de $total · te quedan ${total - ep}"
                        total != null -> "Episodio $ep de $total"
                        else -> "Vas en el episodio $ep"
                    },
                    style = letra(color = dt.muted, fontSize = Letra.Detalle, shadow = dt.shadow),
                )
                if (!sinEstrenar) Progress.fraction(t, total)?.let { ProgressLine(it, Modifier.width(220.dp), height = if (wide) 6.dp else 5.dp, color = if (wide) Pal.Sakura else f.titleColorOrDefault()) }
                if (p.airingStatus == "NOT_YET_RELEASED" && p.nextAiringAt == null) {
                    Text(
                        "Todavía no sale… ¡paciencia!" + (p.season ?: p.startDate?.take(4))?.let { " · $it" }.orEmpty(),
                        style = letra(color = dt.muted, fontSize = Letra.Detalle, shadow = dt.shadow),
                    )
                }
                p.nextAiringAt?.let { at ->
                    Text(
                        when {
                            // Marcado más allá de lo estrenado (un toque de más, por ejemplo): se avisa, no se corrige solo.
                            sinEstrenar -> "Se estrena el ${chileTime(at)}" + (total?.let { " · $it episodios" }).orEmpty()
                            p.nextEpisode?.let { ep >= it } == true -> "Ojo: marcaste el ep. $ep, pero el ep. ${p.nextEpisode} sale el ${chileTime(at)}"
                            p.nextEpisode?.let { ep + 1 >= it } == true -> "¡Estás al día! El ep. ${p.nextEpisode} sale el ${chileTime(at)}"
                            else -> "Próximo: ep. ${p.nextEpisode ?: "?"} · ${chileTime(at)}"
                        },
                        style = letra(color = dt.muted, fontSize = Letra.Detalle, shadow = dt.shadow),
                    )
                }
        }
        // Sombra suave solo arriba (barra de estado y saludo); abajo no hay franja: el texto se adapta a la imagen.
        Box(Modifier.fillMaxWidth().height(if (wide) 300.dp else 220.dp).background(Brush.verticalGradient(0f to Pal.Velo, 0.6f to Pal.SobreImagen, 1f to Color.Transparent)))
        if (wide) {
            // Tele: la portada es vertical y la pantalla apaisada. En vez de estirarla y recortarla, va completa a la
            // derecha (sin recorte) y encima de la sombra de arriba, que la oscurecía; el texto queda a la izquierda.
            Cover(
                cover, p.tint ?: f.tint, f.title,
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 56.dp, top = 120.dp, bottom = 48.dp)
                    .fillMaxHeight()
                    .aspectRatio(2f / 3f)
                    .graphicsLayer {
                        val off = pageOffset()
                        translationX = off * size.width * 0.6f
                        alpha = 1f - abs(off).coerceIn(0f, 1f) * 0.7f
                    }
                    .clip(Forma.Tarjeta)
                    .border(1.dp, Pal.Linea, Forma.Tarjeta),
                initialsSize = 72,
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                // En la tele el texto no pasa por debajo de la portada de la derecha.
                .padding(start = margenFicha(), end = if (wide) (anchoPantalla * 0.33f).dp else 20.dp, bottom = 30.dp)
                .graphicsLayer {
                    val off = pageOffset()
                    translationX = off * size.width * 0.25f
                    alpha = 1f - abs(off).coerceIn(0f, 1f) * 0.8f
                    val b = maxBlur * 0.4f * swipeAmount(off)
                    renderEffect = if (b >= 1f && Build.VERSION.SDK_INT >= 31) BlurEffect(b, b, TileMode.Decal) else null
                },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Continuar viendo",
                style = letra(color = onFade.text, fontSize = Letra.Minimo, fontWeight = FontWeight.SemiBold, shadow = onFade.shadow),
            )
            // Botones: «Marcar visto», «Dejar en…» y «Ficha».
            val botones: @Composable () -> Unit = {
                // No se ofrece marcar un episodio que todavía no se estrenó (ya estás al día).
                val notOut = (p.nextAiringAt != null && p.nextEpisode?.let { ep + 1 >= it } == true) ||
                    (p.airingStatus == "NOT_YET_RELEASED" && p.nextAiringAt == null)
                val hayMarcar = (total == null || ep < total) && !notOut
                val airedAntes = p.nextEpisode?.minus(1)
                val hayDejar = p.nextAiringAt != null && airedAntes != null && ep > airedAntes
                if (hayMarcar) {
                    PrimaryButton("Marcar ep. ${ep + 1} visto", AppIcons.Check, modifier = Modifier.onFocusChanged { if (it.hasFocus) onFocoBoton(true, false) }, onClick = {
                        scope.conDeshacer(g.biblioteca, "Marcaste el ep. ${ep + 1}") { marcar(p.id, ep + 1) }
                    })
                }
                val aired = p.nextEpisode?.minus(1)
                if (p.nextAiringAt != null && aired != null && ep > aired) {
                    GhostButton("Dejar en ep. $aired", null, modifier = Modifier.onFocusChanged { if (it.hasFocus) onFocoBoton(!hayMarcar, false) }, onClick = {
                        scope.conDeshacer(g.biblioteca, "Quedaste en el ep. $aired") { corregir(p.id, aired) }
                    })
                }
                GhostButton("Ficha", null, onClick = { g.ui.produccionPedida = p.id; onOpen(f.id) },
                    modifier = (fichaFoco?.let { Modifier.focusRequester(it) } ?: Modifier).onFocusChanged { if (it.hasFocus) onFocoBoton(!hayMarcar && !hayDejar, true) })
            }
            TitleLogo(f, maxHeight = 96.dp, fontSize = 30, modifier = if (wide) Modifier.widthIn(max = (anchoPantalla * 0.4f).dp) else Modifier)
            if (wide) {
                // Tele (pedido de Nacho): los datos de la temporada debajo del logo, sin tarjeta (abajo el fondo ya es oscuro y
                // parejo), y los botones a su derecha. Aprovecha el ancho sin tapar la imagen.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Column(Modifier.widthIn(max = (anchoPantalla * 0.3f).dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { datos() }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { botones() }
                }
            } else {
                datos()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) { botones() }
            }
        }
    }
}

/** Una sugerencia (todavía no está en tu catálogo). */
@Composable
fun RecCard(m: SourceMedia, onClick: () -> Unit) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        Modifier.width(126.dp).tarjetaClic(source, Forma.Portada, { Opciones.abrir(Sobre.Fuente(m, onClick)) }, onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RemoteCover(m.coverUrl, Franchising.parseColor(m.coverColor), m.displayTitle, Modifier.fillMaxWidth().height(172.dp).anilloPortada(source, Forma.Portada).clip(Forma.Portada))
        Text(m.displayTitle, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(Franchising.kindOf(m.format).label, m.startYear?.toString()).joinToString(" · "),
            fontSize = Letra.Detalle, color = Pal.Muted,
        )
    }
}

/** Las últimas fotos leídas: al deslizar la fila no se vuelve al disco. */
private val FOTOS = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(8)

/** Una tarjeta de «Seguir viendo»: imagen del capítulo, nombre y cuánto falta. Misma forma que las demás de Inicio. */
@Composable
private fun SeguirCard(r: com.mochi.player.Motor.Reciente, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier.width(if (anchoTele()) MedidasTele.Video else 220.dp).tarjetaClic(source, Forma.Portada, { Opciones.abrir(Sobre.Video(r.id)) }, onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.anilloPortada(source, Forma.Portada).clip(Forma.Portada)) {
            val context = LocalContext.current
            // Sin portada: la foto de dónde quedó, la misma que se ve en Videos.
            val foto by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(FOTOS[r.id + r.posMs], r.id, r.posMs) {
                if (r.imagen == null && value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.fotoDe(context, r.id) }?.asImageBitmap()?.also { FOTOS.put(r.id + r.posMs, it) }
            }
            RemoteCover(r.imagen, null, r.titulo, Modifier.fillMaxWidth().height(if (anchoTele()) 131.dp else 124.dp))
            foto?.let { androidx.compose.foundation.Image(it, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize()) }
            if (r.durMs > 0 && r.posMs > 0) ProgressLine((r.posMs.toFloat() / r.durMs).coerceIn(0f, 1f), Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp), height = 4.dp)
        }
        Text(r.titulo, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val falta = if (r.durMs > r.posMs) (r.durMs - r.posMs) / 60000 else 0
        Text(if (r.siguiente) "Capítulo siguiente" else if (falta > 0) "Quedan $falta min" else "Seguir", fontSize = Letra.Detalle, color = Pal.Muted)
    }
}

/**
 * Lo último que mostró Inicio. Al volver de una ficha las filas ya están: si llegaran un momento después, la lista
 * sería más corta al armarse y no podría quedar donde estaba. Enseguida se vuelve a leer lo de verdad.
 */
private object LoUltimo {
    var seguir = emptyList<com.mochi.player.Motor.Reciente>()
    var avisos = emptyList<com.mochi.guide.domain.AvisoEnApp>()
    var cines = emptyList<com.mochi.player.Motor.Pelicula>() to emptyList<com.mochi.player.Motor.Pelicula>()
    var nuevos = emptyList<com.mochi.player.Motor.NuevoAv1>()
    var tendencias = emptyList<com.mochi.player.Titulos.Titulo>() to emptyList<com.mochi.player.Titulos.Titulo>()
}

/** Una película de la cartelera: misma forma que las sugerencias. Tocar abre sus horarios. */
@Composable
internal fun PeliculaCard(m: com.mochi.player.Motor.Pelicula, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Caratula(m.imagen, m.titulo, when { m.fecha != null -> "Estreno ${m.fecha}"; m.preventa -> "Preventa"; else -> "En cines" }, modifier, { Opciones.abrir(Sobre.Otro(m.titulo, listOf(Accion("Ver ficha y horarios", AppIcons.Cine, hacer = onClick)))) }, onClick)

/** Una carátula de las filas de Inicio: imagen, nombre y un detalle. */
@Composable
private fun Caratula(imagen: String?, titulo: String, detalle: String, modifier: Modifier = Modifier, onLargo: (() -> Unit)? = null, onClick: () -> Unit) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier.width(126.dp).tarjetaClic(source, Forma.Portada, onLargo, onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RemoteCover(imagen, null, titulo, Modifier.fillMaxWidth().height(172.dp).anilloPortada(source, Forma.Portada).clip(Forma.Portada))
        Text(titulo, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detalle.isNotEmpty()) Text(detalle, fontSize = Letra.Detalle, color = Pal.Muted, maxLines = 1)
    }
}
