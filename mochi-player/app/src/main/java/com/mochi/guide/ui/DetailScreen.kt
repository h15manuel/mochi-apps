package com.mochi.guide.ui

import androidx.compose.foundation.border

import androidx.compose.foundation.layout.fillMaxHeight

import androidx.compose.foundation.layout.aspectRatio

import androidx.compose.foundation.layout.widthIn

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.domain.SePuedeVer
import com.mochi.guide.data.Episode
import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import com.mochi.guide.domain.Progress
import com.mochi.guide.domain.intentar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** Qué imagen se está eligiendo con el selector de fotos. */
private sealed interface PickTarget {
    data object FranchiseCover : PickTarget
    data object Logo : PickTarget
    data class ProductionCover(val id: Long) : PickTarget
}

/**
 * Tele: cuánto se ve la cabecera según lo que bajó (0 = arriba, 1 = ya salió). La cabecera sube junto con la lista y se
 * apaga recién al irse: antes se borraba al principio y quedaba media pantalla vacía.
 */
internal fun cabeceraVisible(p: Float): Float = 1f - ((p - 0.55f) / 0.35f).coerceIn(0f, 1f)

/** Alto de la portada de la ficha: 380 dp en el teléfono; en la tele (pantalla baja) como mucho media pantalla. */
@Composable
private fun heroDp(): Int {
    val c = androidx.compose.ui.platform.LocalConfiguration.current
    // Tele: la cabecera ocupa casi toda la pantalla (lleva título, sinopsis, progreso y botones al lado de la portada).
    return if (c.screenWidthDp >= 840) (c.screenHeightDp * 0.92f).toInt() else minOf(380, (c.screenHeightDp * 0.5f).toInt())
}

