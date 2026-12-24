package com.mochi.guide.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.mochi.guide.data.AppGraph
import com.mochi.guide.net.AniList
import com.mochi.guide.net.Deezer
import com.mochi.guide.net.Http
import com.mochi.guide.net.Jikan
import com.mochi.guide.net.Kitsu
import com.mochi.guide.net.SourceException
import com.mochi.player.Motor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Ajustes › Fuentes y claves: qué usa la app y si de verdad está respondiendo. El punto verde sale solo de una prueba
// recién hecha en este aparato: nunca se da por hecho.

internal enum class Luz { REVISANDO, BIEN, MAL, APAGADA }
internal data class Estado(val luz: Luz, val texto: String)

/** El motivo, corto, para mostrar al lado del nombre. Nunca lleva enlaces ni claves. */
internal fun motivoDe(e: Throwable): String {
    val m = e.message.orEmpty()
    return when {
        e is Http.RateLimited -> "Pide esperar un minuto"
        e is SourceException && "rechazó" in m -> "Clave rechazada"
        e is SourceException && m.startsWith("Falta") -> m
        e is SourceException -> Regex("""\b\d{3}\b""").find(m)?.let { "Error ${it.value}" } ?: "Error"
        e is java.net.UnknownHostException -> "Sin conexión"
        e is org.json.JSONException -> "Respuesta inesperada"
        else -> "No responde"
    }
}

/** Una fuente de la app: para qué se usa y cómo se comprueba. [prueba] lanza (o devuelve) el motivo si no funciona. */
private class Fuente(val id: String, val nombre: String, val uso: String, val nota: String, val prueba: suspend (AppGraph) -> String?)

private val DATOS = listOf(
    Fuente("anilist", "AniList", "Anime, portadas y horarios", "Le pregunto por un anime conocido.") { AniList.probar(); null },
    Fuente("tmdb", "TMDB", "Películas y series, textos en español", "También dice dónde se puede ver en Chile. Reviso que responda y que acepte la clave.") { it.sync.probarTmdb(); null },
    Fuente("kitsu", "Kitsu", "Lista de episodios", "Le pregunto por un anime conocido.") { Kitsu.probar(); null },
    Fuente("mal", "MyAnimeList", "Nota, ranking y estudio", "Reviso que responda y que acepte la clave.") { it.sync.probarMal(); null },
    Fuente("jikan", "Jikan", "Completa títulos e imágenes", "Usa MyAnimeList cuando a un episodio le falta el título o la imagen. Si no responde, la app sigue sin ella.") { Jikan.probar(); null },
    Fuente("deezer", "Deezer", "Openings de tu Recap", "Avances de 30 segundos; no se guardan. Hago una búsqueda.") { if (Deezer.search("naruto", 1).isEmpty()) "Sin resultados" else null },
    Fuente("muvix", "Muvix", "Cartelera de cine de Talca", "Reviso que su sitio responda.") { Motor.probarMuvix() },
)
private val VER = listOf(
    Fuente("animeav1", "AnimeAV1", "Capítulos de anime", "Abro un capítulo recién publicado y reviso que traiga su video, igual que al reproducir.") { Motor.probarAnimeAv1() },
    Fuente("binge", "BingeAPI", "Películas y series", "Pido la página de una película conocida. Que responda no asegura que tenga todos los títulos.") { Motor.probarBinge() },
)

/** Las pruebas siguen aunque salgas de Ajustes, y valen dos minutos. */
private object Conexiones {
    private val hilo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val red = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val trabajos = HashMap<String, Job>()
    val estados = mutableStateMapOf<String, Estado>()
    private var hora = 0L

    fun revisarSiHaceFalta(g: AppGraph) { if (hora == 0L || android.os.SystemClock.elapsedRealtime() - hora > 120_000L) revisar(g) }

    fun revisar(g: AppGraph) { hora = android.os.SystemClock.elapsedRealtime(); (VER + DATOS).forEach { revisar(g, it.id) } }

    fun revisar(g: AppGraph, id: String) {
        val f = (VER + DATOS).first { it.id == id }
        trabajos.remove(id)?.cancel()
        if (id == "jikan" && !g.prefs.jikanEnabled) { estados[id] = Estado(Luz.APAGADA, "Apagada"); return }
        estados[id] = Estado(Luz.REVISANDO, "Revisando…")
        trabajos[id] = hilo.launch {
            // La red va aparte: si un sitio se queda pegado, a los 25 segundos se dice y no se espera más.
            val pedido = red.async { try { f.prueba(g) ?: "" } catch (e: CancellationException) { throw e } catch (e: Exception) { motivoDe(e) } }
            val r = withTimeoutOrNull(25_000) { pedido.await() }
            if (r == null) pedido.cancel()
            estados[id] = if (r == "") Estado(Luz.BIEN, "Conectada") else Estado(Luz.MAL, r ?: "No responde")
        }
    }
}

