package com.mochi.guide.net

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.mochi.guide.domain.SourceMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Error de una fuente, con un mensaje para mostrar (nunca incluye claves). */
class SourceException(message: String) : IOException(message)

/** HTTP mínimo con HttpURLConnection: sin librerías extra. */
object Http {
    private const val AGENT = "AnimeTracker/1.0 (app personal, Android)"

    suspend fun request(
        url: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 20_000,
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = minOf(15_000, timeoutMs)
            c.readTimeout = timeoutMs
            c.setRequestProperty("User-Agent", AGENT)
            c.setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (code == 429) {
                val wait = c.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L
                throw RateLimited(wait)
            }
            code to text
        } finally {
            c.disconnect()
        }
    }

    suspend fun download(url: String): ByteArray = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", AGENT)
            if (c.responseCode !in 200..299) throw SourceException("No se pudo bajar una imagen (${c.responseCode})")
            c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    class RateLimited(val seconds: Long) : IOException("Límite de consultas")
}

/**
 * AniList (GraphQL, sin clave). Fuente principal de catálogo, relaciones, portadas y próximas emisiones.
 * Mientras su API esté limitada a 30 consultas por minuto, acá no se pasa de 25.
 * Solo se mandan búsquedas e IDs: nunca datos de tu seguimiento.
 */
object AniList {
    private const val URL_API = "https://graphql.anilist.co"
    private const val PER_MINUTE = 25
    private val lock = Mutex()
    private val recent = ArrayDeque<Long>()

    private const val FIELDS = """
        id idMal averageScore format episodes duration status season seasonYear isAdult type
        title { romaji english native } synonyms
        startDate { year month day }
        coverImage { extraLarge large color }
        description(asHtml: false) genres
        nextAiringEpisode { airingAt episode }
        countryOfOrigin popularity externalLinks { site type }
        relations { edges { relationType(version: 2) node { id type } } }
    """

    /** Campos livianos para el calendario (sin relaciones ni sinopsis: son cientos de obras). */
    private const val CAL_FIELDS = """
        id idMal averageScore format episodes duration status season seasonYear isAdult type
        title { romaji english native }
        startDate { year month day }
        coverImage { large color }
        nextAiringEpisode { airingAt episode }
        countryOfOrigin popularity externalLinks { site type }
    """

    private suspend fun throttle() = lock.withLock {
        while (true) {
            val now = System.currentTimeMillis()
            while (recent.isNotEmpty() && now - recent.first() > 60_000) recent.removeFirst()
            if (recent.size < PER_MINUTE) {
                recent.addLast(now)
                return@withLock
            }
            delay(60_000 - (now - recent.first()) + 250)
        }
    }

    private suspend fun query(q: String, vars: JSONObject): JSONObject {
        val body = JSONObject().put("query", q).put("variables", vars).toString()
        var attempt = 0
        while (true) {
            throttle()
            try {
                val (code, text) = Http.request(URL_API, body)
                if (code !in 200..299) throw SourceException("AniList respondió $code")
                val json = JSONObject(text)
                json.optJSONArray("errors")?.let { errs ->
                    if (json.isNull("data")) throw SourceException("AniList: " + (errs.optJSONObject(0)?.optString("message") ?: "error"))
                }
                return json.getJSONObject("data")
            } catch (e: Http.RateLimited) {
                if (++attempt > 1) throw SourceException("AniList está limitando las consultas; prueba en un minuto")
                delay(e.seconds.coerceIn(1, 65) * 1000)
            }
        }
    }

    /** ¿Responde? Una consulta mínima, aparte de la fila de las demás para no esperar. Lanza el motivo si no. */
    suspend fun probar() {
        val (code, text) = Http.request(URL_API, JSONObject().put("query", "{ Media(id: 1, type: ANIME) { id } }").toString(), timeoutMs = 10_000)
        if (code !in 200..299 || JSONObject(text).isNull("data")) throw SourceException("Error $code")
    }