@Composable
fun DetailScreen(franchiseId: Long, onBack: () -> Unit, onOpenOther: (Long) -> Unit = {}) {
    val g = LocalGraph.current
    val store = g.store
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val f = store.franchise(franchiseId)
    if (f == null) {
        LaunchedEffect(franchiseId) { if (store.loaded) onBack() }
        return
    }
    LaunchedEffect(franchiseId) {
        intentar { g.sync.sinopsisFranquicia(f) }
        // Portadas de sus temporadas, películas y OVAs: se bajan recién ahora (no al importar), en segundo plano.
        g.sync.portadasDeFicha(franchiseId)
        // Sinopsis de cada temporada en español desde que abrís la ficha (antes, solo al abrir la temporada).
        intentar { g.sync.sinopsisTemporadas(franchiseId) }
    }
    val prods = store.productionsOf(franchiseId)
    val summary = Progress.summary(prods.filter { it.kind != Kind.OTHER })
    val accent = f.titleColorOrDefault()
    // Solo las pestañas que tienen algo.
    val kinds = Kind.entries.filter { k -> prods.any { it.kind == k } }
    var tabChoice by rememberSaveable(franchiseId) { mutableStateOf<Kind?>(null) }
    val tab = tabChoice?.takeIf { it in kinds } ?: kinds.firstOrNull() ?: Kind.SEASON
    var editing by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var addingProduction by remember { mutableStateOf(false) }
    var expandedId by rememberSaveable(franchiseId) { mutableStateOf<Long?>(null) }
    // Tele: al abrir o cerrar una temporada la fila se rearma; el foco vuelve a su cabecera.
    val cabeceras = remember(franchiseId) { HashMap<Long, androidx.compose.ui.focus.FocusRequester>() }
    var focoPendiente by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(expandedId, focoPendiente) {
        val id = focoPendiente ?: return@LaunchedEffect
        kotlinx.coroutines.delay(150)
        // La fila puede tardar en armarse: se insiste un poco antes de soltar.
        for (i in 0 until 12) {
            if (runCatching { cabeceras.getValue(id).requestFocus(androidx.compose.ui.focus.FocusDirection.Enter) }.getOrDefault(false)) break
            kotlinx.coroutines.delay(100)
        }
        focoPendiente = null
    }
    var target by remember { mutableStateOf<PickTarget>(PickTarget.FranchiseCover) }
    val list = rememberLazyListState()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val t = target
            scope.launch {
                when (t) {
                    PickTarget.FranchiseCover -> {
                        val r = g.covers.importCover(uri, "mf$franchiseId")
                        if (r == null) toast(context, "No pude leer esa imagen") else {
                            val old = f.coverPath
                            store.write { it.setCover(franchiseId, r.path, r.tint, r.titleColor) }
                            if (old != null && old != r.path) File(old).delete()
                        }
                    }
                    PickTarget.Logo -> {
                        val path = g.covers.importLogo(uri, "mf$franchiseId")
                        if (path == null) toast(context, "No pude leer esa imagen") else {
                            val old = f.logoPath
                            store.write { it.setLogo(franchiseId, path) }
                            if (old != null && old != path) File(old).delete()
                        }
                    }
                    is PickTarget.ProductionCover -> {
                        // «m» de «a mano»: el recorte de espacio nunca borra estas (solo las bajadas, «p<id de AniList>-»).
                        val r = g.covers.importCover(uri, "m${t.id}")
                        if (r == null) toast(context, "No pude leer esa imagen") else {
                            val old = store.productions.firstOrNull { it.id == t.id }?.coverPath
                            store.write { it.setProductionCover(t.id, r.path, r.tint) }
                            if (old != null && old != r.path) File(old).delete()
                        }
                    }
                }
            }
        }
    }
    val pick: (PickTarget) -> Unit = { t ->
        target = t
        abrirSelector(context) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
    val refresh: () -> Unit = {
        scope.launch {
            try {
                g.sync.refresh(franchiseId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, e.message ?: "No se pudo actualizar")
            }
        }
    }
    // Si viene de AniList y pasaron más de 12 horas, se actualiza sola al abrir (agrega temporadas nuevas).
    LaunchedEffect(franchiseId) {
        val last = f.syncedAt ?: 0L
        if (f.anilistId != null && System.currentTimeMillis() - last > 12 * 60 * 60 * 1000L) {
            intentar { g.sync.refresh(franchiseId) }
        }
    }
    // Puntuación, estudio y clasificación de MyAnimeList (si hay client ID), sin bloquear la pantalla.
    LaunchedEffect(franchiseId) { intentar { g.sync.enrichFromMal(franchiseId) } }
    val collapsed by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val wideCols = anchoTele()
    // Tele: la ficha tiene dos posiciones, la cabecera entera o las temporadas desde arriba. El control pasa de una a otra y
    // la pantalla se acomoda sola: antes quedaba a medio camino, con las temporadas cortadas abajo.
    var enCabecera by remember(franchiseId) { mutableStateOf(false) }
    var partio by remember(franchiseId) { mutableStateOf(false) }   // hasta que el control entra a la ficha no se mueve nada
    val bajoLaBarra = with(LocalDensity.current) { 80.dp.roundToPx() }
    // Directo a una fila de temporadas, ya debajo de la barra y sin recorrer la ficha: así no se ve cortada ni se vuelve a mover.
    val irAFila: suspend (Int) -> Unit = { fila -> list.scrollToItem(if (fila == 0) PESTANAS else PESTANAS + 1 + fila, -bajoLaBarra) }
    // Mira dónde quedó el control, no cada paso: al cambiar de fila el foco va y vuelve, y el último aviso se podía perder.
    LaunchedEffect(enCabecera) {
        if (!wideCols || !partio) return@LaunchedEffect
        val arriba = enCabecera
        repeat(6) {
            kotlinx.coroutines.delay(90)
            // Primero que termine el movimiento en curso: si no, gana ese y se queda a medio camino.
            kotlinx.coroutines.withTimeoutOrNull(900) { snapshotFlow { list.isScrollInProgress }.first { !it } }
            if (if (arriba) list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 else list.firstVisibleItemIndex > 0) return@LaunchedEffect
            try { if (arriba) list.animateScrollToItem(0) else list.animateScrollToItem(PESTANAS, -bajoLaBarra) }
            catch (e: CancellationException) { if (!isActive) throw e }
        }
    }
    // Tele: al abrir la ficha el foco arranca en el botón principal (si no, en la flecha de volver de arriba).
    val primerFoco = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(franchiseId) { if (wideCols) { kotlinx.coroutines.delay(400); runCatching { primerFoco.requestFocus() } } }
    // La ficha abre SIEMPRE en su portada (pedido de Nacho, 25/12): también entra más liviana, porque los capítulos se arman
    // recién al abrir una temporada. Si se tocó una en particular, solo queda elegida su pestaña; OK en «Viendo» va a ella.
    LaunchedEffect(franchiseId) {
        val pid = g.ui.produccionPedida ?: return@LaunchedEffect
        g.ui.produccionPedida = null
        prods.firstOrNull { it.id == pid }?.let { tabChoice = it.kind }
    }
    val heroPx = with(LocalDensity.current) { heroDp().dp.toPx() }
    // 0 = arriba de todo, 1 = la portada ya pasó.
    val progress: () -> Float = {
        if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / heroPx).coerceIn(0f, 1f)
    }

    // Lo que estás viendo y los botones. En el teléfono va debajo de la portada; en la tele, dentro de la cabecera.
    val resumen: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Tele: OK en «Viendo» abre esa temporada y lleva el foco a ella (sin bajar a buscarla).
                    val irAViendo: (() -> Unit)? = summary.current?.takeIf { anchoTele() }?.let { cur ->
                        {
                            tabChoice = cur.kind
                            expandedId = cur.id
                            scope.launch {
                                kotlinx.coroutines.delay(60)
                                val filas = filasDe(prods.filter { it.kind == cur.kind }, cur.id, true)
                                val fila = filas.indexOfFirst { row -> row.any { it.id == cur.id } }
                                if (fila >= 0) irAFila(fila)
                                focoPendiente = cur.id
                            }
                        }
                    }
                    GlassCard(Modifier.fillMaxWidth(), radius = 20.dp, onClick = irAViendo) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // En dos renglones: con letra grande el título no queda apretado contra el contador.
                            summary.current?.let { cur ->
                                // Etiqueta chica arriba y el título solo: así no queda «Season / 3» partido.
                                Text("Viendo", color = accent, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold)
                                Text(cur.title, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            } ?: Text(
                                if (summary.inLibrary > 0) "En tu biblioteca" else "Fuera de tu biblioteca",
                                fontWeight = FontWeight.Bold, fontSize = Letra.Detalle,
                            )
                            Text(
                                if (summary.total == 0) "Sin producciones" else "${summary.completed} de ${summary.total} completadas",
                                color = Pal.Muted, fontSize = Letra.Detalle,
                            )
                            ProgressLine(if (summary.total == 0) 0f else summary.completed.toFloat() / summary.total, color = accent)
                            // Tele: ya lo dice la cápsula «Armando la franquicia»; aquí la línea de más aplastaba los botones.
                            if (!anchoTele()) g.sync.progress?.let { Text(it, color = Pal.Muted, fontSize = Letra.Detalle) }
                        }
                    }
                    // En la tele los botones no se estiran a todo el ancho.
                    val anchoBotones = anchoTele()
                    // Mochi Play: «Reproducir» el capítulo que te toca, directo en AnimeAV1. Solo aparece si se sabe con
                    // certeza dónde está (número de MyAnimeList de la parte); si no, queda lo de antes.
                    val aVer = summary.current
                    val epAVer = aVer?.let { com.mochi.guide.domain.Progress.siguiente(it, System.currentTimeMillis() / 1000) }
                    val enSitio by produceState<com.mochi.guide.domain.Visto.EnSitio?>(null, aVer?.id, epAVer) {
                        value = if (aVer != null && epAVer != null) g.biblioteca.dondeVer(aVer.id, epAVer) else null
                    }
                    val abrir = rememberAbrirCapitulo()
                    val reproducir: @Composable (Modifier) -> Unit = { m ->
                        enSitio?.let { sitio ->
                            PrimaryButton(
                                if (abrir.abriendo != null) "Buscando…" else "Reproducir ep. $epAVer", AppIcons.Play,
                                onClick = { abrir.ver(sitio) }, modifier = m,
                            )
                        }
                    }
                    // Celular: en su propio renglón; junto a los otros botones no cabía el texto.
                    if (!anchoBotones && enSitio != null) reproducir(Modifier.fillMaxWidth())
                    // Tele: la fila lleva también los servicios; si no entran, se desliza con ← →.
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = if (anchoBotones) Modifier.horizontalScroll(rememberScrollState()) else Modifier) {
                        // En el teléfono el botón principal ocupa lo que sobra; en la tele, su ancho natural.
                        val principal = if (anchoBotones) Modifier.widthIn(min = 220.dp).focusRequester(primerFoco) else Modifier.weight(1f)
                        if (anchoBotones && enSitio != null) reproducir(principal)
                        // TMPlayer: copia el título y abre TMPlayer directo en su buscador (tú pegas).
                        val tm = remember { com.mochi.guide.integration.TmPlayer.installed(context) }
                        if (enSitio != null) {
                            // Ya hay botón principal: TMPlayer queda al lado, como un servicio más.
                            if (tm && g.prefs.showTmPlayer) GhostButton("TMPlayer", AppIcons.Play, onClick = {
                                copyText(context, f.title, avisar = false)
                                if (!com.mochi.guide.integration.TmPlayer.openSearch(context)) toast(context, "No pude abrir TMPlayer")
                                else toastEnOtraApp(context, "Copié «${f.title}»: mantén apretado el buscador y toca Pegar")
                            })
                        } else if (tm && !g.prefs.showTmPlayer) {
                            if (!anchoBotones) Box(Modifier.weight(1f))
                        } else if (tm) {
                            PrimaryButton("TMPlayer", AppIcons.Play, onClick = {
                                copyText(context, f.title, avisar = false)
                                if (com.mochi.guide.integration.TmPlayer.openSearch(context)) {
                                    toastEnOtraApp(context, "Copié «${f.title}»: mantén apretado el buscador y toca Pegar")
                                } else toast(context, "No pude abrir TMPlayer")
                            }, modifier = principal)
                        } else {
                            PrimaryButton("Copiar título", AppIcons.Copy, onClick = { copyText(context, f.title) }, modifier = principal)
                        }
                        // Tele: primero los servicios (abrir el anime en Netflix, Crunchyroll…) y «Producción» al final.
                        if (anchoBotones) ServiciosEnFila(franchiseId, f.title)
                        GhostButton("Producción", AppIcons.Plus, onClick = { addingProduction = true }, label = "Agregar producción")
                    }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(f, progress)
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "hero") {
                Box(Modifier.onFocusChanged { enCabecera = it.hasFocus; if (it.hasFocus) partio = true }) { Hero(
                    f, accent, onBack,
                    progress = progress,
                    extra = if (wideCols) resumen else null,
                    onRefresh = if (f.anilistId != null) refresh else null,
                    onEdit = { editing = true },
                    onCover = { pick(PickTarget.FranchiseCover) },
                    onLogo = { pick(PickTarget.Logo) },
                    onRemoveLogo = {
                        val old = f.logoPath
                        scope.launch {
                            store.write { it.setLogo(franchiseId, null) }
                            if (old != null) File(old).delete()
                        }
                    },
                ) }
            }
            item(key = "summary") {
                Column(Modifier.padding(horizontal = margenFicha()).appear(1), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!wideCols) resumen()
                    WatchSection(franchiseId, f.title, accent, conBotones = !wideCols)
                    if (f.synopsis.isNotBlank() && !wideCols) ExpandableText(f.synopsis, collapsedLines = 5)
                    f.syncedAt?.let { at -> Text("Datos: AniList · actualizado ${ago(at)}", color = Pal.Muted, fontSize = Letra.Minimo) }
                }
            }
            if (kinds.size > 1) {
                item(key = "tabs") {
                    // Tele: al bajar a las pestañas el foco cae en la elegida.
                    val focosTab = remember(kinds) { kinds.associateWith { androidx.compose.ui.focus.FocusRequester() } }
                    PillRow(padding = PaddingValues(horizontal = margenFicha()), modifier = Modifier.appear(2).volverAlElegido(focosTab.getValue(tab))) {
                        kinds.forEach { k ->
                            Pill(k.tab, k == tab, onClick = { tabChoice = k }, count = prods.count { it.kind == k }, alEnfocar = true, modifier = Modifier.focusRequester(focosTab.getValue(k)))
                        }
                    }
                }
            } else if (kinds.size == 1) {
                item(key = "tabs") {
                    Text(tab.tab, style = androidx.compose.material3.MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = margenFicha()))
                }
            }
            val shown = prods.filter { it.kind == tab }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    EmptyNote(
                        "Sin producciones",
                        "Esta ficha todavía no tiene temporadas, películas ni extras.",
                        modifier = Modifier.padding(horizontal = margenFicha()),
                        action = { PrimaryButton("Agregar", AppIcons.Plus, onClick = { addingProduction = true }) },
                    )
                }
            } else {
                // En la tele, de a dos por fila; la que está abierta (con episodios) va sola, a todo el ancho.
                val filas = filasDe(shown, expandedId, wideCols)
                items(filas, key = { it.first().id }) { fila ->
                    Box(Modifier.padding(horizontal = if (wideCols) margenFicha() else 0.dp)) {
                    FilaDe(if (fila.size == 1 && fila.first().id == expandedId) 1 else if (wideCols) 2 else 1, fila) { p ->
                        ProductionCard(
                            p, f, accent,
                            related = p.relatedTo?.let { id -> prods.firstOrNull { it.id == id } },
                            expanded = expandedId == p.id,
                            onToggle = { focoPendiente = p.id; expandedId = if (expandedId == p.id) null else p.id },
                            cabecera = cabeceras.getOrPut(p.id) { androidx.compose.ui.focus.FocusRequester() },
                            onEdit = { editingId = p.id },
                            modifier = Modifier
                                .padding(horizontal = if (wideCols) 0.dp else 20.dp)
                                .appear(3 + shown.indexOf(p)),
                        )
                    }
                    }
                }
            }
            item(key = "mundo") { MismoMundo(f, onOpenOther) }
            item(key = "recs") { Recommendations(f, onOpenOther) }
        }

        // Barra compacta que baja cuando la portada sale de la pantalla.
        AnimatedVisibility(
            visible = collapsed,
            enter = slideInVertically(motion.intOffset()) { -it } + fadeIn(),
            exit = slideOutVertically(motion.intOffset()) { -it } + fadeOut(),
        ) {
            // Sin franja negra: un velo del color del anime que se desvanece hacia abajo.
            val veil = androidx.compose.ui.graphics.lerp(Pal.Bg, Color(tonoLimpio(f.tint ?: 0xFFF7CFE0.toInt())), 0.4f)
            Box(
                Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(0f to veil, 0.86f to veil, 0.94f to veil.copy(alpha = 0.6f), 1f to Color.Transparent)
                )
            ) {
                Row(
                    Modifier.statusBarsPadding().padding(start = margenFicha(), end = margenFicha(), top = 6.dp, bottom = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Tele: sin este botón (el control tiene Atrás): al subir por los capítulos, el foco se iba ahí y no salía.
                    if (!anchoTele()) RoundIconButton(AppIcons.Back, "Volver", onBack, background = Pal.CardStrong)
                    Box(Modifier.weight(1f)) { TitleLogo(f, maxHeight = 44.dp, fontSize = 18, maxLines = 1) }
                }
            }
        }
    }

    if (editing) {
        FranchiseDialog(
            existing = f,
            onDismiss = { editing = false },
            onSave = { title, alt, synopsis ->
                editing = false
                scope.launch { store.write { it.updateFranchise(franchiseId, title, alt, synopsis) } }
            },
            onDelete = {
                editing = false
                val files = listOfNotNull(f.coverPath, f.logoPath) + prods.mapNotNull { it.coverPath }
                onBack()
                scope.launch {
                    store.write { it.deleteFranchise(franchiseId) }
                    files.forEach { File(it).delete() }
                }
            },
        )
    }
    if (addingProduction) {
        val n = prods.count { it.kind == tab } + 1
        ProductionDialog(
            existing = null,
            defaultKind = tab,
            suggestedTitle = if (tab == Kind.SEASON) "Temporada $n" else "",
            others = prods,
            onDismiss = { addingProduction = false },
            onSave = { kind, title, total, relation, relatedTo ->
                addingProduction = false
                tabChoice = kind
                scope.launch { store.write { it.addProduction(franchiseId, kind, title, total, relation, relatedTo) } }
            },
        )
    }
    val editingProd = editingId?.let { id -> prods.firstOrNull { it.id == id } }
    if (editingProd != null) {
        val p = editingProd
        val sameKind = prods.filter { it.kind == p.kind }
        val index = sameKind.indexOfFirst { it.id == p.id }
        val cover = p.coverPath
        ProductionDialog(
            existing = p,
            defaultKind = p.kind,
            suggestedTitle = p.title,
            others = prods.filter { it.id != p.id },
            onDismiss = { editingId = null },
            onSave = { kind, title, total, relation, relatedTo ->
                editingId = null
                scope.launch {
                    g.biblioteca.editarProduccion(p.id, kind, title, total, relation, relatedTo)
                }
            },
            onDelete = {
                editingId = null
                scope.launch {
                    store.write { it.deleteProduction(p.id) }
                    if (cover != null) File(cover).delete()
                }
            },
            onMoveUp = if (index > 0) {
                { scope.launch { store.write { it.moveProduction(p.id, -1) } }; Unit }
            } else null,
            onMoveDown = if (index >= 0 && index < sameKind.size - 1) {
                { scope.launch { store.write { it.moveProduction(p.id, 1) } }; Unit }
            } else null,
            onPickCover = { pick(PickTarget.ProductionCover(p.id)) },
            onRemoveCover = if (cover != null) {
                {
                    scope.launch {
                        store.write { it.setProductionCover(p.id, null, null) }
                        File(cover).delete()
                    }
                    Unit
                }
            } else null,
        )
    }
}

