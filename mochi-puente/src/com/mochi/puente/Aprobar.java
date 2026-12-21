package com.mochi.puente;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * 1.6.2: los botones «Aprobar» y «Rechazar» de la notificación «X quiere conectarse». Así se aprueba sin salir del
 * navegador: Gemini (y otras) abren el inicio de sesión en una ventana emergente que el celular cierra si cambias de app.
 * No se exporta: solo lo puede llamar la notificación de esta misma app (PendingIntent inmutable).
 */
public class Aprobar extends BroadcastReceiver {
    static final String ID = "id", OK = "ok";

    @Override
    public void onReceive(Context c, Intent i) {
        String id = i.getStringExtra(ID);
        boolean ok = i.getBooleanExtra(OK, false);
        c.getSystemService(NotificationManager.class).cancel(Ias.AVISO);
        boolean enviado = id != null && Ias.aprobar(id, ok);
        Toast.makeText(c, !enviado ? "El puente no está conectado: abre Mochi Puente"
            : ok ? "Aprobada: vuelve a la página" : "Rechazada", Toast.LENGTH_SHORT).show();
    }
}
