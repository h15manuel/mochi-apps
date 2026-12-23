package com.mochi.guide.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.domain.Franchising
import com.mochi.guide.domain.Progress
import com.mochi.guide.domain.SourceMedia
import com.mochi.player.Titulos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.time.LocalDate

/** Cuántos resultados muestra cada grupo antes de «Ver los N»: así uno largo no esconde a los de abajo. */
private const val POR_GRUPO = 4

/** La última búsqueda terminada: al volver de una ficha los resultados están ahí, sin esperar ni buscar de nuevo. */
private object Ultima {
    var texto = ""
    var online: List<List<SourceMedia>>? = null
    var titulos: List<Titulos.Titulo>? = null
    var canales: List<com.mochi.player.Motor.Canal>? = null
    fun de(t: String) { if (t != texto) { texto = t; online = null; titulos = null; canales = null } }
}

/**
 * Lo que va en «Películas y series»: el anime japonés ya sale en «Anime», así que no se repite. Se deja si AniList no
 * encontró nada (o falló) y si se buscó por ID. Mientras AniList responde se esconde, para que no aparezca y desaparezca.
 */
internal fun <T> sinAnimeRepetido(titulos: List<T>, porId: Boolean, hayAnime: Boolean, buscandoAnime: Boolean, esAnime: (T) -> Boolean): List<T> =
    if (porId || (!hayAnime && !buscandoAnime)) titulos else titulos.filterNot(esAnime)

