package com.mochi.pavlok;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Al prender el teléfono, actualizar la app o cambiar la hora: reprograma alarmas y reconecta. */
public class Arranque extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Alarmas.programar(c);
        Servicio.iniciar(c);
    }
}
