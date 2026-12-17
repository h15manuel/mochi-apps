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
 */
public class SetupReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent i) {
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
}