    suspend fun search(text: String): List<SourceMedia> {
        val q = "query (\$s: String) { Page(perPage: 50) { media(search: \$s, type: ANIME, isAdult: false, sort: SEARCH_MATCH) { $FIELDS } } }"
        return parsePage(query(q, JSONObject().put("s", text)))
    }

    suspend fun season(season: String, year: Int): List<SourceMedia> {
        val q = "query (\$season: MediaSeason, \$year: Int) { Page(perPage: 30) { media(season: \$season, seasonYear: \$year, type: ANIME, isAdult: false, sort: POPULARITY_DESC) { $FIELDS } } }"
        return parsePage(query(q, JSONObject().put("season", season).put("year", year)))
    }

    /** Todo lo de una temporada (hasta [maxPages] páginas de 50, de más a menos popular). */
    suspend fun seasonAll(season: String, year: Int, maxPages: Int = 6): List<SourceMedia> {
        val q = "query (\$season: MediaSeason, \$year: Int, \$page: Int) { Page(page: \$page, perPage: 50) { pageInfo { hasNextPage } " +
            "media(season: \$season, seasonYear: \$year, type: ANIME, isAdult: false, sort: POPULARITY_DESC) { $CAL_FIELDS } } }"
        val out = ArrayList<SourceMedia>()
        for (page in 1..maxPages) {
            val data = query(q, JSONObject().put("season", season).put("year", year).put("page", page))
            out += parsePage(data)
            if (data.optJSONObject("Page")?.optJSONObject("pageInfo")?.optBoolean("hasNextPage") != true) break
        }
        return out.distinctBy { it.id }
    }

    /** Una emisión programada: episodio [episode] de [media] a las [airingAt] (segundos Unix). */
    data class Airing(val airingAt: Long, val episode: Int, val media: SourceMedia)

    /** Todos los episodios que se emiten entre [from] y [to] (segundos Unix), en orden de hora. */
    suspend fun airingBetween(from: Long, to: Long, maxPages: Int = 10): List<Airing> {
        val q = "query (\$from: Int, \$to: Int, \$page: Int) { Page(page: \$page, perPage: 50) { pageInfo { hasNextPage } " +
            "airingSchedules(airingAt_greater: \$from, airingAt_lesser: \$to, sort: TIME) { airingAt episode media { $CAL_FIELDS } } } }"
        val out = ArrayList<Airing>()
        for (page in 1..maxPages) {
            val data = query(q, JSONObject().put("from", from).put("to", to).put("page", page))
            val arr = data.optJSONObject("Page")?.optJSONArray("airingSchedules")
            for (i in 0 until (arr?.length() ?: 0)) {
                val a = arr!!.optJSONObject(i) ?: continue
                val (m, adult) = parse(a.optJSONObject("media") ?: continue)
                if (!adult) out += Airing(a.optLong("airingAt"), a.optInt("episode"), m)
            }
            if (data.optJSONObject("Page")?.optJSONObject("pageInfo")?.optBoolean("hasNextPage") != true) break
        }
        return out
    }

    suspend fun byIds(ids: List<Int>): List<SourceMedia> {
        if (ids.isEmpty()) return emptyList()
        val out = ArrayList<SourceMedia>()
        ids.chunked(50).forEach { chunk ->
            val q = "query (\$ids: [Int]) { Page(perPage: 50) { media(id_in: \$ids) { $FIELDS } } }"
            out += parsePage(query(q, JSONObject().put("ids", JSONArray(chunk))))
        }
        return out
    }

    /** La obra con ese número de MyAnimeList; null si AniList no la tiene. */
    suspend fun byMal(mal: Int): SourceMedia? {
        val q = "query (\$mal: Int) { Page(perPage: 1) { media(idMal: \$mal, type: ANIME) { $FIELDS } } }"
        return parsePage(query(q, JSONObject().put("mal", mal))).firstOrNull()
    }

