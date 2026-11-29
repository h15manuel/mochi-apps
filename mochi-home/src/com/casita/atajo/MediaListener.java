package com.casita.atajo;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Lets the panel read media sessions and the current notifications. */
public class MediaListener extends NotificationListenerService {
    static MediaListener inst;
    static Runnable onChange;

    @Override public void onListenerConnected() { inst = this; fire(); }
    @Override public void onDestroy() { if (inst == this) inst = null; super.onDestroy(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { fire(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { fire(); }

    static void fire() {
        Runnable r = onChange;
        if (r != null) r.run();
    }

    static StatusBarNotification[] list() {
        try {
            return inst != null ? inst.getActiveNotifications() : new StatusBarNotification[0];
        } catch (Exception e) {
            return new StatusBarNotification[0];
        }
    }
}
