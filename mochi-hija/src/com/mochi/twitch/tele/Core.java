package com.mochi.twitch.tele;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** El «cerebro»: estado para la app del celular, órdenes, Twitch automático y temperatura. */
final class Core {
    static final String VERSION = "3.14.0";
    /** Versión del protocolo con Mochi TV (ver protocolo/PROTOCOLO.md). */
    static final int PROTO = 24;
    final Store store;
    final Twitch twitch;
    final Kick kick;
    final Device device;
    final Apps apps;
    final ExecutorService pool = Executors.newCachedThreadPool();
    private final Object wake = new Object();
    volatile boolean running = true;
    boolean isRunning() { return running; }
    private volatile Boolean playingCache;
    private volatile long playingAt;
    /** Tras un reinicio, el automático espera a que Shizuku y Twitch estén listos antes de retomar. */
    private volatile boolean bootSettled = true;
    /** El despertador está usando HDMI-CEC: no apagarlo hasta este momento (elapsedRealtime). */
    private volatile long cecHoldUntil;
    private volatile boolean alarmBusy;
    Telegram telegram;
    final Buzon buzon;            // 3.14: órdenes y avisos fuera del Wi‑Fi, iguales por Casa y por Telegram
    final Casa casa;              // 3.14: conexión con Mochi TV por Cloudflare
    EventSub eventsub;
    final Pairing pairing;
    final Pieza pieza;
    final Guard guard;
    final Peers peers;
    final Teclas teclas;
    final Llave llave;
    final PuenteDirecto puente;   // 3.5: la tele conectada sola a Mochi Puente (Cloudflare)
    final Context ctx;

    Core(Context ctx) {
        Log.init(ctx.getFilesDir());
        Log.i("ARRANQUE", "Mochi Hija " + VERSION + " · " + android.os.Build.MODEL + " · Android " + android.os.Build.VERSION.RELEASE);
        store = new Store(ctx);
        AdbLocal.init(store);   // 3.2: llave sin Shizuku en teles con ADB de puerto fijo
        NucleoLauncher.init(ctx);   // 3.3: núcleo propio (reemplaza a Shizuku)
        twitch = new Twitch(store);
        device = new Device(ctx);
        device.setStore(store);
        kick = new Kick(store);
        device.setKick(kick);
        apps = new Apps(this, ctx);
        this.ctx = ctx.getApplicationContext();
        Cards.init(ctx);
        telegram = new Telegram(this);
        buzon = new Buzon(this);
        casa = new Casa(this);
        eventsub = new EventSub(this);
        pairing = new Pairing(this);
        pieza = new Pieza(this);
        guard = new Guard(this);
        peers = new Peers(this);
        teclas = new Teclas(this);
        llave = new Llave(this);
        puente = new PuenteDirecto(this);
        if (pieza.enabled() || guard.enabled()) Log.i("ARRANQUE", "Tele compartida: " + (pieza.enabled() ? "sí" : "no") + " · guardián de memoria: " + (guard.enabled() ? "máx. " + guard.max() : "no"));
    }

    void start() {
        String boot = bootId(), lastBoot = store.st.optString("boot_id");
        boolean rebooted = !lastBoot.isEmpty() && !boot.isEmpty() && !lastBoot.equals(boot);
        synchronized (store) {
            store.st.remove("remote_auto_paused");   // la pausa sin fin de la 1.3 ya no existe
            store.st.remove("kick_method");          // formas de abrir Kick de 2.12–2.14, reemplazadas por el puente
            if (rebooted) store.st.remove("vol_api");   // 3.9: la salida de audio pudo cambiar (ARC, Bluetooth): se vuelve a aprender
        }
        store.saveState();
        if (rebooted) {
            bootSettled = false;
            thread1("reanudar", this::resumeAfterBoot);
        }
        thread1("reparto", peers::hello);
        thread("auto", this::autoLoop);
        thread("temp", this::tempLoop);
        thread("vigila", this::watchLoop);
        thread("alarm", this::alarmLoop);
        thread("alive", this::aliveLoop);
        thread("pulse", this::pulseLoop);
        thread("pieza", pieza::tick);
        thread1("teclas", teclas::loop);
        thread("guardian", guard::tick);
        thread("puente", puente::loop);
        thread("casa", casa::loop);
        pool.execute(this::checkReboot);
        pool.execute(() -> { sleep(15_000); apps.reportSelfUpdate(); });
        telegram.start();
        eventsub.start();
    }

