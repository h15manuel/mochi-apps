package com.mochi.guide.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.guide.domain.Progress
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val esCL: Locale = Locale.forLanguageTag("es-CL")

// ───────────────────────────── Calendario ─────────────────────────────

// ───────────────────────────── Biblioteca ─────────────────────────────

@Composable
fun LibraryScreen(onOpen: (Long) -> Unit, onRecap: () -> Unit = {}, onEnVivo: () -> Unit = {}) {
    val store = LocalGraph.current.store
    var status by rememberSaveable { mutableStateOf(Status.WATCHING) }
    var favOnly by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(0) }
    val tracked = store.productions.filter { it.tracking != null }
    // 6.0: «Sin estado» = lo que está en tu catálogo sin seguimiento (antes se recorría en Explorar sin escribir).
    var sinEstado by rememberSaveable { mutableStateOf(false) }
    val sueltas = store.productions.filter { it.tracking == null }
    val base = if (favOnly) tracked.filter { it.tracking!!.favorite } else tracked.filter { it.tracking!!.status == status }
    val shown = if (sinEstado) sueltas.sortedBy { (store.franchise(it.franchiseId)?.title ?: it.title).lowercase() } else when (sort) {
        1 -> base.sortedWith(compareByDescending<Production> { it.tracking!!.score ?: -1 }.thenByDescending { it.tracking!!.updatedAt })
        2 -> base.sortedBy { (store.franchise(it.franchiseId)?.title ?: it.title).lowercase() }
        3 -> base.sortedByDescending { Progress.fraction(it.tracking, it.totalEpisodes) ?: 0f }
        else -> base.sortedByDescending { it.tracking!!.updatedAt }
    }
    val franchiseCount = tracked.map { it.franchiseId }.distinct().size

    LazyVerticalGrid(
        // 2 columnas en el teléfono; en la tele entran 5.
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Biblioteca", style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (tracked.isEmpty()) "Vacía por ahora" else "${tracked.size} ${if (tracked.size == 1) "producción" else "producciones"} · " +
                        "$franchiseCount ${if (franchiseCount == 1) "franquicia" else "franquicias"}",
                    color = Pal.Muted, fontSize = Letra.Detalle,
                )
            }
        }
        // 6.0: Biblioteca es tu anime; lo demás tuyo (canales y videos) tiene su propia pantalla, con un solo botón.
        item(span = { GridItemSpan(maxLineSpan) }) {
            val context = LocalContext.current
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Acceso(AppIcons.Tv, EN_VIVO_Y_VIDEOS, Modifier.weight(1f).recordarFoco("envivo"), onEnVivo) { LogosDeCanales() }
                    if (tracked.isNotEmpty()) Acceso(AppIcons.Historia, "Tu Recap", Modifier.weight(1f), onRecap) {
                        tracked.sortedByDescending { it.tracking!!.updatedAt }.mapNotNull { it.coverPath ?: store.franchise(it.franchiseId)?.coverPath }.distinct().take(2).forEach { c ->
                            Cover(c, null, "", Modifier.size(width = 34.dp, height = 46.dp).clip(Forma.Chica))
                        }
                    }
                }
                // Provisional: lo del reproductor que todavía no se muda (cartelera y sus ajustes).
                FocoSurface(onClick = { com.mochi.player.Motor.abrirPortada(context) }, shape = Forma.Portada, color = Pal.Card, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Reproductor", style = MaterialTheme.typography.labelLarge)
                        Text("Cartelera y ajustes", color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Icon(AppIcons.Avanza, contentDescription = null, tint = Pal.Muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            // Tele: sin los filtros vacíos («Pendiente 0»…): eran paradas del control que no llevaban a nada.
            val teleFiltros = anchoTele()
            // Tele: al bajar a los filtros el foco cae en el elegido (siempre está a la vista, aunque tenga 0).
            val focoFav = remember { androidx.compose.ui.focus.FocusRequester() }
            val focosEstado = remember { Status.entries.associateWith { androidx.compose.ui.focus.FocusRequester() } }
            val focoSueltas = remember { androidx.compose.ui.focus.FocusRequester() }
            PillRow(modifier = Modifier.volverAlElegido(if (sinEstado) focoSueltas else if (favOnly) focoFav else focosEstado.getValue(status))) {
                val favs = tracked.count { it.tracking!!.favorite }
                if (!teleFiltros || favs > 0 || favOnly) Pill("Favoritos", favOnly && !sinEstado, icono = AppIcons.EstrellaLlena, onClick = { sinEstado = false; favOnly = !favOnly }, count = favs, modifier = Modifier.focusRequester(focoFav))
                Status.entries.forEach { s ->
                    val n = tracked.count { it.tracking!!.status == s }
                    if (!teleFiltros || n > 0 || (!favOnly && !sinEstado && s == status)) {
                        Pill(s.label, !favOnly && !sinEstado && s == status, onClick = { favOnly = false; sinEstado = false; status = s }, count = n, alEnfocar = true, modifier = Modifier.focusRequester(focosEstado.getValue(s)))
                    }
                }
                if (sueltas.isNotEmpty() || sinEstado) Pill("Sin estado", sinEstado, onClick = { favOnly = false; sinEstado = true }, count = sueltas.size, alEnfocar = true, modifier = Modifier.focusRequester(focoSueltas))
            }
        }
        // «Sin estado» va siempre por nombre: el orden ahí no haría nada, así que no sale (regla 3)
        if (!sinEstado && shown.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            var elegir by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (favOnly) "Favoritos" else status.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Pill(ORDENES[sort.coerceIn(0, 3)].first, false, onClick = { elegir = true }, icono = AppIcons.Orden, abre = true)
            }
            if (elegir) HojaMenu("Ordenar por", ORDENES.mapIndexed { i, (nombre, icono) -> Accion(nombre, icono, elegida = sort == i) { sort = i; elegir = false } }) { elegir = false }
        }
        if (shown.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyNote(
                    if (sinEstado) "Todo tu catálogo tiene estado" else if (favOnly) "Todavía no tienes favoritos" else "Nada en «${status.label}»",
                    if (sinEstado) "Lo que abras en Explorar sin ponerle estado aparece aquí."
                    else if (tracked.isEmpty()) "Agrega producciones desde la ficha de cada anime para empezar tu biblioteca."
                    else "Cuando cambies el estado de una producción a «${status.label}», aparece aquí.",
                )
            }
        } else {
            items(shown, key = { it.id }) { p -> Box(Modifier.recordarFoco("p${p.id}").appear(shown.indexOf(p))) { LibraryCard(p, onOpen) } }
        }
    }
}

