package com.mochi.guide.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.Episode
import com.mochi.guide.data.Production
import com.mochi.guide.domain.SePuedeVer
import com.mochi.guide.domain.Visto
import com.mochi.guide.domain.intentar
import com.mochi.player.Motor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Abre un capítulo en el reproductor. Es el mismo camino para el botón grande de la ficha y para el ▶ de cada capítulo:
 * mientras busca no se puede tocar otro, y si no se puede abrir dice por qué.
 */
class AbrirCapitulo(private val context: Context) {
    var abriendo by mutableStateOf<Visto.EnSitio?>(null)
        private set

    fun ver(sitio: Visto.EnSitio) {
        if (abriendo != null) return
        abriendo = sitio
        Motor.reproducirAnime(context, sitio.mal.toLong(), sitio.numero) { abierto, motivo ->
            abriendo = null
            if (!abierto) toast(context, motivo ?: "No pude abrirlo en AnimeAV1")
        }
    }
}

@Composable
fun rememberAbrirCapitulo(): AbrirCapitulo {
    val context = LocalContext.current
    return remember(context) { AbrirCapitulo(context) }
}

/** Sube cada vez que se vuelve a esta pantalla (por ejemplo, del reproductor): para poner al día lo que pudo cambiar. */
@Composable
fun vueltas(): Int {
    var n by remember { mutableIntStateOf(0) }
    val actividad = LocalContext.current as? androidx.activity.ComponentActivity
    DisposableEffect(actividad) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) n++ }
        actividad?.lifecycle?.addObserver(o)
        onDispose { actividad?.lifecycle?.removeObserver(o) }
    }
    return n
}

/** Lo que se sabe para reproducir los capítulos de una temporada. */
data class VerCapitulos(
    /** Dónde está cada episodio en AnimeAV1; sin entrada = no se sabe con certeza. */
    val sitios: Map<Int, Visto.EnSitio> = emptyMap(),
    /** Capítulos publicados por serie (número de MyAnimeList); sin entrada = todavía no se sabe. */
    val publicados: Map<Int, Motor.EnSitio> = emptyMap(),
    val avances: Map<Visto.EnSitio, Motor.Avance> = emptyMap(),
    val listo: Boolean = false,
) {
    fun avance(episodio: Int): Motor.Avance? = sitios[episodio]?.let { avances[it] }

    fun de(p: Production, e: Episode): SePuedeVer {
        val s = sitios[e.number]
        return SePuedeVer.de(p, e, s, s?.let { publicados[it.mal]?.capitulos }, java.time.LocalDate.now().toString(), System.currentTimeMillis())
    }

    /** Una sola razón para toda la temporada, o null si al menos una parte se puede ver (o todavía no se sabe). */
    val motivoGeneral: String?
        get() = when {
            !listo -> null
            sitios.isEmpty() -> "No se puede reproducir aquí: falta el número de MyAnimeList de esta temporada para ubicarla en AnimeAV1 sin equivocarse."
            sitios.values.map { it.mal }.distinct().let { m -> m.all { publicados[it]?.motivo != null } } -> "AnimeAV1 no tiene esta temporada."
            else -> null
        }
}

@Composable
fun rememberVerCapitulos(p: Production, episodios: List<Int>): VerCapitulos {
    val g = LocalGraph.current
    val context = LocalContext.current
    var ver by remember(p.id) { mutableStateOf(VerCapitulos()) }
    val vuelta = vueltas()
    // Dónde está cada uno y por dónde vas: sale del aparato, al instante. Se repite al volver del video.
    LaunchedEffect(p.id, episodios, vuelta) {
        if (episodios.isEmpty()) return@LaunchedEffect
        val sitios = intentar { g.capitulos.enSitio(p.id, episodios) }.getOrNull() ?: return@LaunchedEffect
        val avances = withContext(Dispatchers.IO) {
            sitios.values.map { it.mal }.distinct().flatMap { mal ->
                Motor.avances(context, mal.toLong()).map { (n, a) -> Visto.EnSitio(mal, n) to a }
            }.toMap()
        }
        ver = ver.copy(sitios = sitios, avances = avances, listo = true)
    }
    // Qué capítulos publicó AnimeAV1 (red). Mientras tanto se ofrecen todos los emitidos.
    val series = ver.sitios.values.map { it.mal }.distinct()
    LaunchedEffect(p.id, series) {
        series.forEach { mal ->
            val r = withContext(Dispatchers.IO) { Motor.publicados(mal.toLong()) }
            if (r != null) ver = ver.copy(publicados = ver.publicados + (mal to r))
        }
    }
    return ver
}