/**
 * Portada fija detrás de la ficha: se funde con el fondo de la app (sin borde) y, al deslizar, sube un poco,
 * se agranda, se desenfoca y se desvanece hasta dejar sus colores y un rastro de la imagen.
 */
@Composable
private fun Backdrop(f: Franchise, progress: () -> Float) {
    val motion = LocalMotion.current
    val prefs = LocalGraph.current.prefs
    val maxBlur = prefs.effectiveBlur
    // De a 2 dp para no recalcular el desenfoque en cada píxel de desplazamiento.
    // En la tele el fondo es solo ambiente (la portada completa va aparte, a la derecha): siempre difuminado.
    val wide = anchoTele()
    val blurDp by remember(maxBlur, wide) {
        derivedStateOf {
            val b = if (motion.reduce) 0 else (progress() * maxBlur / 2f).roundToInt() * 2
            if (wide) maxOf(b, 24) else b
        }
    }
    // Tele: la horizontal oficial de la temporada que estás viendo (o la primera), nítida. Si no hay, queda la portada difuminada.
    val store = LocalGraph.current.store
    val fondoId = remember(f.id, store.productions) {
        val prods = store.productionsOf(f.id).filter { it.anilistId != null }
        (prods.filter { it.tracking?.status == com.mochi.guide.data.Status.WATCHING || it.tracking?.status == com.mochi.guide.data.Status.REWATCHING }
            .maxByOrNull { it.tracking!!.updatedAt } ?: prods.firstOrNull())?.anilistId
    }
    val altoFondo = heroDp() * 0.85f
    val altoCabecera = with(LocalDensity.current) { heroDp().dp.toPx() }
    val fondo = rememberFondoTele(fondoId, androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / altoFondo)
    Box(
        Modifier
            .fillMaxWidth()
            .height((heroDp() + 160).dp)
            .graphicsLayer {
                val p = progress()
                // Tele: sube con la lista y se va con ella; así nunca queda de fantasma detrás de las temporadas.
                alpha = if (wide) cabeceraVisible(p) * (1f - fondo.visible) else 1f - p * 0.7f
                val sc = 1.02f + p * 0.1f
                scaleX = sc
                scaleY = sc
                translationY = if (wide) -p * altoCabecera else -p * size.height * 0.15f
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .blur(blurDp.dp, BlurredEdgeTreatment.Unbounded)
            .drawWithContent {
                drawContent()
                // Se desvanece hacia abajo: deja ver el fondo con el color del anime, sin corte negro.
                drawRect(
                    Brush.verticalGradient(0f to Color.Black, 0.35f to Color.Black, 0.58f to Color.Black.copy(alpha = 0.62f), 0.8f to Color.Black.copy(alpha = 0.18f), 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        Cover(f.coverPath, f.tint, f.title, Modifier.fillMaxSize(), initialsSize = 96)
        // Desenfoque progresivo: una copia borrosa que aparece de a poco hacia abajo.
        if (prefs.blurProgressive && maxBlur > 0f) {
            Cover(
                f.coverPath, f.tint, f.title,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .blur((maxBlur * 0.6f).dp, BlurredEdgeTreatment.Rectangle)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Transparent, 0.75f to Color.Black, 1f to Color.Black),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                initialsSize = 96,
            )
        }
    }
    if (wide) {
        FondoPanoramico(
            fondo,
            Modifier.fillMaxWidth().height(altoFondo.dp).graphicsLayer {
                val p = progress()
                alpha = cabeceraVisible(p)
                translationY = -p * altoCabecera
            },
        )
    }
    // Sombra suave solo arriba, para los botones. Abajo no hay franja: los textos se adaptan a la imagen.
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .graphicsLayer { alpha = 1f - progress() }
            .background(Brush.verticalGradient(listOf(Pal.SobreImagen, Color.Transparent)))
    )
}

@Composable
private fun Hero(
    f: Franchise,
    accent: Color,
    onBack: () -> Unit,
    progress: () -> Float,
    onRefresh: (() -> Unit)?,
    onEdit: () -> Unit,
    onCover: () -> Unit,
    onLogo: () -> Unit,
    onRemoveLogo: () -> Unit,
    /** Solo en la tele: el resumen (viendo, progreso y botones) dentro de la cabecera. */
    extra: (@Composable () -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    val verPortada = Visor.de(f)
    // Celular: la portada es el fondo de la cabecera; tocarla la abre en grande.
    val tocar = if (anchoTele() || verPortada == null) Modifier
        else Modifier.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = "Ver la portada", onClick = verPortada)
    Box(Modifier.fillMaxWidth().height(heroDp().dp).then(tocar)) {
        Row(
            Modifier.statusBarsPadding().padding(horizontal = margenFicha(), vertical = 8.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RoundIconButton(AppIcons.Back, "Volver", onBack)
            Box(Modifier.weight(1f))
            if (onRefresh != null) RoundIconButton(AppIcons.Refresh, "Actualizar desde AniList", onRefresh)
            Box {
                RoundIconButton(AppIcons.Image, "Imágenes", onClick = { menu = true })
                if (menu) HojaMenu("Imágenes", buildList {
                    verPortada?.let { ver -> add(Accion("Ver la portada", AppIcons.Image) { menu = false; ver() }) }
                    add(Accion(if (f.coverPath == null) "Poner portada" else "Cambiar portada", AppIcons.Image) { menu = false; onCover() })
                    add(Accion(if (f.logoPath == null) "Poner logo del título" else "Cambiar logo del título", AppIcons.Letras) { menu = false; onLogo() })
                    if (f.logoPath != null) add(Accion("Quitar logo (usar texto)", AppIcons.Cerrar) { menu = false; onRemoveLogo() })
                }) { menu = false }
            }
            RoundIconButton(AppIcons.Edit, "Editar ficha", onEdit)
        }
        if (anchoTele()) {
            // Tele: la portada completa (vertical, sin recortar) a la derecha de la cabecera.
            Cover(
                f.coverPath, f.tint, f.title,
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = MedidasTele.Margen + 16.dp, top = 80.dp, bottom = 24.dp)
                    .fillMaxHeight()
                    .aspectRatio(2f / 3f)
                    .graphicsLayer { alpha = cabeceraVisible(progress()) }
                    .then(if (verPortada != null) Modifier.clickFoco(Forma.Portada, onClick = verPortada) else Modifier.clip(Forma.Portada))
                    .border(1.dp, Pal.Linea, Forma.Portada),
                initialsSize = 48,
            )
        }
        val teleHero = anchoTele()
        Column(
            // Tele: arranca debajo de la fila de la flecha de volver (con el logo, «FRANQUICIA ✦» quedaba encima de la flecha).
            Modifier.align(Alignment.BottomStart).padding(start = margenFicha(), top = if (teleHero) 72.dp else 16.dp, bottom = 16.dp, end = if (teleHero) 350.dp else 20.dp).appear(0).graphicsLayer {
                // El título sube un poco más lento y se desvanece antes que la lista. En la tele la cabecera lleva los
                // botones: si bajara más lento quedarían encima de «Datos: AniList» y de las pestañas.
                val p = progress()
                translationY = if (teleHero) 0f else p * size.height * 0.35f
                alpha = if (teleHero) cabeceraVisible(p) else 1f - (p * 1.6f).coerceIn(0f, 1f)
            },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Aquí la portada ya se fundió con el fondo oscuro: el texto va siempre claro.
            val legible = sobreOscuro()
            Text("Franquicia", style = letra(color = legible.muted, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, shadow = legible.shadow))
            TitleLogo(f, maxHeight = if (teleHero) 84.dp else 110.dp, fontSize = 32)
            if (f.altTitles.isNotBlank()) {
                Text(f.altTitles, style = letra(color = legible.text, fontSize = Letra.Detalle, shadow = legible.shadow), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (f.genres.isNotBlank()) {
                Text(f.genres, style = letra(color = legible.muted, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, shadow = legible.shadow), maxLines = 1)
            }
            if (f.coverPath == null) Text((if (anchoTele()) "Elige" else "Toca") + " el ícono de imagen para ponerle portada o logo", color = Pal.Muted, fontSize = Letra.Detalle)
            if (extra != null) {
                // Tele: la cabecera aprovecha la pantalla: sinopsis, lo que estás viendo y los botones, al lado de la portada.
                if (f.synopsis.isNotBlank()) {
                    ExpandableText(f.synopsis, collapsedLines = 3, modifier = Modifier.weight(1f, fill = false).padding(top = 6.dp).widthIn(max = 900.dp))   // si falta alto, cede la sinopsis y no los botones
                }
                Box(Modifier.padding(top = 8.dp).widthIn(max = 760.dp)) { extra() }
            }
        }
    }
}

/** Lugar de las pestañas (Temporadas, Películas…) en la lista de la ficha: después de la cabecera y del resumen. */
private const val PESTANAS = 2

/** Filas de temporadas: en la tele de a dos, y la abierta (con episodios) sola a todo el ancho. */
private fun filasDe(shown: List<Production>, expandedId: Long?, dos: Boolean): List<List<Production>> =
    if (!dos) shown.map { listOf(it) } else buildList {
        var actual = mutableListOf<Production>()
        shown.forEach { p ->
            if (p.id == expandedId) {
                if (actual.isNotEmpty()) add(actual)
                add(listOf(p)); actual = mutableListOf()
            } else {
                actual += p
                if (actual.size == 2) { add(actual); actual = mutableListOf() }
            }
        }
        if (actual.isNotEmpty()) add(actual)
    }

/** Margen a los costados de la ficha: en la tele, el mismo de la barra de arriba (las teles recortan el borde). */
@Composable
fun margenFicha(): androidx.compose.ui.unit.Dp = if (anchoTele()) MedidasTele.Margen else 20.dp

/** Texto que se abre y cierra al tocarlo. */
@Composable
fun ExpandableText(text: String, collapsedLines: Int, modifier: Modifier = Modifier, fontSize: Int = 14) {
    var open by remember(text) { mutableStateOf(false) }
    if (anchoTele()) {
        // Al cerrar la ventana el foco vuelve a la sinopsis (no salta a los botones de arriba).
        val foco = remember { androidx.compose.ui.focus.FocusRequester() }
        var abierta by remember { mutableStateOf(false) }
        LaunchedEffect(open) {
            if (open) abierta = true
            else if (abierta) { kotlinx.coroutines.delay(120); runCatching { foco.requestFocus() } }
        }
        // Tele: abrirla adentro de la cabecera la empujaría fuera de la pantalla; OK la muestra entera en una ventana.
        if (open) {
            Hoja(
                onDismissRequest = { open = false },
                title = { Text("Sinopsis", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text, fontSize = Letra.Texto, lineHeight = 24.sp,
                        modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                    )
                },
                confirmButton = { BotonTexto(onClick = { open = false }) { Text("Listo") } },
            )
        }
        Text(
            text,
            color = Pal.Text.copy(alpha = 0.85f), fontSize = fontSize.sp, lineHeight = (fontSize * 1.45f).sp,
            maxLines = collapsedLines, overflow = TextOverflow.Ellipsis,
            // Un poco de aire entre el texto y el aro de foco.
            modifier = modifier.offset(x = (-6).dp).focusRequester(foco).clickFoco(Forma.Chica) { open = true }.padding(horizontal = 6.dp, vertical = 4.dp),
        )
        return
    }
    Text(
        text,
        color = Pal.Text.copy(alpha = 0.85f), fontSize = fontSize.sp, lineHeight = (fontSize * 1.45f).sp,
        maxLines = if (open) Int.MAX_VALUE else collapsedLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.filaFoco { open = !open }.animateContentSize(LocalMotion.current.bouncy()),
    )
}

@Composable
private fun ProductionCard(
    p: Production,
    f: Franchise,
    accent: Color,
    related: Production?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    cabecera: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val tele = anchoTele()
    val store = LocalGraph.current.store
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val t = p.tracking
    val total = p.totalEpisodes
    var menu by remember { mutableStateOf(false) }
    // Tele: ↓ desde la cabecera va directo al «+» (marcar el próximo episodio, lo que más se hace); el estado y el «−»
    // quedan a la izquierda. Si no se puede sumar (completa o sin estrenar), ↓ va al estado.
    val estadoFoco = remember { androidx.compose.ui.focus.FocusRequester() }
    val masFoco = remember { androidx.compose.ui.focus.FocusRequester() }
    val salido = p.nextEpisode?.takeIf { p.nextAiringAt != null }?.minus(1)
    // Sin estrenar (y sin partes ya emitidas) no se puede sumar: antes el «+» marcaba el ep. 1 de algo que no salió.
    val sinEstrenarMas = p.airingStatus == "NOT_YET_RELEASED" && p.parts.size <= 1
    val masOk = t != null && !sinEstrenarMas && (p.kind != Kind.MOVIE || (total ?: 1) > 1) && (total == null || t.episode < total) && (salido == null || t.episode < salido)
    val biblioteca = LocalGraph.current.biblioteca
    val avisador = LocalGraph.current.avisador
    val verImagen = Visor.de(p, f)
    var opinion by remember { mutableStateOf(false) }
    if (opinion && t != null) {
        OpinionDialog(p.title, t, onDismiss = { opinion = false }) { newT -> opinion = false; scope.launch { biblioteca.opinar(p.id, newT.score, newT.favorite, newT.notes) } }
    }

    // Tele: no es la tarjeta entera la que toma el foco sino su cabecera (portada y título): así ↓ llega al estado,
    // al − / + y a los episodios de adentro. En el teléfono se toca la tarjeta, como siempre.
    GlassCard(modifier.fillMaxWidth(), radius = 22.dp, onLargo = { menu = true }, onClick = if (tele) null else onToggle) {
        Row(
            (if (tele) Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp)
                .let { m -> cabecera?.let { m.focusRequester(it) } ?: m }
                .focusProperties { down = if (masOk) masFoco else estadoFoco }
                .clickFoco(Forma.Portada, onLargo = { menu = true }, onClick = onToggle).padding(6.dp)
            else Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Cover(
                p.coverPath ?: f.coverPath, p.tint ?: f.tint, p.title,
                // Celular: tocar la portada la abre; el resto de la tarjeta abre los capítulos. En la tele va en el menú.
                Modifier.width(58.dp).height(82.dp).clip(Forma.Chica)
                    .then(if (!tele && verImagen != null) Modifier.combinedClickable(onClickLabel = "Ver la imagen", onLongClick = { menu = true }, onClick = verImagen) else Modifier),
                initialsSize = 16,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(p.title, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (p.parts.size > 1) listOfNotNull("${p.parts.size} partes", total?.let { "$it episodios" })
                    else listOfNotNull(p.season, total?.let { "$it episodios" })).joinToString(" · ").ifEmpty { p.kind.label },
                    color = Pal.Muted, fontSize = Letra.Detalle,
                )
                val relation = when {
                    related != null && p.relation != Relation.ORIGINAL -> "${p.relation.label} de ${related.title}"
                    related != null -> "Relacionada con ${related.title}"
                    p.relation != Relation.ORIGINAL -> p.relation.label
                    else -> null
                }
                if (relation != null) Text(relation, color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.scores.isNotEmpty()) {
                    // Una puntuación por fuente, cada una en su escala (nunca se mezclan).
                    Text(
                        "★ " + p.scores.sortedBy { it.source }.joinToString(" · ") { sc ->
                            "${sc.source} ${sc.label()}" + (sc.rank?.let { " (#$it)" } ?: "")
                        },
                        color = accent, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                val next = p.nextAiringAt
                if (next != null && p.nextEpisode != null) {
                    Text("Ep. ${p.nextEpisode}: ${chileTime(next)}", color = accent, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold)
                } else if (p.airingStatus == "NOT_YET_RELEASED") {
                    Text("Todavía no sale… ¡paciencia!", color = Pal.Muted, fontSize = Letra.Detalle)
                }
            }
        }
        Row(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                FocoSurface(onClick = { menu = true }, color = Color.Transparent, shape = Forma.Chica, modifier = Modifier.focusRequester(estadoFoco)) {
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge(t?.status)
                        Icon(AppIcons.Chevron, contentDescription = "Cambiar estado", tint = Pal.Muted, modifier = Modifier.size(18.dp))
                    }
                }
                var quitar by remember { mutableStateOf(false) }
                if (menu) HojaMenu(p.title, buildList {
                    Status.entries.forEach { s -> add(Accion(s.label, elegida = s == t?.status) { menu = false; scope.conDeshacer(biblioteca, "${p.title}: ${s.label}") { cambiarEstado(p.id, s) } }) }
                    verImagen?.let { ver -> add(Accion("Ver imagen", AppIcons.Image) { menu = false; ver() }) }
                    if (t != null && (t.status == Status.WATCHING || t.status == Status.REWATCHING)) add(silenciar(avisador, scope, p.id) { menu = false })
                    if (t != null) {
                        add(Accion("Tu opinión (nota, favorito, notas)", AppIcons.Nota) { menu = false; opinion = true })
                        add(Accion("Quitar de la biblioteca", AppIcons.Borrar, peligro = true) { menu = false; quitar = true })
                    }
                }) { menu = false }
                if (quitar) HojaConfirmar("¿Quitar «${p.title}» de tu biblioteca?", "Se borran su avance, tu nota y tus apuntes.", "Sí, quitarla", { quitar = false }) {
                    quitar = false; scope.conDeshacer(biblioteca, "La quité de tu biblioteca") { quitar(p.id) }
                }
            }
            Box(Modifier.weight(1f))
            if (t == null) {
                GhostButton("Agregar", AppIcons.Plus, onClick = { scope.launch { biblioteca.agregar(p.id) } })
            } else if (p.kind != Kind.MOVIE || (total ?: 1) > 1) {
                Stepper(AppIcons.Minus, "Un episodio menos", enabled = t.episode > 0) {
                    scope.launch { biblioteca.paso(p.id, -1) }
                }
                Text(
                    if (p.airingStatus == "NOT_YET_RELEASED" && t.episode == 0) "Pronto" else Progress.episodeLabel(t, total),
                    fontWeight = FontWeight.Bold, fontSize = Letra.Detalle, modifier = Modifier.padding(horizontal = 10.dp),
                )
                // No se puede marcar un episodio que todavía no se estrena (el próximo según la fuente).
                val aired = p.nextEpisode?.takeIf { p.nextAiringAt != null }?.minus(1)
                Stepper(AppIcons.Plus, "Un episodio más", enabled = !sinEstrenarMas && (total == null || t.episode < total) && (aired == null || t.episode < aired), modifier = Modifier.focusRequester(masFoco)) {
                    scope.launch { biblioteca.paso(p.id, +1) }
                }
            }
        }
        Progress.fraction(t, total)?.takeIf { t != null }?.let {
            ProgressLine(it, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), height = 4.dp, color = accent)
        }
        if (t != null && (t.score != null || t.favorite || t.notes.isNotBlank())) {
            Text(
                listOfNotNull(
                    t.score?.let { "★ $it/10" },
                    "Favorito".takeIf { t.favorite },
                    t.notes.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                color = accent, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp).filaFoco { opinion = true },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(motion.bouncy()) + fadeIn(),
            exit = shrinkVertically(motion.spring()) + fadeOut(),
        ) {
            EpisodesPanel(p, accent, onEdit)
        }
    }
}

/**
 * Qué capítulos se arman al abrir una temporada larga: [paso] de ellos, desde un poco antes del que te toca ([toca], o -1 si
 * ya los viste todos: los últimos). Las que casi caben van enteras.
 */
internal fun ventanaDeCapitulos(total: Int, toca: Int, paso: Int): IntRange {
    if (total <= paso + paso / 2) return 0 until total
    val desde = ((if (toca < 0) total - paso else toca - 4).coerceIn(0, total - paso)) / 2 * 2   // par: en la tele van de a dos
    return desde until if (total - desde - paso <= 1) total else desde + paso   // uno solo al final no queda afuera
}

/** Lo que se ve al expandir una producción: su sinopsis y sus episodios. */
@Composable
private fun EpisodesPanel(p: Production, accent: Color, onEdit: () -> Unit) {
    val g = LocalGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var episodes by remember(p.id) { mutableStateOf<List<Episode>?>(null) }
    var loading by remember(p.id) { mutableStateOf(false) }
    var refreshing by remember(p.id) { mutableStateOf(false) }
    var error by remember(p.id) { mutableStateOf<String?>(null) }
    // Qué capítulos están a la vista (null: los de alrededor del que toca) y a cuál va el foco al abrir más.
    var abiertos by remember(p.id) { mutableStateOf<IntRange?>(null) }
    var alAbrirMas by remember(p.id) { mutableStateOf<Int?>(null) }
    // Sin estrenar: no hay episodios que mostrar (ni «por confirmar»); se ofrece avisar cuando salga.
    val unreleased = p.airingStatus == "NOT_YET_RELEASED" && p.parts.size <= 1
    val wantsEpisodes = p.kind != Kind.MOVIE && !unreleased
    // Sinopsis en inglés: primero se traduce (antes que los episodios) y mientras tanto no se muestra el inglés.
    var traduciendo by remember(p.id) { mutableStateOf(g.sync.pareceIngles(p.synopsis)) }
    LaunchedEffect(p.id) {
        if (traduciendo) {
            intentar { g.sync.sinopsisProduccion(p) }
            traduciendo = false
        }
    }

    LaunchedEffect(p.id) {
        val cached = g.sync.cachedEpisodes(p)
        episodes = cached
        // Se vuelve a buscar si no hay nada o si quedaron episodios «por confirmar» (otra fuente puede tenerlos ya).
        val today = java.time.LocalDate.now().toString()
        // La misma regla que el panel «Capítulos» del reproductor (sin nombre, o guardados sin duración).
        val missing = g.capitulos.leFalta(p, cached) ||
            // Quedaron guardados episodios de una parte que todavía no empieza (versiones anteriores): se rehace.
            (p.parts.size > 1 && cached.size > p.parts.filter { (it.startDate ?: "9999").let { d -> (if (d.length == 7) "$d-01" else d) <= today } }.sumOf { it.episodes ?: 0 } &&
                p.parts.none { it.episodes == null })
        if ((cached.isEmpty() || missing) && wantsEpisodes) {
            loading = cached.isEmpty()
            refreshing = cached.isNotEmpty()
            try {
                // Sigue aunque salgas de la ficha: lo encontrado queda guardado para la próxima vez.
                val fresh = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { g.sync.loadEpisodes(p) }
                if (fresh.isNotEmpty() || cached.isEmpty()) episodes = fresh
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message
            } finally {
                loading = false
                refreshing = false
            }
        }
        // Sinopsis siempre en español: lo que quedó en inglés se traduce en el teléfono y se guarda.
        if (g.sync.sinopsisEnEspanol(p)) episodes = g.sync.cachedEpisodes(p)
    }

    // Qué se puede reproducir, y por dónde vas en cada capítulo. Se pone al día al volver del video.
    val abrir = rememberAbrirCapitulo()
    val ver = rememberVerCapitulos(p, if (p.kind == Kind.MOVIE) listOf(1) else episodes.orEmpty().map { it.number })

    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (p.parts.size > 1) {
            // Temporada dividida: en qué temporada de emisión salió cada parte.
            var first = 1
            p.parts.forEachIndexed { i, part ->
                val last = part.episodes?.let { first + it - 1 }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Parte ${i + 1}", fontWeight = FontWeight.Bold, fontSize = Letra.Detalle, color = accent)
                    Text(
                        listOfNotNull(part.season, last?.let { "ep. $first–$it" }).joinToString(" · "),
                        color = Pal.Muted, fontSize = Letra.Detalle,
                    )
                }
                first = (last ?: first) + 1
            }
        }
        val facts = listOfNotNull(
            p.studios.takeIf { it.isNotBlank() }?.let { "Estudio: $it" },
            p.ageRating?.let { "Clasificación: $it" },
        )
        if (facts.isNotEmpty()) Text(facts.joinToString(" · "), color = Pal.Muted, fontSize = Letra.Detalle)
        if (traduciendo && g.sync.pareceIngles(p.synopsis)) {
            Text("Pasando la sinopsis al español…", color = Pal.Muted, fontSize = Letra.Detalle)
        } else if (p.synopsis.isNotBlank()) ExpandableText(p.synopsis, collapsedLines = 4, fontSize = 13)
        if (unreleased) PremiereCard(p, accent)
        // Una película es un solo video: su botón va aquí (sin lista de capítulos).
        if (p.kind == Kind.MOVIE && !unreleased) ver.sitios[1]?.let { sitio ->
            when (ver.de(p, Episode(1, p.title, "", null, p.startDate))) {
                SePuedeVer.Si -> PrimaryButton(if (abrir.abriendo != null) "Buscando…" else "Reproducir", AppIcons.Play, onClick = { abrir.ver(sitio) })
                SePuedeVer.NoLlega -> Text("Todavía no está en AnimeAV1.", color = Pal.Muted, fontSize = Letra.Detalle)
                else -> {}
            }
        }
        if (wantsEpisodes) {
            val list = episodes
            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Buscando los episodios…", color = Pal.Muted, fontSize = Letra.Detalle)
                }
                error != null -> Text("$error.", color = Pal.Peligro, fontSize = Letra.Detalle)
                list.isNullOrEmpty() -> Text(
                    // Texto simple, sin nombres de fuentes ni claves.
                    "Todavía no hay episodios publicados de esta temporada. Apenas salgan, aparecen aquí.",
                    color = Pal.Muted, fontSize = Letra.Detalle,
                )
                else -> {
                    // Solo los de alrededor del que te toca: con los 167 de InuYasha la tele se quedaba varios segundos vacía.
                    val paso = if (anchoTele()) 16 else 30
                    val inicial = remember(p.id, list.size) { ventanaDeCapitulos(list.size, list.indexOfFirst { it.number > (p.tracking?.episode ?: 0) }, paso) }
                    val rango = (abiertos ?: inicial).let { it.first.coerceIn(0, list.lastIndex)..it.last.coerceIn(0, list.lastIndex) }
                    val visibles = list.subList(rango.first, rango.last + 1)
                    val nuevoFoco = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(alAbrirMas) { if (alAbrirMas != null) { kotlinx.coroutines.delay(80); runCatching { nuevoFoco.requestFocus() }; alAbrirMas = null } }
                    val antes = rango.first
                    val despues = list.lastIndex - rango.last
                    val anteriores: @Composable () -> Unit = {
                        if (antes > 0) GhostButton("Ver los anteriores ($antes)", AppIcons.Subir, onClick = { alAbrirMas = list[rango.first - 1].number; abiertos = maxOf(0, rango.first - paso)..rango.last })
                    }
                    val siguientes: @Composable () -> Unit = {
                        if (despues > 0) GhostButton("Ver los que siguen ($despues)", AppIcons.Chevron, onClick = { alAbrirMas = list[rango.last + 1].number; abiertos = rango.first..minOf(list.lastIndex, rango.last + paso) })
                    }
                    // Si ningún capítulo se puede ver por la misma razón, se dice una vez y no en cada fila.
                    ver.motivoGeneral?.let { Text(it, color = Pal.Muted, fontSize = Letra.Detalle) }
                    val alternar: (Episode) -> Unit = { e ->
                        val t = p.tracking
                        val notOut = p.nextAiringAt != null && p.nextEpisode?.let { e.number >= it } == true
                        if (notOut && (t?.episode ?: 0) < e.number) {
                            toast(context, "Todavía no sale · el ep. ${p.nextEpisode} sale el ${chileTime(p.nextAiringAt!!)}")
                        } else {
                            // Tocar uno ya visto lo desmarca (deja el anterior); uno nuevo marca hasta él.
                            if ((t?.episode ?: 0) >= e.number) scope.conDeshacer(g.biblioteca, if (e.number > 1) "Quedaste en el ep. ${e.number - 1}" else "Quedó sin capítulos vistos") { corregir(p.id, e.number - 1) }
                            else scope.conDeshacer(g.biblioteca, "Marcaste el ep. ${e.number}") { marcar(p.id, e.number, agregar = true) }
                        }
                    }
                    val conDescargas = !com.mochi.guide.notif.Avisos.esTele(context)
                    val descargas = if (conDescargas) rememberDescargas() else emptyList()
                    val nombreSerie = p.title
                    var borrarDescarga by remember { mutableStateOf<com.mochi.player.Descargas.Item?>(null) }
                    borrarDescarga?.let { d -> HojaConfirmar("¿Borrar ${d.titulo()}?", "Se borra del aparato. Tu avance y tu biblioteca quedan igual.", "Borrar", { borrarDescarga = null }) {
                        borrarDescarga = null
                        scope.launch { if (!kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Descargas.borrar(context, d.mal, d.numero) }) toast(context, "Pon la SD para poder borrarlo") }
                    } }
                    if (conDescargas && ver.listo) DescargarTemporada(nombreSerie, p.coverPath, list.filter { ver.de(p, it) == SePuedeVer.Si }.mapNotNull { ver.sitios[it.number] })
                    val fila: @Composable (Episode, Modifier) -> Unit = { e, m ->
                        val sitio = ver.sitios[e.number]
                        CapituloFila(
                            e, watched = (p.tracking?.episode ?: 0) >= e.number, accent = accent,
                            ver = ver.de(p, e), callarMotivo = ver.motivoGeneral != null, avance = ver.avance(e.number),
                            abriendo = sitio != null && abrir.abriendo == sitio, modifier = m, marcar = "Marcar vistos hasta aquí",
                            onVer = { sitio?.let(abrir::ver) }, onToggleWatched = { alternar(e) },
                            descarga = if (!conDescargas || sitio == null || ver.de(p, e) != SePuedeVer.Si) null else descargas.firstOrNull { it.mal == sitio.mal.toLong() && it.numero == sitio.numero }.let { d ->
                                accionDescarga(context, d, { com.mochi.player.Descargas.pedir(context, nombreSerie, p.coverPath, listOf(longArrayOf(sitio.mal.toLong(), sitio.numero.toLong()))); toast(context, if (com.mochi.player.Descargas.conDatos(context)) "A la cola de descargas" else "A la cola: baja con Wi-Fi") }, { borrarDescarga = d })
                            },
                            vaDescarga = if (sitio == null) null else descargas.firstOrNull { it.mal == sitio.mal.toLong() && it.numero == sitio.numero }?.let { if (it.estado == com.mochi.player.Descargas.Estado.LISTA) "descargado" else if (it.estado == com.mochi.player.Descargas.Estado.BAJANDO) "bajando ${it.porciento()} %" else "en la cola" },
                        )
                    }
                    val parteTitulo: @Composable (Episode) -> Unit = { e ->
                        partStart(p, e.number)?.let { (n, label) ->
                            Text(
                                listOfNotNull("Parte $n", label).joinToString(" · ").uppercase(),
                                color = accent, fontSize = Letra.Minimo, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = if (n > 1) 6.dp else 0.dp),
                            )
                        }
                    }
                    if (anchoTele()) {
                        // Tele: dos columnas de episodios (una sola fila larga desperdiciaba media pantalla). Cada parte
                        // de una temporada dividida arranca su propia fila, con su título.
                        val grupos = mutableListOf<MutableList<Episode>>()
                        visibles.forEach { e -> if (grupos.isEmpty() || partStart(p, e.number) != null) grupos += mutableListOf(e) else grupos.last() += e }
                        var i = 0
                        // Al bajar a los episodios el foco cae en el próximo que te toca ver (antes, en el ep. 1: con 24
                        // episodios eran 12 flechas). Si ya viste todo, en el primero.
                        val proximo = remember(p.id) { androidx.compose.ui.focus.FocusRequester() }
                        val siguiente = (p.tracking?.episode ?: 0) + 1
                        val objetivo = visibles.firstOrNull { it.number == siguiente }?.number ?: visibles.first().number
                        Column(Modifier.volverAlElegido(proximo), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        anteriores()
                        grupos.forEach { grupo ->
                            parteTitulo(grupo.first())
                            grupo.chunked(2).forEach { fila ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    fila.forEach { e ->
                                        val m = Modifier.weight(1f).appear(i++)
                                        fila(e, (if (e.number == objetivo) m.focusRequester(proximo) else m).let { x -> if (e.number == alAbrirMas) x.focusRequester(nuevoFoco) else x })
                                    }
                                    if (fila.size == 1) Box(Modifier.weight(1f))
                                }
                            }
                        }
                        siguientes()
                        }
                    } else {
                        anteriores()
                        visibles.forEachIndexed { i, e ->
                            parteTitulo(e)
                            fila(e, Modifier.appear(i))
                        }
                        siguientes()
                    }
                }
            }
        }
        if (refreshing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                Text("Buscando títulos que faltan…", color = Pal.Muted, fontSize = Letra.Minimo)
            }
        }
        val sources = episodes.orEmpty().map { it.source }.filter { it.isNotBlank() }.distinct()
        if (sources.isNotEmpty() && wantsEpisodes) {
            Text("Episodios: " + sources.joinToString(" · "), color = Pal.Muted, fontSize = Letra.Minimo)
        }
        // Si quedaron títulos por confirmar, qué respondió cada fuente (para saber por qué).
        val today = java.time.LocalDate.now().toString()
        val missing = episodes.orEmpty().any { it.title.isBlank() && (it.airDate?.let { d -> d <= today } ?: true) }
        g.sync.episodeReport[p.id]?.takeIf { missing && !refreshing && it.isNotBlank() }?.let {
            Text("Fuentes: $it", color = Pal.Muted, fontSize = Letra.Minimo)
        }
        // La última búsqueda quedó a medias (falló la conexión con alguna fuente): se avisa y se puede reintentar.
        if (wantsEpisodes && g.sync.episodiosConFallo[p.id] == true && !refreshing && !loading) {
            Text(
                "Algunas fuentes no respondieron. Se mantuvo lo que ya tenías guardado. Puedes reintentar con «Recargar episodios».",
                color = Pal.Muted, fontSize = Letra.Minimo,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("Editar", AppIcons.Edit, onClick = onEdit)
            if (wantsEpisodes && !loading) {
                GhostButton("Recargar episodios", AppIcons.Refresh, onClick = {
                    scope.launch {
                        loading = true
                        error = null
                        try {
                            episodes = g.sync.loadEpisodes(p)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            loading = false
                        }
                    }
                })
            }
        }
    }
}