/** Busca sin importar mayúsculas ni tildes. */
fun normalize(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

private fun currentSeasonCode(today: LocalDate): String =
    when (today.monthValue) { in 1..3 -> "WINTER"; in 4..6 -> "SPRING"; in 7..9 -> "SUMMER"; else -> "FALL" }

@Composable
fun ExploreScreen(onOpen: (Long) -> Unit, onTitulo: (String) -> Unit) {
    // En pantalla ancha (tele) dos tarjetas por fila; en el teléfono, una.
    val cols = if (anchoTele()) 2 else 1
    val g = LocalGraph.current
    val store = g.store
    val sync = g.sync
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    // Búsqueda pedida desde afuera (capturas automáticas).
    LaunchedEffect(g.ui.pendingSearch) { g.ui.pendingSearch?.let { query = it; g.ui.pendingSearch = null } }
    var adding by remember { mutableStateOf<String?>(null) }
    val previa = remember { Ultima.takeIf { query.isNotBlank() && it.texto == query.trim() } }
    var online by remember { mutableStateOf(previa?.online ?: emptyList()) }
    var season by remember { mutableStateOf(sync.seasonCache ?: emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var titulos by remember { mutableStateOf(previa?.titulos ?: emptyList()) }
    var buscandoTitulos by remember { mutableStateOf(false) }
    var errorTitulos by remember { mutableStateOf<String?>(null) }
    var todoElAnime by rememberSaveable(query) { mutableStateOf(false) }
    var todosLosTitulos by rememberSaveable(query) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // 6.0: pegar un enlace aquí ofrece abrirlo (reemplaza «Abrir enlace» y «Pegar y ver»): video, lista IPTV (.m3u),
    // rtsp o ftp. Mismo camino que compartir.
    val enlace = remember(query) { com.mochi.player.Motor.enlaceEn(query) }
    val q = if (enlace != null) "" else normalize(query.trim())
    // Orden: primero lo que estás viendo, después lo que tocaste hace menos (con cientos de series, lo que buscás queda
    // arriba). Antes salían en el orden en que se guardaron.
    val orden = remember(store.productions) {
        val viendo = store.productions.filter { it.tracking?.status == com.mochi.guide.data.Status.WATCHING || it.tracking?.status == com.mochi.guide.data.Status.REWATCHING }
            .map { it.franchiseId }.toSet()
        val ultima = store.productions.groupBy { it.franchiseId }.mapValues { (_, ps) -> ps.maxOfOrNull { it.tracking?.updatedAt ?: 0L } ?: 0L }
        compareByDescending<com.mochi.guide.data.Franchise> { it.id in viendo }.thenByDescending { ultima[it.id] ?: 0L }
    }
    // 6.0: sin escribir ya no sale «Tu catálogo» (eso es Biblioteca); buscando, sí sale «En tu catálogo».
    val local = (if (enlace != null || q.isEmpty()) emptyList() else {
        val byProduction = store.productions.filter { normalize(it.title).contains(q) }.map { it.franchiseId }.toSet()
        store.franchises.filter { normalize(it.title).contains(q) || normalize(it.altTitles).contains(q) || it.id in byProduction }
    }).sortedWith(orden)
    // IDs de AniList que ya están en el catálogo → franquicia local.
    val known = store.productions.mapNotNull { p -> p.anilistId?.let { it to p.franchiseId } }.toMap()

    // 6.0: «Te puede gustar» (antes «Porque viste» en Inicio): a partir de lo último que tocaste (hasta 3 series),
    // sin lo que ya está en tu catálogo. Sin conexión, no aparece.
    val semillas = store.productions.filter { it.tracking != null }
        .sortedByDescending { it.tracking!!.updatedAt }
        .mapNotNull { p -> store.franchise(p.franchiseId)?.let { f -> f.anilistId?.let { it to f.title } } }
        .distinctBy { it.first }.take(3)
    var sugerencias by remember { mutableStateOf<List<Pair<String, List<SourceMedia>>>>(emptyList()) }
    LaunchedEffect(semillas.map { it.first }) {
        if (semillas.isEmpty()) { sugerencias = emptyList(); return@LaunchedEffect }
        try {
            val map = sync.recommendations(semillas.map { it.first })
            val usadas = HashSet<Int>()
            sugerencias = semillas.mapNotNull { (id, title) ->
                val list = map[id].orEmpty().filter { !known.containsKey(it.id) && usadas.add(it.id) }.take(10)
                if (list.isEmpty()) null else title to list
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sin conexión: simplemente no aparecen sugerencias.
        }
    }
    // 6.0: tus canales favoritos, para tenerlos a mano sin escribir (los mismos que ve la IA). Sin red.
    var favoritos by remember { mutableStateOf(emptyList<com.mochi.player.Motor.Canal>()) }
    LaunchedEffect(Unit) {
        favoritos = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.canalesFavoritos(context) }
    }

    // Canales IPTV de tus listas: la misma búsqueda que usa la IA (Motor.buscarCanales). Sin red.
    var canales by remember { mutableStateOf(previa?.canales ?: emptyList<com.mochi.player.Motor.Canal>()) }
    LaunchedEffect(query) {
        val text = query.trim()
        Ultima.de(text)
        Ultima.canales?.let { canales = it; return@LaunchedEffect }
        canales = if (text.length < 2 || com.mochi.player.Motor.enlaceEn(text) != null) emptyList() else {
            delay(300)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.buscarCanales(context, text) }.also { Ultima.de(text); Ultima.canales = it }
        }
    }
    LaunchedEffect(query) {
        val text = query.trim()
        error = null
        if (text.length < 2 || com.mochi.player.Motor.enlaceEn(text) != null) {
            online = emptyList()
            loading = false
            return@LaunchedEffect
        }
        Ultima.de(text)
        Ultima.online?.let { online = it; loading = false; return@LaunchedEffect }
        loading = true
        delay(650) // espera a que termines de escribir
        try {
            online = sync.search(text)
            Ultima.de(text); Ultima.online = online
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            online = emptyList()   // lo de la búsqueda anterior no se muestra como si fuera de esta
            error = e.message
        }
        loading = false   // si se siguió escribiendo, la búsqueda nueva ya está en curso: no se apaga aquí
    }
    // Películas y series (TMDB), a la par del anime: cada grupo aparece cuando llega.
    LaunchedEffect(query) {
        val text = query.trim()
        errorTitulos = null
        if (text.length < 2 || com.mochi.player.Motor.enlaceEn(text) != null) { titulos = emptyList(); buscandoTitulos = false; return@LaunchedEffect }
        Ultima.de(text)
        Ultima.titulos?.let { titulos = it; buscandoTitulos = false; return@LaunchedEffect }
        buscandoTitulos = true
        delay(650)
        try {
            titulos = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Titulos.buscar(context, text) }
            Ultima.de(text); Ultima.titulos = titulos
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            titulos = emptyList()
            errorTitulos = e.message
        }
        buscandoTitulos = false
    }
    LaunchedEffect(Unit) {
        if (season.isEmpty()) {
            try {
                season = sync.currentSeason()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    val openGroup: (List<SourceMedia>) -> Unit = { group ->
        val localId = group.firstNotNullOfOrNull { known[it.id] }
        if (localId != null) {
            onOpen(localId)
        } else {
            scope.launch {
                try {
                    onOpen(sync.importGroup(group))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(context, e.message ?: "No se pudo importar")
                }
            }
        }
    }

    val tele = anchoTele()
    val teclado = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focos = androidx.compose.ui.platform.LocalFocusManager.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            CampoTele(RoundedCornerShape(26.dp)) { campoMod ->
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Buscar anime, películas, series o canales", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = Pal.Muted) },
                trailingIcon = {
                    if (loading || buscandoTitulos) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                },
                singleLine = true,
                // Tele: el teclado aparece con OK (no al pasar por encima con las flechas) y «Buscar» baja a los resultados.
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                    teclado?.hide()
                    focos.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
                }),
                shape = RoundedCornerShape(26.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0x14FFFFFF),
                    unfocusedContainerColor = Color(0x14FFFFFF),
                    unfocusedBorderColor = Color(0x1AFFFFFF),
                    focusedBorderColor = Color(0xB3FFFFFF),
                ),
                modifier = Modifier.fillMaxWidth().then(campoMod),
            )
            }
        }
        if (enlace != null) {
            item(key = "enlace") { EnlaceFila(enlace) { com.mochi.player.Motor.abrirEnlace(context, enlace) } }
        }
        val err = error
        if (err != null) {
            item { Text("$err. Lo que ya tienes guardado sigue disponible.", color = Color(0xFFFFB4B4), fontSize = 12.sp) }
        }

        if (local.isNotEmpty()) {
            item { SectionTitle(if (q.isEmpty()) "Tu catálogo" else "En tu catálogo") }
            items(local.chunked(cols), key = { "l${it.first().id}" }) { row ->
                FilaDe(cols, row) { f -> Box(Modifier.recordarFoco("f${f.id}").appear(local.indexOf(f))) { LocalCard(f, onOpen) } }
            }
        }

        if (query.trim().length >= 2 && enlace == null) {
            val fresh = online.filter { group -> group.none { known.containsKey(it.id) } }
            val pelis = sinAnimeRepetido(titulos, Titulos.esId(query), online.isNotEmpty(), loading) { it.anime }
            val buscando = loading || buscandoTitulos
            if (fresh.isNotEmpty()) {
                val corto = pelis.isNotEmpty() && !todoElAnime && fresh.size > POR_GRUPO
                item(key = "t-anime") { SectionTitle("Anime ✨", action = if (corto) "Ver los ${fresh.size}" else null, onAction = { todoElAnime = true }) }
                items((if (corto) fresh.take(POR_GRUPO) else fresh).chunked(cols), key = { "r${it.first().first().id}" }) { row ->
                    FilaDe(cols, row) { group -> Box(Modifier.appear(fresh.indexOf(group))) { SourceCard(group, onClick = { openGroup(group) }) } }
                }
            } else if (!buscando && err == null && errorTitulos == null && local.isEmpty() && canales.isEmpty() && pelis.isEmpty()) {
                item {
                    EmptyNote("Sin resultados", "No encontré «${query.trim()}» ni en anime, ni en películas y series, ni en tus canales. Prueba con el nombre original o en inglés.")
                }
            } else if (!loading && err == null && online.isNotEmpty() && pelis.isEmpty()) {
                // Hubo resultados, pero ya están todos en tu catálogo: decirlo, en vez de no mostrar nada.
                item {
                    Text(
                        "Todo el anime que encontré ya está en tu catálogo ✓", color = Pal.Muted, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
            if (pelis.isNotEmpty()) {
                val corto = !todosLosTitulos && pelis.size > POR_GRUPO + 2
                item(key = "t-titulos") { SectionTitle("Películas y series 🎬", action = if (corto) "Ver las ${pelis.size}" else null, onAction = { todosLosTitulos = true }) }
                items((if (corto) pelis.take(POR_GRUPO) else pelis).chunked(cols), key = { "p${it.first().clave}" }) { row ->
                    FilaDe(cols, row) { t -> Box(Modifier.recordarFoco("p${t.clave}").appear(pelis.indexOf(t))) { TituloCard(t) { onTitulo(t.clave) } } }
                }
            }
            errorTitulos?.let { e -> item(key = "e-titulos") { Text("Películas y series: $e", color = Color(0xFFFFB4B4), fontSize = 12.sp) } }
        }
        if (query.trim().length >= 2 && canales.isNotEmpty()) {
            item { SectionTitle("Canales 📺") }
            items(canales, key = { "c${it.id}" }) { ch -> CanalFila(ch) { com.mochi.player.Motor.abrirCanal(context, ch.id) } }
        }
        if (query.trim().length < 2 && enlace == null && sugerencias.isNotEmpty()) {
            item(key = "gustar") { SectionTitle("Te puede gustar 💫") }
            sugerencias.forEach { (title, list) ->
                item(key = "gustar-t-$title") {
                    Text("Porque viste $title", color = Pal.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp))
                }
                item(key = "gustar-$title") {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(list, key = { it.id }) { m -> Box(Modifier.appear(list.indexOf(m))) { RecCard(m) { openGroup(listOf(m)) } } }
                    }
                }
            }
        }
        if (query.trim().length < 2 && enlace == null && season.isNotEmpty()) {
            item {
                val today = LocalDate.now()
                SectionTitle("Estrenos de " + (Franchising.seasonLabel(currentSeasonCode(today), today.year) ?: "esta temporada"))
            }
            items(season.take(20).chunked(cols), key = { "s${it.first().first().id}" }) { row ->
                FilaDe(cols, row) { group ->
                    Box(Modifier.appear(season.indexOf(group))) {
                        SourceCard(group, inCatalog = group.any { known.containsKey(it.id) }, onClick = { openGroup(group) })
                    }
                }
            }
        }

        if (query.trim().length < 2 && enlace == null && favoritos.isNotEmpty()) {
            item(key = "favs") { SectionTitle("Tus canales ⭐") }
            items(favoritos, key = { "f${it.id}" }) { ch -> CanalFila(ch) { com.mochi.player.Motor.abrirCanal(context, ch.id) } }
        }
        // 6.0: con un enlace escrito no se busca anime, así que no ofrece agregarlo a mano (un control solo si sirve)
        if (enlace == null) item {
            BotonTexto(onClick = { adding = query.trim() }) {
                Text("¿No está en AniList? Agrégalo a mano", color = Pal.Muted, fontSize = 13.sp)
            }
        }
        item { Text("Datos de anime: AniList (anilist.co). Películas y series: TMDB.", color = Pal.Muted, fontSize = 11.sp) }
    }


    adding?.let { initial ->
        FranchiseDialog(
            existing = null,
            initialTitle = initial,
            onDismiss = { adding = null },
            onSave = { title, alt, synopsis ->
                adding = null
                scope.launch {
                    val id = store.write { it.addFranchise(title, alt, synopsis) }
                    onOpen(id)
                }
            },
        )
    }
}