    /** Recomendaciones de la comunidad de AniList para cada obra pedida (id → recomendadas, mejor valoradas primero). */
    suspend fun recommendations(ids: List<Int>): Map<Int, List<SourceMedia>> {
        if (ids.isEmpty()) return emptyMap()
        val q = "query (\$ids: [Int]) { Page(perPage: 10) { media(id_in: \$ids) { id recommendations(sort: RATING_DESC, perPage: 8) { nodes { mediaRecommendation { $FIELDS } } } } } }"
        val arr = query(q, JSONObject().put("ids", JSONArray(ids.take(10)))).optJSONObject("Page")?.optJSONArray("media") ?: return emptyMap()
        val out = LinkedHashMap<Int, List<SourceMedia>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val nodes = o.optJSONObject("recommendations")?.optJSONArray("nodes") ?: continue
            out[o.optInt("id")] = (0 until nodes.length()).mapNotNull { j ->
                nodes.optJSONObject(j)?.optJSONObject("mediaRecommendation")?.let(::parse)
            }.filter { !it.second && it.first.isAnime }.map { it.first }
        }
        return out
    }

    /** Episodios que AniList conoce por las plataformas (título y miniatura; sin sinopsis). */
    /** Fecha de emisión en Japón de cada episodio (número → AAAA-MM-DD), del calendario de AniList. */
    /** Imagen panorámica (banner) de una obra; null si AniList no tiene. */
    suspend fun banner(id: Int): String? {
        val q = "query (\$id: Int) { Media(id: \$id) { bannerImage } }"
        return query(q, JSONObject().put("id", id)).optJSONObject("Media")?.str("bannerImage")
    }

    suspend fun airingDates(id: Int): Map<Int, String> {
        val q = "query (\$id: Int) { Media(id: \$id) { airingSchedule(perPage: 50) { nodes { episode airingAt } } } }"
        val arr = query(q, JSONObject().put("id", id)).optJSONObject("Media")?.optJSONObject("airingSchedule")
            ?.optJSONArray("nodes") ?: return emptyMap()
        val tokyo = java.time.ZoneId.of("Asia/Tokyo")
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
            val n = o.optInt("episode", -1)
            val at = o.optLong("airingAt", 0)
            if (n <= 0 || at <= 0) null else n to java.time.Instant.ofEpochSecond(at).atZone(tokyo).toLocalDate().toString()
        }.toMap()
    }

    suspend fun streamingEpisodes(id: Int): List<Pair<String, String?>> {
        val q = "query (\$id: Int) { Media(id: \$id) { streamingEpisodes { title thumbnail } } }"
        val arr = query(q, JSONObject().put("id", id)).optJSONObject("Media")?.optJSONArray("streamingEpisodes") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { o -> (o.str("title") ?: return@let null) to o.str("thumbnail") }
        }
    }

    private fun parsePage(data: JSONObject): List<SourceMedia> {
        val arr = data.optJSONObject("Page")?.optJSONArray("media") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::parse) }
            .filter { !it.second }.map { it.first }
    }

    /** (obra, esAdulta) */
    private fun parse(o: JSONObject): Pair<SourceMedia, Boolean> {
        val title = o.optJSONObject("title")
        val start = o.optJSONObject("startDate")
        val cover = o.optJSONObject("coverImage")
        val next = o.optJSONObject("nextAiringEpisode")
        val edges = o.optJSONObject("relations")?.optJSONArray("edges")
        val m = SourceMedia(
            id = o.getInt("id"),
            romaji = title?.str("romaji"),
            english = title?.str("english"),
            native = title?.str("native"),
            synonyms = o.optJSONArray("synonyms").strings(),
            format = o.str("format"),
            episodes = o.int("episodes"),
            duration = o.int("duration"),
            malId = o.int("idMal"),
            score = o.int("averageScore"),
            country = o.str("countryOfOrigin"),
            popularity = o.int("popularity"),
            sites = o.optJSONArray("externalLinks").let { arr ->
                (0 until (arr?.length() ?: 0)).mapNotNull { i -> arr!!.optJSONObject(i)?.takeIf { it.optString("type") == "STREAMING" }?.optString("site") }
            },
            status = o.str("status"),
            season = o.str("season"),
            seasonYear = o.int("seasonYear"),
            startYear = start?.int("year"),
            startMonth = start?.int("month"),
            startDay = start?.int("day"),
            coverUrl = cover?.str("extraLarge") ?: cover?.str("large"),
            coverColor = cover?.str("color"),
            description = o.str("description"),
            genres = o.optJSONArray("genres").strings(),
            nextAiringAt = next?.optLong("airingAt")?.takeIf { it > 0 },
            nextEpisode = next?.int("episode"),
            isAnime = o.str("type") != "MANGA",
            edges = (0 until (edges?.length() ?: 0)).mapNotNull { i ->
                val e = edges!!.optJSONObject(i) ?: return@mapNotNull null
                val node = e.optJSONObject("node") ?: return@mapNotNull null
                SourceMedia.Edge(e.optString("relationType"), node.optInt("id"), node.optString("type") == "ANIME")
            },
        )
        return m to o.optBoolean("isAdult", false)
    }
}

