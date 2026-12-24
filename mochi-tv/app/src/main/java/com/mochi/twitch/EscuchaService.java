package com.mochi.twitch;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.os.IBinder;

/** Mantiene a Mochi TV conectada (Casa y, mientras exista, el buzón de Telegram) para recibir los avisos de la tele. */
public class EscuchaService extends Service {
    @Override
    public void onCreate() {
        super.onCreate();
        Avisos.channels(this);
        android.content.SharedPreferences p = getSharedPreferences("tele", MODE_PRIVATE);
        startForeground(1, build(this, p.getString("pulse_title", "Mochi TV conectada"), p.getString("pulse_text", "Escuchando a la tele")));
        Transport t = Transport.get(this);
        if (t.events == null) t.events = new Avisos(this, t);
        if (t.configured()) { t.casa.iniciar(); t.startPolling(); }
    }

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
