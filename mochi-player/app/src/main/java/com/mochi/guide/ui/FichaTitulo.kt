package com.mochi.guide.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.Episode
import com.mochi.guide.domain.SePuedeVer
import com.mochi.guide.domain.intentar
import com.mochi.player.Titulos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

/** Fichas ya leídas (media hora): al volver del video o de otra temporada, todo está desde el principio. */
private class Leida(val ficha: Titulos.Ficha) {
    val capitulos = HashMap<Int, List<Titulos.Capitulo>>()
    val hasta = android.os.SystemClock.elapsedRealtime() + 30 * 60_000L
}
private val leidas = object : LinkedHashMap<String, Leida>() {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Leida>?) = size > 8
}
private fun leida(clave: String): Leida? = leidas[clave]?.takeIf { it.hasta > android.os.SystemClock.elapsedRealtime() }

/** Un capítulo de una serie, como se guarda en los vistos de la Biblioteca: «2x5». */
internal fun enSerie(temporada: Int, numero: Int) = "${temporada}x$numero"

/**
 * Con qué temporada se abre la ficha: la del último capítulo que abriste o, si terminaste esa temporada, la que sigue.
 * [temporadas]: número → cuántos capítulos tiene. null si la serie no tiene temporadas.
 */
internal fun temporadaInicial(temporadas: List<Pair<Int, Int>>, ultimo: Pair<Int, Int>?, vistos: Set<String>): Int? {
    val i = temporadas.indexOfFirst { it.first == ultimo?.first }
    if (ultimo == null || i < 0) return temporadas.firstOrNull()?.first
    val (numero, cuantos) = temporadas[i]
    val termino = cuantos > 0 && ultimo.second >= cuantos && enSerie(numero, ultimo.second) in vistos
    return if (termino) temporadas.getOrNull(i + 1)?.first ?: numero else numero
}

