package com.mochi.player;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.concurrent.TimeUnit;

/**
 * Cuándo se borran los videos guardados que dejó el reproductor. Al salir con Atrás se borran ahí mismo; al salir con Inicio
 * o apagar la tele se espera media hora, por si vuelves al mismo capítulo (antes se quedaban: hasta 1 GB). Si Android cerró
 * la app entremedio, se hace al abrirla de nuevo. «Conservar lo descargado al salir» manda sobre todo esto.
 */
final class LimpiezaVideos {
    private LimpiezaVideos() { }

    static final long ESPERA = 30 * 60_000L;
    private static final String PENDIENTE = "limpiar_desde", TRABAJO = "limpiar-videos";
    /** Hay un video abierto, sonando o en pausa: no se toca lo que está usando. */
    private static volatile boolean abierto;

    /** ¿Ya toca borrar? [desde]: cuándo se salió del video (0 = no hay nada pendiente). Con el reloj cambiado hacia atrás, también. */
    static boolean toca(long desde, long ahora, boolean conservar, boolean abierto) {
        return desde > 0 && !conservar && !abierto && (ahora < desde || ahora - desde >= ESPERA);
    }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("p", 0); }

    /** Se abrió un video: lo pendiente se olvida. */
    static synchronized void abrio(Context c) {
        abierto = true;
        if (!p(c).contains(PENDIENTE)) return;
        p(c).edit().remove(PENDIENTE).apply();
        WorkManager.getInstance(c).cancelUniqueWork(TRABAJO);
    }

    /** Se cerró el video. [borrado]: ya se borró lo guardado. */
    static synchronized void cerro(Context c, boolean borrado) {
        abierto = false;
        if (borrado) { p(c).edit().remove(PENDIENTE).apply(); return; }
        if (Media.used() == 0) return;
        p(c).edit().putLong(PENDIENTE, System.currentTimeMillis()).apply();
        WorkManager.getInstance(c).enqueueUniqueWork(TRABAJO, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(Trabajo.class).setInitialDelay(ESPERA + 60_000L, TimeUnit.MILLISECONDS).build());
    }

    /** Borra si ya pasó la espera. Lee el disco: fuera del hilo principal. */
    static synchronized void siToca(Context c) {
        if (!toca(p(c).getLong(PENDIENTE, 0), System.currentTimeMillis(), p(c).getBoolean("keep", false), abierto)) return;
        Media.init(c);
        Media.clear();
        p(c).edit().remove(PENDIENTE).apply();
    }

    public static final class Trabajo extends Worker {
        public Trabajo(@NonNull Context c, @NonNull WorkerParameters w) { super(c, w); }
        @NonNull @Override public Result doWork() { siToca(getApplicationContext()); return Result.success(); }
    }
}
