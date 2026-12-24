package com.mochi.guide.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mochi.nucleo.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/** Dato con el que un aviso le pide a la app abrir algo (una ficha, «ajustes:respaldo»…). */
const val EXTRA_ABRIR = "abrir"

/**
 * Importar un respaldo SIN que se corte (pedido de Nacho): antes la importación vivía en la pantalla de Respaldo y, al
 * salir de ella (o de Ajustes, o de la app), se cancelaba a la mitad. Ahora corre como trabajo de WorkManager en primer
 * plano, con un aviso que muestra el avance: sigue aunque cambies de pantalla o salgas de la app, y la app se puede usar
 * mientras tanto. Una vez empezada no se cancela.
 */
object Importar {
    const val NOMBRE = "importar-respaldo"
    private const val CANAL = "importar"
    private const val AVISO = 7301
    const val AVANCE = "avance"
    const val RESUMEN = "resumen"
    const val ERROR = "error"

    /** Lo último que compartiste con Mochi Play, a la espera de que digas que sí. */
    private fun compartido(context: Context) = File(context.cacheDir, "compartido.bin")
    fun guardarCompartido(context: Context, bytes: ByteArray) = compartido(context).writeBytes(bytes)
    fun leerCompartido(context: Context): ByteArray? = compartido(context).takeIf { it.isFile }?.readBytes()
    fun olvidarCompartido(context: Context) { compartido(context).delete() }

    private fun archivo(context: Context) = File(context.filesDir, "importar-pendiente.bin")

    /**
     * El respaldo más nuevo que alguien dejó para este aparato, o null: en «Android/data/com.mochi.player/files/respaldo» o,
     * si el aparato no deja escribir ahí por cable (la TCL), en «/data/local/tmp/mochi-respaldo». En las dos solo pueden
     * escribir adb y esta app. Solo se ofrece: importar siempre lo pide una persona.
     */
    fun enCarpeta(context: Context): File? = runCatching {
        listOfNotNull(context.getExternalFilesDir(null)?.let { File(it, "respaldo") }, File("/data/local/tmp/mochi-respaldo"))
            .flatMap { it.listFiles()?.toList().orEmpty() }
            .filter { it.isFile && it.canRead() && it.extension.lowercase() in setOf("zip", "json", "csv") }.maxByOrNull { it.lastModified() }
    }.getOrNull()

    /** Empieza a importar. false si ya hay una importación en curso (no se pisa). */
    suspend fun empezar(context: Context, bytes: ByteArray): Boolean {
        val wm = WorkManager.getInstance(context)
        val corriendo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            wm.getWorkInfosForUniqueWork(NOMBRE).get().any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
        }
        if (corriendo) return false
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { antes(context).delete(); archivo(context).writeBytes(bytes) }
        wm.enqueueUniqueWork(NOMBRE, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ImportarWorker>().build())
        return true
    }

    /** true mientras hay una importación corriendo o esperando. */
    suspend fun enCurso(context: Context): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            WorkManager.getInstance(context).getWorkInfosForUniqueWork(NOMBRE).get()
                .any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
        }.getOrDefault(false)
    }

    /** Texto para mostrar al empezar. */
    fun mensajeInicio(ok: Boolean) =
        if (ok) "Empecé a importar 🌸 Puedes seguir usando la app o salir: sigo solita y te aviso cuando termine."
        else "Ya estoy importando otro respaldo ⏳ Espera a que termine."

    /** Estado de la última importación (para mostrar el avance y el resultado en Respaldo). */
    fun estado(context: Context): Flow<WorkInfo?> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NOMBRE).map { it.firstOrNull() }

    internal fun leer(context: Context): ByteArray? = archivo(context).takeIf { it.isFile }?.readBytes()
    internal fun borrar(context: Context) { archivo(context).delete(); antes(context).delete() }

    private fun antes(context: Context) = File(context.filesDir, "importar-antes.txt")
    /** Las series que había al empezar. Si la importación se cortó y se repite, las que ella misma trajo siguen contando como nuevas. */
    internal fun yaEstaban(context: Context, ahora: Set<Long>): Set<Long> {
        val f = antes(context)
        if (f.isFile) return f.readText().split(',').mapNotNull { it.toLongOrNull() }.toSet()
        f.writeText(ahora.joinToString(","))
        return ahora
    }

    private fun canal(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Importar respaldo", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Avance mientras se incorporan los animes de un respaldo"
        })
    }

    private fun abrir(context: Context): PendingIntent {
        // El núcleo no conoce las pantallas: abre la entrada de la app y le dice a dónde ir.
        val i = (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName))
            .putExtra(EXTRA_ABRIR, "ajustes:respaldo")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, AVISO, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun avisoEnCurso(context: Context, texto: String, hecho: Int, total: Int): android.app.Notification {
        canal(context)
        return NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle("Incorporando tus animes 🌸")
            .setContentText(texto)
            .setProgress(total.coerceAtLeast(1), hecho, total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(abrir(context))
            .build()
    }

    internal fun avisoFinal(context: Context, titulo: String, texto: String) {
        canal(context)
        val n = NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setAutoCancel(true)
            .setContentIntent(abrir(context))
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(AVISO + 1, n) }
    }

    internal fun foreground(context: Context, texto: String, hecho: Int, total: Int): ForegroundInfo {
        val n = avisoEnCurso(context, texto, hecho, total)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(AVISO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(AVISO, n)
    }
}

class ImportarWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val bytes = Importar.leer(ctx) ?: return Result.failure(workDataOf(Importar.ERROR to "No encontré el respaldo para importar"))
        // En primer plano: Android no la corta al salir de la app. Si no se puede (raro), sigue igual mientras la app viva.
        com.mochi.guide.domain.intentar { setForeground(Importar.foreground(ctx, "Leyendo el respaldo…", 0, 0)) }
        return try {
            val graph = AppGraph.get(ctx)
            val avance = { texto: String, hecho: Int, total: Int ->
                setProgressAsync(workDataOf(Importar.AVANCE to texto))
                runCatching {
                    ctx.getSystemService(android.app.NotificationManager::class.java)
                        .notify(7301, Importar.avisoEnCurso(ctx, texto, hecho, total))
                }
                Unit
            }
            // Lo que viste en TMPlayer entra por la misma puerta que un respaldo: se reconoce por su contenido.
            val tm = com.mochi.guide.domain.TmPlayer.leer(bytes, System.currentTimeMillis())
            val resumen = if (tm != null) TmPlayerIo(graph).sumar(tm, avance).resumen
                else RespaldoIo(graph).import(bytes, { Importar.yaEstaban(ctx, it) }, avance).summary
            Importar.borrar(ctx)
            Importar.avisoFinal(ctx, if (tm != null) "Listo, sumé lo que viste en TMPlayer 🎉" else "¡Listo! Tus animes ya están 🎉", resumen)
            // Recién ahora la copia de Drive (si está activa) se pone al día con todo lo importado.
            CopiaNube.pronto(ctx, 1)
            Result.success(workDataOf(Importar.RESUMEN to resumen.take(4000)))
        } catch (e: RespaldoIlegible) {
            // El archivo no sirve: se descarta (reintentar daría lo mismo).
            Importar.borrar(ctx)
            val msg = "No pude leer ese archivo 😵 Tiene que ser un respaldo de Mochi Play o Mochi Guide (ZIP o JSON), una planilla CSV o el archivo de TMPlayer."
            Importar.avisoFinal(ctx, "No se pudo importar", msg)
            Result.failure(workDataOf(Importar.ERROR to msg))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // El archivo estaba bien pero algo falló a mitad de camino: se guarda para volver a intentarlo. Lo que ya
            // entró no se duplica (la importación combina con lo que hay).
            if (runAttemptCount < 2) return Result.retry()
            val msg = "La importación se cortó a la mitad 😵 Lo que alcanzó a entrar quedó guardado. " +
                "Vuelve a importar el mismo archivo para terminar (lo repetido no se duplica)."
            Importar.avisoFinal(ctx, "No se pudo terminar de importar", msg)
            Result.failure(workDataOf(Importar.ERROR to msg))
        }
    }
}
