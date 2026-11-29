package com.casita.atajo;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** Weather from Open-Meteo (no API key); location from the TV's public IP, cached for a day. */
class Weather {
    static final long WEATHER_TTL = 30 * 60 * 1000L;
    static final long PLACE_TTL = 24 * 60 * 60 * 1000L;

    static class Data {
        String city;
        double temp, max, min;
        int code;
        boolean day;
        String[] hours = new String[0];
        int[] hourCodes = new int[0];
        double[] hourTemps = new double[0];
        boolean[] hourDay = new boolean[0];
        String[] days = new String[0];
        int[] dayCodes = new int[0];
        double[] dayMax = new double[0], dayMin = new double[0];
    }

    static class Place {
        String name, detail;
        double lat, lon;
    }

    /** City search (Open-Meteo geocoding). Call off the UI thread. */
    static java.util.List<Place> search(String q) throws Exception {
        String url = "https://geocoding-api.open-meteo.com/v1/search?count=6&language=es&format=json&name="
                + java.net.URLEncoder.encode(q, "UTF-8");
        JSONObject o = new JSONObject(get(url));
        java.util.List<Place> out = new java.util.ArrayList<>();
        JSONArray r = o.optJSONArray("results");
        if (r == null) return out;
        for (int i = 0; i < r.length(); i++) {
            JSONObject x = r.getJSONObject(i);
            Place p = new Place();
            p.name = x.optString("name");
            String a = x.optString("admin1", ""), c = x.optString("country", "");
            p.detail = a.isEmpty() ? c : a + ", " + c;
            p.lat = x.getDouble("latitude");
            p.lon = x.getDouble("longitude");
            out.add(p);
        }
        return out;
    }

    static void setPlace(Context ctx, Place pl) {
        ctx.getSharedPreferences("weather", Context.MODE_PRIVATE).edit()
                .putLong("lat", Double.doubleToLongBits(pl.lat)).putLong("lon", Double.doubleToLongBits(pl.lon))
                .putString("city", pl.name).putLong("place_t", Long.MAX_VALUE / 2).putBoolean("manual", true)
                .remove("json").putLong("t", 0).apply();
    }

