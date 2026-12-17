package com.mochi.ebook;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Luz frontal: el usuario ve Brillo y Calidez (0–100 %); aquí se convierten a luz fría y cálida (0–255)
 * con una curva perceptual y se mandan al servicio de Bigme. También perfiles y automático por horario.
 */
final class Light {
    static final int MAX_CUSTOM = 6;
    private static final ExecutorService EX = Executors.newSingleThreadExecutor(r -> new Thread(r, "luz"));
    private static final AtomicReference<int[]> PENDING = new AtomicReference<>();
    static final Handler UI = new Handler(Looper.getMainLooper());
    /** El panel se anota para enterarse cuando el automático cambia la calidez. */
    static volatile Runnable onChange;
    private static boolean warnedSettings;

    private Light() {}

    /** Brillo % → total 0..255 con T = 255·(b/100)², nunca por debajo del mínimo visible. */
    static int total(int b, int min) {
        if (b <= 0) return 0;
        int t = (int) Math.round(255 * Math.pow(b / 100.0, 2));
        return Math.min(255, Math.max(Math.max(1, min), t));
    }

    /** {fría, cálida} para un brillo y una calidez. */
    static int[] raw(Store s, int b, int w) {
        int t = total(b, s.lightMin());
        int warm = (int) Math.round(t * Math.max(0, Math.min(100, w)) / 100.0);
        return new int[]{t - warm, warm};
    }

    /** Guarda y aplica (en otro hilo; si llegan varios seguidos, solo el último). */
    static void apply(Context c, int b, int w, String why) {
        Store s = Store.get(c);
        b = Math.max(0, Math.min(100, b));
        w = Math.max(0, Math.min(100, w));
        s.setLight(b, w);
        int[] v = raw(s, b, w);
        PENDING.set(v);
        Context app = c.getApplicationContext();
        Log.i(Bigme.TAG, "luz " + why + ": brillo " + b + " %, calidez " + w + " % -> fría " + v[0] + ", cálida " + v[1]);
        EX.execute(() -> {
            int[] x = PENDING.getAndSet(null);
            if (x == null) return;
            setRaw(app, x[0], x[1]);
        });
    }

    /** Valores crudos (calibración), en el hilo de luz. */
    static void setRawAsync(Context c, int cold, int warm) {
        Context app = c.getApplicationContext();
        PENDING.set(null);
        EX.execute(() -> setRaw(app, cold, warm));
    }

    /** Llama al servicio de Bigme. Solo desde el hilo de luz. */
    static boolean setRaw(Context app, int cold, int warm) {
        Integer a = Bigme.setCold(cold);
        Integer b = Bigme.setWarm(warm);
        syncSettings(app, cold, warm);
        return a != null && b != null;
    }

    /** Intenta dejar el valor también donde lo guarda Bigme, para que su panel quede sincronizado. */
    private static void syncSettings(Context c, int cold, int warm) {
        if (!Settings.System.canWrite(c)) return;
        try {
            Settings.System.putInt(c.getContentResolver(), "screen_brightness_cold", cold);
            Settings.System.putInt(c.getContentResolver(), "screen_brightness_warm", warm);
        } catch (Throwable t) {
            if (!warnedSettings) Log.w(Bigme.TAG, "No se pudo escribir screen_brightness_cold/warm en Settings.System", t);
            warnedSettings = true;
        }
    }

    /** Lee lo que guardó Bigme y lo pasa a {brillo, calidez}; null si no se puede leer. */
    static int[] readSystem(Context c, int fallbackW) {
        try {
            int cold = Settings.System.getInt(c.getContentResolver(), "screen_brightness_cold", -1);
            int warm = Settings.System.getInt(c.getContentResolver(), "screen_brightness_warm", -1);
            if (cold < 0 || warm < 0) return null;
            int t = cold + warm;
            int b = t <= 0 ? 0 : (int) Math.round(100 * Math.sqrt(Math.min(255, t) / 255.0));
            int w = t <= 0 ? fallbackW : (int) Math.round(100.0 * warm / t);
            return new int[]{Math.max(t > 0 ? 1 : 0, b), w};
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------- Perfiles ----------

    static final class Profile {
        String id, name;
        int b, w; // w = -1: no cambia la calidez
        boolean preset;
        Profile(String id, String name, int b, int w, boolean preset) { this.id = id; this.name = name; this.b = b; this.w = w; this.preset = preset; }
    }

    static List<Profile> presets() {
        ArrayList<Profile> l = new ArrayList<>();
        l.add(new Profile("off", "Sin luz", 0, -1, true));
        l.add(new Profile("day", "Día interior", 25, 10, true));
        l.add(new Profile("evening", "Tarde", 25, 50, true));
        l.add(new Profile("night", "Noche", 18, 75, true));
        l.add(new Profile("bed", "Cama", 8, 100, true));
        return l;
    }

    static Profile preset(String id) {
        for (Profile p : presets()) if (p.id.equals(id)) return p;
        return null;
    }

    static List<Profile> profiles(Store s) {
        String js = s.profilesJson();
        if (js.isEmpty()) return presets();
        ArrayList<Profile> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(js);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                l.add(new Profile(o.getString("id"), o.getString("n"), o.getInt("b"), o.getInt("w"), o.optBoolean("p")));
            }
        } catch (Exception e) {
            return presets();
        }
        return l;
    }

