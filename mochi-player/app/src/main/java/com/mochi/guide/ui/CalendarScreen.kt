package com.mochi.guide.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.domain.Calendario
import com.mochi.guide.domain.Franchising
import com.mochi.guide.domain.SourceMedia
import com.mochi.guide.net.AniList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

internal val ES: Locale = Locale.forLanguageTag("es-CL")
internal val CHILE: ZoneId = ZoneId.of("America/Santiago")

private fun seasonName(s: String) = when (s) {
    "WINTER" -> "Invierno"
    "SPRING" -> "Primavera"
    "SUMMER" -> "Verano"
    else -> "Otoño"
}

internal fun dayLabel(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("EEE d MMM", ES))
internal fun timeLabel(epoch: Long) = Instant.ofEpochSecond(epoch).atZone(CHILE).format(DateTimeFormatter.ofPattern("HH:mm"))

/**
 * Calendario de TODO el anime (no solo tu catálogo), con datos de AniList:
 *  - Semana: qué se emite cada día, en hora de Chile (se puede ir a semanas anteriores o siguientes).
 *  - Temporadas: cualquier temporada desde 1970 (p. ej. Primavera 2008).
 *  - Próximamente: lo que llega la temporada que viene, con fecha, y lo que está por terminar.
 * Anime japonés completo; animación china/coreana solo si es popular o está en Crunchyroll/Netflix.
 */
@Composable
fun CalendarScreen(onOpen: (Long) -> Unit, onPelicula: (String) -> Unit) {
    val g = LocalGraph.current
    val store = g.store
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by g.ui::calendarTab

    // Tocar una obra: si ya está en tu catálogo, se abre; si no, se arma su franquicia y se abre.
    val openMedia: (SourceMedia) -> Unit = { m ->
        val local = store.productions.firstOrNull { p -> p.anilistId == m.id || p.parts.any { it.anilistId == m.id } }
        // Tele: la ficha se abre directo en esa temporada (la del episodio que elegiste).
        if (local != null) { g.ui.produccionPedida = local.id; onOpen(local.franchiseId) }
        else scope.launch {
            try {
                onOpen(g.sync.importById(m.id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, e.message ?: "No se pudo abrir")
            }
        }
    }
    // «＋ Viendo»: la suma a tu lista sin salir del calendario.
    val addWatching: (SourceMedia) -> Unit = { m ->
        scope.launch {
            try {
                g.sync.addWatching(m.id)
                toast(context, "¡${m.displayTitle} está en «Viendo»!")
                AiriEventos.pasa(Momento.BIEN)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, e.message ?: "No se pudo agregar")
            }
        }
    }
    val inCatalog: (SourceMedia) -> Boolean = { m ->
        store.productions.any { p -> p.anilistId == m.id || p.parts.any { it.anilistId == m.id } }
    }
    /** La seguís de verdad (tiene seguimiento), no solo está en el catálogo. */
    val following: (SourceMedia) -> Boolean = { m ->
        store.productions.any { p -> (p.anilistId == m.id || p.parts.any { it.anilistId == m.id }) && p.tracking != null }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 6.0: el filtro ya no es solo anime (también «Cine 🎬»): el subtítulo no promete «todo el anime»
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Calendario", style = androidx.compose.material3.MaterialTheme.typography.headlineMedium)
                Text("Hora de Chile · anime y estrenos de cine", color = Pal.Muted, fontSize = Letra.Detalle)
            }
            Tabs(listOf("Semana", "Temporadas", "Próximamente"), tab) { tab = it }
        }
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> WeekTab(openMedia, inCatalog, following, addWatching, onPelicula)
                1 -> SeasonsTab(openMedia, inCatalog)
                else -> UpcomingTab(openMedia, inCatalog, addWatching)
            }
        }
    }
}

