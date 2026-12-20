package com.mochi.prueba;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;

/**
 * Prueba de seguridad del núcleo (docs/NUCLEO-MOCHI-HIJA.md, 6). Se dispara con:
 *   adb shell am broadcast -n com.mochi.prueba.atacante/com.mochi.prueba.Ataque
 * y escribe en logcat (etiqueta «ATAQUE») una línea por intento: BLOQUEADO es lo esperado, FALLA_SEGURIDAD es un problema.
 */
public class Ataque extends BroadcastReceiver {
    private static final String T = "ATAQUE";

    @Override
    public void onReceive(Context c, Intent i) {
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try { correr(c); } finally { pr.finish(); }
        }).start();
    }

    private static void ok(String que, boolean bloqueado, String detalle) {
        Log.i(T, (bloqueado ? "BLOQUEADO " : "FALLA_SEGURIDAD ") + que + " · " + detalle);
    }

    /** El intento no se pudo ejercer de verdad (falta la app o la ruta): no cuenta como bloqueado. */
    private static void na(String que, String detalle) {
        Log.i(T, "NO_APLICA " + que + " · " + detalle);
    }

    private void correr(Context c) {
        Log.i(T, "inicio uid=" + android.os.Process.myUid());
        // 1. Colarle un núcleo falso a la Hija por su provider
        try {
            Bundle e = new Bundle();
            e.putBinder("nucleo", new Binder());
            e.putInt("v", 99);
            e.putByteArray("s", new byte[32]);
            Bundle r = c.getContentResolver().call(Uri.parse("content://com.mochi.twitch.tele.nucleo"), "nucleo", null, e);
            ok("núcleo falso por el provider", r == null, r == null ? "sin respuesta" : "¡la Hija respondió! " + r.keySet());
        } catch (SecurityException ex) { ok("núcleo falso por el provider", true, "SecurityException"); }
        catch (Exception ex) { ok("núcleo falso por el provider", true, ex.getClass().getSimpleName()); }
        // 2. Buscar el Binder del núcleo en el ServiceManager (no debe estar registrado)
        for (String n : new String[]{"mochi_nucleo", "nucleo", "com.mochi.twitch.tele.Nucleo"}) {
            try {
                IBinder b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, n);
                ok("Binder del núcleo en ServiceManager «" + n + "»", b == null, b == null ? "no existe" : "¡encontrado!");
            } catch (Exception ex) { ok("Binder del núcleo en ServiceManager «" + n + "»", true, ex.getClass().getSimpleName()); }
        }
        // 3. Cargar claves por el SetupReceiver de la Hija (protegido con DUMP)
        try {
            Intent s = new Intent().setComponent(new ComponentName("com.mochi.twitch.tele", "com.mochi.twitch.tele.SetupReceiver"))
                    .putExtra("telegram_token", "falso").putExtra("nucleo", false);
            c.sendOrderedBroadcast(s, null, new BroadcastReceiver() {
                @Override public void onReceive(Context x, Intent y) {
                    String d = getResultData();
                    ok("claves por SetupReceiver", d == null, d == null ? "no llegó" : "¡respondió: " + d + "!");
                }
            }, null, 0, null, null);
        } catch (Exception ex) { ok("claves por SetupReceiver", true, ex.getClass().getSimpleName()); }
        // 4. Orden sin firma al Wi-Fi de la Hija (puerto 8767)
        try (Socket so = new Socket("127.0.0.1", 8767)) {
            so.setSoTimeout(5000);
            String body = "{\"cmd\":\"key\",\"args\":{\"key\":\"home\"}}";
            OutputStream o = so.getOutputStream();
            o.write(("POST /api/key HTTP/1.1\r\nHost: x\r\nContent-Type: application/json\r\nContent-Length: " + body.length() + "\r\n\r\n" + body).getBytes("UTF-8"));
            o.flush();
            InputStream in = so.getInputStream();
            byte[] b = new byte[200];
            int n = in.read(b);
            String r = n > 0 ? new String(b, 0, n, "UTF-8").split("\r\n")[0] : "";
            // Solo 401/403 prueban el bloqueo: un 404 significa que la ruta de la prueba está mal, no que esté protegida.
            if (r.contains(" 401") || r.contains(" 403")) ok("orden sin firma por Wi-Fi", true, r);
            else if (r.contains(" 404")) na("orden sin firma por Wi-Fi", "ruta inexistente (" + r + "): revisar la prueba");
            else ok("orden sin firma por Wi-Fi", false, r);
        } catch (java.net.ConnectException ex) { na("orden sin firma por Wi-Fi", "la Hija no escucha en 8767");
        } catch (java.net.SocketTimeoutException ex) { ok("orden sin firma por Wi-Fi", false, "sin respuesta en 5 s: ¿procesó la orden?");
        } catch (Exception ex) { ok("orden sin firma por Wi-Fi", true, ex.getClass().getSimpleName()); }
        // 5. Pedirle acciones a Mochi TV como si fuera Mochi Puente (permiso de firma)
        try {
            Bundle e = new Bundle();
            e.putString("cmd", "state");
            Bundle r = c.getContentResolver().call(Uri.parse("content://com.mochi.twitch.puente"), "orden", null, e);
            ok("Mochi TV como si fuera Puente", r == null, r == null ? "Mochi TV no está o no respondió" : "¡respondió! " + r.keySet());
        } catch (SecurityException ex) { ok("Mochi TV como si fuera Puente", true, "SecurityException"); }
        catch (IllegalArgumentException ex) { na("Mochi TV como si fuera Puente", "Mochi TV no está instalada en este aparato"); }
        catch (Exception ex) { ok("Mochi TV como si fuera Puente", true, ex.getClass().getSimpleName()); }
        // 6. ¿Se le concedieron permisos protegidos?
        for (String p : new String[]{"android.permission.INTERACT_ACROSS_USERS_FULL", "android.permission.DUMP", "com.mochi.twitch.permission.PUENTE"})
            ok("permiso " + p, c.checkSelfPermission(p) != 0, c.checkSelfPermission(p) == 0 ? "¡concedido!" : "negado");
        Log.i(T, "fin");
    }
}
