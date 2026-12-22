package com.mochi.puente;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import java.util.Map;
import org.json.JSONObject;

/**
 * 1.9: puerta genérica para las Mochi Apps con su propio proveedor de IA (regla MCP). Tabla fija: cada app con su
 * dirección y sus acciones permitidas; nada de direcciones ni métodos que vengan de afuera. La app vuelve a revisar
 * todo (llave mochi, paquete, su interruptor «Permitir que la IA controle esta app» y los límites de cada acción).
 */
final class App {
    private static final class Destino {
        final String nombre, paquete; final Uri uri; final java.util.Set<String> metodos;
        Destino(String nombre, String paquete, String uri, String... metodos) {
            this.nombre = nombre; this.paquete = paquete; this.uri = Uri.parse(uri); this.metodos = java.util.Set.of(metodos);
        }
    }

    static final String PAVLOK = "com.mochi.pavlok";
    private static final Map<String, Destino> APPS = Map.of(
        "pavlok", new Destino("Mochi Pavlok", PAVLOK, "content://com.mochi.pavlok.puente",
            "estado", "alarmas", "reglas", "avisar", "detener", "pausar"));

    private App() {}

    static JSONObject pedir(Context c, JSONObject a) throws Exception {
        Destino d = APPS.get(a.optString("app"));
        if (d == null) throw new IllegalArgumentException("App desconocida");
        String metodo = a.optString("metodo");
        if (!d.metodos.contains(metodo)) throw new IllegalArgumentException("Acción no permitida en " + d.nombre);
        JSONObject args = a.optJSONObject("args");
        Bundle extras = new Bundle();
        extras.putString("args", args == null ? "{}" : args.toString());
        Bundle r;
        try { r = c.getContentResolver().call(d.uri, metodo, null, extras); }
        catch (SecurityException e) { throw new IllegalStateException(d.nombre + " no le da permiso a Mochi Puente (¿las dos con la llave mochi?)"); }
        catch (IllegalArgumentException e) { r = null; }
        if (r == null) throw new IllegalStateException("Falta " + d.nombre + " (versión con IA) en el celular");
        if (r.getString("error") != null) throw new IllegalStateException(r.getString("error"));
        if (!"estado".equals(metodo) && !"alarmas".equals(metodo) && !"reglas".equals(metodo)) Registro.anotar(d.nombre + ": " + metodo);
        return new JSONObject(r.getString("json", "{}"));
    }
}
