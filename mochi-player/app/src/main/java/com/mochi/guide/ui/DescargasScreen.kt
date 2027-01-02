package com.mochi.guide.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochi.guide.domain.Visto
import com.mochi.player.Descargas
import com.mochi.player.Descargas.Estado
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Las descargas a la vista: se leen de nuevo cuando [Descargas] avisa. Nada se guarda aquí. */
private object Vigia {
    var vuelta by mutableIntStateOf(0)
    private val pantalla = android.os.Handler(android.os.Looper.getMainLooper())
    private val sumar = Runnable { vuelta++ }
    init { Descargas.alCambiar { pantalla.removeCallbacks(sumar); pantalla.postDelayed(sumar, 120) } }
}

@Composable
fun rememberDescargas(): List<Descargas.Item> {
    val c = LocalContext.current
    var l by remember { mutableStateOf<List<Descargas.Item>>(emptyList()) }
    LaunchedEffect(Vigia.vuelta) { l = withContext(Dispatchers.IO) { Descargas.lista(c) } }
    return l
}

internal fun tamano(c: android.content.Context, b: Long): String = Formatter.formatShortFileSize(c, b)

/** Lo que se ve de una descarga, en pocas palabras. */
internal fun comoVa(i: Descargas.Item, conectada: Boolean, peso: String): String = when {
    !conectada -> "SD no conectada"
    i.estado == Estado.LISTA -> listOf(i.calidad, peso).filter { it.isNotEmpty() }.joinToString(" · ")
    i.estado == Estado.BAJANDO -> "Descargando · ${i.porciento()} %"
    i.estado == Estado.COLA -> if (i.hechos > 0) "En la cola · ${i.porciento()} %" else "En la cola"
    i.motivo.isNotEmpty() -> i.motivo
    else -> "En pausa · ${i.porciento()} %"
}

/** En el menú de un capítulo: la acción de descarga que corresponde ahora. */
fun accionDescarga(c: android.content.Context, i: Descargas.Item?, pedir: () -> Unit, borrar: () -> Unit): Accion = when {
    i == null -> Accion("Descargar", AppIcons.Bajar, hacer = pedir)
    i.estado == Estado.LISTA -> Accion("Borrar la descarga", AppIcons.Borrar, peligro = true, hacer = borrar)
    i.estado == Estado.PAUSADA || i.estado == Estado.FALLO -> Accion("Seguir descargando", AppIcons.Bajar, detalle = "${i.porciento()} %") { Descargas.seguir(c, i.mal, i.numero) }
    else -> Accion("Pausar la descarga", AppIcons.Bajar, detalle = "${i.porciento()} %") { Descargas.pausar(c, i.mal, i.numero) }
}

/** «Descargar temporada»: dice cuántos y cuánto pesan antes de empezar. Solo los que se pueden ver y todavía no están. */
@Composable
fun DescargarTemporada(serie: String, imagen: String?, capitulos: List<Visto.EnSitio>) {
    val c = LocalContext.current
    val tengo = rememberDescargas()
    val faltan = capitulos.filter { k -> tengo.none { it.mal == k.mal.toLong() && it.numero == k.numero } }
    var pregunta by remember { mutableStateOf(false) }
    if (faltan.isEmpty()) return
    GhostButton(if (faltan.size == capitulos.size) "Descargar temporada" else "Descargar los que faltan (${faltan.size})", AppIcons.Bajar, onClick = { pregunta = true })
    if (pregunta) {
        val peso = remember(faltan.size) { Descargas.estimado(c, faltan.size) }
        val lugar = if (Descargas.enSd(c)) "en tu SD" else "en este celular"
        val cabe = Descargas.usados(c) + peso <= Descargas.topeGb(c) * 1024L * 1024 * 1024
        Hoja(
            onDismissRequest = { pregunta = false }, title = { Text("¿Descargar ${faltan.size} ${if (faltan.size == 1) "capítulo" else "capítulos"}?") },
            text = {
                Text("Pesan cerca de ${tamano(c, peso)} y quedan $lugar" + (if (Descargas.conDatos(c)) "." else ". Bajan solo con Wi-Fi.") +
                    (if (cabe) "" else " Tu tope es de ${Descargas.topeGb(c)} GB: al llegar, se pausa y te lo digo."), color = Pal.Muted)
            },
            confirmButton = { BotonTexto(onClick = { pregunta = false; Descargas.pedir(c, serie, imagen, faltan.map { longArrayOf(it.mal.toLong(), it.numero.toLong()) }); toast(c, "A la cola. Míralas en Biblioteca › Descargas") }) { Text("Descargar") } },
            dismissButton = { BotonTexto(onClick = { pregunta = false }) { Text("Cancelar") } },
        )
    }
}

