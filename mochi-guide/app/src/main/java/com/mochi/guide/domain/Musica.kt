package com.mochi.guide.domain

/** Reglas para elegir la música del Recap (puras, con pruebas en MusicaTest). */
object Musica {
    /**
     * Separa un tema de MyAnimeList («#1: "Yuusha (勇者)" by YOASOBI (eps 1-16)») en (canción, artista), con la
     * canción y el artista en letras latinas cuando vienen también en japonés.
     */
    fun parseTheme(text: String): Pair<String, String>? {
        val q1 = text.indexOf('"')
        val q2 = text.indexOf('"', q1 + 1)
        if (q1 < 0 || q2 <= q1) return null
        val song = latin(text.substring(q1 + 1, q2))
        var rest = text.substring(q2 + 1).trim()
        if (!rest.startsWith("by ", ignoreCase = true)) return null
        rest = rest.substring(3)
        rest = rest.replace(Regex("\\s*\\(eps?\\s.*$", RegexOption.IGNORE_CASE), "")
        val artist = latin(rest)
        if (song.isBlank() || artist.isBlank()) return null
        return song to artist
    }

    /** Quita lo que va entre paréntesis si es japonés: «Yuusha (勇者)» → «Yuusha». Deja el texto si solo hay japonés. */
    private fun latin(s: String): String {
        val noJp = s.replace(Regex("\\s*\\([^)]*[\\u3040-\\u30ff\\u4e00-\\u9fff][^)]*\\)"), "").trim()
        return noJp.ifBlank { s.trim() }
    }

    private val COVER = Regex("(?i)\\b(cover|orgel|music box|karaoke|instrumental|piano ver|8-bit|lullaby|remix)\\b")

    /** Versiones que no son la original (covers, caja musical, karaoke…). */
    fun isCover(title: String): Boolean = COVER.containsMatchIn(title)

    /** ¿El artista del resultado es el del tema? (sin mayúsculas, alguno contiene al otro). */
    fun sameArtist(a: String, b: String): Boolean {
        val x = a.lowercase().filter { it.isLetterOrDigit() }
        val y = b.lowercase().filter { it.isLetterOrDigit() }
        return x.isNotEmpty() && y.isNotEmpty() && (x.contains(y) || y.contains(x))
    }
}