@Composable
private fun Tabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    // Tele: ← → cambian de pestaña con solo pasar (sin OK) y al bajar desde la barra el foco cae en la elegida.
    val focos = remember(options.size) { List(options.size) { androidx.compose.ui.focus.FocusRequester() } }
    Row(
        Modifier.fillMaxWidth().clip(Forma.Completa).background(Pal.CardStrong).padding(4.dp)
            .volverAlElegido(focos[selected.coerceIn(0, options.lastIndex)]),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).focusRequester(focos[i]).elegirAlEnfocar(on) { onSelect(i) }
                    .clip(Forma.Completa).background(if (on) elegidoFondo() else Color.Transparent)
                    .clickFoco(Forma.Completa) { onSelect(i) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Con letra grande «Próximamente» no entra: se achica sola (de 13 a 9 sp) en vez de cortarse.
                androidx.compose.foundation.text.BasicText(
                    label, maxLines = 1,
                    style = letra(color = if (on) elegidoTexto() else Pal.Text, fontWeight = FontWeight.SemiBold),
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 13.sp),
                )
            }
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, alEnfocar: Boolean = false, icono: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) =
    // Filtros locales (no piden datos): en la tele se eligen con solo pasar. Años y estaciones piden datos: con OK.
    Pill(text, on, onClick, icono = icono, alEnfocar = alEnfocar)

@Composable
private fun Loading(text: String) = Siluetas(text, Modifier.padding(vertical = 8.dp), ancho = 62.dp, alto = 84.dp)

/** Carga con estado: lista, cargando y error, que se rehace al cambiar [key]. */
private class Loaded<T>(val data: T?, val loading: Boolean, val error: String?)

