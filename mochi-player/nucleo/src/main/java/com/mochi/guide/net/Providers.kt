package com.mochi.guide.net

import org.json.JSONArray
import org.json.JSONObject

/**
 * Kitsu (JSON:API, sin clave). Se usa para la lista exacta de episodios de una producción. La entrada de Kitsu se
 * identifica SOLO por un ID oficial (su «mapping» a AniList o MyAnimeList), nunca por parecido de nombre.
 */
object Kitsu {
    private const val API = "https://kitsu.io/api/edge"
    private val headers = mapOf("Accept" to "application/vnd.api+json")

    data class KEp(val number: Int, val title: String, val synopsis: String, val airDate: String?, val thumb: String?)

    private suspend fun get(pathAndQuery: String): JSONObject? {
        val (code, text) = Http.request(API + pathAndQuery, headers = headers)
        if (code == 404) return null
        if (code !in 200..299) throw SourceException("Kitsu respondió $code")
        return JSONObject(text)
    }

    /** ¿Responde? Lanza el motivo si no. */
    suspend fun probar() { get("/anime/1?fields" + q("[anime]") + "=slug") ?: throw SourceException("Error 404") }

    private fun q(name: String) = name.replace("[", "%5B").replace("]", "%5D")

    /** ID de Kitsu directo por el mapping oficial ([site] = "anilist/anime" o "myanimelist/anime"). Una sola consulta. */
    suspend fun idByMapping(site: String, externalId: Int): Int? {
        val res = get("/mappings?" + q("filter[externalSite]") + "=" + Http.enc(site) + "&" + q("filter[externalId]") + "=$externalId&include=item")
            ?: return null
        val inc = res.optJSONArray("included") ?: return null
        for (i in 0 until inc.length()) {
            val o = inc.optJSONObject(i) ?: continue
            if (o.optString("type") == "anime") return o.optString("id").toIntOrNull()
        }
        return null
    }

    /**
     * Busca por nombre y se queda solo con la entrada cuyo mapping coincide con el ID de AniList o de MAL.
     * Devuelve el ID de Kitsu, o null si ninguna coincide con seguridad.
     */
    suspend fun findId(anilistId: Int, malId: Int?, titles: List<String>): Int? {
        for (t in titles.filter { it.isNotBlank() }.distinct().take(3)) {
            val res = get("/anime?" + q("filter[text]") + "=" + Http.enc(t) + "&" + q("page[limit]") + "=10&include=mappings") ?: continue
            val maps = HashMap<String, Pair<String, String>>()
            val inc = res.optJSONArray("included") ?: JSONArray()
            for (i in 0 until inc.length()) {
                val o = inc.optJSONObject(i) ?: continue
                if (o.optString("type") != "mappings") continue
                val a = o.optJSONObject("attributes") ?: continue
                maps[o.optString("id")] = a.optString("externalSite") to a.optString("externalId")
            }
            val data = res.optJSONArray("data") ?: continue
            for (i in 0 until data.length()) {
                val anime = data.optJSONObject(i) ?: continue
                val refs = anime.optJSONObject("relationships")?.optJSONObject("mappings")?.optJSONArray("data") ?: continue
                for (j in 0 until refs.length()) {
                    val (site, ext) = maps[refs.optJSONObject(j)?.optString("id")] ?: continue
                    val match = (site == "anilist/anime" && ext == anilistId.toString()) ||
                        (malId != null && site == "myanimelist/anime" && ext == malId.toString())
                    if (match) return anime.optString("id").toIntOrNull()
                }
            }
        }
        return null
    }

