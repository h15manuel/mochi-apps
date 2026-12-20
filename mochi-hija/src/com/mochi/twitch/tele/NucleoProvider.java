package com.mochi.twitch.tele;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;

/**
 * Por aquí el núcleo le entrega su Binder a la Hija (3.3). Solo lo acepta del usuario shell (2000) o root (0): una app
 * cualquiera no puede colarle un núcleo falso. Además el manifiesto exige INTERACT_ACROSS_USERS_FULL (lo tiene el
 * shell, no las apps normales).
 */
public class NucleoProvider extends ContentProvider {
    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        int uid = Binder.getCallingUid();
        if (uid != 2000 && uid != 0) throw new SecurityException("Solo el núcleo");
        if (!"nucleo".equals(method) || extras == null) return null;
        IBinder b = extras.getBinder("nucleo");
        if (b == null) return null;
        if (!NucleoClient.offer(b, extras.getInt("v", 0), extras.getByteArray("s"))) return null;
        // El núcleo pudo despertar la app solo por este provider (la Hija estaba cerrada): se echa a andar el servicio.
        if (HijaService.core == null) {
            try { getContext().startForegroundService(new android.content.Intent(getContext(), HijaService.class)); }
            catch (Exception e) { Log.w("NUCLEO", "No pude abrir el servicio: " + e.getClass().getSimpleName()); }
        }
        Bundle r = new Bundle();
        r.putInt("uid", android.os.Process.myUid());
        r.putBinder("token", NucleoClient.TOKEN);
        return r;
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
