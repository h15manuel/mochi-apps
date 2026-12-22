package com.mochi.guide.domain

import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking

/**
 * Las reglas para cambiar tu seguimiento, en un solo lugar. Funciones puras (pruebas en MarcarTest): deciden qué
 * guardar; [com.mochi.guide.data.Biblioteca] es la única que lo aplica, con el dato recién leído de la base.
 */
object Marcar {
    /** Quién pide el cambio. Lo automático y la IA son más prudentes que un toque tuyo. */
    enum class Origen { USUARIO, AUTOMATICO, IA }

    sealed interface Decision {
        /** Guardar [nuevo] (null = quitar de la biblioteca). */
        data class Guardar(val nuevo: Tracking?) : Decision
        data object SinCambio : Decision
        data object NoEnBiblioteca : Decision
        /** Todavía no sale; [cuando] en segundos Unix, si se sabe. */
        data class NoSalio(val cuando: Long?) : Decision
        /** Falta un dato para estar seguro: no se marca. */
        data object SinDato : Decision
    }

    /** Marca hasta [episodio]. Nunca baja. [agregar]: si no está en tu biblioteca, la agrega (un toque tuyo, o un capítulo que viste entero; la IA no). */
    fun subir(p: Production, episodio: Int, origen: Origen, agregar: Boolean, ahora: Long): Decision {
        val t = p.tracking
        if (t == null && !(origen != Origen.IA && agregar)) return Decision.NoEnBiblioteca
        // Una serie terminada no vuelve a «Viendo» sola: para repetirla, eliges «Repetición».
        if (t?.status == Status.COMPLETED && origen != Origen.USUARIO) return Decision.SinCambio
        if (episodio < 1) return Decision.SinDato
        noSale(p, episodio, ahora)?.let { return it }
        val total = p.totalEpisodes?.takeIf { it > 0 }
        if (total != null && episodio > total && origen != Origen.USUARIO) return Decision.SinDato
        val ep = if (total != null) minOf(episodio, total) else episodio
        if (t != null && ep <= t.episode) return Decision.SinCambio
        return Decision.Guardar(Progress.setEpisode(t, ep, total, ahora))
    }

    /** Deja el progreso en [episodio], hacia arriba o hacia abajo. Solo para un toque tuyo. */
    fun corregir(p: Production, episodio: Int, ahora: Long): Decision {
        val t = p.tracking ?: return Decision.NoEnBiblioteca
        val total = p.totalEpisodes?.takeIf { it > 0 }
        val ep = episodio.coerceAtLeast(0).let { if (total != null) minOf(it, total) else it }
        if (ep == t.episode) return Decision.SinCambio
        if (ep > t.episode) noSale(p, ep, ahora)?.let { return it }
        return Decision.Guardar(Progress.setEpisode(t, ep, total, ahora))
    }

    /** Los botones − y +: uno menos o uno más que lo guardado (no que lo que muestra la pantalla). */
    fun paso(p: Production, delta: Int, ahora: Long): Decision {
        val t = p.tracking ?: return Decision.NoEnBiblioteca
        return if (delta > 0) subir(p, t.episode + 1, Origen.USUARIO, false, ahora) else corregir(p, t.episode - 1, ahora)
    }

    fun estado(p: Production, s: Status, ahora: Long): Decision =
        if (p.tracking?.status == s) Decision.SinCambio else Decision.Guardar(Progress.setStatus(p.tracking, s, p.totalEpisodes, ahora))

    /** «Ver ahora» desde el Calendario: pasa a Viendo, pero lo que ya terminaste no retrocede. */
    fun verViendo(p: Production, ahora: Long): Decision = when (p.tracking?.status) {
        Status.WATCHING, Status.COMPLETED -> Decision.SinCambio
        else -> Decision.Guardar(Progress.setStatus(p.tracking, Status.WATCHING, p.totalEpisodes, ahora))
    }

    fun agregar(p: Production, ahora: Long): Decision =
        if (p.tracking != null) Decision.SinCambio else Decision.Guardar(Progress.setStatus(null, Status.PENDING, p.totalEpisodes, ahora))

    fun quitar(p: Production): Decision = if (p.tracking == null) Decision.SinCambio else Decision.Guardar(null)

    /** Nota, favorito y notas. No cambia la fecha: no mueve el orden de «Continuar viendo». */
    fun opinar(p: Production, nota: Int?, favorito: Boolean, notas: String): Decision {
        val t = p.tracking ?: return Decision.NoEnBiblioteca
        val n = t.copy(score = nota?.takeIf { it in 1..10 }, favorite = favorito, notes = notas.trim().take(300))
        return if (n == t) Decision.SinCambio else Decision.Guardar(n)
    }

    /** null si el episodio ya salió (o no se sabe). Si la hora de emisión ya pasó, se permite: la fuente puede venir atrasada. */
    fun noSale(p: Production, episodio: Int, ahora: Long): Decision.NoSalio? {
        if (p.airingStatus == "NOT_YET_RELEASED" && p.parts.size <= 1) return Decision.NoSalio(p.nextAiringAt)
        val prox = p.nextEpisode ?: return null
        val at = p.nextAiringAt ?: return null
        return if (episodio >= prox && at * 1000 > ahora) Decision.NoSalio(at) else null
    }
}