/** Un resultado de la fuente: un grupo de obras de la misma franquicia, mostrado por su obra principal. */
@Composable
private fun SourceCard(group: List<SourceMedia>, inCatalog: Boolean = false, onClick: () -> Unit) {
    val root = Franchising.pickRoot(group)
    val tint = Franchising.parseColor(root.coverColor)
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp, onClick = onClick) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RemoteCover(root.coverUrl, tint, root.displayTitle, Modifier.width(72.dp).height(102.dp).clip(RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(root.displayTitle, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val other = root.romaji?.takeIf { it != root.displayTitle }
                if (other != null) Text(other, color = Pal.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    Franchising.kindOf(root.format).label,
                    root.startYear?.toString(),
                    root.episodes?.let { "$it ep." },
                ).joinToString(" · ")
                Text(meta, fontSize = 12.sp, color = Pal.Text.copy(alpha = 0.85f))
                if (group.size > 1) {
                    Text("${group.size} obras de la franquicia en estos resultados", fontSize = 12.sp, color = Pal.Muted)
                }
                if (inCatalog) Text("En tu catálogo", fontSize = 12.sp, color = Pal.Ok)
            }
        }
    }
}

/** Una película o serie: la misma tarjeta que un anime. */
@Composable
private fun TituloCard(t: Titulos.Titulo, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp, onClick = onClick) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RemoteCover(t.imagen, null, t.nombre, Modifier.width(72.dp).height(102.dp).clip(RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t.nombre, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    if (t.serie) "Serie" else "Película", t.anio.takeIf { it > 0 }?.toString(),
                    t.nota.takeIf { it > 0 }?.let { "★ " + String.format(java.util.Locale.ROOT, "%.1f", it) },
                ).joinToString(" · ")
                Text(meta, fontSize = 12.sp, color = Pal.Text.copy(alpha = 0.85f))
                if (t.resumen.isNotBlank()) Text(t.resumen, fontSize = 12.sp, lineHeight = 16.sp, color = Pal.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Portada desde internet (resultados todavía no guardados), con caché en memoria. */
@Composable
fun RemoteCover(url: String?, tint: Int?, title: String, modifier: Modifier) {
    val covers = LocalGraph.current.covers
    var bmp by remember(url) { mutableStateOf(url?.let { covers.cached(it) }) }
    LaunchedEffect(url) { if (url != null && bmp == null) bmp = covers.loadRemote(url) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Cover(null, tint, title, Modifier.matchParentSize(), initialsSize = 22)
        val b = bmp
        if (b != null) Image(b, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun LocalCard(f: Franchise, onOpen: (Long) -> Unit) {
    val store = LocalGraph.current.store
    val prods = store.productionsOf(f.id)
    val summary = Progress.summary(prods)
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp, onClick = { onOpen(f.id) }) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Cover(f.coverPath, f.tint, f.title, Modifier.width(72.dp).height(102.dp).clip(RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("FRANQUICIA", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = f.titleColorOrDefault())
                TitleLogo(f, maxHeight = 40.dp, fontSize = 17)
                val counts = Kind.entries.mapNotNull { k ->
                    val n = prods.count { it.kind == k }
                    if (n > 0) k.count(n) else null
                }
                Text(
                    if (counts.isEmpty()) "Sin producciones todavía" else counts.joinToString(" · "),
                    fontSize = 12.sp, color = Pal.Text.copy(alpha = 0.85f),
                )
                if (summary.inLibrary > 0) {
                    Text("En tu biblioteca · ${summary.completed} de ${summary.total} completadas", fontSize = 12.sp, color = Pal.Ok)
                }
            }
        }
    }
}

/** Un canal de tus listas: tocar lo pone en el reproductor. */
@Composable
internal fun CanalFila(ch: com.mochi.player.Motor.Canal, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text((if (ch.favorito) "★ " else "") + ch.nombre, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(ch.grupo, ch.lista).filter { it.isNotBlank() }.joinToString(" · "), color = Pal.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(AppIcons.Play, contentDescription = null, tint = Pal.Muted)
        }
    }
}

/** Lo pegado en el buscador es un enlace: una sola fila para abrirlo en el reproductor. */
@Composable
private fun EnlaceFila(enlace: String, onClick: () -> Unit) {
    val sitio = remember(enlace) { runCatching { android.net.Uri.parse(enlace).host?.removePrefix("www.") }.getOrNull() ?: enlace }
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Abrir este enlace", style = androidx.compose.material3.MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(sitio, color = Pal.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(AppIcons.Play, contentDescription = null, tint = Pal.Muted)
        }
    }
}