    // ── direcciones y textos ────────────────────────────────────────────────
    String lanAddress() {
        try {
            for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces()))
                for (java.net.InetAddress a : java.util.Collections.list(ni.getInetAddresses()))
                    if (a instanceof java.net.Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress() + ":" + store.cfg.optInt("lan_port", 8767);
        } catch (Exception ignored) { }
        return null;
    }

    /** Cómo se llama este aparato en los avisos («Chromecast», «TV-Box pieza»…). */
    String label() {
        String n = store.cfg.optString("device_name", "").trim();
        return n.isEmpty() ? Pairing.deviceName(ctx) : n;
    }

    String deviceId() { return store.cfg.optString("device_id", ""); }

    String statusText() {
        JSONArray h = store.st.optJSONArray("temp_history");
        String temp = "sin datos";
        try { if (h != null && h.length() > 0) temp = Math.round(h.getJSONArray(h.length() - 1).getDouble(1)) + " °C (se frena a los 88 °C)"; } catch (Exception ignored) { }
        boolean auto = store.cfg.optBoolean("auto_enabled");
        String watching = store.st.optString("confirmed_channel", "");
        if (watching.isEmpty() && store.st.has("kick_confirmed")) watching = store.st.optString("kick_confirmed") + " (Kick)";
        long conflict = store.st.optLong("tg_conflict");
        return "📺 Mochi Hija " + VERSION + " · " + label() + "\n"
                + "Viendo: " + (watching.isEmpty() ? "nada confirmado" : watching) + "\n"
                + "Automático (Twitch + Kick): " + (!auto ? "desactivado" : pieza.blocksAuto() ? "en pausa (tele en uso)" : autoPaused() ? "en pausa por uso manual" : "activado") + "\n"
                + "Listas: " + store.channels().length + " de Twitch · " + store.kickChannels().length + " de Kick" + (kick.lastError.isEmpty() ? "" : " (⚠️ " + kick.lastError + ")") + "\n"
                + (pieza.enabled() ? "📺 Tele compartida: " + pieza.stateText() + "\n"
                        : "Despertador: " + (store.cfg.optBoolean("pluto_alarm_enabled") ? store.cfg.optString("pluto_alarm_time") : "desactivado") + "\n")
                + (guard.enabled() ? "🧹 Memoria: máximo " + guard.max() + " apps · " + (guard.lastText.isEmpty() ? "revisando…" : guard.lastText) + "\n" : "")
                + "🔀 Reparto entre teles: " + peers.text() + "\n"
                + "🌡 Chip: " + temp + "\n"
                + "Llave: " + (Shell.ready() ? Shell.modeText() + " ✓" : "no responde" + (llave.normal() ? " · tele normal (el control y Google Home la prenden)" : ""))
                + (System.currentTimeMillis() / 1000 - conflict < 3600 ? "\n⚠️ Otro aparato está usando este mismo bot de Telegram" : "");
    }

    private void notify(String text) { telegram.text(text); }

    // ── señal de vida y aviso de reinicio ───────────────────────────────────
    /** Última llave que funcionó: "shizuku" o "adb" (puerto fijo). */
    private volatile String lastMode = "";

    private void aliveLoop() {
        long downSince = 0;
        boolean warned = false;
        while (running) {
            store.setState("last_alive_at", System.currentTimeMillis() / 1000);
            boolean ok = Shell.ready();
            String mode = Shell.mode();
            if (ok && !mode.equals(lastMode)) {
                if (!lastMode.isEmpty() || mode.equals("adb")) Log.i("LLAVE", "La llave ahora es " + Shell.modeText());
                lastMode = mode;
            }
            if (!ok && downSince == 0) downSince = System.currentTimeMillis();
            if (!ok && !warned && System.currentTimeMillis() - downSince > 90_000) {
                warned = true;
                try { buzon.event("shizuku", new JSONObject().put("ok", false).put("mode", lastMode).put("kind", AdbLocal.kind)); } catch (Exception ignored) { }
                notify("nucleo".equals(lastMode)
                        ? "⚠️ Se cayó el núcleo de la tele: intento encenderlo otra vez solo."
                        : "adb".equals(lastMode)
                        ? "⚠️ Se cortó el ADB de la tele (puerto " + AdbLocal.port + "): no se puede controlar. Si la tele se reinició, vuelve a activar la depuración por red (ADB) en sus opciones de desarrollador."
                        : "⚠️ La tele no puede ejecutar órdenes. Intento recuperarla sola.");
            }
            try { NucleoLauncher.tick(store); } catch (Exception e) { Log.w("NUCLEO", "tick: " + e.getClass().getSimpleName()); }
            try { llave.tick(ok, ok ? 0 : System.currentTimeMillis() - downSince); } catch (Exception e) { Log.w("SHIZUKU", "llave: " + e); }
            if (ok) {
                if (warned) {
                    try { buzon.event("shizuku", new JSONObject().put("ok", true).put("mode", Shell.mode())); } catch (Exception ignored) { }
                    notify("✅ Volvió la llave (" + Shell.modeText() + "): la tele se puede controlar de nuevo.");
                }
                downSince = 0;
                warned = false;
            }
            napAlive(60_000);
        }
    }

    // 3.4.2: la vuelta de aliveLoop se puede adelantar (si el núcleo se cae, no se espera el minuto entero).
    private static final Object ALIVE_WAKE = new Object();
    private static boolean aliveWakeFlag;

    /** Despierta aliveLoop ya (lo usa NucleoLauncher.kick). */
    static void wakeAlive() { synchronized (ALIVE_WAKE) { aliveWakeFlag = true; ALIVE_WAKE.notifyAll(); } }

    private void napAlive(long ms) {
        synchronized (ALIVE_WAKE) {
            long end = System.currentTimeMillis() + ms;
            while (!aliveWakeFlag && running) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                try { ALIVE_WAKE.wait(left); } catch (InterruptedException e) { break; }
            }
            aliveWakeFlag = false;
        }
    }

    private static String bootId() {
        try (java.io.FileInputStream in = new java.io.FileInputStream("/proc/sys/kernel/random/boot_id")) {
            return new String(Net.readAll(in), "UTF-8").trim();
        } catch (Exception e) { return ""; }
    }

    private static String clock(long sec) {
        return sec <= 0 ? "—" : new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date(sec * 1000));
    }

    /**
     * Si la tele se reinició con el automático encendido: espera a que Shizuku vuelva, deja pasar
     * al menos 2 minutos desde el arranque (Twitch y la red terminan de levantar) y vuelve a abrir el directo.
     */
    private void resumeAfterBoot() {
        try {
            synchronized (store) {
                store.st.remove("confirmed_channel");   // lo de antes del corte ya no está en pantalla
                store.st.remove("last_auto_channel");
                store.st.remove("auto_open_tries");
                store.st.put("manual_hold_until", 0);
            }
            store.saveState();
            peers.clearMine();
            Log.i("REINICIO", "Espero la llave para retomar el automático");
            long t0 = android.os.SystemClock.elapsedRealtime();
            while (!Shell.ready() && android.os.SystemClock.elapsedRealtime() - t0 < 10 * 60_000) sleep(5000);
            long readyAt = android.os.SystemClock.elapsedRealtime();
            long target = Math.max(120_000, readyAt + 30_000);
            while (android.os.SystemClock.elapsedRealtime() < target) sleep(5000);
            Log.i("REINICIO", "Listo: " + (store.cfg.optBoolean("auto_enabled") ? "retomo el automático" : "el automático está apagado")
                    + (Shell.ready() ? "" : " (la llave todavía no responde)"));
        } catch (Exception e) {
            Log.w("REINICIO", "retomar: " + e);
        } finally {
            bootSettled = true;
            wakeUp();
        }
    }

    private void checkReboot() {
        String boot = bootId(), last = store.st.optString("boot_id");
        store.setState("boot_id", boot);
        if (last.isEmpty() || last.equals(boot)) return;
        long aliveAt = store.st.optLong("last_alive_at");
        long bootAt = System.currentTimeMillis() / 1000 - android.os.SystemClock.elapsedRealtime() / 1000;
        for (int i = 0; i < 40 && !Shell.ready(); i++) sleep(3000);
        String reason = Shell.ready() ? device.bootReason() : "no pude leerlo";
        String before = "—";
        JSONArray h = store.st.optJSONArray("temp_history");
        try {
            for (int i = h == null ? -1 : h.length() - 1; i >= 0; i--) {
                JSONArray e = h.getJSONArray(i);
                if (e.getLong(0) <= aliveAt + 30) { before = Math.round(e.getDouble(1)) + " °C"; break; }
            }
        } catch (Exception ignored) { }
        double[] t = Shell.ready() ? device.temperatures() : null;
        String now = t == null ? "—" : Math.round(t[0]) + " °C";
        Log.i("REINICIO", "corte≈" + clock(aliveAt) + " arranque " + clock(bootAt) + " motivo " + reason + " temp " + before + " → " + now);
        try {
            buzon.event("reboot", new JSONObject().put("cut", aliveAt).put("back", bootAt).put("before", before).put("now", now)
                    .put("reason", reason.isEmpty() ? "sin registro" : reason).put("shizuku", Shell.ready()));
        } catch (Exception ignored) { }
        if (!telegram.chatNotices()) return;
        byte[] card = Cards.reboot(label(), clock(aliveAt), clock(bootAt), before, now, reason.isEmpty() ? "sin registro" : reason);
        telegram.card(card, "⚡ " + label() + " se reinició. Ya estoy de vuelta" + (Shell.ready() ? "." : ", pero todavía no puedo ejecutar órdenes."), null);
    }

    // ── despertador ─────────────────────────────────────────────────────────
    private void alarmLoop() {
        while (running) {
            try {
                // Tele compartida: nunca tocar CEC (el despertador suena «callado», sin prender la tele)
                if (!pieza.enabled() && store.st.optBoolean("cec_cleanup_pending") && !alarmBusy
                        && android.os.SystemClock.elapsedRealtime() > cecHoldUntil && Shell.ready()) setCec(false);
                Calendar c = Calendar.getInstance();
                String hhmm = String.format(java.util.Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
                String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(c.getTime());
                if (store.cfg.optBoolean("pluto_alarm_enabled") && hhmm.equals(store.cfg.optString("pluto_alarm_time"))
                        && alarmDay(c.get(Calendar.DAY_OF_WEEK)) && !today.equals(store.st.optString("alarm_last_day"))) {
                    store.setState("alarm_last_day", today);
                    runAlarm();
                }
            } catch (Exception e) { Log.w("ALARMA", e.toString()); }
            sleep(5000);
        }
    }

    /** ¿El despertador suena este día? (Calendar: 1 = domingo … 7 = sábado) */
    private boolean alarmDay(int dow) {
        org.json.JSONArray days = store.cfg.optJSONArray("alarm_days");
        if (days == null) return true;
        for (int i = 0; i < days.length(); i++) if (days.optInt(i) == dow) return true;
        return false;
    }

    /**
     * Deja la TV en [level] por HDMI‑CEC: con el control de volumen por CEC activo, las teclas de volumen
     * del Chromecast le llegan a la TV. No hay forma estándar de fijar un número, así que se baja a 0 y se sube.
     * Todo en un solo proceso (`input keyevent` acepta varias teclas) para que sea rápido.
     */
    private void setTvVolume(int level) {
        String before = Shell.run("cmd hdmi_control cec_setting get volume_control_enabled", 8).text();
        // Probado a mano: activar, esperar 2 s (Android tarda en tomar el ajuste) y recién ahí mandar las teclas.
        // Las teclas van de a 5 con pausa, para que la TV no se pierda ninguna por el cable.
        StringBuilder sh = new StringBuilder("cmd hdmi_control cec_setting set volume_control_enabled 1; sleep 2; ");
        // Bajar a 0: de a 10 teclas con pausas cortas (en 0 la TV ignora las de más, no hace falta ir lento).
        for (int i = 0; i < 10; i++) sh.append("input keyevent 25 25 25 25 25 25 25 25 25 25; sleep 0.15; ");
        sh.append("sleep 0.6; ");
        // Subir: de a 5 con pausa, para que no se pierda ninguna y quede justo en el número.
        for (int left = level; left > 0; left -= 5) {
            sh.append("input keyevent");
            for (int k = 0; k < Math.min(5, left); k++) sh.append(" 24");
            sh.append("; sleep 0.2; ");
        }
        Shell.Result r = Shell.run(sh.toString(), 150);
        Log.i("VOLUMEN", "TV → " + level + (r.code == 0 ? "" : " (falló: " + r.text() + ")"));
        if (before.replace(" ", "").contains("=0")) Shell.run("cmd hdmi_control cec_setting set volume_control_enabled 0", 8);
    }

    /** Orden «tv_volume»: deja la TV en un nivel ahora (para probar sin correr el despertador). */
    /** «input keyevent 24 24 24…» en un solo proceso: rápido aunque sean muchas. */
    private static String teclasVolumen(int code, int veces) {
        StringBuilder b = new StringBuilder("input keyevent");
        for (int i = 0; i < veces; i++) b.append(' ').append(code);
        return b.toString();
    }

    /** Audio de Android (sin procesos de shell: instantáneo). */
    private android.media.AudioManager audio() { return (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE); }

    /**
     * 3.9: ¿el volumen de música de Android ES el de la tele? Se aprende una vez: si al apretar las teclas de volumen el
     * número de Android se movió justo lo mismo (escala 0-100), quedan unidos y desde ahí el volumen se pone directo,
     * sin teclas ni procesos (milisegundos). Si alguna vez no cuadra, se olvida y vuelven las teclas.
     */
    private boolean volumenUnido() { return store.st.optBoolean("vol_api"); }

    /** Pone el volumen directo por la API de audio y lo comprueba. */
    private boolean volumenPorApi(int level) {
        android.media.AudioManager am = audio();
        if (am == null || am.getStreamMaxVolume(3) != 100) return false;
        am.setStreamVolume(3, level, android.media.AudioManager.FLAG_SHOW_UI);
        return am.getStreamVolume(3) == level;
    }

    /**
     * 3.9: volumen exacto en la propia tele (TCL), rápido. 1) Si ya se sabe que Android y la tele van unidos, directo por
     * la API. 2) Si no, lee el volumen y aprieta solo la diferencia en un proceso (de 15 a 4 = 11 toques) y lo comprueba;
     * si cuadró, aprende que van unidos. 3) Si no cuadra, el camino seguro de la 3.8 (bajar a 0 y subir).
     */
    private String volumenEnLaTele(int level) {
        synchronized (device.lock) {
            if (volumenUnido()) {
                if (volumenPorApi(level)) return "🔊 Volumen de la tele en " + level;
                store.setState("vol_api", false);
                Log.w("VOLUMEN", "la API de audio no cuadró: vuelvo a las teclas");
            }
            android.media.AudioManager am = audio();
            if (am != null && am.getStreamMaxVolume(3) == 100) {
                int antes = am.getStreamVolume(3), d = level - antes;
                if (d != 0) Shell.run(teclasVolumen(d > 0 ? 24 : 25, Math.abs(d)), 30);
                int despues = am.getStreamVolume(3);
                if (despues == level) {
                    if (d != 0) store.setState("vol_api", true);   // las teclas movieron justo eso: van unidos
                    return "🔊 Volumen de la tele en " + level + (d == 0 ? " (ya estaba)" : "");
                }
                Log.w("VOLUMEN", "la diferencia no cuadró (" + antes + " → " + despues + "); uso el camino seguro");
            }
            Shell.run(teclasVolumen(25, 100), 40);
            if (level > 0) Shell.run(teclasVolumen(24, level), 40);
            return "🔊 Volumen de la tele en " + level;
        }
    }

    private void tvVolumeNow(int level) {
        if (soyLaTele()) { result(volumenEnLaTele(level)); return; }
        boolean wasOff = !Shell.run("cmd hdmi_control cec_setting get hdmi_cec_enabled", 8).text().replace(" ", "").contains("=1");
        if (wasOff && !setCec(true)) { Log.w("VOLUMEN", "Android no activó HDMI-CEC"); return; }
        store.setState("cec_cleanup_pending", true);
        sleep(2000);
        setTvVolume(level);
        if (wasOff && !alarmBusy) setCec(false);
    }

    private boolean setCec(boolean on) {
        String v = on ? "1" : "0";
        Shell.Result r = Shell.run("cmd hdmi_control cec_setting set hdmi_cec_enabled " + v, 8);
        boolean ok = r.code == 0 && r.text().replace(" ", "").contains("hdmi_cec_enabled=" + v);
        if (!on && ok) store.setState("cec_cleanup_pending", false);
        return ok;
    }

    /** «Una pulsación para reproducir»: prende la TV y le pide que cambie a la entrada del Chromecast. */
    private boolean oneTouchPlay() { return oneTouchPlay(false); }

    /**
     * Igual, pero lo más rápido posible (encendido a pedido): el ajuste se cambia sin Shizuku si la Hija tiene
     * WRITE_SECURE_SETTINGS, y despertar + orden van en un solo proceso (antes: dumpsys, tecla, 1,2 s de espera y
     * tres procesos más; ~2,8 s hasta que salía «Text View On»).
     */
    private boolean oneTouchPlay(boolean wakeFirst) {
        // En algunos equipos (TV-Box Amlogic, Android 14) con el ajuste «one touch play» en 0 Android rechaza también
        // esta orden manual («oneTouchPlay switch is disabled!») y no sale nada por CEC. Se activa solo mientras dura
        // la orden y se deja COMO ESTABA: en 0 donde estaba en 0 (Tele compartida), en 1 donde estaba en 1 (Chromecast).
        // La acción de Android sigue corriendo aunque el ajuste vuelva a 0.
        final String key = "hdmi_control_one_touch_play_enabled";
        boolean api = llave.canWrite();
        String before = api ? llave.get(key) : null;
        if (before == null) { api = false; before = Shell.run("settings get global " + key, 6).text(); }
        boolean flip = before.trim().equals("0");
        try {
            if (flip && !(api && llave.put(key, 1))) Shell.run("settings put global " + key + " 1", 6);
            Shell.Result r = Shell.run((wakeFirst ? "input keyevent 224; " : "") + "cmd hdmi_control onetouchplay", 22);
            String t = r.text().toLowerCase();
            return r.code == 0 && !t.contains("fail") && !t.contains("timed out");
        } finally {
            if (flip && !(api && llave.put(key, 0))) Shell.run("settings put global " + key + " 0", 6);
        }
    }

    /** Cuándo empezó el último encendido a pedido (elapsedRealtime); 0 = nunca. */
    private volatile long tvOnAt;

    /** Hay un encendido a pedido en curso (o recién terminó): Tele compartida no debe pisar el ajuste ni avisar. */
    boolean turningOn() {
        return tvOnBusy || (tvOnAt > 0 && android.os.SystemClock.elapsedRealtime() - tvOnAt < 75_000);
    }

    private volatile boolean tvOnBusy;

    /**
     * Prender la tele a pedido (botón de encendido del control o de Google Home, o «Encender la tele» en Mochi TV).
     * Es una orden explícita, así que vale también con «Tele compartida»: despierta el aparato y le pide a la tele que
     * se prenda en esta entrada (One Touch Play). En el Chromecast activa HDMI‑CEC si hacía falta y lo apaga después.
     */
    /** 3.5.1: ¿la Hija corre en la propia tele (TCL)? Ahí no hay HDMI-CEC hacia sí misma: se usan las teclas. */
    static boolean soyLaTele() {
        if (soyLaTele == null) {
            String t = "";
            try { t = String.valueOf(Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, "ro.hdmi.device_type")); }
            catch (Exception ignored) { }
            soyLaTele = t.equals("0") || t.startsWith("0,");
        }
        return soyLaTele;
    }
    private static Boolean soyLaTele;

    void tvOn(String why) {
        if (tvOnBusy || alarmBusy) return;
        if (soyLaTele()) {
            Device.lastWakeAt = android.os.SystemClock.elapsedRealtime();
            Shell.run("input keyevent 224", 5);   // KEYCODE_WAKEUP
            Log.i("PRENDER", "Pantalla prendida (" + why + ")");
            result("📺 Tele prendida (" + why + ")");
            return;
        }
        tvOnBusy = true;
        tvOnAt = android.os.SystemClock.elapsedRealtime();
        pieza.holdFor(75_000);   // despertar + orden (hasta ~25 s) + espera (30 s) + arranque de la tele
        try {
            boolean sent;
            String tvBefore = pieza.tv;
            synchronized (device.lock) {
                if (pieza.enabled()) {
                    // camino rápido: despertar y orden en un solo paso (One Touch Play sigue en 0 fuera de la orden)
                    Device.lastWakeAt = android.os.SystemClock.elapsedRealtime();
                    sent = oneTouchPlay(true);
                } else sent = false;
                if (!pieza.enabled()) device.wake();
                if (!pieza.enabled() && !Shell.run("cmd hdmi_control cec_setting get hdmi_cec_enabled", 8).text().replace(" ", "").contains("=1")) {
                    store.setState("cec_cleanup_pending", true);
                    if (!setCec(true)) { result("❌ No pude prender la tele: Android no activó HDMI-CEC"); return; }
                    sleep(3000);                    // el servicio HDMI tarda en tomar su dirección en el bus
                    cecHoldUntil = android.os.SystemClock.elapsedRealtime() + 120_000;
                }
                // Una sola orden: Android la repite solo cada 2 s. Lo que devuelve el comando no sirve como resultado
                // («timed out» a los pocos segundos aunque la tele termine prendiendo, que tarda 12–23 s).
                if (!pieza.enabled()) sent = oneTouchPlay();
            }
            // El resultado lo da la tele: hasta 30 s mirando su estado (0 = prendida, 2 = prendiéndose)
            int ps = -1;
            boolean on = false, known = false;
            for (int i = 0; i < 12 && !on; i++) {
                ps = Pieza.tvPowerStatus();
                if (ps >= 0) known = true;
                on = ps == 0 || ps == 2 || (pieza.enabled() && !tvBefore.equals("on") && pieza.tv.equals("on"));
                if (!on) sleep(2500);
            }
            long took = (android.os.SystemClock.elapsedRealtime() - tvOnAt) / 1000;
            if (on) {
                Log.i("ENCENDER", "Tele encendida en " + took + " s (" + why + ") · " + cecInfo());
                result("📺 Tele encendida (" + why + ")");
                pieza.inUse(why);
            } else if (!known) {
                // este equipo no informa el estado de la tele: solo se sabe si Android aceptó la orden
                Log.i("ENCENDER", (sent ? "Orden enviada" : "Android no confirmó la orden") + "; este equipo no informa el estado de la tele (" + why + ") · " + cecInfo());
                result(sent ? "📺 Le pedí a la tele que se prenda (" + why + ")" : "⚠️ Le pedí a la tele que se prenda, pero no contestó");
                pieza.inUse(why);
            } else {
                Log.w("ENCENDER", "La tele sigue en espera después de " + took + " s (power_status " + ps + ") (" + why + ") · " + cecInfo());
                result("⚠️ Le pedí a la tele que se prenda, pero sigue apagada");
                pieza.holdFor(0);   // no quedó en uso: el automático sigue como estaba
            }
        } finally { tvOnBusy = false; }
    }

    /**
     * Apagar la tele a pedido («Apagar» en Mochi TV o /apagar). Duerme el aparato pidiéndole a Android que le mande
     * «Standby» a la tele por HDMI‑CEC (`power_control_mode = to_tv`), y después deja ese ajuste como estaba.
     * En el Chromecast activa HDMI‑CEC si hacía falta y lo vuelve a desactivar. El automático sigue igual:
     * la próxima vez que abra un directo despierta el aparato sin prender la tele.
     */
    void tvOff(String why) {
        if (tvOnBusy || alarmBusy) return;
        if (soyLaTele()) {
            device.home();                      // que no quede un directo sonando detrás
            peers.clearMine();
            synchronized (store) { store.st.remove("confirmed_channel"); store.st.remove("kick_confirmed"); }
            store.saveState();
            Device.lastSleepAt = android.os.SystemClock.elapsedRealtime();
            Shell.run("input keyevent 223", 5);   // KEYCODE_SLEEP
            if (!pieza.enabled()) pauseForManualUse();
            Log.i("APAGAR", "Tele apagada (" + why + ")");
            result("🌙 Tele apagada (" + why + ")");
            return;
        }
        tvOnBusy = true;
        try {
            synchronized (device.lock) {
                boolean cecWasOff = !Shell.run("cmd hdmi_control cec_setting get hdmi_cec_enabled", 8).text().replace(" ", "").contains("=1");
                if (cecWasOff) {
                    store.setState("cec_cleanup_pending", true);
                    if (!setCec(true)) { result("❌ No pude apagar la tele: Android no activó HDMI-CEC"); return; }
                    sleep(3000);
                }
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("=\\s*([a-z_]+)")
                        .matcher(Shell.run("cmd hdmi_control cec_setting get power_control_mode", 8).text());
                String before = m.find() ? m.group(1) : "";
                if (!before.equals("to_tv") && !before.equals("broadcast")) Shell.run("cmd hdmi_control cec_setting set power_control_mode to_tv", 8);
                device.home();                      // que no quede un directo sonando detrás
                peers.clearMine();
                synchronized (store) { store.st.remove("confirmed_channel"); store.st.remove("kick_confirmed"); }
                store.saveState();
                Device.lastSleepAt = android.os.SystemClock.elapsedRealtime();
                Shell.run("input keyevent 223", 5);  // KEYCODE_SLEEP: Android manda «Standby» a la tele
                sleep(3000);
                if (!before.isEmpty() && !before.equals("to_tv") && !before.equals("broadcast"))
                    Shell.run("cmd hdmi_control cec_setting set power_control_mode " + Shell.q(before), 8);
                if (cecWasOff) setCec(false);
            }
            // Tele compartida: el automático sigue con la tele apagada (despierta el aparato sin prenderla).
            // Sin tele compartida, apagar es uso manual: el automático espera, para no volver a prenderla.
            if (!pieza.enabled()) pauseForManualUse();
            Log.i("APAGAR", "Le pedí a la tele que se apague (" + why + ")");
            result("🌙 Le pedí a la tele que se apague (" + why + ")");
        } finally { tvOnBusy = false; }
    }

    // ── lista compartida entre teles ─────────────────────────────────────────
    /**
     * Lista de canales compartida (pedido de Nacho, 10/12/2026). Mochi TV deja en el canal del buzón un mensaje fijado
     * {"lista": "<json con channels, kick_channels y at>", "s": {id de cada tele: hmac(clave de esa tele, lista)}}.
     * Esta tele solo lo acepta si SU firma es válida (otra tele o un tercero no lo pueden falsificar) y si la lista es más
     * nueva que la suya; entonces la aplica con las mismas validaciones de «set». Así las teles quedan con la misma
     * lista aunque una estuviera apagada o el teléfono no esté.
     */
    void adoptList(String text) {
        try {
            JSONObject o = new JSONObject(text);
            String p = o.optString("lista"), sig = o.optJSONObject("s") == null ? "" : o.getJSONObject("s").optString(deviceId());
            String key = store.secret("mailbox_key");
            if (p.isEmpty() || sig.isEmpty() || key.length() < 32 || !Lan.same(Lan.hmac(key, p.getBytes("UTF-8")), sig)) return;
            JSONObject pl = new JSONObject(p);
            long at = pl.optLong("at");
            if (at <= store.cfg.optLong("lista_at")) return;
            JSONObject set = new JSONObject().put("lista_at", at);
            if (pl.has("channels")) set.put("channels", pl.getJSONArray("channels"));
            if (pl.has("kick_channels")) set.put("kick_channels", pl.getJSONArray("kick_channels"));
            action("set", set);
            Log.i("LISTA", "Copié la lista compartida más nueva (" + set.optJSONArray("channels").length() + " canales)");
        } catch (Exception e) { Log.w("LISTA", "lista compartida: " + e.getMessage()); }
    }

    /** Lee el mensaje fijado del canal del buzón (al arrancar y cada 10 min), por si la lista cambió con esta tele apagada. */
    void checkPinnedList() {
        try {
            if (!telegram.enabled() || telegram.channel() == 0) return;
            JSONObject r = telegram.call("getChat", "chat_id", String.valueOf(telegram.channel())).optJSONObject("result");
            JSONObject pin = r == null ? null : r.optJSONObject("pinned_message");
            String t = pin == null ? "" : pin.optString("text");
            if (t.startsWith("{\"lista\"")) adoptList(t);
        } catch (Exception e) { Log.w("LISTA", "mensaje fijado: " + e.getMessage()); }
    }

    /**
     * Twitch avisó que terminó un directo (EventSub «stream.offline», o el respaldo sin EventSub). Si es el que está en
     * pantalla: con el automático activo, él decide (abre el siguiente o deja descansar el aparato); con el automático
     * apagado o en pausa, se cierra Twitch, se avisa a Mamá y el aparato vuelve a dormir (sin tocar la tele).
     */
    void onStreamEnded(String login) {
        try {
            String on = store.st.optString("confirmed_channel", store.st.optString("last_channel", ""));
            if (on.isEmpty() || !on.equalsIgnoreCase(login)) return;
            if (!Device.isTwitch(device.foreground())) return;
            boolean auto = store.cfg.optBoolean("auto_enabled") && !autoPaused() && withinSchedule() && !pieza.blocksAuto();
            if (auto) { wakeUp(); return; }   // el automático ve que terminó y sigue con el siguiente (o descansa)
            pool.execute(() -> {
                Log.i("FIN", on + " terminó (automático apagado o en pausa): cierro Twitch");
                synchronized (store) { store.st.remove("confirmed_channel"); store.st.remove("last_auto_channel"); }
                store.saveState();
                peers.clearMine();
                try { buzon.event("ended", new JSONObject().put("ch", on).put("next", JSONObject.NULL)); } catch (Exception ignored) { }
                restDevice("terminó " + on);
            });
        } catch (Exception e) { Log.w("FIN", String.valueOf(e)); }
    }

    /**
     * Terminó el directo y no queda nada para mostrar: cierra Twitch y, si la tele no está en uso (Tele compartida libre),
     * vuelve a dormir el aparato como estaba antes de que el automático o un pedido lo despertaran. No le manda nada a la
     * tele: durante la tecla de dormir pone `power_control_mode = none` (sin «Standby» por HDMI‑CEC) y después lo
     * restaura. Sin Tele compartida (Chromecast) no se sabe si la tele está prendida: solo cierra Twitch.
     */
    void restDevice(String why) {
        try {
            synchronized (device.lock) {
                String fg = device.foreground();
                if (Device.isTwitch(fg) || device.kickPkg().equals(fg)) device.home();
                if (!pieza.enabled() || pieza.busy || !device.awake()) { Log.i("DESCANSO", "Cerré Twitch (" + why + ")" + (pieza.busy ? "; la tele está en uso: no duermo el aparato" : "")); return; }
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("=\\s*([a-z_]+)")
                        .matcher(Shell.run("cmd hdmi_control cec_setting get power_control_mode", 8).text());
                String before = m.find() ? m.group(1) : "";
                if (!before.isEmpty() && !before.equals("none")) Shell.run("cmd hdmi_control cec_setting set power_control_mode none", 8);
                Device.lastSleepAt = android.os.SystemClock.elapsedRealtime();
                Shell.run("input keyevent 223", 5);   // KEYCODE_SLEEP, sin «Standby» a la tele
                sleep(3000);
                if (!before.isEmpty() && !before.equals("none")) Shell.run("cmd hdmi_control cec_setting set power_control_mode " + Shell.q(before), 8);
            }
            Log.i("DESCANSO", "Cerré Twitch y dormí el aparato (" + why + "); la tele no se tocó");
        } catch (Exception e) { Log.w("DESCANSO", String.valueOf(e)); }
    }

    // ── avisos del navegador de Twitch (TwitchWeb): racha, puntos, cofre, Drops ──
    /**
     * Lo que el navegador escuchó de Twitch (sin tocar nada): la lista de rachas, la racha ganada, puntos, el cofre
     * disponible y las notificaciones (racha detenida, premios). Guarda lo útil en el estado y avisa a Mochi TV con el
     * aviso «twitch» {k: racha | racha_peligro | cofre | premio, ch, ...}. Nunca reclama nada: eso lo hace Nacho.
     */
    void twitchEvent(String raw) {
        try {
            JSONObject o = new JSONObject(raw);
            // el canal que el navegador tiene abierto (m.twitch.tv/<canal>); si no, el último que abrió la Hija
            String page = o.optString("page");
            String ch = page.matches("[A-Za-z0-9_]{2,25}") && !page.matches("(?i)directory|drops|settings|videos|search|login|inventory")
                    ? page.toLowerCase() : store.st.optString("confirmed_channel", store.st.optString("last_channel", ""));
            String k = o.optString("k");
            if (k.equals("vid")) {   // 2.25: el navegador dice que el video avanza
                webVideoAt = System.currentTimeMillis();
                boolean mu = o.optBoolean("mu");
                if (mu != webVideoMuted) { webVideoMuted = mu; Log.i("TWITCH WEB", mu ? "El video avanza pero está en silencio" : "El video avanza con sonido"); }
                return;
            }
            if (k.equals("rachas")) {
                JSONArray in = o.optJSONArray("l"), out = new JSONArray();
                for (int i = 0; in != null && i < in.length() && i < 40; i++) {
                    JSONObject e = in.optJSONObject(i);
                    if (e == null || !e.optString("ch").matches("[A-Za-z0-9_]{1,25}")) continue;
                    out.put(new JSONObject().put("ch", e.optString("ch")).put("v", e.optInt("v")).put("st", e.optString("st"))
                            .put("exp", e.isNull("exp") ? "" : e.optString("exp")).put("at", e.optString("at")));
                }
                synchronized (store) { store.st.put("tw_streaks", out).put("tw_streaks_at", System.currentTimeMillis() / 1000); }
                store.saveState();
                return;
            }
            if (k.equals("puntos")) {   // al abrir el canal: saldo y si ya hay un cofre esperando
                if (!ch.isEmpty() && o.has("bal")) {
                    synchronized (store) {
                        JSONObject pts = store.st.optJSONObject("tw_points");
                        if (pts == null) { pts = new JSONObject(); store.st.put("tw_points", pts); }
                        pts.put(ch.toLowerCase(), o.optInt("bal"));
                    }
                    store.saveState();
                }
                String claim = o.optString("claim");
                if (!claim.isEmpty() && !seenOnce("tw_claim", claim)) {
                    Log.i("TWITCH WEB", "Cofre disponible en " + ch);
                    buzon.event("twitch", new JSONObject().put("k", "cofre").put("ch", ch), 30 * 60_000L);
                }
                return;
            }
            if (!k.equals("ps")) return;
            String t = o.optString("t");
            JSONObject d = o.optJSONObject("d");
            if (d == null) return;
            switch (t) {
                case "watch-streak": {
                    int v = d.optInt("watch_streak_value");
                    Log.i("TWITCH WEB", "Racha de " + v + " en " + ch);
                    updateStreak(ch, v);
                    buzon.event("twitch", new JSONObject().put("k", "racha").put("ch", ch).put("v", v).put("pts", d.optInt("watch_streak_reward")));
                    break;
                }
                case "points-earned": {
                    JSONObject g = d.optJSONObject("point_gain"), b = d.optJSONObject("balance");
                    if (b != null && !ch.isEmpty()) {
                        synchronized (store) {
                            JSONObject pts = store.st.optJSONObject("tw_points");
                            if (pts == null) { pts = new JSONObject(); store.st.put("tw_points", pts); }
                            pts.put(ch.toLowerCase(), b.optInt("balance"));
                        }
                        store.saveState();
                    }
                    if (g != null) Log.i("TWITCH WEB", "+" + g.optInt("total_points") + " puntos (" + g.optString("reason_code") + ") en " + ch);
                    break;
                }
                case "claim-available": {
                    String id = d.optJSONObject("claim") == null ? "" : d.optJSONObject("claim").optString("id");
                    if (seenOnce("tw_claim", id)) break;
                    Log.i("TWITCH WEB", "Cofre disponible en " + ch);
                    buzon.event("twitch", new JSONObject().put("k", "cofre").put("ch", ch), 30 * 60_000L);
                    break;
                }
                case "drop-progress":
                    if (d.optInt("current_progress_min") >= d.optInt("required_progress_min", Integer.MAX_VALUE))
                        Log.i("TWITCH WEB", "Drop completo (" + d.optInt("required_progress_min") + " min)");
                    break;
                case "create-notification": {
                    JSONObject n = d.optJSONObject("notification");
                    if (n == null || seenOnce("tw_notif", n.optString("id"))) break;
                    String type = n.optString("type"), body = n.optString("body");
                    String url = n.optString("mobile_destination_key");
                    JSONArray acts = n.optJSONArray("actions");
                    if (acts != null && acts.length() > 0 && acts.optJSONObject(0) != null) url = acts.optJSONObject(0).optString("url", url);
                    // solo enlaces de Twitch: un anuncio o un marco de otra página podría intentar mandar un aviso con un enlace falso
                    if (!url.matches("https://(www\\.|m\\.)?twitch\\.tv/[A-Za-z0-9_/?=&.%-]*")) url = "";
                    String low = (type + " " + body).toLowerCase();
                    String kind = low.matches("(?s).*(streak|racha).*") ? (low.matches("(?s).*(deten|stopp|broke|ended|perdi|termin|recuper|recover|24 horas|24 hours).*") ? "racha_peligro" : "racha_aviso")
                            : low.matches("(?s).*(drop|reward|badge|emblema|recompensa|premio).*") ? "premio" : "";
                    Log.i("TWITCH WEB", "Notificación de Twitch (" + type + ")" + (kind.isEmpty() ? "" : " → " + kind));
                    if (kind.isEmpty()) break;
                    buzon.event("twitch", new JSONObject().put("k", kind).put("ch", channelIn(url, body)).put("text", body.length() > 300 ? body.substring(0, 300) : body).put("url", url));
                    break;
                }
            }
        } catch (Exception e) { Log.w("TWITCH WEB", "aviso: " + e); }
    }

    /** Canal de una notificación: del enlace (twitch.tv/<canal>) o vacío. */
    private static String channelIn(String url, String body) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("twitch\\.tv/([A-Za-z0-9_]{2,25})(?:[/?#]|$)").matcher(url);
        if (m.find() && !m.group(1).matches("(?i)drops|directory|settings|subscriptions|inventory|videos|search")) return m.group(1);
        return "";
    }

    /** true si ya se vio este id (guarda los últimos 40 por tipo). */
    private boolean seenOnce(String key, String id) {
        if (id == null || id.isEmpty()) return false;
        synchronized (store) {
            JSONArray a = store.st.optJSONArray(key);
            if (a == null) a = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (id.equals(a.optString(i))) return true;
            JSONArray out = new JSONArray().put(id);
            for (int i = 0; i < a.length() && i < 39; i++) out.put(a.optString(i));
            try { store.st.put(key, out); } catch (Exception ignored) { }
        }
        store.saveState();
        return false;
    }

    private void updateStreak(String ch, int v) {
        if (ch.isEmpty()) return;
        synchronized (store) {
            try {
                JSONArray a = store.st.optJSONArray("tw_streaks");
                if (a == null) { a = new JSONArray(); store.st.put("tw_streaks", a); }
                for (int i = 0; i < a.length(); i++) {
                    JSONObject e = a.optJSONObject(i);
                    if (e != null && e.optString("ch").equalsIgnoreCase(ch)) { e.put("v", v).put("st", "ACTIVE").put("exp", ""); return; }
                }
                a.put(new JSONObject().put("ch", ch).put("v", v).put("st", "ACTIVE").put("exp", ""));
            } catch (Exception ignored) { }
        }
        store.saveState();
    }

    /**
     * Deja la sesión de Twitch (o el pedido de cerrarla) cifrada en files/ para que el navegador la importe y la borre.
     * Si el navegador está en pantalla, lo vuelve a abrir en la misma página para que la tome ya (sin pasar la sesión
     * por la línea de comandos).
     */
    void twitchSessionPending(String plain) throws Exception {
        boolean clear = new JSONObject(plain).optBoolean("clear");
        boolean onScreen = Device.TWITCH_WEB.equals(device.foreground());
        if (clear) {
            synchronized (store) { store.st.remove("tw_streaks"); store.st.remove("tw_points"); store.st.remove("tw_streaks_at"); }
            store.saveState();
            if (!onScreen) { twitchSessionWipe(); return; }   // 3.13: se borra ya, sin esperar a que alguien abra el navegador
        }
        java.io.File f = new java.io.File(ctx.getFilesDir(), TwitchWeb.PENDING);
        java.io.File tmp = new java.io.File(ctx.getFilesDir(), TwitchWeb.PENDING + ".tmp");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) { o.write(Vault.seal(plain).getBytes("UTF-8")); }
        if (!tmp.renameTo(f)) throw new Exception("no pude guardar la sesión");
        if (onScreen) {
            String ch = store.st.optString("confirmed_channel", store.st.optString("last_channel", ""));
            pool.execute(() -> device.openWeb("https://www.twitch.tv/" + ch));
        }
    }

    /**
     * 3.13: borra la sesión con el navegador fuera de la pantalla: una sesión sin importar, el proceso :web si quedó vivo
     * y toda su carpeta (cookies y datos de Twitch; TwitchWeb es el único WebView de la app). Si algo no se pudo borrar,
     * falla: Mochi TV no da la sesión por cerrada.
     */
    private void twitchSessionWipe() throws Exception {
        java.io.File pending = new java.io.File(ctx.getFilesDir(), TwitchWeb.PENDING);
        if (pending.exists() && !pending.delete()) throw new Exception("no pude borrar la sesión que estaba por usarse");
        android.app.ActivityManager am = (android.app.ActivityManager) ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE);
        List<android.app.ActivityManager.RunningAppProcessInfo> ps = am.getRunningAppProcesses();
        if (ps != null) for (android.app.ActivityManager.RunningAppProcessInfo i : ps)
            if ((ctx.getPackageName() + ":web").equals(i.processName)) { android.os.Process.killProcess(i.pid); sleep(600); }
        java.io.File web = new java.io.File(ctx.getDataDir(), "app_webview");
        if (!wipe(web)) throw new Exception("no pude borrar la sesión del navegador");
        java.io.File login = new java.io.File(ctx.getFilesDir(), TwitchWeb.FILE);
        if (login.exists() && !login.delete()) throw new Exception("no pude borrar el dato de la sesión");
    }

    private static boolean wipe(java.io.File f) {
        if (!f.exists()) return true;
        java.io.File[] in = java.nio.file.Files.isSymbolicLink(f.toPath()) ? null : f.listFiles();
        if (in != null) for (java.io.File x : in) if (!wipe(x)) return false;
        return f.delete();
    }

    /** Navegador propio de Twitch (proto 12): si está activado y si hay sesión iniciada (lo deja TwitchWeb). */
    private JSONObject twitchWebState() {
        JSONObject o = new JSONObject();
        try {
            o.put("enabled", store.cfg.optBoolean("twitch_web"));
            java.io.File f = new java.io.File(ctx.getFilesDir(), TwitchWeb.FILE);
            JSONObject l = f.isFile() ? new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8")) : new JSONObject();
            o.put("logged", l.optBoolean("logged")).put("login", l.optString("login"));
            // 3.13: hay una sesión recibida que el navegador usará cuando se abra
            o.put("pending", new java.io.File(ctx.getFilesDir(), TwitchWeb.PENDING).isFile());
            o.put("mode", device.twitchWebMobile() ? "mobile" : "desktop").put("chat", store.cfg.optBoolean("twitch_web_chat"));
            JSONArray st = store.st.optJSONArray("tw_streaks");
            o.put("streaks", st == null ? new JSONArray() : st).put("streaks_at", store.st.optLong("tw_streaks_at"));
            JSONObject pts = store.st.optJSONObject("tw_points");
            o.put("points", pts == null ? new JSONObject() : pts);
        } catch (Exception e) { Log.w("TWITCH WEB", "estado: " + e.getMessage()); }
        return o;
    }

    // ── copia de ajustes (proto 11): solo listas y ajustes, nunca claves ──────
    private static final String[] BACKUP_KEYS = {"channels", "kick_channels", "auto_enabled", "switch_mode", "manual_hold_minutes",
            "schedule_enabled", "schedule_start", "schedule_end", "chat_notify", "share_streams", "eventsub_enabled",
            "pluto_alarm_enabled", "pluto_alarm_time", "alarm_url", "alarm_days", "alarm_volume",
            "pieza_mode", "pieza_resume", "memory_guard", "memory_guard_max", "guard_keep", "kick_package", "device_name", "twitch_web", "twitch_web_mode", "twitch_web_chat"};

    private volatile boolean importing;   // durante una restauración no se arma el estado completo por cada ajuste

    private JSONObject cfgExport() throws Exception {
        JSONObject out = new JSONObject();
        for (String k : BACKUP_KEYS) if (store.cfg.has(k)) out.put(k, store.cfg.get(k));
        return new JSONObject().put("cfg", out).put("version", VERSION).put("name", label());
    }

    /** Aplica una copia ajuste por ajuste, con las mismas validaciones de siempre; lo que no vale se saltea y se cuenta. */
    private JSONObject cfgImport(JSONObject in) throws Exception {
        if (in == null) throw new IllegalArgumentException("Falta la copia");
        int ok = 0, bad = 0;
        importing = true;
        try {
            for (String k : BACKUP_KEYS) {
                if (!in.has(k)) continue;
                try { setConfig(new JSONObject().put(k, in.get(k))); ok++; }
                catch (Exception e) { bad++; Log.w("AJUSTES", "copia: no apliqué " + k + " (" + e.getMessage() + ")"); }
            }
        } finally { importing = false; }
        Log.i("AJUSTES", "Copia restaurada: " + ok + " ajustes" + (bad > 0 ? " · " + bad + " sin aplicar" : ""));
        return state().put("message", bad == 0 ? "Copia restaurada" : "Copia restaurada, salvo " + bad + (bad == 1 ? " ajuste" : " ajustes")).put("restored", ok).put("skipped", bad);
    }

    /** Lo que Android sabe de la fuente activa (para el registro). */
    private String cecInfo() {
        String t = Shell.run("dumpsys hdmi_control | grep -iE 'activesource|active source|powerstatus|power status' | head -6", 8).text();
        return t.replaceAll("\\s+", " ").trim();
    }

    void runAlarm() {
        String result;
        if (alarmBusy) { Log.i("ALARMA", "ya está sonando"); return; }
        if (pieza.enabled()) { runAlarmQuiet(); return; }
        alarmBusy = true;
        try {
            boolean cecOk;
            long t0;
            synchronized (device.lock) {
                store.setState("cec_cleanup_pending", true);
                device.wake();                      // el Chromecast despierto antes de hablar por CEC
                if (!setCec(true)) { result = "❌ Despertador: Android no activó HDMI-CEC."; notify(result); store.setState("last_result", "⏰ " + result); return; }
                sleep(3000);                        // el servicio HDMI tarda en tomar su dirección en el bus
                t0 = android.os.SystemClock.elapsedRealtime();
                cecOk = oneTouchPlay();             // prende la TCL
                String url = alarmUrl();
                if (!url.isEmpty()) {
                    String app = Device.appFor(url);
                    String tgt = device.target(url);
                    String name = Device.appName(tgt != null ? tgt : app);
                    String err = device.openAndPlay(url);
                    result = err == null ? "TV encendida con " + name : name + ": " + err;
                } else {
                    result = device.launch(Device.PLUTO) ? "TV encendida con Pluto TV" : "No pude abrir Pluto TV";
                }
            }
            // La TCL tarda en arrancar y, mientras arranca, ignora el pedido de cambiar de entrada y se queda
            // en su inicio. Por eso se repite «fuente activa» durante ~1 minuto, ya con la TV despierta.
            int sent = 0;
            while (sent < 3 || android.os.SystemClock.elapsedRealtime() - t0 < 60_000) {
                sleep(6000);
                cecOk |= oneTouchPlay();
                if (++sent >= 10) break;
            }
            Log.i("ALARMA", "CEC tras " + sent + " pedidos: " + cecInfo());
            int vol = store.cfg.optInt("alarm_volume", -1);
            if (vol >= 0) setTvVolume(vol);          // orden: prender → entrada del Chromecast → volumen
            if (!cecOk) result += " (la TV no confirmó el encendido)";
            // CEC sigue 2 minutos más por si la TV pregunta quién es la fuente; después se apaga solo.
            cecHoldUntil = android.os.SystemClock.elapsedRealtime() + 120_000;
        } finally {
            alarmBusy = false;
        }
        Log.i("ALARMA", result);
        store.setState("last_result", "⏰ " + result);
        try { buzon.event("alarm", new JSONObject().put("time", store.cfg.optString("pluto_alarm_time")).put("result", result)); } catch (Exception ignored) { }
        if (!telegram.chatNotices()) return;
        telegram.card(Cards.alarm(store.cfg.optString("pluto_alarm_time"), result), "⏰ " + result,
                Telegram.buttons(new String[]{"📸 Ver la tele", "shot", "⏰ Apagar despertador", "alarm_off"}));
    }

    /**
     * Despertador con «Tele compartida»: deja el contenido abierto en este aparato para cuando prendan la tele, pero NO prende
     * la tele ni toca HDMI‑CEC ni el volumen. Si la tele ya está prendida (alguien la está usando), no hace nada.
     */
    private void runAlarmQuiet() {
        String result;
        if (pieza.busy) result = "La tele estaba en uso: no cambié lo que estaban viendo";
        else {
            alarmBusy = true;
            try {
                synchronized (device.lock) {
                    device.wake();
                    String url = alarmUrl();
                    if (!url.isEmpty()) {
                        String app = Device.appFor(url);
                        String tgt = device.target(url);
                        String name = Device.appName(tgt != null ? tgt : app);
                        String err = device.openAndPlay(url);
                        result = err == null ? name + " quedó abierto (sin prender la tele)" : name + ": " + err;
                    } else {
                        result = device.launch(Device.PLUTO) ? "Pluto TV quedó abierto (sin prender la tele)" : "No pude abrir Pluto TV";
                    }
                }
                pauseForManualUse();   // que el automático no lo tape enseguida
            } finally { alarmBusy = false; }
        }
        Log.i("ALARMA", result);
        store.setState("last_result", "⏰ " + result);
        try { buzon.event("alarm", new JSONObject().put("time", store.cfg.optString("pluto_alarm_time")).put("result", result)); } catch (Exception ignored) { }
        notify("⏰ " + result);
    }

    /** La pantalla en chico, para el aviso de directo. null si las capturas están apagadas o no se pudo. */
    private byte[] fotoAviso() {
        if (!casa.activa() || !store.cfg.optBoolean("screenshot_enabled", true)) return null;
        try { byte[] b = device.screenshotJpeg(640); return b.length > 120 * 1024 ? null : b; } catch (Exception e) { return null; }
    }

    // ── tarjeta de directo ──────────────────────────────────────────────────
    void liveCard(String channel) {
        try {
            JSONObject inf = twitch.info(Twitch.list(channel), false).get(channel.toLowerCase());
            buzon.event("live", new JSONObject().put("ch", channel).put("name", inf == null ? channel : inf.optString("name", channel))
                    .put("game", inf == null ? "" : inf.optString("game")).put("viewers", inf == null ? 0 : inf.optInt("viewers")), 6 * 3600_000L, fotoAviso());
        } catch (Exception ignored) { }
        if (!telegram.chatNotices()) return;
        try {
            JSONObject info = twitch.info(Twitch.list(channel), false).get(channel.toLowerCase());
            byte[] shot = null, av = null;
            try { shot = device.screenshot(); } catch (Exception ignored) { }
            String avUrl = info == null ? "" : info.optString("avatar");
            if (avUrl.startsWith("https://static-cdn.jtvnw.net/")) try { av = Net.raw("GET", avUrl, null, null, null, 15000); } catch (Exception ignored) { }
            byte[] card = Cards.live(shot, av, info == null ? channel : info.optString("name", channel),
                    info == null ? "" : info.optString("game"), info == null ? 0 : info.optInt("viewers"));
            telegram.card(card, "🔴 " + (info == null ? channel : info.optString("name", channel)) + " está en vivo. Ya está en la tele.",
                    Telegram.buttons(new String[]{"📸 Otra captura", "shot", "🤖 Apagar automático", "auto_off"}));
        } catch (Exception e) {
            Log.w("AVISO", "tarjeta de directo: " + e);
            notify("🔴 " + channel + " está en vivo. Ya está en la tele.");
        }
    }

    /** Tarjeta de directo de Kick (mismo aviso «live» que Twitch, con pf = "kick"). */
    void kickLiveCard(String slug) {
        JSONObject inf = null;
        try { inf = kick.info(Twitch.list(slug), false).get(slug.toLowerCase()); } catch (Exception ignored) { }
        String name = inf == null ? slug : inf.optString("name", slug);
        try {
            buzon.event("live", new JSONObject().put("ch", slug).put("pf", "kick").put("name", name)
                    .put("game", inf == null ? "" : inf.optString("game")).put("viewers", inf == null ? 0 : inf.optInt("viewers")), 6 * 3600_000L, fotoAviso());
        } catch (Exception ignored) { }
        if (!telegram.chatNotices()) return;
        try {
            byte[] shot = null, av = null;
            try { shot = device.screenshot(); } catch (Exception ignored) { }
            String avUrl = inf == null ? "" : inf.optString("avatar");
            if (avUrl.matches("https://[a-z0-9.-]+\\.kick\\.com/.*")) try { av = Net.raw("GET", avUrl, null, null, null, 15000); } catch (Exception ignored) { }
            byte[] card = Cards.live(shot, av, name + " · Kick", inf == null ? "" : inf.optString("game"), inf == null ? 0 : inf.optInt("viewers"));
            telegram.card(card, "🟢 " + name + " está en vivo en Kick. Ya está en la tele.",
                    Telegram.buttons(new String[]{"📸 Otra captura", "shot", "🤖 Apagar automático", "auto_off"}));
        } catch (Exception e) {
            Log.w("AVISO", "tarjeta de Kick: " + e);
            notify("🟢 " + name + " está en vivo en Kick. Ya está en la tele.");
        }
    }

    byte[] cardPreview(String kind) throws Exception {
        if (kind.equals("reboot")) return Cards.reboot("03:12", "03:14", "71 °C", "48 °C", "reboot");
        if (kind.equals("alarm")) return Cards.alarm("07:00", "TV encendida con tu video de YouTube");
        String ch = store.st.optString("confirmed_channel", "Suzu");
        JSONObject info = twitch.info(Twitch.list(ch), false).get(ch.toLowerCase());
        byte[] av = null;
        if (info != null && info.optString("avatar").startsWith("https://static-cdn.jtvnw.net/")) av = Net.raw("GET", info.optString("avatar"), null, null, null, 15000);
        return Cards.live(device.screenshot(), av, info == null ? ch : info.optString("name", ch), info == null ? "" : info.optString("game"), info == null ? 0 : info.optInt("viewers"));
    }

    void stop() { running = false; NucleoLauncher.stopping = true; wakeUp(); wakeAlive(); puente.cortar(); puente.despertar(); casa.cortar(); casa.despertar(); pool.shutdownNow(); }

    private void thread(String name, Runnable r) {
        Thread t = new Thread(() -> {
            while (running) {
                try { r.run(); } catch (Throwable e) { Log.w(name.toUpperCase(), "se cayó: " + e); }
                sleep(5000);
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    private void thread1(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }

    static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }

    void wakeUp() { synchronized (wake) { wake.notifyAll(); } }

    private void waitFor(long ms) { synchronized (wake) { try { wake.wait(Math.max(1, ms)); } catch (InterruptedException ignored) { } } }

    // ── estado para el celular ──────────────────────────────────────────────
    /** 2.25: última vez que el navegador de Mochi avisó que el video avanza (y si estaba en silencio). */
    volatile long webVideoAt;
    volatile boolean webVideoMuted;

    Boolean playing() {
        // con el navegador de Mochi basta con que el video avance (el audio a veces no figura en dumpsys)
        if (device.twitchWeb() && System.currentTimeMillis() - webVideoAt < 20_000 && Device.TWITCH_WEB.equals(device.foreground())) return true;
        if (System.currentTimeMillis() - playingAt < 15_000) return playingCache;
        playingCache = device.twitchPlaying();
        playingAt = System.currentTimeMillis();
        return playingCache;
    }

    JSONObject state() throws Exception {
        JSONObject st = store.st, cfg = store.cfg;
        String current = st.optString("confirmed_channel", st.optString("last_channel", ""));
        List<String> names = new ArrayList<>();
        for (String c : store.channels()) names.add(c);
        if (!current.isEmpty()) names.add(current);
        Map<String, JSONObject> info;
        try { info = twitch.info(names, false); } catch (Exception e) { info = new java.util.HashMap<>(); Log.w("TWITCH", "info: " + e.getMessage()); }
        String fg = device.foreground();
        JSONObject now = new JSONObject();
        now.put("channel", current.isEmpty() ? JSONObject.NULL : current);
        now.put("confirmed", st.has("confirmed_channel"));
        now.put("playing", Device.isTwitch(fg) && Boolean.TRUE.equals(playing()));
        now.put("foreground", fg == null ? JSONObject.NULL : fg);
        try { JSONObject md = device.mediaNow(); if (md != null) now.put("media", md); } catch (Exception ignored) { }   // 3.8
        if (fg != null && fg.equals(device.kickPkg())) {
            // Kick en pantalla (abierto por el automático o a mano): qué canal y si suena
            String kc = KickShot.channelCached(fg, store);
            if (kc != null) {
                JSONObject ki = null;
                try { ki = kick.info(Twitch.list(kc), false).get(kc); } catch (Exception ignored) { }
                now.put("kick", new JSONObject().put("channel", kc).put("name", ki == null ? kc : ki.optString("name", kc))
                        .put("avatar", ki == null ? "" : ki.optString("avatar")).put("game", ki == null ? "" : ki.optString("game"))
                        .put("viewers", ki == null ? 0 : ki.optInt("viewers")).put("playing", device.playing(fg)));
            }
        }
        JSONObject ci = info.get(current.toLowerCase());
        now.put("info", ci == null ? new JSONObject() : ci);
        JSONArray chans = new JSONArray();
        for (String c : store.channels()) {
            JSONObject e = info.get(c.toLowerCase());
            JSONObject o = e == null ? new JSONObject().put("name", c).put("avatar", "").put("live", false) : new JSONObject(e.toString());
            chans.put(o.put("login", c));
        }
        JSONObject out = new JSONObject();
        out.put("version", "hija " + VERSION);
        out.put("proto", PROTO);
        // 2.26: seguridad (depuración inalámbrica cerrada salvo a pedido)
        out.put("security", new JSONObject().put("adb_lock", cfg.optBoolean("adb_lock", true))
                .put("adb_open_until", Math.max(0, st.optLong("adb_open_until")) / 1000));
        // 2.26: estado de seguridad para Mochi TV (depuración inalámbrica cerrada o abierta hasta tal hora)
        out.put("security", new JSONObject().put("adb_open_until", st.optLong("adb_open_until") / 1000)
                .put("adb_lock", cfg.optBoolean("adb_lock", true)).put("sealed", true)
                .put("nucleo", true).put("nucleo_on", NucleoClient.alive())
                .put("nucleo_via", NucleoLauncher.via).put("bot_orders", false));   // 3.3
        out.put("now", now);
        out.put("puente", puente.estado());   // 3.5
        out.put("casa", casa.estado());       // 3.14
        out.put("twitch_web", twitchWebState());
        out.put("lista_at", cfg.optLong("lista_at"));
        // por qué está quieto el automático: tele compartida en uso, esperando tu orden, o porque se usó a mano
        String why = !cfg.optBoolean("auto_enabled") ? "" : pieza.enabled() && pieza.busy ? "pieza_busy"
                : pieza.enabled() && st.optBoolean("pieza_waiting") ? "pieza_wait" : pieza.blocksAuto() ? "pieza_resume"
                : autoPaused() ? "manual" : "";
        out.put("auto", new JSONObject().put("enabled", cfg.optBoolean("auto_enabled")).put("paused", !why.isEmpty())
                .put("until", why.equals("manual") ? st.optLong("manual_hold_until") : 0).put("reason", why));
        String aUrl = alarmUrl();
        String aApp = aUrl.isEmpty() ? Device.PLUTO : Device.appFor(aUrl);
        out.put("alarm", new JSONObject().put("enabled", cfg.optBoolean("pluto_alarm_enabled")).put("time", cfg.optString("pluto_alarm_time", "07:00"))
                .put("volume", cfg.optInt("alarm_volume", -1)).put("days", cfg.optJSONArray("alarm_days"))
                .put("url", aUrl).put("content", Device.YT_MUSIC.equals(aApp) ? "YouTube Music" : Device.YOUTUBE.equals(aApp) ? "YouTube" : "Pluto TV"));
        out.put("settings", new JSONObject().put("switch_mode", cfg.optString("switch_mode", "priority"))
                .put("schedule_enabled", cfg.optBoolean("schedule_enabled")).put("schedule_start", cfg.optString("schedule_start", "08:00"))
                .put("schedule_end", cfg.optString("schedule_end", "23:00")).put("manual_hold_minutes", cfg.optInt("manual_hold_minutes", 60))
                .put("chat_notify", cfg.optBoolean("chat_notify", true)));
        out.put("sys", device.system());
        out.put("chan_times", st.optJSONObject("chan_times") == null ? new JSONObject() : st.optJSONObject("chan_times"));
        out.put("captures", cfg.optBoolean("screenshot_enabled", true));
        out.put("channels", chans);
        JSONArray hist = new JSONArray();
        JSONArray all = st.optJSONArray("temp_history");
        long hourAgo = System.currentTimeMillis() / 1000 - 3600;
        for (int i = 0; all != null && i < all.length(); i++) if (all.getJSONArray(i).getLong(0) >= hourAgo) hist.put(all.get(i));
        out.put("temp", new JSONObject().put("history", hist).put("limit", 88));
        out.put("shizuku", new JSONObject().put("ok", Shell.ready()).put("ms", Shell.lastLatencyMs)
                .put("mode", Shell.mode()).put("adb_port", AdbLocal.port).put("adb_kind", AdbLocal.kind)   // 3.2 (proto 14)
                .put("nucleo", NucleoClient.alive()));   // 3.3 (proto 15)
        out.put("result", st.optString("last_result"));
        // 2.7 (proto 8): Kick, tele compartida, guardián de memoria y quién es este aparato
        JSONArray kchans = new JSONArray();
        Map<String, JSONObject> kinfo;
        try { kinfo = kick.info(java.util.Arrays.asList(store.kickChannels()), false); } catch (Exception e) { kinfo = new java.util.HashMap<>(); }
        for (String c : store.kickChannels()) {
            JSONObject e = kinfo.get(c.toLowerCase());
            JSONObject o = e == null ? new JSONObject().put("name", c).put("avatar", "").put("live", false) : new JSONObject(e.toString());
            kchans.put(o.put("login", c));
        }
        out.put("kick", new JSONObject().put("channels", kchans).put("watching", st.optString("kick_confirmed", ""))
                .put("keys", kick.hasKeys()).put("package", device.kickPkg()).put("installed", device.installed(device.kickPkg()))
                .put("error", kick.lastError));
        out.put("pieza", pieza.json());
        out.put("guard", guard.json());
        out.put("device", new JSONObject().put("id", deviceId()).put("name", label()).put("model", android.os.Build.MODEL));
        out.put("peers", peers.json());   // proto 9: reparto de directos entre teles
        return out;
    }

    // ── órdenes (las mismas que entiende el bot de Python) ─────────────────
    /**
     * 3.3: lo único que Mochi Puente (Claude) puede pedir, a través de Mochi TV: uso diario. Nunca vincular, claves,
     * instalar, ajustes, la llave ni el núcleo (docs/NUCLEO-MOCHI-HIJA.md, 3.7). «shot» lo atienden Lan y Telegram.
     */
    static final java.util.Set<String> PUENTE_OK = new java.util.HashSet<>(java.util.Arrays.asList(
            "state", "open", "open_kick", "open_url", "open_app", "apps", "search", "pluto_find", "key", "tv_on", "tv_off", "tv_volume",
            "media_volume", "brightness", "toggle", "resume_auto", "shot", "tmplayer", "vol_pasos", "player"));

    /**
     * 3.5: lo único que entra por el Puente directo (docs/PUENTE-DIRECTO.md): solo comandos, sin teclas ni capturas.
     * El origen es este método, no un campo del JSON: lo que llega por el WebSocket nunca puede decir que es Mamá.
     */
    static final java.util.Set<String> PUENTE_DIRECTO_OK = new java.util.HashSet<>(java.util.Arrays.asList(
            "state", "open", "open_kick", "open_url", "open_app", "apps", "search", "pluto_find", "tv_on", "tv_off", "tv_volume",
            "media_volume", "brightness", "toggle", "resume_auto", "tmplayer", "vol_pasos", "player"));
    static final String PLAYER_PKG = "com.mochi.player";
    static boolean playerAbre(String name, JSONObject a) {
        return name.equals("player") && ("poner".equals(a.optString("accion")) || "seguir".equals(a.optString("accion")) || "ver_anime".equals(a.optString("accion")));
    }
    /** 3.12: anime, estado y controles de Mochi Player 5.7+, igual que en el celular. Aquí se arma de nuevo el pedido: solo pasa lo conocido. */
    static final java.util.Set<String> PLAYER_IA = new java.util.HashSet<>(java.util.Arrays.asList("buscar_anime", "ver_anime", "anime_nuevo", "estado", "control"));
    static final java.util.Set<String> PLAYER_CONTROL = new java.util.HashSet<>(java.util.Arrays.asList("pausa", "seguir", "siguiente", "anterior",
            "adelantar", "retroceder", "ir_a", "doblado", "subtitulado", "dormir", "dormir_al_terminar", "saltar", "velocidad"));
    static JSONObject playerArgs(String acc, JSONObject a) throws Exception {
        JSONObject o = new JSONObject();
        if (acc.equals("buscar_anime") || acc.equals("ver_anime")) {
            String serie = a.optString("serie");
            if (acc.equals("ver_anime") && !serie.isEmpty()) {
                if (!serie.matches("(?:[a-z0-9]{2,12}:)?[a-z0-9-]{1,120}")) throw new IllegalArgumentException("Serie inválida");
                o.put("serie", serie);
            } else {
                org.json.JSONArray n = a.optJSONArray("nombres"), l = new org.json.JSONArray();
                for (int i = 0; n != null && i < n.length() && l.length() < 5; i++) {
                    String s = n.optString(i).replaceAll("\\p{Cntrl}", " ").trim();
                    if (s.length() > 1 && s.length() <= 80) l.put(s);
                }
                if (l.length() == 0) throw new IllegalArgumentException("Falta el nombre del anime");
                o.put("nombres", l);
            }
        }
        if (acc.equals("ver_anime")) {
            if (a.has("capitulo")) {
                double c = a.optDouble("capitulo", -1);
                if (!(c >= 0 && c <= 5000)) throw new IllegalArgumentException("Capítulo inválido");
                o.put("capitulo", c);
            }
            String audio = a.optString("audio");
            if (!audio.isEmpty() && !audio.equals("subtitulado") && !audio.equals("doblado")) throw new IllegalArgumentException("audio: subtitulado o doblado");
            if (!audio.isEmpty()) o.put("audio", audio);
        }
        if (acc.equals("control")) {
            String que = a.optString("que");
            if (!PLAYER_CONTROL.contains(que)) throw new IllegalArgumentException("Control no permitido");
            o.put("accion", que);
            if (a.has("segundos")) o.put("segundos", Math.max(0, Math.min(10800, a.optLong("segundos", 10))));
            if (a.has("minutos")) o.put("minutos", Math.max(0, Math.min(180, a.optLong("minutos", 30))));
            if (a.has("velocidad")) o.put("velocidad", Math.max(0.5, Math.min(2, a.optDouble("velocidad", 1))));   // Mochi Player revisa que sea una de las suyas
        }
        return o;
    }
    /** El pedido viaja en b64 (solo letras, números, - y _): nada de lo que escriba la IA llega suelto al shell. */
    static JSONObject playerIA(String acc, JSONObject args) throws Exception {
        return playerPedir(acc, android.util.Base64.encodeToString(args.toString().getBytes("UTF-8"),
                android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING));
    }
    /** Abre lo que Mochi Player dejó listo con ese id (siempre esa app y esa pantalla). */
    private void playerAbrir(String id) throws Exception {
        pauseForManualUse();
        peers.clearMine();
        synchronized (device.lock) { device.wake(); }
        Shell.Result r = Shell.run("am start -n " + PLAYER_PKG + "/.PlayerActivity --es puente_id " + id, 15);
        if (!r.ok() || r.text().matches("(?s).*(^|\\n)Error.*")) throw new IllegalStateException("Android no aceptó abrir Mochi Player");
    }
    /** Pregunta a Mochi Player 4.3+ por su puerta de IA (permiso DUMP: solo el shell). q ya viene validado. */
    static JSONObject playerPedir(String metodo, String q) throws Exception {
        String orden = "content call --uri content://com.mochi.player.puente --method " + metodo + (q.isEmpty() ? "" : " --arg '" + q + "'");
        // Mamá espera 20 s y el conector 25: con todo, aquí se contesta antes
        Shell.Result r = Shell.run(orden, 11);
        if (r.text().contains("Could not find provider")) {
            // 3.12: la TCL no deja que una puerta despierte a una app cerrada («forbid start Provider»); un aviso sí, y no se ve nada en pantalla
            Shell.run("am broadcast -f 0x20 -a com.mochi.player.DESPIERTA -n com.mochi.player/.SetupReceiver", 5);
            sleep(700);
            r = Shell.run(orden, 9);
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("b64=([A-Za-z0-9+/=]+)").matcher(r.text());
        if (!m.find()) throw new IllegalStateException(PLAYER_IA.contains(metodo) ? "Mochi Player no contestó a tiempo en la tele. Prueba de nuevo" : "Falta Mochi Player 4.3 o más nueva en esta tele");
        JSONObject j = new JSONObject(new String(android.util.Base64.decode(m.group(1), 0), "UTF-8"));
        if (j.has("error")) throw new IllegalStateException(j.optString("error"));
        return j;
    }

    JSONObject actionDirecto(String name, JSONObject a) throws Exception {
        if (!store.cfg.optBoolean("claude", true)) throw new SecurityException("Mochi TV no deja que Claude maneje esta tele");
        if (!puente.permitido()) throw new SecurityException("Sin permiso vigente de Mochi TV");
        if (!PUENTE_DIRECTO_OK.contains(name)) {
            Log.w("PUENTE", "Directo rechazada: " + name.replaceAll("[^a-z_]", "").substring(0, Math.min(40, name.replaceAll("[^a-z_]", "").length())));
            throw new SecurityException("Eso no se puede pedir por el Puente directo");
        }
        puente.tope(name);
        if (name.equals("toggle") && !"auto".equals(a.optString("what"))) throw new SecurityException("Por el Puente directo solo se cambia el automático");
        if (name.equals("open_app") && !puente.appPermitida(a.optString("package")))
            throw new SecurityException("Esa app no está permitida para Claude (se cambia en Mochi TV)");
        // 3.6.1: un canal o un enlace también abre una app: tiene que estar en la lista de Mochi TV
        if (name.equals("open") && !puente.appPermitida(Device.TWITCH))
            throw new SecurityException("Twitch no está permitida para Claude (se cambia en Mochi TV)");
        if (name.equals("tmplayer") && !puente.appPermitida(TMPlayerHome.PKG))
            throw new SecurityException("TMPlayer no está permitida para Claude (se cambia en Mochi TV)");
        if (name.equals("player") && !puente.appPermitida(PLAYER_PKG))
            throw new SecurityException("Mochi Player no está permitida para Claude (se cambia en Mochi TV)");
        if (name.equals("open_kick") && !puente.appPermitida(device.kickPkg()))
            throw new SecurityException("Kick no está permitida para Claude (se cambia en Mochi TV)");
        if (name.equals("open_url")) {
            String u = a.optString("url").trim();
            java.net.URI uri;
            try { uri = new java.net.URI(u).normalize(); } catch (Exception e) { throw new IllegalArgumentException("Enlace inválido"); }
            if (u.length() > 2048 || !"https".equals(uri.getScheme()) || uri.getRawUserInfo() != null || uri.getHost() == null)
                throw new IllegalArgumentException("Solo enlaces https normales");
            a.put("url", uri.toString());
            String url = uri.toString();
            String pkg = Device.KICK_CANAL.matcher(url).matches() ? device.kickPkg()
                    : Device.TWITCH.equals(Device.appFor(url)) ? Device.TWITCH
                    : Device.appFor(url) == null && Device.red(url) ? PLAYER_PKG   // 3.11: solo redes conocidas, nunca un enlace cualquiera
                    : device.target(url);
            if (pkg == null) throw new IllegalArgumentException("Ninguna app de la tele abre ese enlace");
            if (!puente.appPermitida(pkg)) throw new SecurityException("Ese enlace se abre en " + pkg + ", que no está permitida para Claude (se cambia en Mochi TV)");
        }
        if (name.startsWith("open") || (name.equals("tmplayer") && !"lista".equals(a.optString("accion"))) || playerAbre(name, a)) {   // 3.6.1: Device.sensitiveScreen revisa el foco, lo reanudado y los avisos abiertos
            String delicada = device.sensitiveScreen();
            if (delicada != null) throw new SecurityException(delicada);
        }
        if (!name.equals("state")) Log.i("PUENTE", "Orden de Claude por el Puente directo: " + name);
        JSONObject limpio = new JSONObject(a.toString());
        limpio.remove("_via");
        return run(name, limpio);
    }

    JSONObject action(String name, JSONObject a) throws Exception {
        if ("puente".equals(a.optString("_via")) && !store.cfg.optBoolean("claude", true)) {
            Log.w("PUENTE", "Rechazada: " + name + " (Mochi TV apagó a Claude en esta tele)");
            throw new SecurityException("Mochi TV no deja que Claude maneje esta tele");
        }
        if ("puente".equals(a.optString("_via"))) {
            if (!PUENTE_OK.contains(name)) {
                Log.w("PUENTE", "Rechazada: " + name + " (no está en la lista de Mochi Puente)");
                throw new SecurityException("Mochi Puente no puede pedir eso");
            }
            if (name.equals("open_app")) {   // nada que pueda cambiar ajustes, instalar o tocar la llave
                String p = a.optString("package").toLowerCase(java.util.Locale.ROOT);
                if (p.contains("settings") || p.contains("packageinstaller") || p.startsWith("moe.shizuku")
                        || p.startsWith("com.mochi.twitch") || p.equals("com.android.shell") || p.contains("adb"))
                    throw new SecurityException("Mochi Puente no puede abrir esa app");
            }
            // 3.7: por el camino del celular también se respeta la pantalla delicada
            if (name.startsWith("open") || (name.equals("tmplayer") && !"lista".equals(a.optString("accion", "lista"))) || playerAbre(name, a)) {
                String delicada = device.sensitiveScreen();
                if (delicada != null) throw new SecurityException(delicada);
            }
            if (name.equals("open_url")) {   // 3.11: la IA solo manda enlaces de apps o redes conocidas
                String u = a.optString("url").trim();
                if (Device.appFor(u) == null && !Device.red(u) && !(u.startsWith("https://") && Device.KICK_CANAL.matcher(u).matches()))
                    throw new SecurityException("Mochi Puente no puede abrir ese enlace en la tele");
            }
            if (name.equals("key")) {   // 3.9: teclas de Puente con tope por tecla, ritmo y pantalla delicada
                String k = a.optString("key");
                int veces = a.optInt("veces", 1);
                if (veces > maxVeces(k)) throw new SecurityException("Mochi Puente puede apretar «" + k + "» hasta " + maxVeces(k) + " veces seguidas");
                if (k.equals("select") || k.equals("home") || k.equals("back")) {   // nada de aceptar o cerrar un aviso de permiso
                    String delicada = device.sensitiveScreen();
                    if (delicada != null) throw new SecurityException(delicada);
                }
                if (!toquesPuente(veces)) throw new SecurityException("Demasiadas teclas seguidas desde Mochi Puente: espera un minuto");
            }
            if (!name.equals("state")) Log.i("PUENTE", "Orden de Claude por Mochi Puente: " + name);
        }
        return run(name, a);
    }

    /** 3.9: cuántas veces seguidas se puede repetir cada tecla (las que aceptan o salen de algo, pocas). */
    static int maxVeces(String key) {
        switch (key) {
            case "select": case "home": case "back": case "play_pause": case "mute": return 3;
            default: return 30;   // volumen, flechas, media_next/previous
        }
    }

    private final java.util.ArrayDeque<long[]> toques = new java.util.ArrayDeque<>();

    /** Tope de ritmo de las teclas de Puente por el celular: 60 toques por minuto (30 toques = 30). */
    private synchronized boolean toquesPuente(int veces) {
        long ahora = System.currentTimeMillis();
        int suma = 0;
        while (!toques.isEmpty() && ahora - toques.peekFirst()[0] > 60_000) toques.pollFirst();
        for (long[] t : toques) suma += (int) t[1];
        if (suma + veces > 60) return false;
        toques.addLast(new long[]{ahora, veces});
        return true;
    }

    /** 3.9: cada orden responde cuánto tardó en la tele («_ms»), para ver dónde se va el tiempo (Puente lo anota). */
    private JSONObject run(String name, JSONObject a) throws Exception {
        long t0 = android.os.SystemClock.elapsedRealtime();
        JSONObject r = runOrden(name, a);
        if (r != null) try { r.put("_ms", android.os.SystemClock.elapsedRealtime() - t0); } catch (Exception ignored) { }
        return r;
    }

    private JSONObject runOrden(String name, JSONObject a) throws Exception {
        switch (name) {
            // 3.5 (proto 15): Puente directo. Solo Mamá (no están en ninguna lista de Puente)
            case "puente_pub": return new JSONObject().put("pub", PuenteDirecto.publicKey());
            case "puente_boleto": return puente.guardarBoleto(a);
            case "puente_off": return puente.apagar(a);
            case "state": return state();
            case "open": {
                String ch = a.optString("channel");
                if (!Twitch.CHANNEL.matcher(ch).matches()) throw new IllegalArgumentException("Nombre de canal inválido");
                // el mismo canal pedido otra vez mientras todavía se está abriendo (doble toque): no se abre de nuevo
                if (opening.contains("twitch:" + ch.toLowerCase())) return new JSONObject().put("message", "⏳ Ya estoy abriendo " + ch + "…");
                synchronized (store) {
                    store.st.put("manual_hold_until", System.currentTimeMillis() / 1000 + 60L * store.cfg.optInt("manual_hold_minutes", 60));
                    store.st.remove("last_auto_channel");
                }
                pool.execute(() -> openAndVerify(ch, "manual"));
                return new JSONObject().put("message", "⏳ Abriendo " + ch + " en la tele…");
            }
            case "open_kick": {
                String ch = a.optString("channel").trim().replace("@", "");
                if (!Kick.CHANNEL.matcher(ch).matches()) throw new IllegalArgumentException("Nombre de canal de Kick inválido");
                if (!device.installed(device.kickPkg())) throw new IllegalStateException("La app de Kick no está instalada en la tele");
                if (opening.contains("kick:" + ch.toLowerCase())) return new JSONObject().put("message", "⏳ Ya estoy abriendo " + ch + " en Kick…");
                synchronized (store) {
                    store.st.put("manual_hold_until", System.currentTimeMillis() / 1000 + 60L * store.cfg.optInt("manual_hold_minutes", 60));
                    store.st.remove("kick_last_auto");
                    store.st.remove("last_auto_channel");
                }
                pool.execute(() -> openKickAndVerify(ch, "manual"));
                return new JSONObject().put("message", "⏳ Abriendo " + ch + " en Kick…");
            }
            case "tv_on":   // proto 10: botón «Encender la tele» de Mochi TV
                pool.execute(() -> tvOn("la encendiste desde Mochi TV"));
                return new JSONObject().put("message", "📺 Encendiendo la tele…");
            case "tv_off":  // proto 11: botón «Apagar» de Mochi TV
                pool.execute(() -> tvOff("la apagaste desde Mochi TV"));
                return new JSONObject().put("message", "🌙 Apagando la tele…");
            case "cfg_export": return cfgExport();
            case "cfg_import": return cfgImport(a.optJSONObject("cfg"));
            case "pieza_free":
                pieza.free();
                wakeUp();
                return state();
            case "cec_info":
                return new JSONObject().put("message", pieza.diag.isEmpty() ? cecInfo() : pieza.diag);
            case "key": {   // 3.9: «veces» (1-30) en un solo proceso: antes Puente mandaba una orden por toque
                String k = a.optString("key");
                int veces = a.optInt("veces", 1);
                if (veces < 1 || veces > maxVeces(k)) throw new IllegalArgumentException("veces: de 1 a " + maxVeces(k) + " para «" + k + "»");
                if (!device.key(k, veces)) throw new RuntimeException("Android no aceptó la tecla");
                return new JSONObject().put("message", veces > 1 ? k + " ×" + veces : k).put("veces", veces);
            }
            case "toggle": {
                String what = a.optString("what");
                String key = what.equals("auto") ? "auto_enabled" : what.equals("alarm") ? "pluto_alarm_enabled" : what.equals("captures") ? "screenshot_enabled" : null;
                if (key == null) throw new IllegalArgumentException("ajuste desconocido");
                store.setCfg(key, !store.cfg.optBoolean(key, key.equals("screenshot_enabled")));
                if (key.equals("auto_enabled")) { clearHold(); wakeUp(); }
                return state();
            }
            case "resume_auto":
                clearHold();
                wakeUp();
                return state();
            case "search": {
                String q = a.optString("q").trim();
                return new JSONObject().put("results", q.isEmpty() ? new JSONArray() : twitch.search(q.length() > 40 ? q.substring(0, 40) : q));
            }
            case "vol_pasos": {   // 3.8: subir o bajar N puntos en un solo viaje (la TCL sube 1 punto por tecla)
                int n = a.getInt("pasos");
                if (n == 0 || n < -100 || n > 100) throw new IllegalArgumentException("pasos: de -100 a 100, sin 0");
                if (soyLaTele() && volumenUnido()) {   // 3.9: directo por la API, sin teclas
                    android.media.AudioManager am = audio();
                    if (am != null) {
                        int objetivo = Math.max(0, Math.min(100, am.getStreamVolume(3) + n));
                        if (volumenPorApi(objetivo)) return new JSONObject().put("message", "🔊 Volumen de la tele en " + objetivo);
                    }
                    store.setState("vol_api", false);
                }
                Shell.run(teclasVolumen(n > 0 ? 24 : 25, Math.abs(n)), 30);
                return new JSONObject().put("message", (n > 0 ? "🔊 Subí " : "🔉 Bajé ") + Math.abs(n) + " puntos el volumen");
            }
            case "player": {   // 3.10: Mochi Player por comandos (canales y «seguir viendo» por id opaco; nunca enlaces)
                if (!device.installed(PLAYER_PKG)) throw new IllegalStateException("Mochi Player no está instalada en esta tele");
                String acc = a.optString("accion", "canales");
                if (acc.equals("canales")) {
                    String q = a.optString("buscar", "").trim();
                    if (q.length() > 40 || !q.matches("[\\p{L}\\p{N} .&+-]*")) throw new IllegalArgumentException("buscar: hasta 40 letras o números");
                    return playerPedir("canales", q);
                }
                if (acc.equals("recientes")) return playerPedir("recientes", "");
                if (PLAYER_IA.contains(acc)) {
                    if (device.playerVersion() < Device.PLAYER_IA) throw new IllegalStateException("Actualiza Mochi Player en esta tele (5.7 o más nueva)");
                    long t0 = android.os.SystemClock.elapsedRealtime();
                    JSONObject res = playerIA(acc, playerArgs(acc, a));
                    String abre = res.optString("abrir");
                    res.remove("abrir");
                    if (!acc.equals("ver_anime") || abre.isEmpty()) return res;   // con «elegir» no se abre nada
                    if (!abre.matches("a[0-9a-f]{16}")) throw new IllegalStateException("Respuesta rara de Mochi Player");
                    // si quien preguntó ya no está esperando, abrirlo ahora sería una sorpresa (y por Telegram podría llegar dos veces)
                    if (android.os.SystemClock.elapsedRealtime() - t0 > 13_000) throw new IllegalStateException("El sitio de anime está lento: no abrí nada. Prueba de nuevo");
                    playerAbrir(abre);
                    return res.put("message", "▶️ Abriendo en Mochi Player: " + res.optString("titulo"));
                }
                String id;
                if (acc.equals("poner")) {
                    id = a.optString("id");
                    if (!id.matches("[cr][0-9a-f]{16}")) throw new IllegalArgumentException("Id inválido (sale de canales o recientes)");
                } else if (acc.equals("seguir")) {
                    org.json.JSONArray r = playerPedir("recientes", "").optJSONArray("recientes");
                    if (r == null || r.length() == 0) throw new IllegalStateException("Mochi Player no tiene nada en «Seguir viendo»");
                    id = r.getJSONObject(0).optString("id");
                    if (!id.matches("[cr][0-9a-f]{16}")) throw new IllegalStateException("Respuesta rara de Mochi Player");
                } else throw new IllegalArgumentException("accion: canales, recientes, poner, seguir, buscar_anime, ver_anime, anime_nuevo, estado o control");
                playerAbrir(id);
                return new JSONObject().put("message", "▶️ Poniendo en Mochi Player");
            }
            case "tmplayer": {   // 3.7: TMPlayer por comandos (tarjetas de la pantalla de inicio)
                if (!device.installed(TMPlayerHome.PKG)) throw new IllegalStateException("TMPlayer no está instalada en esta tele");
                String acc = a.optString("accion", "lista");
                if (acc.equals("lista")) return new JSONObject().put("videos", TMPlayerHome.list());
                if (!acc.equals("poner") && !acc.equals("seguir")) throw new IllegalArgumentException("accion: lista, poner o seguir");
                if (acc.equals("poner") && !a.optString("id").matches("-?\\d{1,18}:\\d{1,18}:\\d{1,9}")) throw new IllegalArgumentException("Id de video inválido");
                pauseForManualUse();
                peers.clearMine();
                synchronized (device.lock) { device.wake(); }
                if (acc.equals("poner")) {
                    TMPlayerHome.play(a.optString("id"));
                    return new JSONObject().put("message", "▶️ Poniendo el video en TMPlayer");
                }
                if (acc.equals("seguir")) {
                    TMPlayerHome.openContinue();
                    return new JSONObject().put("message", "▶️ TMPlayer abierto en «Seguir viendo»");
                }
                throw new IllegalArgumentException("accion: lista, poner o seguir");
            }
            case "pluto_find": {   // 3.6: canales de Pluto TV por nombre (la lista depende del país: la busca la tele)
                String q = a.optString("q").trim();
                if (q.isEmpty() || q.length() > 60) throw new IllegalArgumentException("Dime qué canal buscar (hasta 60 letras)");
                return new JSONObject().put("results", PlutoFind.find(q, Math.max(1, Math.min(10, a.optInt("limit", 8)))));
            }
            case "apps": return new JSONObject().put("apps", apps.list("music".equals(a.optString("kind"))))
                    .put("free_mb", new android.os.StatFs("/data").getAvailableBytes() >> 20);
            case "app_info": return new JSONObject().put("app", apps.info(Apps.checkPkg(a.optString("package"))));
            case "free_cache": return apps.freeCache();
            case "app_do": return apps.act(Apps.checkPkg(a.optString("package")), a.optString("what"), a.optBoolean("confirm"));
            case "open_app": {
                String p = a.optString("package");
                if (!p.matches("[A-Za-z0-9_.]{3,100}")) throw new IllegalArgumentException("Paquete inválido");
                pauseForManualUse();
                if (!device.launch(p)) throw new RuntimeException("No pude abrir esa app");
                peers.clearMine();
                return new JSONObject().put("message", "▶️ Abriendo la app en la tele.");
            }
            case "shizuku":
                if (!Shell.ready()) AdbLocal.retryNow();
                NucleoLauncher.retryNow();
                return new JSONObject().put("message", Shell.ready() ? "La llave responde: " + Shell.modeText() + " (" + Shell.lastLatencyMs + " ms por orden)."
                        : "dinamico".equals(AdbLocal.kind) || AdbLocal.kind.isEmpty() || "cerrado".equals(AdbLocal.kind)
                        ? "La tele todavía no puede ejecutar órdenes. Lo estoy intentando otra vez."
                        : "La tele tiene ADB en puerto fijo, pero falta aceptar el aviso «¿Permitir la depuración?» en la tele (marca «Permitir siempre»).");
            case "log": return new JSONObject().put("log", Log.tail(60));   // con «hours» va como archivo (Lan/Telegram)
            case "set": return setConfig(a);
            case "rotate_key": throw new IllegalStateException("La clave solo se cambia por el Wi-Fi de casa");
            case "casa": throw new IllegalStateException("Eso solo se cambia por el Wi-Fi de casa");
            case "twitch_session": throw new IllegalStateException("La sesión de Twitch solo se pasa por el Wi-Fi de casa");
            case "media_volume": {   // 3.3: volumen del aparato (no HDMI-CEC), en porcentaje. Orden fija con número validado.
                int level = a.getInt("level");
                if (level < 0 || level > 100) throw new IllegalArgumentException("Volumen inválido (0 a 100)");
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[0\\.\\.(\\d+)\\]")
                        .matcher(Shell.run("cmd media_session volume --stream 3 --get", 8).text());
                int max = m.find() ? Integer.parseInt(m.group(1)) : 15;
                int v = Math.round(level * max / 100f);
                if (!Shell.run("cmd media_session volume --stream 3 --set " + v, 8).ok()) throw new RuntimeException("Android no aceptó el volumen");
                return new JSONObject().put("message", "🔊 Volumen del aparato en " + level + "% (" + v + " de " + max + ")");
            }
            case "brightness": {   // 3.3: brillo de la pantalla en porcentaje (en teles que lo permiten)
                int level = a.getInt("level");
                if (level < 0 || level > 100) throw new IllegalArgumentException("Brillo inválido (0 a 100)");
                int v = Math.max(1, Math.round(level * 255 / 100f));
                Shell.run("settings put system screen_brightness_mode 0", 6);
                if (!Shell.run("settings put system screen_brightness " + v, 6).ok()) throw new RuntimeException("Android no aceptó el brillo");
                return new JSONObject().put("message", "🔆 Brillo en " + level + "%");
            }
            case "tv_volume": {
                if (pieza.enabled() && !soyLaTele()) throw new IllegalStateException("Con «Tele compartida» activado no se usa HDMI-CEC");
                int level = a.getInt("level");
                if (level < 0 || level > 100) throw new IllegalArgumentException("Volumen inválido (0 a 100)");
                // 3.9: en la propia tele se hace al tiro y se contesta cuando quedó (antes «unos 15 s…» y sin confirmar)
                if (soyLaTele()) return new JSONObject().put("message", volumenEnLaTele(level)).put("level", level);
                pool.execute(() -> tvVolumeNow(level));
                return new JSONObject().put("message", "🔊 Dejando la TV en " + level + " (unos 15 s)…");
            }
            case "adb_open":   // proto 13: abrir la depuración inalámbrica un rato (mantenimiento), 0 = cerrar
                return adbOpen(a.optInt("minutes", 60));
            case "twitch_login": {
                // abre el inicio de sesión de Twitch en el navegador propio; se completa con el touchpad de Mochi TV
                pauseForManualUse();
                peers.clearMine();
                pool.execute(() -> {
                    boolean ok;
                    synchronized (device.lock) { device.wake(); ok = device.openWeb("https://www.twitch.tv/login"); }
                    result(ok ? "🔑 Inicio de sesión de Twitch abierto en la tele" : "❌ Android no aceptó abrir el navegador");
                });
                return new JSONObject().put("message", "🔑 Abriendo el inicio de sesión de Twitch en la tele… Usa el touchpad de Control.");
            }
            case "alarm_test":
                pool.execute(this::runAlarm);
                return new JSONObject().put("message", "⏰ Probando el despertador en la tele…");
            case "open_url": {
                String url = a.optString("url").trim();
                java.util.regex.Matcher km = Device.KICK_CANAL.matcher(url);
                if (km.find()) return action("open_kick", new JSONObject().put("channel", km.group(1)));
                String app = Device.appFor(url);
                if (app == null) {   // 3.11: sin app propia (Facebook, TikTok, Instagram, .m3u8, otras webs) → Mochi Player
                    String mal = device.playerProblem(url);
                    if (mal != null) throw new IllegalArgumentException(mal);
                    pauseForManualUse();
                    peers.clearMine();
                    pool.execute(() -> {
                        String err;
                        synchronized (device.lock) { err = device.openPlayer(url); }
                        result(err == null ? "▶️ Enlace abierto en Mochi Player" : "⚠️ " + err);
                    });
                    return new JSONObject().put("message", "▶️ Abriendo en Mochi Player…").put("app", Device.PLAYER);
                }
                if (!app.equals(Device.TWITCH)) {
                    // 3.6: se revisa ANTES de contestar: si ninguna app de la tele recibe el enlace, es un error (no «Abriendo…»)
                    String bad = Device.linkProblem(url);
                    if (bad != null) throw new IllegalArgumentException(bad);
                }
                final String target = app.equals(Device.TWITCH) ? Device.TWITCH : device.target(url);
                if (target == null) {
                    StringBuilder faltan = new StringBuilder();
                    for (String c : Device.candidates(app)) faltan.append(faltan.length() == 0 ? "" : " ni ").append(Device.appName(c));
                    throw new IllegalArgumentException("Ninguna app de la tele abre ese enlace (no está " + faltan + ")");
                }
                if (app.equals(Device.TWITCH)) {   // 3.11.1: un clip o un video guardado ya no se toma como nombre de canal
                    java.util.regex.Matcher m = Device.TWITCH_CANAL.matcher(url);
                    if (!m.find()) throw new IllegalArgumentException("De Twitch la tele solo abre canales, todavía no clips ni videos guardados");
                    pauseForManualUse();
                    return action("open", new JSONObject().put("channel", m.group(1)));
                }
                pauseForManualUse();
                peers.clearMine();
                pool.execute(() -> {
                    String err;
                    synchronized (device.lock) { err = device.openAndPlay(url); }
                    result(err == null ? "▶️ Enlace abierto en " + Device.appName(target) : "⚠️ " + err);
                });
                return new JSONObject().put("message", "▶️ Abriendo en " + Device.appName(target) + "…").put("app", target);
            }
            default: throw new IllegalArgumentException("acción desconocida");
        }
    }

    String alarmUrl() {
        String u = store.cfg.optString("alarm_url", "");
        return u.isEmpty() ? store.cfg.optString("alarm_youtube_url", "") : u;
    }

    /** Cambios de configuración que manda el celular (solo claves conocidas y validadas). */
    private JSONObject setConfig(JSONObject a) throws Exception {
        java.util.Iterator<String> keys = a.keys();
        boolean channelsChanged = false;
        while (keys.hasNext()) {
            String k = keys.next();
            Object v = a.get(k);
            switch (k) {
                case "channels": {
                    JSONArray in = a.getJSONArray(k), out = new JSONArray();
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (int i = 0; i < in.length(); i++) {
                        String c = in.getString(i).trim().replace("@", "");
                        if (Twitch.CHANNEL.matcher(c).matches() && seen.add(c.toLowerCase())) out.put(c);
                    }
                    if (out.length() > 10) throw new IllegalArgumentException("Máximo 10 canales en la lista");
                    java.util.Set<String> before = new java.util.HashSet<>();
                    for (String c : store.channels()) before.add(c.toLowerCase());
                    store.setCfg("channels", out);
                    if (!a.has("lista_at")) store.setCfg("lista_at", System.currentTimeMillis());   // lista compartida: la más nueva gana
                    // 2.25: reordenar no cambia a quién escucha EventSub; solo se reconecta si entró o salió un canal
                    if (!before.equals(seen)) channelsChanged = true;
                    break;
                }
                case "kick_channels": {
                    JSONArray in = a.getJSONArray(k), out = new JSONArray();
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (int i = 0; i < in.length(); i++) {
                        String c = in.getString(i).trim().replace("@", "").replaceAll("(?i)^https?://(www\\.)?kick\\.com/", "").replaceAll("[/?#].*$", "");
                        if (!Kick.CHANNEL.matcher(c).matches()) throw new IllegalArgumentException("Canal de Kick inválido: " + c);
                        if (seen.add(c.toLowerCase())) out.put(c.toLowerCase());
                    }
                    if (out.length() > 10) throw new IllegalArgumentException("Máximo 10 canales de Kick");
                    store.setCfg("kick_channels", out);
                    if (!a.has("lista_at")) store.setCfg("lista_at", System.currentTimeMillis());
                    break;
                }
                case "lista_at":   // hora de la lista compartida (la manda Mochi TV o viene del mensaje fijado)
                    store.setCfg(k, a.getLong(k));
                    break;
                case "twitch_web_mode":
                    if (!v.equals("mobile") && !v.equals("desktop")) throw new IllegalArgumentException("twitch_web_mode: mobile o desktop");
                    store.setCfg(k, v);
                    Log.i("TWITCH WEB", "Modo " + (v.equals("mobile") ? "celular" : "escritorio"));
                    break;
                case "twitch_web_chat":
                    store.setCfg(k, a.getBoolean(k));
                    Log.i("TWITCH WEB", a.getBoolean(k) ? "Con chat" : "Sin chat");
                    break;
                case "twitch_web":
                    store.setCfg(k, a.getBoolean(k));
                    Log.i("TWITCH WEB", a.getBoolean(k) ? "Twitch se abre en el navegador de Mochi" : "Twitch se abre en la app de Twitch");
                    break;
                case "bot_orders": case "nucleo":   // 3.13 (proto 23): ya no se eligen; una Mochi TV vieja los puede mandar igual
                    Log.i("AJUSTES", "Ignoro «" + k + "»: el núcleo va siempre activado y las órdenes escritas en el bot, siempre apagadas");
                    break;
                case "pieza_mode": case "memory_guard":
                    store.setCfg(k, a.getBoolean(k));
                    if (k.equals("pieza_mode") && !a.getBoolean(k)) store.setState("pieza_waiting", false);
                    break;
                case "pieza_resume":
                    if (!v.equals("auto") && !v.equals("wait")) throw new IllegalArgumentException("pieza_resume: auto o wait");
                    store.setCfg(k, v);
                    if (v.equals("auto")) store.setState("pieza_waiting", false);
                    break;
                case "memory_guard_max":
                    store.setCfg(k, Math.max(1, Math.min(10, a.getInt(k))));
                    break;
                case "adb_port": {   // 3.2 (proto 14): otro puerto fijo de ADB para la llave sin Shizuku (0 = automático)
                    int p = a.getInt(k);
                    if (p < 0 || p > 65535) throw new IllegalArgumentException("Puerto de ADB inválido");
                    store.setCfg(k, p);
                    AdbLocal.retryNow();
                    break;
                }
                case "guard_keep": {
                    JSONArray in = a.getJSONArray(k), out = new JSONArray();
                    for (int i = 0; i < in.length() && i < 30; i++) out.put(Apps.checkPkg(in.getString(i).trim()));
                    store.setCfg(k, out);
                    break;
                }
                case "kick_package":
                    store.setCfg(k, String.valueOf(v).isEmpty() ? "" : Apps.checkPkg(String.valueOf(v)));
                    break;
                case "device_name": {
                    String n = String.valueOf(v).replaceAll("[\\p{Cntrl}]", "").trim();
                    store.setCfg(k, n.length() > 40 ? n.substring(0, 40) : n);
                    break;
                }
                case "pluto_alarm_time":
                case "schedule_start":
                case "schedule_end":
                    if (!String.valueOf(v).matches("([01]\\d|2[0-3]):[0-5]\\d")) throw new IllegalArgumentException("Hora inválida (usa HH:MM)");
                    store.setCfg(k, String.valueOf(v));
                    break;
                case "telegram_enabled":
                case "eventsub_enabled":
                case "share_streams":
                    store.setCfg(k, a.getBoolean(k));
                    break;
                case "alarm_volume": {
                    int vol = a.getInt(k);
                    if (vol < -1 || vol > 100) throw new IllegalArgumentException("Volumen inválido (0 a 100, o -1 para no tocarlo)");
                    store.setCfg(k, vol);
                    break;
                }
                case "alarm_days": {
                    org.json.JSONArray daysIn = a.getJSONArray(k), daysOut = new org.json.JSONArray();
                    java.util.Set<Integer> daySet = new java.util.TreeSet<>();
                    for (int i = 0; i < daysIn.length(); i++) { int dd = daysIn.getInt(i); if (dd < 1 || dd > 7) throw new IllegalArgumentException("Día inválido"); daySet.add(dd); }
                    if (daySet.isEmpty()) throw new IllegalArgumentException("Elige al menos un día (o apaga el despertador)");
                    for (int dd : daySet) daysOut.put(dd);
                    store.setCfg(k, daysOut);
                    break;
                }
                case "alarm_url": {
                    String u = String.valueOf(v).trim();
                    String fam = u.isEmpty() ? null : Device.appFor(u);
                    if (!u.isEmpty() && (fam == null || Device.TWITCH.equals(fam) || Device.TMPLAYER.equals(fam) || Device.linkProblem(u) != null))
                        throw new IllegalArgumentException("El despertador acepta enlaces de YouTube, YouTube Music o Pluto TV");
                    store.setCfg("alarm_url", u);
                    store.setCfg("alarm_youtube_url", "");
                    break;
                }
                case "pluto_alarm_enabled":
                    store.setCfg(k, a.getBoolean(k));
                    break;
                case "auto_enabled": case "screenshot_enabled": case "schedule_enabled": case "chat_notify":
                    store.setCfg(k, a.getBoolean(k));
                    if (k.equals("auto_enabled") && a.getBoolean(k)) { clearHold(); store.setState("pieza_waiting", false); }   // encender = que funcione ya
                    break;
                case "switch_mode":
                    if (!v.equals("priority") && !v.equals("wait")) throw new IllegalArgumentException("Modo inválido");
                    store.setCfg(k, v);
                    break;
                case "manual_hold_minutes":
                    store.setCfg(k, Math.max(5, Math.min(240, a.getInt(k))));
                    break;
                case "claude":   // 3.5: el veto de Mochi TV, vale para el Puente directo y para el del celular
                    store.setCfg(k, a.getBoolean(k));
                    if (!a.getBoolean(k)) puente.cortar(); else puente.despertar();
                    break;
                default:
                    throw new IllegalArgumentException("Ajuste desconocido: " + k);
            }
        }
        if (channelsChanged) { eventsub.restart(); lastPulse = 0; }
        wakeUp();
        if (importing) return new JSONObject();
        Log.i("AJUSTES", "Cambiado desde el celular: " + a.names());
        return state();
    }

    // ── horarios de cada canal y «pulso» para la notificación fija del celular ──
    private long lastPulse;
    private String lastLiveSet = "";

    synchronized void markChannel(String login, boolean live, long startedAt) {
        try {
            JSONObject all = store.st.optJSONObject("chan_times");
            if (all == null) { all = new JSONObject(); store.st.put("chan_times", all); }
            JSONObject c = all.optJSONObject(login);
            if (c == null) { c = new JSONObject(); all.put(login, c); }
            long now = System.currentTimeMillis() / 1000;
            if (live) {
                if (!c.optBoolean("live")) { c.put("start", startedAt > 0 ? startedAt : now); c.put("live", true); }
                else if (startedAt > 0) c.put("start", startedAt);
            } else if (c.optBoolean("live")) {
                c.put("end", now).put("live", false);
                if (c.has("start")) c.put("duration", now - c.optLong("start"));
            }
            store.saveState();
        } catch (Exception ignored) { }
    }

    private void pulseLoop() {
        while (running) {
            try {
                List<String> names = new ArrayList<>();
                for (String c : store.channels()) names.add(c);
                Map<String, JSONObject> info = twitch.info(names, false);
                JSONArray live = new JSONArray();
                StringBuilder set = new StringBuilder();
                for (String c : store.channels()) {
                    JSONObject e = info.get(c.toLowerCase());
                    boolean on = e != null && e.optBoolean("live");
                    long started = 0;
                    if (on) try { started = java.time.Instant.parse(e.optString("started_at")).getEpochSecond(); } catch (Exception ignored) { }
                    markChannel(c.toLowerCase(), on, started);
                    if (on) {
                        live.put(new JSONObject().put("ch", c).put("name", e.optString("name", c)).put("viewers", e.optInt("viewers")).put("game", e.optString("game")));
                        set.append(c.toLowerCase()).append(',');
                    }
                }
                long now = System.currentTimeMillis();
                if (!set.toString().equals(lastLiveSet) || now - lastPulse > 10 * 60_000) {
                    lastLiveSet = set.toString();
                    lastPulse = now;
                    double[] t = Shell.ready() ? device.temperatures() : null;
                    JSONObject sys = device.system();
                    buzon.event("pulse", new JSONObject().put("live", live).put("watching", store.st.optString("confirmed_channel", ""))
                            .put("temp", t == null ? 0 : Math.round(t[0])).put("ram_used_mb", sys.optLong("ram_used_mb")).put("ram_total_mb", sys.optLong("ram_total_mb"))
                            .put("auto", store.cfg.optBoolean("auto_enabled")).put("showing", peers.showing())
                            .put("lan", lanAddress() == null ? "" : lanAddress())
                            .put("puente", puente.estado()), 15 * 60_000L);   // 3.5: Mamá renueva el boleto con esto   // 2.25: si cambió la IP, Mamá la aprende
                }
            } catch (Exception e) {
                Log.w("PULSO", e.getMessage());
            }
            sleep(lastPulse == 0 ? 20_000 : 5 * 60_000);
        }
    }

    /**
     * Abriste algo a mano (otra app o un enlace): el automático espera `manual_hold_minutes` y después
     * vuelve solo. Ya no hay pausas sin fin: el interruptor «Twitch automático» es el que manda.
     */
    void pauseForManualUse() {
        if (!store.cfg.optBoolean("auto_enabled")) return;
        synchronized (store) {
            try { store.st.put("manual_hold_until", System.currentTimeMillis() / 1000 + 60L * store.cfg.optInt("manual_hold_minutes", 60)); } catch (Exception ignored) { }
            store.st.remove("last_auto_channel");
        }
        store.saveState();
    }

    void clearHold() {
        synchronized (store) { try { store.st.put("manual_hold_until", 0).put("pieza_waiting", false); } catch (Exception ignored) { } store.st.remove("remote_auto_paused"); }
        store.saveState();
    }

    boolean autoPaused() {
        return store.st.optLong("manual_hold_until") > System.currentTimeMillis() / 1000;
    }

    // ── abrir y comprobar ───────────────────────────────────────────────────
    /** Aperturas en curso («twitch:canal», «kick:canal»): mientras una se comprueba, pedir la misma no lanza otra. */
    private final java.util.Set<String> opening = java.util.concurrent.ConcurrentHashMap.newKeySet();

    void openAndVerify(String channel, String source) {
        String key = "twitch:" + channel.toLowerCase();
        if (!opening.add(key)) return;
        try { openAndVerify0(channel, source); } finally { opening.remove(key); }
    }

    private void openAndVerify0(String channel, String source) {
        if (source.equals("auto") && pieza.blocksAuto()) { Log.i("APERTURA", "Tele en uso: no abro " + channel); return; }
        synchronized (device.lock) {
            Log.i("APERTURA", channel + " (" + source + ")");
            webVideoAt = 0;   // el aviso «el video avanza» del canal anterior no confirma este
            boolean ok = device.openChannel(channel);
            synchronized (store) {
                try {
                    store.st.put("last_channel", channel);
                    store.st.remove("confirmed_channel");
                    store.st.remove("kick_confirmed");     // Twitch tomó la tele: Kick ya no está en pantalla
                    store.st.remove("kick_last_auto");
                    store.st.remove("kick_last_channel");
                    store.st.put("last_open_at", System.currentTimeMillis() / 1000);
                    store.st.put("last_source", source);
                    if (source.equals("auto")) store.st.put("last_auto_channel", channel);
                } catch (Exception ignored) { }
            }
            store.saveState();
            if (!ok) { result("❌ Android no aceptó abrir " + channel); peers.clearMine(); return; }
            peers.setMine("twitch", channel, !source.equals("auto"));
        }
        // El navegador de Mochi tarda ~30 s en sonar (medido 10/12 en la TV-Box: página 9 s, reproductor 18 s, video 31 s);
        // la app de Twitch, menos. Con el navegador se espera hasta 60 s por intento.
        boolean web = device.twitchWeb();
        int checks = web ? 20 : 6;
        // con el navegador no se rinde rápido: hasta 4 intentos (cada uno despierta el aparato si hace falta)
        int attempts = web ? 4 : 2;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            for (int i = 0; i < checks; i++) {
                sleep(3000);
                if (!channel.equals(store.st.optString("last_channel"))) return;   // otra orden tomó la tele
                playingAt = 0;
                if (Device.isTwitch(device.foreground()) && Boolean.TRUE.equals(playing())) {
                    store.setState("confirmed_channel", channel);
                    store.setState("confirmed_at", System.currentTimeMillis() / 1000);
                    store.setState("auto_open_tries", 0);
                    result("✅ " + channel + ": Twitch está reproduciendo el directo" + (device.twitchWeb() ? " (navegador de Mochi)." : "."));
                    // abierto a mano y fuera de la lista: suscribirse también a él, para saber al instante cuándo termina
                    if (!java.util.Arrays.asList(store.channels()).contains(channel.toLowerCase())) eventsub.restart();
                    if (source.equals("auto")) liveCard(channel);
                    return;
                }
            }
            if (attempt < attempts) {
                if (source.equals("auto") && pieza.blocksAuto()) return;
                if (web && !device.awake()) { Log.i("APERTURA", "el aparato se durmió; lo despierto y sigo con " + channel); device.wake(); }
                String fgNow = device.foreground();
                if (web && Device.TWITCH_WEB.equals(fgNow) && attempt < 2) {
                    // el navegador sigue abierto: pedirlo otra vez recargaría la página y empezaría de cero; se espera un poco más
                    Log.i("APERTURA", "el navegador todavía no suena; espero un poco más a " + channel);
                    continue;
                }
                Log.i("APERTURA", "sin video (intento " + attempt + " de " + attempts + ", en pantalla: " + (fgNow == null ? "nada" : fgNow) + "); pido " + channel + " otra vez");
                webVideoAt = 0;
                device.openChannel(channel);
            }
        }
        if (channel.equals(store.st.optString("last_channel"))) peers.clearMine();
        openFailed("twitch", channel, source, "");
    }

    private String fgName() { String fg = device.foreground(); return fg == null ? "nada" : fg; }

    /**
     * Un directo no arrancó. Pedido a mano: se avisa ya. Automático: se reintenta hasta 3 veces en silencio
     * (solo queda en el registro) y se avisa una sola vez al rendirse; ese canal queda de lado hasta que termine
     * (o 3 h) y el automático sigue con el resto de la lista.
     */
    private void openFailed(String pf, String ch, String source, String why) {
        boolean kick = pf.equals("kick");
        // Kick se abre pero no entra al canal: si el canal está en vivo, lo más probable es que Kick cambió por dentro
        String hint = why.equals("kick_nav") ? " Kick se abrió pero no entró al canal: si está en vivo, puede que una actualización de Kick haya cambiado y haya que ajustar Mochi Hija." : "";
        String app = kick ? "Kick" : "Twitch";
        Log.i("APERTURA", "No arrancó " + ch + " en " + app + " · en pantalla quedó: " + fgName());
        if (source.equals("auto")) {
            int tries = store.st.optInt(kick ? "kick_open_tries" : "auto_open_tries");
            if (tries < 3) { result("⚠️ " + ch + " no arrancó en " + app + " (intento " + Math.max(1, tries) + " de 3): reintento en unos minutos."); return; }
            markFailed(pf, ch);
            synchronized (store) {
                if (kick) { store.st.remove("kick_last_auto"); store.st.remove("kick_open_tries"); }
                else { store.st.remove("last_auto_channel"); store.st.remove("auto_open_tries"); }
            }
            store.saveState();
            result("⚠️ " + ch + " no arrancó en " + app + " tras 3 intentos: el automático sigue con el resto de la lista.");
            try {
                JSONObject d = new JSONObject().put("ch", ch).put("auto", true).put("tries", 3);
                if (kick) d.put("pf", "kick");
                if (!why.isEmpty()) d.put("why", why);
                buzon.event("open_failed", d);
            } catch (Exception ignored) { }
            notify("⚠️ " + label() + " · No pude abrir el directo de " + ch + (kick ? " en Kick" : "") + " después de 3 intentos. "
                    + "El automático lo deja de lado y sigue con el resto de tu lista." + hint);
            wakeUp();
            return;
        }
        result("⚠️ Pedí " + ch + " dos veces, pero " + app + " no está reproduciendo.");
        try {
            JSONObject d = new JSONObject().put("ch", ch);
            if (kick) d.put("pf", "kick");
            if (!why.isEmpty()) d.put("why", why);
            buzon.event("open_failed", d);
        } catch (Exception ignored) { }
        notify("⚠️ " + label() + " · Pedí el directo de " + ch + (kick ? " en Kick" : "") + " dos veces, pero no se está reproduciendo." + hint);
    }

    // canales que el automático dejó de lado porque no arrancaron (clave "twitch:canal" → hasta cuándo, en segundos)
    private void markFailed(String pf, String ch) {
        synchronized (store) {
            try {
                JSONObject f = store.st.optJSONObject("auto_failed");
                if (f == null) { f = new JSONObject(); store.st.put("auto_failed", f); }
                f.put(pf + ":" + ch.toLowerCase(), System.currentTimeMillis() / 1000 + 3 * 3600);
            } catch (Exception ignored) { }
        }
        store.saveState();
    }

    private boolean failedRecently(String pf, String ch) {
        JSONObject f = store.st.optJSONObject("auto_failed");
        return f != null && f.optLong(pf + ":" + ch.toLowerCase()) > System.currentTimeMillis() / 1000;
    }

    /** El canal ya no está en vivo: la próxima vez que empiece se vuelve a intentar. */
    private void clearFailed(String pf, String ch) {
        JSONObject f = store.st.optJSONObject("auto_failed");
        if (f == null || !f.has(pf + ":" + ch.toLowerCase())) return;
        synchronized (store) { f.remove(pf + ":" + ch.toLowerCase()); }
        store.saveState();
    }

    private void result(String text) { Log.i("RESULTADO", text); store.setState("last_result", text); }

    // ── Twitch automático ───────────────────────────────────────────────────
    private boolean withinSchedule() {
        if (!store.cfg.optBoolean("schedule_enabled")) return true;
        Calendar c = Calendar.getInstance();
        int now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        int a = minutes(store.cfg.optString("schedule_start", "08:00")), b = minutes(store.cfg.optString("schedule_end", "23:00"));
        return a <= b ? (now >= a && now < b) : (now >= a || now < b);
    }

    static int minutes(String hhmm) {
        try { String[] p = hhmm.split(":"); return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]); } catch (Exception e) { return 0; }
    }

    private void autoLoop() {
        while (running) {
            long delay = eventsub.connected ? 600_000 : 60_000;   // con avisos al instante, consulta de respaldo cada 10 min
            try {
                if (store.cfg.optBoolean("auto_enabled") && bootSettled && !autoPaused() && withinSchedule() && Shell.ready() && !pieza.blocksAuto()) autoTick();
                if (!store.st.optString("last_auto_channel").isEmpty() && !store.st.has("confirmed_channel")) delay = Math.min(delay, 90_000);
                if (!store.st.optString("kick_last_auto").isEmpty() && !store.st.has("kick_confirmed")) delay = Math.min(delay, 90_000);
                if (store.kickChannels().length > 0) delay = Math.min(delay, 120_000);   // Kick no avisa al instante: se consulta cada 2 min
                long hold = store.st.optLong("manual_hold_until") * 1000 - System.currentTimeMillis();
                if (hold > 0) delay = Math.min(delay, hold + 1000);
            } catch (Exception e) {
                Log.w("AUTO", "consulta: " + e.getMessage());
                delay = 30_000;
            }
            waitFor(delay);
        }
    }

    private void autoTick() throws Exception {
        String[] chans = store.channels();
        String confirmed = store.st.optString("confirmed_channel", "");
        List<String> names = new ArrayList<>();
        for (String c : chans) names.add(c);
        if (!confirmed.isEmpty()) names.add(confirmed);
        Map<String, JSONObject> info;
        if (names.isEmpty()) info = new java.util.HashMap<>();
        else try { info = twitch.info(names, true); } catch (Exception e) {
            // Twitch no respondió: si no hay nada de Twitch en pantalla, Kick puede seguir solo
            if (confirmed.isEmpty() && store.st.optString("last_auto_channel").isEmpty() && store.kickChannels().length > 0) {
                Log.w("AUTO", "Twitch: " + e.getMessage() + " · reviso Kick");
                kickTick();
                return;
            }
            throw e;
        }
        for (Map.Entry<String, long[]> e : eventsub.recent.entrySet()) {   // el aviso manda sobre la API, que tarda
            if (System.currentTimeMillis() - e.getValue()[1] > 60_000 || !info.containsKey(e.getKey())) continue;
            info.get(e.getKey()).put("live", e.getValue()[0] == 1);
        }
        // el primero en vivo que no esté mostrando otra tele (reparto entre teles)
        String first = null;
        for (String c : chans) {
            JSONObject e = info.get(c.toLowerCase());
            if (e == null || !e.optBoolean("live")) { clearFailed("twitch", c); continue; }
            if (!peers.takenByOther("twitch", c) && !failedRecently("twitch", c)) { first = c; break; }
        }
        boolean confirmedLive = !confirmed.isEmpty() && info.containsKey(confirmed.toLowerCase()) && info.get(confirmed.toLowerCase()).optBoolean("live");
        if (confirmedLive && store.st.optString("last_source").equals("auto") && peers.takenByOther("twitch", confirmed)) {
            // otra tele tiene este mismo directo y le corresponde: esta pasa al siguiente de la lista
            Log.i("REPARTO", "Otra tele muestra " + confirmed + ": paso al siguiente de la lista");
            yieldTo(first, Device.TWITCH);
            return;
        }
        if (confirmedLive) {
            if ("priority".equals(store.cfg.optString("switch_mode")) && first != null && !first.equalsIgnoreCase(confirmed)
                    && rank(chans, first) < rank(chans, confirmed)) {
                Log.i("AUTO", "Mayor prioridad en vivo: " + first + "; dejo " + confirmed);
                store.setState("auto_open_tries", 1);
                openAndVerify(first, "auto");
            }
            return;
        }
        String previous = store.st.optString("last_auto_channel", "");
        if (!previous.isEmpty() && confirmed.isEmpty() && peers.takenByOther("twitch", previous)) {
            Log.i("REPARTO", "Otra tele ya muestra " + previous + ": no lo reintento");
            synchronized (store) { store.st.remove("last_auto_channel"); store.st.remove("auto_open_tries"); }
            store.saveState();
            previous = "";
        }
        if (!confirmed.isEmpty() || !previous.isEmpty()) {
            String ended = confirmed.isEmpty() ? previous : confirmed;
            boolean endedLive = info.containsKey(ended.toLowerCase()) && info.get(ended.toLowerCase()).optBoolean("live");
            if (!endedLive) {
                synchronized (store) { store.st.remove("confirmed_channel"); store.st.remove("last_auto_channel"); }
                store.saveState();
                Log.i("AUTO", "Terminó " + ended);
                if (Device.isTwitch(device.foreground())) device.home();
                peers.clearMine();
                try { buzon.event("ended", new JSONObject().put("ch", ended).put("next", first)); } catch (Exception ignored) { }
                notify("📴 " + ended + " terminó su transmisión." + (first == null ? " Espero al próximo canal." : ""));
                if (first == null && store.kickChannels().length == 0) restDevice("terminó " + ended + " y no queda otro en vivo");
            } else if (ended.equalsIgnoreCase(previous)) {
                // pedido y sigue en vivo, pero Twitch no lo confirmó: reintentar cada ~2,5 min (hasta 3 veces)
                long since = System.currentTimeMillis() / 1000 - store.st.optLong("last_open_at");
                int tries = store.st.optInt("auto_open_tries");
                if (since < 150 || tries >= 3) return;
                store.setState("auto_open_tries", tries + 1);
                Log.i("AUTO", "Reintento " + previous + " (" + (tries + 1) + ")");
                openAndVerify(previous, "auto");
                return;
            }
        }
        if (first != null) { store.setState("auto_open_tries", 1); openAndVerify(first, "auto"); }
        else if (store.kickChannels().length > 0 || store.st.has("kick_confirmed") || store.st.has("kick_last_auto")) kickTick();
        else Log.i("AUTO", "Ningún canal prioritario en vivo");
    }

    // ── Kick automático (cuando no hay nadie de la lista de Twitch en vivo: Twitch tiene prioridad) ──
    private void kickTick() throws Exception {
        String[] chans = store.kickChannels();
        String confirmed = store.st.optString("kick_confirmed", "");
        String previous = store.st.optString("kick_last_auto", "");
        List<String> names = new ArrayList<>();
        for (String c : chans) names.add(c);
        if (!confirmed.isEmpty() && !names.contains(confirmed)) names.add(confirmed);
        if (!previous.isEmpty() && !names.contains(previous)) names.add(previous);
        if (names.isEmpty()) return;
        if (!device.installed(device.kickPkg())) { Log.w("KICK", "La app de Kick (" + device.kickPkg() + ") no está instalada"); return; }
        Map<String, JSONObject> info = kick.info(names, true);
        String first = null;
        for (String c : chans) {
            JSONObject e = info.get(c.toLowerCase());
            if (e == null || !e.optBoolean("live")) { clearFailed("kick", c); continue; }
            if (!peers.takenByOther("kick", c) && !failedRecently("kick", c)) { first = c; break; }
        }
        boolean confirmedLive = !confirmed.isEmpty() && info.containsKey(confirmed.toLowerCase()) && info.get(confirmed.toLowerCase()).optBoolean("live");
        if (confirmedLive && store.st.optString("last_source").equals("auto") && peers.takenByOther("kick", confirmed)) {
            Log.i("REPARTO", "Otra tele muestra " + confirmed + " en Kick: paso al siguiente de la lista");
            yieldTo(first, device.kickPkg());
            return;
        }
        if (confirmedLive) {
            if ("priority".equals(store.cfg.optString("switch_mode")) && first != null && !first.equalsIgnoreCase(confirmed)
                    && rank(chans, first) < rank(chans, confirmed)) {
                Log.i("AUTO", "Kick: mayor prioridad en vivo: " + first + "; dejo " + confirmed);
                store.setState("kick_open_tries", 1);
                openKickAndVerify(first, "auto");
            }
            return;
        }
        if (!previous.isEmpty() && confirmed.isEmpty() && peers.takenByOther("kick", previous)) {
            Log.i("REPARTO", "Otra tele ya muestra " + previous + " en Kick: no lo reintento");
            synchronized (store) { store.st.remove("kick_last_auto"); store.st.remove("kick_open_tries"); }
            store.saveState();
            previous = "";
        }
        if (!confirmed.isEmpty() || !previous.isEmpty()) {
            String ended = confirmed.isEmpty() ? previous : confirmed;
            boolean endedLive = info.containsKey(ended.toLowerCase()) && info.get(ended.toLowerCase()).optBoolean("live");
            if (!endedLive) {
                synchronized (store) { store.st.remove("kick_confirmed"); store.st.remove("kick_last_auto"); }
                store.saveState();
                Log.i("AUTO", "Kick: terminó " + ended);
                if (device.kickPkg().equals(device.foreground())) device.home();
                peers.clearMine();
                try { buzon.event("ended", new JSONObject().put("ch", ended).put("pf", "kick").put("next", first)); } catch (Exception ignored) { }
                notify("📴 " + ended + " terminó su transmisión en Kick." + (first == null ? " Espero al próximo canal." : ""));
            } else if (ended.equalsIgnoreCase(previous)) {
                long since = System.currentTimeMillis() / 1000 - store.st.optLong("kick_last_open_at");
                int tries = store.st.optInt("kick_open_tries");
                if (since < 150 || tries >= 3) return;
                store.setState("kick_open_tries", tries + 1);
                Log.i("AUTO", "Kick: reintento " + previous + " (" + (tries + 1) + ")");
                openKickAndVerify(previous, "auto");
                return;
            }
        }
        if (first != null) { store.setState("kick_open_tries", 1); openKickAndVerify(first, "auto"); }
        else Log.i("AUTO", "Ningún canal prioritario en vivo (Twitch ni Kick)");
    }

    void openKickAndVerify(String slug, String source) {
        String key = "kick:" + slug.toLowerCase();
        if (!opening.add(key)) return;
        try { openKickAndVerify0(slug, source); } finally { opening.remove(key); }
    }

    private void openKickAndVerify0(String slug, String source) {
        if (source.equals("auto") && pieza.blocksAuto()) { Log.i("APERTURA", "Tele en uso: no abro Kick " + slug); return; }
        String pkg = device.kickPkg();
        synchronized (device.lock) {
            Log.i("APERTURA", "Kick " + slug + " (" + source + ") · " + Device.KICK_METHODS[kickMethod()]);
            boolean ok = device.openKick(slug, kickMethod());
            synchronized (store) {
                try {
                    store.st.put("kick_last_channel", slug);
                    store.st.remove("kick_confirmed");
                    store.st.put("kick_last_open_at", System.currentTimeMillis() / 1000);
                    store.st.put("last_source", source);
                    if (source.equals("auto")) store.st.put("kick_last_auto", slug);
                    store.st.remove("confirmed_channel");   // Kick tomó la tele: Twitch ya no está en pantalla
                    store.st.remove("last_auto_channel");
                } catch (Exception ignored) { }
            }
            store.saveState();
            if (!ok) { result("❌ Android no aceptó abrir " + slug + " en Kick (¿está instalada la app " + pkg + "?)"); peers.clearMine(); return; }
            peers.setMine("kick", slug, !source.equals("auto"));
        }
        // un intento por cada forma de abrir, empezando por la que funcionó la última vez en este aparato
        int method = kickMethod(), first = method, n = Device.KICK_METHODS.length;
        long openedAt = System.currentTimeMillis() - 1500;
        boolean kickFront = false;   // Kick llegó a abrirse, pero sin entrar al canal
        for (int attempt = 1; attempt <= n; attempt++) {
            String other = null;
            for (int i = 0; i < 5; i++) {
                sleep(3000);
                if (!slug.equals(store.st.optString("kick_last_channel"))) return;   // otra orden tomó la tele
                if (pkg.equals(device.foreground()) && device.playing(pkg)) {
                    // Kick suena, pero ¿es el canal pedido? (su inicio reproduce otros directos solo)
                    String shown = KickShot.channelSince(pkg, openedAt, slug);
                    if (shown != null && !shown.equalsIgnoreCase(slug)) { other = shown; continue; }
                    store.setState("kick_confirmed", slug);
                    store.setState("kick_open_tries", 0);
                    if (method != store.st.optInt("kick_way", 0)) {
                        store.setState("kick_way", method);
                        Log.i("KICK", "En este aparato Kick abre con: " + Device.KICK_METHODS[method]);
                    }
                    result("✅ " + slug + ": Kick está reproduciendo el directo.");
                    if (source.equals("auto")) kickLiveCard(slug);
                    return;
                }
            }
            if (pkg.equals(device.foreground())) kickFront = true;
            if (attempt < n) {
                if (source.equals("auto") && pieza.blocksAuto()) return;
                method = (first + attempt) % n;
                Log.i("APERTURA", (other != null ? "Kick muestra " + other + " y no " + slug : "Kick sin video (en pantalla: " + fgName() + ")")
                        + "; pruebo con «" + Device.KICK_METHODS[method] + "»");
                openedAt = System.currentTimeMillis() - 500;
                synchronized (device.lock) { device.openKick(slug, method); }
            }
        }
        Log.i("KICK", "Ninguna forma funcionó · Kick " + device.versionOf(pkg) + (kickFront ? " se abrió sin entrar al canal" : " no quedó en pantalla")
                + ". Rastro de Android: " + device.kickTrace());
        if (slug.equals(store.st.optString("kick_last_channel"))) peers.clearMine();
        openFailed("kick", slug, source, kickFront ? "kick_nav" : "");
    }

    // «kick_way» (2.15): forma de abrir que funcionó en este aparato; «kick_method» de antes ya no sirve (otras formas)
    private int kickMethod() { return Math.floorMod(store.st.optInt("kick_way", 0), Device.KICK_METHODS.length); }

    /**
     * Tele compartida: alguien empezó a usar la tele en esta entrada. Se sale de Twitch/Kick, se cierran las apps
     * abiertas (menos las protegidas) y el automático queda en pausa hasta que apaguen la tele.
     */
    void tvTakenOver() {
        try {
            String fg = device.foreground();
            boolean wasLive = Device.isTwitch(fg) || device.kickPkg().equals(fg);
            int closed;
            synchronized (device.lock) {
                if (wasLive) device.home();
                synchronized (store) {
                    store.st.remove("confirmed_channel"); store.st.remove("last_auto_channel"); store.st.remove("auto_open_tries");
                    store.st.remove("kick_confirmed"); store.st.remove("kick_last_auto"); store.st.remove("kick_open_tries");
                }
                store.saveState();
                peers.clearMine();
                Core.sleep(800);
                closed = guard.closeAll();
            }
            String done = freedText(wasLive, closed);
            result("Tele en uso: " + done);
            try { buzon.event("pieza", new JSONObject().put("busy", true).put("why", pieza.why).put("live", wasLive).put("closed", closed)); } catch (Exception ignored) { }
            notify("📺 " + label() + " · Tele en uso (" + pieza.why + "). " + Character.toUpperCase(done.charAt(0)) + done.substring(1)
                    + ". El automático queda en pausa hasta que la apaguen.");
        } catch (Exception e) {
            Log.w("COMPARTIDA", "dejar la pantalla libre: " + e);
        }
    }

    /** «salí del directo y cerré 2 apps», «cerré 1 app» o «la pantalla ya estaba libre». */
    static String freedText(boolean wasLive, int closed) {
        String apps = closed == 1 ? "cerré 1 app" : "cerré " + closed + " apps";
        if (wasLive) return closed > 0 ? "salí del directo y " + apps : "salí del directo";
        return closed > 0 ? apps : "la pantalla ya estaba libre";
    }

    /**
     * Reparto entre teles: otra tele muestra el directo que tenía esta. Pasa al siguiente en vivo de su lista
     * (Twitch y después Kick); si no hay otro, deja la pantalla en el inicio.
     */
    private void yieldTo(String next, String pkgNow) throws Exception {
        synchronized (store) {
            store.st.remove("confirmed_channel"); store.st.remove("last_auto_channel"); store.st.remove("auto_open_tries");
            store.st.remove("kick_confirmed"); store.st.remove("kick_last_auto"); store.st.remove("kick_open_tries");
        }
        store.saveState();
        if (next != null) {
            if (pkgNow.equals(Device.TWITCH)) openAndVerify(next, "auto"); else openKickAndVerify(next, "auto");
            return;
        }
        String fgNow = device.foreground();
        if (pkgNow.equals(Device.TWITCH) ? Device.isTwitch(fgNow) : pkgNow.equals(fgNow)) device.home();
        peers.clearMine();
        // Twitch no tiene otro libre: probar con Kick (si el que se cedía era de Kick, ya no queda nada)
        if (pkgNow.equals(Device.TWITCH) && store.kickChannels().length > 0) kickTick();
        else Log.i("REPARTO", "No queda otro canal en vivo libre: dejo la pantalla en el inicio");
    }

    private static int rank(String[] chans, String c) {
        for (int i = 0; i < chans.length; i++) if (chans[i].equalsIgnoreCase(c)) return i;
        return chans.length;
    }

    // ── temperatura (en silencio, cada 2 minutos) ───────────────────────────
    /**
     * 2.26 (seguridad): la depuración inalámbrica es una puerta abierta en la red. Shizuku solo la necesita para ARRANCAR;
     * una vez corriendo, su servidor sigue solo (probado en la TV-Box el 12/12/2026). Entonces, con Shizuku funcionando,
     * se cierra. Se abre sola cuando hay que revivir Shizuku (Llave) o a pedido para mantenimiento (orden «adb_open»,
     * /adb en el bot o SetupReceiver «adb_open_min»), y se vuelve a cerrar al vencer el plazo.
     * La depuración USB (adb_enabled) queda encendida: no abre nada en la red y Shizuku la necesita.
     * Con «adb_lock» en false vuelve el comportamiento de antes (siempre abierta).
     */
    private void keepWirelessDebugging() {
        if (Shell.mode().equals("adb") || "fijo".equals(AdbLocal.kind)) return;   // 3.2/3.3: con ADB de puerto fijo no se toca nada: esa conexión es la llave
        String[] v = Shell.run("settings get global adb_enabled; settings get global adb_wifi_enabled", 6).text().split("\\s+");
        if (v.length < 2) return;
        if (!v[0].equals("1")) Shell.run("settings put global adb_enabled 1", 6);
        boolean open = !store.cfg.optBoolean("adb_lock", true) || System.currentTimeMillis() < store.st.optLong("adb_open_until");
        if (open && !v[1].equals("1")) { Shell.run("settings put global adb_wifi_enabled 1", 6); Log.i("SHIZUKU", "Depuración inalámbrica abierta (mantenimiento)"); }
        if (!open && v[1].equals("1")) { Shell.run("settings put global adb_wifi_enabled 0", 6); Log.i("SEGURIDAD", "Depuración inalámbrica cerrada: Shizuku ya funciona"); }
    }

    /** Abre la depuración inalámbrica unos minutos (0 = cerrarla ya). Máximo 4 horas. */
    JSONObject adbOpen(int minutes) throws Exception {
        minutes = Math.max(0, Math.min(240, minutes));
        long until = minutes == 0 ? 0 : System.currentTimeMillis() + minutes * 60_000L;
        store.setState("adb_open_until", until);
        if (minutes > 0) {
            Shell.run("settings put global adb_wifi_enabled 1", 6);
            Log.i("SEGURIDAD", "Depuración inalámbrica abierta por " + minutes + " min");
        } else if (Shell.ready()) {
            Shell.run("settings put global adb_wifi_enabled 0", 6);
            Log.i("SEGURIDAD", "Depuración inalámbrica cerrada a pedido");
        }
        return new JSONObject().put("ok", true).put("until", until / 1000)
                .put("message", minutes == 0 ? "Depuración inalámbrica cerrada" : "Depuración inalámbrica abierta por " + minutes + " min");
    }

    /**
     * Vigilante (solo con el navegador de Mochi): cada minuto comprueba que el directo que la Hija da por abierto de
     * verdad esté en pantalla y sonando. Si falla dos veces seguidas, deja de darlo por abierto (Mamá muestra la verdad) y,
     * si lo había abierto el automático, lo vuelve a abrir (como mucho una vez cada 5 min). No hace nada con Tele
     * compartida en uso, con el automático en pausa o mientras se está abriendo algo.
     */
    private void watchLoop() {
        int strikes = 0, offTick = 0, listTick = 0, fuera = 0;
        long lastReopen = 0;
        while (running) {
            sleep(60_000);
            // reparto: si alguien salió del directo con el control, dejar de anunciarlo (si no, la otra tele se lo salta por horas)
            try {
                if (peers.showing().optString("ch").isEmpty() || !opening.isEmpty() || !Shell.ready()) fuera = 0;
                else {
                    String fg = device.foreground();
                    boolean dormida = !device.awake();
                    if (!dormida && (fg == null || Device.isTwitch(fg) || fg.equals(device.kickPkg()))) fuera = 0;
                    else if (++fuera >= 2) {
                        fuera = 0;
                        Log.i("REPARTO", "El directo ya no está en pantalla: lo pueden abrir las otras teles");
                        peers.clearMine();
                    }
                }
            } catch (Exception ex) { Log.w("REPARTO", "en pantalla: " + ex.getClass().getSimpleName()); }
            if (++listTick % 10 == 1) checkPinnedList();   // lista compartida: al arrancar y cada 10 min
            // respaldo: solo si la conexión de avisos con Twitch (EventSub) está caída, cada 5 min se pregunta si el
            // directo en pantalla sigue en vivo. Con EventSub, el aviso «stream.offline» llega al instante (onStreamEnded).
            try {
                String on = store.st.optString("confirmed_channel", store.st.optString("last_channel", ""));
                if (!eventsub.connected && ++offTick >= 5 && !on.isEmpty() && Shell.ready() && Device.isTwitch(device.foreground()) && opening.isEmpty()) {
                    offTick = 0;
                    JSONObject e = twitch.info(java.util.Collections.singletonList(on), true).get(on.toLowerCase());
                    if (e != null && !e.optBoolean("live")) onStreamEnded(on);
                }
            } catch (Exception ex) { Log.w("VIGILANTE", "fin del directo: " + ex); }
            try {
                String ch = store.st.optString("confirmed_channel", "");
                if (ch.isEmpty() || !device.twitchWeb() || !Shell.ready() || !opening.isEmpty()) { strikes = 0; continue; }
                if (pieza.enabled() && pieza.busy) { strikes = 0; continue; }
                String fg = device.foreground();
                playingAt = 0;
                boolean ok = device.awake() && Device.isTwitch(fg) && Boolean.TRUE.equals(playing());
                if (ok) { strikes = 0; continue; }
                if (++strikes < 2) continue;
                strikes = 0;
                Log.i("VIGILANTE", ch + " no está en pantalla (" + (fg == null ? "nada" : fg) + (device.awake() ? "" : ", aparato dormido") + "): dejo de darlo por abierto");
                synchronized (store) { store.st.remove("confirmed_channel"); }
                store.saveState();
                boolean auto = store.cfg.optBoolean("auto_enabled") && !autoPaused() && "auto".equals(store.st.optString("last_source"));
                if (auto && System.currentTimeMillis() - lastReopen > 5 * 60_000L) {
                    lastReopen = System.currentTimeMillis();
                    Log.i("VIGILANTE", "Lo vuelvo a abrir (lo había abierto el automático)");
                    openAndVerify(ch, "auto");
                }
            } catch (Exception e) { Log.w("VIGILANTE", String.valueOf(e)); }
        }
    }

    private void tempLoop() {
        while (running) {
            if (Shell.ready()) keepWirelessDebugging();
            if (Shell.ready()) {
                double[] t = device.temperatures();
                if (t != null) {
                    synchronized (store) {
                        try {
                            JSONArray h = store.st.optJSONArray("temp_history");
                            JSONArray keep = new JSONArray();
                            long now = System.currentTimeMillis() / 1000;
                            for (int i = 0; h != null && i < h.length(); i++) if (now - h.getJSONArray(i).getLong(0) < 3 * 3600) keep.put(h.get(i));
                            keep.put(new JSONArray().put(now).put(Math.round(t[0] * 10) / 10.0).put(Math.round(t[1] * 10) / 10.0));
                            while (keep.length() > 120) keep.remove(0);
                            store.st.put("temp_history", keep);
                        } catch (Exception ignored) { }
                    }
                    store.saveState();
                }
            }
            sleep(60_000);   // temperatura cada minuto
        }
    }
}
