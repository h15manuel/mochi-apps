package com.mochi.puente;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONObject;

/**
 * Módulo Mochi TV (1.3): le pasa a Mochi TV los pedidos de Claude para las teles. Mochi TV solo atiende a apps con su
 * misma llave (permiso de firma) y solo una lista cerrada de acciones; la tele la vuelve a revisar. Aquí no hay claves.
 */
final class Tele {
    static final String PAQUETE = "com.mochi.twitch";
    private static final Uri URI = Uri.parse("content://com.mochi.twitch.puente");

    private Tele() {}

    /** metodo: "teles" u "orden" (con cmd, slot y args en a). Puede tardar: llamar fuera del hilo de la pantalla. */
    static JSONObject pedir(Context c, String metodo, JSONObject a) throws Exception {
        Bundle extras = new Bundle();
        if (a != null) {
            extras.putString("cmd", a.optString("cmd"));
            extras.putString("slot", a.optString("slot"));
            extras.putString("args", a.optString("args", "{}"));
        }
        Bundle r;
        try { r = c.getContentResolver().call(URI, metodo, null, extras); }
        catch (SecurityException e) { throw new IllegalStateException("Mochi TV no le da permiso a Mochi Puente (¿las dos con la llave mochi? ¿Mochi TV 5.3?)"); }
        catch (IllegalArgumentException e) { throw new IllegalStateException("Falta Mochi TV 5.3 o más nueva"); }
        if (r == null) throw new IllegalStateException("Falta Mochi TV 5.3 o más nueva");
        if (r.getString("error") != null) throw new IllegalStateException(r.getString("error"));
        JSONObject j = new JSONObject(r.getString("json", "{}"));
        String jpg = r.getString("jpg_b64");
        if (jpg != null) j.put("_jpg", jpg);
        if (a != null && !"state".equals(a.optString("cmd"))) Registro.anotar("Tele: " + a.optString("cmd"));
        return j;
    }
}
