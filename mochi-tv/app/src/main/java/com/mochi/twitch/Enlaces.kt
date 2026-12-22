package com.mochi.twitch

import java.net.IDN
import java.util.Locale

/** Reproductor de la tele para todo lo que no tiene app propia (desde la Mochi Hija [HIJA_PLAYER], protocolo [PROTO_PLAYER]). */
const val MOCHI_PLAYER = "Mochi Player"
const val PROTO_PLAYER = 21
const val HIJA_PLAYER = "3.11"
/** Clips, videos guardados y otras páginas de Twitch: la tele todavía no los abre. */
const val TWITCH_SIN_CANAL = "Enlace de Twitch"

/** De dónde es un enlace y con qué app lo abre la tele (las mismas reglas que Device.appFor en Mochi Hija). */
enum class Familia(val sitio: String, val app: String, vararg val dominios: String) {
    YT_MUSIC("YouTube Music", "Mochy Music", "music.youtube.com"),   // antes que YouTube: es un subdominio suyo
    YOUTUBE("YouTube", "SmartTube", "youtube.com", "youtu.be"),
    TWITCH("Twitch", "Twitch", "twitch.tv"),
    KICK("Kick", "Kick", "kick.com"),
    PLUTO("Pluto TV", "Pluto TV", "pluto.tv"),
    TELEGRAM("Telegram", "TMPlayer", "t.me", "telegram.me"),
    FACEBOOK("Facebook", MOCHI_PLAYER, "facebook.com", "fb.watch"),
    TIKTOK("TikTok", MOCHI_PLAYER, "tiktok.com"),
    INSTAGRAM("Instagram", MOCHI_PLAYER, "instagram.com", "instagr.am"),
    X("X", MOCHI_PLAYER, "x.com", "twitter.com"),
    VIMEO("Vimeo", MOCHI_PLAYER, "vimeo.com"),
    DAILYMOTION("Dailymotion", MOCHI_PLAYER, "dailymotion.com", "dai.ly"),
    DIRECTO("Video directo", MOCHI_PLAYER),
    WEB("Página web", MOCHI_PLAYER),
}

/**
 * Un enlace ya revisado. [url] es lo que se manda a la tele, [sitio] el dominio real (lo que se muestra para que un enlace
 * tramposo no pase por otro), [que] qué es en palabras y [app] dónde se abre.
 */
data class Enlace(val url: String, val sitio: String, val familia: Familia, val que: String, val app: String) {
    val enPlayer get() = app == MOCHI_PLAYER
}

