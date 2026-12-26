package com.mochi.guide.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochi.guide.data.AppGraph
import com.mochi.guide.domain.intentar
import com.mochi.guide.net.AniList
import com.mochi.player.Motor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Lo último que mostró la pantalla: al volver de una ficha está todo en su lugar, sin esperar. */
private object UltimosNuevos {
    var lista = emptyList<Motor.NuevoAv1>()
    var estrenos = emptyMap<Pair<Int, Int>, AniList.Airing>()
    /** Número de MyAnimeList de cada serie del sitio (0 = la página no lo dice). */
    val mal = ConcurrentHashMap<String, Int>()
    /** Lo ya unido, por capítulo: al volver, cada tarjeta parte con su alto de verdad y la lista no se corre. */
    val uniones = ConcurrentHashMap<String, Union>()
    /** Sin apurar al sitio: de a dos páginas a la vez. */
    val turno = Semaphore(2)
}

private fun diaDe(epoch: Long): LocalDate = Instant.ofEpochSecond(epoch).atZone(CHILE).toLocalDate()

/** «Hoy», «Ayer» o «lun 21 dic». */
internal fun diaRelativo(d: LocalDate, hoy: LocalDate): String = when (d) {
    hoy -> "Hoy"
    hoy.minusDays(1) -> "Ayer"
    else -> dayLabel(d).replaceFirstChar { it.uppercase() }
}

/** El número de MyAnimeList de una serie de AnimeAV1: lo anotado o lo que dice su página. null si no se pudo leer. */
private suspend fun malDe(g: AppGraph, clave: String): Int? {
    UltimosNuevos.mal[clave]?.let { return it }
    val mal = withContext(Dispatchers.IO) {
        g.biblioteca.malDeSitio(clave).takeIf { it > 0 } ?: UltimosNuevos.turno.withPermit {
            intentar { Motor.serieAv1(clave) }.getOrNull()?.mal?.also { g.biblioteca.recordarMal(clave, it) }
        }
    }?.toInt() ?: return null
    UltimosNuevos.mal[clave] = mal
    return mal
}

/** Lo que se sabe de un capítulo nuevo al unirlo con tu biblioteca, siempre por su número de MyAnimeList. */
private class Union(val mal: Int, val produccion: Long?, val episodio: Int)

/**
 * «Capítulos nuevos»: lo que fue saliendo en AnimeAV1, hacia abajo y por día. A la izquierda, la hora en que apareció ahí;
 * dentro, la hora de estreno que da el Calendario. Se puede ver, abrir su ficha o sumarla a «Viendo».
 */
