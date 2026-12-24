package com.mochi.guide.domain

import org.json.JSONArray

/** Elegir la versión nueva de entre las publicadas (pruebas en VersionesTest). */
object Versiones {
    /** [numero]: el de compilación, que siempre sube. [sha256] viene de GitHub y se compara con lo bajado. */
    data class Version(val nombre: String, val numero: Int, val prueba: Boolean, val url: String, val peso: Long, val sha256: String, val novedades: String)

    private val ETIQUETA = Regex("""(prueba-)?mochi-player-(\d+(?:\.\d+){1,3})-b(\d{1,6})""")
    const val DESDE = "https://github.com/h15manuel/mochi-apps/releases/download/"
    private const val PESO_MAXIMO = 200L * 1024 * 1024

    /** Lo más nuevo que se puede instalar encima de [actual], o null. En el repositorio hay otras apps: se miran las etiquetas. */
    fun elegir(json: String, actual: Int, conPruebas: Boolean): Version? {
        val a = JSONArray(json)
        return (0 until a.length()).mapNotNull { i ->
            val r = a.optJSONObject(i) ?: return@mapNotNull null
            val tag = r.optString("tag_name")
            val m = ETIQUETA.matchEntire(tag) ?: return@mapNotNull null
            val prueba = m.groupValues[1].isNotEmpty()
            val n = m.groupValues[3].toInt()
            if (r.optBoolean("draft") || n <= actual || prueba && !conPruebas) return@mapNotNull null
            val archivos = r.optJSONArray("assets") ?: return@mapNotNull null
            (0 until archivos.length()).firstNotNullOfOrNull { j ->
                val x = archivos.optJSONObject(j) ?: return@firstNotNullOfOrNull null
                val url = x.optString("browser_download_url"); val peso = x.optLong("size")
                val sha = x.optString("digest").removePrefix("sha256:").lowercase()
                if (!url.startsWith("$DESDE$tag/") || !url.endsWith(".apk") || peso !in 1..PESO_MAXIMO || !sha.matches(Regex("[0-9a-f]{64}"))) null
                else Version(m.groupValues[2], n, prueba, url, peso, sha, novedades(r.optString("body")))
            }
        }.maxByOrNull { it.numero }
    }

    /** Lo que se cuenta de la versión: las líneas que empiezan con «- ». Lo demás son datos de la compilación. */
    private fun novedades(cuerpo: String): String = cuerpo.lines().map { it.trim() }.filter { it.startsWith("- ") }.take(12).joinToString("\n") { it.take(200) }
}
