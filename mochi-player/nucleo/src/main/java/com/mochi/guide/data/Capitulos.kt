package com.mochi.guide.data

import com.mochi.guide.domain.Visto
import com.mochi.guide.domain.intentar
import kotlinx.coroutines.launch

/**
 * Temporadas y capítulos (imagen, nombre, duración, visto) para quien los muestre: la ficha y el panel «Capítulos» del
 * reproductor leen aquí, así los dos dicen siempre lo mismo. No guarda nada propio: los datos son de [Sync] y lo visto
 * de [Biblioteca]. La serie se ubica por su número de MyAnimeList, nunca por el nombre.
 */
class Capitulos internal constructor(private val store: Store, private val sync: Sync, private val prefs: Prefs) {
    /** [mal] y [numero]: dónde está en AnimeAV1; mal = 0 si no se sabe con certeza. */
    data class Capitulo(
        val episodio: Int, val titulo: String, val imagen: String?, val minutos: Int?, val fecha: String?,
        val visto: Boolean, val mal: Int, val numero: Int,
    )

    data class Temporada(val productionId: Long, val titulo: String, val actual: Boolean)

    /**
     * [episodio]: el que se está viendo, contado desde el inicio de su temporada. [desde] y [hasta]: si el sitio junta varias
     * temporadas, el primer número de esta y el primero de la que sigue (0 = no hay otra).
     */
    data class Serie(val franchiseId: Long, val titulo: String, val episodio: Int, val temporadas: List<Temporada>, val desde: Int = 1, val hasta: Int = 0)

    /** El sitio de un episodio, sabiendo si su temporada va a continuación de la anterior ([Visto.continua]). */
    private fun lugar(db: Db, p: Production): (Int) -> Visto.EnSitio? {
        val v = db.vinculosDe(p.id)
        val sigue = Visto.continua(p, store.productions, db::vinculosDe)
        return { n -> Visto.enSitio(p, v, n, sigue) }
    }

    /**
     * La serie de tu catálogo a la que pertenece el capítulo [numero] de [mal]. null si no está o no hay certeza.
     * [ultimo]: el último capítulo que publica el sitio (0 = no se sabe).
     */
    suspend fun serie(mal: Int, numero: Double, ultimo: Int = 0): Serie? {
        if (mal <= 0) return null
        if (!store.loaded) store.refresh()
        val donde = store.read { db -> Visto.ubicar(store.productions, db.vinculosMal(mal), mal, numero, ultimo, db::vinculosDe) } ?: return null
        val p = store.production(donde.productionId) ?: return null
        val f = store.franchise(p.franchiseId) ?: return null
        // Solo las que se pueden ver: con número de MyAnimeList y ya estrenadas.
        val otras = store.productionsOf(f.id).filter { q ->
            q.id == p.id || (q.airingStatus != "NOT_YET_RELEASED" && store.read { db -> lugar(db, q)(1) } != null)
        }
        val propia = store.read { Visto.continua(p, store.productions, it::vinculosDe) }
        val sigue = store.read { Visto.siguiente(p, store.productions, it::vinculosDe) }?.second?.takeIf { ultimo <= 0 || ultimo == it.total }
        return Serie(f.id, f.title, donde.episodio, otras.map { Temporada(it.id, it.title, it.id == p.id) }, (propia?.antes ?: 0) + 1, sigue?.let { it.antes + 1 } ?: 0)
    }

    /** Capítulos de una temporada. Sin [red], solo lo guardado (al instante). Con red, completa lo que falte. */
    suspend fun de(productionId: Long, red: Boolean): List<Capitulo> {
        val p = store.production(productionId) ?: return emptyList()
        val lugar = store.read { lugar(it, p) }
        val guardados = sync.cachedEpisodes(p)
        val eps = when {
            // Una película es un solo capítulo: se llama como ella.
            p.kind == Kind.MOVIE -> guardados.ifEmpty { listOf(Episode(1, p.title, p.synopsis, null, p.startDate)) }
            red && leFalta(p, guardados) -> intentar { sync.loadEpisodes(p) }.getOrNull()?.ifEmpty { null } ?: guardados
            else -> guardados
        }
        val visto = store.production(productionId)?.tracking?.episode ?: 0
        return eps.map { e ->
            val s = lugar(e.number)
            Capitulo(e.number, e.title, e.imageUrl, e.minutes, e.airDate, e.number <= visto, s?.mal ?: 0, s?.numero ?: 0)
        }
    }

    fun temporadaCorta(serie: String, temporada: String): String = Companion.corta(serie, temporada)

    /**
     * Por qué no se puede ver cada capítulo de [lista] (los que se pueden, no vienen). [publicados]: lo que AnimeAV1 tiene
     * de cada serie; sin entrada = todavía no se sabe. La regla es la de la ficha: [com.mochi.guide.domain.SePuedeVer].
     */
    fun motivos(productionId: Long, lista: List<Capitulo>, publicados: Map<Int, Set<Int>>): Map<Int, String> {
        val p = store.production(productionId) ?: return emptyMap()
        val hoy = java.time.LocalDate.now().toString()
        val ahora = System.currentTimeMillis()
        return lista.mapNotNull { c ->
            val sitio = if (c.mal > 0) Visto.EnSitio(c.mal, c.numero) else null
            com.mochi.guide.domain.SePuedeVer.de(p, Episode(c.episodio, c.titulo, "", null, c.fecha), sitio, sitio?.let { publicados[it.mal] }, hoy, ahora)
                .motivo?.let { c.episodio to it }
        }.toMap()
    }

