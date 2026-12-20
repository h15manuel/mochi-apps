package com.mochi.puente;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Los módulos del puente: una app por módulo. Cada uno sabe decir si está listo.
 * Para sumar una app nueva: agregarla aquí y crear su módulo en worker/src/modulos/.
 */
final class Modulos {
    static final int EN_LINEA = 0, AVISO = 1, FUERA = 2;

    static final class Estado {
        final int nivel; final String texto;
        Estado(int nivel, String texto) { this.nivel = nivel; this.texto = texto; }
    }

    static final class Modulo {
        final String id, nombre, paquete, descripcion;
        Modulo(String id, String nombre, String paquete, String descripcion) {
            this.id = id; this.nombre = nombre; this.paquete = paquete; this.descripcion = descripcion;
        }
    }

    static final Modulo MOCHY = new Modulo("mochy", "Mochy Music", Mochy.PAQUETE,
        "Música: qué suena, la cola, controles, buscar, tus favoritas, lo que más escuchas y tus playlists.");
    static final Modulo TUBE = new Modulo("mochitube", "Mochi Tube", "com.mochii.tube",
        "Videos de YouTube: Claude busca el video y Mochi Tube abre el enlace.");
    static final Modulo[] TODOS = {MOCHY, TUBE};

    private Modulos() {}

    static boolean instalada(Context c, Modulo m) {
        try { c.getPackageManager().getPackageInfo(m.paquete, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    static Drawable icono(Context c, Modulo m) {
        try { return c.getPackageManager().getApplicationIcon(m.paquete); } catch (Exception e) { return null; }
    }

    /** Revisa el estado real. Puede tardar un poco (Mochy por red local): llamar fuera del hilo de la pantalla. */
    static Estado estado(Context c, Modulo m) {
        if (!instalada(c, m)) return new Estado(FUERA, "No está instalada");
        if (m == MOCHY) {
            if (!Mochy.vinculado(c)) return new Estado(AVISO, "Falta vincular");
            try {
                Mochy.Respuesta r = Mochy.probar(c);
                if (r.estado == 200) return new Estado(EN_LINEA, "En línea");
                if (r.estado == 401) return new Estado(FUERA, "Mochy no la reconoce: vincula de nuevo");
                if (r.estado == 403) return new Estado(AVISO, "Control remoto apagado en Mochy");
                if (r.estado == 409) return new Estado(AVISO, "Lista (Mochy se abre al usarla)");
                return new Estado(AVISO, "Mochy respondió " + r.estado);
            } catch (java.net.ConnectException e) {
                return new Estado(AVISO, "Lista (Mochy se abre al usarla)");
            } catch (Exception e) {
                return new Estado(FUERA, "Sin respuesta de Mochy");
            }
        }
        if (m == TUBE) {
            if (!abreYoutube(c)) return new Estado(AVISO, "No abre los enlaces de YouTube");
            return new Estado(EN_LINEA, "En línea");
        }
        return new Estado(FUERA, "Desconocido");
    }

    /** Si Android le pasa los enlaces de YouTube a Mochi Tube sin preguntar. */
    static boolean abreYoutube(Context c) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        ResolveInfo r = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && TUBE.paquete.equals(r.activityInfo.packageName);
    }

    /** Para que Claude sepa qué módulos están listos (herramienta estado_puente). */
    static JSONObject resumen(Context c) throws Exception {
        JSONArray lista = new JSONArray();
        for (Modulo m : TODOS) {
            Estado e = estado(c, m);
            lista.put(new JSONObject().put("id", m.id).put("nombre", m.nombre)
                .put("estado", e.nivel == EN_LINEA ? "en_linea" : e.nivel == AVISO ? "aviso" : "fuera").put("detalle", e.texto));
        }
        return new JSONObject().put("version", BuildInfo.VERSION).put("modulos", lista);
    }
}