/**
 * TMDB (opcional, con tu clave): logo del título con su tipografía y sinopsis en español.
 * La clave puede ser la «API Key» (v3) o el «API Read Access Token» (v4). Nunca se registra.
 */
object Tmdb {
    private const val API = "https://api.themoviedb.org/3"
    private const val IMG = "https://image.tmdb.org/t/p/w500"

    data class Extras(val id: Int, val logoUrl: String?, val overview: String?)

    data class Ep(val season: Int, val number: Int, val title: String, val overview: String, val still: String?, val airDate: String?, val minutes: Int? = null)

    private fun bearer(key: String) = key.length > 40

    private suspend fun get(key: String, path: String, params: Map<String, String>): JSONObject? {
        val q = params.toMutableMap()
        if (!bearer(key)) q["api_key"] = key
        val url = API + path + "?" + q.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" }
        val headers = if (bearer(key)) mapOf("Authorization" to "Bearer $key") else emptyMap()
        val (code, text) = Http.request(url, headers = headers)
        if (code == 401) throw SourceException("TMDB rechazó la clave")
        if (code !in 200..299) return null
        return JSONObject(text)
    }

    /** ¿Responde y acepta la clave? Lanza el motivo si no. */
    suspend fun probar(key: String) {
        get(key, "/configuration", emptyMap()) ?: throw SourceException("Error")
    }

    /** Busca la obra (preferentemente japonesa) y devuelve su logo y sinopsis en español, si hay. */
    suspend fun extras(key: String, titles: List<String>, year: Int?, isMovie: Boolean): Extras? {
        val type = if (isMovie) "movie" else "tv"
        var id: Int? = null
        for (t in titles) {
            val params = mutableMapOf("query" to t, "include_adult" to "false")
            if (year != null) params[if (isMovie) "primary_release_year" else "first_air_date_year"] = year.toString()
            var results = get(key, "/search/$type", params)?.optJSONArray("results")
            if ((results == null || results.length() == 0) && year != null) {
                params.remove(if (isMovie) "primary_release_year" else "first_air_date_year")
                results = get(key, "/search/$type", params)?.optJSONArray("results")
            }
            val r = results
            if (r != null && r.length() > 0) {
                val list = (0 until r.length()).mapNotNull { r.optJSONObject(it) }
                id = (list.firstOrNull { it.optString("original_language") == "ja" } ?: list.first()).optInt("id")
                break
            }
        }
        val found = id ?: return null
        val images = get(key, "/$type/$found/images", mapOf("include_image_language" to "es,en,ja,null"))
        val logos = images?.optJSONArray("logos")
        val logo = (0 until (logos?.length() ?: 0)).mapNotNull { logos!!.optJSONObject(it) }
            .filter { !it.optString("file_path").endsWith(".svg") }
            .sortedWith(compareBy({ langRank(it.optString("iso_639_1")) }, { -it.optDouble("vote_average", 0.0) }))
            .firstOrNull()?.optString("file_path")
        var overview: String? = null
        for (lang in listOf("es-CL", "es-MX", "es-ES")) {
            overview = get(key, "/$type/$found", mapOf("language" to lang))?.optString("overview")?.takeIf { it.isNotBlank() }
            if (overview != null) break
        }
        return Extras(found, logo?.let { IMG + it }, overview)
    }

