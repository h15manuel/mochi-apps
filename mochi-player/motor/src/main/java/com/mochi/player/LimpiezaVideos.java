package com.mochi.player;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.io.File;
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

    /**
     * Se abrió un video. Queda anotado desde ya: si la tele se apaga de golpe o Android cierra la app con el video en pausa,
     * nadie alcanza a avisar, y al abrirla de nuevo se limpia. Mientras esté abierto no se borra nada.
     */
    static synchronized void abrio(Context c) {
        abierto = true;
        pendiente(c, System.currentTimeMillis());
        WorkManager.getInstance(c).cancelUniqueWork(TRABAJO);
    }

    /** Celular: quedó en pausa al salir de la app. La espera cuenta desde aquí. */
    static synchronized void enPausa(Context c) { if (abierto) pendiente(c, System.currentTimeMillis()); }

    /** Se cerró el video. [borrado]: ya se borró lo guardado. */
    static synchronized void cerro(Context c, boolean borrado) {
        abierto = false;
        if (borrado || Media.used() == 0) { pendiente(c, 0); return; }
        pendiente(c, System.currentTimeMillis());
        WorkManager.getInstance(c).enqueueUniqueWork(TRABAJO, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(Trabajo.class).setInitialDelay(ESPERA + 60_000L, TimeUnit.MILLISECONDS).build());
    }

    /**
     * Borra si ya pasó la espera. Fuera del hilo principal. Borra aquí mismo y recién al final lo da por hecho: si se corta, se
     * termina la próxima vez. Si abres un video entremedio, para.
     */
    static void siToca(Context c) {
        if (!toca(p(c).getLong(PENDIENTE, 0), System.currentTimeMillis(), p(c).getBoolean("keep", false), abierto)) return;
        Media.init(c);
        if (Media.borrarMientras(() -> !abierto)) listo(c);
    }
    private static synchronized void listo(Context c) { if (!abierto) pendiente(c, 0); }

    /** Anota cuándo se salió del video; 0 = nada pendiente. */
    private static void pendiente(Context c, long desde) {
        SharedPreferences.Editor e = p(c).edit();
        (desde > 0 ? e.putLong(PENDIENTE, desde) : e.remove(PENDIENTE)).apply();
    }

    /** Carátulas del reproductor: si pasan del tope, se van las que no se usan hace más tiempo, hasta quedar en tres cuartos. */
    static synchronized void recortar(File dir, long tope) {
        File[] l = dir.listFiles();
        if (l == null) return;
        long total = 0;
        for (File f : l) total += f.length();
        if (total <= tope) return;
        java.util.Map<File, Long> usada = new java.util.HashMap<>();   // leída una vez: otro hilo puede cambiarla mientras se ordena
        for (File f : l) usada.put(f, f.lastModified());
        java.util.Arrays.sort(l, (a, b) -> Long.compare(usada.get(a), usada.get(b)));
        for (File f : l) { if (total <= tope * 3 / 4) return; total -= f.length(); f.delete(); }
    }

    public static final class Trabajo extends Worker {
        public Trabajo(@NonNull Context c, @NonNull WorkerParameters w) { super(c, w); }
        @NonNull @Override public Result doWork() { siToca(getApplicationContext()); return Result.success(); }
    }
}
