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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.launch
import java.io.File

/** Qué imagen se está eligiendo con el selector de fotos. */
private sealed interface PickTarget {
    data object FranchiseCover : PickTarget
    data object Logo : PickTarget
    data class ProductionCover(val id: Long) : PickTarget
}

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
        runCatching { cabeceras[id]?.requestFocus() }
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
                        val r = g.covers.importCover(uri, "f$franchiseId")
                        if (r == null) toast(context, "No pude leer esa imagen") else {
                            val old = f.coverPath
                            store.write { it.setCover(franchiseId, r.path, r.tint, r.titleColor) }
                            if (old != null && old != r.path) File(old).delete()
                        }
                    }
                    PickTarget.Logo -> {
                        val path = g.covers.importLogo(uri, "f$franchiseId")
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
    // Tele: al abrir la ficha el foco arranca en el botón principal (si no, en la flecha de volver de arriba).
    val primerFoco = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(franchiseId) { if (wideCols) { kotlinx.coroutines.delay(400); runCatching { primerFoco.requestFocus() } } }
    // Tele: si se abrió desde la portada de una temporada (Inicio, Biblioteca), va directo a esa temporada: la despliega,
    // baja hasta ella y le deja el foco (antes había que bajar a buscarla con las flechas).
    LaunchedEffect(franchiseId) {
        val pid = g.ui.produccionPedida ?: return@LaunchedEffect
        g.ui.produccionPedida = null
        if (!wideCols) return@LaunchedEffect
        val p = prods.firstOrNull { it.id == pid } ?: return@LaunchedEffect
        kotlinx.coroutines.delay(450)
        tabChoice = p.kind
        expandedId = p.id
        kotlinx.coroutines.delay(60)
        val filas = filasDe(prods.filter { it.kind == p.kind }, p.id, true)
        val fila = filas.indexOfFirst { row -> row.any { it.id == p.id } }
        if (fila >= 0) list.animateScrollToItem(3 + fila)
        focoPendiente = p.id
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
                                if (fila >= 0) list.animateScrollToItem(3 + fila)
                                focoPendiente = cur.id
                            }
                        }
                    }
                    GlassCard(Modifier.fillMaxWidth(), radius = 20.dp, onClick = irAViendo) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // En dos renglones: con letra grande el título no queda apretado contra el contador.
                            summary.current?.let { cur ->
                                // Etiqueta chica arriba y el título solo: así no queda «Season / 3» partido.
                                Text("VIENDO", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Text(cur.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            } ?: Text(
                                if (summary.inLibrary > 0) "En tu biblioteca" else "Fuera de tu biblioteca",
                                fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            )
                            Text(
                                if (summary.total == 0) "Sin producciones" else "${summary.completed} de ${summary.total} completadas",
                                color = Pal.Muted, fontSize = 12.sp,
                            )
                            ProgressLine(if (summary.total == 0) 0f else summary.completed.toFloat() / summary.total, color = accent)
                            g.sync.progress?.let { Text(it, color = Pal.Muted, fontSize = 12.sp) }
                        }
                    }
                    // En la tele los botones no se estiran a todo el ancho.
                    val anchoBotones = anchoTele()
                    // Tele: la fila lleva también los servicios; si no entran, se desliza con ← →.
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = if (anchoBotones) Modifier.horizontalScroll(rememberScrollState()) else Modifier) {
                        // En el teléfono el botón principal ocupa lo que sobra; en la tele, su ancho natural.
                        val principal = if (anchoBotones) Modifier.widthIn(min = 220.dp).focusRequester(primerFoco) else Modifier.weight(1f)
                        // Mochi Play: «Reproducir» el capítulo que te toca, directo en AnimeAV1. Solo aparece si se sabe con
                        // certeza dónde está (número de MyAnimeList de la parte); si no, queda lo de antes.
                        val aVer = summary.current
                        val epAVer = aVer?.let { p -> p.tracking?.episode?.plus(1)?.takeIf { e -> val t = p.totalEpisodes; t == null || t <= 0 || e <= t } }
                        val enSitio by produceState<com.mochi.guide.domain.Visto.EnSitio?>(null, aVer?.id, epAVer) {
                            value = if (aVer != null && epAVer != null) g.biblioteca.dondeVer(aVer.id, epAVer) else null
                        }
                        var abriendo by remember { mutableStateOf(false) }
                        enSitio?.let { sitio ->
                            PrimaryButton(if (abriendo) "Buscando…" else "Reproducir ep. $epAVer", AppIcons.Play, onClick = {
                                if (!abriendo) {
                                    abriendo = true
                                    com.mochi.player.Motor.reproducirAnime(context, sitio.mal.toLong(), sitio.numero) { abierto, motivo ->
                                        abriendo = false
                                        if (!abierto) toast(context, motivo ?: "No pude abrirlo en AnimeAV1")
                                    }
                                }
                            }, modifier = principal)
                        }
                        // TMPlayer: copia el título y abre TMPlayer directo en su buscador (vos pegás).
                        val tm = remember { com.mochi.guide.integration.TmPlayer.installed(context) }
                        if (enSitio != null) {
                            // Ya hay botón principal: TMPlayer queda al lado, como un servicio más.
                            if (tm && g.prefs.showTmPlayer) GhostButton("TMPlayer", AppIcons.Play, onClick = {
                                copyText(context, f.title)
                                if (!com.mochi.guide.integration.TmPlayer.openSearch(context)) toast(context, "No pude abrir TMPlayer")
                                else toast(context, "Copié «${f.title}»: mantené apretado el buscador y tocá Pegar 🔎")
                            })
                        } else if (tm && !g.prefs.showTmPlayer) {
                            if (!anchoBotones) Box(Modifier.weight(1f))
                        } else if (tm) {
                            PrimaryButton("TMPlayer", AppIcons.Play, onClick = {
                                copyText(context, f.title)
                                if (com.mochi.guide.integration.TmPlayer.openSearch(context)) {
                                    toast(context, "Copié «${f.title}»: mantené apretado el buscador y tocá Pegar 🔎")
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
                Hero(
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
                )
            }
            item(key = "summary") {
                Column(Modifier.padding(horizontal = margenFicha()).appear(1), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!wideCols) resumen()
                    WatchSection(franchiseId, f.title, accent, conBotones = !wideCols)
                    if (f.synopsis.isNotBlank() && !wideCols) ExpandableText(f.synopsis, collapsedLines = 5)
                    f.syncedAt?.let { at -> Text("Datos: AniList · actualizado ${ago(at)}", color = Pal.Muted, fontSize = 11.sp) }
                }
            }
            if (kinds.size > 1) {
                item(key = "tabs") {
                    // Tele: al bajar a las pestañas el foco cae en la elegida.
                    val focosTab = remember(kinds) { kinds.associateWith { androidx.compose.ui.focus.FocusRequester() } }
                    PillRow(padding = PaddingValues(horizontal = margenFicha()), modifier = Modifier.appear(2).volverAlElegido(focosTab.getValue(tab))) {
                        kinds.forEach { k ->
                            Pill(k.tab, k == tab, onClick = { tabChoice = k }, count = prods.count { it.kind == k }, accent = accent, alEnfocar = true, modifier = Modifier.focusRequester(focosTab.getValue(k)))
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
                                .padding(horizontal = if (wideCols) 0.dp else 16.dp)
                                .appear(3 + shown.indexOf(p)),
                        )
                    }
                    }
                }
            }
            item(key = "recs") { Recommendations(f, onOpenOther) }
        }

        // Barra compacta que baja cuando la portada sale de la pantalla.
        AnimatedVisibility(
            visible = collapsed,
            enter = slideInVertically(motion.intOffset()) { -it } + fadeIn(),
            exit = slideOutVertically(motion.intOffset()) { -it } + fadeOut(),
        ) {
            // Sin franja negra: un velo del color del anime que se desvanece hacia abajo.
            val veil = androidx.compose.ui.graphics.lerp(Pal.Bg, f.tint?.let { Color(it) } ?: Pal.Sakura, 0.22f)
            Box(
                Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(0f to veil, 0.72f to veil, 0.86f to veil.copy(alpha = 0.6f), 1f to Color.Transparent)
                )
            ) {
                Row(
                    Modifier.statusBarsPadding().padding(start = if (wideCols) margenFicha() else 12.dp, end = margenFicha(), top = 6.dp, bottom = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RoundIconButton(AppIcons.Back, "Volver", onBack, background = Color(0x1FFFFFFF))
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
    Box(
        Modifier
            .fillMaxWidth()
            .height((heroDp() + 160).dp)
            .graphicsLayer {
                val p = progress()
                // Tele: el ambiente baja rápido a un rastro suave; si no, la portada queda de fantasma detrás de las temporadas.
                alpha = if (wide) 1f - (p * 2.5f).coerceIn(0f, 1f) * 0.8f else 1f - p * 0.7f
                val sc = 1.02f + p * 0.1f
                scaleX = sc
                scaleY = sc
                translationY = -p * size.height * 0.15f
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .blur(blurDp.dp, BlurredEdgeTreatment.Unbounded)
            .drawWithContent {
                drawContent()
                // Se desvanece hacia abajo: deja ver el fondo con el color del anime, sin corte negro.
                drawRect(
                    Brush.verticalGradient(0f to Color.Black, 0.45f to Color.Black, 0.8f to Color.Black.copy(alpha = 0.35f), 1f to Color.Transparent),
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
        // Tele: la panorámica de la temporada que estás viendo (o la primera) de fondo, nítida, sobre el ambiente.
        val store = LocalGraph.current.store
        val fondoId = remember(f.id, store.productions) {
            val prods = store.productionsOf(f.id).filter { it.anilistId != null }
            (prods.filter { it.tracking?.status == com.mochi.guide.data.Status.WATCHING || it.tracking?.status == com.mochi.guide.data.Status.REWATCHING }
                .maxByOrNull { it.tracking!!.updatedAt } ?: prods.firstOrNull())?.anilistId
        }
        FondoPanoramico(
            fondoId,
            Modifier.fillMaxWidth().height((heroDp() * 0.85f).dp).graphicsLayer {
                val p = progress()
                alpha = 1f - (p * 4f).coerceIn(0f, 1f)
                translationY = -p * size.height * 0.15f
            },
        )
    }
    // Sombra suave solo arriba, para los botones. Abajo no hay franja: los textos se adaptan a la imagen.
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .graphicsLayer { alpha = 1f - progress() }
            .background(Brush.verticalGradient(listOf(Color(0x660D0E13), Color.Transparent)))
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
    Box(Modifier.fillMaxWidth().height(heroDp().dp)) {
        Row(
            Modifier.statusBarsPadding().padding(horizontal = margenFicha(), vertical = 8.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RoundIconButton(AppIcons.Back, "Volver", onBack)
            Box(Modifier.weight(1f))
            if (onRefresh != null) RoundIconButton(AppIcons.Refresh, "Actualizar desde AniList", onRefresh)
            Box {
                RoundIconButton(AppIcons.Image, "Imágenes", onClick = { menu = true })
                MenuVidrio(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuItemFoco(
                        text = { Text(if (f.coverPath == null) "Poner portada" else "Cambiar portada") },
                        onClick = { menu = false; onCover() },
                    )
                    MenuItemFoco(
                        text = { Text(if (f.logoPath == null) "Poner logo del título" else "Cambiar logo del título") },
                        onClick = { menu = false; onLogo() },
                    )
                    if (f.logoPath != null) {
                        MenuItemFoco(text = { Text("Quitar logo (usar texto)") }, onClick = { menu = false; onRemoveLogo() })
                    }
                }
            }
            RoundIconButton(AppIcons.Edit, "Editar ficha", onEdit)
        }
        if (anchoTele()) {
            // Tele: la portada completa (vertical, sin recortar) a la derecha de la cabecera.
            Cover(
                f.coverPath, f.tint, f.title,
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 56.dp, top = 80.dp, bottom = 24.dp)
                    .fillMaxHeight()
                    .aspectRatio(2f / 3f)
                    .graphicsLayer { alpha = 1f - (progress() * 4f).coerceIn(0f, 1f) }
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp)),
                initialsSize = 48,
            )
        }
        val teleHero = anchoTele()
        Column(
            // Tele: arranca debajo de la fila de la flecha de volver (con el logo, «FRANQUICIA ✦» quedaba encima de la flecha).
            Modifier.align(Alignment.BottomStart).padding(start = margenFicha(), top = if (teleHero) 72.dp else 16.dp, bottom = 16.dp, end = if (teleHero) 350.dp else 16.dp).appear(0).graphicsLayer {
                // El título sube un poco más lento y se desvanece antes que la lista. En la tele la cabecera lleva los
                // botones: si bajara más lento quedarían encima de «Datos: AniList» y de las pestañas.
                val p = progress()
                translationY = if (teleHero) 0f else p * size.height * 0.35f
                alpha = 1f - (p * if (teleHero) 2.5f else 1.6f).coerceIn(0f, 1f)
            },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val legible = rememberLegible(f.coverPath)
            Text("FRANQUICIA ✦", style = TextStyle(color = legible.text, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, shadow = legible.shadow))
            TitleLogo(f, maxHeight = if (teleHero) 84.dp else 110.dp, fontSize = 32)
            if (f.altTitles.isNotBlank()) {
                Text(f.altTitles, style = TextStyle(color = legible.text, fontSize = 13.sp, shadow = legible.shadow), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (f.genres.isNotBlank()) {
                Text(f.genres, style = TextStyle(color = legible.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, shadow = legible.shadow), maxLines = 1)
            }
            if (f.coverPath == null) Text((if (anchoTele()) "Elegí" else "Tocá") + " el ícono de imagen para ponerle portada o logo", color = Pal.Muted, fontSize = 12.sp)
            if (extra != null) {
                // Tele: la cabecera aprovecha la pantalla: sinopsis, lo que estás viendo y los botones, al lado de la portada.
                if (f.synopsis.isNotBlank()) {
                    ExpandableText(f.synopsis, collapsedLines = 3, modifier = Modifier.padding(top = 6.dp).widthIn(max = 900.dp))
                }
                Box(Modifier.padding(top = 8.dp).widthIn(max = 760.dp)) { extra() }
            }
        }
    }
}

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
fun margenFicha(): androidx.compose.ui.unit.Dp = if (anchoTele()) 40.dp else 16.dp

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
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { open = false },
                title = { Text("Sinopsis 📖", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text, fontSize = 16.sp, lineHeight = 24.sp,
                        modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                    )
                },
                confirmButton = { GhostButton("Listo ✨", null, onClick = { open = false }) },
            )
        }
        Text(
            text,
            color = Pal.Text.copy(alpha = 0.85f), fontSize = fontSize.sp, lineHeight = (fontSize * 1.45f).sp,
            maxLines = collapsedLines, overflow = TextOverflow.Ellipsis,
            // Un poco de aire entre el texto y el aro de foco.
            modifier = modifier.offset(x = (-6).dp).focusRequester(foco).clickFoco(RoundedCornerShape(10.dp)) { open = true }.padding(horizontal = 6.dp, vertical = 4.dp),
        )
        return
    }
    Text(
        text,
        color = Pal.Text.copy(alpha = 0.85f), fontSize = fontSize.sp, lineHeight = (fontSize * 1.45f).sp,
        maxLines = if (open) Int.MAX_VALUE else collapsedLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.clickFoco(RoundedCornerShape(8.dp)) { open = !open }.animateContentSize(LocalMotion.current.bouncy()),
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
    var opinion by remember { mutableStateOf(false) }
    if (opinion && t != null) {
        OpinionDialog(p.title, t, onDismiss = { opinion = false }) { newT -> opinion = false; scope.launch { biblioteca.opinar(p.id, newT.score, newT.favorite, newT.notes) } }
    }

    // Tele: no es la tarjeta entera la que toma el foco sino su cabecera (portada y título): así ↓ llega al estado,
    // al − / + y a los episodios de adentro. En el teléfono se toca la tarjeta, como siempre.
    GlassCard(modifier.fillMaxWidth(), radius = 22.dp, onClick = if (tele) null else onToggle) {
        Row(
            (if (tele) Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp)
                .let { m -> cabecera?.let { m.focusRequester(it) } ?: m }
                .focusProperties { down = if (masOk) masFoco else estadoFoco }
                .clickFoco(RoundedCornerShape(18.dp), onClick = onToggle).padding(6.dp)
            else Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Cover(
                p.coverPath ?: f.coverPath, p.tint ?: f.tint, p.title,
                Modifier.width(58.dp).height(82.dp).clip(RoundedCornerShape(12.dp)), initialsSize = 16,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(p.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (p.parts.size > 1) listOfNotNull("${p.parts.size} partes", total?.let { "$it episodios" })
                    else listOfNotNull(p.season, total?.let { "$it episodios" })).joinToString(" · ").ifEmpty { p.kind.label },
                    color = Pal.Muted, fontSize = 12.sp,
                )
                val relation = when {
                    related != null && p.relation != Relation.ORIGINAL -> "${p.relation.label} de ${related.title}"
                    related != null -> "Relacionada con ${related.title}"
                    p.relation != Relation.ORIGINAL -> p.relation.label
                    else -> null
                }
                if (relation != null) Text(relation, color = Pal.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.scores.isNotEmpty()) {
                    // Una puntuación por fuente, cada una en su escala (nunca se mezclan).
                    Text(
                        "★ " + p.scores.sortedBy { it.source }.joinToString(" · ") { sc ->
                            "${sc.source} ${sc.label()}" + (sc.rank?.let { " (#$it)" } ?: "")
                        },
                        color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                val next = p.nextAiringAt
                if (next != null && p.nextEpisode != null) {
                    Text("Ep. ${p.nextEpisode}: ${chileTime(next)}", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                } else if (p.airingStatus == "NOT_YET_RELEASED") {
                    Text("Todavía no sale… ¡paciencia! 🍵", color = Pal.Muted, fontSize = 12.sp)
                }
            }
        }
        Row(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                FocoSurface(onClick = { menu = true }, color = Color.Transparent, shape = RoundedCornerShape(12.dp), modifier = Modifier.focusRequester(estadoFoco)) {
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge(t?.status)
                        Icon(AppIcons.Chevron, contentDescription = "Cambiar estado", tint = Pal.Muted, modifier = Modifier.size(18.dp))
                    }
                }
                val primeraOpcion = remember { androidx.compose.ui.focus.FocusRequester() }
                LaunchedEffect(menu) { if (menu && tele) { kotlinx.coroutines.delay(200); runCatching { primeraOpcion.requestFocus() } } }
                MenuVidrio(expanded = menu, onDismissRequest = { menu = false }) {
                    Status.entries.forEachIndexed { i, s ->
                        MenuItemFoco(modifier = if (i == 0) Modifier.focusRequester(primeraOpcion) else Modifier, text = {
                            // El estado actual con ✓ en sakura.
                            if (s == t?.status) Text("✓ ${s.label}", color = Pal.Sakura, fontWeight = FontWeight.Bold) else Text(s.label)
                        }, onClick = {
                            menu = false
                            scope.launch { biblioteca.cambiarEstado(p.id, s) }
                        })
                    }
                    if (t != null) {
                        MenuItemFoco(text = { Text("💭 Tu opinión (nota, favorito, notas)") }, onClick = { menu = false; opinion = true })
                        MenuItemFoco(
                            text = { Text("Quitar de la biblioteca", color = Color(0xFFFFB4B4)) },
                            onClick = { menu = false; scope.launch { biblioteca.quitar(p.id) } },
                        )
                    }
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
                    if (p.airingStatus == "NOT_YET_RELEASED" && t.episode == 0) "Pronto 🌸" else Progress.episodeLabel(t, total),
                    fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 10.dp),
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
                    "⭐ Favorito".takeIf { t.favorite },
                    t.notes.takeIf { it.isNotBlank() }?.let { "📝 $it" },
                ).joinToString(" · "),
                color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp).clickFoco(RoundedCornerShape(8.dp)) { opinion = true },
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
        // Sin fecha no cuenta como faltante (si no, una parte sin estrenar haría buscar todo cada vez que abrís).
        val missing = cached.any { it.title.isBlank() && it.airDate?.let { d -> d <= today } == true } ||
            cached.none { it.title.isNotBlank() } ||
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

    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (p.parts.size > 1) {
            // Temporada dividida: en qué temporada de emisión salió cada parte.
            var first = 1
            p.parts.forEachIndexed { i, part ->
                val last = part.episodes?.let { first + it - 1 }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Parte ${i + 1}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = accent)
                    Text(
                        listOfNotNull(part.season, last?.let { "ep. $first–$it" }).joinToString(" · "),
                        color = Pal.Muted, fontSize = 13.sp,
                    )
                }
                first = (last ?: first) + 1
            }
        }
        val facts = listOfNotNull(
            p.studios.takeIf { it.isNotBlank() }?.let { "Estudio: $it" },
            p.ageRating?.let { "Clasificación: $it" },
        )
        if (facts.isNotEmpty()) Text(facts.joinToString(" · "), color = Pal.Muted, fontSize = 12.sp)
        if (traduciendo && g.sync.pareceIngles(p.synopsis)) {
            Text("Pasando la sinopsis al español… 🌸", color = Pal.Muted, fontSize = 13.sp)
        } else if (p.synopsis.isNotBlank()) ExpandableText(p.synopsis, collapsedLines = 4, fontSize = 13)
        if (unreleased) PremiereCard(p, accent)
        if (wantsEpisodes) {
            val list = episodes
            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Buscando los episodios… ⏳ un toquecito", color = Pal.Muted, fontSize = 13.sp)
                }
                error != null -> Text("$error.", color = Color(0xFFFFB4B4), fontSize = 12.sp)
                list.isNullOrEmpty() -> Text(
                    // Texto simple, sin nombres de fuentes ni claves.
                    "Todavía no hay episodios publicados de esta temporada 🍵 Apenas salgan, aparecen acá.",
                    color = Pal.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                )
                else -> {
                    val alternar: (Episode) -> Unit = { e ->
                        val t = p.tracking
                        val notOut = p.nextAiringAt != null && p.nextEpisode?.let { e.number >= it } == true
                        if (notOut && (t?.episode ?: 0) < e.number) {
                            toast(context, "Todavía no sale 🍵 · el ep. ${p.nextEpisode} sale el ${chileTime(p.nextAiringAt!!)}")
                        } else scope.launch {
                            // Tocar uno ya visto lo desmarca (deja el anterior); uno nuevo marca hasta él.
                            if ((t?.episode ?: 0) >= e.number) g.biblioteca.corregir(p.id, e.number - 1)
                            else g.biblioteca.marcar(p.id, e.number, agregar = true)
                        }
                    }
                    val parteTitulo: @Composable (Episode) -> Unit = { e ->
                        partStart(p, e.number)?.let { (n, label) ->
                            Text(
                                listOfNotNull("Parte $n", label).joinToString(" · ").uppercase(),
                                color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(top = if (n > 1) 6.dp else 0.dp),
                            )
                        }
                    }
                    if (anchoTele()) {
                        // Tele: dos columnas de episodios (una sola fila larga desperdiciaba media pantalla). Cada parte
                        // de una temporada dividida arranca su propia fila, con su título.
                        val grupos = mutableListOf<MutableList<Episode>>()
                        list.forEach { e -> if (grupos.isEmpty() || partStart(p, e.number) != null) grupos += mutableListOf(e) else grupos.last() += e }
                        var i = 0
                        // Al bajar a los episodios el foco cae en el próximo que te toca ver (antes, en el ep. 1: con 24
                        // episodios eran 12 flechas). Si ya viste todo, en el primero.
                        val proximo = remember(p.id) { androidx.compose.ui.focus.FocusRequester() }
                        val siguiente = (p.tracking?.episode ?: 0) + 1
                        val objetivo = list.firstOrNull { it.number == siguiente }?.number ?: list.first().number
                        Column(Modifier.volverAlElegido(proximo), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        grupos.forEach { grupo ->
                            parteTitulo(grupo.first())
                            grupo.chunked(2).forEach { fila ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    fila.forEach { e ->
                                        val m = Modifier.weight(1f).appear(i++)
                                        EpisodeRow(e, watched = (p.tracking?.episode ?: 0) >= e.number, accent = accent, modifier = if (e.number == objetivo) m.focusRequester(proximo) else m) { alternar(e) }
                                    }
                                    if (fila.size == 1) Box(Modifier.weight(1f))
                                }
                            }
                        }
                        }
                    } else list.forEachIndexed { i, e ->
                        parteTitulo(e)
                        EpisodeRow(e, watched = (p.tracking?.episode ?: 0) >= e.number, accent = accent, modifier = Modifier.appear(i)) { alternar(e) }
                    }
                }
            }
        }
        if (refreshing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                Text("Buscando títulos que faltan…", color = Pal.Muted, fontSize = 11.sp)
            }
        }
        val sources = episodes.orEmpty().map { it.source }.filter { it.isNotBlank() }.distinct()
        if (sources.isNotEmpty() && wantsEpisodes) {
            Text("Episodios: " + sources.joinToString(" · "), color = Pal.Muted, fontSize = 11.sp)
        }
        // Si quedaron títulos por confirmar, qué respondió cada fuente (para saber por qué).
        val today = java.time.LocalDate.now().toString()
        val missing = episodes.orEmpty().any { it.title.isBlank() && (it.airDate?.let { d -> d <= today } ?: true) }
        g.sync.episodeReport[p.id]?.takeIf { missing && !refreshing && it.isNotBlank() }?.let {
            Text("Fuentes: $it", color = Pal.Muted, fontSize = 11.sp, lineHeight = 15.sp)
        }
        // La última búsqueda quedó a medias (falló la conexión con alguna fuente): se avisa y se puede reintentar.
        if (wantsEpisodes && g.sync.episodiosConFallo[p.id] == true && !refreshing && !loading) {
            Text(
                "Algunas fuentes no respondieron 📡 Se mantuvo lo que ya tenías guardado. Puedes reintentar con «Recargar episodios».",
                color = Pal.Muted, fontSize = 11.sp, lineHeight = 15.sp,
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
private fun EpisodeRow(e: Episode, watched: Boolean, accent: Color, modifier: Modifier, onToggleWatched: () -> Unit) {
    val covers = LocalGraph.current.covers
    var img by remember(e.imageUrl) { mutableStateOf(e.imageUrl?.let { covers.cached(it) }) }
    LaunchedEffect(e.imageUrl) { val u = e.imageUrl; if (u != null && img == null) img = covers.loadRemote(u) }
    var open by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().clickFoco(RoundedCornerShape(16.dp)) { open = !open }.padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(124.dp).height(70.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x14FFFFFF)), contentAlignment = Alignment.Center) {
            val b = img
            if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Text("${e.number}", color = Pal.Muted, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            if (watched) Box(Modifier.fillMaxSize().background(Color(0x660D0E13)))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val upcoming = e.airDate?.let { it > java.time.LocalDate.now().toString() } == true
            Text("Episodio ${e.number}", color = if (watched) accent else Pal.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(
                e.title.ifBlank { "Título por confirmar" },
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = if (open) 4 else 2, overflow = TextOverflow.Ellipsis,
                color = if (e.title.isBlank() || upcoming) Pal.Muted else Pal.Text,
            )
            if (upcoming) {
                Text("Se estrena el ${shortDate(e.airDate!!)}", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            } else if (e.synopsis.isNotBlank()) {
                Text(e.synopsis, color = Pal.Muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
            }
        }
        FocoSurface(
            onClick = onToggleWatched,
            shape = CircleShape,
            color = if (watched) accent else Color(0x14FFFFFF),
            contentColor = if (watched) Pal.OnAccent else Pal.Muted,
            modifier = Modifier.size(36.dp).semantics { contentDescription = if (watched) "Visto (tocá para desmarcar)" else "Marcar como visto" },
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
        }
    }
}

@Composable
private fun Stepper(icon: ImageVector, label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocoSurface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Color(0x14FFFFFF),
        contentColor = if (enabled) Pal.Text else Pal.Muted.copy(alpha = 0.4f),
        modifier = modifier.size(44.dp).semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
    }
}

private val CHILE: java.time.ZoneId = java.time.ZoneId.of("America/Santiago")
private val ES = java.util.Locale.forLanguageTag("es-CL")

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
        ServiceButton(s.nombre, logo, compacto = true) { com.mochi.guide.integration.AbrirServicio.abrir(context, s, title)?.let { toast(context, it) } }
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
                com.mochi.guide.integration.AbrirServicio.abrir(context, s, title)?.let { toast(context, it) }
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
            onClick = onClick, shape = CircleShape, color = Color(0x14FFFFFF), contentColor = Pal.Text,
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x29FFFFFF)),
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
        shape = RoundedCornerShape(24.dp),
        color = Color(0x14FFFFFF),
        contentColor = Pal.Text,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x29FFFFFF)),
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Ver en $name" },
    ) {
        Row(
            // Compacto (fila de la cabecera en la tele): solo el logo del servicio, así entran todos en la fila.
            Modifier.padding(start = if (compacto) 4.dp else 8.dp, end = if (compacto) 4.dp else 16.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val b = img
            if (b != null) {
                androidx.compose.foundation.Image(
                    b, contentDescription = null,
                    modifier = Modifier.size(if (compacto) 40.dp else 32.dp).clip(RoundedCornerShape(if (compacto) 20.dp else 9.dp)),
                )
            } else {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(Color(0x22FFFFFF)), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            if (!compacto) Text(name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
        }
    }
}

@Composable
private fun WhereToWatchCard(at: Long, where: com.mochi.guide.net.Tmdb.WhereToWatch?, failed: Boolean, accent: Color) {
    val context = LocalContext.current
    GlassCard(Modifier.fillMaxWidth(), radius = 20.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("DÓNDE VER EN CHILE", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            val list = where?.providers.orEmpty()
            if (list.isEmpty()) {
                Text(
                    if (where == null) "Todavía no sé dónde verla en Chile 🤔" else "No figura en ninguna plataforma de Chile por ahora.",
                    color = Pal.Muted, fontSize = 13.sp,
                )
            } else {
                list.groupBy { it.type }.forEach { (type, ps) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(type, color = Pal.Muted, fontSize = 12.sp, modifier = Modifier.width(118.dp))
                        Text(ps.map { it.name }.filterNot { it.contains("Amazon Channel", true) || it.contains("Apple TV Channel", true) }.distinct().joinToString(", "), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    }
                }
            }
            Text(
                "Según JustWatch · ${ago(at)}" + if (failed) " · sin conexión" else "",
                color = Pal.Muted, fontSize = 11.sp,
                // Tele: no toma el foco (no hay navegador que abrir): una parada menos del control.
                modifier = if (where?.link != null && !anchoTele()) Modifier.clickFoco(RoundedCornerShape(8.dp)) {
                    runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(where.link)))
                    }
                } else Modifier,
            )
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
            Text("SI TE GUSTA ESTA SERIE", color = Pal.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Te puede gustar 💫", style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
        }
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = margenFicha()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
        Text("Sugerencias de la comunidad de AniList.", color = Pal.Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = margenFicha()))
    }
}

