package com.mochi.guide.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.TextField
import androidx.compose.ui.input.key.key
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.domain.Franchising
import com.mochi.guide.domain.Progress
import com.mochi.guide.domain.SourceMedia
import com.mochi.player.Titulos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.time.LocalDate

/**
 * Las películas y series encontradas para [texto]: las tandas que ya llegaron. Lleva su texto para que una tanda nunca
 * se sume a otra búsqueda.
 */
internal data class Tandas<T>(val texto: String = "", val lista: List<T> = emptyList(), val pagina: Int = 0, val hayMas: Boolean = false) {
    /** Suma la tanda siguiente. TMDB puede repetir un título entre tandas: entra una sola vez. */
    fun mas(nuevos: List<T>, hayMas: Boolean, clave: (T) -> Any) = copy(lista = (lista + nuevos).distinctBy(clave), pagina = pagina + 1, hayMas = hayMas)
}

/** Columnas de Explorar según lo elegido en Ajustes › Personalización (1 = lista, 2 o 3 = cuadrícula). En la tele caben más. */
internal fun columnas(vista: Int, tele: Boolean): Int = when (vista) { 1 -> if (tele) 2 else 1; 2 -> if (tele) 5 else 2; else -> if (tele) 7 else 3 }

/** La última búsqueda terminada: al volver de una ficha los resultados están ahí, sin esperar ni buscar de nuevo. */
private object Ultima {
    var texto = ""
    var online: List<List<SourceMedia>>? = null
    var titulos: Tandas<Titulos.Titulo>? = null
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
    val g = LocalGraph.current
    // Lista o cuadrícula: se elige en Ajustes › Personalización.
    val enCuadricula = g.prefs.explorarVista > 1
    val cols = columnas(g.prefs.explorarVista, anchoTele())
    val lista = rememberLazyListState()
    val store = g.store
    val sync = g.sync
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    // Búsqueda pedida desde afuera (capturas automáticas).
    LaunchedEffect(g.ui.pendingSearch) { g.ui.pendingSearch?.let { query = it; g.ui.pendingSearch = null; lista.scrollToItem(0) } }
    val previa = remember { Ultima.takeIf { query.isNotBlank() && it.texto == query.trim() } }
    var online by remember { mutableStateOf(previa?.online ?: emptyList()) }
    var season by remember { mutableStateOf(sync.seasonCache ?: emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var titulos by remember { mutableStateOf(previa?.titulos ?: Tandas()) }
    var buscandoMas by remember { mutableStateOf(false) }
    var errorMas by remember { mutableStateOf<String?>(null) }
    var buscandoTitulos by remember { mutableStateOf(false) }
    var errorTitulos by remember { mutableStateOf<String?>(null) }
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
    LaunchedEffect(Opciones.cambios) {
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
        errorTitulos = null; errorMas = null
        if (text.length < 2 || com.mochi.player.Motor.enlaceEn(text) != null) { titulos = Tandas(); buscandoTitulos = false; return@LaunchedEffect }
        Ultima.de(text)
        Ultima.titulos?.let { titulos = it; buscandoTitulos = false; return@LaunchedEffect }
        buscandoTitulos = true
        delay(650)
        try {
            val p = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Titulos.buscar(context, text, 1) }
            titulos = Tandas<Titulos.Titulo>(text).mas(p.titulos, p.hayMas) { it.clave }
            Ultima.de(text); Ultima.titulos = titulos
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            titulos = Tandas()
            errorTitulos = e.message
        }
        buscandoTitulos = false
    }
    // La búsqueda completa, sin botones: al acercarte al final llega la tanda que sigue, hasta que no queden más.
    val cercaDelFinal by remember { derivedStateOf { lista.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 8 } } }
    LaunchedEffect(titulos.texto, titulos.pagina, titulos.hayMas, errorMas) {
        val de = titulos
        if (!de.hayMas || errorMas != null) return@LaunchedEffect
        delay(150)   // que lo recién llegado alcance a ocupar su lugar antes de mirar si falta poco para el final
        snapshotFlow { cercaDelFinal }.first { it }
        buscandoMas = true
        try {
            val p = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Titulos.buscar(context, de.texto, de.pagina + 1) }
            if (titulos.texto == de.texto && query.trim() == de.texto) {
                titulos = de.mas(p.titulos, p.hayMas) { it.clave }
                Ultima.de(de.texto); Ultima.titulos = titulos
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMas = e.message ?: "sin conexión"
        } finally {
            buscandoMas = false
        }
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
        scope.launch {
            try {
                onOpen(sync.abrir(group))   // lo que ya tienes abre al instante
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, e.message ?: "No se pudo importar")
            }
        }
    }

    val tele = anchoTele()
    val teclado = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focos = androidx.compose.ui.platform.LocalFocusManager.current
    LazyColumn(
        state = lista,
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            val dictar = rememberDictado { query = it }
            val teles = g.dispositivos.vinculados.filter { it.tele }
            val alcance = androidx.compose.runtime.rememberCoroutineScope()
            var elegirTele by remember { mutableStateOf(false) }
            fun enLaTele(v: com.mochi.guide.enlace.Vinculado) { val t = query.trim(); alcance.launch { toast(context, g.dispositivos.buscarEn(v.id, t) ?: "Buscando «$t» en ${v.nombre}") } }
            if (elegirTele) HojaMenu("¿En qué tele?", teles.map { v -> Accion(v.nombre, AppIcons.Tv) { elegirTele = false; enLaTele(v) } }) { elegirTele = false }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
            CampoTele(Forma.Tarjeta) { campoMod ->
            TextField(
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
                shape = Forma.Tarjeta,
                colors = coloresCampo(),
                modifier = Modifier.fillMaxWidth().then(campoMod),
            )
            }
            }
            if (!anchoTele() && query.isNotBlank() && teles.isNotEmpty())
                RoundIconButton(AppIcons.Tv, "Buscar en la tele", { teclado?.hide(); if (teles.size == 1) enLaTele(teles[0]) else elegirTele = true }, background = Pal.Alta)
            else if (dictar != null) RoundIconButton(AppIcons.Micro, "Buscar por voz", dictar, background = Pal.Alta)
            }
        }
        if (enlace != null) {
            item(key = "enlace") { EnlaceFila(enlace) { com.mochi.player.Motor.abrirEnlace(context, enlace) } }
        }
        val err = error
        if (err != null) {
            item { Text("$err. Lo que ya tienes guardado sigue disponible.", color = Pal.Peligro, fontSize = Letra.Detalle) }
        }

        if (local.isNotEmpty()) {
            item { SectionTitle(if (q.isEmpty()) "Tu catálogo" else "En tu catálogo") }
            items(local.chunked(cols), key = { "l${it.first().id}" }) { row ->
                FilaDe(cols, row) { f -> Box(Modifier.recordarFoco("f${f.id}").appear(row.indexOf(f))) { if (enCuadricula) LocalPortada(f, onOpen) else LocalCard(f, onOpen) } }
            }
        }

        if (query.trim().length >= 2 && enlace == null) {
            val fresh = online.filter { group -> group.none { known.containsKey(it.id) } || group.any(sync::porSeparar) }
            val pelis = sinAnimeRepetido(titulos.lista, Titulos.esId(query), online.isNotEmpty(), loading) { it.anime }
            val buscando = loading || buscandoTitulos
            if (fresh.isNotEmpty()) {
                item(key = "t-anime") { SectionTitle("Anime") }
                items(fresh.chunked(cols), key = { "r${it.first().first().id}" }) { row ->
                    FilaDe(cols, row) { group -> Box(Modifier.appear(row.indexOf(group))) { SourceCard(group, enCuadricula, onClick = { openGroup(group) }) } }
                }
            } else if (!buscando && err == null && errorTitulos == null && local.isEmpty() && canales.isEmpty() && pelis.isEmpty() && !titulos.hayMas) {
                item {
                    EmptyNote("Sin resultados", "No encontré «${query.trim()}» ni en anime, ni en películas y series, ni en tus canales. Prueba con el nombre original o en inglés.")
                }
            } else if (!loading && err == null && online.isNotEmpty() && pelis.isEmpty()) {
                // Hubo resultados, pero ya están todos en tu catálogo: decirlo, en vez de no mostrar nada.
                item {
                    Text(
                        "Todo el anime que encontré ya está en tu catálogo", color = Pal.Muted, fontSize = Letra.Detalle,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
            // Los canales van antes: son pocos, y las películas y series siguen llegando mientras bajas.
            if (canales.isNotEmpty()) {
                item(key = "t-canales") { SectionTitle("Canales") }
                items(canales, key = { "c${it.id}" }) { ch -> CanalFila(ch) { com.mochi.player.Motor.abrirCanal(context, ch.id) } }
            }
            if (pelis.isNotEmpty()) {
                item(key = "t-titulos") { SectionTitle("Películas y series") }
                items(pelis.chunked(cols), key = { "p${it.first().clave}" }) { row ->
                    FilaDe(cols, row) { t -> Box(Modifier.recordarFoco("p${t.clave}").appear(row.indexOf(t))) { TituloCard(t, enCuadricula) { onTitulo(t.clave) } } }
                }
            }
            if (buscandoMas) item(key = "mas") { Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) } }
            errorMas?.let { e -> item(key = "e-mas") { BotonTexto(onClick = { errorMas = null }) { Text("No pude traer más: $e. Reintentar", color = Pal.Peligro, fontSize = Letra.Detalle) } } }
            errorTitulos?.let { e -> item(key = "e-titulos") { Text("Películas y series: $e", color = Pal.Peligro, fontSize = Letra.Detalle) } }
        }
        if (query.trim().length < 2 && enlace == null && sugerencias.isNotEmpty()) {
            item(key = "gustar") { SectionTitle("Te puede gustar") }
            sugerencias.forEach { (title, list) ->
                item(key = "gustar-t-$title") {
                    Text("Porque viste $title", color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                item(key = "gustar-$title") {
                    androidx.compose.foundation.lazy.LazyRow(Modifier.hastaElBorde(20.dp).quedaEnLaFila(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(entreTarjetas())) {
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
            items(season.take(if (enCuadricula) 21 else 20).chunked(cols), key = { "s${it.first().first().id}" }) { row ->
                FilaDe(cols, row) { group ->
                    Box(Modifier.appear(row.indexOf(group))) {
                        SourceCard(group, enCuadricula, inCatalog = group.any { known.containsKey(it.id) }, onClick = { openGroup(group) })
                    }
                }
            }
        }

        if (query.trim().length < 2 && enlace == null && favoritos.isNotEmpty()) {
            item(key = "favs") { SectionTitle("Tus canales") }
            items(favoritos, key = { "f${it.id}" }) { ch -> CanalFila(ch) { com.mochi.player.Motor.abrirCanal(context, ch.id) } }
        }
        item { Text("Datos de anime: AniList (anilist.co). Películas y series: TMDB.", color = Pal.Muted, fontSize = Letra.Minimo) }
    }
}

/** Cuadrícula: la portada manda, con su nombre y un dato debajo. Todas las de Explorar se ven igual. */
@Composable
private fun PortadaCard(nombre: String, detalle: String, onClick: () -> Unit, propio: Boolean = false, onLargo: (() -> Unit)? = null, portada: @Composable (Modifier) -> Unit) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val forma = Forma.Portada
    Column(Modifier.fillMaxWidth().tarjetaClic(source, forma, onLargo, onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        portada(Modifier.fillMaxWidth().aspectRatio(2f / 3f).anilloPortada(source, forma).clip(forma))
        Text(nombre, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detalle.isNotEmpty()) Text(detalle, fontSize = Letra.Minimo, color = if (propio) Pal.Ok else Pal.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Las opciones de una franquicia son las de la temporada que sigues. null si no tiene ninguna. */
private fun opcionesDe(l: List<com.mochi.guide.data.Production>): (() -> Unit)? = principal(l)?.let { p -> { Opciones.abrir(Sobre.Obra(p.id)) } }

@Composable
private fun LocalPortada(f: Franchise, onOpen: (Long) -> Unit) {
    val prods = LocalGraph.current.store.productionsOf(f.id)
    val s = Progress.summary(prods)
    PortadaCard(f.title, if (s.inLibrary > 0) "En tu biblioteca" else "En tu catálogo", { onOpen(f.id) }, propio = true, onLargo = opcionesDe(prods)) { Cover(f.coverPath, f.tint, f.title, it) }
}

/** Un resultado de la fuente: un grupo de obras de la misma franquicia, mostrado por su obra principal. */
@Composable
private fun SourceCard(group: List<SourceMedia>, enCuadricula: Boolean, inCatalog: Boolean = false, onClick: () -> Unit) {
    val root = Franchising.pickRoot(group)
    val tint = Franchising.parseColor(root.coverColor)
    val largo = { Opciones.abrir(Sobre.Fuente(root, onClick)) }
    if (enCuadricula) {
        val detalle = if (inCatalog) "En tu catálogo" else listOfNotNull(Franchising.kindOf(root.format).label, root.startYear?.toString()).joinToString(" · ")
        PortadaCard(root.displayTitle, detalle, onClick, propio = inCatalog, onLargo = largo) { RemoteCover(root.coverUrl, tint, root.displayTitle, it) }
        return
    }
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp, onLargo = largo, onClick = onClick) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RemoteCover(root.coverUrl, tint, root.displayTitle, Modifier.width(72.dp).height(102.dp).clip(Forma.Portada))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(root.displayTitle, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val other = root.romaji?.takeIf { it != root.displayTitle }
                if (other != null) Text(other, color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    Franchising.kindOf(root.format).label,
                    root.startYear?.toString(),
                    root.episodes?.let { "$it ep." },
                ).joinToString(" · ")
                Text(meta, fontSize = Letra.Detalle, color = Pal.Text.copy(alpha = 0.85f))
                if (group.size > 1) {
                    Text("${group.size} obras de la franquicia en estos resultados", fontSize = Letra.Detalle, color = Pal.Muted)
                }
                if (inCatalog) Text("En tu catálogo", fontSize = Letra.Detalle, color = Pal.Ok)
            }
        }
    }
}

/** Una película o serie: la misma tarjeta que un anime. */
@Composable
private fun TituloCard(t: Titulos.Titulo, enCuadricula: Boolean, onClick: () -> Unit) {
    val largo = { Opciones.abrir(Sobre.Titulo(t, onClick)) }
    if (enCuadricula) {
        PortadaCard(t.nombre, listOfNotNull(if (t.serie) "Serie" else "Película", t.anio.takeIf { it > 0 }?.toString()).joinToString(" · "), onClick, onLargo = largo) { RemoteCover(t.imagen, null, t.nombre, it) }
        return
    }
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp, onLargo = largo, onClick = onClick) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RemoteCover(t.imagen, null, t.nombre, Modifier.width(72.dp).height(102.dp).clip(Forma.Portada))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t.nombre, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    if (t.serie) "Serie" else "Película", t.anio.takeIf { it > 0 }?.toString(),
                    t.nota.takeIf { it > 0 }?.let { "★ " + String.format(java.util.Locale.ROOT, "%.1f", it) },
                ).joinToString(" · ")
                Text(meta, fontSize = Letra.Detalle, color = Pal.Text.copy(alpha = 0.85f))
                if (t.resumen.isNotBlank()) Text(t.resumen, fontSize = Letra.Detalle, color = Pal.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp, onLargo = opcionesDe(prods), onClick = { onOpen(f.id) }) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Cover(f.coverPath, f.tint, f.title, Modifier.width(72.dp).height(102.dp).clip(Forma.Portada))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Franquicia", fontSize = Letra.Minimo, fontWeight = FontWeight.SemiBold, color = f.titleColorOrDefault())
                TitleLogo(f, maxHeight = 40.dp, fontSize = 17)
                val counts = Kind.entries.mapNotNull { k ->
                    val n = prods.count { it.kind == k }
                    if (n > 0) k.count(n) else null
                }
                Text(
                    if (counts.isEmpty()) "Sin producciones todavía" else counts.joinToString(" · "),
                    fontSize = Letra.Detalle, color = Pal.Text.copy(alpha = 0.85f),
                )
                if (summary.inLibrary > 0) {
                    Text("En tu biblioteca · ${summary.completed} de ${summary.total} completadas", fontSize = Letra.Detalle, color = Pal.Ok)
                }
            }
        }
    }
}

/** Un canal de tus listas: tocar lo pone en el reproductor. */
@Composable
internal fun CanalFila(ch: com.mochi.player.Motor.Canal, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onLargo = { Opciones.abrir(Sobre.Canal(ch.id)) }, onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(ch.nombre, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(ch.grupo, ch.lista).filter { it.isNotBlank() }.joinToString(" · "), color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (ch.favorito) Icon(AppIcons.EstrellaLlena, contentDescription = "Favorito", tint = acento(), modifier = Modifier.padding(end = 12.dp).size(16.dp))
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
                Text(sitio, color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(AppIcons.Play, contentDescription = null, tint = Pal.Muted)
        }
    }
}
