package com.mochi.puente;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.IBinder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Mantiene abierta la conexión con el conector (Cloudflare) y hace lo que pide cada orden.
 * El celular solo sabe hacer tres cosas genéricas: «http» (llamada firmada a Mochy), «sql» (leer la
 * copia de la biblioteca) y «abrir» (un enlace, por ejemplo de YouTube para Mochi Tube).
 */
public class Servicio extends Service {
    private static final String CANAL = "puente";
    private static final int AVISO = 1;

    private volatile boolean encendido;
    private volatile Socket socket;
    private static volatile Socket actual;   // 1.6: para que la pantalla mande decisiones sobre las IA
    private Thread hilo;
    private final ExecutorService trabajo = Executors.newFixedThreadPool(3);

    static SharedPreferences ajustes(Context c) { return c.getSharedPreferences("ajustes", Context.MODE_PRIVATE); }

    static void encender(Context c) {
        ajustes(c).edit().putBoolean("encendido", true).apply();
        c.startForegroundService(new Intent(c, Servicio.class));
    }

    static void apagar(Context c) {
        ajustes(c).edit().putBoolean("encendido", false).apply();
        c.stopService(new Intent(c, Servicio.class));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        System.setProperty("http.keepAlive", "false");
        aviso("Conectando…");
        if (!encendido) {
            encendido = true;
            Mochy.iniciarSaludo(this);
            Moment.iniciar(this);   // 1.8: botón Moment del parlante (si está activado)
            hilo = new Thread(this::bucle, "puente");
            hilo.start();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        encendido = false;
        Socket s = socket;
        if (s != null) s.close();
        if (hilo != null) hilo.interrupt();
        trabajo.shutdownNow();
        if (Moment.activo(this)) Moment.detener(this);
        actual = null;
        Ias.desconectado();
        Registro.estado("Apagado", null);
        super.onDestroy();
    }

    private void bucle() {
        long espera = 2000;
        while (encendido) {
            String base = ajustes(this).getString("conector", "");
            String clave = Boveda.leer(this, "clave_celular");
            if (base.isEmpty() || clave == null) {
                Registro.estado("Falta la dirección o la clave del conector", null);
                aviso("Falta configurar el conector");
                dormir(15_000);
                continue;
            }
            try {
                Socket s = Socket.abrir(direccionSocket(base), "Bearer " + clave, 75_000);
                socket = s;
                actual = s;
                espera = 2000;
                Registro.estado("Conectado", null);
                Registro.anotar("Conectado al conector");
                aviso("Conectado · listo para tus IA");
                try { s.enviar("{\"t\":\"ias?\"}"); } catch (Exception ignorada) { }   // 1.6: pedir las IA e interruptores
                Thread latido = new Thread(() -> {
                    while (encendido && s.abierto()) {
                        try { s.enviar("ping"); } catch (Exception e) { s.close(); break; }
                        dormir(30_000);
                    }
                }, "latido");
                latido.setDaemon(true);
                latido.start();
                s.escuchar(new Socket.Oyente() {
                    @Override public void mensaje(String texto) { if (!"pong".equals(texto)) recibir(s, texto); }
                    @Override public void cerrado(String motivo) { if (encendido) Registro.anotar("Se cortó: " + motivo); }
                });
            } catch (Exception e) {
                String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                if (m.contains("401")) m = "el conector no aceptó la clave del celular";
                Registro.anotar("No se pudo conectar: " + m);
            }
            socket = null;
            actual = null;
            Ias.desconectado();
            if (!encendido) break;
            Registro.estado("Reconectando…", null);
            aviso("Reconectando…");
            dormir(espera);
            espera = Math.min(espera * 2, 60_000);
        }
    }

    static boolean conectado() { Socket s = actual; return s != null && s.abierto(); }

    /** Manda un mensaje al conector (bloquea: no llamarlo desde el hilo de la pantalla). */
    static boolean enviarAlConector(String texto) {
        Socket s = actual;
        if (s == null || !s.abierto()) return false;
        try { s.enviar(texto); return true; } catch (Exception e) { return false; }
    }

    /** https://x.workers.dev → wss://x.workers.dev/telefono */
    static String direccionSocket(String base) {
        String b = base.trim().replaceAll("/+$", "");
        // 1.7.4: siempre cifrado (la clave del celular va en el saludo): http:// y ws:// pasan a wss://
        if (b.startsWith("https://")) b = "wss://" + b.substring(8);
        else if (b.startsWith("http://")) b = "wss://" + b.substring(7);
        else if (b.startsWith("ws://")) b = "wss://" + b.substring(5);
        else if (!b.startsWith("wss://")) b = "wss://" + b;
        return b + "/telefono";
    }

    private void recibir(Socket s, String texto) {
        final JSONObject orden;
        try { orden = new JSONObject(texto); } catch (Exception e) { return; }
        if ("ias".equals(orden.optString("t"))) { Ias.actualizar(this, orden); return; }   // 1.6: IA e interruptores
        if (!"cmd".equals(orden.optString("t"))) return;
        trabajo.execute(() -> {
            JSONObject res = new JSONObject();
            try {
                res.put("t", "res").put("id", orden.optString("id"));
                try {
                    res.put("ok", true).put("data", ejecutar(orden.optString("op"), orden.optJSONObject("args")));
                } catch (Exception e) {
                    res.put("ok", false).put("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                    Registro.anotar("Orden «" + orden.optString("op") + "» falló: " + res.optString("error"));
                }
                s.enviar(res.toString());
            } catch (Exception ignorada) { }
        });
    }

    private JSONObject ejecutar(String op, JSONObject a) throws Exception {
        if (a == null) a = new JSONObject();
        switch (op) {
            case "http": {
                if (!"mochy".equals(a.optString("app"))) throw new IllegalArgumentException("App desconocida");
                Mochy.Respuesta r = Mochy.http(this, a.optString("method", "GET"), a.optString("path"), a.isNull("body") ? null : a.optString("body"));
                return new JSONObject().put("status", r.estado).put("text", r.texto);
            }
            case "sql": {
                if (!"mochy".equals(a.optString("app"))) throw new IllegalArgumentException("App desconocida");
                return Mochy.sql(this, a.optString("sql"), a.optJSONArray("args"));
            }
            case "abrir": {
                Uri uri = Uri.parse(a.optString("url"));
                if (!"https".equals(uri.getScheme())) throw new IllegalArgumentException("Solo enlaces https");
                Intent i = new Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                String tube = "mochitube".equals(a.optString("app")) ? Modulos.paquete(this, Modulos.TUBE) : null;
                if (tube != null) i.setPackage(tube);
                if ("tmplayer".equals(a.optString("app"))) {   // 1.4: módulo TMPlayer, solo posts de Telegram
                    String h = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
                    String ruta = uri.getPath() == null ? "" : uri.getPath();
                    if ((!h.equals("t.me") && !h.equals("telegram.me")) || uri.getQuery() != null
                            || !ruta.matches("/(c/\\d{1,20}|[A-Za-z0-9_]{4,32})/\\d{1,12}/?"))
                        throw new IllegalArgumentException("TMPlayer solo abre posts de Telegram (t.me/<canal>/<número>)");
                    String tmp = Modulos.paquete(this, Modulos.TMP);
                    if (tmp == null) throw new IllegalStateException("TMPlayer no está instalada en el celular");
                    i.setPackage(tmp);
                }
                if (!Mochy.puedeAbrirseSolo(this)) throw new IllegalStateException("Android no deja abrir apps desde segundo plano: en Mochi Puente, activa «Mostrar sobre otras apps».");
                startActivity(i);
                Registro.anotar("Abrí un enlace");
                return new JSONObject();
            }
            case "tmplayer": {   // 1.4: abrir TMPlayer en «Seguir viendo» o en su búsqueda (la app no deja leer su lista)
                String tmp = Modulos.paquete(this, Modulos.TMP);
                if (tmp == null) throw new IllegalStateException("TMPlayer no está instalada en el celular");
                String que = a.optString("abrir");
                if (!que.equals("continue") && !que.equals("search")) throw new IllegalArgumentException("abrir: continue o search");
                Intent i = new Intent(Intent.ACTION_MAIN).setClassName(tmp, "com.tmplayer.MainActivity")
                        .putExtra("com.tmplayer.extra.OPEN", que).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (!Mochy.puedeAbrirseSolo(this)) throw new IllegalStateException("Android no deja abrir apps desde segundo plano: en Mochi Puente, activa «Mostrar sobre otras apps».");
                startActivity(i);
                Registro.anotar("Abrí TMPlayer");
                return new JSONObject();
            }
            case "info":
                return Modulos.resumen(this);
            case "teles":   // 1.3: módulo Mochi TV
                return Tele.pedir(this, "teles", null);
            case "tele":
                return Tele.pedir(this, "orden", a);
            case "parlante":   // 1.7: módulo Parlante (Chromecast del JBL; NewPipe saca el audio)
                return Parlante.pedir(this, a);
            case "app":   // 1.9: Mochi Apps con su propio proveedor de IA (tabla fija en App.java)
                return App.pedir(this, a);
            case "youtube":   // 1.11: buscar en YouTube / YouTube Music desde aquí (a Cloudflare le responde 403)
                return BusquedaYt.pedir(a);
        }
        throw new IllegalArgumentException("Orden desconocida: " + op + " (actualiza Mochi Puente)");
    }

    private void aviso(String texto) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CANAL) == null) {
            NotificationChannel ch = new NotificationChannel(CANAL, "Puente activo", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent abrir = PendingIntent.getActivity(this, 0, new Intent(this, Principal.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_puente).setContentTitle("Mochi Puente").setContentText(texto)
            .setContentIntent(abrir).setOngoing(true).setShowWhen(false).build();
        startForeground(AVISO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
    }

    private static void dormir(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignorada) { } }
}
