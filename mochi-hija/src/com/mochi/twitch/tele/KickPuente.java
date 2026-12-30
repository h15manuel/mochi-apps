package com.mochi.twitch.tele;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

/**
 * Puente para abrir un canal en la app Kick de Android TV (desde 2.15; idea y rutas de KickLink 1.0).
 *
 * Kick TV no declara enlaces: `am start -d https://kick.com/<canal>` la abre en su inicio (o no la abre). Por dentro usa
 * androidx.navigation, que acepta un «deep link» con dos extras: `deepLinkIds` (int[]) y `deepLinkExtras` (Bundle).
 * `am start` no puede mandar un Bundle, por eso hace falta esta actividad: la Hija la abre por el shell
 * (`am start -n com.mochi.twitch.tele/.KickPuente --es slug <canal>`) y ella lanza Kick con los extras.
 *
 * Seguridad: exportada solo con permiso DUMP (lo tiene el shell, igual que SetupReceiver); ninguna otra app puede usarla.
 * Sin pantalla (Theme.NoDisplay): termina al instante. Solo acepta nombres de canal válidos.
 *
 * Si una actualización de Kick cambia las rutas, Kick abrirá su inicio y la Hija lo notará (comprueba el canal).
 */
public class KickPuente extends Activity {
    static final String MAIN = "com.kick.tv.MainActivity";
    private static final String PRE = "android-app://androidx.navigation/";
    private static final String R_LIVE = "player/stream/{streamId}/{keepPlayingOnExit}/{sidePanel}";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { open(getIntent()); } catch (Exception e) { Log.w("KICK", "puente: " + e); }
        finish();
    }

    private void open(Intent in) {
        String slug = in.getStringExtra("slug"), pkg = in.getStringExtra("pkg");
        if (pkg == null || !pkg.matches("[A-Za-z0-9_.]+")) pkg = "com.kick.mobile";
        if (slug == null) return;
        slug = slug.trim().toLowerCase();
        if (!Kick.CHANNEL.matcher(slug).matches()) { Log.w("KICK", "puente: nombre de canal inválido"); return; }
        Intent k = new Intent(Intent.ACTION_MAIN);
        k.setComponent(new ComponentName(pkg, MAIN));
        k.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Bundle a = new Bundle();
        a.putString("streamId", slug);
        a.putBoolean("keepPlayingOnExit", false);
        a.putString("sidePanel", "NONE");
        k.putExtra("android-support-nav:controller:deepLinkIds", new int[]{0, (PRE + R_LIVE).hashCode()});
        k.putExtra("android-support-nav:controller:deepLinkExtras", a);
        startActivity(k);
    }
}