    static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "PanelTV/1.0");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    /** Returns cached data immediately if fresh; otherwise fetches (call off the UI thread). */
    static Data load(Context ctx, boolean allowNetwork) {
        return load(ctx, allowNetwork, false);
    }

    /** Update interval in hours: 1, 5, or 0 = only when the user asks. */
    static int intervalHours(Context ctx) {
        return ctx.getSharedPreferences("weather", Context.MODE_PRIVATE).getInt("interval", 1);
    }

    static void setInterval(Context ctx, int hours) {
        ctx.getSharedPreferences("weather", Context.MODE_PRIVATE).edit().putInt("interval", hours).apply();
        schedule(ctx);
    }

    static long updatedAt(Context ctx) {
        return ctx.getSharedPreferences("weather", Context.MODE_PRIVATE).getLong("t", 0);
    }

    /** Ignore the cache and fetch now (off the UI thread). */
    static Data refreshNow(Context ctx) {
        return load(ctx, true, true); // "retried" = force a network fetch even in manual mode
    }

    /** Background refresh with an inexact alarm, so the data is fresh when the panel opens. */
    static void schedule(Context ctx) {
        android.app.AlarmManager am = (android.app.AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        android.app.PendingIntent pi = Timers.pi(ctx, Timers.WEATHER);
        am.cancel(pi);
        int h = intervalHours(ctx);
        if (h <= 0) return;
        long ms = h * 3600_000L;
        am.setInexactRepeating(android.app.AlarmManager.ELAPSED_REALTIME, android.os.SystemClock.elapsedRealtime() + ms, ms, pi);
    }

    static Data load(Context ctx, boolean allowNetwork, boolean retried) {
        if (retried) allowNetwork = true;
        android.content.SharedPreferences pv = ctx.getSharedPreferences("weather", Context.MODE_PRIVATE);
        if (pv.getInt("ver", 0) < 2) pv.edit().remove("json").putLong("t", 0).putInt("ver", 2).apply(); // switched to ECMWF
        SharedPreferences p = ctx.getSharedPreferences("weather", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        String json = p.getString("json", null);
        int hours = intervalHours(ctx);
        long age = now - p.getLong("t", 0);
        boolean fresh = json != null && (retried ? false : (hours == 0 || age < hours * 3600_000L));
        if (json == null) fresh = false;
        if (!fresh && allowNetwork) {
            try {
                double lat, lon;
                String city;
                if (now - p.getLong("place_t", 0) < PLACE_TTL && p.contains("lat")) {
                    lat = Double.longBitsToDouble(p.getLong("lat", 0));
                    lon = Double.longBitsToDouble(p.getLong("lon", 0));
                    city = p.getString("city", "");
                } else {
                    JSONObject ip = new JSONObject(get("https://ipwho.is/?fields=city,latitude,longitude"));
                    lat = ip.getDouble("latitude");
                    lon = ip.getDouble("longitude");
                    city = ip.optString("city", "");
                    p.edit().putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon))
                            .putString("city", city).putLong("place_t", now).apply();
                }
                String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                        + "&current=temperature_2m,weather_code,is_day"
                        + "&hourly=temperature_2m,weather_code,is_day"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
                        + "&timezone=auto&forecast_days=5&models=ecmwf_ifs";
                json = get(url);
                p.edit().putString("json", json).putLong("t", now).apply();
            } catch (Exception e) {
                // keep stale cache if any
            }
        }
        if (json == null) return null;
        try {
            return parse(json, p.getString("city", ""));
        } catch (Exception e) {
            // cached data from an older format: drop it and fetch again
            p.edit().remove("json").putLong("t", 0).apply();
            return allowNetwork && !retried ? load(ctx, true, true) : null;
        }
    }

    static Data parse(String json, String city) throws Exception {
        JSONObject o = new JSONObject(json);
        Data d = new Data();
        d.city = city;
        JSONObject cur = o.getJSONObject("current");
        d.temp = cur.getDouble("temperature_2m");
        d.code = cur.getInt("weather_code");
        d.day = cur.optInt("is_day", 1) == 1;
        JSONObject daily = o.getJSONObject("daily");
        d.max = daily.getJSONArray("temperature_2m_max").getDouble(0);
        d.min = daily.getJSONArray("temperature_2m_min").getDouble(0);

        JSONObject h = o.getJSONObject("hourly");
        JSONArray times = h.getJSONArray("time");
        String curTime = cur.getString("time").substring(0, 13); // yyyy-MM-ddTHH
        int idx = 0;
        for (int i = 0; i < times.length(); i++) {
            if (times.getString(i).startsWith(curTime)) { idx = i; break; }
        }
        JSONArray dt = daily.getJSONArray("time");
        int nd = Math.min(4, dt.length() - 1);
        d.days = new String[nd];
        d.dayCodes = new int[nd];
        d.dayMax = new double[nd];
        d.dayMin = new double[nd];
        java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        java.text.SimpleDateFormat outF = new java.text.SimpleDateFormat("EEE", new java.util.Locale("es", "CL"));
        for (int k = 0; k < nd; k++) {
            String day = outF.format(in.parse(dt.getString(k + 1))).replace(".", "");
            d.days[k] = Character.toUpperCase(day.charAt(0)) + day.substring(1);
            d.dayCodes[k] = daily.getJSONArray("weather_code").getInt(k + 1);
            d.dayMax[k] = daily.getJSONArray("temperature_2m_max").getDouble(k + 1);
            d.dayMin[k] = daily.getJSONArray("temperature_2m_min").getDouble(k + 1);
        }
        int n = 5, step = 2;
        d.hours = new String[n];
        d.hourCodes = new int[n];
        d.hourTemps = new double[n];
        d.hourDay = new boolean[n];
        for (int k = 0; k < n; k++) {
            int i = Math.min(idx + step * (k + 1), times.length() - 1);
            d.hours[k] = times.getString(i).substring(11, 13) + " h";
            d.hourCodes[k] = h.getJSONArray("weather_code").getInt(i);
            d.hourTemps[k] = h.getJSONArray("temperature_2m").getDouble(i);
            d.hourDay[k] = h.getJSONArray("is_day").getInt(i) == 1;
        }
        return d;
    }

    static String text(int c) {
        if (c == 0) return "Despejado";
        if (c == 1) return "Mayormente despejado";
        if (c == 2) return "Parcialmente nublado";
        if (c == 3) return "Nublado";
        if (c == 45 || c == 48) return "Niebla";
        if (c >= 51 && c <= 57) return "Llovizna";
        if (c >= 61 && c <= 67) return "Lluvia";
        if (c >= 71 && c <= 77) return "Nieve";
        if (c >= 80 && c <= 82) return "Chubascos";
        if (c == 85 || c == 86) return "Chubascos de nieve";
        if (c >= 95) return "Tormenta";
        return "—";
    }

    static String emoji(int c, boolean day) {
        if (c == 0) return day ? "☀️" : "🌙";
        if (c == 1) return day ? "🌤️" : "🌙";
        if (c == 2) return day ? "⛅" : "☁️";
        if (c == 3) return "☁️";
        if (c == 45 || c == 48) return "🌫️";
        if (c >= 51 && c <= 57) return "🌦️";
        if (c >= 61 && c <= 67) return "🌧️";
        if (c >= 71 && c <= 77) return "🌨️";
        if (c >= 80 && c <= 82) return "🌦️";
        if (c == 85 || c == 86) return "🌨️";
        if (c >= 95) return "⛈️";
        return "🌡️";
    }
}
