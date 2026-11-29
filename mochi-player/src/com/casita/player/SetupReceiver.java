package com.casita.player;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Carga la clave de TMDB por ADB (respaldo a escribirla con el control). Solo el shell puede enviarla:
 * el receptor exige el permiso DUMP en el manifiesto.
 *   adb shell am broadcast -n com.casita.player/.SetupReceiver --es tmdb_key "TU_CLAVE"
 *   adb shell am broadcast -n com.casita.player/.SetupReceiver --es tmdb_key ""      (la borra)
 * La clave no se registra; solo se informa si quedó guardada.
 */
public final class SetupReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!i.hasExtra("tmdb_key")) { setResultData("Falta --es tmdb_key"); return; }
        String v = i.getStringExtra("tmdb_key");
        boolean ok = Secrets.put(c, Secrets.TMDB, v);
        String msg = !ok ? "No se pudo guardar la clave" : v == null || v.trim().isEmpty() ? "Clave de TMDB borrada" : "Clave de TMDB guardada";
        Log.i(PlayerActivity.TAG, msg);
        setResultData(msg);
    }
}