    /** Resultados de una búsqueda con su imagen horizontal (16:9). Los nombres vienen en inglés y en su idioma. */
    suspend fun horizontales(key: String, titulo: String, pelicula: Boolean): List<com.mochi.guide.domain.Horizontal.Candidata> {
        val r = get(key, "/search/${if (pelicula) "movie" else "tv"}", mapOf("query" to titulo, "include_adult" to "false"))
            ?.optJSONArray("results") ?: return emptyList()
        return (0 until r.length()).mapNotNull { r.optJSONObject(it) }.map { o ->
            val generos = o.optJSONArray("genre_ids")
            com.mochi.guide.domain.Horizontal.Candidata(
                nombres = listOf("name", "original_name", "title", "original_title").map { o.optString(it) }.filter { it.isNotBlank() },
                anio = o.optString(if (pelicula) "release_date" else "first_air_date").take(4).toIntOrNull(),
                animacion = (0 until (generos?.length() ?: 0)).any { generos!!.optInt(it) == 16 },
                imagen = o.optString("backdrop_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w1280$it" },
            )
        }
    }

    /** Temporadas de una serie: (número, fecha de estreno «aaaa-mm-dd»). Sin la temporada 0 (especiales). */
    suspend fun seasons(key: String, tvId: Int): List<Pair<Int, String?>> {
        val arr = get(key, "/tv/$tvId", mapOf("language" to "es-MX"))?.optJSONArray("seasons") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { it.optInt("season_number") to it.optString("air_date").takeIf { d -> d.length >= 4 } }
            .filter { it.first > 0 }
    }

    /** Títulos de relleno que TMDB pone a episodios sin título real («Episode 59», «Episodio 3», «第3話»). */
    private val PLACEHOLDER = Regex("(?i)^\\s*((episodio|episode|ep\\.?)\\s*\\d+|第\\d+話)\\s*$")

    fun isPlaceholder(title: String) = title.isBlank() || PLACEHOLDER.matches(title)

    /** Episodios de una temporada: español (México) y, lo que falte, en inglés. Sin títulos de relleno. */
    suspend fun seasonEpisodes(key: String, tvId: Int, season: Int): Pair<String?, List<Ep>> {
        // Los dos idiomas a la vez.
        val (es, en) = kotlinx.coroutines.coroutineScope {
            val a = async { get(key, "/tv/$tvId/season/$season", mapOf("language" to "es-MX")) }
            val b = async { get(key, "/tv/$tvId/season/$season", mapOf("language" to "en-US")) }
            a.await() to b.await()
        }
        val base = (es ?: en)?.optJSONArray("episodes") ?: return null to emptyList()
        fun byNumber(page: JSONObject?): Map<Int, JSONObject> {
            val arr = page?.optJSONArray("episodes") ?: return emptyMap()
            return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.associateBy { it.optInt("episode_number") }
        }
        val esMap = byNumber(es)
        val enMap = byNumber(en)
        val eps = (0 until base.length()).mapNotNull { i ->
            val e = base.optJSONObject(i) ?: return@mapNotNull null
            val n = e.optInt("episode_number")
            val titleEs = esMap[n]?.optString("name").orEmpty()
            val titleEn = enMap[n]?.optString("name").orEmpty()
            Ep(
                season = season,
                number = n,
                title = when {
                    !isPlaceholder(titleEs) -> titleEs
                    !isPlaceholder(titleEn) -> titleEn
                    else -> ""
                },
                overview = esMap[n]?.optString("overview")?.takeIf { it.isNotBlank() } ?: enMap[n]?.optString("overview").orEmpty(),
                still = e.optString("still_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w300$it" },
                airDate = e.optString("air_date").takeIf { it.length >= 10 },
                minutes = e.optInt("runtime").takeIf { it > 0 },
            )
        }
        val overview = es?.optString("overview")?.takeIf { it.isNotBlank() }
        return overview to eps
    }