/** Una película o serie (TMDB): la misma ficha que un anime, con temporadas, capítulos y la fuente con que se ve. */
@Composable
fun FichaTitulo(clave: String, onBack: () -> Unit) {
    val g = LocalGraph.current
    val context = LocalContext.current
    val tele = anchoTele()
    var ficha by remember(clave) { mutableStateOf(leida(clave)?.ficha) }
    var error by remember(clave) { mutableStateOf<String?>(null) }
    var intento by remember(clave) { mutableIntStateOf(0) }
    val titulo = ficha?.titulo ?: remember(clave) { Titulos.recordado(clave) }
    LaunchedEffect(clave, intento) {
        if (ficha != null) return@LaunchedEffect
        error = null
        val r = withContext(Dispatchers.IO) { intentar { Titulos.ficha(context, clave) } }
        r.getOrNull()?.let { leidas[clave] = Leida(it); ficha = it } ?: run { error = r.exceptionOrNull()?.message ?: "No pude leer la ficha. Revisa la conexión." }
    }

    // Lo visto y el último capítulo que abriste: se vuelve a leer al volver del video y al marcar.
    val vuelta = vueltas()
    var cambio by remember(clave) { mutableIntStateOf(0) }
    var vistos by remember(clave) { mutableStateOf<Set<String>>(emptySet()) }
    var ultimo by remember(clave) { mutableStateOf<Pair<Int, Int>?>(null) }
    var sabido by remember(clave) { mutableStateOf(false) }
    LaunchedEffect(clave, titulo != null, vuelta, cambio) {
        val t = titulo ?: return@LaunchedEffect
        if (t.serie) {
            val (v, u) = withContext(Dispatchers.IO) { g.biblioteca.vistosEnSitio(clave) to Titulos.ultimo(context, t)?.let { it[0] to it[1] } }
            vistos = v; ultimo = u
        }
        sabido = true
    }

    var temporada by rememberSaveable(clave) { mutableIntStateOf(0) }
    LaunchedEffect(ficha, sabido) {
        val f = ficha
        if (f != null && sabido && temporada == 0) temporada = temporadaInicial(f.temporadas.map { it.numero to it.capitulos }, ultimo, vistos) ?: 0
    }
    var capitulos by remember(clave, temporada) { mutableStateOf(leida(clave)?.capitulos?.get(temporada)) }
    var errorCap by remember(clave, temporada) { mutableStateOf<String?>(null) }
    var intentoCap by remember(clave) { mutableIntStateOf(0) }
    LaunchedEffect(clave, ficha != null, temporada, intentoCap) {
        val f = ficha
        if (f == null || temporada == 0 || capitulos != null) return@LaunchedEffect
        errorCap = null
        val r = withContext(Dispatchers.IO) { intentar { Titulos.capitulos(context, f.titulo, temporada) } }
        r.getOrNull()?.let { leidas[clave]?.capitulos?.put(temporada, it); capitulos = it } ?: run { errorCap = r.exceptionOrNull()?.message ?: "No pude leer los capítulos." }
    }

    // Mientras se abre uno no se puede tocar otro: "" = la película, «2x5» = ese capítulo.
    var abriendo by remember { mutableStateOf<String?>(null) }
    fun ver(t: Titulos.Titulo, c: Titulos.Capitulo?) {
        if (abriendo != null) return
        abriendo = c?.let { enSerie(it.temporada, it.numero) } ?: ""
        Titulos.reproducir(context, t, c) { abierto, motivo ->
            abriendo = null; cambio++
            if (!abierto) toast(context, motivo ?: "No pude abrirlo")
        }
    }

    val foco = remember { FocusRequester() }
    val sePuedeTocar = titulo?.serie == false || capitulos != null || (error ?: errorCap) != null
    LaunchedEffect(sePuedeTocar) { if (tele && sePuedeTocar) { kotlinx.coroutines.delay(200); runCatching { foco.requestFocus() } } }
    val lista = rememberLazyListState()
    val margen = Modifier.padding(horizontal = margenFicha())
    val hoy = remember(vuelta) { LocalDate.now().toString() }

    Box(Modifier.fillMaxSize()) {
        Fondo(titulo?.fondo ?: titulo?.imagen) {
            if (lista.firstVisibleItemIndex > 0) 1f else (lista.firstVisibleItemScrollOffset / (lista.layoutInfo.viewportSize.height * 0.4f).coerceAtLeast(1f)).coerceAtMost(1f)
        }
        LazyColumn(state = lista, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "cabecera") {
                Column(margen.statusBarsPadding().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoundIconButton(AppIcons.Back, "Volver", onBack)
                    Spacer(Modifier.height(if (tele) 40.dp else 96.dp))
                    if (titulo != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
                            RemoteCover(titulo.imagen, null, titulo.nombre, Modifier.width(96.dp).height(144.dp).clip(Forma.Portada))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                // Un nombre largo se achica en vez de cortarse.
                                androidx.compose.foundation.text.BasicText(
                                    titulo.nombre, style = MaterialTheme.typography.headlineMedium.copy(color = Pal.Text, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified), maxLines = 3, overflow = TextOverflow.Ellipsis,
                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = Letra.Seccion, maxFontSize = Letra.Pantalla),
                                )
                                Text(datos(titulo, ficha), color = Pal.Muted, fontSize = Letra.Detalle)
                            }
                        }
                        Botones(titulo, ficha, temporada, capitulos, ultimo, vistos, hoy, foco, abriendo != null) { ver(titulo, it) }
                        if (titulo.resumen.isNotBlank()) ExpandableText(titulo.resumen, collapsedLines = 4)
                    }
                }
            }
            val e = error
            if (e != null && (titulo == null || titulo.serie)) {
                item(key = "error") {
                    EmptyNote("No se pudo abrir", e, modifier = margen, action = { PrimaryButton("Reintentar", AppIcons.Refresh, onClick = { intento++ }, modifier = Modifier.focusRequester(foco)) })
                }
            } else if (titulo == null || (titulo.serie && ficha == null)) {
                item(key = "cargando") { Cargando(if (titulo == null) "Cargando la ficha…" else "Cargando las temporadas…", margen) }
            }
            val f = ficha
            if (f != null && f.titulo.serie) {
                if (f.temporadas.isEmpty()) item(key = "vacio") { Text("TMDB todavía no tiene capítulos de esta serie.", margen, color = Pal.Muted, fontSize = Letra.Detalle) }
                else item(key = "temporadas") {
                    PillRow(padding = PaddingValues(horizontal = margenFicha())) {
                        f.temporadas.forEach { t ->
                            Pill(t.nombre.ifBlank { "Temporada ${t.numero}" }, t.numero == temporada, onClick = { temporada = t.numero }, count = t.capitulos.takeIf { it > 0 })
                        }
                    }
                }
                val caps = capitulos
                val ec = errorCap
                when {
                    f.temporadas.isEmpty() -> {}
                    ec != null -> item(key = "error-cap") {
                        EmptyNote("No pude cargar los capítulos", ec, modifier = margen, action = { PrimaryButton("Reintentar", AppIcons.Refresh, onClick = { intentoCap++ }, modifier = Modifier.focusRequester(foco)) })
                    }
                    caps == null -> item(key = "cargando-cap") { Cargando("Cargando los capítulos…", margen) }
                    caps.isEmpty() -> item(key = "sin-cap") { Text("Esta temporada todavía no tiene capítulos.", margen, color = Pal.Muted, fontSize = Letra.Detalle) }
                    else -> items(caps, key = { enSerie(it.temporada, it.numero) }) { c ->
                        val id = enSerie(c.temporada, c.numero)
                        CapituloFila(
                            Episode(c.numero, c.nombre, c.resumen, c.imagen, c.fecha, minutes = c.minutos.takeIf { it > 0 }),
                            watched = id in vistos, accent = acento(), ver = sePuedeVer(c.fecha, hoy), avance = null, abriendo = abriendo == id,
                            modifier = margen,
                            onVer = { ver(f.titulo, c) },
                            onToggleWatched = { g.biblioteca.marcarEnSitio(clave, id, id !in vistos); cambio++ },
                        )
                    }
                }
            }
        }
        BarraFicha(lista, titulo?.nombre, onBack)
    }
}

