package com.mochi.guide.domain

import kotlin.coroutines.cancellation.CancellationException

/**
 * Como `runCatching`, pero deja pasar la cancelación de las corrutinas: si se cierra la pantalla o se corta el
 * trabajo en segundo plano, la tarea se detiene de verdad en vez de seguir como si una fuente hubiera fallado.
 */
inline fun <T> intentar(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}
