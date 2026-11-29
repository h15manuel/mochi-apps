package com.casita.atajo;

import android.content.Context;
import android.content.SharedPreferences;

/** Camera settings (TP-Link Tapo RTSP). Stored only in this app's private storage; never logged. */
final class Cam {
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("cam", Context.MODE_PRIVATE);
    }

    static boolean configured(Context c) {
        SharedPreferences p = prefs(c);
        return !p.getString("ip", "").isEmpty() && !p.getString("user", "").isEmpty() && !p.getString("pass", "").isEmpty();
    }

    /** pass == null keeps the stored password. */
    static void save(Context c, String ip, String user, String pass) {
        SharedPreferences.Editor e = prefs(c).edit().putString("ip", ip).putString("user", user);
        if (pass != null) e.putString("pass", pass);
        e.apply();
    }

    /** hd: stream1 (full quality) for full screen, stream2 (low) for the small preview. */
    static String url(Context c, boolean hd) {
        SharedPreferences p = prefs(c);
        String ip = p.getString("ip", "");
        if (ip.indexOf(':') < 0) ip += ":554";
        return "rtsp://" + p.getString("user", "") + ":" + p.getString("pass", "") + "@" + ip + "/" + (hd ? "stream1" : "stream2");
    }
}