@Composable
private fun Stepper(icon: ImageVector, label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocoSurface(
        onClick = onClick,
        enabled = enabled,
        boton = true,
        shape = CircleShape,
        color = Pal.CardStrong,
        contentColor = if (enabled) Pal.Text else Pal.Muted.copy(alpha = 0.4f),
        modifier = modifier.size(48.dp).semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
    }
}

/** «vie 5 dic, 11:30» en hora de Chile, a partir de segundos Unix. */
fun chileTime(epochSeconds: Long): String =
    java.time.Instant.ofEpochSecond(epochSeconds).atZone(CHILE)
        .format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", ES))

fun ago(ms: Long): String {
    val min = (System.currentTimeMillis() - ms) / 60_000
    return when {
        min < 1 -> "recién"
        min < 60 -> "hace $min min"
        min < 60 * 24 -> "hace ${min / 60} h"
        min < 60 * 48 -> "ayer"
        else -> "hace ${min / (60 * 24)} días"
    }
}

/** Si el episodio [number] empieza una parte de una temporada dividida: (número de parte, temporada de emisión). */
private fun partStart(p: Production, number: Int): Pair<Int, String?>? {
    if (p.parts.size < 2) return null
    var first = 1
    p.parts.forEachIndexed { i, part ->
        if (number == first) return (i + 1) to part.season
        first += part.episodes ?: return null
    }
    return null
}

