package com.casita.tele;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import org.json.JSONObject;

/** Botones de las notificaciones: apagan el automático o el despertador sin abrir la app. */
public class AccionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String a = intent.getAction() == null ? "" : intent.getAction().replace("com.casita.tele.", "");
        final PendingResult pr = goAsync();
        new Thread(() -> {
            String msg;
            try {
                Transport t = Transport.get(ctx);
                String what = a.equals("auto_off") ? "auto" : "alarm";
                t.call("set", new JSONObject().put(what.equals("auto") ? "auto_enabled" : "pluto_alarm_enabled", false));
                msg = what.equals("auto") ? "Twitch automático apagado" : "Despertador apagado";
            } catch (Exception e) {
                msg = "No pude hablar con la tele: " + e.getMessage();
            }
            final String m = msg;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show());
            pr.finish();
        }).start();
    }
}
