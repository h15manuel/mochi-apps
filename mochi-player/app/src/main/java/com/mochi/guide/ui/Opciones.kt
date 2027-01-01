package com.mochi.guide.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mochi.guide.data.AppGraph
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.guide.domain.SourceMedia
import com.mochi.player.Canales
import com.mochi.player.Historial
import com.mochi.player.Motor
import com.mochi.player.Titulos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sobre qué se mantuvo apretado (el dedo, u OK en la tele). */
sealed interface Sobre {
    /** Algo de tu catálogo. */
    class Obra(val id: Long) : Sobre
    /** Una serie que muestra AniList: si ya la tienes, es la tuya. [abrir]: lo mismo que tocarla. */
    class Fuente(val m: SourceMedia, val abrir: () -> Unit) : Sobre
    /** Un video de «Seguir viendo». */
    class Video(val id: String) : Sobre
    class Canal(val id: String) : Sobre
    class Titulo(val t: Titulos.Titulo, val abrir: () -> Unit) : Sobre
    /** Lo que solo sabe esa pantalla (un capítulo, una película del cine). El menú se cierra solo al elegir. */
    class Otro(val nombre: String, val acciones: List<Accion>) : Sobre
}

/**
 * Mantener apretado: un solo menú para toda la app. Las tarjetas dicen sobre qué ([abrir]) y [OpcionesMantener], en la raíz,
 * arma las opciones. Va en la raíz porque al cambiar algo la tarjeta puede irse de la lista con el menú abierto.
 */
object Opciones {
    internal var sobre by mutableStateOf<Sobre?>(null)
    /** Sube cuando el menú cambió el historial o tus canales: las filas que los muestran se leen de nuevo. */
    var cambios by mutableIntStateOf(0)
        internal set

    fun abrir(s: Sobre) { sobre = s }
}

/** La temporada de una franquicia sobre la que se actúa: la que sigues (la última que tocaste) o, si ninguna, la primera. */
internal fun principal(l: List<Production>): Production? =
    l.filter { it.tracking != null }.maxByOrNull { it.tracking!!.updatedAt } ?: l.firstOrNull()

/** El capítulo que se puede marcar ahora, o null: ya la terminaste, estás al día o todavía no se estrena. */
internal fun porMarcar(p: Production): Int? {
    val t = p.tracking ?: return null
    val n = t.episode + 1
    val total = p.totalEpisodes
    if (p.kind == Kind.MOVIE && (total ?: 1) <= 1) return null   // una película se marca con su estado
    if (total != null && n > total) return null
    if (p.nextAiringAt != null && p.nextEpisode?.let { n >= it } == true) return null
    if (p.airingStatus == "NOT_YET_RELEASED" && p.parts.size <= 1) return null
    return n
}

@Composable
fun OpcionesMantener(onFicha: (Long) -> Unit) {
    // De la raíz: lo que se elige termina aunque el menú ya se haya cerrado.
    val scope = rememberCoroutineScope()
    val s = Opciones.sobre ?: return
    val g = LocalGraph.current
    val cerrar = { if (Opciones.sobre === s) Opciones.sobre = null }
    val cambio = { Opciones.cambios++; Unit }
    val context = LocalContext.current
    androidx.compose.runtime.key(s) {
        when (s) {
            is Sobre.Obra -> DeObra(g, scope, s.id, onFicha, cerrar)
            is Sobre.Fuente -> {
                val mia = remember(s) { g.store.productions.firstOrNull { p -> p.anilistId == s.m.id || p.parts.any { it.anilistId == s.m.id } } }
                if (mia != null) DeObra(g, scope, mia.id, onFicha, cerrar) else DeFuente(g, scope, s, cerrar)
            }
            is Sobre.Video -> {
                val v by produceState<Result<Historial.Video?>?>(null, s) { value = Result.success(withContext(Dispatchers.IO) { Historial.videos(context).firstOrNull { it.id == s.id } }) }
                val leido = v
                val video = leido?.getOrNull()
                if (leido == null) Unit
                else if (video == null) LaunchedEffect(s) { toast(context, "Ese video ya no está en tu historial"); cerrar(); cambio() }
                else MenuVideo(video, cerrar, cambio) { cerrar(); Motor.abrirReciente(context, video.id) }
            }
            is Sobre.Canal -> {
                val k by produceState<Result<Canales.Canal?>?>(null, s) { value = Result.success(withContext(Dispatchers.IO) { Canales.porId(context, s.id) }) }
                val leido = k
                val canal = leido?.getOrNull()
                if (leido == null) Unit
                else if (canal == null) LaunchedEffect(s) { toast(context, "Ese canal ya no está en tus listas"); cerrar() }
                else MenuCanal(canal, null, cerrar, cambio)
            }
            is Sobre.Titulo -> HojaMenu(s.t.nombre, buildList {
                if (!s.t.serie) add(Accion("Reproducir", AppIcons.Play) {
                    cerrar(); toast(context, "Abriendo «${s.t.nombre}»…")
                    Titulos.reproducir(context, s.t, null) { abierto, motivo -> if (!abierto) toast(context, motivo ?: "No pude abrirla") }
                })
                add(Accion("Ver ficha", AppIcons.Library) { cerrar(); s.abrir() })
            }, cerrar)
            is Sobre.Otro -> HojaMenu(s.nombre, remember(s) { s.acciones.map { a -> Accion(a.texto, a.icono, a.elegida, a.peligro, a.detalle) { cerrar(); a.hacer() } } }, cerrar)
        }
    }
}

