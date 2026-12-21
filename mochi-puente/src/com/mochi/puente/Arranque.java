package com.mochi.puente;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Al prender el celular o actualizar la app, vuelve a encender el puente si estaba encendido. */
public class Arranque extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Servicio.ajustes(c).getBoolean("encendido", false)) Servicio.encender(c);
    }
}
