package com.mochi.guide.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mochi.guide.domain.EpSource
import com.mochi.guide.domain.EpisodeComposer
import com.mochi.guide.domain.Layer
import com.mochi.guide.domain.MatchBy
import com.mochi.guide.domain.Franchising
import com.mochi.guide.domain.RemoteFranchise
import com.mochi.guide.domain.SourceMedia
import com.mochi.guide.domain.intentar
import com.mochi.guide.net.AniList
import com.mochi.guide.net.Http
import com.mochi.guide.net.Jikan
import com.mochi.guide.net.Kitsu
import com.mochi.guide.net.Mal
import com.mochi.guide.net.Secrets
import com.mochi.guide.net.SourceException
import com.mochi.guide.net.Tmdb
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

/**
 * Trae datos de las fuentes y los guarda en la base local (que sigue siendo la fuente principal).
 * Si una fuente falla, lo guardado no se toca y se informa el error.
 */
class Sync(
    private val store: Store, private val covers: Covers, private val secrets: Secrets, private val prefs: Prefs,
    private val biblioteca: Biblioteca,
) {
    private val lock = Mutex()
    private companion object { const val DERIVADAS = "derivadas_aparte" }

    /** Texto del avance de una importación en curso (null = nada en curso). */
    var progress by mutableStateOf<String?>(null)
        private set

    /** Estrenos de la temporada actual (se piden una vez por sesión). */
    var seasonCache: List<List<SourceMedia>>? = null
        private set

    private var airingCheckedAt = 0L

    fun hasTmdb() = secrets.has(Secrets.TMDB)

    /** Importa la franquicia de un grupo de resultados (o la actualiza si ya estaba). Devuelve el ID local. */
    /** Suma una obra a «Viendo» (la arma si no está en el catálogo). Devuelve el id de su franquicia. */
    suspend fun addWatching(anilistId: Int): Long {
        val fid = store.productions.firstOrNull { p -> p.anilistId == anilistId || p.parts.any { it.anilistId == anilistId } }?.franchiseId
            ?: importById(anilistId)
        store.refresh()
        val p = store.productions.firstOrNull { p -> p.franchiseId == fid && (p.anilistId == anilistId || p.parts.any { it.anilistId == anilistId }) }
            ?: throw SourceException("La serie quedó en tu catálogo, pero no pude ponerla en «Viendo»")
        biblioteca.verViendo(p.id)
        return fid
    }

    /** Lo mismo desde un número de MyAnimeList (los capítulos de AnimeAV1): nunca se busca por nombre. */
    suspend fun addWatchingMal(mal: Int): Long {
        val m = (try { AniList.byMal(mal) } catch (e: Exception) { throw report(e) }) ?: throw SourceException("AniList todavía no tiene esta serie")
        return addWatching(m.id)
    }

    /** Trae al catálogo la serie con ese número de MyAnimeList, sin seguirla. false: AniList no la tiene. Lanza si no hay red. */
    suspend fun traerMal(mal: Int): Boolean {
        val m = (try { AniList.byMal(mal) } catch (e: Exception) { throw report(e) }) ?: return false
        importById(m.id)
        return true
    }

    /** Importa una obra por su ID de AniList (pidiendo sus datos completos, con relaciones). */
    suspend fun importById(id: Int): Long {
        val full = try { AniList.byIds(listOf(id)) } catch (e: Exception) { throw report(e) }
        if (full.isEmpty()) throw SourceException("AniList no encontró esa obra")
        return importGroup(full)
    }

    suspend fun importGroup(group: List<SourceMedia>): Long = lock.withLock {
        try {
            progress = "Buscando temporadas, películas y OVAs…"
            importar(group) { n -> progress = "Encontré $n obras de la franquicia…" }
        } catch (e: Exception) {
            throw report(e)
        } finally {
            progress = null
        }
    }

    /** Va con [lock] tomado. */
    private suspend fun importar(group: List<SourceMedia>, onProgress: (Int) -> Unit = {}): Long {
        val index = store.read { it.anilistIndex() }
        val ajenas = LinkedHashMap<Int, SourceMedia>()
        val found = crawlFull(group, ajenas, onProgress)
        val duena = Franchising.duena(found.keys, ajenas.keys, index, store.franchises.associate { it.id to it.anilistId })
        // De dónde se muda: la ficha que la tenía guardada como un extra.
        val mudarDe = found.keys.mapNotNull { index[it] }.filter { f -> f != duena && ajenas.keys.any { index[it] == f } }.toSet()
        // Si todavía tenía adentro una derivada, también sale ahora: la ficha queda anotada como revisada.
        return save(duena, Franchising.build(found), Franchising.mismoMundo(found, ajenas.values), mudarDe).also { separar(it, ajenas.keys) }
    }

    /**
     * Abre lo que se eligió en una búsqueda: lo guardado, o lo trae. Una derivada que todavía está guardada como extra de otra
     * serie (Railgun dentro de Index) se separa ahora, con todo lo tuyo.
     */
    suspend fun abrir(group: List<SourceMedia>): Long {
        val ids = group.mapTo(HashSet()) { it.id }
        val local = store.productions.firstOrNull { it.anilistId in ids || it.parts.any { x -> x.anilistId in ids } } ?: return importGroup(group)
        if (group.none(::porSeparar)) return local.franchiseId
        return intentar { importGroup(group) }.getOrDefault(local.franchiseId)   // sin red, la ficha de siempre
    }

    /** ¿Puede ser una serie derivada que todavía está guardada como extra de otra? El buscador la muestra igual, para poder abrirla sola. */
    fun porSeparar(m: SourceMedia): Boolean = Franchising.parecePorSeparar(m) &&
        store.productions.any { it.anilistId == m.id && it.kind == Kind.OTHER && it.franchiseId !in store.revisadas && store.franchise(it.franchiseId)?.anilistId.let { r -> r != null && r != m.id } }

    /** Las derivadas que tienes en tu biblioteca dentro de otra serie, cada una a su ficha. Una vez; si falla la red, otro día. */
    suspend fun separarDerivadas() {
        if (store.read { it.nota(DERIVADAS) } != null) return
        if (!store.loaded) store.refresh()
        var listo = true
        store.productions.filter { it.kind == Kind.OTHER && it.tracking != null && it.anilistId != null }.map { it.franchiseId }.distinct().forEach { f ->
            if (!intentar { refresh(f) }.getOrDefault(false)) listo = false
            kotlinx.coroutines.delay(4000)   // AniList pide no ir de golpe
        }
        if (listo) store.read { it.ponerNota(DERIVADAS, "${System.currentTimeMillis()}") }
    }

    /** Las otras series del mismo mundo, guardadas al traer la ficha. null = todavía no se sabe. */
    suspend fun mismoMundo(franchiseId: Long): List<SourceMedia>? = store.read { it.nota(MUNDO + franchiseId) }?.let { t ->
        runCatching {
            val a = org.json.JSONArray(t)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                fun s(k: String) = if (o.isNull(k)) null else o.getString(k)
                SourceMedia(o.getInt("id"), s("romaji"), s("ingles"), s("nativo"), format = s("formato"), startYear = if (o.isNull("anio")) null else o.getInt("anio"), coverUrl = s("portada"), coverColor = s("color"))
            }
        }.getOrNull()
    }

    private fun mundoJson(l: List<SourceMedia>): String = org.json.JSONArray(l.map { m ->
        org.json.JSONObject().put("id", m.id).put("romaji", m.romaji ?: org.json.JSONObject.NULL).put("ingles", m.english ?: org.json.JSONObject.NULL)
            .put("nativo", m.native ?: org.json.JSONObject.NULL).put("formato", m.format ?: org.json.JSONObject.NULL).put("anio", m.startYear ?: org.json.JSONObject.NULL)
            .put("portada", m.coverUrl ?: org.json.JSONObject.NULL).put("color", m.coverColor ?: org.json.JSONObject.NULL)
    }).toString()

    /** Vuelve a pedir una franquicia ya importada: agrega temporadas nuevas y actualiza episodios y emisiones. */
    suspend fun refresh(franchiseId: Long): Boolean = lock.withLock {
        val f = store.franchise(franchiseId) ?: return@withLock false
        val ids = store.productionsOf(franchiseId).mapNotNull { it.anilistId }.ifEmpty { listOfNotNull(f.anilistId) }
        if (ids.isEmpty()) return@withLock false
        try {
            progress = "Actualizando desde AniList…"
            val seeds = AniList.byIds(ids.take(50))
            if (seeds.isEmpty()) throw SourceException("AniList no devolvió datos")
            // La raíz primero y lo demás por estreno: así lo que es de una serie derivada se reconoce y no vuelve a entrar.
            val raiz = seeds.firstOrNull { it.id == f.anilistId } ?: Franchising.pickRoot(seeds)
            val ajenas = LinkedHashMap<Int, SourceMedia>()
            val found = crawlFull(listOf(raiz) + seeds.filter { it.id != raiz.id }.sortedBy { it.startKey }, ajenas) {}
            save(franchiseId, Franchising.build(found), Franchising.mismoMundo(found, ajenas.values))
            separar(franchiseId, ajenas.keys)
            true
        } catch (e: Exception) {
            throw report(e)
        } finally {
            progress = null
        }
    }

    /** Actualiza la próxima emisión de todo lo que está en emisión (una sola consulta). */
    suspend fun refreshAiring(force: Boolean = false) {
        if (!force && System.currentTimeMillis() - airingCheckedAt < 60 * 60 * 1000) return
        val airing = store.productions
            .filter { it.anilistId != null && (it.airingStatus == "RELEASING" || it.airingStatus == "NOT_YET_RELEASED" || it.airingStatus == "HIATUS") }
        val ids = airing.flatMap { p -> if (p.parts.isEmpty()) listOf(p.anilistId!!) else p.parts.map { it.anilistId } }.distinct()
        if (ids.isEmpty()) { airingCheckedAt = System.currentTimeMillis(); return }
        try {
            val fresh = AniList.byIds(ids).associateBy { it.id }
            store.write { db ->
                airing.forEach { p ->
                    if (p.parts.isEmpty()) {
                        val m = fresh[p.anilistId] ?: return@forEach
                        db.updateAiring(p.id, m.status, m.nextAiringAt, m.nextEpisode, m.episodes?.takeIf { it > 0 })
                    } else {
                        // Temporada dividida: el próximo episodio de la parte en emisión, numerado en toda la temporada.
                        var offset = 0
                        var next: Pair<Long, Int>? = null
                        var status: String? = null
                        for (part in p.parts) {
                            val m = fresh[part.anilistId]
                            if (m?.status == "RELEASING") status = "RELEASING"
                            if (next == null && m?.nextAiringAt != null && m.nextEpisode != null) next = m.nextAiringAt to offset + m.nextEpisode
                            offset += m?.episodes ?: part.episodes ?: 0
                        }
                        // Misma regla que al importar: una parte terminada y otra por estrenarse = sigue en emisión.
                        val sts = p.parts.mapNotNull { fresh[it.anilistId]?.status }
                        if (status == null && "FINISHED" in sts && "NOT_YET_RELEASED" in sts) status = "RELEASING"
                        db.updateAiring(p.id, status ?: fresh[p.parts.last().anilistId]?.status, next?.first, next?.second, null)
                    }
                }
            }
            airingCheckedAt = System.currentTimeMillis()
        } catch (e: Exception) {
            throw report(e)
        }
    }

    // ───────── Calendario (todo el anime, no solo tu catálogo) ─────────
    private val seasonListCache = java.util.concurrent.ConcurrentHashMap<String, List<SourceMedia>>()
    private val weekCache = java.util.concurrent.ConcurrentHashMap<Long, Pair<Long, List<AniList.Airing>>>()

    /** Lo de una temporada (cualquier año), filtrado con [com.mochi.guide.domain.Calendario.include]. Se guarda mientras la app está abierta. */
    suspend fun calendarSeason(season: String, year: Int, force: Boolean = false): List<SourceMedia> {
        val key = "$season-$year"
        if (!force) seasonListCache[key]?.let { return it }
        val list = try {
            AniList.seasonAll(season, year).filter { com.mochi.guide.domain.Calendario.include(it) }
        } catch (e: Exception) {
            throw report(e)
        }
        seasonListCache[key] = list
        return list
    }

    /** Emisiones de los 7 días desde [from] (segundos Unix). Se vuelve a pedir si pasó más de 1 h. */
    suspend fun calendarWeek(from: Long, force: Boolean = false): List<AniList.Airing> {
        weekCache[from]?.let { (at, list) -> if (!force && System.currentTimeMillis() - at < 3_600_000) return list }
        val list = try {
            AniList.airingBetween(from - 1, from + 7 * 24 * 3600).filter { com.mochi.guide.domain.Calendario.include(it.media) }
        } catch (e: Exception) {
            throw report(e)
        }
        weekCache[from] = System.currentTimeMillis() to list
        return list
    }

    suspend fun currentSeason(): List<List<SourceMedia>> {
        seasonCache?.let { return it }
        val today = LocalDate.now()
        val season = when (today.monthValue) { in 1..3 -> "WINTER"; in 4..6 -> "SPRING"; in 7..9 -> "SUMMER"; else -> "FALL" }
        val groups = try {
            Franchising.group(AniList.season(season, today.year))
        } catch (e: Exception) {
            throw report(e)
        }
        seasonCache = groups
        return groups
    }

    suspend fun search(text: String): List<List<SourceMedia>> = try {
        Franchising.group(AniList.search(text))
    } catch (e: Exception) {
        throw report(e)
    }

    /** Busca en TMDB logo y sinopsis en español para lo que no tenga logo. Devuelve cuántos logos agregó. */
    suspend fun fillLogos(): Int {
        val key = secrets.get(Secrets.TMDB) ?: throw SourceException("Falta la clave de TMDB")
        var added = 0
        store.franchises.filter { it.anilistId != null && it.logoPath == null }.forEach { f ->
            progress = "Buscando el logo de ${f.title}…"
            try {
                if (extras(key, f.id, titlesFor(f), yearFor(f), isMovie(f))) added++
            } catch (e: Exception) {
                report(e)
            }
        }
        progress = null
        store.refresh()
        return added
    }

    /** Dirección de la imagen horizontal oficial (16:9, TMDB) de esta temporada o película. null = no hay una segura. */
    suspend fun horizontal(anilistId: Int): String? {
        val key = secrets.get(Secrets.TMDB) ?: return null
        val p = store.productions.firstOrNull { it.anilistId == anilistId } ?: return null
        val f = store.franchise(p.franchiseId) ?: return null
        val nombres = com.mochi.guide.domain.Horizontal.nombres(p.title, titlesFor(f))
        val anio = p.startDate?.take(4)?.toIntOrNull()
        for (n in nombres.take(3)) {
            val hallada = com.mochi.guide.domain.Horizontal.elegir(nombres, anio, Tmdb.horizontales(key, n, p.kind == Kind.MOVIE))
            if (hallada != null) return hallada.imagen
        }
        return null
    }

    /** Prueban la fuente con tu clave, sin mostrarla a la pantalla. Lanzan el motivo si no funciona. */
    suspend fun probarTmdb() = Tmdb.probar(secrets.get(Secrets.TMDB) ?: throw SourceException("Falta la clave"))
    suspend fun probarMal() { Mal.anime(secrets.get(Secrets.MAL) ?: throw SourceException("Falta el client ID"), 1) }

    fun saveTmdbKey(key: String?): Boolean = secrets.put(Secrets.TMDB, key)

    fun hasMal() = secrets.has(Secrets.MAL)
    /** true si la clave es tuya (cargada en este aparato); false si es la que viene con la app. */
    fun tmdbPropia() = secrets.propia(Secrets.TMDB)
    fun malPropio() = secrets.propia(Secrets.MAL)
    fun saveMalClientId(id: String?): Boolean = secrets.put(Secrets.MAL, id)

    /**
     * Música del Recap: el opening de cada uno de tus animes top (nombre desde MyAnimeList, avance de 30 s de Deezer),
     * sin covers. Si no hay nada, J-pop de openings de anime. Nada se guarda.
     */
    suspend fun recapPlaylist(top: List<Production>): List<com.mochi.guide.net.Deezer.Track> {
        val Deezer = com.mochi.guide.net.Deezer
        val M = com.mochi.guide.domain.Musica
        val out = ArrayList<com.mochi.guide.net.Deezer.Track>()
        val malKey = secrets.get(Secrets.MAL)
        for (p in top.distinctBy { it.franchiseId }.take(3)) {
            val name = store.franchise(p.franchiseId)?.title ?: p.title
            val track = runCatching {
                val mal = store.read { it.externalId(p.id, "mal", 0) }?.toIntOrNull()
                    ?: p.parts.firstOrNull()?.let { part -> store.read { it.externalId(p.id, "mal", part.anilistId) }?.toIntOrNull() }
                val theme = if (malKey != null && mal != null) Mal.openings(malKey, mal).firstNotNullOfOrNull { M.parseTheme(it) } else null
                if (theme != null) {
                    val res = Deezer.search("${theme.first} ${theme.second}")
                    res.firstOrNull { !M.isCover(it.title) && M.sameArtist(it.artist, theme.second) }
                        ?: res.firstOrNull { !M.isCover(it.title) }
                } else {
                    Deezer.search("$name opening").firstOrNull { !M.isCover(it.title) }
                }
            }.getOrNull()
            if (track != null && out.none { it.preview == track.preview }) out += track.copy(anime = name)
        }
        if (out.isEmpty()) {
            runCatching { Deezer.search("anime opening j-pop", 25).filter { !M.isCover(it.title) }.shuffled().take(3) }
                .getOrNull()?.let { out += it }
        }
        return out
    }

    private val malRunning = HashSet<Long>()

    /**
     * Completa con MyAnimeList (puntuación, estudio, clasificación) las producciones de una franquicia, usando el
     * ID oficial guardado. Solo pide lo que no se actualizó en 7 días. Si MAL falla, lo demás sigue igual.
     */
    suspend fun enrichFromMal(franchiseId: Long) {
        val clientId = secrets.get(Secrets.MAL) ?: return
        if (!malRunning.add(franchiseId)) return
        try {
            val week = 7L * 24 * 60 * 60 * 1000
            var changed = false
            for (p in store.productionsOf(franchiseId)) {
                val fresh = p.scores.firstOrNull { it.source == "MyAnimeList" }?.let { System.currentTimeMillis() - it.fetchedAt < week } == true
                if (fresh) continue
                val partKey = if (p.parts.size > 1) p.parts.first().anilistId else 0
                val malId = store.read { it.externalId(p.id, "mal", partKey) }?.toIntOrNull() ?: continue
                val info = Mal.anime(clientId, malId) ?: continue
                store.read { it.setMalData(p.id, info.mean, info.votes, info.rank, info.studios.joinToString(", "), info.rating) }
                changed = true
            }
            if (changed) store.refresh()
        } catch (e: Exception) {
            throw report(e)
        } finally {
            malRunning.remove(franchiseId)
        }
    }

    private val recCache = HashMap<Int, List<SourceMedia>>()
    private val whereCache = HashMap<Long, Pair<Long, Tmdb.WhereToWatch?>>()

    /**
     * Recomendaciones para estas obras (IDs de AniList), una consulta para todas y guardadas mientras la app esté
     * abierta. Devuelve, por cada obra, las recomendadas que todavía no están en tu catálogo.
     */
    suspend fun recommendations(ids: List<Int>): Map<Int, List<SourceMedia>> {
        val missing = ids.filter { it !in recCache }
        if (missing.isNotEmpty()) {
            try {
                AniList.recommendations(missing).forEach { (k, v) -> recCache[k] = v }
                missing.forEach { recCache.putIfAbsent(it, emptyList()) }
            } catch (e: Exception) {
                throw report(e)
            }
        }
        val known = store.read { it.anilistIndex() }.keys
        return ids.associateWith { id -> recCache[id].orEmpty().filter { it.id !in known } }
    }

    /** Dónde ver la franquicia en Chile (JustWatch vía TMDB). null = no hay clave de TMDB o no se encontró. */
    suspend fun whereToWatch(franchiseId: Long): Pair<Long, Tmdb.WhereToWatch?>? {
        whereCache[franchiseId]?.let { return it }
        val key = secrets.get(Secrets.TMDB) ?: return null
        val f = store.franchise(franchiseId) ?: return null
        try {
            var id = f.tmdbId
            if (id == null && f.anilistId != null) {
                id = Tmdb.extras(key, titlesFor(f), yearFor(f), isMovie(f))?.id
                id?.let { x -> store.read { it.setTmdbId(f.id, x) } }
            }
            val result = id?.let { Tmdb.watchProviders(key, it, isMovie(f)) }
            return (System.currentTimeMillis() to result).also { whereCache[franchiseId] = it }
        } catch (e: Exception) {
            throw report(e)
        }
    }

    suspend fun cachedEpisodes(p: Production): List<Episode> = store.read { it.episodes(p.id) }

    /**
     * Episodios de una temporada o extra. Con clave de TMDB: títulos, sinopsis e imágenes en español, buscando la
     * temporada de TMDB por la fecha de estreno (sirve para temporadas divididas en partes). Sin clave: lo que
     * informa AniList de las plataformas (título y miniatura). Si no hay nada, la lista queda vacía: no se inventa.
     */
    private val showCache = java.util.concurrent.ConcurrentHashMap<Int, Pair<Map<Int, String>, List<Tmdb.Ep>>>()

    /** Qué encontró cada fuente en la última búsqueda de episodios de cada producción (para mostrar si algo falta). */
    val episodeReport = androidx.compose.runtime.mutableStateMapOf<Long, String>()

    /** Producciones cuya última búsqueda de episodios quedó incompleta porque alguna fuente falló (para avisar y reintentar). */
    val episodiosConFallo = androidx.compose.runtime.mutableStateMapOf<Long, Boolean>()

    /**
     * Episodios de una temporada o extra, compuestos de varias fuentes. Cada parte se resuelve por separado (si
     * una no tiene datos, las demás igual aparecen):
     *  1. Kitsu da la lista EXACTA de esa parte (cuántos, número y fecha), enlazada por ID oficial de AniList o MAL.
     *  2. TMDB completa títulos, sinopsis en español e imágenes, solo si la fecha coincide.
     *  3. Si Kitsu no la tiene: TMDB alineado por fecha de emisión, y si no, lo que informa AniList.
     * Nunca se muestran episodios de otra temporada: si nada calza con seguridad, esa parte queda vacía.
     */
    suspend fun loadEpisodes(p: Production): List<Episode> {
        val f = store.franchise(p.franchiseId) ?: return emptyList()
        val key = secrets.get(Secrets.TMDB)
        val parts = p.parts.ifEmpty {
            listOf(Part(p.anilistId ?: 0, p.title, p.season, p.totalEpisodes, p.startDate))
        }
        try {
            // Serie de TMDB de la franquicia (para completar en español).
            var tvId: Int? = null
            if (key != null && p.kind != Kind.MOVIE) {
                tvId = f.tmdbId
                if (tvId == null && f.anilistId != null) {
                    tvId = Tmdb.extras(key, titlesFor(f), yearFor(f), false)?.id
                    tvId?.let { id -> store.read { it.setTmdbId(f.id, id) } }
                }
            }
            // TMDB (toda la serie) se baja una vez y en paralelo con las fuentes de cada parte.
            val tv = tvId
            val notes = java.util.concurrent.ConcurrentLinkedQueue<String>()
            // Si alguna fuente falla (red, cuota, error), el resultado puede venir incompleto.
            val fallo = java.util.concurrent.atomic.AtomicBoolean(false)
            val results = kotlinx.coroutines.coroutineScope {
                val tmdbAll = async {
                    if (key == null || tv == null) return@async emptyList<EpSource>()
                    intentar {
                        val (_, all) = showCache[tv] ?: Tmdb.allEpisodes(key, tv).also { showCache[tv] = it }
                        all.map { EpSource(it.number, it.title, it.overview, it.still, it.airDate, it.minutes, com.mochi.guide.domain.Origen(it.season, it.number)) }
                    }.getOrElse { fallo.set(true); notes += "TMDB: ${why(it)}"; emptyList() }
                }
                parts.map { part -> async { partEpisodes(p, part, parts.size > 1, key, tv, tmdbAll, notes, fallo) } }.map { it.await() }
            }
            if (key == null) notes += "TMDB: falta tu clave"
            else if (tv == null && p.kind != Kind.MOVIE) notes += "TMDB: no encontré la serie"
            episodeReport[p.id] = notes.distinct().joinToString(" · ")

            val out = ArrayList<Episode>()
            results.forEach { list -> list.forEach { e -> out += e.copy(number = out.size + 1) } }
            val nuevos = traducirEpisodios(out, nombresDe(store.franchise(p.franchiseId)) + p.title)
            // Nunca se pierde lo bueno ya guardado por un error de red: con una fuente caída se completa uno con otro.
            val guardados = if (fallo.get()) store.read { it.episodes(p.id) } else emptyList()
            val final = if (guardados.isNotEmpty()) protegerGuardados(guardados, nuevos) else nuevos
            if (fallo.get()) {
                episodiosConFallo[p.id] = true
                episodeReport[p.id] = (notes.distinct() + ("búsqueda incompleta" + if (guardados.isNotEmpty()) ", se mantuvo lo guardado" else "")).joinToString(" · ")
            } else {
                episodiosConFallo.remove(p.id)
            }
            if (final.isNotEmpty() && final != guardados) store.read { it.saveEpisodes(p.id, final) }
            return final
        } catch (e: Exception) {
            throw report(e)
        }
    }

    private suspend fun partEpisodes(
        p: Production, part: Part, isSplit: Boolean, key: String?, tvId: Int?,
        tmdbAllD: kotlinx.coroutines.Deferred<List<EpSource>>, notes: MutableCollection<String>,
        fallo: java.util.concurrent.atomic.AtomicBoolean,
    ): List<Episode> = kotlinx.coroutines.coroutineScope {
        val partKey = if (isSplit) part.anilistId else 0
        val limit = part.episodes
        val tag = if (isSplit) " (parte ${p.parts.indexOf(part) + 1})" else ""
        fun List<EpSource>.cut() = if (limit != null) filter { it.number <= limit } else this
        // Una parte que todavía no empezó no muestra una lista de «por confirmar»: se avisa cuándo sale.
        val index = p.parts.indexOf(part)
        val today = java.time.LocalDate.now().toString()
        if (isSplit && index > 0 && (part.startDate ?: "9999").let { (if (it.length == 7) "$it-01" else it) > today }) {
            notes += "Parte ${index + 1}: se estrena ${part.season?.let { "en $it" } ?: "más adelante"}"
            return@coroutineScope emptyList()
        }

        // Todas las fuentes de esta parte a la vez; cada una puede fallar sola sin tirar las demás.
        val t0 = System.currentTimeMillis()
        fun took(name: String, n: Int) = android.util.Log.d("AnimeTracker", "episodios $name$tag: $n en ${System.currentTimeMillis() - t0} ms")
        val kitsuD = async {
            if (part.anilistId == 0) return@async emptyList<EpSource>()
            intentar {
                val id = kitsuIdFor(p, part, partKey) ?: return@intentar emptyList<EpSource>().also { notes += "Kitsu$tag: no está" }
                Kitsu.episodes(id, limit ?: 200).map { EpSource(it.number, it.title, it.synopsis, it.thumb, it.airDate) }
            }.getOrElse { fallo.set(true); notes += "Kitsu$tag: ${why(it)}"; emptyList() }.cut().also { took("Kitsu", it.size) }
        }
        val datesD = async {
            if (part.anilistId == 0) emptyMap() else intentar { AniList.airingDates(part.anilistId) }.getOrElse { fallo.set(true); emptyMap() }
        }
        val jikanD = async {
            if (!prefs.jikanEnabled) return@async emptyList<EpSource>()
            val mal = store.read { it.externalId(p.id, "mal", partKey) }?.toIntOrNull()
                ?: return@async emptyList<EpSource>().also { notes += "MyAnimeList$tag: sin ID" }
            intentar { Jikan.episodes(mal).map { EpSource(it.number, it.title, "", it.image, it.airDate) } }
                .getOrElse { fallo.set(true); notes += "MyAnimeList$tag: ${why(it)}"; emptyList() }.also { took("MyAnimeList", it.size) }
        }
        // TMDB recortado a esta parte por fecha de estreno (sirve aunque la base no tenga fechas).
        val tmdbPartD = async {
            if (key == null || tvId == null) return@async emptyList<EpSource>()
            tmdbAllD.await()
            intentar {
                byAirDate(key, tvId, listOf(part), p)
            }.getOrElse { fallo.set(true); emptyList() }.also { took("TMDB", it.size) }
        }

        val dates = datesD.await()
        fun List<EpSource>.dated() = map { e -> if (e.airDate == null) dates[e.number]?.let { e.copy(airDate = it) } ?: e else e }
        val kitsu = kitsuD.await().dated()
        val tmdbPart = tmdbPartD.await()
        // MyAnimeList es respaldo: si ya hay base de Kitsu o TMDB, no se lo espera más de 2,5 s.
        val jikan = if (kitsu.isEmpty() && tmdbPart.isEmpty()) jikanD.await()
            else kotlinx.coroutines.withTimeoutOrNull(2_500) { jikanD.await() } ?: emptyList<EpSource>().also {
                jikanD.cancel(); fallo.set(true); notes += "MyAnimeList$tag: tardó demasiado, se omitió"
            }
        val tmdbAll = tmdbAllD.await()
        took("total", 0)

        fun count(name: String, list: List<EpSource>) {
            if (list.isEmpty()) return
            val titled = list.count { it.title.isNotBlank() }
            notes += "$name$tag: " + if (titled == 0) "${list.size} sin título" else "$titled con título"
        }
        count("Kitsu", kitsu); count("MyAnimeList", jikan)
        if (key != null && tvId != null) {
            if (tmdbPart.isEmpty()) notes += "TMDB$tag: no ubicó estas fechas" else count("TMDB", tmdbPart)
        }

        // La base manda la cantidad: Kitsu; si no hay, TMDB de esta parte; si no, MyAnimeList.
        val (baseName, base) = when {
            kitsu.isNotEmpty() -> "Kitsu" to kitsu
            tmdbPart.isNotEmpty() -> "TMDB" to tmdbPart
            jikan.isNotEmpty() -> "MyAnimeList" to jikan.cut().dated()
            else -> null to emptyList()
        }
        if (baseName != null && base.isNotEmpty()) {
            val layers = buildList {
                if (baseName != "TMDB") {
                    add(Layer("TMDB", tmdbAll, MatchBy.DATE))
                    if (tmdbPart.isNotEmpty() && tmdbPart.size <= base.size) add(Layer("TMDB", tmdbPart, MatchBy.ORDER))
                }
                if (baseName != "MyAnimeList" && jikan.isNotEmpty()) {
                    add(Layer("MyAnimeList", EpisodeComposer.alignNumbers(jikan, base), MatchBy.NUMBER))
                }
            }
            val composed = EpisodeComposer.compose(base, baseName, layers)
            // Sinopsis de la temporada en español, de la temporada de TMDB donde cayeron los episodios.
            if (tvId != null && (p.synopsis.isBlank() || looksEnglish(p.synopsis))) {
                val firstDate = composed.firstOrNull { it.source.contains("TMDB") }?.airDate
                val cache = showCache[tvId]
                val season = cache?.second?.firstOrNull { it.airDate == firstDate }?.season
                val ov = season?.let { cache?.first?.get(it) }
                if (ov != null) store.write { it.setProductionSynopsis(p.id, ov) }
            }
            return@coroutineScope composed.map { Episode(it.number, it.title, it.synopsis, it.image, it.airDate, it.source, it.minutes) }
        }
        // Último recurso: AniList (títulos de las plataformas).
        if (part.anilistId != 0) {
            val list = intentar { AniList.streamingEpisodes(part.anilistId) }.getOrElse { fallo.set(true); emptyList() }
            if (list.isNotEmpty()) {
                return@coroutineScope list.mapIndexed { i, (title, thumb) ->
                    val clean = title.replace(Regex("^(?i)episode\\s*\\d+\\s*[-:]\\s*"), "")
                    Episode(i + 1, if (Tmdb.isPlaceholder(clean)) "" else clean, "", thumb, dates[i + 1], "AniList")
                }
            }
        }
        emptyList()
    }

    /** ID de Kitsu de una parte: guardado, o buscado y verificado por su mapping a AniList/MAL. */
    private suspend fun kitsuIdFor(p: Production, part: Part, partKey: Int): Int? {
        store.read { it.externalId(p.id, "kitsu", partKey) }?.toIntOrNull()?.let { return it }
        val mal = store.read { it.externalId(p.id, "mal", partKey) }?.toIntOrNull()
        // Primero el mapping directo (una consulta, exacto); la búsqueda por nombre queda de respaldo.
        val direct = Kitsu.idByMapping("anilist/anime", part.anilistId)
            ?: mal?.let { Kitsu.idByMapping("myanimelist/anime", it) }
        if (direct != null) {
            store.read { it.setExternalId(p.id, "kitsu", direct.toString(), "mapping", 1.0, partKey) }
            return direct
        }
        val f = store.franchise(p.franchiseId)
        val titles = listOf(part.title, p.title) + (f?.altTitles?.split(",")?.map { it.trim() }.orEmpty())
        val id = Kitsu.findId(part.anilistId, mal, titles.filter { t -> t.any { it.code < 0x3000 } }) ?: return null
        store.read { it.setExternalId(p.id, "kitsu", id.toString(), "mapping", 1.0, partKey) }
        return id
    }

    private suspend fun byAirDate(key: String, tvId: Int, parts: List<Part>, p: Production): List<EpSource> {
        val (overviews, all) = showCache[tvId] ?: Tmdb.allEpisodes(key, tvId).also { showCache[tvId] = it }
        val dated = all.filter { it.airDate != null }.sortedWith(compareBy({ it.airDate }, { it.season }, { it.number }))
        if (dated.isEmpty()) return emptyList()
        val out = ArrayList<EpSource>()
        var firstSeason: Int? = null
        for (part in parts) {
            val start = part.startDate?.let { if (it.length == 7) "$it-01" else it } ?: return emptyList()
            if (start.length < 10) return emptyList() // solo el año: no alcanza para ubicarla con seguridad
            val from = plusDays(start, -3)
            val candidates = dated.filter { it.airDate!! >= from }
            // El primer episodio tiene que estar cerca del estreno; si no, esta serie de TMDB no es la correcta.
            val first = candidates.firstOrNull() ?: return emptyList()
            if (first.airDate!! > plusDays(start, 21)) return emptyList()
            val chosen = ArrayList<Tmdb.Ep>()
            for (e in candidates) {
                val count = part.episodes
                if (count != null && chosen.size >= count) break
                // Sin total conocido: se corta si hay un salto de más de 45 días (empieza otra temporada).
                if (count == null && chosen.isNotEmpty() && e.airDate!! > plusDays(chosen.last().airDate!!, 45)) break
                chosen += e
            }
            if (firstSeason == null) firstSeason = chosen.firstOrNull()?.season
            EpisodeComposer.enOrden(chosen) { com.mochi.guide.domain.Origen(it.season, it.number) }.forEach { e ->
                out += EpSource(out.size + 1, e.title, e.overview, e.still, e.airDate, e.minutes, com.mochi.guide.domain.Origen(e.season, e.number))
            }
        }
        // Sinopsis en español de la temporada de TMDB, si la de esta producción está en inglés.
        val ov = firstSeason?.let { overviews[it] }
        if (ov != null && (p.synopsis.isBlank() || looksEnglish(p.synopsis))) {
            store.write { it.setProductionSynopsis(p.id, ov) }
        }
        return out
    }

    private fun plusDays(date: String, days: Long): String = runCatching {
        val d = if (date.length == 7) "$date-01" else date
        LocalDate.parse(d).plusDays(days).toString()
    }.getOrDefault(date)

    /** Al abrir la app: «SPY x FAMILY» y «SPY×FAMILY» guardados quedan con una sola forma (sin internet). */
    suspend fun unificarNombres() {
        if (!store.loaded) store.refresh() // al abrir la app todavía no está cargada
        store.franchises.forEach { f ->
            val prods = store.productionsOf(f.id).associate { it.id to it.title }
            val (serie, cambios) = com.mochi.guide.domain.Nombres.unificarGuardado(f.title, prods)
            if (serie != f.title || cambios.isNotEmpty()) {
                store.write { it.renameTitles(f.id, serie.takeIf { s -> s != f.title }, cambios) }
            }
        }
    }

    /** Sinopsis de la franquicia en español: si está en inglés, se traduce en el teléfono y se guarda. */
    suspend fun sinopsisFranquicia(f: Franchise) {
        if (!looksEnglish(f.synopsis)) return
        val es = com.mochi.guide.net.Traductor.aEspanol(f.synopsis, nombresDe(f)) ?: return
        store.write { it.setFranchiseSynopsis(f.id, es) }
    }

    /**
     * Sinopsis de la producción y de sus episodios en español (pedido de Nacho: los títulos quedan como se conocen,
     * la sinopsis siempre en español). Devuelve true si cambio algún episodio guardado.
     */
    suspend fun sinopsisEnEspanol(p: Production): Boolean {
        val nombres = nombresDe(store.franchise(p.franchiseId)) + p.title
        if (looksEnglish(p.synopsis)) {
            com.mochi.guide.net.Traductor.aEspanol(p.synopsis, nombres)?.let { es -> store.write { it.setProductionSynopsis(p.id, es) } }
        }
        val eps = store.read { it.episodes(p.id) }
        if (eps.none { looksEnglish(it.synopsis) }) return false
        val out = traducirEpisodios(eps, nombres)
        store.read { it.saveEpisodes(p.id, out) }
        return true
    }

    /** Solo la sinopsis de la producción (sin episodios), para que se vea en español apenas abrís la temporada. */
    suspend fun sinopsisProduccion(p: Production) {
        if (!looksEnglish(p.synopsis)) return
        val nombres = nombresDe(store.franchise(p.franchiseId)) + p.title
        com.mochi.guide.net.Traductor.aEspanol(p.synopsis, nombres)?.let { es -> store.write { it.setProductionSynopsis(p.id, es) } }
    }

    /** Al abrir una ficha: las sinopsis de todas sus producciones al español, de a una, sin bloquear. */
    suspend fun sinopsisTemporadas(franchiseId: Long) {
        store.productionsOf(franchiseId).filter { looksEnglish(it.synopsis) }.forEach { sinopsisProduccion(it) }
    }

    fun pareceIngles(text: String) = looksEnglish(text)

    /** Títulos de la serie que la traducción no debe tocar (el nombre con que se conoce y los alternativos). */
    private fun nombresDe(f: Franchise?): List<String> =
        if (f == null) emptyList() else listOf(f.title) + f.altTitles.split(", ")

    /**
     * Con alguna fuente caída, lo nuevo no puede empeorar lo guardado. Si trae menos episodios, se queda lo guardado
     * tal cual. Si trae los mismos o más, se usa lo nuevo y cada campo vacío se completa con el guardado del mismo
     * número (solo si las fechas no se contradicen, para no mezclar episodios distintos).
     */
    private fun protegerGuardados(guardados: List<Episode>, nuevos: List<Episode>): List<Episode> {
        if (nuevos.size < guardados.size) return guardados
        val porNumero = guardados.associateBy { it.number }
        return nuevos.map { e ->
            val o = porNumero[e.number]
            if (o == null || (e.airDate != null && o.airDate != null && e.airDate != o.airDate)) e
            else e.copy(
                title = e.title.ifBlank { o.title },
                synopsis = e.synopsis.ifBlank { o.synopsis },
                imageUrl = e.imageUrl ?: o.imageUrl,
                airDate = e.airDate ?: o.airDate,
                source = e.source.ifBlank { o.source },
                minutes = e.minutes ?: o.minutes,
            )
        }
    }

    private suspend fun traducirEpisodios(list: List<Episode>, nombres: List<String>): List<Episode> = list.map { e ->
        if (looksEnglish(e.synopsis)) com.mochi.guide.net.Traductor.aEspanol(e.synopsis, nombres)?.let { e.copy(synopsis = it) } ?: e else e
    }

    private fun looksEnglish(text: String): Boolean {
        val words = text.lowercase().split(Regex("\\W+"))
        return words.count { it in setOf("the", "and", "of", "to", "is", "his", "her", "with", "in", "their", "they", "she") } >= 3
    }

    // ───────────── interno ─────────────

    /**
     * Recorre las relaciones y además busca por nombre: si la fuente no relacionó, por ejemplo, la temporada 1
     * con la 2, se encuentra igual porque comparten el nombre base.
     */
    private suspend fun crawlFull(seeds: List<SourceMedia>, ajenas: MutableMap<Int, SourceMedia>, onProgress: (Int) -> Unit): Map<Int, Franchising.Found> {
        val found = LinkedHashMap(Franchising.crawl(seeds, { AniList.byIds(it) }, onProgress, ajenas))
        val root = Franchising.pickRootFull(found)
        val query = Franchising.baseTitle(root.romaji ?: root.displayTitle).takeIf { it.length >= 3 } ?: return found
        val extra = try { AniList.search(query) } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
        val linked = Franchising.sameSeries(root, extra).filter { it.id !in found && it.id !in ajenas }
        if (linked.isNotEmpty()) {
            val ids = linked.map { it.id }.toSet()
            Franchising.crawl(linked, { AniList.byIds(it) }, onProgress, ajenas).forEach { (id, f) ->
                if (id !in found) found[id] = if (id in ids) f.copy(edgeType = Franchising.TITLE) else f
            }
        }
        return found
    }

    /** Lo que quedó guardado en [fid] y ahora es de otra serie: lo vacío se saca; lo que tiene algo tuyo se muda a su ficha. */
    private suspend fun separar(fid: Long, ajenas: Set<Int>) {
        if (store.productionsOf(fid).none { it.anilistId in ajenas }) return
        copiaAntes()
        store.write { it.soltarAjenas(fid, ajenas) }.forEach { aid ->
            // La anterior pudo llevarse también a esta (Railgun trae Railgun S).
            if (store.productionsOf(fid).any { it.anilistId == aid }) importar(AniList.byIds(listOf(aid)).ifEmpty { return@forEach })
        }
    }

    private suspend fun copiaAntes() = store.read { it.copiaAntesDeSeparar(covers.archivo("antes-de-separar.db")) }

    private suspend fun save(existing: Long?, remote: RemoteFranchise, mundo: List<SourceMedia>, mudarDe: Set<Long> = emptySet()): Long {
        if (mudarDe.isNotEmpty()) copiaAntes()
        val fid = store.write { it.upsertRemote(existing, remote, mudarDe).also { f -> it.ponerNota(MUNDO + f, mundoJson(mundo)) } }
        val f = store.franchise(fid)

        // Portada de la franquicia: solo si no tiene una (la que elegiste a mano se respeta).
        if (f?.coverPath == null && remote.coverUrl != null) {
            progress = "Bajando la portada…"
            runCatching { Http.download(remote.coverUrl) }.getOrNull()?.let { bytes ->
                covers.saveRemoteCover(bytes, "f$fid", Franchising.parseColor(remote.coverColor))?.let { r ->
                    store.write { it.setCover(fid, r.path, r.tint, r.titleColor) }
                }
            }
        }
        store.refresh()
        // Lo demás (portada de cada temporada, logo y sinopsis de TMDB) en segundo plano: la ficha ya se puede abrir con
        // su portada y sus datos, y lo que falta va apareciendo solo (antes había que esperar todo junto).
        fondo.launch { fondoLock.withLock { completar(fid, remote) } }
        return fid
    }

    /**
     * Al abrir una ficha: baja las portadas que falten de sus temporadas, películas y OVAs (una sola consulta a AniList
     * para pedir las direcciones). Se guardan en WebP chico. Corre en segundo plano y va apareciendo solo.
     */
    fun portadasDeFicha(franchiseId: Long) {
        fondo.launch { fondoLock.withLock { portadasFaltantes(store.productionsOf(franchiseId)) } }
    }

    /**
     * Tope de espacio (la vara es la TV-Box): si las imágenes guardadas pasan de [limite], se borran portadas bajadas de
     * temporadas que NO están en tu biblioteca, empezando por las series que tocaste hace más tiempo, hasta quedar en
     * el 80 %. Se vuelven a bajar solas al abrir esa ficha. Nunca toca lo que seguís ni las portadas elegidas a mano.
     */
    suspend fun recortarPortadas(limite: Long = 150L * 1024 * 1024): Int {
        var usado = covers.espacio().first
        if (usado <= limite) return 0
        val actividad = store.productions.groupBy { it.franchiseId }
            .mapValues { (_, ps) -> ps.maxOfOrNull { it.tracking?.updatedAt ?: 0L } ?: 0L }
        val candidatas = store.productions.filter { p ->
            val a = p.anilistId
            p.tracking == null && p.coverPath != null && a != null && a.toLong() != p.id &&
                java.io.File(p.coverPath).name.startsWith("p$a-")
        }.sortedBy { actividad[it.franchiseId] ?: 0L }
        var borradas = 0
        for (p in candidatas) {
            if (usado <= limite * 8 / 10) break
            val f = java.io.File(p.coverPath!!)
            usado -= f.length()
            f.delete()
            store.write { it.setProductionCover(p.id, null, p.tint) }
            borradas++
        }
        if (borradas > 0) store.refresh()
        return borradas
    }

    /** Una vez al día: portadas que falten de lo que está en tu biblioteca. */
    fun portadasBiblioteca() {
        fondo.launch { fondoLock.withLock { portadasFaltantes(store.productions.filter { it.tracking != null }) } }
    }

    private suspend fun portadasFaltantes(prods: List<Production>) {
        val faltan = prods.filter { it.coverPath == null && it.anilistId != null }.mapNotNull { it.anilistId }.distinct()
        if (faltan.isEmpty()) return
        var cambio = false
        faltan.chunked(50).forEach { lote ->
            val medios = intentar { AniList.byIds(lote) }.getOrDefault(emptyList())
            medios.filter { it.coverUrl != null }.forEach { m ->
                runCatching { Http.download(m.coverUrl!!) }.getOrNull()?.let { bytes ->
                    covers.saveRemoteCover(bytes, "p${m.id}", Franchising.parseColor(m.coverColor))?.let { r ->
                        store.read { it.setRemoteProductionCover(m.id, r.path, r.tint) }
                        cambio = true
                    }
                }
            }
        }
        if (cambio) store.refresh()
    }

    /** Segundo plano, de a una franquicia por vez (no satura la red de la tele ni las cuotas de las fuentes). */
    private val fondo = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val fondoLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun completar(fid: Long, remote: RemoteFranchise) {
        // Portadas solo de lo que está en tu biblioteca (lo que se ve en Inicio y Biblioteca); las demás temporadas,
        // películas y OVAs se bajan recién cuando abrís la ficha (portadasDeFicha). Antes bajaba todas: Dragon Ball son
        // ~50 portadas. Se espera un momento: la importación de un respaldo marca el seguimiento justo después.
        kotlinx.coroutines.delay(1500)
        val missing = store.productionsOf(fid).filter { it.coverPath == null && it.anilistId != null && it.tracking != null }
            .map { it.anilistId!! }.toSet()
        val toFetch = remote.productions.filter { it.anilistId in missing && it.coverUrl != null }
        toFetch.forEach { p ->
            runCatching { Http.download(p.coverUrl!!) }.getOrNull()?.let { bytes ->
                covers.saveRemoteCover(bytes, "p${p.anilistId}", Franchising.parseColor(p.coverColor))?.let { r ->
                    store.read { it.setRemoteProductionCover(p.anilistId, r.path, r.tint) }
                }
            }
        }
        if (toFetch.isNotEmpty()) store.refresh()
        // TMDB (opcional): logo y sinopsis en español.
        val key = secrets.get(Secrets.TMDB)
        val now = store.franchise(fid)
        if (key != null && now != null && (now.logoPath == null || now.synopsis == remote.synopsis)) {
            try {
                extras(key, fid, remote.searchTitles, remote.year, remote.isMovie, englishSynopsis = remote.synopsis)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                runCatching { report(e) } // sin logo no se corta nada
            }
            store.refresh()
        }
    }

    /** true si agregó un logo. */
    private suspend fun extras(
        key: String, fid: Long, titles: List<String>, year: Int?, isMovie: Boolean, englishSynopsis: String? = null,
    ): Boolean {
        val ex = Tmdb.extras(key, titles, year, isMovie) ?: return false
        store.read { it.setTmdbId(fid, ex.id) }
        val f = store.franchise(fid) ?: return false
        var added = false
        if (f.logoPath == null && ex.logoUrl != null) {
            val bytes = Http.download(ex.logoUrl)
            covers.saveRemoteLogo(bytes, "f$fid")?.let { path ->
                store.write { it.setLogo(fid, path) }
                added = true
            }
        }
        // La sinopsis en español reemplaza solo a la de AniList (en inglés) o a una vacía, nunca a la tuya.
        if (ex.overview != null && (f.synopsis.isBlank() || f.synopsis == englishSynopsis)) {
            store.write { it.setFranchiseSynopsis(fid, ex.overview) }
        }
        return added
    }

    /**
     * Títulos para buscar en TMDB. Primero sin aclaraciones de AniList al final («JoJo's Bizarre Adventure (TV)» →
     * «JoJo's Bizarre Adventure»): con ellas TMDB no encuentra nada.
     */
    private fun titlesFor(f: Franchise): List<String> {
        val raw = (listOf(f.title) + f.altTitles.split(",").map { it.trim() }).filter { it.isNotBlank() && it.any { c -> c.code < 0x3000 } }
        val clean = raw.map { it.replace(Regex("\\s*\\((TV|ONA|OVA|\\d{4})\\)\\s*$", RegexOption.IGNORE_CASE), "") }.filter { it.length >= 2 }
        return (clean + raw).distinct().take(4)
    }

    private fun yearFor(f: Franchise): Int? =
        store.productionsOf(f.id).firstOrNull { it.anilistId == f.anilistId }?.startDate?.take(4)?.toIntOrNull()

    private fun isMovie(f: Franchise): Boolean =
        store.productionsOf(f.id).firstOrNull { it.anilistId == f.anilistId }?.kind == Kind.MOVIE

    /** Motivo corto para mostrar en «Fuentes: …»: nunca direcciones, puertos ni textos técnicos. */
    private fun why(e: Throwable): String = when (e) {
        is SourceException -> e.message ?: "error de la fuente"
        is java.net.SocketTimeoutException -> "no respondió a tiempo"
        is java.io.IOException -> "sin conexión"
        else -> "error inesperado"
    }

    private fun report(e: Exception): Exception {
        if (e is kotlinx.coroutines.CancellationException) return e
        val msg = when (e) {
            // Mensajes simples, sin nombres técnicos (los ve Nacho en avisos y ventanas).
            is SourceException -> com.mochi.guide.domain.Mensajes.amable(e.message)
            is IOException -> "Parece que no hay conexión 📡 Prueba de nuevo en un ratito."
            else -> "Algo salió mal 😵 Prueba de nuevo."
        }
        return SourceException(msg)
    }
}