    /** Dónde está cada episodio en AnimeAV1. Los que no se saben con certeza no vienen. */
    suspend fun enSitio(productionId: Long, episodios: List<Int>): Map<Int, Visto.EnSitio> {
        val p = store.production(productionId) ?: return emptyMap()
        val lugar = store.read { lugar(it, p) }
        return episodios.mapNotNull { n -> lugar(n)?.let { n to it } }.toMap()
    }

    /**
     * De estos capítulos del sitio, los que tu biblioteca da por vistos (hasta el que llevas). Los que no se ubican con certeza no
     * vienen: no saberlo no es haberlo visto.
     */
    suspend fun vistos(de: List<Visto.EnSitio>): Set<Visto.EnSitio> {
        if (!store.loaded) store.refresh()
        return store.read { db ->
            de.filter { s ->
                val d = Visto.ubicar(store.productions, db.vinculosMal(s.mal), s.mal, s.numero.toDouble(), 0, db::vinculosDe)
                d != null && (store.production(d.productionId)?.tracking?.episode ?: 0) >= d.episodio
            }.toSet()
        }
    }

    private val conRepetidos = java.util.Collections.synchronizedSet(HashSet<Long>())
    private val sinDuracion = java.util.Collections.synchronizedSet(HashSet<Long>())

    /**
     * ¿Conviene volver a pedir los capítulos? Si no hay, si alguno ya emitido quedó sin nombre, o si no traen duración
     * (guardados antes de la 6.0). Tampoco sirven dos seguidos iguales (una fecha mala en TMDB repetía el anterior). Lo último
     * se intenta una sola vez por sesión: hay series que ninguna fuente la da.
     */
    fun leFalta(p: Production, eps: List<Episode>): Boolean {
        val hoy = java.time.LocalDate.now().toString()
        if (eps.isEmpty() || eps.none { it.title.isNotBlank() }) return true
        if (eps.any { it.title.isBlank() && it.airDate?.let { d -> d <= hoy } == true }) return true
        if (com.mochi.guide.domain.EpisodeComposer.repetidos(eps) > 0 && conRepetidos.add(p.id)) return true
        return eps.none { it.minutes != null } && sinDuracion.add(p.id)
    }

    /**
     * Nombres e imágenes de una serie que no está en tu catálogo, según MyAnimeList (respeta el interruptor de Ajustes).
     * Vacía si no hay: el reproductor muestra entonces el número y la captura de AnimeAV1.
     */
    suspend fun sueltos(mal: Int): List<Capitulo> {
        if (mal <= 0 || !prefs.jikanEnabled) return emptyList()
        return intentar { com.mochi.guide.net.Jikan.episodes(mal) }.getOrNull().orEmpty()
            .map { Capitulo(it.number, it.title, it.image, null, it.airDate, false, mal, it.number) }
    }

    // ───────────── para el reproductor (Java): en segundo plano; la respuesta llega en ese hilo ─────────────

    private val alcance = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    /** [serie] null = no está en tu catálogo. */
    fun serieLuego(mal: Int, numero: Double, ultimo: Int, listo: java.util.function.Consumer<Serie?>) {
        alcance.launch { listo.accept(intentar { serie(mal, numero, ultimo) }.getOrNull()) }
    }

    /** Llama primero con lo guardado y, si faltaba algo, otra vez con lo completo. */
    fun deLuego(productionId: Long, listo: java.util.function.Consumer<List<Capitulo>>) {
        alcance.launch {
            val ya = intentar { de(productionId, false) }.getOrNull().orEmpty()
            if (ya.isNotEmpty()) listo.accept(ya)
            val todo = intentar { de(productionId, true) }.getOrNull().orEmpty()
            if (todo != ya || ya.isEmpty()) listo.accept(todo)
        }
    }

    fun sueltosLuego(mal: Int, listo: java.util.function.Consumer<List<Capitulo>>) {
        alcance.launch { listo.accept(sueltos(mal)) }
    }

    companion object {
        /** Para el motor (Java), fuera del hilo principal. Si no se puede saber, ninguno. */
        @JvmStatic fun vistosAhora(c: android.content.Context, de: List<Visto.EnSitio>): Set<Visto.EnSitio> =
            kotlinx.coroutines.runBlocking { intentar { AppGraph.get(c).capitulos.vistos(de) }.getOrDefault(emptySet()) }

        /** Cómo se llama una temporada junto al nombre de la serie: sin repetirlo («2nd Season»). Vacío si es la misma. */
        fun corta(serie: String, temporada: String): String {
            val t = temporada.trim()
            if (!t.startsWith(serie.trim(), ignoreCase = true)) return t
            val resto = t.substring(serie.trim().length)
            // «Kimi no Na wa» y «Kimi no Nawa…» no son lo mismo: solo se corta en el borde de una palabra
            if (resto.isNotEmpty() && resto.first().isLetterOrDigit()) return t
            return resto.trim { !it.isLetterOrDigit() && it != '(' && it != ')' }
        }
    }
}
