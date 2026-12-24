package com.mochi.twitch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        // 5.1: el receptor es exportado; solo se atiende el encendido del teléfono y la actualización de la app
        String a = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) try { Avisos.actualizada(ctx); } catch (Exception ignored) { }
        try { ctx.startForegroundService(new Intent(ctx, EscuchaService.class)); } catch (Exception ignored) { }
    }
}