    /** Episodios de una entrada de Kitsu, en orden (hasta [max]). */
    suspend fun episodes(kitsuId: Int, max: Int = 200): List<KEp> {
        val out = ArrayList<KEp>()
        var offset = 0
        while (out.size < max) {
            val res = get("/anime/$kitsuId/episodes?" + q("page[limit]") + "=20&" + q("page[offset]") + "=$offset&sort=number") ?: break
            val data = res.optJSONArray("data") ?: break
            if (data.length() == 0) break
            for (i in 0 until data.length()) {
                val a = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                val n = a.optInt("number", -1)
                if (n <= 0) continue
                val titles = a.optJSONObject("titles")
                val title = listOfNotNull(
                    a.optString("canonicalTitle").takeIf { it.isNotBlank() && it != "null" },
                    titles?.optString("en_us")?.takeIf { it.isNotBlank() },
                    titles?.optString("en_jp")?.takeIf { it.isNotBlank() },
                ).firstOrNull { !Tmdb.isPlaceholder(it) }.orEmpty()
                out += KEp(
                    number = n,
                    title = title,
                    synopsis = (a.optString("synopsis").takeIf { it.isNotBlank() && it != "null" }
                        ?: a.optString("description").takeIf { it.isNotBlank() && it != "null" }).orEmpty(),
                    airDate = a.optString("airdate").takeIf { it.length >= 10 }?.take(10),
                    thumb = a.optJSONObject("thumbnail")?.optString("original")?.takeIf { it.startsWith("http") },
                )
            }
            if (res.optJSONObject("links")?.has("next") != true) break
            offset += 20
        }
        return out.sortedBy { it.number }.distinctBy { it.number }
    }
}

/**
 * MyAnimeList (API oficial v2) con tu client ID en el encabezado X-MAL-CLIENT-ID. Solo lectura de datos públicos;
 * nunca se manda nada de tu seguimiento. Máximo 1 consulta por segundo.
 */
object Mal {
    private const val API = "https://api.myanimelist.net/v2"
    private val lock = kotlinx.coroutines.sync.Mutex()
    private var last = 0L

    data class Info(val mean: Double?, val votes: Int?, val rank: Int?, val studios: List<String>, val rating: String?)

    suspend fun anime(clientId: String, malId: Int): Info? {
        lock.lock()
        try {
            val wait = 1000 - (System.currentTimeMillis() - last)
            if (wait > 0) kotlinx.coroutines.delay(wait)
            last = System.currentTimeMillis()
        } finally {
            lock.unlock()
        }
        val url = "$API/anime/$malId?fields=mean,rank,num_scoring_users,studios,rating"
        val (code, text) = Http.request(url, headers = mapOf("X-MAL-CLIENT-ID" to clientId))
        if (code == 401 || code == 403) throw SourceException("MyAnimeList rechazó el client ID")
        if (code == 404) return null
        if (code !in 200..299) throw SourceException("MyAnimeList respondió $code")
        val o = JSONObject(text)
        val studios = o.optJSONArray("studios")
        return Info(
            mean = if (o.has("mean") && !o.isNull("mean")) o.optDouble("mean") else null,
            votes = if (o.has("num_scoring_users")) o.optInt("num_scoring_users") else null,
            rank = if (o.has("rank") && !o.isNull("rank")) o.optInt("rank") else null,
            studios = (0 until (studios?.length() ?: 0)).mapNotNull { studios!!.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } },
            rating = o.optString("rating").takeIf { it.isNotBlank() }?.let(::ratingLabel),
        )
    }

    /** Openings de una obra según MyAnimeList (texto tal cual: «#1: "Canción" by Artista (eps 1-12)»). */
    suspend fun openings(clientId: String, malId: Int): List<String> {
        lock.lock()
        try {
            val wait = 1000 - (System.currentTimeMillis() - last)
            if (wait > 0) kotlinx.coroutines.delay(wait)
            last = System.currentTimeMillis()
        } finally {
            lock.unlock()
        }
        val (code, text) = Http.request("$API/anime/$malId?fields=opening_themes", headers = mapOf("X-MAL-CLIENT-ID" to clientId))
        if (code !in 200..299) return emptyList()
        val arr = JSONObject(text).optJSONArray("opening_themes") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("text")?.takeIf { t -> t.isNotBlank() } }
    }

    /** Clasificación de MyAnimeList en español corto. */
    private fun ratingLabel(r: String): String = when (r) {
        "g" -> "Todo público"
        "pg" -> "Niños"
        "pg_13" -> "+13"
        "r" -> "+17"
        "r+" -> "+17 (desnudez leve)"
        "rx" -> "+18"
        else -> r
    }
}

/**
 * Jikan (no oficial, lee MyAnimeList; sin clave). Solo como RESPALDO de episodios: títulos por número de la misma
 * entrada de MyAnimeList (ID exacto) y sus imágenes. Se puede apagar en Ajustes → APIs. Máx. ~1 consulta/s.
 */