@Composable
fun CapitulosNuevosScreen(onBack: () -> Unit, onSerie: (String) -> Unit, onCalendario: () -> Unit) {
    val g = LocalGraph.current
    val context = LocalContext.current
    val tele = anchoTele()
    val vuelta = vueltas()
    var intento by remember { mutableIntStateOf(0) }
    var nuevos by remember { mutableStateOf(UltimosNuevos.lista) }
    var cargando by remember { mutableStateOf(true) }
    var fallo by remember { mutableStateOf(false) }
    LaunchedEffect(vuelta, intento) {
        cargando = true
        for (red in listOf(false, true)) {
            val r = withContext(Dispatchers.IO) { intentar { Motor.nuevosAv1(context, red, red && intento > 0) } }
            r.getOrNull()?.takeIf { it.isNotEmpty() }?.let { nuevos = it; UltimosNuevos.lista = it }
            fallo = r.isFailure
        }
        cargando = false
    }
    // La hora de estreno sale de las mismas semanas que muestra el Calendario (guardadas una hora, sin pedirlas dos veces).
    var estrenos by remember { mutableStateOf(UltimosNuevos.estrenos) }
    var sinEstrenos by remember { mutableStateOf(false) }
    LaunchedEffect(nuevos) {
        // Un capítulo puede aparecer un par de días después de su estreno: también la semana de antes.
        val lunes = nuevos.filter { it.salio > 0 }.flatMap { listOf(diaDe(it.salio), diaDe(it.salio).minusDays(2)) }.map { it.with(DayOfWeek.MONDAY) }.distinct()
        var falta = false
        lunes.forEach { l ->
            val semana = intentar { g.sync.calendarWeek(l.atStartOfDay(CHILE).toEpochSecond()) }.getOrNull()
            if (semana == null) falta = true
            else estrenos = estrenos + semana.mapNotNull { a -> a.media.malId?.let { (it to a.episode) to a } }
        }
        UltimosNuevos.estrenos = estrenos
        sinEstrenos = falta
    }

    val foco = remember { FocusRequester() }
    val hay = nuevos.isNotEmpty()
    LaunchedEffect(hay, cargando && !hay) { if (tele && (hay || !cargando)) { kotlinx.coroutines.delay(200); runCatching { foco.requestFocus() } } }
    val lista = rememberLazyListState()
    val margen = Modifier.padding(horizontal = margenFicha())
    val hoy = LocalDate.now(CHILE)
    // Sin hora (el sitio dejó de darla): arriba y sin inventar una.
    val dias = nuevos.groupBy { if (it.salio > 0) diaDe(it.salio) else null }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = lista, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item(key = "cabecera") {
                Column(margen.statusBarsPadding().padding(top = 10.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    RoundIconButton(AppIcons.Back, "Volver", onBack)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Capítulos nuevos", style = MaterialTheme.typography.headlineMedium)
                        Text("AnimeAV1 · hora de Chile", color = Pal.Muted, fontSize = Letra.Detalle)
                    }
                    GhostButton("Ver el Calendario", AppIcons.Calendar, onClick = onCalendario)
                    if (fallo && hay) Text("No pude ponerme al día con AnimeAV1. Esto es lo último que leí.", color = Pal.Muted, fontSize = Letra.Detalle)
                }
            }
            if (!hay) item(key = "estado") {
                if (cargando) Siluetas("Buscando los capítulos nuevos…", margen.padding(top = 12.dp), ancho = 112.dp, alto = 64.dp)
                else EmptyNote("No pude leer AnimeAV1", "Puede ser la conexión o que el sitio esté caído.", margen.padding(top = 12.dp),
                    action = { PrimaryButton("Reintentar", AppIcons.Refresh, onClick = { intento++ }, modifier = Modifier.focusRequester(foco)) })
            }
            dias.forEach { (dia, delDia) ->
                item(key = "dia-$dia") {
                    Text(dia?.let { diaRelativo(it, hoy) } ?: "Recién publicados", margen.padding(top = 20.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                }
                items(delDia, key = { "${it.clave}/${it.numero}" }) { n ->
                    FilaNuevo(
                        n, estrenos, margen, if (n === nuevos.first()) Modifier.focusRequester(foco) else Modifier,
                    ) { onSerie(n.clave) }
                }
            }
            if (hay) item(key = "nota") {
                Text(
                    "La hora de la izquierda es cuando el capítulo apareció en AnimeAV1. El estreno en Japón sale del Calendario y también está en hora de Chile. " +
                        "AnimeAV1 muestra solo sus últimos 20: más atrás puede faltar alguno." +
                        if (sinEstrenos) " Ahora no pude leer todos los estrenos." else "",
                    margen.padding(top = 20.dp), color = Pal.Muted, fontSize = Letra.Detalle,
                )
            }
        }
        BarraFicha(lista, "Capítulos nuevos", onBack)
    }
}