private val ORDENES = listOf("Recientes" to AppIcons.Reloj, "Mi nota" to AppIcons.Estrella, "A–Z" to AppIcons.Letras, "Progreso" to AppIcons.Avance)

/** Entrada a otra pantalla de lo tuyo, con una muestra de lo que hay adentro. */
@Composable
private fun Acceso(icono: androidx.compose.ui.graphics.vector.ImageVector, titulo: String, modifier: Modifier, onClick: () -> Unit, muestra: @Composable () -> Unit) {
    GlassCard(modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().height(124.dp).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Icon(icono, contentDescription = null, modifier = Modifier.size(24.dp))
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) { muestra() }
            }
            Box(Modifier.weight(1f))
            Text(titulo, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Los logos de los últimos canales que viste. */
@Composable
private fun LogosDeCanales() {
    val context = LocalContext.current
    val logos by androidx.compose.runtime.produceState(emptyList<androidx.compose.ui.graphics.ImageBitmap>()) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val r = com.mochi.player.Canales.resumen(context)
            (r.favoritos + r.recientes).distinctBy { it.clave }.take(4).mapNotNull { k -> (com.mochi.player.Canales.logoListo(k) ?: com.mochi.player.Canales.logo(context, k))?.asImageBitmap() }.take(2)
        }
    }
    logos.forEach { b ->
        androidx.compose.foundation.Image(b, contentDescription = null, modifier = Modifier.size(46.dp).clip(Forma.Chica).background(Pal.Alta).padding(5.dp))
    }
}

@Composable
private fun LibraryCard(p: Production, onOpen: (Long) -> Unit) {
    val g = LocalGraph.current
    val f = g.store.franchise(p.franchiseId) ?: return
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        Modifier.tarjetaClic(source, Forma.Portada) { g.ui.produccionPedida = p.id; onOpen(f.id) },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Cover(p.coverPath ?: f.coverPath, p.tint ?: f.tint, f.title, Modifier.fillMaxWidth().aspectRatio(0.78f).anilloPortada(source, Forma.Portada).clip(Forma.Portada), initialsSize = 40)
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Tele: el logo de la serie (su tipografía) en vez del nombre escrito, igual que en Explorar.
                if (anchoTele() && f.logoPath != null) Box(Modifier.weight(1f, fill = false).padding(vertical = 2.dp)) { TitleLogo(f, maxHeight = 48.dp, fontSize = 14, maxLines = 1) }
                else Text(f.title, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                p.tracking?.let { t ->
                    if (t.favorite) Icon(AppIcons.EstrellaLlena, contentDescription = "Favorito", tint = acento(), modifier = Modifier.padding(start = 6.dp).size(13.dp))
                    t.score?.let { Text("$it", color = acento(), fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(start = 6.dp)) }
                }
            }
            Text(p.title, color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Sin estrenar y sin ver nada: «Todavía no sale» en vez de «Ep. 0».
            val sinEstrenar = p.airingStatus == "NOT_YET_RELEASED" && (p.tracking?.episode ?: 0) == 0
            val fr = Progress.fraction(p.tracking, p.totalEpisodes)
            if (fr != null && !sinEstrenar) ProgressLine(fr, Modifier.weight(1f), height = 5.dp, color = f.titleColorOrDefault())
            Text(if (sinEstrenar) "Todavía no sale" else Progress.episodeLabel(p.tracking, p.totalEpisodes), color = Pal.Muted, fontSize = Letra.Minimo, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ───────────────────────────── Ajustes ─────────────────────────────