/** Solo no lleva ▶ lo que tiene fecha y todavía no llega. */
internal fun sePuedeVer(fecha: String?, hoy: String): SePuedeVer =
    if (fecha != null && fecha.length >= 10 && fecha.take(10) > hoy) SePuedeVer.NoSale(fecha.take(10)) else SePuedeVer.Si

private fun datos(t: Titulos.Titulo, f: Titulos.Ficha?): String = listOfNotNull(
    if (t.serie) "Serie" else "Película",
    t.anio.takeIf { it > 0 }?.toString(),
    f?.minutos?.takeIf { it > 0 && !t.serie }?.let { if (it >= 60) "${it / 60} h ${it % 60} min" else "$it min" },
    f?.temporadas?.size?.takeIf { it > 0 }?.let { if (it == 1) "1 temporada" else "$it temporadas" },
    t.nota.takeIf { it > 0 }?.let { "★ " + String.format(Locale.ROOT, "%.1f", it) },
    f?.generos?.takeIf { it.isNotEmpty() },
).joinToString(" · ")

@Composable
private fun Cargando(texto: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
        Text(texto, color = Pal.Muted, fontSize = Letra.Detalle)
    }
}

/** El botón grande (la película, o el capítulo que toca de la temporada elegida) y, debajo o al lado, la fuente. */
@Composable
private fun Botones(
    t: Titulos.Titulo, ficha: Titulos.Ficha?, temporada: Int, capitulos: List<Titulos.Capitulo>?, ultimo: Pair<Int, Int>?, vistos: Set<String>,
    hoy: String, foco: FocusRequester, abriendo: Boolean, onVer: (Titulos.Capitulo?) -> Unit,
) {
    val tele = anchoTele()
    val grande: @Composable (Modifier) -> Unit = { m ->
        if (!t.serie) {
            when (val se = sePuedeVer(t.fecha, hoy)) {
                SePuedeVer.Si -> PrimaryButton(if (abriendo) "Abriendo…" else "Reproducir", AppIcons.Play, onClick = { onVer(null) }, modifier = m.focusRequester(foco))
                else -> Text(se.motivo.orEmpty(), color = acento(), fontSize = Letra.Texto, fontWeight = FontWeight.SemiBold)
            }
        } else {
            val salidos = capitulos.orEmpty().filter { sePuedeVer(it.fecha, hoy) == SePuedeVer.Si }
            val deEsta = salidos.filter { enSerie(it.temporada, it.numero) in vistos }.map { it.numero.toString() }.toSet()
            val aMedias = ultimo?.takeIf { it.first == temporada && it.second.toString() !in deEsta }?.second?.toString()
            elQueToca(salidos.map { it.numero.toString() }, deEsta, aMedias)?.let { (n, texto) ->
                val deCual = if ((ficha?.temporadas?.size ?: 0) > 1) " · T$temporada" else ""
                PrimaryButton(
                    if (abriendo) "Abriendo…" else texto + deCual, AppIcons.Play,
                    onClick = { salidos.firstOrNull { it.numero.toString() == n }?.let(onVer) }, modifier = m.focusRequester(foco),
                )
            }
        }
    }
    // El anime se ve siempre en AnimeAV1: ahí no hay nada que elegir.
    if (tele) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { grande(Modifier); if (!t.anime) BotonFuente() }
    else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { grande(Modifier.fillMaxWidth()); if (!t.anime) BotonFuente() }
}