/** Biblioteca › Descargas: lo que se ve sin internet, lo que está bajando y dónde queda. */
@Composable
fun DescargasScreen(onBack: () -> Unit) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val abrir = rememberAbrirCapitulo()
    val l = rememberDescargas()
    var menu by remember { mutableStateOf<Descargas.Item?>(null) }
    var borrar by remember { mutableStateOf<List<Descargas.Item>?>(null) }
    var ajustes by remember { mutableStateOf(false) }
    val g = LocalGraph.current
    val vuelta = vueltas()
    var vistos by remember { mutableStateOf<Set<Visto.EnSitio>>(emptySet()) }
    LaunchedEffect(l.map { it.mal to it.numero }, vuelta, g.store.productions) { vistos = com.mochi.guide.domain.intentar { g.capitulos.vistos(l.map { Visto.EnSitio(it.mal.toInt(), it.numero) }) }.getOrDefault(emptySet()) }
    fun visto(i: Descargas.Item) = Visto.EnSitio(i.mal.toInt(), i.numero) in vistos
    val yaVistos = l.filter { it.estado == Estado.LISTA && visto(it) && Descargas.conectada(c, it) }
    val solas = Descargas.borraSolas(c)
    val trabajando = l.any { it.estado == Estado.COLA || it.estado == Estado.BAJANDO }
    val quietas = l.any { it.estado == Estado.PAUSADA || it.estado == Estado.FALLO }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 130.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoundIconButton(AppIcons.Back, "Volver", onBack)
                Text("Descargas", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                RoundIconButton(AppIcons.Settings, "Opciones de descarga", { ajustes = true })
            }
        }
        item {
            SettingBlock {
                val usado = l.sumOf { it.bytes }; val tope = Descargas.topeGb(c)
                Text("${tamano(c, usado)} de $tope GB", fontWeight = FontWeight.Bold, fontSize = Letra.Seccion)
                ProgressLine(usado / (tope * 1024f * 1024f * 1024f))
                Text((if (Descargas.enSd(c)) "Lo nuevo va a tu SD" else "Lo nuevo va a la memoria del celular") + (if (Descargas.conDatos(c)) ", con Wi-Fi o datos." else ", solo con Wi-Fi."), color = Pal.Muted, fontSize = Letra.Detalle)
                if (trabajando || quietas) GhostButton(if (trabajando) "Pausar todo" else "Seguir con todo", if (trabajando) null else AppIcons.Play, onClick = { Descargas.pausarTodo(c, trabajando) })
            }
        }
        if (yaVistos.isNotEmpty()) item(key = "vistos") {
            GhostButton("Borrar ${if (yaVistos.size == 1) "1 visto" else "${yaVistos.size} vistos"} · ${tamano(c, yaVistos.sumOf { it.bytes })}", AppIcons.Limpiar, onClick = { borrar = yaVistos })
        }
        if (l.isEmpty()) item { EmptyNote("Nada descargado todavía", "En la ficha de una serie, mantén apretado un capítulo y elige «Descargar», o toca «Descargar temporada».") }
        l.groupBy { it.serie }.toSortedMap(String.CASE_INSENSITIVE_ORDER).forEach { (serie, suyos) ->
            item(key = "s-$serie") {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(serie, fontWeight = FontWeight.Bold, fontSize = Letra.Seccion, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    BotonTexto(onClick = { borrar = suyos }, peligro = true) { Text("Borrar") }
                }
            }
            items(suyos.sortedBy { it.numero }, key = { "${it.mal}_${it.numero}" }) { i ->
                val puesta = Descargas.conectada(c, i)
                FocoSurface(onClick = {
                    when {
                        !puesta -> toast(c, "Pon la SD para ver este capítulo")
                        i.estado == Estado.LISTA -> abrir.ver(Visto.EnSitio(i.mal.toInt(), i.numero))
                        i.estado == Estado.PAUSADA || i.estado == Estado.FALLO -> Descargas.seguir(c, i.mal, i.numero)
                        else -> menu = i
                    }
                }, shape = Forma.Portada, color = Pal.Card, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.heightIn(min = 64.dp).padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Episodio ${i.numero}", fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto)
                            Text(comoVa(i, puesta, tamano(c, i.bytes)) + (if (visto(i)) " · visto" else "") + if (solas && i.vistoEn > 0 && visto(i)) (if (i.conservar) ", se queda" else ", se borra sola") else "", color = if (i.estado == Estado.LISTA && puesta) Pal.Ok else Pal.Muted, fontSize = Letra.Detalle)
                            if (i.estado != Estado.LISTA && i.hechos > 0) ProgressLine(i.porciento() / 100f, height = 4.dp)
                        }
                        RoundIconButton(AppIcons.More, "Opciones del episodio ${i.numero}", { menu = i })
                    }
                }
            }
        }
    }

    menu?.let { m ->
        val i = l.firstOrNull { it.mal == m.mal && it.numero == m.numero }
        if (i == null) menu = null
        else HojaMenu(i.titulo(), buildList {
            if (i.estado == Estado.LISTA) add(Accion("Reproducir", AppIcons.Play) { menu = null; abrir.ver(Visto.EnSitio(i.mal.toInt(), i.numero)) })
            else { val a = accionDescarga(c, i, {}, {}); add(Accion(a.texto, a.icono, detalle = a.detalle) { menu = null; a.hacer() }) }
            if (i.estado == Estado.LISTA && (solas || i.conservar)) add(Accion(if (i.conservar) "Dejar que se borre sola" else "Conservar", if (i.conservar) AppIcons.Limpiar else AppIcons.Check) { menu = null; Descargas.conservar(c, i.mal, i.numero, !i.conservar) })
            add(Accion("Borrar la descarga", AppIcons.Borrar, peligro = true) { menu = null; borrar = listOf(i) })
        }) { menu = null }
    }
    borrar?.let { b ->
        val series = b.groupBy { it.serie }
        // Todos con nombre y número: «visto» es hasta el capítulo que llevas, y alguno pudo marcarse sin verlo aquí.
        Hoja(onDismissRequest = { borrar = null }, title = { Text(if (b.size == 1) "¿Borrar ${b[0].titulo()}?" else if (series.size == 1) "¿Borrar los ${b.size} de ${b[0].serie}?" else "¿Borrar ${b.size} capítulos?") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (b.size > 1) Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    series.forEach { (s, x) -> Text("$s: ${x.map { it.numero }.sorted().joinToString(", ")}", fontSize = Letra.Detalle) }
                }
                Text("Son ${tamano(c, b.sumOf { it.bytes })}. Tu avance y tu biblioteca quedan igual.", color = Pal.Muted)
            }
        }, dismissButton = { BotonTexto(onClick = { borrar = null }) { Text("No, dejarlo") } }, confirmButton = { BotonTexto(onClick = {
            borrar = null
            alcance.launch { withContext(Dispatchers.IO) { b.mapNotNull { Descargas.borrar(c, it.mal, it.numero) } }.firstOrNull()?.let { toast(c, it) } }
        }, peligro = true) { Text("Borrar") } })
    }
    if (ajustes) HojaAjustes { ajustes = false }
}

