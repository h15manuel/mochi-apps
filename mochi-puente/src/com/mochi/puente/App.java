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

    static final String PAVLOK = "com.mochi.pavlok", PLAYER = "com.mochi.player", TUBE = "com.mochi.tube";
    private static final Map<String, Destino> APPS = Map.of(
        "pavlok", new Destino("Mochi Pavlok", PAVLOK, "content://com.mochi.pavlok.puente",
            "estado", "alarmas", "reglas", "avisar", "detener", "pausar"),
        // 1.10: Mochi Play en el celular. «abrir» en su respuesta es un id de la propia app, nunca un enlace
        "player", new Destino("Mochi Play", PLAYER, "content://com.mochi.player.ia",
            "estado", "buscar_anime", "ver_anime", "anime_nuevo", "canales", "recientes", "ver", "control", "cartelera", "avisarme",
            "guia_viendo", "guia_proximos", "guia_marcar",   // Mochi Play 6.0: tu biblioteca
            "gustos", "descargas", "descargar", "descargas_pausar"),
        // Mochi Tube 3.0: qué suena, controles, la cola y «Ver en la tele» (por su propia conexión, sin Mochi TV). De la cuenta, solo lo oculto y los grupos
        "tube", new Destino("Mochi Tube", TUBE, "content://com.mochi.tube.ia", "estado", "control", "cola", "tele", "gustos", "ocultos", "grupos"));
    /** Solo miran: no se anotan en el registro. */
    private static final java.util.Set<String> LECTURA = java.util.Set.of("estado", "alarmas", "reglas", "buscar_anime", "anime_nuevo", "canales", "recientes", "cartelera",
        "guia_viendo", "guia_proximos", "descargas");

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
        // Mandar un video a la tele sigue un rato después de contestar: se sostiene a Mochi Tube para que Android no la congele.
        if (TUBE.equals(d.paquete) && "tele".equals(metodo) && r != null && r.getString("error") == null) {
            android.content.ContentProviderClient vivo = c.getContentResolver().acquireContentProviderClient(d.uri);
            if (vivo != null) new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(vivo::close, 70_000);
        }
        if (r == null) throw new IllegalStateException("Falta " + d.nombre + " (versión con IA) en el celular");
        if (r.getString("error") != null) throw new IllegalStateException(r.getString("error"));
        JSONObject json = new JSONObject(r.getString("json", "{}"));
        String abrir = json.optString("abrir");
        if (!abrir.isEmpty()) abrir(c, d, abrir);
        if (!LECTURA.contains(metodo)) Registro.anotar(d.nombre + ": " + metodo);
        return json;
    }

    /** La app dejó algo preparado con ese id: se abre su reproductor (siempre esa app y esa pantalla). */
    private static void abrir(Context c, Destino d, String id) {
        if (!PLAYER.equals(d.paquete) || !id.matches("[acr][0-9a-f]{16}")) throw new IllegalStateException(d.nombre + " respondió algo que no entiendo");
        if (!Mochy.puedeAbrirseSolo(c)) throw new IllegalStateException("Android no deja abrir apps desde segundo plano: en Mochi Puente, activa «Mostrar sobre otras apps».");
        c.startActivity(new android.content.Intent().setClassName(PLAYER, "com.mochi.player.PlayerActivity").putExtra("puente_id", id)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