/** «aaaa-mm-dd» → «vie 11 dic». */
private fun shortDate(iso: String): String = runCatching {
    java.time.LocalDate.parse(iso.take(10)).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", ES))
}.getOrDefault(iso)


/** Tu opinión de una producción: nota del 1 al 10 (o sin nota), favorito y notas. No cambia el progreso. */
@Composable
private fun OpinionDialog(title: String, t: Tracking, onDismiss: () -> Unit, onSave: (Tracking) -> Unit) {
    var score by remember { mutableStateOf(t.score) }
    var fav by remember { mutableStateOf(t.favorite) }
    var notes by remember { mutableStateOf(t.notes) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Qué te pareció? 💭", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(title, color = Pal.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    when (score) {
                        null -> "Sin nota todavía"
                        in 1..3 -> "★ $score/10 · meh 😑"
                        in 4..6 -> "★ $score/10 · estuvo bien 🙂"
                        in 7..8 -> "★ $score/10 · ¡muy bueno! ✨"
                        else -> "★ $score/10 · ¡obra maestra! 😭💖"
                    },
                    fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                )
                // Tele: ← → cambian la nota de a un punto y ↑ ↓ pasan a lo de arriba/abajo (sin quedar atrapado).
                androidx.compose.material3.Slider(
                    value = (score ?: 0).toFloat(),
                    onValueChange = { v -> score = v.toInt().takeIf { it > 0 } },
                    valueRange = 0f..10f, steps = 9,
                    modifier = Modifier.deslizadorConControl((score ?: 0).toFloat(), 0f..10f, { v -> score = v.toInt().takeIf { it > 0 } }, pasoFijo = 1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("⭐ Favorito", Modifier.weight(1f), fontSize = 15.sp)
                    androidx.compose.material3.Switch(checked = fav, onCheckedChange = { fav = it })
                }
                androidx.compose.material3.OutlinedTextField(
                    value = notes, onValueChange = { notes = it.take(300) },
                    label = { Text("Notas 📝") }, placeholder = { Text("Lo que quieras recordar…") },
                    minLines = 2, maxLines = 4, keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().tecladoConOk(),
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


/** Temporada (o película) que todavía no se estrena: cuándo sale y «Avisame cuando salga». */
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
        } ?: p.season?.let { "Se estrena en $it" } ?: "Fecha por confirmar 🤞"
    GlassCard(Modifier.fillMaxWidth(), radius = 18.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(whenText, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = accent)
            Text(
                if (on) "Te aviso apenas se estrene 🔔" else "Los episodios aparecen cuando se estrene.",
                color = Pal.Muted, fontSize = 12.sp,
            )
            if (on) GhostButton("🔕 Ya no avisar", null, onClick = { g.prefs.setPremiereWatch(p.id, false) })
            else PrimaryButton("🔔 Avisame cuando salga", null, onClick = {
                g.prefs.setPremiereWatch(p.id, true)
                com.mochi.guide.notif.Avisos.schedule(context)
                p.nextAiringAt?.let { com.mochi.guide.notif.Avisos.scheduleAt(context, it * 1000 + 90_000) }
                if (!com.mochi.guide.notif.Avisos.canNotify(context)) toast(context, "Activá los avisos de Mochi Guide en Android 🙏")
                else toast(context, "¡Listo! Te aviso cuando salga 🔔")
            })
        }
    }
}