object Jikan {
    private const val API = "https://api.jikan.moe/v4"
    private val lock = kotlinx.coroutines.sync.Mutex()
    private var last = 0L

    data class JEp(val number: Int, val title: String, val airDate: String?, val image: String?)

    /** Hasta cuándo no se intenta (después de no poder conectar): así una caída de Jikan no frena cada ficha. */
    @Volatile private var downUntil = 0L

    fun isDown() = System.currentTimeMillis() < downUntil

    /** ¿Responde ahora? No mira la pausa: si volvió, la levanta para que las fichas la usen al tiro. */
    suspend fun probar() {
        val (code, _) = Http.request("$API/anime/1", timeoutMs = 8_000)
        if (code !in 200..299) throw SourceException("Error $code")
        downUntil = 0L
    }

    private suspend fun get(path: String): JSONObject? {
        if (isDown()) throw SourceException("sin conexión (se reintenta en unos minutos)")
        lock.lock()
        try {
            val wait = 1100 - (System.currentTimeMillis() - last)
            if (wait > 0) kotlinx.coroutines.delay(wait)
            last = System.currentTimeMillis()
        } finally {
            lock.unlock()
        }
        val (code, text) = try {
            Http.request(API + path, timeoutMs = 4_000)
        } catch (e: java.io.IOException) {
            if (e is SourceException) throw e
            downUntil = System.currentTimeMillis() + 10 * 60_000
            throw SourceException("sin conexión (se reintenta en unos minutos)")
        }
        if (code == 404) return null
        if (code !in 200..299) throw SourceException("Jikan respondió $code")
        return JSONObject(text)
    }

    /** Episodios de una entrada de MyAnimeList, con imagen si existe (hasta 3 páginas = 300). */
    suspend fun episodes(malId: Int): List<JEp> {
        val titles = LinkedHashMap<Int, Pair<String, String?>>()
        var page = 1
        while (page <= 3) {
            val res = get("/anime/$malId/episodes?page=$page") ?: break
            val data = res.optJSONArray("data") ?: break
            for (i in 0 until data.length()) {
                val e = data.optJSONObject(i) ?: continue
                val n = e.optInt("mal_id", -1)
                if (n <= 0) continue
                val t = listOfNotNull(
                    e.optString("title").takeIf { it.isNotBlank() && it != "null" },
                    e.optString("title_romanji").takeIf { it.isNotBlank() && it != "null" },
                ).firstOrNull { !Tmdb.isPlaceholder(it) }.orEmpty()
                titles[n] = t to e.optString("aired").takeIf { it.length >= 10 }?.take(10)
            }
            if (res.optJSONObject("pagination")?.optBoolean("has_next_page") != true) break
            page++
        }
        val images = HashMap<Int, String>()
        runCatching {
            val res = get("/anime/$malId/videos/episodes")
            val data = res?.optJSONArray("data")
            for (i in 0 until (data?.length() ?: 0)) {
                val e = data!!.optJSONObject(i) ?: continue
                val n = e.optInt("mal_id", -1)
                val url = e.optJSONObject("images")?.optJSONObject("jpg")?.optString("image_url")
                if (n > 0 && url != null && url.startsWith("http")) images[n] = url
            }
        }
        return titles.map { (n, v) -> JEp(n, v.first, v.second, images[n]) }.sortedBy { it.number }
    }
}


/**
 * Deezer (API pública, sin clave): búsqueda de canciones con su avance oficial de 30 s. Solo para la música del Recap;
 * se reproduce en línea y no se guarda.
 */
object Deezer {
    private const val API = "https://api.deezer.com/search"

    data class Track(val title: String, val artist: String, val preview: String, val link: String?, val anime: String? = null)

    suspend fun search(q: String, limit: Int = 10): List<Track> {
        val url = API + "?q=" + java.net.URLEncoder.encode(q, "UTF-8") + "&limit=$limit"
        val (code, text) = Http.request(url, timeoutMs = 10_000)
        if (code !in 200..299) throw SourceException("Deezer respondió $code")
        val arr = JSONObject(text).optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val preview = o.optString("preview").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            Track(o.optString("title"), o.optJSONObject("artist")?.optString("name").orEmpty(), preview, o.optString("link").takeIf { it.isNotBlank() })
        }
    }
}
