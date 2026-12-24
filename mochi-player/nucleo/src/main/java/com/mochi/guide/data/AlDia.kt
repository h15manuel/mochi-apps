package com.mochi.guide.data

import com.mochi.guide.domain.intentar
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Une el reproductor con tu biblioteca: lo que terminas de ver queda contado, sigas o no la serie. Si no está en el
 * catálogo la trae (por MyAnimeList, nunca por nombre). Sin internet, el capítulo queda anotado y se cuenta después.
 */
class AlDia internal constructor(private val store: Store, private val biblioteca: Biblioteca, private val sync: Sync) {
    /** Lo último que terminaste de una serie según el historial del reproductor. [cuando] en milisegundos. */
    data class Visto(val serie: String, val numero: Int, val cuando: Long)

    /** El número de MyAnimeList de una serie de un sitio, leyendo su página. 0 si la página no lo trae. */
    fun interface Buscar { @Throws(Exception::class) fun mal(serie: String): Long }

    fun interface Listo { fun recibir(r: Biblioteca.AlTerminar) }

    private val alcance = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val turno = Mutex()   // de a uno: dos capítulos seguidos no traen dos veces la misma serie

    /** Para el reproductor (Java), al terminar un capítulo. [mal] puede ser 0 si no se sabe. */
    fun terminadoLuego(serie: String, mal: Long, numero: Double, listo: Listo?) {
        alcance.launch {
            val r = intentar { turno.withLock { terminado(serie, mal, numero) } }.getOrNull() ?: Biblioteca.AlTerminar.NoSeSabe
            listo?.recibir(r)
        }
    }

    private suspend fun terminado(serie: String, mal: Long, numero: Double): Biblioteca.AlTerminar {
        val n = numero.toInt()
        if (n < 1 || n.toDouble() != numero) return Biblioteca.AlTerminar.NoSeSabe   // un «12.5» no es de la cuenta
        val pendiente = "$POR_CONTAR$serie|$n"
        val ahora = System.currentTimeMillis()
        biblioteca.ponerNota(pendiente, "$mal|$ahora")
        val m = if (mal > 0) mal else biblioteca.malDeSitio(serie)
        if (m <= 0) return Biblioteca.AlTerminar.NoSeSabe   // queda anotado: al abrir la app se busca su número
        val r = contar(serie, m.toInt(), n, null)
        biblioteca.ponerNota(pendiente, null)
        biblioteca.ponerNota(REVISADA + serie, "$ahora")
        return r
    }

    /** Lanza si hace falta traer la serie y no se pudo. */
    private suspend fun contar(serie: String, mal: Int, n: Int, cuando: Long?, soloSi: (Tracking?) -> Boolean = { true }): Biblioteca.AlTerminar {
        if (!store.loaded) store.refresh()
        if (store.read { it.vinculosMal(mal) }.isEmpty() && !sync.traerMal(mal)) return Biblioteca.AlTerminar.NoSeSabe
        return biblioteca.alTerminar(mal, n.toDouble(), serie, cuando, soloSi)
    }

    /**
     * Al abrir la app: cuenta lo que quedó anotado sin internet y, una sola vez por serie, lo que ya habías visto
     * ([historial]). Del historial solo entra lo que no sigues o tienes en «Viendo» o «Pendiente»: lo que abandonaste,
     * pausaste o completaste no se toca. Devuelve lo que se puso al día, para contarlo.
     */
    suspend fun ponerAlDia(historial: List<Visto>, buscar: Buscar): List<Biblioteca.AlTerminar.Marcado> = turno.withLock {
        val hechos = ArrayList<Biblioteca.AlTerminar.Marcado>()
        suspend fun mal(serie: String, sabido: Long = 0): Long {
            if (sabido > 0) return sabido
            biblioteca.malDeSitio(serie).let { if (it > 0) return it }
            return buscar.mal(serie).also { if (it > 0) biblioteca.recordarMal(serie, it) }
        }
        val anotados = biblioteca.notas(POR_CONTAR).mapNotNull { (clave, valor) ->
            val serie = clave.removePrefix(POR_CONTAR).substringBeforeLast('|')
            val n = clave.substringAfterLast('|').toIntOrNull() ?: return@mapNotNull null
            Triple(clave, Visto(serie, n, valor.substringAfter('|').toLongOrNull() ?: 0L), valor.substringBefore('|').toLongOrNull() ?: 0L)
        }.sortedBy { it.second.numero }
        for ((clave, v, sabido) in anotados) intentar {
            val m = mal(v.serie, sabido)
            val r = if (m > 0) contar(v.serie, m.toInt(), v.numero, v.cuando) else null
            if (r is Biblioteca.AlTerminar.Marcado) hechos += r
            biblioteca.ponerNota(clave, null)
            biblioteca.ponerNota(REVISADA + v.serie, "${v.cuando}")
        }
        if (biblioteca.nota(HISTORIAL_LISTO) != null) return@withLock hechos
        var fallas = 0
        for (v in historial) {
            if (biblioteca.nota(REVISADA + v.serie) != null) continue
            intentar {
                val m = mal(v.serie)
                val r = if (m > 0) contar(v.serie, m.toInt(), v.numero, v.cuando) { t -> t == null || t.status == Status.WATCHING || t.status == Status.PENDING } else null
                if (r is Biblioteca.AlTerminar.Marcado) hechos += r
                biblioteca.ponerNota(REVISADA + v.serie, "${v.cuando}")
            }.onFailure { fallas++ }
        }
        // Una página que ya no existe no puede dejar esto pendiente para siempre: cinco intentos y listo.
        val intentos = (biblioteca.nota(INTENTOS)?.toIntOrNull() ?: 0) + 1
        if (fallas == 0 || intentos >= 5) biblioteca.ponerNota(HISTORIAL_LISTO, "${System.currentTimeMillis()}")
        else biblioteca.ponerNota(INTENTOS, "$intentos")
        hechos
    }

    private companion object {
        const val POR_CONTAR = "por_contar|"
        const val REVISADA = "al_dia|"
        const val HISTORIAL_LISTO = "historial_al_dia"
        const val INTENTOS = "historial_intentos"
    }
}
