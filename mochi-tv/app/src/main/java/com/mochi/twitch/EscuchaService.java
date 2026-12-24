package com.mochi.twitch;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.os.IBinder;

/** La conexión fija: Mochi TV siempre conectada a Casa. Desde la 5.17 es el respaldo, solo mientras Firebase no esté comprobado (Empuje). */
public class EscuchaService extends Service {
    static volatile boolean vivo;

    @Override
    public void onCreate() {
        super.onCreate();
        Avisos.channels(this);
        android.content.SharedPreferences p = getSharedPreferences("tele", MODE_PRIVATE);
        startForeground(1, build(this, p.getString("pulse_title", "Mochi TV conectada"), p.getString("pulse_text", "Escuchando a la tele")));
        Transport t = Transport.get(this);
        if (t.events == null) t.events = new Avisos(this, t);
        vivo = true;
        t.casa.siempre(true);
    }

    @Override
    public void onDestroy() { vivo = false; Transport.get(this).casa.siempre(false); super.onDestroy(); }

    static Notification build(android.content.Context ctx, String title, String text) {
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(ctx, Avisos.CH_SERVICE).setSmallIcon(R.drawable.ic_stat).setColor(Color.parseColor(Avisos.DETALLE))
                .setContentTitle(title).setContentText(text).setContentIntent(pi).setOngoing(true).setOnlyAlertOnce(true).build();
    }

    /** Actualiza la notificación fija con el último «pulso» de la tele. */
    static void update(android.content.Context ctx, String title, String text) {
        ctx.getSystemService(android.app.NotificationManager.class).notify(1, build(ctx, title, text));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
