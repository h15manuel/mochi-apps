package com.mochi.guide.data

import com.mochi.guide.domain.TmPlayer
import java.io.IOException

/** Lleva a tu biblioteca lo que viste en TMPlayer. Repetirlo con el mismo archivo no cambia nada. */
class TmPlayerIo(private val g: AppGraph) {
    data class Informe(
        val subieron: List<String>, val alDia: Int, val nuevas: Int,
        val saltos: List<String>, val dudosos: List<String>, val sinSerie: List<String>, val sinRevisar: List<String>, val sinNombre: Int,
    ) {
        val resumen: String get() = buildString {
            append(if (subieron.isEmpty()) "Nada nuevo: ya tenías todo lo que reconocí" else "✅ ${subieron.size} con más avance: " + lista(subieron))
            if (nuevas > 0) append("\n🌸 $nuevas no estaban en tu biblioteca y las agregué")
            if (alDia > 0) append("\n$alDia ya estaban al día")
            if (saltos.isNotEmpty()) append("\n⚠️ Con capítulos saltados (márcalos tú): " + lista(saltos))
            if (dudosos.isNotEmpty()) append("\n⚠️ Numeradas distinto, no las toqué: " + lista(dudosos))
            if (sinSerie.isNotEmpty()) append("\nNo son anime o no las reconocí: " + lista(sinSerie))
            if (sinNombre > 0) append("\n$sinNombre ${if (sinNombre == 1) "video" else "videos"} sin un nombre claro")
            if (sinRevisar.isNotEmpty()) append("\n📡 Sin revisar por la conexión (comparte el archivo otra vez): " + lista(sinRevisar))
        }
        private fun lista(l: List<String>) = l.take(12).joinToString(", ") + if (l.size > 12) " y ${l.size - 12} más" else ""
    }

    suspend fun sumar(a: TmPlayer.Archivo, avance: (texto: String, hecho: Int, total: Int) -> Unit): Informe {
        g.store.refresh()
        val subieron = ArrayList<String>(); val saltos = ArrayList<String>(); val dudosos = ArrayList<String>()
        val sinSerie = ArrayList<String>(); val sinRevisar = ArrayList<String>()
        var alDia = 0; var nuevas = 0; var fallas = 0
        a.grupos.forEachIndexed { i, grupo ->
            avance("${i + 1} de ${a.grupos.size} · ${grupo.etiqueta}", i, a.grupos.size)
            var lugar = TmPlayer.ubicar(grupo, g.store.franchises, g.store.productions)
            if (lugar == TmPlayer.Lugar.NoEsta) {
                // Con varias fallas seguidas no hay conexión: no se espera por cada una de las que faltan.
                if (fallas >= 3) { sinRevisar += grupo.etiqueta; return@forEachIndexed }
                try {
                    lugar = traer(grupo)
                    fallas = 0
                } catch (e: IOException) {
                    fallas++; sinRevisar += grupo.etiqueta
                    return@forEachIndexed
                }
            }
            when (lugar) {
                TmPlayer.Lugar.NoEsta -> sinSerie += grupo.etiqueta
                TmPlayer.Lugar.Dudoso -> dudosos += grupo.etiqueta
                is TmPlayer.Lugar.En -> {
                    val r = g.biblioteca.sumarVistas(lugar.produccion.id, lugar.vistas)
                    if (r.saltos) saltos += grupo.etiqueta
                    val hasta = r.hasta
                    when {
                        hasta != null -> { subieron += if (grupo.pelicula) grupo.etiqueta else "${grupo.etiqueta} → $hasta"; if (r.nueva) nuevas++ }
                        !r.saltos -> alDia++
                    }
                }
            }
        }
        g.store.refresh()
        return Informe(subieron, alDia, nuevas, saltos, dudosos, sinSerie, sinRevisar, a.sinNombre)
    }

    /** Busca la obra en AniList y, si es sin duda la misma, la trae al catálogo. */
    private suspend fun traer(grupo: TmPlayer.Grupo): TmPlayer.Lugar {
        // Una película sin año no se puede distinguir de otra con el mismo nombre.
        if (grupo.pelicula && grupo.anio == null) return TmPlayer.Lugar.NoEsta
        val m = grupo.titulos.take(2).firstNotNullOfOrNull { TmPlayer.elegir(grupo, g.sync.search(it)) } ?: return TmPlayer.Lugar.NoEsta
        val deAntes = g.store.franchises.mapTo(HashSet()) { it.id }
        val fid = g.store.productions.firstOrNull { p -> p.anilistId == m.id || p.parts.any { it.anilistId == m.id } }?.franchiseId
            ?: g.sync.importById(m.id).also { g.store.refresh() }
        val suyas = g.store.productions.filter { it.franchiseId == fid }
        val lugar = if (grupo.pelicula) suyas.firstOrNull { it.anilistId == m.id }?.let { TmPlayer.Lugar.En(it, grupo.vistas) } ?: TmPlayer.Lugar.Dudoso
            else TmPlayer.enSerie(grupo, suyas)
        // Se trajo recién y no calzó: no queda en tu catálogo una serie que no pediste.
        if (lugar !is TmPlayer.Lugar.En && fid !in deAntes && suyas.all { it.tracking == null }) g.store.write { it.deleteFranchise(fid) }
        return lugar
    }
}