/** Dónde ver en Chile (JustWatch vía TMDB). Solo aparece si hay clave de TMDB. */
@Composable
private fun WatchSection(franchiseId: Long, title: String, accent: Color, conBotones: Boolean = true) {
    val g = LocalGraph.current
    var state by remember(franchiseId) { mutableStateOf<Pair<Long, com.mochi.guide.net.Tmdb.WhereToWatch?>?>(null) }
    var failed by remember(franchiseId) { mutableStateOf(false) }
    LaunchedEffect(franchiseId) {
        try {
            state = g.sync.whereToWatch(franchiseId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    val (at, where) = state ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (conBotones) ServiceButtons(where, title)
        WhereToWatchCard(at, where, failed, accent)
    }
}

/**
 * Tele: los botones de servicios en la misma fila que «Copiar título» y «Producción» (antes eran otra fila más abajo:
 * tres paradas más del control antes de llegar a las temporadas).
 */
@Composable
private fun ServiciosEnFila(franchiseId: Long, title: String) {
    val g = LocalGraph.current
    val context = LocalContext.current
    var where by remember(franchiseId) { mutableStateOf<com.mochi.guide.net.Tmdb.WhereToWatch?>(null) }
    LaunchedEffect(franchiseId) { where = intentar { g.sync.whereToWatch(franchiseId)?.second }.getOrNull() }
    val provs = where?.providers.orEmpty()
    com.mochi.guide.domain.Servicios.disponibles(provs.map { it.name to it.type }, g.prefs.hiddenServices).forEach { s ->
        val logo = provs.firstOrNull { s.es(it.name) }?.logoUrl
        ServiceButton(s.nombre, logo, compacto = true) { com.mochi.guide.integration.AbrirServicio.abrir(context, s, title)?.let { toastEnOtraApp(context, it) } }
    }
}

/**
 * Un botón por cada servicio donde el anime ESTÁ en Chile (suscripción o gratis, según JustWatch vía TMDB).
 * Si no está en ninguno, no aparece nada. Cada servicio se puede esconder en Ajustes → Botones de la ficha.
 */
@Composable
private fun ServiceButtons(where: com.mochi.guide.net.Tmdb.WhereToWatch?, title: String) {
    val g = LocalGraph.current
    val context = LocalContext.current
    val provs = where?.providers.orEmpty()
    val list = com.mochi.guide.domain.Servicios.disponibles(provs.map { it.name to it.type }, g.prefs.hiddenServices)
    if (list.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        list.forEach { s ->
            val logo = provs.firstOrNull { s.es(it.name) }?.logoUrl
            ServiceButton(s.nombre, logo) {
                com.mochi.guide.integration.AbrirServicio.abrir(context, s, title)?.let { toastEnOtraApp(context, it) }
            }
        }
    }
}

@Composable
private fun ServiceButton(name: String, logoUrl: String?, compacto: Boolean = false, onClick: () -> Unit) {
    val covers = LocalGraph.current.covers
    var img by remember(logoUrl) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(logoUrl) { if (logoUrl != null && img == null) img = covers.loadRemote(logoUrl) }
    if (compacto) {
        // Tele, fila de la cabecera: un círculo con el logo grande del servicio (el nombre queda para el lector de
        // pantalla). Entran todos en la fila y se ven prolijos.
        FocoSurface(
            onClick = onClick, shape = CircleShape, color = Pal.CardStrong, contentColor = Pal.Text,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "Ver en $name" },
        ) {
            Box(contentAlignment = Alignment.Center) {
                val b = img
                if (b != null) androidx.compose.foundation.Image(b, contentDescription = null, modifier = Modifier.size(40.dp).clip(CircleShape))
                else Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        return
    }
    FocoSurface(
        onClick = onClick,
        shape = Forma.Tarjeta,
        color = Pal.CardStrong,
        contentColor = Pal.Text,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Ver en $name" },
    ) {
        Row(
            Modifier.padding(start = 8.dp, end = 16.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val b = img
            if (b != null) {
                androidx.compose.foundation.Image(
                    b, contentDescription = null,
                    modifier = Modifier.size(32.dp).clip(Forma.Chica),
                )
            } else {
                Box(Modifier.size(32.dp).clip(Forma.Chica).background(Pal.Alta), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            Text(name, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, maxLines = 1)
        }
    }
}

@Composable
private fun WhereToWatchCard(at: Long, where: com.mochi.guide.net.Tmdb.WhereToWatch?, failed: Boolean, accent: Color) {
    val context = LocalContext.current
    GlassCard(Modifier.fillMaxWidth(), radius = 20.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Dónde ver en Chile", color = accent, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold)
            val list = where?.providers.orEmpty()
            if (list.isEmpty()) {
                Text(
                    if (where == null) "Todavía no sé dónde verla en Chile" else "No figura en ninguna plataforma de Chile por ahora.",
                    color = Pal.Muted, fontSize = Letra.Detalle,
                )
            } else {
                list.groupBy { it.type }.forEach { (type, ps) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(type, color = Pal.Muted, fontSize = Letra.Detalle, modifier = Modifier.width(118.dp))
                        Text(ps.map { it.name }.filterNot { it.contains("Amazon Channel", true) || it.contains("Apple TV Channel", true) }.distinct().joinToString(", "), fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    }
                }
            }
            Text(
                "Según JustWatch · ${ago(at)}" + if (failed) " · sin conexión" else "",
                color = Pal.Muted, fontSize = Letra.Minimo,
                // Tele: no toma el foco (no hay navegador que abrir): una parada menos del control.
                modifier = if (where?.link != null && !anchoTele()) Modifier.filaFoco {
                    runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(where.link)))
                    }
                } else Modifier,
            )
        }
    }
}

/** Las otras series del mismo mundo (Index y Railgun): cada una tiene su ficha, y de una se pasa a la otra. */
@Composable
private fun MismoMundo(f: Franchise, onOpenOther: (Long) -> Unit) {
    val g = LocalGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember(f.id) { mutableStateOf<List<com.mochi.guide.domain.SourceMedia>>(emptyList()) }
    LaunchedEffect(f.id, f.syncedAt) {
        val guardado = intentar { g.sync.mismoMundo(f.id) }.getOrNull()
        if (guardado != null) list = guardado
        // Fichas traídas antes de que esto existiera: se preguntan una vez.
        else if (f.anilistId != null) intentar { g.sync.refresh(f.id) }
    }
    if (list.isEmpty()) return
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Del mismo mundo", style = androidx.compose.material3.MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = margenFicha()))
        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = margenFicha()), horizontalArrangement = Arrangement.spacedBy(entreTarjetas())) {
            items(list, key = { it.id }) { m ->
                RecCard(m) {
                    scope.launch {
                        try {
                            val suya = g.store.productions.firstOrNull { p -> p.franchiseId != f.id && (p.anilistId == m.id || p.parts.any { it.anilistId == m.id }) }?.franchiseId
                            onOpenOther(suya ?: g.sync.importById(m.id))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast(context, e.message ?: "No se pudo abrir")
                        }
                    }
                }
            }
        }
    }
}

