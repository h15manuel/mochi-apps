package com.mochi.guide.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Copia automática en Google Drive (o donde elijas): un archivo JSON que elegís una vez con el selector de Android
 * (la app de Drive hace de «carpeta»). Sin claves ni cuenta de Google en la app: Android da permiso solo a ese archivo.
 * Se actualiza una vez al día y un rato después de que cambiás algo; si nada cambió, no se escribe.
 * Lleva lo mismo que el respaldo JSON (seguimiento, notas, favoritos, historial). Nunca claves.
 */
object CopiaNube {
    private const val DIARIA = "copia-nube-diaria"
    private const val PRONTO = "copia-nube-pronto"

    /** Guarda el archivo elegido (con permiso permanente) y hace la primera copia. */
    fun elegir(context: Context, uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
        AppGraph.get(context).prefs.setCloud(uri.toString())
        programar(context)
        pronto(context, 0)
    }

    /** Deja de copiar (el archivo en Drive queda como está). */
    fun quitar(context: Context) {
        val prefs = AppGraph.get(context).prefs
        prefs.cloudUri?.let { u ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(u), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        prefs.setCloud(null)
        WorkManager.getInstance(context).cancelUniqueWork(DIARIA)
        WorkManager.getInstance(context).cancelUniqueWork(PRONTO)
    }

    /** La copia diaria (si hay archivo elegido). Se llama al abrir la app. */
    fun programar(context: Context) {
        if (AppGraph.get(context).prefs.cloudUri == null) return
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DIARIA, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<CopiaNubeWorker>(1, TimeUnit.DAYS).build(),
        )
    }

    /** Una copia en [minutos] (al salir de la app, por si cambiaste algo). Reemplaza la pendiente. */
    fun pronto(context: Context, minutos: Long = 1) {
        if (AppGraph.get(context).prefs.cloudUri == null) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            PRONTO, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CopiaNubeWorker>().setInitialDelay(minutos, TimeUnit.MINUTES).build(),
        )
    }

    /** Escribe la copia si cambió algo (o siempre, con [forzar]). Devuelve true si escribió. */
    suspend fun subir(context: Context, forzar: Boolean = false): Boolean {
        val g = AppGraph.get(context)
        val uri = g.prefs.cloudUri?.let(Uri::parse) ?: return false
        // Mientras se importa un respaldo no se sube nada: la copia de Drive quedaría con la biblioteca a medias.
        if (Importar.enCurso(context)) return false
        // La copia diaria corre aunque la app esté cerrada: sin cargar la base, saldría vacía y pisaría la buena.
        if (!g.store.loaded) g.store.refresh()
        val json = RespaldoIo(g).toJson()
        // La hora de exportación cambia siempre: no cuenta para saber si hubo cambios.
        val hash = sha256(json.replace(Regex("\"exportado\":\\s*\\d+"), ""))
        if (!forzar && hash == g.prefs.cloudHash) return false
        // Todo armado y revisado ANTES de tocar el archivo: abrirlo para escribir borra lo que tenía.
        val bytes = json.toByteArray()
        val entradas = try {
            org.json.JSONObject(json).getJSONArray("entradas").length()
        } catch (e: org.json.JSONException) {
            g.prefs.cloudFailed("No pude armar la copia: dejé la anterior como estaba")
            throw IllegalStateException("Copia inválida", e)
        }
        if (bytes.isEmpty()) {
            g.prefs.cloudFailed("No pude armar la copia: dejé la anterior como estaba")
            throw IllegalStateException("Copia vacía")
        }
        // Biblioteca vacía y ya había una copia: no se reemplaza sola (con «Copiar ahora» sí).
        if (entradas == 0 && !forzar && g.prefs.cloudHash != null) {
            g.prefs.cloudFailed("Tu biblioteca está vacía: no reemplacé la copia de Drive")
            return false
        }
        try {
            withContext(Dispatchers.IO) {
                // «wt»: reemplaza el contenido (sin «t» quedaría basura del archivo anterior al final). Se escribe de
                // una vez, con los datos ya listos, para que el archivo quede vacío el menor tiempo posible.
                val out = context.contentResolver.openOutputStream(uri, "wt")
                    ?: throw java.io.IOException("No pude abrir el archivo de la copia")
                out.use { it.write(bytes); it.flush() }
            }
            // Se revisa que no haya quedado vacío; si quedó así, falla y el trabajo lo vuelve a intentar. (No se compara
            // el tamaño exacto: algunos proveedores devuelven un momento la versión anterior.)
            val escrito = try {
                withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null // algunos proveedores no dejan leer enseguida: no se toma como error
            }
            if (escrito != null && escrito.isEmpty()) throw java.io.IOException("la copia quedó vacía")
            g.prefs.cloudDone(hash)
            return true
        } catch (e: SecurityException) {
            g.prefs.cloudFailed("Perdí el permiso al archivo: elegilo de nuevo")
            throw e
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            g.prefs.cloudFailed("No pude escribir la copia (${e.message ?: "sin conexión"})")
            throw e
        }
    }

    /** Lee la copia de Drive para restaurarla (con la importación de siempre, que combina sin pisar). */
    suspend fun leer(context: Context): ByteArray? {
        val uri = AppGraph.get(context).prefs.cloudUri?.let(Uri::parse) ?: return null
        return withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

class CopiaNubeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        CopiaNube.subir(applicationContext)
        Result.success()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        if (e is SecurityException || runAttemptCount >= 3) Result.failure() else Result.retry()
    }
}
