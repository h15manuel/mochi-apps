package com.mochi.guide.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochi.guide.data.Capitulos
import com.mochi.guide.data.Episode
import com.mochi.guide.domain.SePuedeVer
import com.mochi.guide.domain.intentar
import kotlinx.coroutines.launch
import com.mochi.player.Motor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Las últimas fichas leídas: al volver de otra temporada, la lista está completa desde el principio y queda donde estaba. */
private val leidas = object : LinkedHashMap<String, Pair<Motor.SerieAv1, Map<Int, Capitulos.Capitulo>>>() {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Motor.SerieAv1, Map<Int, Capitulos.Capitulo>>>?) = size > 8
}

/**
 * Una serie de AnimeAV1. Si está en tu catálogo (por su número de MyAnimeList, nunca por el nombre) abre su ficha de
 * siempre con [onFicha]; si no, muestra esta: lo que publica AnimeAV1, con los mismos capítulos y botones.
 */
@Composable
fun FichaAv1(clave: String, onBack: () -> Unit, onFicha: (franquicia: Long, produccion: Long?) -> Unit, onOtra: (String) -> Unit, onBuscar: (String) -> Unit) {
    val g = LocalGraph.current
    val context = LocalContext.current
    val tele = anchoTele()
    var serie by remember(clave) { mutableStateOf<Motor.SerieAv1?>(leidas[clave]?.first) }
    var error by remember(clave) { mutableStateOf<String?>(null) }
    var intento by remember(clave) { mutableIntStateOf(0) }
    var nombres by remember(clave) { mutableStateOf<Map<Int, Capitulos.Capitulo>>(leidas[clave]?.second.orEmpty()) }
    var cambio by remember(clave) { mutableIntStateOf(0) }
    val vuelta = vueltas()

    suspend fun enCatalogo(mal: Long): Boolean {
        val s = intentar { g.capitulos.serie(mal.toInt(), 1.0) }.getOrNull() ?: return false
        onFicha(s.franchiseId, s.temporadas.firstOrNull { it.actual }?.productionId)
        return true
    }
    LaunchedEffect(clave, intento) {
        error = null
        val sabido = withContext(Dispatchers.IO) { g.biblioteca.malDeSitio(clave) }
        if (sabido > 0 && enCatalogo(sabido)) return@LaunchedEffect
        val r = withContext(Dispatchers.IO) { intentar { Motor.serieAv1(clave) } }
        val s = r.getOrNull()
        if (s == null) { error = if (r.isSuccess) "Esta serie ya no está en AnimeAV1." else "No pude leer la serie. Revisa la conexión."; return@LaunchedEffect }
        if (s.mal > 0 && s.mal != sabido && enCatalogo(s.mal)) return@LaunchedEffect
        serie = s
        val leidos = g.capitulos.sueltos(s.mal.toInt()).associateBy { it.numero }
        if (leidos.isNotEmpty()) nombres = leidos
        leidas[clave] = s to nombres
    }

    // Lo visto y por dónde vas: se vuelve a leer al volver del video y al marcar.
    var vistos by remember(clave) { mutableStateOf<Set<String>>(emptySet()) }
    var avances by remember(clave) { mutableStateOf<Map<String, Motor.Avance>>(emptyMap()) }
    LaunchedEffect(clave, serie, vuelta, cambio) {
        if (serie == null) return@LaunchedEffect
        withContext(Dispatchers.IO) { g.biblioteca.vistosEnSitio(clave) to Motor.avancesDe(context, clave) }.let { (v, a) ->
            vistos = v + a.filterValues { it.terminado }.keys
            avances = a
        }
    }

    val foco = remember { FocusRequester() }
    val hayFicha = serie != null   // al ponerse al día no se vuelve a pedir el foco
    LaunchedEffect(hayFicha, error != null && !hayFicha) { if (tele && (hayFicha || error != null)) { kotlinx.coroutines.delay(200); runCatching { foco.requestFocus() } } }
    val lista = rememberLazyListState()
    val margen = Modifier.padding(horizontal = margenFicha())

    Box(Modifier.fillMaxSize()) {
        Fondo(serie?.fondo ?: serie?.imagen) {
            if (lista.firstVisibleItemIndex > 0) 1f else (lista.firstVisibleItemScrollOffset / (lista.layoutInfo.viewportSize.height * 0.4f).coerceAtLeast(1f)).coerceAtMost(1f)
        }
        LazyColumn(state = lista, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "cabecera") {
                Column(margen.statusBarsPadding().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoundIconButton(AppIcons.Back, "Volver", onBack)
                    Spacer(Modifier.height(if (tele) 60.dp else 120.dp))
                    val s = serie
                    if (s != null) {
                        Text(s.titulo, style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                s.anio.takeIf { it.isNotEmpty() },
                                when (s.capitulos.size) { 0 -> "sin capítulos todavía"; 1 -> "1 capítulo"; else -> "${s.capitulos.size} capítulos" },
                                "en emisión".takeIf { s.emision },
                            ).joinToString(" · "),
                            color = Pal.Muted, fontSize = Letra.Detalle,
                        )
                        Botones(s, vistos, avances, foco, onBuscar, onFicha)
                        if (s.resumen.isNotBlank()) ExpandableText(s.resumen, collapsedLines = 4)
                    }
                }
            }
            val s = serie
            if (s == null) item(key = "estado") {
                val e = error
                if (e != null) EmptyNote("No se pudo abrir", e, modifier = margen, action = { PrimaryButton("Reintentar", AppIcons.Refresh, onClick = { intento++ }, modifier = Modifier.focusRequester(foco)) })
                else Row(margen, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
                    Text("Cargando los capítulos…", color = Pal.Muted, fontSize = Letra.Detalle)
                }
            } else {
                if (s.otras.isNotEmpty()) item(key = "temporadas") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Otras temporadas", margen, style = MaterialTheme.typography.titleMedium)
                        PillRow(padding = PaddingValues(horizontal = margenFicha())) {
                            s.otras.forEach { o -> Pill(o.titulo + if (o.anio.isEmpty()) "" else " · ${o.anio}", false, onClick = { onOtra(o.clave) }) }
                        }
                    }
                }
                if (s.capitulos.isEmpty()) item(key = "vacio") { Text("Cuando salga el primero, aparece aquí.", margen, color = Pal.Muted, fontSize = Letra.Detalle) }
                val orden = if (g.prefs.capitulosAlReves) s.capitulos.asReversed() else s.capitulos
                items(orden, key = { it.numero }) { c ->
                    val dato = c.numero.toIntOrNull()?.let { nombres[it] }
                    CapituloFila(
                        Episode(0, dato?.titulo.orEmpty(), "", dato?.imagen ?: c.imagen, dato?.fecha),
                        watched = c.numero in vistos, accent = acento(), ver = SePuedeVer.Si, avance = avances[c.numero], abriendo = false,
                        modifier = margen, numero = c.numero,
                        onVer = { Motor.reproducirDe(context, clave, c.numero) },
                        onToggleWatched = { g.biblioteca.marcarEnSitio(clave, c.numero, c.numero !in vistos); cambio++ },
                    )
                }
            }
        }
        BarraFicha(lista, serie?.titulo, onBack)
    }
}

