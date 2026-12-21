package com.mochi.guide.domain

/**
 * Un aviso que se muestra dentro de la app, arriba en Inicio. En la tele Android casi no muestra notificaciones, así que
 * ahí el aviso de capítulo nuevo también queda aquí hasta que lo veas o lo quites. Reglas puras (sin Android).
 */
data class AvisoEnApp(
    val produccion: Long, val franquicia: Long, val episodio: Int, val titulo: String, val detalle: String,
    /** El capítulo en AnimeAV1, si ya está («Ver ahora»); vacío si no se pudo ubicar (entonces lleva a la ficha). */
    val enlace: String, val cuando: Long,
) {
    val clave get() = "$produccion-$episodio"

    companion object {
        const val MAX = 8

        private fun limpio(s: String) = s.replace('\t', ' ').replace('\n', ' ').take(200)

        fun codificar(l: List<AvisoEnApp>): String = l.takeLast(MAX).joinToString("\n") {
            listOf(it.produccion, it.franquicia, it.episodio, limpio(it.titulo), limpio(it.detalle), limpio(it.enlace), it.cuando).joinToString("\t")
        }

        fun leer(s: String?): List<AvisoEnApp> = s.orEmpty().split('\n').mapNotNull { linea ->
            val p = linea.split('\t')
            if (p.size != 7) return@mapNotNull null
            val prod = p[0].toLongOrNull(); val fr = p[1].toLongOrNull(); val ep = p[2].toIntOrNull(); val at = p[6].toLongOrNull()
            // Solo enlaces de AnimeAV1: es lo único que pone Avisos (lo demás se ignora)
            val enlace = p[5].takeIf { it.isEmpty() || it.startsWith("https://animeav1.com/media/") } ?: return@mapNotNull null
            if (prod == null || fr == null || ep == null || ep < 1 || at == null) null else AvisoEnApp(prod, fr, ep, p[3], p[4], enlace, at)
        }.distinctBy { it.clave }

        /** Suma uno nuevo (el mismo capítulo no se repite: queda el más nuevo, con su enlace). */
        fun sumar(l: List<AvisoEnApp>, a: AvisoEnApp): List<AvisoEnApp> = (l.filter { it.clave != a.clave } + a).takeLast(MAX)

        /** Lo que ya no corresponde mostrar: lo visto, lo de series que dejaste de seguir y lo de hace más de 7 días. */
        fun vigentes(l: List<AvisoEnApp>, ahora: Long, sigue: (Long, Int) -> Boolean): List<AvisoEnApp> =
            l.filter { ahora - it.cuando < 7 * 24 * 3_600_000L && sigue(it.produccion, it.episodio) }
    }
}
