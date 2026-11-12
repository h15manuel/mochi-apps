package com.casita.hija;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/**
 * Configuración (lo que elige la persona) y estado (lo que recuerda la app),
 * en JSON dentro de la carpeta privada. Escritura atómica: archivo .tmp + rename.
 */
final class Store {
    final JSONObject cfg;
    final JSONObject st;
    final JSONObject secrets;
    private final File dir;

    Store(Context ctx) {
        dir = ctx.getFilesDir();
        cfg = read("config.json");
        st = read("state.json");
        secrets = read("secrets.json");
        defaults();
    }

    private void defaults() {
        try {
            put(cfg, "auto_enabled", false);
            put(cfg, "switch_mode", "priority");
            put(cfg, "manual_hold_minutes", 60);
            put(cfg, "schedule_enabled", false);
            put(cfg, "schedule_start", "08:00");
            put(cfg, "schedule_end", "23:00");
            put(cfg, "pluto_alarm_enabled", false);
            put(cfg, "pluto_alarm_time", "07:00");
            put(cfg, "alarm_youtube_url", "");
            put(cfg, "screenshot_enabled", true);
            put(cfg, "lan_port", 8767);
            if (!cfg.has("channels")) cfg.put("channels", new JSONArray());
        } catch (Exception ignored) { }
    }

    private static void put(JSONObject o, String k, Object v) throws Exception { if (!o.has(k)) o.put(k, v); }

    private JSONObject read(String name) {
        File f = new File(dir, name);
        if (!f.exists()) return new JSONObject();
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] data = new byte[(int) f.length()];
            int off = 0, n;
            while (off < data.length && (n = in.read(data, off, data.length - off)) > 0) off += n;
            return new JSONObject(new String(data, 0, off, "UTF-8"));
        } catch (Exception e) {
            Log.w("STORE", name + " ilegible: " + e);
            return new JSONObject();
        }
    }

    private synchronized void write(String name, JSONObject o) {
        File tmp = new File(dir, name + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(o.toString(1).getBytes("UTF-8"));
            out.getFD().sync();
        } catch (Exception e) {
            Log.w("STORE", "no pude guardar " + name + ": " + e);
            return;
        }
        if (!tmp.renameTo(new File(dir, name))) Log.w("STORE", "rename " + name);
    }

    synchronized void saveCfg() { write("config.json", cfg); }
    synchronized void saveState() { write("state.json", st); }
    synchronized void saveSecrets() { write("secrets.json", secrets); }

    // ── atajos ──
    synchronized boolean bool(String k) { return cfg.optBoolean(k); }
    synchronized String str(String k) { return cfg.optString(k, ""); }
    synchronized void setCfg(String k, Object v) { try { cfg.put(k, v); } catch (Exception ignored) { } saveCfg(); }
    synchronized void setState(String k, Object v) { try { st.put(k, v); } catch (Exception ignored) { } saveState(); }
    synchronized String secret(String k) { return secrets.optString(k, ""); }

    synchronized String[] channels() {
        JSONArray a = cfg.optJSONArray("channels");
        if (a == null) return new String[0];
        String[] out = new String[a.length()];
        for (int i = 0; i < a.length(); i++) out[i] = a.optString(i);
        return out;
    }
}
