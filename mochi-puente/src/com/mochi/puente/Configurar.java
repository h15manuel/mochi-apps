package com.mochi.puente;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Carga la configuración desde el shell de ADB (protegido con el permiso DUMP: ninguna otra app puede
 * mandarlo). Lo usa el script configurar.sh para que las claves no pasen por la pantalla ni por Claude.
 *   adb shell am broadcast -n com.mochi.puente/.Configurar --es conector URL --es clave_celular CLAVE [--ez encender true]
 * Responde los nombres de lo que cambió, nunca los valores.
 */
public class Configurar extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        StringBuilder cambios = new StringBuilder();
        String conector = i.getStringExtra("conector");
        if (conector != null && conector.startsWith("https://")) {
            Servicio.ajustes(c).edit().putString("conector", conector.trim()).apply();
            cambios.append(" conector");
        }
        String clave = i.getStringExtra("clave_celular");
        if (clave != null && clave.trim().length() >= 24) {
            Boveda.guardar(c, "clave_celular", clave.trim());
            cambios.append(" clave_celular");
        }
        if (i.getBooleanExtra("encender", false)) {
            try {
                Servicio.apagar(c);
                Servicio.encender(c);
                cambios.append(" encendido");
            } catch (Exception e) {
                Registro.anotar("Abre Mochi Puente y toca Encender");
            }
        }
        // 1.8: botón Moment por ADB (solo el shell): activar | apagar | aprender | probar | estado
        String moment = i.getStringExtra("moment");
        if (moment != null) {
            switch (moment) {
                case "activar": Moment.activar(c, true); break;
                case "apagar": Moment.activar(c, false); break;
                case "aprender": Moment.aprender(c); break;
                case "probar": Moment.probar(c); break;
                default: break;
            }
            cambios.append(" moment=").append(moment).append(" [").append(Moment.estadoTexto()).append("]");
        }
        if (cambios.length() > 0) Registro.anotar("Configurado por ADB:" + cambios);
        setResultCode(cambios.length() > 0 ? 1 : 0);
        setResultData(cambios.length() > 0 ? "ok:" + cambios : "nada cambió");
    }
}
