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

/**
 * Avisos de Mochi Guide:
 *  - 🎉 Episodio nuevo de lo que tenés en «Viendo», a la hora en que sale (según AniList).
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

    @android.annotation.SuppressLint("MissingPermission")
    fun episode(context: Context, franchiseId: Long, productionId: Long, title: String, detail: String, episode: Int) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, CH_EPISODES)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle("🎉 ¡Salió el ep. $episode de $title!")
            .setContentText("$detail · ¿Lo vemos? 🍿")
            .setContentIntent(openIntent(context, "ficha:$franchiseId:$productionId", productionId.toInt()))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        NotificationManagerCompat.from(context).notify("ep-$productionId-$episode".hashCode(), n)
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

    /** La revisión: avisa episodios que ya salieron, actualiza emisiones y programa la próxima. */
    suspend fun run(context: Context) {
        val g = AppGraph.get(context)
        g.store.refresh()
        val now = System.currentTimeMillis()
        val watching = { g.store.productions.filter { p ->
            val st = p.tracking?.status
            (st == Status.WATCHING || st == Status.REWATCHING) && p.nextAiringAt != null && p.nextEpisode != null
        } }
        if (g.prefs.notifyEpisodes) {
            watching().filter { it.nextAiringAt!! * 1000 <= now }.forEach { p ->
                val key = "${p.id}-${p.nextEpisode}"
                if (!g.prefs.notified(key)) {
                    val f = g.store.franchise(p.franchiseId)
                    episode(context, p.franchiseId, p.id, f?.title ?: p.title, p.title, p.nextEpisode!!)
                    g.prefs.markNotified(key)
                }
            }
        }
        intentar { g.sync.refreshAiring(force = true) }
        g.store.refresh()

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
        (watching() + waiting).mapNotNull { it.nextAiringAt }.filter { it * 1000 > now }.minOrNull()?.let { scheduleAt(context, it * 1000 + 90_000) }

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