@Composable
private fun <T> rememberLoad(vararg keys: Any, block: suspend (force: Boolean) -> T): Pair<Loaded<T>, () -> Unit> {
    var data by remember(*keys) { mutableStateOf<T?>(null) }
    var loading by remember(*keys) { mutableStateOf(true) }
    var error by remember(*keys) { mutableStateOf<String?>(null) }
    var tick by remember(*keys) { mutableIntStateOf(0) }
    LaunchedEffect(*keys, tick) {
        loading = true
        error = null
        try {
            data = block(tick > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "No se pudo cargar"
        } finally {
            loading = false
        }
    }
    return Loaded(data, loading, error) to { tick++ }
}

// ───────────────────────────── Semana ─────────────────────────────

@Composable
private fun WeekTab(openMedia: (SourceMedia) -> Unit, inCatalog: (SourceMedia) -> Boolean, following: (SourceMedia) -> Boolean, onAdd: (SourceMedia) -> Unit, onPelicula: (String) -> Unit) {
    val cols = if (anchoTele()) 2 else 1 // en la tele, dos por fila
    val today = LocalDate.now(CHILE)
    var weekStart by rememberSaveable { mutableStateOf(today.with(DayOfWeek.MONDAY).toEpochDay()) }
    var selected by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    // Pasó la medianoche con el Calendario abierto: si estabas en «hoy», sigue en hoy.
    var hoyEra by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    vueltas()
    LaunchedEffect(today) {
        val hoy = today.toEpochDay()
        if (hoyEra != hoy) { if (selected == hoyEra) { selected = hoy; weekStart = today.with(DayOfWeek.MONDAY).toEpochDay() }; hoyEra = hoy }
    }
    // Filtro: 0 todo el anime, 1 solo tu lista, 2 estrenos de cine (6.0: Muvix, un tipo más del mismo filtro)
    var filtro by rememberSaveable { mutableIntStateOf(0) }
    val onlyMine = filtro == 1
    val cine = filtro == 2
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // null = todavía leyendo. Primero lo guardado (al instante) y después, si hace falta, puesto al día por la red.
    var cineIntento by remember { mutableIntStateOf(0) }
    val estrenosLeidos by androidx.compose.runtime.produceState<List<com.mochi.player.Motor.Pelicula>?>(null, cineIntento) {
        value = null   // al reintentar, vuelve a decir «Buscando…» mientras trabaja
        val io = kotlinx.coroutines.Dispatchers.IO
        val guardado = kotlinx.coroutines.withContext(io) { com.mochi.player.Motor.cartelera(ctx, true, false) }
        if (guardado.isNotEmpty()) value = guardado
        value = kotlinx.coroutines.withContext(io) { com.mochi.player.Motor.cartelera(ctx, true, true) }
    }
    val estrenos = estrenosLeidos.orEmpty().filter { it.dia >= 0 }
    val monday = LocalDate.ofEpochDay(weekStart)
    val from = monday.atStartOfDay(CHILE).toEpochSecond()
    val g = LocalGraph.current
    val (state, retry) = rememberLoad(from) { force -> g.sync.calendarWeek(from, force) }
    val all = state.data.orEmpty().filter { !onlyMine || following(it.media) }
    fun dayOf(a: AniList.Airing) = Instant.ofEpochSecond(a.airingAt).atZone(CHILE).toLocalDate()
    val counts = if (cine) estrenos.groupingBy { it.dia }.eachCount() else all.groupingBy { dayOf(it).toEpochDay() }.eachCount()
    val pelisDelDia = estrenos.filter { it.dia == selected }
    val ofDay = all.filter { dayOf(it).toEpochDay() == selected }.sortedBy { it.airingAt }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(AppIcons.Back, "Semana anterior", {
                    weekStart -= 7; selected = LocalDate.ofEpochDay(weekStart).toEpochDay()
                }, background = Pal.CardStrong)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val end = monday.plusDays(6)
                    Text(
                        if (monday == today.with(DayOfWeek.MONDAY)) "Esta semana" else "${dayLabel(monday)} – ${dayLabel(end)}",
                        fontWeight = FontWeight.Bold, fontSize = Letra.Texto,
                    )
                    Text(weekMonths(monday), color = Pal.Muted, fontSize = Letra.Detalle)
                }
                RoundIconButton(AppIcons.Avanza, "Semana siguiente", {
                    weekStart += 7; selected = LocalDate.ofEpochDay(weekStart).toEpochDay()
                }, background = Pal.CardStrong)
            }
        }
        item {
            // Tele: al bajar a los días el foco cae en el día elegido (antes, en el más cercano en pantalla) y pasar
            // con ← → ya elige el día (se ven sus episodios abajo sin apretar OK).
            val focosDias = remember { List(7) { androidx.compose.ui.focus.FocusRequester() } }
            val selIdx = (0..6).firstOrNull { monday.plusDays(it.toLong()).toEpochDay() == selected } ?: 0
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.volverAlElegido(focosDias[selIdx])) {
                (0L until 7L).forEach { i ->
                    val d = monday.plusDays(i)
                    val isSel = d.toEpochDay() == selected
                    FocoSurface(
                        onClick = { selected = d.toEpochDay() },
                        shape = Forma.Portada,
                        color = if (isSel) elegidoFondo() else if (d == today) Pal.Alta else Pal.CardStrong,
                        contentColor = if (isSel) elegidoTexto() else Pal.Text,
                        boton = true,
                        modifier = Modifier.weight(1f).height(78.dp).focusRequester(focosDias[i.toInt()])
                            .elegirAlEnfocar(isSel) { selected = d.toEpochDay() },
                    ) {
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, ES).take(3).replaceFirstChar { it.uppercase() }, fontSize = Letra.Minimo, fontWeight = FontWeight.SemiBold)
                            Text(d.dayOfMonth.toString(), fontSize = Letra.Titulo, fontWeight = FontWeight.Bold)
                            Text((counts[d.toEpochDay()] ?: 0).takeIf { it > 0 }?.toString() ?: "·", fontSize = Letra.Minimo,
                                color = androidx.compose.material3.LocalContentColor.current.copy(alpha = if (isSel) 1f else 0.65f))
                        }
                    }
                }
            }
        }
        item {
            PillRow(Modifier.hastaElBorde(20.dp), PaddingValues(horizontal = 20.dp)) {
                Chip("Todo el anime", filtro == 0, alEnfocar = true) { filtro = 0 }
                Chip("Solo mi lista", onlyMine, icono = AppIcons.Corazon, alEnfocar = true) { filtro = 1 }
                Chip("Cine", cine, icono = AppIcons.Cine, alEnfocar = true) { filtro = 2 }
                // 6.0: sin «Actualizar»: la semana se vuelve a pedir sola si tiene más de una hora; «Reintentar» si falla
            }
        }
        when {
            cine && estrenosLeidos == null -> item { Loading("Buscando los estrenos de cine…") }
            cine && estrenosLeidos.isNullOrEmpty() -> item {
                EmptyNote("Sin estrenos de cine a la vista", "Muvix no anunció estrenos o no pude leerlos (puede ser la conexión).", action = { PrimaryButton("Reintentar", AppIcons.Refresh, onClick = { cineIntento++ }) })
            }
            cine && pelisDelDia.isEmpty() -> item {
                EmptyNote("Ningún estreno de cine este día", "Son los próximos estrenos de Muvix. La cartelera de hoy está en Inicio.")
            }
            cine -> item {
                androidx.compose.foundation.lazy.LazyRow(Modifier.hastaElBorde(20.dp).quedaEnLaFila(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(entreTarjetas())) {
                    items(pelisDelDia, key = { it.clave }) { m -> PeliculaCard(m, Modifier.recordarFoco("cine-${m.clave}")) { onPelicula(m.clave) } }
                }
            }
            state.loading && state.data == null -> item { Loading("Buscando qué sale esta semana…") }
            state.error != null && state.data == null -> item {
                EmptyNote("Uy, no pude cargar el calendario", "Puede ser la conexión. Prueba de nuevo en un ratito.", action = { PrimaryButton("Reintentar", AppIcons.Refresh, retry) })
            }
            ofDay.isEmpty() -> item {
                EmptyNote(
                    if (onlyMine) "Hoy no sale nada de tu lista" else "Día tranquilo… ¿maratón de algo viejo?",
                    if (onlyMine) (if (anchoTele()) "Elige" else "Toca") + " «Todo el anime» para ver todo lo que se emite este día." else "No hay episodios confirmados para este día.",
                )
            }
            else -> {
                item {
                    Text(
                        "${ofDay.size} ${if (ofDay.size == 1) "episodio" else "episodios"} · ${dayLabel(LocalDate.ofEpochDay(selected))}",
                        color = Pal.Muted, fontSize = Letra.Detalle,
                    )
                }
                items(ofDay.chunked(cols), key = { "${it.first().media.id}-${it.first().episode}" }) { row ->
                    FilaDe(cols, row) { a -> AiringCard(a, inCatalog(a.media), onAdd = { onAdd(a.media) }) { openMedia(a.media) } }
                }
            }
        }
        if (!cine) item { SourceNote() }
    }
}

