package com.casita.ebook;

import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Solo existe para que Android deje leer las sesiones de música activas (MediaSessionManager).
 * No guarda nada ni corre trabajo propio: avisa al inicio cuando cambia algo.
 */
public class MusicListener extends NotificationListenerService {
    static volatile Runnable onChange;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private static void ping() {
        Runnable r = onChange;
        if (r != null) UI.post(r);
    }

    @Override public void onListenerConnected() { ping(); }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn.getNotification().extras != null
                && sbn.getNotification().extras.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION)) ping();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn.getNotification().extras != null
                && sbn.getNotification().extras.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION)) ping();
    }
}
