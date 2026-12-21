package com.mochi.twitch

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Canales en vivo de Pluto TV. Los busca el teléfono (no la tele): la lista pesa varios MB.
 * La app de Pluto en la tele solo entiende enlaces con el id del canal (24 caracteres), no el nombre.
 */
object Pluto {
    data class Ch(val id: String, val name: String, val slug: String, val number: Int, val category: String, val logo: String)

    private val ID = Regex("[0-9a-f]{24}")
    private var cache: List<Ch>? = null

    /** Formato probado en el Chromecast: sin idioma en la ruta (con /en/ Pluto se queda en su inicio). */
    fun urlFor(id: String) = "https://pluto.tv/live-tv/$id"

    fun isPluto(url: String) = url.contains("pluto.tv", ignoreCase = true)

    fun channels(c: Context): List<Ch> {
        cache?.let { return it }
        val f = File(c.cacheDir, "pluto.json")
        val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < 24 * 3600_000L
        val text = if (fresh) f.readText() else {
            val h = URL("https://api.pluto.tv/v2/channels.json").openConnection() as HttpURLConnection
            h.connectTimeout = 10_000; h.readTimeout = 30_000
            if (h.responseCode != 200) throw Exception("Pluto TV respondió ${h.responseCode}")
            h.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }.also { try { f.writeText(it) } catch (e: Exception) { } }
        }
        val arr = JSONArray(text)
        val out = ArrayList<Ch>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("_id").ifEmpty { o.optString("id") }
            if (!ID.matches(id)) continue
            val logo = o.optJSONObject("colorLogoPNG")?.optString("path") ?: o.optJSONObject("logo")?.optString("path") ?: ""
            out += Ch(id, o.optString("name"), o.optString("slug"), o.optInt("number"), o.optString("category"), logo)
        }
        out.sortBy { it.number }
        cache = out
        return out
    }

    /** Busca el nombre por el slug o el id que traiga el enlace pegado (pluto.tv/…/live-tv/<algo>). */
    private fun slugOf(url: String) = Regex("live-tv/([^/?#]+)", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)

    /**
     * Convierte cualquier enlace de Pluto en uno que la tele entienda. Devuelve (enlace, nombre del canal).
     * Sin canal (pluto.tv a secas) devuelve el mismo enlace: la tele abre el inicio de Pluto.
     */
    fun normalize(c: Context, url: String): Pair<String, String?> {
        val slug = slugOf(url) ?: return url to null
        ID.find(url.lowercase())?.value?.let { id -> return urlFor(id) to try { channels(c).firstOrNull { it.id == id }?.name } catch (e: Exception) { null } }
        val list = channels(c)
        val s = slug.lowercase()
        val match = list.firstOrNull { it.slug.equals(s, true) } ?: list.firstOrNull { slugify(it.name) == s }
            ?: throw Exception("No encontré el canal «$slug» en Pluto TV. Elígelo en Pluto TV, dentro de Mochi TV.")
        return urlFor(match.id) to match.name
    }

    fun slugify(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    fun nameFor(c: Context, url: String): String? {
        val id = ID.find(url.lowercase())?.value ?: return null
        return cache?.firstOrNull { it.id == id }?.name ?: try { channels(c).firstOrNull { it.id == id }?.name } catch (e: Exception) { null }
    }
}