/** Al final de la ficha: sugerencias de la comunidad para esta franquicia, que todavía no están en tu catálogo. */
@Composable
private fun Recommendations(f: Franchise, onOpenOther: (Long) -> Unit) {
    val g = LocalGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = f.anilistId ?: return
    var list by remember(id) { mutableStateOf<List<com.mochi.guide.domain.SourceMedia>>(emptyList()) }
    LaunchedEffect(id) {
        try {
            list = g.sync.recommendations(listOf(id))[id].orEmpty().take(12)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // sin conexión: no se muestra nada
        }
    }
    if (list.isEmpty()) return
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(horizontal = margenFicha())) {
            Text("Si te gusta esta serie", color = Pal.Muted, fontSize = Letra.Detalle)
            Text("Te puede gustar", style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
        }
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = margenFicha()),
            horizontalArrangement = Arrangement.spacedBy(entreTarjetas()),
        ) {
            items(list, key = { it.id }) { m ->
                Box(Modifier.appear(list.indexOf(m))) {
                    RecCard(m) {
                        scope.launch {
                            try {
                                onOpenOther(g.sync.importGroup(listOf(m)))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast(context, e.message ?: "No se pudo abrir")
                            }
                        }
                    }
                }
            }
        }
        Text("Sugerencias de la comunidad de AniList.", color = Pal.Muted, fontSize = Letra.Minimo, modifier = Modifier.padding(horizontal = margenFicha()))
    }
}

