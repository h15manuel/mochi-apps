package com.mochi.pavlok;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Notificación «La alarma está sonando» con el botón Detener, y el receptor de ese botón. */
public class Detener extends BroadcastReceiver {
    static final int ID = 7;

    static void mostrar(Context c) {
        Servicio.canales(c);
        PendingIntent det = PendingIntent.getBroadcast(c, 0, new Intent(c, Detener.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, Servicio.CANAL_ALARMA)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("La alarma está sonando")
            .setContentText("Aprieta el botón de la pulsera o toca Detener")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(det)
            .addAction(new Notification.Action.Builder(null, "Detener", det).build())
            .build();
        try { c.getSystemService(NotificationManager.class).notify(ID, n); } catch (Throwable t) { }
    }

    static void quitar(Context c) { c.getSystemService(NotificationManager.class).cancel(ID); }

    @Override public void onReceive(Context c, Intent i) {
        // Solo se quita el aviso si la orden salió; si no, queda para volver a intentar.
        if (Pulsera.de(c).detenerAlarma("botón del teléfono")) quitar(c);
    }
}