/** Reconoce enlaces en un texto compartido o pegado. Sin nada de Android: se prueba solo (EnlacesTest). */
object Enlaces {
    private val ESQUEMA = Regex("https?://", RegexOption.IGNORE_CASE)
    private val PARTES = Regex("^(https?)://([^/?#]+)(.*)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SITIO = Regex("^(.+?)\\.?(?::(\\d{1,5}))?$")
    private val HOST = Regex("^(?=.{4,253}$)([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z0-9]([a-z0-9-]*[a-z0-9])?$")
    private val VIDEO = Regex("\\.(m3u8|mpd|mp4|m4v|mkv|webm|mov)$", RegexOption.IGNORE_CASE)
    private val CANAL_KICK = Regex("^/[A-Za-z0-9_-]{2,40}/?$")
    /** Lo único de Twitch que abre la tele: un canal (la misma regla que Device.TWITCH_CANAL en Mochi Hija). */
    private val CANAL_TWITCH = Regex("^/(?!(?:videos|directory|clip|team|downloads)(?:/|$))[A-Za-z0-9_]{1,25}(?!/(?:clip|video|v)/)(?:/|$)", RegexOption.IGNORE_CASE)
    private const val MAX = 4096

    /**
     * El primer http(s) del texto. Corta en espacios, comillas y letras invisibles, y también donde empieza OTRO enlace
     * pegado sin espacio (Facebook a veces comparte varios así), salvo que venga como parámetro (…?url=https://…).
     */
    fun primero(texto: String?): String? {
        val t = texto ?: return null
        val ini = ESQUEMA.find(t) ?: return null
        var fin = ini.range.last + 1
        while (fin < t.length && !corta(t[fin])) fin++
        var otro = ESQUEMA.find(t, ini.range.last + 1)
        while (otro != null && otro.range.first < fin) {
            if (t[otro.range.first - 1] != '=') { fin = otro.range.first; break }
            otro = otro.next()
        }
        // un enlace de verdad nunca es tan largo; sin este tope, recortar el final de un texto enorme congelaba la pantalla
        if (fin - ini.range.first > 2 * MAX) return null
        var u = t.substring(ini.range.first, fin)
        while (u.isNotEmpty() && sobra(u)) u = u.dropLast(1)
        return u
    }

    /** El primer enlace del texto, revisado. null si no hay o si está mal escrito o con trampa (usuario@, sitio raro…). */
    fun leer(texto: String?): Enlace? {
        val (esquema0, autoridad, resto0) = PARTES.find(primero(texto) ?: return null)?.destructured ?: return null
        val esquema = esquema0.lowercase(Locale.ROOT)
        // «https://facebook.com@otro.com» abre otro.com: un enlace para ver un video nunca lleva usuario ni clave
        if ('@' in autoridad) return null
        val (host0, puerto0) = SITIO.find(autoridad)?.destructured ?: return null
        // las letras de otros alfabetos se muestran y se mandan en su forma real (xn--…)
        val host = try { IDN.toASCII(host0).lowercase(Locale.ROOT) } catch (e: IllegalArgumentException) { return null }
        if (!HOST.matches(host)) return null
        val puerto = puerto0.toIntOrNull()
        if (puerto != null && puerto !in 1..65535) return null
        val dos = if (puerto == null || puerto == (if (esquema == "https") 443 else 80)) "" else ":$puerto"
        val resto = ordena(resto0)
        val url = "$esquema://$host$dos$resto"
        if (url.length > MAX) return null
        val ruta = resto.substringBefore('#').substringBefore('?')
        val f = familia(host, ruta)
        // Kick solo abre canales; sus clips y videos guardados van al reproductor (igual que en la Hija)
        val app = if (f == Familia.KICK && !(CANAL_KICK.matches(ruta) && host.removePrefix("www.") == "kick.com")) MOCHI_PLAYER else f.app
        val que = if (f == Familia.TWITCH && (host.startsWith("clips.") || !CANAL_TWITCH.containsMatchIn(ruta))) TWITCH_SIN_CANAL else que(f, ruta, app)
        return Enlace(url, host.removePrefix("www.") + dos, f, que, app)
    }

    /** El dominio exacto o uno de sus subdominios (no «evilfacebook.com» ni «facebook.com.otro.com»). */
    private fun es(host: String, dominio: String) = host == dominio || host.endsWith(".$dominio")

    private fun familia(host: String, ruta: String): Familia {
        val f = Familia.entries.firstOrNull { fam -> fam.dominios.any { if (fam == Familia.TELEGRAM) host == it else es(host, it) } }
        return when {
            // «salidas» de Facebook e Instagram (l.facebook.com/l.php?u=…): llevan a otro sitio, no son un video suyo
            (f == Familia.FACEBOOK || f == Familia.INSTAGRAM) && (host.startsWith("l.") || host.startsWith("lm.") || ruta == "/l.php") -> Familia.WEB
            f != null -> f
            VIDEO.containsMatchIn(ruta) -> Familia.DIRECTO
            else -> Familia.WEB
        }
    }

    private fun que(f: Familia, ruta: String, app: String): String {
        val r = ruta.lowercase(Locale.ROOT)
        return when (f) {
            Familia.YT_MUSIC -> if (r.startsWith("/watch")) "Canción de YouTube Music" else "YouTube Music"
            Familia.YOUTUBE -> when {
                r.startsWith("/playlist") -> "Lista de YouTube"
                r.startsWith("/@") || r.startsWith("/channel/") || r.startsWith("/c/") || r.startsWith("/user/") -> "Canal de YouTube"
                else -> "Video de YouTube"
            }
            Familia.TWITCH -> "Canal de Twitch"
            Familia.KICK -> if (app == MOCHI_PLAYER) "Video de Kick" else "Canal de Kick"
            Familia.PLUTO -> if ("/live-tv/" in r) "Canal de Pluto TV" else "Pluto TV"
            Familia.DIRECTO, Familia.WEB -> f.sitio
            else -> "Video de ${f.sitio}"
        }
    }

    private fun corta(c: Char) = c.isWhitespace() || c.isISOControl() || c in "<>\"«»“”\\" || c.category == CharCategory.FORMAT

    /** Puntuación del texto que quedó pegada al final. El paréntesis solo sobra si no se abrió dentro del enlace. */
    private fun sobra(u: String): Boolean = when (val c = u.last()) {
        ')' -> u.count { it == '(' } < u.count { it == ')' }
        ']' -> u.count { it == '[' } < u.count { it == ']' }
        '}' -> u.count { it == '{' } < u.count { it == '}' }
        else -> c in ".,;:!?'*…’‘"
    }

    /** Codifica lo que la tele no acepta suelto en un enlace (llaves, barras, % sin número, un segundo #). */
    private fun ordena(resto: String): String {
        val s = StringBuilder()
        var gato = false
        resto.forEachIndexed { i, c ->
            val suelto = c in "^`{|}[]" || (c == '#' && gato) ||
                (c == '%' && !(i + 2 < resto.length && resto[i + 1].digitToIntOrNull(16) != null && resto[i + 2].digitToIntOrNull(16) != null))
            if (c == '#') gato = true
            if (suelto) s.append('%').append(c.code.toString(16).uppercase(Locale.ROOT)) else s.append(c)
        }
        return s.toString()
    }
}
