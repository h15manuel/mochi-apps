package com.mochi.guide.notif

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.Constraints
import com.mochi.guide.MainActivity
import com.mochi.guide.data.AppGraph
import com.mochi.guide.data.Status
import com.mochi.guide.domain.Calendario
import com.mochi.guide.domain.intentar
import com.mochi.nucleo.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.withLock

/**
 * Avisos de Mochi Guide:
 *  - 🎉 Episodio nuevo de lo que tienes en «Viendo», cuando ya se puede ver en AnimeAV1 (sale en Japón según AniList;
 *    después se mira cada 30 min las primeras 6 h y cada 3 h hasta 48 h). Si la serie no se puede ubicar ahí, a la hora de Japón.
 *  - 🌸 Una vez por semana, los animes que se estrenan en los próximos 7 días (para sumarlos a «Viendo» si querés).
 * Revisa cada hora y además a la hora exacta del próximo episodio. No manda nada de tu seguimiento a ninguna parte.
 */
object Avisos {
    const val CH_EPISODES = "episodios"
    const val CH_PREMIERES = "estrenos"
    const val EXTRA_OPEN = com.mochi.guide.data.EXTRA_ABRIR
    private const val WORK_PERIODIC = "avisos"
    private const val WORK_NEXT = "avisos-proximo"
    private val ZONE: ZoneId = ZoneId.of("America/Santiago")

    fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_EPISODES, "Episodios nuevos", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Cuando sale un capítulo de algo que estás viendo"
        })
        nm.createNotificationChannel(NotificationChannel(CH_PREMIERES, "Estrenos de la semana", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Una vez por semana, los animes nuevos que empiezan"
        })
    }

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Programa la revisión cada hora (si ya estaba, la deja). */
    fun schedule(context: Context) {
        channels(context)
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AvisosWorker>(1, TimeUnit.HOURS).setConstraints(online).build(),
        )
    }

    /** Una revisión extra justo cuando sale el próximo episodio ([atMs]). */
    fun scheduleAt(context: Context, atMs: Long) {
        val delay = (atMs - System.currentTimeMillis()).coerceAtLeast(60_000)
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NEXT, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<AvisosWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).setConstraints(online).build(),
        )
    }

    /** Revisa ya (para probar o al abrir la app). */
    fun checkNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "avisos-ahora", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<AvisosWorker>().setConstraints(online).build(),
        )
    }

    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun openIntent(context: Context, what: String, req: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN, what).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /**
     * Capítulo nuevo. Con [enlace] (ya está en AnimeAV1) dice «ya puedes verlo» y trae «Ver ahora», que lo abre en el
     * reproductor. Sin enlace es el aviso de siempre (no hay cómo revisar AnimeAV1 para esa serie).
     */
    @android.annotation.SuppressLint("MissingPermission")
    fun episode(context: Context, franchiseId: Long, productionId: Long, title: String, detail: String, episode: Int, enlace: String? = null) {
        // En la tele Android casi no muestra notificaciones: el aviso queda también arriba en Inicio
        if (esTele(context)) intentar {
            val g = AppGraph.get(context)
            val nuevo = com.mochi.guide.domain.AvisoEnApp(productionId, franchiseId, episode, title, detail, enlace.orEmpty(), System.currentTimeMillis())
            g.prefs.avisosEnApp = com.mochi.guide.domain.AvisoEnApp.codificar(com.mochi.guide.domain.AvisoEnApp.sumar(com.mochi.guide.domain.AvisoEnApp.leer(g.prefs.avisosEnApp), nuevo))
        }
        if (!canNotify(context)) return
        val b = NotificationCompat.Builder(context, CH_EPISODES)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle(if (enlace != null) "🎉 ¡Ya puedes ver el ep. $episode de $title!" else "🎉 ¡Salió el ep. $episode de $title!")
            .setContentText("$detail · ¿Lo vemos? 🍿")
            .setContentIntent(openIntent(context, "ficha:$franchiseId:$productionId", productionId.toInt()))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
        if (enlace != null) {
            val ver = PendingIntent.getActivity(context, "ver-$productionId-$episode".hashCode(),
                com.mochi.player.Motor.verAhora(context, enlace, "ep-$productionId-$episode".hashCode()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            b.addAction(0, "Ver ahora", ver)
        }
        NotificationManagerCompat.from(context).notify("ep-$productionId-$episode".hashCode(), b.build())
    }

    fun esTele(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    /**
     * Los avisos para mostrar en Inicio: sin lo que ya viste, lo de series que dejaste de seguir ni lo de hace más de
     * 7 días. Solo lee; lo que se va se borra la próxima vez que se escribe.
     */
    fun enApp(context: Context): List<com.mochi.guide.domain.AvisoEnApp> {
        val g = AppGraph.get(context)
        return com.mochi.guide.domain.AvisoEnApp.vigentes(com.mochi.guide.domain.AvisoEnApp.leer(g.prefs.avisosEnApp), System.currentTimeMillis()) { prod, ep ->
            val p = g.store.productions.firstOrNull { it.id == prod }
            val st = p?.tracking?.status
            p != null && (st == Status.WATCHING || st == Status.REWATCHING) && (p.tracking?.episode ?: 0) < ep
        }.reversed()   // lo más nuevo arriba
    }

    /** «Listo» o «Ver ahora» en Inicio: ese aviso se quita (y su notificación, si la hay). */
    fun quitarEnApp(context: Context, clave: String) {
        val g = AppGraph.get(context)
        g.prefs.avisosEnApp = com.mochi.guide.domain.AvisoEnApp.codificar(enApp(context).reversed().filter { it.clave != clave })
        NotificationManagerCompat.from(context).cancel("ep-$clave".hashCode())
    }

    /** Pasaron 48 horas y el capítulo no llegó a AnimeAV1: se dice una vez, con la ficha (ahí están los demás servicios). */
    @android.annotation.SuppressLint("MissingPermission")
    fun noLlego(context: Context, franchiseId: Long, productionId: Long, title: String, episode: Int, dudoso: Boolean) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, CH_EPISODES)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle(if (dudoso) "Salió el ep. $episode de $title" else "El ep. $episode de $title no llegó a AnimeAV1")
            .setContentText(if (dudoso) "No pude comprobar si está en AnimeAV1. En su ficha están los otros servicios."
                else "Salió en Japón hace 2 días. En su ficha están los otros servicios.")
            .setContentIntent(openIntent(context, "ficha:$franchiseId:$productionId", productionId.toInt() + 200_000))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify("ep-$productionId-$episode".hashCode(), n)
    }

    /**
     * Lo que salió en Japón se avisa cuando AnimeAV1 ya lo tiene (regla de Nacho). Mientras no esté, espera y vuelve a
     * mirar (domain/Espera). Si ya lo viste o dejaste de seguir la serie, no avisa. Devuelve cuándo volver a mirar.
     */
    private suspend fun revisarEspera(context: Context, g: AppGraph, now: Long): Long? {
        var pend = com.mochi.guide.domain.Espera.leer(g.prefs.esperaAv1)
        g.store.productions.filter { p ->
            val st = p.tracking?.status
            (st == Status.WATCHING || st == Status.REWATCHING) && p.nextAiringAt != null && p.nextEpisode != null && p.nextAiringAt!! * 1000 <= now
        }.forEach { p ->
            if (!g.prefs.notified("${p.id}-${p.nextEpisode}"))
                pend = com.mochi.guide.domain.Espera.sumar(pend, p.id, p.nextEpisode!!, p.nextAiringAt!! * 1000, now)
        }
        g.prefs.esperaAv1 = com.mochi.guide.domain.Espera.codificar(pend)   // se guarda antes de usar la red
        val siguen = mutableListOf<com.mochi.guide.domain.Espera.Pendiente>()
        for (x in pend) {
            if (g.prefs.notified(x.clave)) continue
            val p = g.store.productions.firstOrNull { it.id == x.produccion } ?: continue
            val st = p.tracking?.status
            if (st != Status.WATCHING && st != Status.REWATCHING) continue      // ya no la sigues: no se avisa
            if ((p.tracking?.episode ?: 0) >= x.episodio) { g.prefs.markNotified(x.clave); continue }   // ya lo viste
            if (x.proxima > now) { siguen += x; continue }
            val titulo = g.store.franchise(p.franchiseId)?.title ?: p.title
            val donde = intentar { g.biblioteca.dondeVer(p.id, x.episodio) }.getOrNull()
            if (donde == null) {   // no hay cómo ubicarlo en AnimeAV1: el aviso de siempre
                episode(context, p.franchiseId, p.id, titulo, p.title, x.episodio)
                g.prefs.markNotified(x.clave)
                continue
            }
            var dudoso = false
            val enlace = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.enAnimeAv1(donde.mal.toLong(), donde.numero) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: com.mochi.player.Motor.Todavia) { null }               // la serie está, el capítulo todavía no
            catch (e: Exception) { dudoso = true; null }                      // sin red, sitio caído o sin certeza
            if (enlace != null) {
                episode(context, p.franchiseId, p.id, titulo, p.title, x.episodio, enlace)
                g.prefs.markNotified(x.clave)
            } else {
                val prox = com.mochi.guide.domain.Espera.proxima(x.salio, now)
                if (prox != null) siguen += x.copy(proxima = prox, dudoso = dudoso)
                else { noLlego(context, p.franchiseId, p.id, titulo, x.episodio, dudoso); g.prefs.markNotified(x.clave) }
            }
        }
        g.prefs.esperaAv1 = com.mochi.guide.domain.Espera.codificar(siguen)
        return siguen.minOfOrNull { it.proxima }
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun seasonOut(context: Context, franchiseId: Long, productionId: Long, title: String, detail: String) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, CH_EPISODES)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle("🎬 ¡Ya salió $title!")
            .setContentText("$detail se estrenó. ¿La sumas a «Viendo»? 💖")
            .setContentIntent(openIntent(context, "ficha:$franchiseId:$productionId", productionId.toInt() + 100_000))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify("estreno-$productionId".hashCode(), n)
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun premieres(context: Context, lines: List<String>) {
        if (!canNotify(context) || lines.isEmpty()) return
        val style = NotificationCompat.InboxStyle()
        lines.take(6).forEach { style.addLine(it) }
        if (lines.size > 6) style.setSummaryText("y ${lines.size - 6} más · toca para verlos")
        val n = NotificationCompat.Builder(context, CH_PREMIERES)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle("🌸 Animes nuevos esta semana")
            .setContentText((if (lines.size == 1) "Un estreno para estos días" else "${lines.size} estrenos para estos días") + ". ¿Sumas alguno a «Viendo»? 👀")
            .setStyle(style)
            .setContentIntent(openIntent(context, "proximamente", 7))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(7007, n)
    }

    /** Una revisión a la vez: la de cada hora y la programada pueden coincidir (no se pisan la lista ni se avisa dos veces). */
    private val candado = kotlinx.coroutines.sync.Mutex()

    /** La revisión: avisa episodios que ya salieron, actualiza emisiones y programa la próxima. */
    suspend fun run(context: Context) = candado.withLock { revisar(context) }

    /**
     * 6.0, un solo sistema: las series con «Avisarme» del reproductor viejo pasan a «Viendo» (por su número de
     * MyAnimeList, nunca por nombre) y se borran del registro viejo. Lo que no se pudo ubicar (sin red, sitio caído)
     * queda para la próxima revisión; nada se pierde.
     */
    private suspend fun migrarAvisosViejos(context: Context, g: AppGraph) {
        val viejos = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.avisosViejos(context) }
        for (x in viejos) intentar {
            val mal = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.malDeAvisoViejo(x[0]) }
            if (mal > 0 && g.sync.seguirPorMal(mal.toInt(), importar = true) != null) {
                com.mochi.player.Motor.olvidarAvisoViejo(context, x[0], x[1])
            }
        }
        if (viejos.isNotEmpty()) g.store.refresh()
    }

    private suspend fun revisar(context: Context) {
        val g = AppGraph.get(context)
        g.store.refresh()
        migrarAvisosViejos(context, g)
        val now = System.currentTimeMillis()
        val watching = { g.store.productions.filter { p ->
            val st = p.tracking?.status
            (st == Status.WATCHING || st == Status.REWATCHING) && p.nextAiringAt != null && p.nextEpisode != null
        } }
        val volver = if (g.prefs.notifyEpisodes) revisarEspera(context, g, now) else null
        intentar { g.sync.refreshAiring(force = true) }
        g.store.refresh()
        // Lo que viene se anota ya, con su hora: si algo cambia el «próximo capítulo» antes de que este corra, no se pierde
        if (g.prefs.notifyEpisodes) {
            var pend = com.mochi.guide.domain.Espera.leer(g.prefs.esperaAv1)
            watching().filter { it.nextAiringAt!! * 1000 > now }.forEach { p ->
                pend = com.mochi.guide.domain.Espera.anotar(pend, p.id, p.nextEpisode!!, p.nextAiringAt!! * 1000, now)
            }
            g.prefs.esperaAv1 = com.mochi.guide.domain.Espera.codificar(pend)
        }

        // Temporadas que esperabas: ¿ya se estrenaron?
        g.prefs.premiereWatch.forEach { id ->
            val p = g.store.productions.firstOrNull { it.id == id } ?: return@forEach g.prefs.setPremiereWatch(id, false)
            val firstAired = (p.nextEpisode ?: 0) > 1 ||
                (p.nextEpisode == 1 && p.nextAiringAt?.let { it * 1000 <= now } == true)
            if (p.airingStatus == "RELEASING" || p.airingStatus == "FINISHED" || firstAired) {
                val f = g.store.franchise(p.franchiseId)
                seasonOut(context, p.franchiseId, p.id, f?.title ?: p.title, p.title)
                g.prefs.setPremiereWatch(id, false)
            }
        }

        val waiting = g.store.productions.filter { it.id in g.prefs.premiereWatch }
        val salida = (watching() + waiting).mapNotNull { it.nextAiringAt }.filter { it * 1000 > now }.minOrNull()?.let { it * 1000 + 90_000 }
        val esperando = com.mochi.guide.domain.Espera.leer(g.prefs.esperaAv1).minOfOrNull { it.proxima }
        listOfNotNull(salida, volver, esperando).minOrNull()?.let { scheduleAt(context, it) }

        if (g.prefs.notifyPremieres && now - g.prefs.lastPremiereDigest > 6 * 24 * 3600_000L) {
            val today = LocalDate.now(ZONE)
            val from = today.atStartOfDay(ZONE).toEpochSecond()
            val week = intentar { g.sync.calendarWeek(from) }.getOrNull()
            if (week != null) {
                val known = g.store.productions.flatMap { p -> listOfNotNull(p.anilistId) + p.parts.map { it.anilistId } }.toSet()
                val fmt = DateTimeFormatter.ofPattern("EEE d", Locale.forLanguageTag("es-CL"))
                val lines = week.filter { it.episode == 1 && it.media.id !in known && Calendario.include(it.media) }
                    .sortedWith(compareByDescending<com.mochi.guide.net.AniList.Airing> { it.media.popularity ?: 0 })
                    .distinctBy { it.media.id }
                    .take(12)
                    .sortedBy { it.airingAt }
                    .map { a -> Instant.ofEpochSecond(a.airingAt).atZone(ZONE).format(fmt) + " · " + a.media.displayTitle }
                premieres(context, lines)
                g.prefs.lastPremiereDigest = now
            }
        }
    }
}

class AvisosWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        Avisos.run(applicationContext)
        Result.success()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Result.retry()
    }
}
