package com.mochi.guide.data

import kotlinx.coroutines.runBlocking

/**
 * De qué series te avisa la app. Una sola regla: todo lo que tienes en «Viendo» o «Repitiendo», menos lo que silencies
 * (decisión de Nacho, 1/1/2027). «Avisarme» pone la serie en «Viendo». Silenciar no cambia tu avance ni tu biblioteca.
 */
class Avisador internal constructor(private val store: Store, private val sync: Sync, private val biblioteca: Biblioteca) {
    /** Una serie de la que se avisa, o que silenciaste. */
    class Seguida(val id: Long, val serie: String, val temporada: String, val silenciada: Boolean) {
        val titulo: String get() = if (temporada == serie) serie else temporada
    }

    fun silenciada(productionId: Long): Boolean = productionId in store.silenciadas
    fun avisa(p: Production): Boolean = sigue(p.tracking?.status) && !silenciada(p.id)

    suspend fun silenciar(productionId: Long, si: Boolean) = biblioteca.silenciar(productionId, si)

    /** Las que sigues, para Ajustes y la IA, por nombre. */
    fun lista(): List<Seguida> = store.productions.filter { sigue(it.tracking?.status) }
        .map { p -> Seguida(p.id, store.franchise(p.franchiseId)?.title ?: p.title, p.title, silenciada(p.id)) }
        .sortedBy { it.titulo.lowercase() }

    /** «Avisarme» por su número de MyAnimeList: queda en «Viendo» y con avisos. Devuelve franquicia y producción. */
    suspend fun avisarme(mal: Int): Pair<Long, Long> {
        val fid = sync.addWatchingMal(mal)
        val pid = store.read { it.vinculosMal(mal) }.firstOrNull { v -> store.production(v.productionId)?.franchiseId == fid }?.productionId
            ?: throw com.mochi.guide.net.SourceException("Quedó en tu catálogo, pero no pude ponerla en «Viendo»")
        // Una terminada o en pausa no cambia sola de estado: se dice, en vez de prometer un aviso que no va a llegar.
        val estado = store.production(pid)?.tracking?.status
        if (!sigue(estado)) throw com.mochi.guide.net.SourceException("La tienes en «${estado?.label ?: "tu catálogo"}»: déjala en «Viendo» para que te avise")
        biblioteca.silenciar(pid, false)
        return fid to pid
    }

    /**
     * Lo marcado con el «Avisarme» de antes pasa a «Viendo». false: no se puede con certeza (sin número, sin red, o la dejaste
     * en pausa, terminada o abandonada): sigue avisando como antes y se ve en Ajustes.
     */
    suspend fun pasarViejo(mal: Int): Boolean {
        if (mal <= 0) return false
        if (!store.loaded) store.refresh()
        val p = store.read { it.vinculosMal(mal) }.singleOrNull()?.let { store.production(it.productionId) }
        return when (p?.tracking?.status) {
            Status.WATCHING, Status.REWATCHING -> true
            null, Status.PENDING -> com.mochi.guide.domain.intentar { avisarme(mal) }.isSuccess
            else -> false
        }
    }

    /** La que sigues con ese número de MyAnimeList, o null si no la sigues. */
    suspend fun deMal(mal: Int): Seguida? {
        if (mal <= 0) return null
        if (!store.loaded) store.refresh()
        val ids = store.read { it.vinculosMal(mal) }.mapTo(HashSet()) { it.productionId }
        return lista().firstOrNull { it.id in ids }
    }

    // Para el reproductor y la IA (Java), siempre fuera del hilo principal.
    fun avisarmeYa(mal: Int): String = runBlocking {
        if (!store.loaded) store.refresh()
        store.production(avisarme(mal).second)?.title.orEmpty()
    }
    fun deMalYa(mal: Int): Seguida? = runBlocking { deMal(mal) }
    fun listaYa(): List<Seguida> = runBlocking { if (!store.loaded) store.refresh(); lista() }
    fun silenciarYa(id: Long, si: Boolean): Unit = runBlocking<Unit> { silenciar(id, si) }

    private fun sigue(s: Status?) = s == Status.WATCHING || s == Status.REWATCHING
}