@Composable
private fun AiringCard(a: AniList.Airing, mine: Boolean, onAdd: () -> Unit, onClick: () -> Unit) {
    val m = a.media
    val last = m.episodes?.let { a.episode >= it } == true
    val agregable = !mine && a.episode <= 2
    val tele = anchoTele()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(50.dp).padding(top = 14.dp), horizontalAlignment = Alignment.End) {
            Text(timeLabel(a.airingAt), fontSize = Letra.Texto, fontWeight = FontWeight.Bold)
        }
        GlassCard(Modifier.weight(1f), radius = 18.dp, onLargo = { Opciones.abrir(Sobre.Fuente(m, onClick)) }, onClick = onClick) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RemoteCover(m.coverUrl, Franchising.parseColor(m.coverColor), m.displayTitle, Modifier.width(44.dp).height(62.dp).clip(Forma.Chica))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(m.displayTitle, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            "Ep. ${a.episode}" + (m.episodes?.let { " de $it" } ?: ""),
                            if (last) "¡último!" else if (a.episode == 1) "¡estreno!" else null,
                            Calendario.countryTag(m.country),
                        ).joinToString(" · "),
                        color = if (last || a.episode == 1) acento() else Pal.Muted, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (mine) MineTag(m)
                }
                if (agregable && !tele) AddButton(onAdd)
            }
        }
        // Tele: al lado de la tarjeta. Adentro, el control no llegaba.
        if (agregable && tele) Box(Modifier.align(Alignment.CenterVertically)) { AddButton(onAdd) }
    }
}

