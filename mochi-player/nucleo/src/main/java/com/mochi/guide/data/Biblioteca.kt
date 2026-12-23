package com.mochi.guide.data

import android.content.Context
import com.mochi.guide.domain.Marcar
import com.mochi.guide.domain.Recap
import com.mochi.guide.domain.intentar

/**
 * Dueño de tu seguimiento: progreso, estado, nota, favorito, notas e historial (Recap). Es el ÚNICO que escribe en las
 * tablas `tracking` y `history` (Db.saveTracking es `internal` y una prueba lo vigila). Pantallas, reproductor, IA,
 * respaldo y sincronización piden aquí. Cada acción lee el dato actual dentro de la misma transacción, así dos toques
 * seguidos no se pisan.
 */
class Biblioteca internal constructor(private val context: Context, private val store: Store) {
    /** Lo que cambió una acción, para poder deshacerla exacto. */
    data class Marca(val productionId: Long, val antes: Tracking?, val despues: Tracking?, val historialId: Long?)

    sealed interface Resultado {
        data class Hecho(val marca: Marca) : Resultado
        data object SinCambio : Resultado
        data object NoEnBiblioteca : Resultado
        data class NoSalio(val cuando: Long?) : Resultado
        data object SinDato : Resultado
        /** La producción ya no existe (se borró mientras tanto). */
        data object NoExiste : Resultado
    }

    suspend fun marcar(productionId: Long, episodio: Int, origen: Marcar.Origen = Marcar.Origen.USUARIO, agregar: Boolean = false) =
        aplicar(productionId) { p, ahora -> Marcar.subir(p, episodio, origen, agregar, ahora) }

    suspend fun corregir(productionId: Long, episodio: Int) = aplicar(productionId) { p, ahora -> Marcar.corregir(p, episodio, ahora) }
    suspend fun paso(productionId: Long, delta: Int) = aplicar(productionId) { p, ahora -> Marcar.paso(p, delta, ahora) }
    suspend fun cambiarEstado(productionId: Long, s: Status) = aplicar(productionId) { p, ahora -> Marcar.estado(p, s, ahora) }
    suspend fun verViendo(productionId: Long) = aplicar(productionId) { p, ahora -> Marcar.verViendo(p, ahora) }
    suspend fun agregar(productionId: Long) = aplicar(productionId) { p, ahora -> Marcar.agregar(p, ahora) }
    suspend fun quitar(productionId: Long) = aplicar(productionId) { p, _ -> Marcar.quitar(p) }
    suspend fun opinar(productionId: Long, nota: Int?, favorito: Boolean, notas: String) =
        aplicar(productionId) { p, _ -> Marcar.opinar(p, nota, favorito, notas) }

    /** Edita los datos de una producción; si el total nuevo queda bajo tu progreso, el progreso baja al total. */
    suspend fun editarProduccion(id: Long, kind: Kind, title: String, total: Int?, relation: Relation, relatedTo: Long?) {
        store.transaccion { db ->
            db.updateProduction(id, kind, title, total, relation, relatedTo)
            val t = db.tracking(id)
            if (t != null && total != null && total > 0 && t.episode > total) {
                db.saveTracking(id, com.mochi.guide.domain.Progress.setEpisode(t, total, total, System.currentTimeMillis()))
            }
        }
    }

    /** Vuelve atrás lo que hizo [m], solo si nada lo cambió después. Borra también su línea del historial. */
    suspend fun deshacer(m: Marca): Boolean {
        val ok = store.transaccion { db ->
            if (db.tracking(m.productionId) != m.despues) return@transaccion false
            db.ponerSeguimiento(m.productionId, m.antes)
            m.historialId?.let { db.borrarHistorial(it) }
            true
        }
        if (ok) efectos()
        return ok
    }

    /** Respaldo: pone el seguimiento tal como venía. Con [soloSiVacio] no toca lo que ya tengas. */
    internal suspend fun restaurar(productionId: Long, t: Tracking, soloSiVacio: Boolean): Boolean = store.transaccion { db ->
        if (soloSiVacio && db.tracking(productionId) != null) return@transaccion false
        db.saveTracking(productionId, t)
        true
    }

    /** Respaldo: suma el historial sin repetir líneas que ya estén. */
    internal suspend fun restaurarHistorial(filas: List<Recap.Row>) {
        if (filas.isEmpty()) return
        store.transaccion { db -> filas.forEach { db.insertHistoryUnica(it.productionId, it.status, it.episode, it.at) } }
    }

    private suspend fun aplicar(productionId: Long, decidir: (Production, Long) -> Marcar.Decision): Resultado {
        val r = store.transaccion { db ->
            val p = store.production(productionId)?.copy(tracking = db.tracking(productionId))
                ?: return@transaccion Resultado.NoExiste
            when (val d = decidir(p, System.currentTimeMillis())) {
                is Marcar.Decision.Guardar -> Resultado.Hecho(Marca(productionId, p.tracking, d.nuevo, db.saveTracking(productionId, d.nuevo)))
                Marcar.Decision.SinCambio -> Resultado.SinCambio
                Marcar.Decision.NoEnBiblioteca -> Resultado.NoEnBiblioteca
                Marcar.Decision.SinDato -> Resultado.SinDato
                is Marcar.Decision.NoSalio -> Resultado.NoSalio(d.cuando)
            }
        }
        if (r is Resultado.Hecho) efectos()
        return r
    }

    /** Lo que tiene que pasar después de cualquier cambio (tabla «Efectos» de ARQUITECTURA.md). */
    private fun efectos() {
        // La copia en Drive se pone al día en un minuto (si está activa). Avisos y «Seguir viendo» leen de Store.
        intentar { CopiaNube.pronto(context) }
    }
}
