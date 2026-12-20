package com.mochi.twitch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Carga o cambia las claves por ADB. Solo el shell puede mandarlo (protegido con el permiso DUMP):
 * ninguna otra app del teléfono puede cambiar los tokens.
 * adb shell am broadcast -n com.mochi.twitch/.SetupReceiver --es cfg_token … --es cfg_key … --el cfg_channel … \
 *     --es cfg_lan <IP>:8767 --es cfg_twitch_id … --es cfg_twitch_secret … --es cfg_github_token …
 * Solo se cambia lo que venga.
 *
 * 5.3: vincular una tele sin tocar la pantalla del celular. Por ADB entra solo el código de 6 números que muestra la
 * tele; las claves nunca pasan por ADB ni salen en la respuesta:
 * adb shell am broadcast -n com.mochi.twitch/.SetupReceiver -a com.mochi.twitch.VINCULAR \
 *     --es vincular_codigo 123456 --es vincular_modo dar [--es vincular_ip 192.168.1.20]
 * vincular_modo: «dar» (le das las claves a una tele nueva) o «traer» (las traes desde tu tele).
 */
public class SetupReceiver extends BroadcastReceiver {
    static final String ACTION_VINCULAR = "com.mochi.twitch.VINCULAR";

    @Override
    public void onReceive(Context ctx, Intent i) {
        if (ACTION_VINCULAR.equals(i.getAction()) || i.hasExtra("vincular_codigo")) { vincular(ctx, i); return; }
        Transport t = Transport.get(ctx);
        // 5.1: si una clave no se pudo cifrar (y no quedó guardada) se dice, en vez de contestar «ok»
        boolean ok = t.configure(i.getStringExtra("cfg_token"), i.getStringExtra("cfg_key"), i.getLongExtra("cfg_channel", 0), i.getStringExtra("cfg_lan"));
        String id = i.getStringExtra("cfg_twitch_id"), secret = i.getStringExtra("cfg_twitch_secret");
        if (id != null) ok &= t.setPref("twitch_id", id);
        if (secret != null) ok &= t.setPref("twitch_secret", secret);
        String gh = i.getStringExtra("cfg_github_token");
        if (gh != null) ok &= t.setPref("gh_token", gh.trim());
        if (!ok) {
            Bitacora.w(Transport.TAG, "claves por ADB: alguna no se pudo guardar cifrada");   // nunca los valores
            setResultCode(1);
            setResultData("error: no pude guardar cifrada alguna clave (mira el registro de Mochi TV)");
            return;
        }
        Log.i(Transport.TAG, "claves cambiadas por ADB");   // nunca los valores
        setResultData(t.configured() ? "ok: configurada" : "ok: faltan datos (token, clave o canal)");
        if (t.configured()) try { ctx.startForegroundService(new Intent(ctx, EscuchaService.class)); } catch (Exception ignored) { }
    }

    /** 5.3: vincula con el mismo código (J-PAKE + AES-GCM) que la pantalla, en un hilo aparte. */
    private void vincular(Context ctx, Intent i) {
        String code = i.getStringExtra("vincular_codigo"), ip = i.getStringExtra("vincular_ip"), modo = i.getStringExtra("vincular_modo");
        code = code == null ? "" : code.trim();
        if (!code.matches("\\d{6}")) { fail("error: vincular_codigo tiene que ser de 6 números"); return; }
        if (!"dar".equals(modo) && !"traer".equals(modo)) { fail("error: vincular_modo tiene que ser «dar» o «traer»"); return; }
        if (ip != null && !ip.trim().isEmpty()) {
            try { Vincular.INSTANCE.parseAddress(ip); }   // solo IPv4 de la red de casa
            catch (Exception e) { fail("error: " + e.getMessage()); return; }
        }
        final String c = code, addr = ip == null ? null : ip.trim();
        final boolean give = "dar".equals(modo);
        final Context app = ctx.getApplicationContext();
        final PendingResult pr = goAsync();
        new Thread(() -> {
            String r = "error: no se pudo vincular";
            try { r = Vincular.INSTANCE.headless(app, c, addr, give); }
            catch (Throwable e) { Bitacora.w("VINCULAR", "por ADB falló: " + e.getClass().getSimpleName()); }
            finally {
                pr.setResultCode(r.startsWith("ok") ? 0 : 1);
                pr.setResultData(r);
                pr.finish();
            }
        }, "mochi-vincular-adb").start();
    }

    private void fail(String msg) { setResultCode(1); setResultData(msg); }
}