/** «12:05» o «1:02:05». */
internal fun minutos(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/**
 * Un capítulo: imagen con ▶, número, duración, nombre y sinopsis, y el ✓.
 * Celular: tocar la imagen reproduce; tocar el texto abre la sinopsis. Tele: OK reproduce, → llega al ✓ y la sinopsis se
 * abre al pasar por encima. Si no se puede ver, no hay ▶ y se dice por qué.
 */
@Composable
fun CapituloFila(
    e: Episode, watched: Boolean, accent: Color, ver: SePuedeVer, avance: Motor.Avance?, abriendo: Boolean,
    modifier: Modifier = Modifier, callarMotivo: Boolean = false, numero: String = e.number.toString(),
    /** Cómo se llama marcarlo en el menú: en un anime se marcan también los anteriores. */
    marcar: String = "Marcar como visto", onVer: () -> Unit, onToggleWatched: () -> Unit,
    /** La descarga de este capítulo: qué se puede hacer con ella y cómo va (null = aquí no se descarga). */
    descarga: Accion? = null, vaDescarga: String? = null,
) {
    val covers = LocalGraph.current.covers
    val context = LocalContext.current
    var img by remember(e.imageUrl) { mutableStateOf(e.imageUrl?.let { covers.cached(it) }) }
    LaunchedEffect(e.imageUrl) { val u = e.imageUrl; if (u != null && img == null) img = covers.loadRemote(u) }
    var open by remember { mutableStateOf(false) }
    val tele = anchoTele()
    val sePuede = ver == SePuedeVer.Si
    val aMedias = avance != null && !avance.terminado && avance.posMs > 0 && avance.durMs > 0
    val motivo = ver.motivo
    val nombre = "Capítulo $numero" + if (e.title.isNotBlank()) ", ${e.title}" else ""

    val largo = {
        Opciones.abrir(Sobre.Otro("Capítulo $numero" + if (e.title.isNotBlank()) " · ${e.title}" else "", buildList {
            if (sePuede) add(Accion(if (aMedias) "Seguir viendo" else "Reproducir", AppIcons.Play, hacer = onVer))
            if (watched || ver !is SePuedeVer.NoSale) add(Accion(if (watched) "Quitar la marca de visto" else marcar, if (watched) AppIcons.Minus else AppIcons.Check, hacer = onToggleWatched))
            if (descarga != null) add(descarga)
            if (!tele && e.synopsis.isNotBlank()) add(Accion(if (open) "Cerrar la sinopsis" else "Leer la sinopsis", AppIcons.Nota) { open = !open })
        }))
    }
    val imagen: @Composable (Modifier) -> Unit = { m ->
        Box(
            m.width(136.dp).height(77.dp).esImagen().clip(Forma.Chica).background(Pal.CardStrong),
            contentAlignment = Alignment.Center,
        ) {
            val b = img
            if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else if (!sePuede) Text(numero, color = Pal.Muted, fontWeight = FontWeight.Bold, fontSize = Letra.Seccion)
            if (watched) Box(Modifier.fillMaxSize().background(Pal.SobreImagen))
            if (sePuede) Box(Modifier.size(38.dp).clip(CircleShape).background(Pal.Bar), contentAlignment = Alignment.Center) {
                if (abriendo) CircularProgressIndicator(Modifier.size(20.dp), color = Pal.Text, strokeWidth = 2.dp)
                else Icon(AppIcons.Play, contentDescription = null, tint = Pal.Text, modifier = Modifier.size(18.dp))
            }
            if (aMedias) ProgressLine(
                avance!!.posMs / avance.durMs.toFloat(), color = accent, height = 4.dp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 6.dp, vertical = 5.dp),
            )
        }
    }
    val texto: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val linea = listOfNotNull(
                    if (e.title.isBlank()) null else "Episodio $numero", e.minutes?.let { "$it min" },
                    vaDescarga,
                    if (aMedias) "vas en ${minutos(avance!!.posMs)}" else null,   // lo visto ya lo dice el
                ).joinToString(" · ")
            if (linea.isNotEmpty()) Text(
                linea,
                color = if (watched || aMedias) accent else Pal.Muted, fontSize = Letra.Minimo, fontWeight = FontWeight.Bold,
            )
            Text(
                e.title.ifBlank { "Episodio $numero" },
                fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, lineHeight = 19.sp, maxLines = if (open) 4 else 2, overflow = TextOverflow.Ellipsis,
                color = if (ver is SePuedeVer.NoSale) Pal.Muted else Pal.Text,
            )
            if (motivo != null && (!callarMotivo || ver is SePuedeVer.NoSale)) {
                Text(motivo, color = if (ver is SePuedeVer.NoSale) accent else Pal.Muted, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold)
            }
            if (ver !is SePuedeVer.NoSale && e.synopsis.isNotBlank()) {
                Text(
                    e.synopsis, color = Pal.Muted, fontSize = Letra.Detalle,
                    maxLines = if (!open) 2 else if (tele) 6 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Row(modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (tele) {
            Row(
                Modifier.weight(1f).onFocusChanged { open = it.hasFocus }
                    .clickFoco(Forma.Portada, onLargo = largo) { if (sePuede) onVer() else motivo?.let { toast(context, it) } }
                    .semantics { contentDescription = if (sePuede) "Reproducir $nombre" else "$nombre. $motivo" }
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) { imagen(Modifier); texto(Modifier.weight(1f)) }
        } else {
            imagen(
                if (sePuede) Modifier.clickFoco(Forma.Chica, onLargo = largo, onClick = onVer).semantics { contentDescription = "Reproducir $nombre" }
                else Modifier,
            )
            texto(Modifier.weight(1f).clickFoco(Forma.Chica, onLargo = largo) { open = !open }.padding(4.dp))
        }
        FocoSurface(
            onClick = onToggleWatched,
            shape = CircleShape,
            color = if (watched) accent else Pal.CardStrong,
            contentColor = if (watched) Pal.Bg else Pal.Muted,
            // 40 dp: cómodo para el dedo sin quitarle ancho al nombre.
            modifier = Modifier.padding(top = if (tele) 6.dp else 0.dp).size(40.dp)
                .semantics { contentDescription = if (watched) "Visto (toca para desmarcar)" else "Marcar como visto" },
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(17.dp)) }
        }
    }
}