    static void save(Store s, List<Profile> l) {
        JSONArray a = new JSONArray();
        try {
            for (Profile p : l) a.put(new JSONObject().put("id", p.id).put("n", p.name).put("b", p.b).put("w", p.w).put("p", p.preset));
        } catch (Exception ignored) { }
        s.setProfilesJson(a.toString());
    }

    // ---------- Automático por horario ----------

    /** Calidez según la hora: día 10 %, la hora antes de dormir sube cada 30 min, noche 100 %. */
    static int warmthFor(Store s, Calendar now) {
        int m = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int wake = s.wakeMin(), bed = s.bedMin();
        int sinceWake = (m - wake + 1440) % 1440;
        int bedFromWake = (bed - wake + 1440) % 1440;
        if (bedFromWake == 0 || sinceWake >= bedFromWake) return 100;
        int toBed = bedFromWake - sinceWake;
        int day = 10;
        if (toBed > 60) return day;
        if (toBed > 30) return day + (100 - day) / 3;       // 1 h antes: 40 %
        return day + (100 - day) * 2 / 3;                   // 30 min antes: 70 %
    }

    /**
     * Automático por horario (la Bigme no tiene sensor de luz real): solo cambia la CALIDEZ, nunca el brillo.
     * Se aplica ahora y se programa una alarma para el próximo cambio de tramo (1 h y 30 min antes de dormir,
     * la hora de dormir y la de despertar). Nada queda corriendo entre una alarma y otra.
     */
    static void applySchedule(Context c) {
        Context app = c.getApplicationContext();
        Store s = Store.get(app);
        if (!s.lightAuto()) {
            cancelAlarm(app);
            return;
        }
        int w = warmthFor(s, Calendar.getInstance());
        if (w != s.lightW()) {
            apply(app, s.lightB(), w, "automática por horario");
            Runnable r = onChange;
            if (r != null) UI.post(r);
        }
        scheduleNext(app, s);
    }

    private static PendingIntent alarmIntent(Context c) {
        Intent i = new Intent(c, LightAlarm.class);
        return PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancelAlarm(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(alarmIntent(c));
    }

    /** Próximo cambio de tramo (en milisegundos del reloj). */
    static long nextChange(Store s, Calendar now) {
        int bed = s.bedMin(), wake = s.wakeMin();
        int[] marks = {wake, (bed - 60 + 1440) % 1440, (bed - 30 + 1440) % 1440, bed};
        int m = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int best = 1440;
        for (int k : marks) {
            int d = (k - m + 1440) % 1440;
            if (d == 0) d = 1440;
            best = Math.min(best, d);
        }
        Calendar t = (Calendar) now.clone();
        t.set(Calendar.SECOND, 5);
        t.set(Calendar.MILLISECOND, 0);
        t.add(Calendar.MINUTE, best);
        return t.getTimeInMillis();
    }

    private static void scheduleNext(Context c, Store s) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long at = nextChange(s, Calendar.getInstance());
        // RTC sin despertar: si la pantalla está apagada se aplica al encenderla (o al volver a Inicio).
        am.setExactAndAllowWhileIdle(AlarmManager.RTC, at, alarmIntent(c));
        Log.i(Bigme.TAG, "luz automática: próximo cambio " + new java.text.SimpleDateFormat("dd/MM HH:mm", Fs.ES).format(new java.util.Date(at)));
    }
}
