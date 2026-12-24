package com.mochi.twitch;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Se conecta un momento a Casa y se va. Dos usos: terminar lo que un «despierta» no alcanzó, y cada 3 horas, por si alguno no
 * llegó. En esa vuelta también se renueva el permiso de Claude, que dura 48 h y se revisa con el pulso de cada tele.
 */
public class RecogerJob extends JobService {
    private static final int PRONTO = 1, CADA_TANTO = 2;
    private volatile Thread hilo;

    static void pronto(Context c) {
        c.getSystemService(JobScheduler.class).schedule(nuevo(c, PRONTO).setMinimumLatency(3_000)
                .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
    }

    static void cadaTanto(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(CADA_TANTO) == null) js.schedule(nuevo(c, CADA_TANTO).setPeriodic(3 * 3600_000L).setPersisted(true).build());
    }

    private static JobInfo.Builder nuevo(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, RecogerJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    @Override public boolean onStartJob(JobParameters p) {
        Transport t = Transport.get(this);
        hilo = new Thread(() -> {
            boolean ok = t.casa.recoger(40_000);
            try {
                // lo que el pulso haya puesto en marcha (renovar el permiso de Claude) necesita unos segundos más
                Thread.sleep(8_000);
                for (int i = 0; i < 30 && t.ocupada(); i++) Thread.sleep(1_000);
            } catch (InterruptedException e) { return; }
            jobFinished(p, !ok && p.getJobId() == PRONTO);
        }, "recoger");
        hilo.start();
        return true;
    }

    /** Android lo cortó: el corto se repite; el otro ya tiene su próxima vuelta. */
    @Override public boolean onStopJob(JobParameters p) {
        Thread h = hilo;
        if (h != null) h.interrupt();
        return p.getJobId() == PRONTO;
    }
}