/** Seguir (o el que toca), aviso de capítulos nuevos, orden de la lista y cómo pasarla a tu biblioteca. */
@Composable
private fun Botones(s: Motor.SerieAv1, vistos: Set<String>, avances: Map<String, Motor.Avance>, foco: FocusRequester, onBuscar: (String) -> Unit, onFicha: (Long, Long?) -> Unit) {
    val g = LocalGraph.current
    val context = LocalContext.current
    val tele = anchoTele()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var poniendo by remember(s) { mutableStateOf(false) }
    // ¿Ya está en «Viendo»? Entonces el mismo botón silencia o vuelve a avisar.
    val seguida by androidx.compose.runtime.produceState<com.mochi.guide.data.Avisador.Seguida?>(null, s, g.store.productions, g.store.silenciadas) {
        value = intentar { g.avisador.deMal(s.mal.toInt()) }.getOrNull()
    }
    // Una sola regla: te aviso de lo que está en «Viendo». Sin su número no se puede ubicar en tu biblioteca: queda el aviso de antes.
    fun avisar() {
        if (poniendo) return
        if (s.mal <= 0) { Motor.avisar(context, s, true); toast(context, "Te aviso cuando salga un capítulo nuevo"); return }
        poniendo = true
        scope.launch {
            val r = intentar { g.avisador.avisarme(s.mal.toInt()) }
            poniendo = false
            r.onSuccess { (f, p) -> toast(context, "Está en «Viendo»: te aviso de cada capítulo nuevo"); onFicha(f, p) }
                .onFailure { toast(context, it.message ?: "No pude activar el aviso") }
        }
    }
    val permiso = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) avisar() else toast(context, "Sin el permiso de notificaciones no puedo avisarte")
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Solo cuenta lo último que viste de la serie: un capítulo viejo a medias no tapa al que sigue.
        val aMedias = avances.entries.firstOrNull()?.takeIf { !it.value.terminado && it.value.posMs > 0 }?.key
        val toca = elQueToca(s.capitulos.map { it.numero }, vistos, aMedias)
        LaunchedEffect(toca?.first) { toca?.let { Motor.prepararDe(s.clave, it.first) } }
        toca?.let { (n, texto) ->
            PrimaryButton(texto, AppIcons.Play, onClick = { Motor.reproducirDe(context, s.clave, n) }, modifier = Modifier.focusRequester(foco))
        }
        GhostButton("Agregar a mi biblioteca", AppIcons.Plus, onClick = { onBuscar(s.titulo) })
        val ya = seguida
        if (ya != null) GhostButton(if (ya.silenciada) "Volver a avisarme" else "Silenciar avisos", if (ya.silenciada) AppIcons.Campana else AppIcons.CampanaNo, onClick = { scope.launch { g.avisador.silenciar(ya.id, !ya.silenciada) } })
        else if (s.emision || s.capitulos.isEmpty()) GhostButton(if (poniendo) "Un momento…" else "Avisarme", AppIcons.Campana, onClick = {
            val falta = android.os.Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            if (falta) permiso.launch(android.Manifest.permission.POST_NOTIFICATIONS) else avisar()
        })
        if (s.capitulos.size > 6) GhostButton(if (g.prefs.capitulosAlReves) "Primero el 1" else "Primero el último", null, onClick = { g.prefs.updateCapitulosAlReves(!g.prefs.capitulosAlReves) })
    }
}

