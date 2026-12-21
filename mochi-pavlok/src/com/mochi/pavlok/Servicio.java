package com.mochi.pavlok;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

/** Mantiene viva la conexión con la pulsera (servicio en primer plano). */
public class Servicio extends Service {
    static final String CANAL = "conexion", CANAL_ALARMA = "alarma";
    private final Runnable refrescar = this::notificar;

    static void iniciar(Context c) {
        if (Datos.mac(c) == null) return;
        if (c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return;
        try { c.startForegroundService(new Intent(c, Servicio.class)); } catch (Throwable t) { Pulsera.de(c).log("No se pudo iniciar el servicio: " + t.getMessage()); }
    }

    static void canales(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CANAL, "Conexión con la pulsera", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        NotificationChannel al = new NotificationChannel(CANAL_ALARMA, "Despertador", NotificationManager.IMPORTANCE_HIGH);
        al.setSound(null, null);
        nm.createNotificationChannel(al);
        nm.createNotificationChannel(new NotificationChannel(Bateria.CANAL, "Batería de la pulsera", NotificationManager.IMPORTANCE_DEFAULT));
    }

    /** Si el Bluetooth se apaga (modo avión, reinicio) la conexión queda muerta: se cierra y se rehace al volver. */
    private final android.content.BroadcastReceiver bt = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int e = i.getIntExtra(android.bluetooth.BluetoothAdapter.EXTRA_STATE, -1);
            Pulsera p = Pulsera.de(c);
            if (e == android.bluetooth.BluetoothAdapter.STATE_TURNING_OFF || e == android.bluetooth.BluetoothAdapter.STATE_OFF) {
                p.log("Bluetooth apagado"); p.cerrar();
            } else if (e == android.bluetooth.BluetoothAdapter.STATE_ON) {
                p.log("Bluetooth prendido, reconectando"); p.cerrar(); p.conectar();
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        canales(this);
        Pulsera.de(this).oyentes.add(refrescar);
        registerReceiver(bt, new android.content.IntentFilter(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED));
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        try { startForeground(1, notificacion(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE); }
        catch (Throwable t) { Pulsera.de(this).log("startForeground falló: " + t.getMessage()); stopSelf(); return START_NOT_STICKY; }
        Pulsera.de(this).conectar();
        return START_STICKY;
    }

    private String ultimo = "";
    private void notificar() {
        String t = texto();
        if (t.equals(ultimo)) return;
        ultimo = t;
        getSystemService(NotificationManager.class).notify(1, notificacion());
    }

    private String texto() {
        Pulsera p = Pulsera.de(this);
        switch (p.estado()) {
            case LISTA: return "Conectada" + (Bateria.de(this).texto().isEmpty() ? "" : " · " + Bateria.de(this).texto()) + (Datos.pausa(this) ? " · avisos en pausa" : "");
            case APAGADO_BT: return "Bluetooth apagado";
            case CONECTANDO: return "Conectando…";
            default: return "Buscando la pulsera…";
        }
    }

    private Notification notificacion() {
        PendingIntent abrir = PendingIntent.getActivity(this, 0, new Intent(this, Principal.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CANAL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(Datos.nombre(this))
            .setContentText(texto())
            .setContentIntent(abrir)
            .setOngoing(true)
            .build();
    }

    @Override public void onDestroy() { try { unregisterReceiver(bt); } catch (Throwable t) { } Pulsera.de(this).oyentes.remove(refrescar); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
