@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mochi.guide.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.player.Canales
import com.mochi.player.Historial
import com.mochi.player.Motor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** El nombre de la sección, en un solo lugar. */
const val EN_VIVO_Y_VIDEOS = "En vivo y videos"

/** Los logos se bajan de a pocos: una lista puede traer miles. */
private val bajando = Dispatchers.IO.limitedParallelism(6)

/** Lo último que se leyó: al volver de otra pantalla aparece al tiro y en la misma posición. */
private object Leido {
    var resumen: Canales.Resumen? = null
    var videos: Pair<List<Historial.Video>, List<Historial.Video>>? = null
    var pagina: Canales.Pagina? = null
}

// ───────────────────────────── En vivo y videos ─────────────────────────────

/**
 * Un solo lugar para lo tuyo que no es anime: tus canales (listas IPTV, favoritos y grupos) y los videos que has visto.
 * Los datos y las acciones son de [Canales] e [Historial] (motor); aquí solo se muestran.
 */
@Composable
fun EnVivoScreen(onBack: () -> Unit, onPagina: (String) -> Unit) {
    val context = LocalContext.current
    val tele = anchoTele()
    var pestana by rememberSaveable { mutableIntStateOf(0) }   // 0 Canales · 1 Videos
    var cambio by remember { mutableIntStateOf(0) }
    val vuelta = vueltas()
    var resumen by remember { mutableStateOf(Leido.resumen) }
    var videos by remember { mutableStateOf(Leido.videos) }
    val revision = rememberRevision { cambio++ }
    LaunchedEffect(pestana, vuelta, cambio) {
        if (pestana == 0) resumen = withContext(Dispatchers.IO) { Canales.resumen(context) }.also { Leido.resumen = it }
        else videos = withContext(Dispatchers.IO) { Historial.videos(context) to Historial.cola(context) }.also { Leido.videos = it }
    }
    // La señal se revisa sola, una vez al día y de a una lista.
    LaunchedEffect(resumen, revision == null) {
        val r = resumen
        if (r != null && revision == null) withContext(Dispatchers.IO) { r.listas.firstOrNull { Canales.revisar(context, it.id, false) } }
    }
    val focos = remember { List(2) { FocusRequester() } }
    val alVolver = LocalFocos.current
    LaunchedEffect(Unit) { if (tele && alVolver.alVolver == null) { delay(300); runCatching { focos[pestana].requestFocus() } } }
    val posiciones = listOf(rememberLazyListState(), rememberLazyListState())
    var menu by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(start = margenFicha(), end = margenFicha(), top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundIconButton(AppIcons.Back, "Volver", onBack)
            Text(EN_VIVO_Y_VIDEOS, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PillRow(Modifier.padding(vertical = 12.dp).volverAlElegido(focos[pestana]), padding = PaddingValues(horizontal = margenFicha())) {
            listOf("📺 Canales", "🎞 Videos").forEachIndexed { i, t ->
                Pill(t, pestana == i, onClick = { pestana = i }, alEnfocar = true, modifier = Modifier.focusRequester(focos[i]))
            }
        }
        // Copias fijas: la lista se arma aparte de la pantalla y, al cambiar de pestaña, alcanzaba a leer los videos todavía
        // sin cargar (se cerraba la app). Y solo aparece con datos: si se dibujara vacía, al volver perdería la posición.
        val r = resumen
        val v = videos
        when {
            pestana == 0 && r != null -> Lista(posiciones[0]) { canales(r, revision, context, onPagina, onMenu = { menu = it }, cerrar = { menu = null }, alCambiar = { cambio++ }) }
            pestana == 1 && v != null -> Lista(posiciones[1]) { videos(v.first, v.second, context, onMenu = { menu = it }, cerrar = { menu = null }, alCambiar = { cambio++ }) }
            else -> Cargando(if (pestana == 0) "Leyendo tus canales…" else "Leyendo tu historial…")
        }
    }
    menu?.invoke()
}

@Composable
private fun Lista(estado: LazyListState, contenido: LazyListScope.() -> Unit) =
    LazyColumn(state = estado, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = contenido)

private fun LazyListScope.canales(
    r: Canales.Resumen, revision: Canales.Revision?, context: Context, onPagina: (String) -> Unit,
    onMenu: (@Composable () -> Unit) -> Unit, cerrar: () -> Unit, alCambiar: () -> Unit,
) {
    val agregar = { onMenu { AgregarLista(cerrar) { id -> cerrar(); alCambiar(); onPagina(id) } } }
    if (r.listas.isEmpty()) item(key = "vacio") {
        EmptyNote(
            "Todavía no tienes listas de canales 📺", "Pega el enlace de una lista IPTV (.m3u) y aquí aparecen sus canales, por grupos y con su logo.",
            modifier = Modifier.padding(horizontal = margenFicha()), action = { PrimaryButton("Añadir lista", AppIcons.Plus, onClick = agregar) },
        )
    }
    fun fila(clave: String, l: List<Canales.Canal>, detalle: (Canales.Canal) -> String) = item(key = clave) {
        LazyRow(contentPadding = PaddingValues(horizontal = margenFicha()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(l.take(20), key = { it.clave }) { k ->
                CanalTarjeta(k, detalle(k), Modifier.width(if (anchoTele()) 150.dp else 112.dp), onLargo = { onMenu { MenuCanal(k, null, cerrar, alCambiar) } }) { Canales.ver(context, k, l) }
            }
        }
    }
    if (r.favoritos.isNotEmpty()) {
        item(key = "t-fav") { SectionTitle("★ Favoritos", Modifier.padding(horizontal = margenFicha()), action = "Ver los ${r.favoritos.size}", onAction = { onPagina(Canales.FAVORITOS) }) }
        fila("fav", r.favoritos) { if (it.sinSenal) "sin señal" else it.lista }
    }
    if (r.recientes.isNotEmpty()) {
        item(key = "t-rec") { SectionTitle("Recientes", Modifier.padding(horizontal = margenFicha())) }
        fila("rec", r.recientes) { if (it.sinSenal) "sin señal" else visto(it.visto) }
    }
    if (r.listas.isNotEmpty()) {
        item(key = "t-listas") { SectionTitle("Tus listas", Modifier.padding(horizontal = margenFicha())) }
        items(r.listas, key = { it.id }) { l ->
            val rev = revision?.takeIf { it.lista == l.id }
            FilaMenu("📡", l.nombre, if (rev != null) "revisando la señal… ${rev.hechos} de ${rev.total}" else senalDe(l.canales, l.conSenal, l.revisada, System.currentTimeMillis()), "Opciones de ${l.nombre}",
                Modifier.recordarFoco(l.id), onMenu = { onMenu { MenuLista(l.id, l.nombre, cerrar, alCambiar, alBorrar = alCambiar) } }) { onPagina(l.id) }
        }
        item(key = "agregar") { GhostButton("Añadir lista", AppIcons.Plus, onClick = agregar, modifier = Modifier.padding(horizontal = margenFicha())) }
        item(key = "t-grupos") { SectionTitle("Mis grupos", Modifier.padding(horizontal = margenFicha())) }
        items(r.grupos, key = { it.id }) { g ->
            FilaMenu(g.icono, g.nombre, if (g.canales == 1) "1 canal" else "${g.canales} canales", "Opciones de ${g.nombre}",
                Modifier.recordarFoco(g.id), onMenu = { onMenu { MenuGrupo(g.id, g.nombre, cerrar, alCambiar = { alCambiar() }, alBorrar = alCambiar) } }) { onPagina(g.id) }
        }
        item(key = "grupo") {
            Column(Modifier.padding(horizontal = margenFicha()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Nuevo grupo", AppIcons.Plus, onClick = { onMenu { NuevoGrupo(null, cerrar, alCambiar) } })
                Text(
                    if (anchoTele()) "Mantén OK sobre un canal para hacerlo favorito o ponerlo en un grupo." else "Mantén apretado un canal para hacerlo favorito o ponerlo en un grupo.",
                    color = Pal.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                )
            }
        }
    }
}

private fun LazyListScope.videos(
    vistos: List<Historial.Video>, cola: List<Historial.Video>, context: Context,
    onMenu: (@Composable () -> Unit) -> Unit, cerrar: () -> Unit, alCambiar: () -> Unit,
) {
    if (vistos.isEmpty() && cola.isEmpty()) item(key = "vacio") {
        EmptyNote("Todavía no has visto videos 🎞", "Pega un enlace en Explorar o compártelo desde otra app, y aquí queda dónde vas.", Modifier.padding(horizontal = margenFicha()))
    }
    fun grupo(titulo: String, l: List<Historial.Video>) {
        if (l.isEmpty()) return
        item(key = "t-$titulo") { SectionTitle(titulo, Modifier.padding(horizontal = margenFicha())) }
        items(l, key = { it.id }) { v -> VideoFila(v, detalleDe(v.posMs, v.durMs, v.terminado, v.siguiente), onMenu = { onMenu { MenuVideo(v, cerrar, alCambiar) } }) { Motor.abrirReciente(context, v.id) } }
    }
    grupo("Seguir viendo", vistos.filter { it.aMedias })
    grupo("Historial", vistos.filter { !it.aMedias })
    if (cola.isNotEmpty()) {
        item(key = "t-cola") { SectionTitle("Tu lista de capítulos", Modifier.padding(horizontal = margenFicha())) }
        items(cola.size, key = { "q" + cola[it].id }) { i -> VideoFila(cola[i], "Capítulo ${i + 1} de ${cola.size}", onMenu = null) { Historial.verDeLaCola(context, cola[i]) } }
    }
}

// ───────────────────────────── Una lista, tus favoritos o un grupo ─────────────────────────────

/** Los canales de una lista (o de tus favoritos, o de un grupo), con su logo, por grupos y con buscador. */
@Composable
fun CanalesScreen(id: String, onBack: () -> Unit, onOtroId: (String) -> Unit) {
    val context = LocalContext.current
    val tele = anchoTele()
    var pagina by remember(id) { mutableStateOf(Leido.pagina?.takeIf { it.id == id }) }
    var noEsta by remember(id) { mutableStateOf(false) }
    var cambio by remember { mutableIntStateOf(0) }
    val vuelta = vueltas()
    val revision = rememberRevision { cambio++ }
    LaunchedEffect(id, vuelta, cambio) {
        val p = withContext(Dispatchers.IO) { Canales.pagina(context, id) }
        noEsta = p == null
        if (p != null) { pagina = p; Leido.pagina = p }
    }
    LaunchedEffect(pagina, revision == null) { if (pagina?.lista != null && revision == null) withContext(Dispatchers.IO) { Canales.revisar(context, id, false) } }

    var texto by rememberSaveable(id) { mutableStateOf("") }
    var grupo by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var soloFavoritos by rememberSaveable(id) { mutableStateOf(false) }
    var sinSenal by rememberSaveable(id) { mutableStateOf(false) }
    var aLaVista by remember(id) { mutableStateOf<Filtrado?>(null) }
    // Al cambiar el filtro se parte arriba; al volver de un canal o de otra pantalla, donde estabas.
    val filtro = listOf(texto, grupo, soloFavoritos, sinSenal).toString()
    var aplicado by rememberSaveable(id) { mutableStateOf(filtro) }
    val posicion = rememberLazyGridState()
    LaunchedEffect(pagina, filtro) {
        val p = pagina ?: return@LaunchedEffect
        if (aLaVista != null && filtro != aplicado && texto.isNotEmpty()) delay(120)
        aLaVista = withContext(Dispatchers.Default) { filtrar(p.canales, texto, grupo, soloFavoritos, sinSenal) }
        if (filtro != aplicado) { aplicado = filtro; posicion.scrollToItem(0) }
    }
    var menu by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val cerrar = { menu = null }
    val margen = Modifier.padding(horizontal = margenFicha())
    val p = pagina
    val primero = remember { FocusRequester() }
    val volver = LocalFocos.current
    LaunchedEffect(aLaVista != null) { if (tele && aLaVista != null && volver.alVolver == null) { delay(250); runCatching { primero.requestFocus() } } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(margen.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundIconButton(AppIcons.Back, "Volver", onBack)
            Column(Modifier.weight(1f)) {
                Text(p?.titulo ?: EN_VIVO_Y_VIDEOS, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 27.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val rev = revision?.takeIf { it.lista == id }
                val l = p?.lista
                val linea = when {
                    rev != null -> "revisando la señal… ${rev.hechos} de ${rev.total}"
                    l != null -> senalDe(l.canales, l.conSenal, l.revisada, System.currentTimeMillis())
                    p != null -> if (p.canales.size == 1) "1 canal" else "${p.canales.size} canales"
                    else -> ""
                }
                if (linea.isNotEmpty()) Text(linea, color = Pal.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (p != null && id != Canales.FAVORITOS) RoundIconButton(AppIcons.More, "Opciones", {
                menu = {
                    if (p.lista != null) MenuLista(id, p.titulo, cerrar, alCambiar = { cambio++ }, alBorrar = onBack)
                    else MenuGrupo(id, p.titulo, cerrar, alCambiar = onOtroId, alBorrar = onBack)
                }
            })
        }
        val v = aLaVista
        when {
            noEsta -> EmptyNote("Ya no está", "Esa lista o ese grupo se borró.", margen.padding(top = 16.dp))
            p == null || v == null -> Cargando("Leyendo los canales…")
            p.canales.isEmpty() -> EmptyNote(
                "Todavía no hay canales aquí",
                if (p.lista != null) "Esta lista no trae canales." else "Mantén ${if (tele) "OK sobre" else "apretado"} un canal de cualquiera de tus listas para agregarlo.", margen.padding(top = 16.dp),
            )
            else -> {
                if (p.canales.size > 12) BuscarCanal(texto, margen.padding(top = 12.dp)) { texto = it }
                PillRow(Modifier.padding(vertical = 10.dp), padding = PaddingValues(horizontal = margenFicha())) {
                    if (p.lista != null) {
                        if (p.grupos.size > 1) Pill(
                            (p.grupos.firstOrNull { it.id == grupo }?.let { "${it.icono} ${it.nombre}" } ?: "Todos los grupos") + " ▾", grupo != null,
                            onClick = { menu = { MenuDeGrupos(p, grupo, cerrar) { grupo = it } } },
                        )
                        val favoritos = p.canales.count { it.favorito }
                        if (favoritos > 0 || soloFavoritos) Pill("★ Favoritos", soloFavoritos, onClick = { soloFavoritos = !soloFavoritos }, count = favoritos)
                    }
                    if (v.escondidos > 0 || sinSenal) Pill(if (sinSenal) "Esconder sin señal" else "Ver sin señal", sinSenal, onClick = { sinSenal = !sinSenal }, count = v.escondidos)
                }
                if (v.canales.isEmpty()) EmptyNote(
                    if (texto.isNotBlank()) "No encontré «${texto.trim()}»" else "Nada por aquí", if (v.escondidos > 0) "Hay ${v.escondidos} sin señal: toca «Ver sin señal»." else "Prueba con otro grupo u otro nombre.", margen,
                ) else LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (tele) 150.dp else 104.dp), state = posicion, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = margenFicha(), end = margenFicha(), top = 4.dp, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(v.canales, key = { it.clave }) { k ->
                        CanalTarjeta(
                            k, if (k.sinSenal) "sin señal" else visto(k.visto).ifEmpty { if (p.lista != null) k.grupo else k.lista },
                            if (k === v.canales[0]) Modifier.focusRequester(primero) else Modifier,
                            onLargo = { menu = { MenuCanal(k, id, cerrar) { cambio++ } } },
                        ) { Canales.ver(context, k, v.canales) }
                    }
                }
            }
        }
    }
    menu?.invoke()
}

/** Lo que pasa el filtro y cuántos quedan escondidos por no tener señal. */
internal class Filtrado(val canales: List<Canales.Canal>, val escondidos: Int)

internal fun filtrar(todos: List<Canales.Canal>, texto: String, grupo: String?, soloFavoritos: Boolean, sinSenal: Boolean): Filtrado {
    val pasan = todos.filter { (grupo == null || it.grupo == grupo) && (!soloFavoritos || it.favorito) && Canales.coincide(it, texto) }
    return Filtrado(if (sinSenal) pasan else pasan.filter { !it.sinSenal }, pasan.count { it.sinSenal })
}

@Composable
private fun BuscarCanal(texto: String, modifier: Modifier, onTexto: (String) -> Unit) {
    val teclado = LocalSoftwareKeyboardController.current
    val focos = LocalFocusManager.current
    Box(modifier) {
        CampoTele(RoundedCornerShape(26.dp)) { m ->
            OutlinedTextField(
                value = texto, onValueChange = onTexto, singleLine = true, shape = RoundedCornerShape(26.dp),
                placeholder = { Text("Buscar en estos canales", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = Pal.Muted) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { teclado?.hide(); focos.moveFocus(FocusDirection.Down) }),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color(0x14FFFFFF), unfocusedContainerColor = Color(0x14FFFFFF), unfocusedBorderColor = Color(0x1AFFFFFF), focusedBorderColor = Color(0xB3FFFFFF)),
                modifier = Modifier.fillMaxWidth().then(m),
            )
        }
    }
}

// ───────────────────────────── Piezas ─────────────────────────────

@Composable
private fun Cargando(texto: String) = Row(Modifier.padding(horizontal = margenFicha(), vertical = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
    Text(texto, color = Pal.Muted, fontSize = 13.sp)
}

/** «412 de 500 con señal · revisada hace 3 h». */
internal fun senalDe(canales: Int, conSenal: Int, revisada: Long, ahora: Long): String = when {
    canales == 0 -> "sin canales"
    revisada == 0L -> "$canales canales · señal sin revisar"
    else -> "$conSenal de $canales con señal · revisada ${Canales.hace(revisada, ahora)}"
}

private fun visto(t: Long): String = Canales.hace(t, System.currentTimeMillis()).let { if (it.isEmpty()) "" else "visto $it" }

/** Dónde quedó un video, en una línea. */
internal fun detalleDe(posMs: Long, durMs: Long, terminado: Boolean, siguiente: Boolean): String = when {
    terminado -> "Visto ✓"
    posMs > 0 && durMs > 0 -> "Vas en ${minutos(posMs)} de ${minutos(durMs)}"
    posMs > 0 -> "Vas en ${minutos(posMs)}"
    siguiente -> "Siguiente capítulo"
    durMs > 0 -> "Desde el comienzo · dura ${minutos(durMs)}"
    else -> "Ver otra vez"
}

/** Avisa cuando termina una revisión de señal. Se queda quieto mientras hay un video encima. */
@Composable
private fun rememberRevision(alTerminar: () -> Unit): Canales.Revision? {
    var r by remember { mutableStateOf(Canales.revision()) }
    val listo by rememberUpdatedState(alTerminar)
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            val n = Canales.revision()
            if (r != null && (n == null || n.lista != r?.lista)) listo()
            r = n
            delay(700)
        }
    }
    return r
}

/** Un canal: su logo sobre vidrio, el nombre y un detalle. Mantener apretado (u OK en la tele) abre sus opciones. */
@Composable
private fun CanalTarjeta(k: Canales.Canal, detalle: String, modifier: Modifier = Modifier, onLargo: () -> Unit, onClick: () -> Unit) {
    val context = LocalContext.current
    val forma = RoundedCornerShape(16.dp)
    val source = remember { MutableInteractionSource() }
    var logo by remember(k) { mutableStateOf(Canales.logoListo(k)?.asImageBitmap()) }
    LaunchedEffect(k) { if (logo == null) logo = withContext(bajando) { Canales.logo(context, k) }?.asImageBitmap() }
    Column(
        modifier.focusRing(source, forma).clip(forma)
            .combinedClickable(interactionSource = source, indication = LocalIndication.current, onLongClickLabel = "Opciones", onLongClick = onLargo, onClick = onClick)
            .alpha(if (k.sinSenal) 0.45f else 1f).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(13.dp)).background(Pal.CardStrong).border(1.dp, Pal.Border, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            val b = logo
            if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(10.dp))
            else Text(initials(k.nombre), color = Pal.Muted, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        }
        Text((if (k.favorito) "★ " else "") + k.nombre, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
        Text(detalle, color = Pal.Muted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** Una lista o un grupo: tocar abre; ⋮ (o mantener apretado) muestra sus opciones. */
@Composable
private fun FilaMenu(icono: String, titulo: String, detalle: String, etiquetaMenu: String, modifier: Modifier, onMenu: () -> Unit, onClick: () -> Unit) {
    val forma = RoundedCornerShape(20.dp)
    val source = remember { MutableInteractionSource() }
    Row(Modifier.padding(horizontal = margenFicha()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier.weight(1f).focusRing(source, forma).glass(forma)
                .combinedClickable(interactionSource = source, indication = LocalIndication.current, onLongClickLabel = "Opciones", onLongClick = onMenu, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(icono, fontSize = 20.sp)
            Column(Modifier.weight(1f)) {
                Text(titulo, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detalle, color = Pal.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        RoundIconButton(AppIcons.More, etiquetaMenu, onMenu, background = Color.Transparent)
    }
}

/** Un video: su foto con el avance, el nombre y dónde quedó. */
@Composable
private fun VideoFila(v: Historial.Video, detalle: String, onMenu: (() -> Unit)?, onClick: () -> Unit) {
    val context = LocalContext.current
    val covers = LocalGraph.current.covers
    val forma = RoundedCornerShape(16.dp)
    val source = remember { MutableInteractionSource() }
    var img by remember(v.id) { mutableStateOf(v.imagen?.let { covers.cached(it) }) }
    LaunchedEffect(v.id) {
        val foto = withContext(Dispatchers.IO) { Historial.foto(context, v) }?.asImageBitmap()
        if (foto != null) img = foto else if (img == null) v.imagen?.let { img = covers.loadRemote(it) }
    }
    Row(Modifier.padding(horizontal = margenFicha()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.weight(1f).focusRing(source, forma).clip(forma)
                .combinedClickable(interactionSource = source, indication = LocalIndication.current, onLongClickLabel = "Opciones", onLongClick = onMenu, onClick = onClick).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.width(128.dp).height(72.dp).clip(RoundedCornerShape(12.dp)).background(Pal.CardStrong), contentAlignment = Alignment.Center) {
                val b = img
                if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(AppIcons.Play, contentDescription = null, tint = Pal.Muted, modifier = Modifier.size(20.dp))
                if (v.posMs > 0 && v.durMs > 0 && !v.terminado) ProgressLine(v.posMs / v.durMs.toFloat(), Modifier.align(Alignment.BottomCenter).padding(horizontal = 6.dp, vertical = 5.dp), height = 4.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(v.titulo, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detalle, color = if (v.aMedias) acento() else Pal.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onMenu != null) RoundIconButton(AppIcons.More, "Opciones de ${v.titulo}", onMenu, background = Color.Transparent)
    }
}

// ───────────────────────────── Menús ─────────────────────────────

private class Accion(val texto: String, val hacer: () -> Unit)

/** Un menú con sus opciones. Cada una decide si cierra o abre lo que sigue. */
@Composable
private fun Menu(titulo: String, acciones: List<Accion>, onCerrar: () -> Unit) = AlertDialog(
    onDismissRequest = onCerrar,
    title = { Text(titulo, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    text = {
        LazyColumn(Modifier.heightIn(max = 460.dp)) {
            items(acciones) { a ->
                FocoSurface(onClick = a.hacer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(a.texto, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp))
                }
            }
        }
    },
    confirmButton = { BotonTexto(onClick = onCerrar) { Text("Cerrar") } },
)

@Composable
private fun Confirmar(titulo: String, texto: String, boton: String, onCerrar: () -> Unit, onSi: () -> Unit) = AlertDialog(
    onDismissRequest = onCerrar,
    title = { Text(titulo, fontWeight = FontWeight.Bold) },
    text = { Text(texto, color = Pal.Muted, fontSize = 14.sp, lineHeight = 20.sp) },
    confirmButton = { BotonTexto(onClick = onSi) { Text(boton, color = Color(0xFFFFB4B4)) } },
    dismissButton = { BotonTexto(onClick = onCerrar) { Text("No, dejarlo") } },
)

/** Pide un nombre. [onListo] devuelve null si quedó guardado, o el motivo para corregirlo. */
@Composable
private fun PedirNombre(titulo: String, inicial: String, ejemplo: String, onCerrar: () -> Unit, onListo: (String) -> String?) {
    var texto by remember { mutableStateOf(inicial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(titulo, fontWeight = FontWeight.Bold) },
        text = { Campo(texto, ejemplo, error) { texto = it.take(60); error = null } },
        confirmButton = { BotonTexto(onClick = { val e = if (texto.isBlank()) "Escribe un nombre" else onListo(texto.trim()); if (e == null) onCerrar() else error = e }) { Text("Guardar") } },
        dismissButton = { BotonTexto(onClick = onCerrar) { Text("Cancelar") } },
    )
}

@Composable
private fun Campo(texto: String, ejemplo: String, error: String?, onTexto: (String) -> Unit) = OutlinedTextField(
    value = texto, onValueChange = onTexto, singleLine = true, isError = error != null,
    placeholder = { Text(ejemplo, maxLines = 1, overflow = TextOverflow.Ellipsis) }, supportingText = error?.let { { Text(it) } },
    keyboardOptions = tecladoOpciones(ImeAction.Done), modifier = Modifier.fillMaxWidth().tecladoConOk(),
)

@Composable
private fun AgregarLista(onCerrar: () -> Unit, onLista: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enlace by remember { mutableStateOf("") }
    var nombre by remember { mutableStateOf("") }
    var bajandoLista by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!bajandoLista) onCerrar() },
        title = { Text("Añadir lista", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pega el enlace de la lista (.m3u). Puedes tener varias.", color = Pal.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                Campo(enlace, "https://…", error) { enlace = it; error = null }
                Campo(nombre, "Nombre (si quieres): Chile, Deportes…", null) { nombre = it.take(60) }
            }
        },
        confirmButton = {
            BotonTexto(enabled = !bajandoLista, onClick = {
                bajandoLista = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { Canales.agregar(context, enlace, nombre) }
                    bajandoLista = false
                    if (r.id == null) error = r.motivo else { toast(context, "Lista guardada: ${r.canales} canales"); onLista(r.id) }
                }
            }) { Text(if (bajandoLista) "Bajando…" else "Añadir") }
        },
        dismissButton = { BotonTexto(enabled = !bajandoLista, onClick = onCerrar) { Text("Cancelar") } },
    )
}

@Composable
private fun NuevoGrupo(canal: Canales.Canal?, onCerrar: () -> Unit, alCambiar: () -> Unit) {
    val context = LocalContext.current
    PedirNombre("Nuevo grupo", "", "Deportes, Noticias, Para la noche…", onCerrar) { n -> Canales.crearGrupo(context, n, canal).also { if (it == null) alCambiar() } }
}

/** [pagina]: dónde se está mirando, para ofrecer «Poner primero» en tus favoritos o en un grupo tuyo. */
@Composable
private fun MenuCanal(k: Canales.Canal, pagina: String?, onCerrar: () -> Unit, alCambiar: () -> Unit) {
    val context = LocalContext.current
    var nuevo by remember { mutableStateOf(false) }
    if (nuevo) { NuevoGrupo(k, onCerrar, alCambiar); return }
    val grupos = remember(k) { Canales.gruposDe(context, k) }
    fun hacer(accion: () -> Unit) = { accion(); onCerrar(); alCambiar() }
    Menu(k.nombre, buildList {
        add(Accion(if (k.favorito) "★  Quitar de favoritos" else "☆  Añadir a favoritos", hacer { Canales.alternarFavorito(context, k) }))
        if (pagina != null && (pagina == Canales.FAVORITOS || grupos.any { it.id == pagina })) add(Accion("⬆  Poner primero", hacer { Canales.ponerPrimero(context, pagina, k) }))
        grupos.forEach { g -> add(Accion((if (g.canales == 1) "✓  Quitar de «" else "＋  Añadir a «") + g.nombre + "»", hacer { Canales.alternarEnGrupo(context, g.id, k) })) }
        add(Accion("📁  Nuevo grupo con este canal…") { nuevo = true })
    }, onCerrar)
}

@Composable
private fun MenuDeGrupos(p: Canales.Pagina, elegido: String?, onCerrar: () -> Unit, onElegir: (String?) -> Unit) = Menu("Grupos", buildList {
    val conSenal = p.canales.count { !it.sinSenal }
    add(Accion((if (elegido == null) "✓  " else "") + "Todos · $conSenal") { onElegir(null); onCerrar() })
    p.grupos.forEach { g -> add(Accion((if (elegido == g.id) "✓  " else "") + "${g.icono}  ${g.nombre.ifBlank { "Sin grupo" }} · ${g.canales}") { onElegir(g.id); onCerrar() }) }
}, onCerrar)

@Composable
private fun MenuLista(id: String, nombre: String, onCerrar: () -> Unit, alCambiar: () -> Unit, alBorrar: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var paso by remember { mutableIntStateOf(0) }   // 0 menú · 1 nombre · 2 borrar · 3 actualizando
    when (paso) {
        1 -> PedirNombre("Nombre de la lista", nombre, "Chile, Internacional, Deportes…", onCerrar) { Canales.renombrar(context, id, it); alCambiar(); null }
        2 -> Confirmar("¿Borrar «$nombre»?", "Se borra de este aparato. Tus favoritos de esta lista dejan de verse; si la añades de nuevo, vuelven.", "Sí, borrarla", onCerrar) {
            Canales.borrar(context, id); onCerrar(); alBorrar()
        }
        3 -> AlertDialog(onDismissRequest = {}, title = { Text(nombre, fontWeight = FontWeight.Bold) }, text = { Cargando("Bajando la lista de nuevo…") }, confirmButton = {})
        else -> Menu(nombre, listOf(
            Accion("🩺  Revisar la señal ahora") {
                scope.launch {
                    val va = withContext(Dispatchers.IO) { Canales.revisar(context, id, true) }
                    toast(context, if (va) "Revisando la señal: puedes seguir usando la app" else "Ya estoy revisando una lista")
                    onCerrar()
                }
            },
            Accion("🔄  Actualizar la lista") {
                paso = 3
                scope.launch {
                    val r = withContext(Dispatchers.IO) { Canales.actualizar(context, id) }
                    toast(context, r.motivo?.let { "$it. Queda como estaba" } ?: "Lista al día: ${r.canales} canales")
                    onCerrar(); alCambiar()
                }
            },
            Accion("✏  Cambiarle el nombre") { paso = 1 },
            Accion("🗑  Borrar la lista") { paso = 2 },
        ), onCerrar)
    }
}

/** Al cambiar el nombre cambia el id: [alCambiar] recibe el nuevo. */
@Composable
private fun MenuGrupo(id: String, nombre: String, onCerrar: () -> Unit, alCambiar: (String) -> Unit, alBorrar: () -> Unit) {
    val context = LocalContext.current
    var paso by remember { mutableIntStateOf(0) }
    when (paso) {
        1 -> PedirNombre("Nombre del grupo", nombre, "Deportes, Noticias…", onCerrar) {
            val motivo = arrayOfNulls<String>(1)
            val nuevo = Canales.renombrarGrupo(context, id, it, motivo)
            if (nuevo == null) motivo[0] ?: "No pude guardar el nombre" else { alCambiar(nuevo); null }
        }
        2 -> Confirmar("¿Borrar el grupo «$nombre»?", "Los canales no se borran: siguen en sus listas.", "Sí, borrarlo", onCerrar) { Canales.borrarGrupo(context, id); onCerrar(); alBorrar() }
        else -> Menu(nombre, listOf(Accion("✏  Cambiarle el nombre") { paso = 1 }, Accion("🗑  Borrar el grupo") { paso = 2 }), onCerrar)
    }
}

@Composable
private fun MenuVideo(v: Historial.Video, onCerrar: () -> Unit, alCambiar: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var paso by remember { mutableIntStateOf(0) }   // 0 menú · 1 nombre · 2 mirando la foto
    when (paso) {
        1 -> PedirNombre("Nombre del video", v.titulo, "Serie · capítulo", onCerrar) { Historial.ponerNombre(context, v.id, it); alCambiar(); null }
        2 -> AlertDialog(onDismissRequest = {}, title = { Text(v.titulo, fontWeight = FontWeight.Bold) }, text = { Cargando("Mirando la foto…") }, confirmButton = {})
        else -> Menu(v.titulo, buildList {
            if (v.posMs > 0) add(Accion("⏮  Ver desde el principio") { onCerrar(); Historial.verDesdeElPrincipio(context, v.id) })
            add(Accion("🔎  Averiguar qué anime es") {
                paso = 2
                scope.launch {
                    val motivo = withContext(Dispatchers.IO) { Historial.averiguar(context, v.id) }
                    toast(context, motivo ?: "¡Lo reconocí!")
                    onCerrar(); alCambiar()
                }
            })
            add(Accion("✏  Ponerle nombre") { paso = 1 })
            add(Accion("🗑  Quitar del historial") { Historial.quitar(context, v.id); onCerrar(); alCambiar() })
        }, onCerrar)
    }
}
