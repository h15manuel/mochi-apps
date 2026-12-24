package com.mochi.twitch.tele;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;

import rikka.shizuku.Shizuku;

/**
 * Qué hace la Hija cuando Shizuku (la «llave») se cae, SIN usar Shizuku.
 *
 * Usa el permiso WRITE_SECURE_SETTINGS, que se da una sola vez por ADB y no se pierde con los reinicios:
 *   adb shell pm grant com.mochi.twitch.tele android.permission.WRITE_SECURE_SETTINGS
 *
 *  1. Tele normal: con «Tele compartida», mientras Shizuku no responda la Hija no puede escuchar el control ni prender la
 *     tele a pedido. Entonces deja One Touch Play en 1 (como viene de fábrica): ENCENDIDO, INICIO y Google Home prenden la
 *     tele como siempre. Cuando Shizuku vuelve, Tele compartida lo pone otra vez en 0.
 *  2. Revivir Shizuku: mantiene encendidas la depuración USB e inalámbrica y le pide a Shizuku (fork de thedjchi) que se
 *     inicie solo, con su orden de automatización `moe.shizuku.privileged.api.START` y su código (`shizuku_auth`, se carga
 *     con SetupReceiver; nunca se registra). Reintenta cada vez más espaciado: 2, 4, 8 y luego cada 15 minutos.
 */
final class Llave {
    private static final String OTP = "hdmi_control_one_touch_play_enabled";
    private final Core core;
    /** La tele quedó «normal» (One Touch Play en 1) porque Shizuku no responde. */
    private volatile boolean normal;
    private long nextTry;
    private int tries;
    private boolean warnedNoGrant, warnedNoAuth, askedPermission, warnedNoShizuku;

    private boolean shizukuInstalled() {
        try { core.ctx.getPackageManager().getPackageInfo(Apps.SHIZUKU, 0); return true; }
        catch (Exception e) { return false; }
    }

    Llave(Core core) {
        this.core = core;
        normal = core.store.st.optBoolean("llave_normal");
    }

    boolean normal() { return normal; }

    /** ¿Tiene la Hija el permiso para cambiar ajustes sin Shizuku? */
    boolean canWrite() {
        return core.ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    boolean put(String key, int value) {
        try {
            return android.provider.Settings.Global.putInt(core.ctx.getContentResolver(), key, value);
        } catch (Throwable t) {
            Log.w("SHIZUKU", "no pude cambiar " + key + ": " + t.getClass().getSimpleName());
            return false;
        }
    }

    /** Lee un ajuste global sin Shizuku; null si Android no lo deja leer. */
    String get(String key) {
        try { return android.provider.Settings.Global.getString(core.ctx.getContentResolver(), key); } catch (Throwable t) { return null; }
    }

    private static boolean binderAlive() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    /** Cada minuto (aliveLoop). ok = Shizuku responde con permiso; downMs = desde cuándo no responde. */
    void tick(boolean ok, long downMs) {
        if (ok) {
            tries = 0;
            nextTry = 0;
            askedPermission = false;
            if (normal) restore();
            return;
        }
        if (downMs < 90_000) return;
        if (!canWrite()) {
            if (!warnedNoGrant) {
                warnedNoGrant = true;
                Log.w("SHIZUKU", "Sin Shizuku no puedo cambiar ajustes: falta dar WRITE_SECURE_SETTINGS por ADB (ver LEEME)");
            }
        } else if (core.pieza.enabled() && !normal) {
            goNormal();
        }
        if (binderAlive()) {
            // Shizuku corre, pero la Hija no tiene permiso: lo pido una vez (sale el cartel de Shizuku en la tele)
            if (!askedPermission) {
                askedPermission = true;
                Log.w("SHIZUKU", "Shizuku funciona pero la Hija no tiene permiso: lo pido en la tele");
                try { Shizuku.requestPermission(7); } catch (Throwable t) { Log.w("SHIZUKU", "pedir permiso: " + t.getClass().getSimpleName()); }
            }
            return;
        }
        long now = System.currentTimeMillis();
        if (now < nextTry) return;
        tries++;
        nextTry = now + Math.min(15, 1L << Math.min(tries, 4)) * 60_000;   // 2, 4, 8, 15, 15… min
        revive();
    }

    /** Depuración encendida + orden de inicio a Shizuku. */
    private void revive() {
        // 3.4.3: sin Shizuku instalado no hay nada que revivir: no se abre la depuración inalámbrica (la llave es el núcleo
        // o el ADB fijo, que no la necesitan; abrirla solo deja un puerto más y un aviso en la tele).
        if (!shizukuInstalled()) {
            if (!warnedNoShizuku) { warnedNoShizuku = true; Log.i("SHIZUKU", "Shizuku no está instalado: no abro la depuración inalámbrica"); }
            return;
        }
        if (canWrite()) {
            put("adb_enabled", 1);
            put("adb_wifi_enabled", 1);
        }
        String auth = core.store.secrets.optString("shizuku_auth", "");
        if (auth.isEmpty()) {
            if (!warnedNoAuth) {
                warnedNoAuth = true;
                Log.w("SHIZUKU", "No tengo el código de automatización de Shizuku: no puedo iniciarlo solo");
            }
            return;
        }
        try {
            Intent i = new Intent(Apps.SHIZUKU + ".START")
                    .setComponent(new ComponentName(Apps.SHIZUKU, "moe.shizuku.manager.receiver.ManualStartReceiver"))
                    .putExtra("auth", auth)
                    .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            core.ctx.sendBroadcast(i);
            Log.i("SHIZUKU", "Le pedí a Shizuku que se inicie (intento " + tries + ")");
        } catch (Throwable t) {
            Log.w("SHIZUKU", "no pude pedirle a Shizuku que se inicie: " + t.getClass().getSimpleName());
        }
    }

    private void goNormal() {
        if (!put(OTP, 1)) return;
        normal = true;
        core.store.setState("llave_normal", true);
        Log.w("COMPARTIDA", "Shizuku no responde: dejo la tele normal (ENCENDIDO, INICIO y Google Home la prenden como siempre)");
        core.telegram.text("📺 " + core.label() + " · Mientras no pueda ejecutar órdenes, la tele funciona normal: el control y Google Home la prenden como siempre.");
    }

    /** Shizuku volvió: Tele compartida retoma sus reglas (One Touch Play en 0). */
    private void restore() {
        normal = false;
        core.store.setState("llave_normal", false);
        if (!core.pieza.enabled()) return;   // se desactivó mientras tanto: One Touch Play queda en 1, como de fábrica
        core.pieza.recheckOneTouchPlay();
        Log.i("COMPARTIDA", "Shizuku volvió: Tele compartida retoma sus reglas");
    }
}