    /** Todos los episodios de la serie (todas las temporadas menos la 0 de especiales), con la sinopsis de cada temporada. */
    suspend fun allEpisodes(key: String, tvId: Int): Pair<Map<Int, String>, List<Ep>> {
        val overviews = HashMap<Int, String>()
        val out = ArrayList<Ep>()
        // Todas las temporadas a la vez (de a 4, para no saturar).
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        val results = kotlinx.coroutines.coroutineScope {
            seasons(key, tvId).map { (n, _) -> async { gate.withPermit { n to seasonEpisodes(key, tvId, n) } } }.map { it.await() }
        }
        for ((n, r) in results.sortedBy { it.first }) {
            r.first?.let { overviews[n] = it }
            out += r.second
        }
        return overviews to out
    }

    data class Provider(val name: String, val logoUrl: String?, val type: String)
    data class WhereToWatch(val providers: List<Provider>, val link: String?)

    /**
     * Dónde ver en un país (por defecto Chile). Datos de JustWatch a través de TMDB: suscripción, gratis con
     * anuncios, compra o arriendo. Lista vacía = no figura disponible en ese país.
     */
    suspend fun watchProviders(key: String, id: Int, isMovie: Boolean, country: String = "CL"): WhereToWatch? {
        val type = if (isMovie) "movie" else "tv"
        val res = get(key, "/$type/$id/watch/providers", emptyMap())?.optJSONObject("results") ?: return null
        val c = res.optJSONObject(country) ?: return WhereToWatch(emptyList(), null)
        val list = ArrayList<Provider>()
        val seen = HashSet<String>()
        for ((field, label) in listOf("flatrate" to "Suscripción", "free" to "Gratis", "ads" to "Gratis con anuncios", "rent" to "Arriendo", "buy" to "Compra")) {
            val arr = c.optJSONArray(field) ?: continue
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val name = p.optString("provider_name")
                if (name.isBlank() || !seen.add(name)) continue
                list += Provider(name, p.optString("logo_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w92$it" }, label)
            }
        }
        return WhereToWatch(list, c.optString("link").takeIf { it.startsWith("http") })
    }

    private fun langRank(l: String) = when (l) { "es" -> 0; "en" -> 1; "null", "" -> 2; else -> 3 }
}

/** Claves de servicios, guardadas SOLO en el teléfono y cifradas con una llave del almacén de Android. */
class Secrets private constructor(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("secretos", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return g.generateKey()
    }

    @Synchronized
    fun put(name: String, value: String?): Boolean {
        if (value.isNullOrBlank()) { prefs.edit().remove(name).apply(); return true }
        return runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key())
            val ct = c.doFinal(value.trim().toByteArray(Charsets.UTF_8))
            prefs.edit().putString(name, Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)).apply()
        }.isSuccess
    }

    /** La clave guardada en este aparato o, si no hay, la que viene incluida en la app (secreto de GitHub). */
    fun get(name: String): String? = guardada(name) ?: incluida(name)

    @Synchronized
    private fun guardada(name: String): String? {
        val s = prefs.getString(name, null) ?: return null
        return runCatching {
            val k = s.indexOf(':')
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(s.substring(0, k), Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(s.substring(k + 1), Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
    }

    fun has(name: String) = prefs.contains(name) || incluida(name) != null

    /** true si la clave la cargaste vos en este aparato (la incluida no se puede borrar). */
    fun propia(name: String) = prefs.contains(name)

    fun incluida(name: String): String? = when (name) {
        TMDB -> com.mochi.nucleo.BuildConfig.TMDB_KEY
        MAL -> com.mochi.nucleo.BuildConfig.MAL_CLIENT_ID
        else -> ""
    }.takeIf { it.isNotBlank() }

    companion object {
        const val TMDB = "tmdb_key"
        const val MAL = "mal_client_id"
        private const val ALIAS = "anime_tracker_secrets"

        @Volatile private var unica: Secrets? = null
        /** La caja única de claves de la app (una sola instancia: @Synchronized protege por instancia). */
        @JvmStatic fun de(context: Context): Secrets = unica ?: synchronized(this) {
            unica ?: Secrets(context.applicationContext).also { unica = it }
        }
    }
}

private fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }
private fun JSONObject.int(name: String): Int? = if (isNull(name) || !has(name)) null else optInt(name)
private fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