/** Tu opinión de una producción: nota del 1 al 10 (o sin nota), favorito y notas. No cambia el progreso. */
@Composable
internal fun OpinionDialog(title: String, t: Tracking, onDismiss: () -> Unit, onSave: (Tracking) -> Unit) {
    var score by remember { mutableStateOf(t.score) }
    var fav by remember { mutableStateOf(t.favorite) }
    var notes by remember { mutableStateOf(t.notes) }
    Hoja(
        escribe = true, onDismissRequest = onDismiss,
        title = { Text("¿Qué te pareció?", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(title, color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    when (score) {
                        null -> "Sin nota todavía"
                        in 1..3 -> "★ $score/10 · meh"
                        in 4..6 -> "★ $score/10 · estuvo bien"
                        in 7..8 -> "★ $score/10 · ¡muy bueno!"
                        else -> "★ $score/10 · ¡obra maestra!"
                    },
                    fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto,
                )
                // Tele: ← → cambian la nota de a un punto y ↑ ↓ pasan a lo de arriba/abajo (sin quedar atrapado).
                val nota = (score ?: 0).toFloat()
                val poner: (Float) -> Unit = { v -> score = Math.round(v).takeIf { it > 0 } }
                Deslizador(nota, poner, 0f..10f, Modifier.deslizadorConControl(nota, 0f..10f, poner, pasoFijo = 1f), steps = 9)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Favorito", Modifier.weight(1f), fontSize = Letra.Texto)
                    MochiSwitch(fav) { fav = it }
                }
                androidx.compose.material3.TextField(
                    value = notes, onValueChange = { notes = it.take(300) },
                    label = { Text("Notas") }, placeholder = { Text("Lo que quieras recordar…") },
                    minLines = 2, maxLines = 4, keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().tecladoConOk(), colors = coloresCampo(), shape = Forma.Portada
                )
            }
        },
        confirmButton = {
            BotonTexto(onClick = {
                onSave(t.copy(score = score, favorite = fav, notes = notes.trim())) // sin tocar updatedAt: no cambia el orden de «Continuar viendo»
            }) { Text("Guardar") }
        },
        dismissButton = { BotonTexto(onClick = onDismiss) { Text("Cancelar") } },
    )
}


