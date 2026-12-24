package com.mochi.twitch.tele;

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
    private boolean newId;

    Store(Context ctx) {
        dir = ctx.getFilesDir();
        cfg = read("config.json");
        st = read("state.json");
        secrets = readSecrets();
        defaults();
        if (newId) saveCfg();
        sinTelegram();
    }

    /** 3.15: los bots ya no existen; su token y el canal no se quedan guardados en la tele. */
    private void sinTelegram() {
        if (quitar(secrets, "telegram_token", "mailbox_channel", "owner_chat")) { saveSecrets(); Log.i("STORE", "Borré las claves de los bots de Telegram"); }
        if (quitar(cfg, "telegram_enabled", "chat_notify")) saveCfg();
        if (quitar(st, "tg_offset", "tg_conflict", "bot_cmds", "last_telegram_ok")) saveState();
    }

    private static boolean quitar(JSONObject o, String... claves) {
        boolean algo = false;
        for (String k : claves) algo |= o.remove(k) != null;
        return algo;
    }

    private void defaults() {
        try {
            put(cfg, "auto_enabled", false);
            cfg.remove("nucleo"); cfg.remove("bot_orders");     // 3.13: núcleo siempre activado, órdenes en el bot siempre apagadas
            put(cfg, "switch_mode", "priority");
            put(cfg, "manual_hold_minutes", 60);
            put(cfg, "schedule_enabled", false);
            put(cfg, "schedule_start", "08:00");
            put(cfg, "schedule_end", "23:00");
            put(cfg, "pluto_alarm_enabled", false);
            put(cfg, "pluto_alarm_time", "07:00");
            put(cfg, "alarm_volume", -1);                       // -1 = no tocar el volumen de la TV
            if (!cfg.has("alarm_days")) cfg.put("alarm_days", new JSONArray("[1,2,3,4,5,6,7]"));   // Calendar: 1 = domingo
            put(cfg, "alarm_youtube_url", "");
            put(cfg, "screenshot_enabled", true);
            put(cfg, "lan_port", 8767);
            if (!cfg.has("channels")) cfg.put("channels", new JSONArray());
            // 2.7: ajustes por aparato (todos apagados: en el Chromecast todo sigue igual)
            if (!cfg.has("kick_channels")) cfg.put("kick_channels", new JSONArray());
            put(cfg, "pieza_mode", false);
            put(cfg, "pieza_resume", "auto");                  // al apagar la tele: "auto" (vuelve solo) o "wait" (espera tu orden)
            put(cfg, "memory_guard", false);
            put(cfg, "memory_guard_max", 3);
            if (!cfg.has("device_id")) { cfg.put("device_id", Long.toHexString(new java.security.SecureRandom().nextLong() & 0xffffffffL)); newId = true; }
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
    /** Las claves van cifradas (Vault) en secrets.enc; un secrets.json viejo se cifra y se borra. */
    private JSONObject readSecrets() {
        File enc = new File(dir, "secrets.enc"), plain = new File(dir, "secrets.json");
        if (enc.exists()) {
            try (FileInputStream in = new FileInputStream(enc)) {
                byte[] data = new byte[(int) enc.length()];
                int off = 0, n;
                while (off < data.length && (n = in.read(data, off, data.length - off)) > 0) off += n;
                return new JSONObject(Vault.open(new String(data, 0, off, "UTF-8")));
            } catch (Exception e) {
                Log.w("STORE", "claves ilegibles: " + e.getClass().getSimpleName() + " · cargalas de nuevo por ADB");
                return new JSONObject();
            }
        }
        JSONObject o = read("secrets.json");
        if (plain.exists() && o.length() > 0) {
            if (writeSecrets(o)) { plain.delete(); Log.i("STORE", "Claves cifradas (secrets.json → secrets.enc)"); }
        }
        return o;
    }

    private synchronized boolean writeSecrets(JSONObject o) {
        File tmp = new File(dir, "secrets.enc.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(Vault.seal(o.toString()).getBytes("UTF-8"));
            out.getFD().sync();
        } catch (Exception e) {
            Log.w("STORE", "no pude cifrar las claves: " + e);
            return false;
        }
        return tmp.renameTo(new File(dir, "secrets.enc"));
    }

    synchronized void saveSecrets() { writeSecrets(secrets); }

    // ── atajos ──
    synchronized boolean bool(String k) { return cfg.optBoolean(k); }
    synchronized String str(String k) { return cfg.optString(k, ""); }
    synchronized void setCfg(String k, Object v) { try { cfg.put(k, v); } catch (Exception ignored) { } saveCfg(); }
    synchronized void setState(String k, Object v) { try { st.put(k, v); } catch (Exception ignored) { } saveState(); }
    synchronized String secret(String k) { return secrets.optString(k, ""); }

    synchronized String[] channels() { return list("channels"); }

    synchronized String[] kickChannels() { return list("kick_channels"); }

    private String[] list(String key) {
        JSONArray a = cfg.optJSONArray(key);
        if (a == null) return new String[0];
        String[] out = new String[a.length()];
        for (int i = 0; i < a.length(); i++) out[i] = a.optString(i);
        return out;
    }
}