/** «＋ Viendo»: suma la obra a tu lista con un toque. */
@Composable
internal fun AddButton(onAdd: () -> Unit) {
    FocoSurface(onClick = onAdd, boton = true, shape = Forma.Completa, color = Pal.Alta, contentColor = Pal.Text) {
        Text("+ Viendo", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = Letra.Detalle, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun SourceNote() {
    Text(
        "Datos de AniList. Horario de emisión en Japón convertido a hora de Chile; en Crunchyroll o Netflix puede " +
            "aparecer un rato después. Incluye todo el anime japonés y la animación china o coreana popular o que " +
            "transmiten Crunchyroll o Netflix.",
        color = Pal.Muted, fontSize = Letra.Minimo,
    )
}

// ───────────────────────────── Temporadas ─────────────────────────────

@Composable
private fun SeasonsTab(openMedia: (SourceMedia) -> Unit, inCatalog: (SourceMedia) -> Boolean) {
    val porFila = if (anchoTele()) 5 else 2 // portadas por fila: 2 en el teléfono, 5 en la tele
    val (curSeason, curYear) = Calendario.seasonOf(LocalDate.now(CHILE))
    var season by rememberSaveable { mutableStateOf(curSeason) }
    var year by rememberSaveable { mutableIntStateOf(curYear) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val g = LocalGraph.current
    val (state, retry) = rememberLoad(season, year) { force -> g.sync.calendarSeason(season, year, force) }
    val years = (curYear + 1 downTo Calendario.FIRST_YEAR).toList()
    val yearsState = rememberLazyListState(initialFirstVisibleItemIndex = (years.indexOf(year) - 2).coerceAtLeast(0))
    val list = state.data.orEmpty().filter {
        when (filter) {
            1 -> it.format == "TV" || it.format == "TV_SHORT" || it.format == "ONA"
            2 -> it.format == "MOVIE"
            3 -> it.format == "OVA" || it.format == "SPECIAL"
            else -> true
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            LazyRow(Modifier.hastaElBorde(20.dp).quedaEnLaFila(), state = yearsState, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(years, key = { it }) { y -> Chip(y.toString(), y == year) { year = y } }
            }
        }
        item {
            // Tele: al bajar desde los años, el foco cae en la estación elegida (no en la más cercana en pantalla).
            val focosEstacion = remember { Calendario.SEASONS.associateWith { androidx.compose.ui.focus.FocusRequester() } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.volverAlElegido(focosEstacion.getValue(season))) {
                Calendario.SEASONS.forEach { s ->
                    Box(Modifier.weight(1f).focusRequester(focosEstacion.getValue(s))) { SeasonButton(seasonName(s), s == season) { season = s } }
                }
            }
        }
        item {
            LazyRow(Modifier.hastaElBorde(20.dp).quedaEnLaFila(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val names = listOf("Todo", "Series", "Películas", "OVAs y especiales")
                items(names.size) { i -> Chip(names[i], filter == i, alEnfocar = true) { filter = i } }
            }
        }
        item {
            val label = Franchising.seasonLabel(season, year) ?: ""
            val now = season == curSeason && year == curYear
            Text(
                when {
                    now -> "$label · la temporada actual"
                    year > curYear || (year == curYear && Calendario.SEASONS.indexOf(season) > Calendario.SEASONS.indexOf(curSeason)) -> "$label · todavía no empieza"
                    else -> "$label · un viaje al pasado"
                },
                fontWeight = FontWeight.Bold, fontSize = Letra.Texto,
            )
        }
        when {
            state.loading && state.data == null -> item { Loading("Buscando el anime de ${Franchising.seasonLabel(season, year)}…") }
            state.error != null && state.data == null -> item {
                EmptyNote("Uy, no pude cargar el calendario", "Puede ser la conexión. Prueba de nuevo en un ratito.", action = { PrimaryButton("Reintentar", AppIcons.Refresh, retry) })
            }
            list.isEmpty() -> item { EmptyNote("No encontré nada aquí", "Prueba con otra temporada o saca el filtro.") }
            else -> {
                item { Text("${list.size} títulos · de más a menos popular", color = Pal.Muted, fontSize = Letra.Detalle) }
                items(list.chunked(porFila), key = { row -> row.first().id }) { row ->
                    FilaDe(porFila, row, gap = 12.dp) { m -> MediaCard(m, inCatalog(m)) { openMedia(m) } }
                }
            }
        }
        item { SourceNote() }
    }
}

@Composable
private fun SeasonButton(text: String, on: Boolean, onClick: () -> Unit) {
    FocoSurface(
        onClick = onClick,
        shape = Forma.Portada,
        color = if (on) elegidoFondo() else Pal.CardStrong,
        contentColor = if (on) elegidoTexto() else Pal.Text,
        boton = true,
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Se achica sola con letra grande: «Primavera 🌸» perdía el emoji.
        androidx.compose.foundation.text.BasicText(
            text, Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 4.dp), maxLines = 1,
            style = letra(
                color = androidx.compose.material3.LocalContentColor.current, fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            ),
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp),
        )
    }
}

@Composable
private fun MediaCard(m: SourceMedia, mine: Boolean, onClick: () -> Unit) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        Modifier.tarjetaClic(source, Forma.Portada, { Opciones.abrir(Sobre.Fuente(m, onClick)) }, onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.anilloPortada(source, Forma.Portada)) {
            RemoteCover(m.coverUrl, Franchising.parseColor(m.coverColor), m.displayTitle, Modifier.fillMaxWidth().aspectRatio(0.72f).clip(Forma.Portada))
            if (mine) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Pal.Velo).padding(6.dp)) {
                androidx.compose.material3.Icon(AppIcons.Corazon, contentDescription = "En tu lista", tint = Pal.Sakura, modifier = Modifier.size(14.dp))
            }
        }
        Text(m.displayTitle, fontWeight = FontWeight.SemiBold, fontSize = Letra.Detalle, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(
                Calendario.formatLabel(m.format),
                m.episodes?.let { "$it ep." },
                Calendario.countryTag(m.country),
            ).joinToString(" · "),
            color = Pal.Muted, fontSize = Letra.Minimo, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val st = when (m.status) {
            "RELEASING" -> "En emisión"
            "NOT_YET_RELEASED" -> Calendario.startDate(m)?.let { d -> if (m.startDay != null) "Desde el ${dayLabel(d)}" else null } ?: "Próximamente"
            "HIATUS" -> "En pausa"
            "CANCELLED" -> "Cancelada"
            else -> null
        }
        if (st != null) Text(st, color = acento(), fontSize = Letra.Minimo, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// ───────────────────────────── Próximamente ─────────────────────────────

@Composable
private fun UpcomingTab(openMedia: (SourceMedia) -> Unit, inCatalog: (SourceMedia) -> Boolean, onAdd: (SourceMedia) -> Unit) {
    val cols = if (anchoTele()) 2 else 1 // en la tele, dos por fila
    val today = LocalDate.now(CHILE)
    val (curSeason, curYear) = Calendario.seasonOf(today)
    val (nextSeason, nextYear) = Calendario.next(curSeason, curYear)
    val g = LocalGraph.current
    val (state, retry) = rememberLoad(nextSeason, nextYear) { force ->
        g.sync.calendarSeason(curSeason, curYear, force) to g.sync.calendarSeason(nextSeason, nextYear, force)
    }
    val current = state.data?.first.orEmpty()
    val coming = state.data?.second.orEmpty()
    val ending = current.filter { Calendario.remainingAfterNext(it) != null }.sortedBy { Calendario.estimatedEnd(it) }
    // Lo que llega: lo de la próxima temporada más lo de esta que todavía no empezó.
    val upcoming = Calendario.upcomingOrder((coming + current.filter { it.status == "NOT_YET_RELEASED" }).distinctBy { it.id })
    val dated = upcoming.filter { Calendario.startDate(it) != null && it.startDay != null }
    val monthOnly = upcoming.filter { Calendario.startDate(it) != null && it.startDay == null }
    val noDate = upcoming.filter { Calendario.startDate(it) == null }
    val daysLeft = ChronoUnit.DAYS.between(today, Calendario.startOf(nextSeason, nextYear))

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            state.loading && state.data == null -> item { Loading("Espiando lo que viene…") }
            state.error != null && state.data == null -> item {
                EmptyNote("Uy, no pude cargar el calendario", "Puede ser la conexión. Prueba de nuevo en un ratito.", action = { PrimaryButton("Reintentar", AppIcons.Refresh, retry) })
            }
            else -> {
                if (ending.isNotEmpty()) {
                    item { SectionTitle("Terminan pronto") }
                    item { Text("Les quedan uno o dos episodios. Después, ¡a esperar la próxima temporada!", color = Pal.Muted, fontSize = Letra.Detalle) }
                    items(ending.chunked(cols), key = { "end-${it.first().id}" }) { fila -> FilaDe(cols, fila) { m ->
                        val end = Calendario.estimatedEnd(m)?.let { Instant.ofEpochSecond(it).atZone(CHILE).toLocalDate() }
                        val left = Calendario.remainingAfterNext(m) ?: 0
                        ListRow(
                            m, inCatalog(m),
                            detail = if (left == 0) "Último episodio (${m.nextEpisode}) el ${m.nextAiringAt?.let { dayLabel(Instant.ofEpochSecond(it).atZone(CHILE).toLocalDate()) } ?: "?"}"
                            else "Último episodio (${m.episodes}) ~${end?.let { dayLabel(it) } ?: "?"} · faltan ${left + 1}",
                        ) { openMedia(m) }
                    } }
                }
                item {
                    SectionTitle("Llega en ${seasonName(nextSeason)} $nextYear")
                }
                item {
                    Text(
                        (if (daysLeft > 0) "Faltan $daysLeft días para la temporada · " else "") + "${upcoming.size} anunciados",
                        color = Pal.Muted, fontSize = Letra.Detalle,
                    )
                }
                if (upcoming.isEmpty()) item { EmptyNote("Todavía no hay anuncios", "Cuando se confirmen estrenos, aparecen aquí.") }
                dated.groupBy { Calendario.startDate(it)!! }.toSortedMap().forEach { (date, ms) ->
                    item(key = "d-$date") {
                        val label = if (date == today) "Hoy" else date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES)).replaceFirstChar { it.uppercase() }
                        Text(label, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, color = acento(), modifier = Modifier.padding(top = 6.dp))
                    }
                    items(ms.chunked(cols), key = { "u-${it.first().id}" }) { fila -> FilaDe(cols, fila) { m -> ListRow(m, inCatalog(m), onAdd = { onAdd(m) }, detail = "${Calendario.formatLabel(m.format)}${m.episodes?.let { " · $it ep." } ?: ""}") { openMedia(m) } } }
                }
                if (monthOnly.isNotEmpty()) {
                    item { Text("Con mes, sin día confirmado", fontWeight = FontWeight.Bold, fontSize = Letra.Texto, color = acento(), modifier = Modifier.padding(top = 6.dp)) }
                    items(monthOnly.chunked(cols), key = { "m-${it.first().id}" }) { fila -> FilaDe(cols, fila) { m ->
                        val d = Calendario.startDate(m)!!
                        ListRow(m, inCatalog(m), onAdd = { onAdd(m) }, detail = d.format(DateTimeFormatter.ofPattern("MMMM yyyy", ES)).replaceFirstChar { it.uppercase() }) { openMedia(m) }
                    } }
                }
                if (noDate.isNotEmpty()) {
                    item { Text("Sin fecha todavía", fontWeight = FontWeight.Bold, fontSize = Letra.Texto, color = acento(), modifier = Modifier.padding(top = 6.dp)) }
                    items(noDate.chunked(cols), key = { "n-${it.first().id}" }) { fila -> FilaDe(cols, fila) { m -> ListRow(m, inCatalog(m), onAdd = { onAdd(m) }, detail = "Fecha por confirmar") { openMedia(m) } } }
                }
            }
        }
        item { SourceNote() }
    }
}