/** «Fuente: automática»: servidor y subtítulos con que se ven las películas y series. Lo que elijas queda guardado. */
@Composable
private fun BotonFuente() {
    val context = LocalContext.current
    var abierto by remember { mutableStateOf(false) }
    var servidor by remember { mutableStateOf(Titulos.servidor(context)) }
    GhostButton("Fuente: ${Titulos.nombreServidor(servidor)}", AppIcons.Settings, onClick = { abierto = true })
    if (!abierto) return
    var subtitulos by remember { mutableStateOf(Titulos.subtitulos(context)) }
    val servidores = remember { Titulos.servidores() }
    val conocido = servidores.any { it.valor == servidor }
    var varios by remember { mutableStateOf(!conocido) }
    var orden by remember { mutableStateOf(if (conocido) "" else servidor) }
    fun elegir(v: String): Boolean = Titulos.ponerServidor(context, v).also { if (it) servidor = v }
    Hoja(
        escribe = varios, onDismissRequest = { abierto = false },
        title = { Text("Fuente para ver", fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item { Text("Las películas y series se ven con BingeAPI. Si una no parte o se traba, prueba otro servidor.", color = Pal.Muted, fontSize = Letra.Detalle) }
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Subtítulos en español", Modifier.weight(1f), fontSize = Letra.Texto)
                        MochiSwitch(subtitulos) { subtitulos = it; Titulos.ponerSubtitulos(context, it) }
                    }
                }
                item { Text("Servidor", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp)) }
                items(servidores, key = { "s" + it.valor }) { s -> Opcion(s.nombre, s.detalle, !varios && s.valor == servidor) { if (elegir(s.valor)) varios = false } }
                item { Opcion("Varios, en orden…", "Los prueba en el orden que escribas", varios) { varios = true } }
                if (varios) item {
                    TextField(
                        value = orden, onValueChange = { orden = it.filter { c -> c.isDigit() || c == ',' }.take(60) },
                        placeholder = { Text("94,88,80") }, singleLine = true, keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().tecladoConOk(), colors = coloresCampo(), shape = Forma.Portada
                    )
                }
            }
        },
        confirmButton = {
            BotonTexto(onClick = {
                if (varios && orden.isNotEmpty() && !elegir(orden.trim(','))) toast(context, "Escribe los números separados por coma") else abierto = false
            }) { Text("Listo") }
        },
    )
}

@Composable
private fun Opcion(nombre: String, detalle: String, elegida: Boolean, onClick: () -> Unit) {
    FocoSurface(onClick = onClick, shape = Forma.Chica, color = if (elegida) Pal.Elegido else Pal.CardStrong, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(nombre, fontSize = Letra.Texto, fontWeight = FontWeight.SemiBold)
                Text(detalle, color = Pal.Muted, fontSize = Letra.Detalle)
            }
            if (elegida) Icon(AppIcons.Check, contentDescription = "Elegida", tint = Pal.Text)
        }
    }
}
