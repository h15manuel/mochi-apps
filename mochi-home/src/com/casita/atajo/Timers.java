package com.casita.atajo;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;

/** Sleep timer ("Apagar en…") and kitchen timer, both via AlarmManager. */
public class Timers extends BroadcastReceiver {
    static final String SLEEP = "com.casita.atajo.SLEEP", KITCHEN = "com.casita.atajo.KITCHEN",
            WEATHER = "com.casita.atajo.WEATHER";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("timers", Context.MODE_PRIVATE);
    }

    static PendingIntent pi(Context c, String action) {
        Intent i = new Intent(c, Timers.class).setAction(action);
        return PendingIntent.getBroadcast(c, action.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** minutes <= 0 cancels. Uses wall-clock end time so the panel can show what is left. */
    static void set(Context c, String action, int minutes) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = pi(c, action);
        am.cancel(p);
        if (minutes <= 0) {
            prefs(c).edit().remove(action + ".end").remove(action + ".min").apply();
            return;
        }
        long ms = minutes * 60_000L;
        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + ms, p);
        prefs(c).edit().putLong(action + ".end", System.currentTimeMillis() + ms).putInt(action + ".min", minutes).apply();
    }

    /** Remaining milliseconds, or 0 when not running. */
    static long left(Context c, String action) {
        long end = prefs(c).getLong(action + ".end", 0);
        long l = end - System.currentTimeMillis();
        return l > 0 ? l : 0;
    }

    static int minutes(Context c, String action) {
        return left(c, action) > 0 ? prefs(c).getInt(action + ".min", 0) : 0;
    }

    @Override
    public void onReceive(final Context c, Intent i) {
        String a = i.getAction();
        if (WEATHER.equals(a)) {
            final PendingResult pr = goAsync();
            new Thread(new Runnable() {
                public void run() {
                    try { Weather.refreshNow(c.getApplicationContext()); } catch (Exception ignored) { }
                    pr.finish();
                }
            }).start();
            return;
        }
        prefs(c).edit().remove(a + ".end").remove(a + ".min").apply();
        if (SLEEP.equals(a)) {
            if (HomeKeyService.instance != null) HomeKeyService.instance.sleepNow();
        } else if (KITCHEN.equals(a)) {
            Intent x = new Intent(c, AlertActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(x);
        } else if (a != null && a.startsWith(REMIND)) {
            String hm = a.substring(REMIND.length());
            removeReminder(c, hm);
            c.startActivity(new Intent(c, AlertActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("emoji", "🔔").putExtra("title", "Recordatorio de las " + hm));
        }
    }

    // ---- reminders at a clock time ("HH:mm"), one-shot
    static final String REMIND = "com.casita.atajo.REMIND.";

    static java.util.List<String> reminders(Context c) {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (String s : prefs(c).getString("rem", "").split(",")) if (!s.isEmpty()) l.add(s);
        java.util.Collections.sort(l);
        return l;
    }

    static void saveReminders(Context c, java.util.List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) { if (sb.length() > 0) sb.append(','); sb.append(s); }
        prefs(c).edit().putString("rem", sb.toString()).apply();
    }

    static void addReminder(Context c, int hour, int min) {
        String hm = String.format(java.util.Locale.US, "%02d:%02d", hour, min);
        java.util.Calendar t = java.util.Calendar.getInstance();
        t.set(java.util.Calendar.HOUR_OF_DAY, hour);
        t.set(java.util.Calendar.MINUTE, min);
        t.set(java.util.Calendar.SECOND, 0);
        t.set(java.util.Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(java.util.Calendar.DAY_OF_MONTH, 1);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi(c, REMIND + hm));
        java.util.List<String> l = reminders(c);
        if (!l.contains(hm)) l.add(hm);
        saveReminders(c, l);
    }

    static void removeReminder(Context c, String hm) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, REMIND + hm));
        java.util.List<String> l = reminders(c);
        l.remove(hm);
        saveReminders(c, l);
    }
}
