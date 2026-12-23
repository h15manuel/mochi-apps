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
fun LibraryScreen(onOpen: (Long) -> Unit, onRecap: () -> Unit = {}) {
    val store = LocalGraph.current.store
    val context = LocalContext.current
    // 6.0: Biblioteca es «¿qué es mío?»: tu anime, tus canales y tus videos, con un filtro arriba.
    var seccion by rememberSaveable { mutableStateOf(0) }   // 0 Anime · 1 Canales · 2 Videos
    var vuelta by remember { mutableStateOf(0) }
    val ciclo = (context as? androidx.activity.ComponentActivity)?.lifecycle
    androidx.compose.runtime.DisposableEffect(ciclo) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vuelta++ }
        ciclo?.addObserver(o)
        onDispose { ciclo?.removeObserver(o) }
    }
    val listas by androidx.compose.runtime.produceState<List<com.mochi.player.Motor.Lista>?>(null, seccion, vuelta) {
        if (seccion == 1) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.listas(context) }
    }
    val favoritos by androidx.compose.runtime.produceState(emptyList<com.mochi.player.Motor.Canal>(), seccion, vuelta) {
        if (seccion == 1) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.canalesFavoritos(context) }
    }
    val historial by androidx.compose.runtime.produceState<List<com.mochi.player.Motor.Visto>?>(null, seccion, vuelta) {
        if (seccion == 2) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.historial(context, 60) }
    }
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(
                    when {
                        tracked.isEmpty() -> "Vacía por ahora"
                        else -> "${tracked.size} ${if (tracked.size == 1) "producción" else "producciones"} · " +
                            "$franchiseCount ${if (franchiseCount == 1) "franquicia" else "franquicias"}"
                    },
                    color = Pal.Muted, fontSize = 13.sp,
                )
                Text("Biblioteca", style = MaterialTheme.typography.headlineMedium)
            }
        }
        // Provisional: entrada a lo del reproductor que todavía no se mudó (agregar listas IPTV, películas y series de TMDB).
        // Se retira cuando eso tenga su lugar; Canales y Videos ya están en el filtro de abajo.
        item(span = { GridItemSpan(maxLineSpan) }) {
            val context = LocalContext.current
            GlassCard(Modifier.fillMaxWidth(), radius = 22.dp, onClick = { com.mochi.player.Motor.abrirPortada(context) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Reproductor", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        Text("Agregar listas IPTV, películas y series, y lo que falta mudar.", color = Pal.Muted, fontSize = 12.sp)
                    }
                    Text("▶", fontSize = 22.sp, color = acento())
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            val focos = remember { List(3) { androidx.compose.ui.focus.FocusRequester() } }
            PillRow(modifier = Modifier.volverAlElegido(focos[seccion.coerceIn(0, 2)])) {
                listOf("🌸 Anime", "📺 Canales", "🎞 Videos").forEachIndexed { i, label ->
                    Pill(label, seccion == i, onClick = { seccion = i }, alEnfocar = true, modifier = Modifier.focusRequester(focos[i]))
                }
            }
        }
        if (seccion == 1) {
            val ls = listas
            if (ls == null) item(span = { GridItemSpan(maxLineSpan) }) { Text("Leyendo tus listas…", color = Pal.Muted, fontSize = 13.sp) }
            else if (ls.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyNote("Todavía no tienes listas de canales 📺", "Agrega una lista IPTV en «Reproductor», aquí arriba, y aparecen tus canales.")
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Tus listas") }
                if (favoritos.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    FilaBiblioteca("★ Favoritos", "${favoritos.size}${if (favoritos.size >= 20) "+" else ""} de todas tus listas") { com.mochi.player.Motor.abrirLista(context, "fav") }
                }
                items(ls.size, key = { "l" + ls[it].id }, span = { GridItemSpan(maxLineSpan) }) { i ->
                    val l = ls[i]
                    FilaBiblioteca("📡 " + l.nombre, if (l.canales == 0) "sin canales guardados todavía" else "${l.canales} canales") { com.mochi.player.Motor.abrirLista(context, l.id) }
                }
                if (favoritos.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Tus canales ⭐") }
                    items(favoritos.size, key = { "f" + favoritos[it].id }, span = { GridItemSpan(maxLineSpan) }) { i ->
                        CanalFila(favoritos[i]) { com.mochi.player.Motor.abrirCanal(context, favoritos[i].id) }
                    }
                }
            }
        }
        if (seccion == 2) {
            val hs = historial
            if (hs == null) item(span = { GridItemSpan(maxLineSpan) }) { Text("Leyendo tu historial…", color = Pal.Muted, fontSize = 13.sp) }
            else if (hs.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyNote("Todavía no has visto videos 🎞", "Pega un enlace en Explorar o compártelo desde otra app, y aquí queda dónde vas.")
            } else items(hs.size, key = { "v" + hs[it].id }, span = { GridItemSpan(maxLineSpan) }) { i ->
                val v = hs[i]
                val minuto = { ms: Long -> val s = ms / 1000; if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
                FilaBiblioteca(
                    v.titulo,
                    when { v.terminado -> "Visto ✓"; v.posMs > 0 && v.durMs > 0 -> "Vas en ${minuto(v.posMs)} de ${minuto(v.durMs)}"; v.posMs > 0 -> "Vas en ${minuto(v.posMs)}"; else -> "Sin empezar" },
                ) { com.mochi.player.Motor.abrirReciente(context, v.id) }
            }
        }
        if (seccion == 0) {
        if (tracked.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            GlassCard(Modifier.fillMaxWidth(), radius = 22.dp, onClick = onRecap) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tu Recap ✨", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        Text("Lo que viste este mes, esta temporada y este año, en historias.", color = Pal.Muted, fontSize = 12.sp)
                    }
                    Text("▶", fontSize = 22.sp, color = acento())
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
                if (!teleFiltros || favs > 0 || favOnly) Pill("⭐ Favoritos", favOnly && !sinEstado, onClick = { sinEstado = false; favOnly = !favOnly }, count = favs, modifier = Modifier.focusRequester(focoFav))
                Status.entries.forEach { s ->
                    val n = tracked.count { it.tracking!!.status == s }
                    if (!teleFiltros || n > 0 || (!favOnly && !sinEstado && s == status)) {
                        Pill(s.label, !favOnly && !sinEstado && s == status, onClick = { favOnly = false; sinEstado = false; status = s }, count = n, alEnfocar = true, modifier = Modifier.focusRequester(focosEstado.getValue(s)))
                    }
                }
                if (sueltas.isNotEmpty() || sinEstado) Pill("🗂 Sin estado", sinEstado, onClick = { favOnly = false; sinEstado = true }, count = sueltas.size, alEnfocar = true, modifier = Modifier.focusRequester(focoSueltas))
            }
        }
        // «Sin estado» va siempre por nombre: los botones de orden ahí no harían nada, así que no salen (regla 3)
        if (!sinEstado) item(span = { GridItemSpan(maxLineSpan) }) {
            val focosOrden = remember { List(4) { androidx.compose.ui.focus.FocusRequester() } }
            PillRow(modifier = Modifier.volverAlElegido(focosOrden[sort.coerceIn(0, 3)])) {
                listOf("🕒 Recientes", "★ Mi nota", "A–Z", "📈 Progreso").forEachIndexed { i, label ->
                    Pill(label, sort == i, onClick = { sort = i }, alEnfocar = true, modifier = Modifier.focusRequester(focosOrden[i]))
                }
            }
        }
        if (shown.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyNote(
                    if (sinEstado) "Todo tu catálogo tiene estado ✨" else if (favOnly) "Todavía no tienes favoritos ⭐" else "Nada en «${status.label}» 🍵",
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
}

/** Biblioteca › Canales y Videos: una fila con nombre y detalle; tocar abre en el reproductor de siempre. */
@Composable
private fun FilaBiblioteca(titulo: String, detalle: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), radius = 22.dp, onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(titulo, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(detalle, color = Pal.Muted, fontSize = 12.sp, maxLines = 1)
            }
            Text("▶", fontSize = 18.sp, color = acento())
        }
    }
}

