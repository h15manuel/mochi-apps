package com.mochi.guide.net

import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Traducción inglés → español EN EL TELÉFONO (ML Kit, sin claves; el modelo se baja una sola vez, ~30 MB).
 * Solo para sinopsis: los títulos se dejan como se conocen. Si algo falla devuelve null y se deja el texto original.
 */
object Traductor {
    private val client by lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.SPANISH)
                .build()
        )
    }
    private val lock = Mutex()
    @Volatile private var ready = false

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
    }

    /**
     * [nombres]: títulos y nombres que deben quedar tal cual. Se cambian por marcas antes de traducir; si el traductor
     * pierde alguna, se traduce de nuevo sin proteger (mejor un nombre traducido que una marca a la vista).
     */
    suspend fun aEspanol(text: String, nombres: Collection<String> = emptyList()): String? {
        if (text.isBlank()) return null
        return try {
            lock.withLock {
                if (!ready) { client.downloadModelIfNeeded().await(); ready = true }
                val p = com.mochi.guide.domain.Nombres.proteger(text, nombres)
                val protegido = if (p.nombres.isEmpty()) null else
                    client.translate(p.texto).await().let { com.mochi.guide.domain.Nombres.restaurar(it, p.nombres) }
                (protegido ?: client.translate(text).await()).takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
    }
}