@Composable
private fun HojaAjustes(onCerrar: () -> Unit) {
    val c = LocalContext.current
    var calidad by remember { mutableIntStateOf(Descargas.calidad(c)) }
    var tope by remember { mutableIntStateOf(Descargas.topeGb(c)) }
    var datos by remember { mutableStateOf(Descargas.conDatos(c)) }
    var sd by remember { mutableStateOf(Descargas.enSd(c)) }
    val hay = remember { Descargas.sd(c) != null }
    var solas by remember { mutableStateOf(Descargas.borraSolas(c)) }
    fun guardar() = Descargas.ajustar(c, calidad, tope, datos, sd)
    Hoja(onDismissRequest = onCerrar, title = { Text("Opciones de descarga") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Opcion("Guardar en")
            if (hay) PillChoice(listOf("El celular", "La SD"), if (sd) 1 else 0) { sd = it == 1; guardar() } else Text("En el celular. Si pones una tarjeta SD, aquí podrás elegirla.", color = Pal.Muted, fontSize = Letra.Detalle)
            Opcion("Calidad máxima")
            PillChoice(Descargas.CALIDADES.map { "${it}p" }, Descargas.CALIDADES.indexOf(calidad).coerceAtLeast(0)) { calidad = Descargas.CALIDADES[it]; guardar() }
            Opcion("Espacio máximo, en GB")
            PillChoice(Descargas.TOPES_GB.map { "$it" }, Descargas.TOPES_GB.indexOf(tope).coerceAtLeast(0)) { tope = Descargas.TOPES_GB[it]; guardar() }
            ToggleRow("También con datos móviles", "Apagado, espera al Wi-Fi", datos) { datos = it; guardar() }
            ToggleRow("Borrar solas las ya vistas", "Un día después de terminarlas aquí. En su menú puedes elegir «Conservar»", solas) { solas = it; Descargas.ponerBorraSolas(c, it) }
            Text("Vale para lo nuevo; lo ya descargado no se mueve. No aparecen en la galería. Si desinstalas Mochi Play, Android las borra.", color = Pal.Muted, fontSize = Letra.Detalle)
        }
    }, confirmButton = { BotonTexto(onClick = onCerrar) { Text("Listo") } })
}