@Composable
private fun FilaNuevo(n: Motor.NuevoAv1, estrenos: Map<Pair<Int, Int>, AniList.Airing>, margen: Modifier, foco: Modifier, onFicha: () -> Unit) {
    val g = LocalGraph.current
    val store = g.store
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var intento by remember(n) { mutableIntStateOf(0) }
    var fallo by remember(n) { mutableStateOf(false) }
    val union by produceState<Union?>(UltimosNuevos.uniones["${n.clave}/${n.numero}"], n, store.productions, intento) {
        fallo = false
        val mal = malDe(g, n.clave)
        if (mal == null) { fallo = true; return@produceState }
        val s = if (mal > 0) intentar { g.capitulos.serie(mal, n.numero.toDouble()) }.getOrNull() else null
        value = Union(mal, s?.temporadas?.firstOrNull { it.actual }?.productionId, s?.episodio ?: 0).also { UltimosNuevos.uniones["${n.clave}/${n.numero}"] = it }
    }
    val estreno = union?.let { u -> n.numero.toIntOrNull()?.let { estrenos[u.mal to it] } }
    val produccion = union?.produccion?.let { id -> store.productions.firstOrNull { it.id == id } }
        ?: estreno?.let { e -> store.productions.firstOrNull { p -> p.anilistId == e.media.id || p.parts.any { it.anilistId == e.media.id } } }
    val sigue = produccion?.tracking != null
    val visto = (union?.episodio ?: 0) > 0 && (produccion?.tracking?.episode ?: 0) >= union!!.episodio
    var agregando by remember(n) { mutableStateOf(false) }
    val agregar: () -> Unit = {
        if (!agregando) {
            agregando = true
            scope.launch {
                try {
                    if (produccion != null) g.biblioteca.verViendo(produccion.id) else g.sync.addWatchingMal(union!!.mal)
                    toast(context, "¡${n.titulo} está en «Viendo»!")
                    AiriEventos.pasa(Momento.BIEN)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(context, e.message ?: "No se pudo agregar")
                } finally {
                    agregando = false
                }
            }
        }
    }
    val total = estreno?.media?.episodes
    val ultimo = total != null && (estreno?.episode ?: 0) >= total
    val punto = if (sigue) acento() else Pal.Elegido
    val linea = Pal.Linea
    Row(
        // La línea del tiempo: pasa por todas las filas del día, con un punto a la altura de la hora.
        margen.widthIn(max = 900.dp).fillMaxWidth().drawBehind {
            val x = 62.dp.toPx()
            drawLine(linea, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            drawCircle(punto, 5.dp.toPx(), Offset(x, 32.dp.toPx()))
        }.padding(vertical = 6.dp),
    ) {
        Text(if (n.salio > 0) timeLabel(n.salio) else "", Modifier.width(78.dp).padding(top = 14.dp), fontSize = Letra.Texto, fontWeight = FontWeight.Bold, maxLines = 1)
        // Tele: la tarjeta entera se quedaba con el foco y no se podía entrar a sus botones. Ahí se enfocan los botones, y uno abre la ficha.
        val tele = anchoTele()
        val alVolver = Modifier.recordarFoco("nuevo-${n.clave}/${n.numero}")
        GlassCard(Modifier.weight(1f).then(if (tele) Modifier else alVolver), radius = 20.dp, onLargo = {
            Opciones.abrir(Sobre.Otro("${n.titulo} · ep. ${n.numero}", buildList {
                add(Accion(if (visto) "Ver de nuevo" else "Ver", AppIcons.Play) { Motor.reproducirDe(context, n.clave, n.numero) })
                add(Accion("Ver ficha", AppIcons.Library, hacer = onFicha))
                if (!sigue && (union?.mal ?: 0) > 0) add(Accion("Agregar a «Viendo»", AppIcons.Plus, hacer = agregar))
            }))
        }, onClick = if (tele) null else onFicha) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RemoteCover(n.imagen, null, n.titulo, Modifier.width(96.dp).height(56.dp).clip(Forma.Chica))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(n.titulo, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull("Ep. ${n.numero}" + (total?.let { " de $it" } ?: ""), if (ultimo) "¡último!" else if (n.numero == "1") "¡estreno!" else null).joinToString(" · "),
                            color = if (ultimo || n.numero == "1") acento() else Pal.Muted, fontSize = Letra.Detalle,
                        )
                    }
                }
                estreno?.let { e ->
                    val d = diaDe(e.airingAt)
                    Text("Estreno en Japón: " + (if (n.salio > 0 && d == diaDe(n.salio)) "" else dayLabel(d) + ", ") + timeLabel(e.airingAt), color = Pal.Muted, fontSize = Letra.Detalle)
                }
                Row(Modifier.quedaEnLaFila(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonFila(if (visto) "Ver de nuevo" else "Ver", AppIcons.Play, foco) { Motor.reproducirDe(context, n.clave, n.numero) }
                    if (tele) BotonFila("Ficha", null, alVolver, onFicha)
                    if (sigue) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(start = 6.dp)) {
                        Icon(AppIcons.Check, null, Modifier.size(16.dp), tint = acento())
                        Text(if (visto) "Visto" else produccion?.tracking?.status?.label ?: "En tu lista", color = acento(), fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold)
                    }
                    // Sin su número de MyAnimeList no se ofrece: agregar por el nombre podría traer otra serie.
                    else if ((union?.mal ?: 0) > 0) BotonFila(if (agregando) "Agregando…" else "Viendo", AppIcons.Plus, onClick = agregar)
                    // No se pudo leer su página: sin ella no se sabe si la sigues ni cuándo se estrenó.
                    else if (fallo) BotonFila("Reintentar", AppIcons.Refresh) { intento++ }
                }
            }
        }
    }
}

@Composable
private fun BotonFila(texto: String, icono: ImageVector?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocoSurface(onClick = onClick, modifier = modifier, shape = Forma.Completa, color = Pal.Alta, contentColor = Pal.Text) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icono != null) Icon(icono, null, Modifier.size(16.dp), tint = Pal.Text)
            Text(texto, fontSize = Letra.Detalle, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** Los últimos tres en Inicio, hacia abajo y con su hora. Toda la tarjeta abre la pantalla completa. */
@Composable
internal fun NuevosCard(ultimos: List<Motor.NuevoAv1>, modifier: Modifier, onClick: () -> Unit) {
    val hoy = LocalDate.now(CHILE)
    GlassCard(modifier.fillMaxWidth(), radius = 24.dp, onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ultimos.forEach { n ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RemoteCover(n.imagen, null, n.titulo, Modifier.width(88.dp).height(50.dp).clip(Forma.Chica))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(n.titulo, fontWeight = FontWeight.SemiBold, fontSize = Letra.Detalle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull("Ep. ${n.numero}", n.salio.takeIf { it > 0 }?.let { "${diaRelativo(diaDe(it), hoy)}, ${timeLabel(it)}" }).joinToString(" · "),
                            color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
