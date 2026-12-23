package com.mochi.guide.data

import android.content.Context
import com.mochi.guide.domain.Marcar
import com.mochi.guide.domain.PedidoIA
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lo que la IA puede saber y hacer con tu biblioteca (regla MCP): qué estás viendo, qué sale pronto y marcar un capítulo.
 * Marcar solo sube, como siempre, y pasa por Biblioteca. Nunca borra, importa, sincroniza ni cambia ajustes.
 * Se llama desde ProveedorIA (Java), en un hilo de fondo: por eso bloquea.
 */
object GuiaIA {
    private fun grafo(c: Context): AppGraph = AppGraph.get(c).also { g -> if (!g.store.loaded) runBlocking { g.store.refresh() } }

    private fun nombre(g: AppGraph, p: Production): String {
        val serie = g.store.franchises.firstOrNull { it.id == p.franchiseId }?.title ?: return p.title
        val varias = g.store.productions.count { it.franchiseId == p.franchiseId && it.kind == Kind.SEASON } > 1
        return if (varias && p.title != serie) "$serie · ${p.title}" else serie
    }

    @JvmStatic fun viendo(c: Context): JSONObject {
        val g = grafo(c)
        val l = g.store.productions
            .filter { it.tracking?.status == Status.WATCHING || it.tracking?.status == Status.REWATCHING }
            .sortedByDescending { it.tracking!!.updatedAt }
        val a = JSONArray()
        l.take(20).forEach { p ->
            val t = p.tracking!!
            a.put(JSONObject().put("titulo", nombre(g, p)).put("vas_en", t.episode)
                .put("total", p.totalEpisodes ?: JSONObject.NULL)
                .put("siguiente_sale", p.nextAiringAt?.takeIf { it > 0 }?.let { it * 1000 } ?: JSONObject.NULL)
                .put("siguiente_numero", p.nextEpisode ?: JSONObject.NULL))
        }
        return JSONObject().put("viendo", a)
    }

    /** Lo de tu biblioteca que sale en los próximos [dias] días (1 a 14). */
    @JvmStatic fun proximos(c: Context, dias: Int): JSONObject {
        val g = grafo(c)
        val ahora = System.currentTimeMillis() / 1000
        val hasta = ahora + dias.coerceIn(1, 14) * 86_400L
        val a = JSONArray()
        g.store.productions.filter { it.tracking != null && it.tracking.status != Status.DROPPED }
            .filter { (it.nextAiringAt ?: 0) in ahora..hasta }
            .sortedBy { it.nextAiringAt }
            .take(30).forEach { p ->
                a.put(JSONObject().put("titulo", nombre(g, p)).put("capitulo", p.nextEpisode ?: JSONObject.NULL).put("sale", p.nextAiringAt!! * 1000))
            }
        return JSONObject().put("proximos", a)
    }

    /** La serie de tu biblioteca que calza con [nombres]; si es dudosa, error con las opciones. */
    private fun serie(g: AppGraph, nombres: List<String>): Franchise = when (val s = PedidoIA.serie(g.store.franchises, nombres)) {
        is PedidoIA.Serie.Una -> s.franquicia
        is PedidoIA.Serie.Varias -> throw IllegalArgumentException("Hay varias series con ese nombre: " + s.titulos.take(4).joinToString(" · ") + ". Di cuál.")
        PedidoIA.Serie.Ninguna -> throw IllegalArgumentException("No está en tu biblioteca de Mochi Play")
    }

    /**
     * Dónde ver en AnimeAV1 un capítulo de tu biblioteca: el [episodio] de la [temporada] pedida, o el que te toca (sin
     * [episodio]). Devuelve el número de MyAnimeList de la parte y el capítulo dentro de ella; solo lee.
     */
    @JvmStatic fun dondeVer(c: Context, nombres: List<String>, temporada: Int?, episodio: Int?): JSONObject {
        val g = grafo(c)
        val f = serie(g, nombres)
        val p = PedidoIA.produccion(g.store.productions.filter { it.franchiseId == f.id }, temporada)
            ?: throw IllegalArgumentException("¿Qué temporada de ${f.title}? Dime el número.")
        val titulo = nombre(g, p)
        val ep = episodio ?: com.mochi.guide.domain.Progress.siguiente(p, System.currentTimeMillis() / 1000)
            ?: throw IllegalArgumentException(
                if (p.totalEpisodes != null && (p.tracking?.episode ?: 0) >= p.totalEpisodes) "Ya viste todo $titulo"
                else "El que te toca de $titulo todavía no sale")
        if (ep < 1 || ep > 3000) throw IllegalArgumentException("Falta el capítulo")
        val donde = runBlocking { g.biblioteca.dondeVer(p.id, ep) }
            ?: throw IllegalArgumentException("No sé con seguridad dónde está el capítulo $ep de $titulo en AnimeAV1")
        return JSONObject().put("mal", donde.mal).put("numero", donde.numero).put("titulo", titulo).put("capitulo", ep)
    }

    /** Marca hasta el capítulo [episodio] (de esa temporada). Solo sube. */
    /**
     * 6.0: «Avisarme» (reproductor e IA) = la serie en «Viendo», por su número de MyAnimeList. La IA no importa
     * ([importar] false): si no está en tu biblioteca, lo dice. Bloquea: llamar en un hilo de fondo.
     */
    @JvmStatic fun seguirPorMal(c: Context, mal: Long, importar: Boolean): String? {
        val g = grafo(c)
        return runBlocking { g.sync.seguirPorMal(mal.toInt(), importar) }
    }

    @JvmStatic fun siguePorMal(c: Context, mal: Long): Boolean {
        val g = grafo(c)
        return runBlocking { g.sync.siguePorMal(mal.toInt()) }
    }

    @JvmStatic fun marcar(c: Context, nombres: List<String>, temporada: Int?, episodio: Int): JSONObject {
        val g = grafo(c)
        if (episodio < 1 || episodio > 3000) throw IllegalArgumentException("Falta el capítulo")
        val f = serie(g, nombres)
        val p = PedidoIA.produccion(g.store.productions.filter { it.franchiseId == f.id }, temporada)
            ?: throw IllegalArgumentException("¿Qué temporada de ${f.title}? Dime el número.")
        val r = runBlocking { g.biblioteca.marcar(p.id, episodio, Marcar.Origen.IA) }
        val titulo = nombre(g, p)
        return when (r) {
            is Biblioteca.Resultado.Hecho -> JSONObject().put("ok", true).put("titulo", titulo).put("vas_en", r.marca.despues?.episode ?: episodio)
            Biblioteca.Resultado.SinCambio -> JSONObject().put("ok", true).put("titulo", titulo).put("ya_estaba", true).put("vas_en", p.tracking?.episode ?: 0)
            Biblioteca.Resultado.NoEnBiblioteca -> throw IllegalArgumentException("$titulo no está en tu biblioteca: agrégala en la app")
            is Biblioteca.Resultado.NoSalio -> throw IllegalArgumentException("Ese capítulo de $titulo todavía no sale")
            Biblioteca.Resultado.SinDato -> throw IllegalArgumentException("$titulo no tiene ese capítulo")
            Biblioteca.Resultado.NoExiste -> throw IllegalArgumentException("$titulo ya no está")
        }
    }
}