@Composable
private fun LibraryCard(p: Production, onOpen: (Long) -> Unit) {
    val g = LocalGraph.current
    val f = g.store.franchise(p.franchiseId) ?: return
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        Modifier.tarjetaClic(source, RoundedCornerShape(22.dp)) { g.ui.produccionPedida = p.id; onOpen(f.id) },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Cover(p.coverPath ?: f.coverPath, p.tint ?: f.tint, f.title, Modifier.fillMaxWidth().aspectRatio(0.78f).anilloPortada(source, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)), initialsSize = 40)
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Tele: el logo de la serie (su tipografía) en vez del nombre escrito, igual que en Explorar.
                if (anchoTele() && f.logoPath != null) Box(Modifier.weight(1f, fill = false).padding(vertical = 2.dp)) { TitleLogo(f, maxHeight = 48.dp, fontSize = 14, maxLines = 1) }
                else Text(f.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                p.tracking?.let { t ->
                    val badge = listOfNotNull("⭐".takeIf { t.favorite }, t.score?.let { "★$it" }).joinToString(" ")
                    if (badge.isNotEmpty()) Text(" $badge", color = acento(), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            Text(p.title, color = Pal.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Sin estrenar y sin ver nada: «Todavía no sale» en vez de «Ep. 0».
            val sinEstrenar = p.airingStatus == "NOT_YET_RELEASED" && (p.tracking?.episode ?: 0) == 0
            val fr = Progress.fraction(p.tracking, p.totalEpisodes)
            if (fr != null && !sinEstrenar) ProgressLine(fr, Modifier.weight(1f), height = 5.dp, color = f.titleColorOrDefault())
            Text(if (sinEstrenar) "Todavía no sale 🍵" else Progress.episodeLabel(p.tracking, p.totalEpisodes), color = Color(0xFFD6D1E6), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ───────────────────────────── Ajustes ─────────────────────────────