/**
 * Qué ofrece el botón grande: el que quedó a medias, el que sigue al último visto o, si ya los viste todos, el último
 * otra vez. [numeros] en orden; [aMedias]: lo último que viste, si quedó sin terminar. null si no hay capítulos.
 */
internal fun elQueToca(numeros: List<String>, vistos: Set<String>, aMedias: String?): Pair<String, String>? {
    if (numeros.isEmpty()) return null
    aMedias?.takeIf { it in numeros }?.let { return it to "Seguir ep. $it" }
    val ultimo = numeros.indexOfLast { it in vistos }
    numeros.getOrNull(ultimo + 1)?.let { return it to "Reproducir ep. $it" }
    return numeros.last().let { it to "Ver de nuevo el $it" }
}

/** La imagen grande detrás de la cabecera de una ficha. [sale]: 0 = arriba del todo, 1 = ya se deslizó. */
@Composable
internal fun Fondo(url: String?, sale: () -> Float) {
    val covers = LocalGraph.current.covers
    var img by remember(url) { mutableStateOf(url?.let { covers.cached(it) }) }
    LaunchedEffect(url) { if (url != null && img == null) img = covers.loadRemote(url, 1280) }
    // Se va con la lista (los capítulos no quedan escritos sobre la imagen) y se funde con el fondo de la app, sin corte.
    Box(Modifier.fillMaxWidth().height(if (anchoTele()) 420.dp else 340.dp).graphicsLayer {
        val p = sale()
        alpha = 1f - p; translationY = -p * size.height * 0.4f
        compositingStrategy = CompositingStrategy.Offscreen
    }.drawWithContent {
        drawContent()
        drawRect(Pal.SobreImagen, blendMode = BlendMode.SrcAtop)
        drawRect(Brush.verticalGradient(0f to Color.Black, 0.5f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }) {
        img?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** Al bajar por una ficha en el teléfono: un velo tras la hora, con Volver y el nombre a mano (igual que en la de anime). */
@Composable
internal fun BarraFicha(lista: androidx.compose.foundation.lazy.LazyListState, titulo: String?, onBack: () -> Unit) {
    if (anchoTele()) return
    val alto = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
    val bajo by remember(lista) { androidx.compose.runtime.derivedStateOf { lista.firstVisibleItemIndex > 0 || lista.firstVisibleItemScrollOffset > alto } }
    androidx.compose.animation.AnimatedVisibility(bajo, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Pal.Bg, 0.84f to Pal.Bg, 1f to androidx.compose.ui.graphics.Color.Transparent))
                .statusBarsPadding().padding(start = margenFicha(), end = margenFicha(), top = 6.dp, bottom = 24.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            RoundIconButton(AppIcons.Back, "Volver", onBack, background = Pal.CardStrong)
            androidx.compose.material3.Text(
                titulo.orEmpty(), style = androidx.compose.material3.MaterialTheme.typography.titleMedium, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        }
    }
}
