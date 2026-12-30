package com.mochi.twitch;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Se conecta un momento a Casa y se va. Usos: terminar lo que un «despierta» no alcanzó; cada 3 horas, por si alguno no llegó;
 * y mirar si volvió la prueba de Google (Empuje). En esa vuelta también se renueva el permiso de Claude, que dura 48 h y se revisa con el pulso de cada tele.
 */
public class RecogerJob extends JobService {
    private static final int PRONTO = 1, CADA_TANTO = 2, REVISAR = 3;
    private final java.util.Map<Integer, Thread> hilos = new java.util.concurrent.ConcurrentHashMap<>();

    static void pronto(Context c) {
        c.getSystemService(JobScheduler.class).schedule(nuevo(c, PRONTO).setMinimumLatency(3_000)
                .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
    }

    static void cadaTanto(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(CADA_TANTO) == null) js.schedule(nuevo(c, CADA_TANTO).setPeriodic(3 * 3600_000L).setPersisted(true).build());
    }

    /** [vez]: 0 o 1. Cada una con su número: programar el mismo desde adentro cortaría al que está corriendo. */
    static void revisar(Context c, int vez) {
        c.getSystemService(JobScheduler.class).schedule(nuevo(c, REVISAR + vez).setMinimumLatency(Empuje.PRUEBA_VENCE + 60_000).build());
    }
    static void revisada(Context c) { for (int vez = 0; vez < 2; vez++) c.getSystemService(JobScheduler.class).cancel(REVISAR + vez); }

    private static JobInfo.Builder nuevo(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, RecogerJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    @Override public boolean onStartJob(JobParameters p) {
        Transport t = Transport.get(this);
        Thread h = new Thread(() -> {
            boolean ok = t.casa.recoger(40_000);
            if (t.casa.conectada()) t.casa.mandarEmpuje();   // una conexión que ya estaba abierta no saluda sola
            try {
                // lo que el pulso haya puesto en marcha (renovar el permiso de Claude) necesita unos segundos más
                Thread.sleep(8_000);
                for (int i = 0; i < 30 && t.ocupada(); i++) Thread.sleep(1_000);
            } catch (InterruptedException e) { return; }
            jobFinished(p, !ok && p.getJobId() == PRONTO);
        }, "recoger");
        hilos.put(p.getJobId(), h);
        h.start();
        return true;
    }

    /** Android lo cortó: el corto se repite; el otro ya tiene su próxima vuelta. */
    @Override public boolean onStopJob(JobParameters p) {
        Thread h = hilos.remove(p.getJobId());
        if (h != null) h.interrupt();
        return p.getJobId() == PRONTO;
    }
}
