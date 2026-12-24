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
        final String id, nombre, descripcion;
        final String[] paquetes; // el primero instalado es el que vale (Mochi Tube cambió de paquete)
        Modulo(String id, String nombre, String descripcion, String... paquetes) {
            this.id = id; this.nombre = nombre; this.descripcion = descripcion; this.paquetes = paquetes;
        }
    }

    static final Modulo MOCHY = new Modulo("mochy", "Mochy Music",
        "Música: qué suena, la cola, controles, buscar, tus favoritas, lo que más escuchas y tus playlists.", Mochy.PAQUETE);
    static final Modulo TUBE = new Modulo("mochitube", "Mochi Tube",
        "Videos de YouTube: Tu IA busca el video y Mochi Tube abre el enlace.", "com.mochi.tube", "com.mochii.tube");
    static final Modulo TELE = new Modulo("mochitv", "Mochi TV",
        "Teles: Tu IA abre canales, apps y videos, aprieta teclas, cambia el volumen, prende, apaga y saca capturas, a través de Mochi TV.", Tele.PAQUETE);
    static final Modulo TMP = new Modulo("tmplayer", "TMPlayer",
        "Videos de Telegram: Tu IA busca el capítulo en el canal y TMPlayer lo reproduce en el celular.", "com.tmplayer");
    static final Modulo PAVLOK = new Modulo("pavlok", "Mochi Pavlok",
        "Pulsera Pavlok: Tu IA ve el estado, las alarmas y las reglas, manda una vibración o un pitido, detiene la alarma y pausa los avisos. Nunca zap.", App.PAVLOK);
    static final Modulo PLAYER = new Modulo("player", "Mochi Player",
        "Anime y canales en el celular: Tu IA pone el último capítulo, un canal IPTV o lo que ibas viendo, lo maneja y te cuenta la cartelera de Muvix.", App.PLAYER);
    static final Modulo[] TODOS = {MOCHY, TUBE, TELE, TMP, PLAYER, PAVLOK};

    private Modulos() {}

    /** El paquete instalado de ese módulo, o null si no está. */
    static String paquete(Context c, Modulo m) {
        for (String p : m.paquetes) {
            try { c.getPackageManager().getPackageInfo(p, 0); return p; }
            catch (PackageManager.NameNotFoundException ignorada) { }
        }
        return null;
    }

    static boolean instalada(Context c, Modulo m) { return paquete(c, m) != null; }

    static Drawable icono(Context c, Modulo m) {
        String p = paquete(c, m);
        try { return p == null ? null : c.getPackageManager().getApplicationIcon(p); } catch (Exception e) { return null; }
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
        if (m == TELE) {
            try {
                JSONObject r = Tele.pedir(c, "teles", null);
                int n = r.optJSONArray("teles") == null ? 0 : r.optJSONArray("teles").length();
                return new Estado(EN_LINEA, "En línea · " + n + (n == 1 ? " tele" : " teles"));
            } catch (Exception e) {
                return new Estado(AVISO, e.getMessage() == null ? "Sin respuesta de Mochi TV" : e.getMessage());
            }
        }
        if (m == TMP) return new Estado(EN_LINEA, "En línea");
        if (m == PLAYER) {
            try {
                JSONObject r = App.pedir(c, new JSONObject().put("app", "player").put("metodo", "estado"));
                return new Estado(EN_LINEA, r.optBoolean("viendo") ? "En línea · " + r.optString("titulo") : "En línea");
            } catch (Exception e) {
                return new Estado(AVISO, e.getMessage() == null ? "Sin respuesta de Mochi Player" : e.getMessage());
            }
        }
        if (m == PAVLOK) {
            try {
                JSONObject r = App.pedir(c, new JSONObject().put("app", "pavlok").put("metodo", "estado"));
                return r.optBoolean("conectada") ? new Estado(EN_LINEA, "En línea · batería " + r.optInt("bateria") + " %") : new Estado(AVISO, "La pulsera no está conectada");
            } catch (Exception e) {
                return new Estado(AVISO, e.getMessage() == null ? "Sin respuesta de Mochi Pavlok" : e.getMessage());
            }
        }
        return new Estado(FUERA, "Desconocido");
    }

    /** Si Android le pasa los enlaces de YouTube a Mochi Tube sin preguntar. */
    static boolean abreYoutube(Context c) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        ResolveInfo r = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && java.util.Arrays.asList(TUBE.paquetes).contains(r.activityInfo.packageName);
    }

    /** Para que Claude sepa qué módulos están listos (herramienta estado_puente). */
    static JSONObject resumen(Context c) throws Exception {
        JSONArray lista = new JSONArray();
        for (Modulo m : TODOS) {
            Estado e = estado(c, m);
            lista.put(new JSONObject().put("id", m.id).put("nombre", m.nombre)
                .put("estado", e.nivel == EN_LINEA ? "en_linea" : e.nivel == AVISO ? "aviso" : "fuera").put("detalle", e.texto));
        }
        return new JSONObject().put("version", Actualizador.nombre(c)).put("modulos", lista);
    }
}
