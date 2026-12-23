package com.mochi.player;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Carga la clave de TMDB por ADB (respaldo a escribirla con el control). Solo el shell puede enviarla:
 * el receptor exige el permiso DUMP en el manifiesto.
 *   adb shell am broadcast -n com.mochi.player/.SetupReceiver --es tmdb_key "TU_CLAVE"
 *   adb shell am broadcast -n com.mochi.player/.SetupReceiver --es tmdb_key ""      (la borra)
 * La clave no se registra; solo se informa si quedó guardada.
 */
public final class SetupReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        // 5.7: Mochi Hija la despierta así, sin mostrar nada, para poder preguntarle (la TCL no la deja partir por su puerta)
        if ("com.mochi.player.DESPIERTA".equals(i.getAction())) { setResultData("Despierta"); return; }
        if (!i.hasExtra("tmdb_key")) { setResultData("Falta --es tmdb_key"); return; }
        String v = i.getStringExtra("tmdb_key");
        boolean ok = com.mochi.guide.net.Secrets.de(c).put(com.mochi.guide.net.Secrets.TMDB, v);
        String msg = !ok ? "No se pudo guardar la clave" : v == null || v.trim().isEmpty() ? "Clave de TMDB borrada" : "Clave de TMDB guardada";
        Log.i(PlayerActivity.TAG, msg);
        setResultData(msg);
    }
}