/** Dejar de recibir avisos de una serie, o volver a recibirlos. La misma opción en todos los menús. */
internal fun silenciar(a: com.mochi.guide.data.Avisador, scope: CoroutineScope, id: Long, cerrar: () -> Unit): Accion {
    val callada = a.silenciada(id)
    return Accion(if (callada) "Volver a avisarme" else "Silenciar avisos", if (callada) AppIcons.Campana else AppIcons.CampanaNo) { cerrar(); scope.launch { a.silenciar(id, !callada) } }
}

@Composable
private fun DeObra(g: AppGraph, scope: CoroutineScope, id: Long, onFicha: (Long) -> Unit, cerrar: () -> Unit) {
    val p = g.store.productions.firstOrNull { it.id == id }
    if (p == null) { LaunchedEffect(id) { cerrar() }; return }
    val t = p.tracking
    val b = g.biblioteca
    var paso by remember { mutableIntStateOf(0) }   // 0 menú · 1 estado · 2 opinión · 3 quitar
    when {
        paso == 1 -> HojaMenu(if (t == null) "¿Dónde la dejo?" else p.title, Status.entries.map { s ->
            Accion(s.label, elegida = s == t?.status) { cerrar(); scope.conDeshacer(b, "${p.title}: ${s.label}") { cambiarEstado(p.id, s) } }
        }, cerrar)
        paso == 2 && t != null -> OpinionDialog(p.title, t, onDismiss = cerrar) { n -> cerrar(); scope.launch { b.opinar(p.id, n.score, n.favorite, n.notes) } }
        paso == 3 -> HojaConfirmar("¿Quitar «${p.title}» de tu biblioteca?", "Se borran su avance, tu nota y tus apuntes.", "Sí, quitarla", cerrar) {
            cerrar(); scope.conDeshacer(b, "La quité de tu biblioteca") { quitar(p.id) }
        }
        else -> HojaMenu(p.title, buildList {
            // Primero la que no cambia nada: en la tele el foco parte ahí.
            add(Accion("Ver ficha", AppIcons.Library) { cerrar(); g.ui.produccionPedida = p.id; onFicha(p.franchiseId) })
            Visor.de(p, g.store.franchise(p.franchiseId))?.let { ver -> add(Accion("Ver imagen", AppIcons.Image) { cerrar(); ver() }) }
            porMarcar(p)?.let { n -> add(Accion("Marcar ep. $n visto", AppIcons.Check) { cerrar(); scope.conDeshacer(b, "Marcaste el ep. $n") { marcar(p.id, n) } }) }
            if (t == null) add(Accion("Agregar a tu biblioteca", AppIcons.Plus) { paso = 1 })
            else {
                add(Accion("Estado", AppIcons.Orden, detalle = t.status.label) { paso = 1 })
                add(Accion(if (t.favorite) "Quitar de favoritos" else "Añadir a favoritos", if (t.favorite) AppIcons.EstrellaLlena else AppIcons.Estrella) {
                    cerrar(); scope.conDeshacer(b, if (t.favorite) "Ya no es favorita" else "¡Es favorita!") { opinar(p.id, t.score, !t.favorite, t.notes) }
                })
                if (t.status == Status.WATCHING || t.status == Status.REWATCHING) add(silenciar(g.avisador, scope, p.id, cerrar))
                add(Accion("Tu opinión", AppIcons.Nota, detalle = t.score?.let { "★ $it" }) { paso = 2 })
                add(Accion("Quitar de la biblioteca", AppIcons.Borrar, peligro = true) { paso = 3 })
            }
        }, cerrar)
    }
}

/** Una serie que todavía no tienes: verla, o dejarla de una en el estado que quieras. */
@Composable
private fun DeFuente(g: AppGraph, scope: CoroutineScope, s: Sobre.Fuente, cerrar: () -> Unit) {
    val context = LocalContext.current
    fun dejar(e: Status) = Accion(if (e == Status.WATCHING) "Agregar a «Viendo»" else "Dejar en «${e.label}»", if (e == Status.WATCHING) AppIcons.Plus else AppIcons.Reloj) {
        cerrar()
        scope.launch {
            try {
                if (e == Status.WATCHING) g.sync.addWatching(s.m.id)
                else {
                    val f = g.sync.importById(s.m.id)
                    g.store.refresh()
                    val p = g.store.productionsOf(f).firstOrNull { p -> p.anilistId == s.m.id || p.parts.any { it.anilistId == s.m.id } }
                    if (p == null) { toast(context, "Quedó en tu catálogo, pero no pude ponerla en «${e.label}»"); return@launch }
                    g.biblioteca.cambiarEstado(p.id, e)
                }
                toast(context, "¡${s.m.displayTitle} está en «${e.label}»!")
            } catch (x: CancellationException) {
                throw x
            } catch (x: Exception) {
                toast(context, x.message ?: "No se pudo agregar")
            }
        }
    }
    HojaMenu(s.m.displayTitle, listOf(Accion("Ver ficha", AppIcons.Library) { cerrar(); s.abrir() }, dejar(Status.WATCHING), dejar(Status.PENDING)), cerrar)
}
