package com.casita.atajo;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Small most-recently-used list of TV apps, kept in prefs. */
class Recents {
    static void push(Context c, String pkg) {
        SharedPreferences p = c.getSharedPreferences("recents", Context.MODE_PRIVATE);
        List<String> l = get(c);
        l.remove(pkg);
        l.add(0, pkg);
        while (l.size() > 8) l.remove(l.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String s : l) { if (sb.length() > 0) sb.append(','); sb.append(s); }
        p.edit().putString("list", sb.toString()).apply();
    }

    static List<String> get(Context c) {
        String s = c.getSharedPreferences("recents", Context.MODE_PRIVATE).getString("list", "");
        List<String> l = new ArrayList<>();
        for (String x : s.split(",")) if (!x.isEmpty()) l.add(x);
        return l;
    }
}
