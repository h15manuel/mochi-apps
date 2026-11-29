package com.casita.atajo;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Per-day, per-app watch time kept in prefs ("yyyy-MM-dd|pkg" -> ms). */
class ScreenTime {
    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("screentime", Context.MODE_PRIVATE);
    }

    static void add(Context c, String pkg, long ms) {
        if (pkg == null || ms <= 0) return;
        if (ms > 6 * 3600_000L) ms = 6 * 3600_000L; // safety against clock jumps
        SharedPreferences p = prefs(c);
        String day = today();
        SharedPreferences.Editor ed = p.edit();
        if (!day.equals(p.getString("day", ""))) {
            for (String k : p.getAll().keySet()) if (k.contains("|")) ed.remove(k);
            ed.putString("day", day);
            ed.remove("warned");
        }
        String k = day + "|" + pkg;
        ed.putLong(k, p.getLong(k, 0) + ms);
        ed.apply();
    }

    static long total(Context c) {
        long t = 0;
        String day = today();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getKey().startsWith(day + "|") && e.getValue() instanceof Long) t += (Long) e.getValue();
        }
        return t;
    }

    /** [pkg, ms] sorted by time, today only. */
    static List<Object[]> top(Context c) {
        List<Object[]> out = new ArrayList<>();
        String day = today();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getKey().startsWith(day + "|") && e.getValue() instanceof Long) {
                out.add(new Object[]{e.getKey().substring(day.length() + 1), e.getValue()});
            }
        }
        Collections.sort(out, new Comparator<Object[]>() {
            @Override public int compare(Object[] a, Object[] b) { return Long.compare((Long) b[1], (Long) a[1]); }
        });
        return out;
    }

    static int limitHours(Context c) { return prefs(c).getInt("limit", 0); }

    static void setLimit(Context c, int h) { prefs(c).edit().putInt("limit", h).remove("warned").apply(); }

    static String fmt(long ms) {
        long m = ms / 60000;
        if (m < 60) return m + " min";
        return (m / 60) + " h " + (m % 60) + " min";
    }
}
