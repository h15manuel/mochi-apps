package com.mochi.twitch.tele;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;

import rikka.shizuku.Shizuku;

/** Servicio permanente: arranca al encender la tele y mantiene vivo al «cerebro». */
public class HijaService extends Service {
    static volatile Core core;
    private PowerManager.WakeLock wakeLock;
    private final Shizuku.OnBinderReceivedListener onBinder = () -> Log.i("SHIZUKU", "Llave lista: " + (Shell.ready() ? "con permiso" : "SIN permiso"));

    @Override
    public void onCreate() {
        super.onCreate();
        Acceso.activar(this);   // 3.4: antes de pedir el primer plano (la TCL lo permite solo con accesibilidad)
        goForeground();
        wakeLock = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hija:core");
        wakeLock.acquire();
        Shizuku.addBinderReceivedListenerSticky(onBinder);
        if (core == null) {
            core = new Core(this);
            core.start();
            new Lan(core, core.store.cfg.optInt("lan_port", 8767)).start();
            new Touchpad(core).start();
            Log.i("INICIO", "Mochi Hija " + Core.VERSION + " · motivo de arranque: " + core.device.bootReason());
        }
    }

    /**
     * 3.3: abre el servicio de la forma que el aparato permita. Primero como servicio normal (vale en Android 11 y si la
     * Hija está fuera del ahorro de batería): así, si el aparato bloquea la notificación fija, Android no la cierra.
     * Si no se puede, como servicio en primer plano, igual que antes.
     */
    static void start(android.content.Context ctx) {
        Intent i = new Intent(ctx, HijaService.class);
        try { ctx.startService(i); }
        catch (Exception e) { ctx.startForegroundService(i); }
    }

    /**
     * Notificación fija (servicio en primer plano). targetSdk 33: sin tipo obligatorio. 3.3: hay aparatos (la TCL) que
     * la bloquean si la Hija arrancó sola y además congelan las apps sin ella; entonces el núcleo (shell) vuelve a pedir
     * el servicio con «am start-foreground-service», que sí se permite, y aquí se pide otra vez la notificación.
     */
    private void goForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("hija", "Mochi Hija", NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, "hija").setContentTitle("Mochi Hija")
                .setContentText("Controlando la tele").setSmallIcon(R.drawable.ic_mochi).setColor(0xFFF7CFE0).setOngoing(true).build();
        try { startForeground(1, n); } catch (Exception e) { Log.w("INICIO", "Sin notificación fija: " + e.getClass().getSimpleName()); }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || !TwitchWeb.ACTION_EVENT.equals(intent.getAction())) goForeground();
        // avisos del navegador de Twitch (TwitchWeb, otro proceso de esta misma app)
        if (intent != null && TwitchWeb.ACTION_EVENT.equals(intent.getAction()) && core != null) {
            String ev = intent.getStringExtra("ev");
            core.pool.execute(() -> core.twitchEvent(ev));
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        Shizuku.removeBinderReceivedListener(onBinder);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
