package com.mochi.player;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import java.util.Iterator;
import java.util.List;
import org.json.JSONObject;

/**
 * 5.1 (celular): avisa cuando sale un capítulo de las series marcadas con «Avisarme». Una sola consulta a la portada de
 * AnimeAV1 cada 3 horas, solo con internet y solo si hay alguna serie marcada. Un aviso por capítulo, nunca repetido.
 */
public class Avisos extends JobService {
    private static final int TRABAJO = 51;
    private static final String CANAL = "capitulos", CLAVE = "avisos";

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("avisos", 0); }
    private static JSONObject todas(Context c) { try { return new JSONObject(p(c).getString(CLAVE, "{}")); } catch (Exception e) { return new JSONObject(); } }

    static boolean sigue(Context c, String slug) { return todas(c).has(slug); }
    static int cuantas(Context c) { return todas(c).length(); }
    /** Series con aviso: {clave, título}. Sin red: sirve para quitarlas aunque el sitio ya no las tenga. */
    static List<String[]> lista(Context c) {
        List<String[]> l = new java.util.ArrayList<>(); JSONObject o = todas(c);
        for (Iterator<String> it = o.keys(); it.hasNext();) { String k = it.next(); JSONObject s = o.optJSONObject(k); l.add(new String[] { k, s == null ? k : s.optString("t", k) }); }
        return l;
    }

    static synchronized void seguir(Context c, String slug, String titulo, double ultimo, boolean on) {
        JSONObject o = todas(c);
        try { if (on) o.put(slug, new JSONObject().put("t", titulo).put("n", ultimo)); else o.remove(slug); } catch (Exception ignored) { }
        p(c).edit().putString(CLAVE, o.toString()).apply();
        programar(c);
    }

    /** Pide el permiso de notificaciones si falta. true = ya está. */
    static boolean permiso(Activity a) {
        if (Build.VERSION.SDK_INT < 33 || a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return true;
        a.requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, 8);
        return false;
    }

    static void programar(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (cuantas(c) == 0) { js.cancel(TRABAJO); return; }
        if (Build.VERSION.SDK_INT >= 24 && js.getPendingJob(TRABAJO) != null) return;
        js.schedule(new JobInfo.Builder(TRABAJO, new ComponentName(c, Avisos.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(3 * 3600_000L).setPersisted(true).build());
    }

    @Override public boolean onStartJob(final JobParameters q) {
        new Thread(() -> {
            boolean mal = false;
            try { revisar(this, FuenteWeb.nuevos()); } catch (Exception e) { Log.w("Avisos", "no pude revisar: " + e.getClass().getSimpleName()); mal = true; }
            jobFinished(q, mal);
        }, "avisos").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters q) { return true; }

    /** Compara lo recién salido con lo último avisado de cada serie. */
    static synchronized int revisar(Context c, List<FuenteWeb.Serie> nuevos) throws Exception {
        JSONObject o = todas(c);
        int n = 0;
        for (Iterator<String> it = o.keys(); it.hasNext();) {
            String slug = it.next(); JSONObject s = o.getJSONObject(slug);
            double alto = s.optDouble("n", -1); FuenteWeb.Serie cual = null;
            for (FuenteWeb.Serie x : nuevos) if (x.id.equals(slug) && x.numero > alto) { alto = x.numero; cual = x; }
            if (cual == null) continue;
            s.put("n", alto); n++;
            avisar(c, slug, cual);
        }
        if (n > 0) p(c).edit().putString(CLAVE, o.toString()).commit();
        return n;
    }

    private static void avisar(Context c, String slug, FuenteWeb.Serie x) {
        NotificationManager m = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        if (m == null) return;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            m.createNotificationChannel(new NotificationChannel(CANAL, "Capítulos nuevos", NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(c, CANAL);
        } else b = new Notification.Builder(c);
        String num = FuenteWeb.numero(x.numero);
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(FuenteWeb.enlace(slug, x.numero))).setClass(c, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        b.setSmallIcon(c.getResources().getIdentifier("play", "drawable", c.getPackageName())).setContentTitle(x.titulo).setContentText("Salió el capítulo " + num + ". Toca para verlo.")
                .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c, slug.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        m.notify(slug.hashCode(), b.build());
    }
}