/** Temporada (o película) que todavía no se estrena: cuándo sale y «Avísame cuando salga». */
@Composable
private fun PremiereCard(p: Production, accent: Color) {
    val g = LocalGraph.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val on = p.id in g.prefs.premiereWatch
    val zone = java.time.ZoneId.of("America/Santiago")
    val es = java.util.Locale.forLanguageTag("es-CL")
    val whenText = p.nextAiringAt?.takeIf { p.nextEpisode == 1 }?.let { "Se estrena el ${chileTime(it)} (hora de Chile)" }
        ?: p.startDate?.let { d ->
            runCatching {
                when (d.length) {
                    10 -> "Se estrena el " + java.time.LocalDate.parse(d).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", es))
                    7 -> "Se estrena en " + java.time.YearMonth.parse(d).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", es))
                    else -> "Se estrena en $d"
                }
            }.getOrNull()
        } ?: p.season?.let { "Se estrena en $it" } ?: "Fecha por confirmar"
    GlassCard(Modifier.fillMaxWidth(), radius = 18.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(whenText, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, color = accent)
            Text(
                if (on) "Te aviso apenas se estrene" else "Los episodios aparecen cuando se estrene.",
                color = Pal.Muted, fontSize = Letra.Detalle,
            )
            if (on) GhostButton("Ya no avisar", AppIcons.CampanaNo, onClick = { g.prefs.setPremiereWatch(p.id, false) })
            else PrimaryButton("Avísame cuando salga", AppIcons.Campana, onClick = {
                g.prefs.setPremiereWatch(p.id, true)
                com.mochi.guide.notif.Avisos.schedule(context)
                p.nextAiringAt?.let { com.mochi.guide.notif.Avisos.scheduleAt(context, it * 1000 + 90_000) }
                if (!com.mochi.guide.notif.Avisos.canNotify(context)) toast(context, "Activa los avisos de Mochi Play en Android")
                else toast(context, "¡Listo! Te aviso cuando salga")
            })
        }
    }
}