@Composable
internal fun FuentesPage() {
    val g = LocalGraph.current
    val context = LocalContext.current
    LaunchedEffect(Unit) { Conexiones.revisarSiHaceFalta(g) }
    var abierta by remember { mutableStateOf<String?>(null) }
    val todas = VER + DATOS
    val estados = todas.map { Conexiones.estados[it.id] }
    val revisando = estados.any { it == null || it.luz == Luz.REVISANDO }
    val usadas = estados.count { it?.luz != Luz.APAGADA }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp)) {
            Text(
                if (revisando) "Revisando las conexiones…" else "${estados.count { it?.luz == Luz.BIEN }} de $usadas conectadas",
                fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, modifier = Modifier.weight(1f),
            )
            BotonTexto(onClick = { Conexiones.revisar(g) }, enabled = !revisando) { Text("Revisar de nuevo") }
        }
        ColumnasAjustes(porSecciones = false) {
            TarjetaFuentes("Para ver", VER, abierta, { abierta = it }) { }
            TarjetaFuentes("Datos", DATOS, abierta, { abierta = it }) { id -> Controles(id) }
            PaginasWeb(context)
        }
    }
}

@Composable
private fun TarjetaFuentes(titulo: String, fuentes: List<Fuente>, abierta: String?, abrir: (String?) -> Unit, controles: @Composable (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Rotulo(titulo)
        Column(Modifier.fillMaxWidth().glass().padding(horizontal = 10.dp, vertical = 10.dp)) { FilasFuentes(fuentes, abierta, abrir, controles) }
    }
}

@Composable
private fun FilasFuentes(fuentes: List<Fuente>, abierta: String?, abrir: (String?) -> Unit, controles: @Composable (String) -> Unit) {
    Column {
        fuentes.forEach { f ->
            val e = Conexiones.estados[f.id] ?: Estado(Luz.REVISANDO, "Revisando…")
            val color = when (e.luz) { Luz.BIEN -> Pal.Ok; Luz.MAL -> Pal.Peligro; else -> Pal.Muted }
            Row(
                Modifier.fillMaxWidth().clickFoco(Forma.Portada) { abrir(if (abierta == f.id) null else f.id) }.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(color))
                Column(Modifier.weight(1f)) {
                    Text(f.nombre, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, maxLines = 1)
                    Text(f.uso, color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(e.texto, color = color, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            Expand(abierta == f.id) {
                Column(Modifier.fillMaxWidth().padding(start = 31.dp, end = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(f.nota, color = Pal.Muted, fontSize = Letra.Detalle)
                    controles(f.id)
                }
            }
        }
    }
}

/** Lo que se puede cambiar en una fuente: claves propias, logos y el interruptor de Jikan. */
@Composable
private fun Controles(id: String) {
    val g = LocalGraph.current
    val sync = g.sync
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var clave by remember { mutableStateOf("") }
    when (id) {
        "tmdb" -> {
            var hay by remember { mutableStateOf(sync.hasTmdb()) }
            if (hay) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Buscar logos", AppIcons.Image, onClick = {
                        scope.launch {
                            try {
                                val n = sync.fillLogos()
                                toast(context, if (n == 0) "No encontré logos nuevos" else if (n == 1) "Agregué 1 logo" else "Agregué $n logos")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast(context, e.message ?: "No se pudo")
                            }
                        }
                    })
                    if (sync.tmdbPropia()) GhostButton("Borrar mi clave", null, onClick = { sync.saveTmdbKey(null); hay = sync.hasTmdb(); Conexiones.revisar(g, id) })
                }
            } else {
                KeyField(clave, { clave = it }, "Clave de API de TMDB")
                PrimaryButton("Guardar clave", null, onClick = {
                    if (clave.isNotBlank() && sync.saveTmdbKey(clave)) { hay = true; clave = ""; Conexiones.revisar(g, id) } else toast(context, "No se pudo guardar la clave")
                })
            }
        }
        "mal" -> {
            var hay by remember { mutableStateOf(sync.hasMal()) }
            if (!hay) {
                KeyField(clave, { clave = it }, "Client ID de MyAnimeList")
                PrimaryButton("Guardar client ID", null, onClick = {
                    if (clave.length >= 16 && sync.saveMalClientId(clave)) { hay = true; clave = ""; Conexiones.revisar(g, id) } else toast(context, "Revisa el client ID")
                })
            } else if (sync.malPropio()) GhostButton("Borrar mi client ID", null, onClick = { sync.saveMalClientId(null); hay = sync.hasMal(); Conexiones.revisar(g, id) })
        }
        "jikan" -> ToggleRow("Usar Jikan", null, g.prefs.jikanEnabled) { g.prefs.updateJikan(it); Conexiones.revisar(g, id) }
    }
}

/** Dónde se ven los videos de páginas web (como AnimeAV1): en el reproductor o en el navegador de Mochi. */
@Composable
private fun PaginasWeb(context: Context) {
    val valores = listOf("auto", "si", "no")
    var v by remember { mutableStateOf(Motor.videosDePaginas(context)) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Rotulo("Videos de páginas web")
        SettingBlock {
            PillChoice(listOf("Automático", "Reproductor", "Navegador"), valores.indexOf(v).coerceAtLeast(0)) { v = Motor.ponerVideosDePaginas(context, valores[it]) }
            Text(
                when (v) {
                    "si" -> "Siempre en el reproductor de Mochi Play."
                    "no" -> "Siempre en el navegador de Mochi."
                    else -> "En el reproductor de Mochi Play; con datos medidos, en el navegador."
                },
                color = Pal.Muted, fontSize = Letra.Detalle,
            )
        }
    }
}
