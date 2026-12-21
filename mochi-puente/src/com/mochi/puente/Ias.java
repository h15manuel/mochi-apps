package com.mochi.puente;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.6: las IA que pueden usar el puente (Claude, ChatGPT, Gemini…), sus interruptores y las conexiones que esperan
 * aprobación. Todo vive y se revisa en el conector (Cloudflare): apagar una IA aquí le corta el acceso allá, también a
 * las teles conectadas directo. La app solo muestra lo que manda el conector y le envía las decisiones.
 */
final class Ias {
    private static final String CANAL = "solicitudes";
    static final int AVISO = 100;
    private static final ExecutorService ENVIO = Executors.newSingleThreadExecutor();
    private static final Set<String> avisadas = new HashSet<>();

    /** Lo último que mandó el conector ({proveedores, pendientes, ahora}), o null si no hay conexión. */
    static volatile JSONObject estado;
    private static volatile long recibido;

    private Ias() {}

    static void actualizar(Context c, JSONObject e) {
        estado = e;
        recibido = SystemClock.elapsedRealtime();
        notificar(c.getApplicationContext(), e.optJSONArray("pendientes"));
        Registro.estado(null, null);
    }

    static void desconectado() {
        if (estado == null) return;
        estado = null;
        Registro.estado(null, null);
    }

    /** Pide al conector la lista de IA (si la pantalla se abre y todavía no llegó). */
    static void pedir() {
        if (!Servicio.conectado()) return;
        ENVIO.execute(() -> Servicio.enviarAlConector("{\"t\":\"ias?\"}"));
    }

    /** accion: activar | apagar | teles_si | teles_no | quitar. */
    static boolean accion(String accion, String id) {
        try { return enviar(new JSONObject().put("t", "ia").put("accion", accion).put("id", id)); }
        catch (Exception e) { return false; }
    }

    /** 1.7.4: abre (minutos > 0) o cierra la ventana en que el conector acepta IA nuevas. */
    static boolean ventana(int minutos) {
        try { return enviar(new JSONObject().put("t", "ventana").put("minutos", minutos)); }
        catch (Exception e) { return false; }
    }

    static boolean aprobar(String id, boolean ok) {
        try {
            boolean r = enviar(new JSONObject().put("t", "aprobar").put("id", id).put("ok", ok));
            if (r) Registro.anotar(ok ? "Aprobé una conexión de IA" : "Rechacé una conexión de IA");
            return r;
        } catch (Exception e) { return false; }
    }

    private static boolean enviar(JSONObject m) {
        if (estado == null || !Servicio.conectado()) return false;
        final String texto = m.toString();
        ENVIO.execute(() -> Servicio.enviarAlConector(texto));   // la red nunca en el hilo de la pantalla
        return true;
    }

    /** Milisegundos que le quedan a una solicitud (con el reloj del conector, sin depender del reloj del celular). */
    static long restanteMs(JSONObject p) {
        JSONObject e = estado;
        if (e == null) return 0;
        long pasado = SystemClock.elapsedRealtime() - recibido;
        return p.optLong("vence") - e.optLong("ahora") - pasado;
    }

    private static Notification.Action accion(Context c, String id, boolean ok, String titulo, int codigo) {
        Intent i = new Intent(c, Aprobar.class).putExtra(Aprobar.ID, id).putExtra(Aprobar.OK, ok);
        PendingIntent p = PendingIntent.getBroadcast(c, codigo, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c, R.drawable.ic_puente), titulo, p)
            .setAuthenticationRequired(ok)   // 1.7.4: aprobar desde la notificación exige el celular desbloqueado
            .build();
    }

    private static void notificar(Context c, JSONArray pendientes) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (pendientes == null || pendientes.length() == 0) { nm.cancel(AVISO); synchronized (avisadas) { avisadas.clear(); } return; }
        JSONObject nueva = null;
        synchronized (avisadas) {
            for (int i = 0; i < pendientes.length(); i++) {
                JSONObject p = pendientes.optJSONObject(i);
                if (p != null && avisadas.add(p.optString("id"))) nueva = p;
            }
        }
        if (nueva == null) return;
        if (nm.getNotificationChannel(CANAL) == null)
            nm.createNotificationChannel(new NotificationChannel(CANAL, "Solicitudes de IA", NotificationManager.IMPORTANCE_HIGH));
        String cod = nueva.optString("codigo");
        if (cod.length() == 6) cod = cod.substring(0, 3) + " " + cod.substring(3);
        PendingIntent abrir = PendingIntent.getActivity(c, 1, new Intent(c, Principal.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CANAL)
            .setSmallIcon(R.drawable.ic_puente)
            .setContentTitle(nueva.optString("ia") + " quiere conectarse a Mochi Puente")
            // 1.7.4: el sitio al que vuelve (para no aprobar a un impostor) y el código, que tiene que ser el de la página
            .setContentText("Código " + cod + " · vuelve a " + nueva.optString("host"))
            .setStyle(new Notification.BigTextStyle().bigText("Código " + cod + " — tiene que ser el mismo de la página.\nVuelve a: "
                + nueva.optString("host") + (nueva.optBoolean("local") ? " (un computador)" : "") + "\nApruébala solo si tú la estás conectando ahora."))
            .setContentIntent(abrir).setAutoCancel(true).setCategory(Notification.CATEGORY_MESSAGE)
            // 1.6.2: aprobar desde la notificación, sin salir del navegador (la ventana de inicio de sesión se cierra si cambias de app)
            .addAction(accion(c, nueva.optString("id"), false, "Rechazar", 2))
            .addAction(accion(c, nueva.optString("id"), true, "Aprobar", 3))
            .build();
        nm.notify(AVISO, n);
    }
}