@Composable
private fun ListRow(m: SourceMedia, mine: Boolean, onAdd: (() -> Unit)? = null, detail: String, onClick: () -> Unit) {
    val tele = anchoTele()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    GlassCard(Modifier.weight(1f), radius = 18.dp, onLargo = { Opciones.abrir(Sobre.Fuente(m, onClick)) }, onClick = onClick) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RemoteCover(m.coverUrl, Franchising.parseColor(m.coverColor), m.displayTitle, Modifier.width(44.dp).height(62.dp).clip(Forma.Chica))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(m.displayTitle, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(detail, Calendario.countryTag(m.country)).joinToString(" · "),
                    color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (mine) MineTag(m)
            }
            if (!mine && onAdd != null && !tele) AddButton(onAdd)
        }
    }
        if (!mine && onAdd != null && tele) AddButton(onAdd)
    }
}

/** Mes de la semana; si cruza dos meses, los dos («Noviembre – Diciembre 2026»). */
private fun weekMonths(monday: java.time.LocalDate): String {
    val sunday = monday.plusDays(6)
    fun mes(d: java.time.LocalDate) = d.format(DateTimeFormatter.ofPattern("MMMM", ES)).replaceFirstChar { it.uppercase() }
    return when {
        monday.month == sunday.month -> "${mes(monday)} ${monday.year}"
        monday.year == sunday.year -> "${mes(monday)} – ${mes(sunday)} ${sunday.year}"
        else -> "${mes(monday)} ${monday.year} – ${mes(sunday)} ${sunday.year}"
    }
}

/**
 * «En tu lista 💖» solo si la seguís; si nada más está en tu catálogo, «En tu catálogo · sin seguir» (así no se espera
 * un aviso de episodio que no va a llegar: los avisos son para lo que está en «Viendo»).
 */
@Composable
private fun MineTag(m: SourceMedia) {
    val store = LocalGraph.current.store
    val sigue = store.productions.any { p -> (p.anilistId == m.id || p.parts.any { it.anilistId == m.id }) && p.tracking != null }
    if (sigue) Text("En tu lista", color = Pal.Ok, fontSize = Letra.Minimo, fontWeight = FontWeight.SemiBold)
    else Text("En tu catálogo · sin seguir", color = Pal.Muted, fontSize = Letra.Minimo, fontWeight = FontWeight.SemiBold)
}
