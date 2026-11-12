package com.casita.tele;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Carga o cambia las claves por ADB. Solo el shell puede mandarlo (protegido con el permiso DUMP):
 * ninguna otra app del teléfono puede cambiar los tokens.
 * adb shell am broadcast -n com.casita.tele/.SetupReceiver --es cfg_token … --es cfg_key … --el cfg_channel … \
 *     --es cfg_lan 192.168.1.7:8767 --es cfg_twitch_id … --es cfg_twitch_secret … --es cfg_github_token …
 * Solo se cambia lo que venga.
 */
public class SetupReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent i) {
        Transport t = Transport.get(ctx);
        t.configure(i.getStringExtra("cfg_token"), i.getStringExtra("cfg_key"), i.getLongExtra("cfg_channel", 0), i.getStringExtra("cfg_lan"));
        String id = i.getStringExtra("cfg_twitch_id"), secret = i.getStringExtra("cfg_twitch_secret");
        if (id != null) t.setPref("twitch_id", id);
        if (secret != null) t.setPref("twitch_secret", secret);
        String gh = i.getStringExtra("cfg_github_token");
        if (gh != null) t.setPref("gh_token", gh.trim());
        Log.i(Transport.TAG, "claves cambiadas por ADB");   // nunca los valores
        setResultData(t.configured() ? "ok: configurada" : "ok: faltan datos (token, clave o canal)");
        if (t.configured()) try { ctx.startForegroundService(new Intent(ctx, EscuchaService.class)); } catch (Exception ignored) { }
    }
}
