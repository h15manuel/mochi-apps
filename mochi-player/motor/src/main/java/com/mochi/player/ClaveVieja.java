package com.mochi.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import com.mochi.guide.net.Secrets;

/**
 * Pasa UNA vez la clave propia de TMDB de la caja de la 5.7 (archivo «secrets», llave «mochi_player_secrets») a la caja
 * única de Mochi Play ({@link Secrets}). El original no se borra: la 5.7.1 de rescate lo sigue leyendo. Si ya tienes una
 * clave propia en la caja nueva, no se pisa. La clave nunca se registra; solo el tipo de error.
 */
final class ClaveVieja {
    private ClaveVieja() { }

    private static final String ALIAS = "mochi_player_secrets", FILE = "secrets", HECHO = "pasada_a_mochi_play";

    static void migrar(Context c) {
        SharedPreferences viejo = c.getSharedPreferences(FILE, 0);
        if (viejo.getBoolean(HECHO, false)) return;
        String s = viejo.getString(Secrets.TMDB, null);
        Secrets nueva = Secrets.de(c);
        boolean ok = true;
        if (s != null && !nueva.propia(Secrets.TMDB)) {
            String clave = leer(s);
            ok = clave != null && nueva.put(Secrets.TMDB, clave) && clave.trim().equals(nueva.get(Secrets.TMDB));
        }
        // Solo se marca si quedó bien: si falló, se vuelve a intentar en el próximo arranque.
        if (ok) viejo.edit().putBoolean(HECHO, true).apply();
    }

    private static String leer(String s) {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (!ks.containsAlias(ALIAS)) return null;
            SecretKey k = ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
            int i = s.indexOf(':');
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, Base64.decode(s.substring(0, i), Base64.NO_WRAP)));
            return new String(ci.doFinal(Base64.decode(s.substring(i + 1), Base64.NO_WRAP)), "UTF-8");
        } catch (Exception e) {
            Log.w(PlayerActivity.TAG, "No se pudo pasar la clave de la 5.7 (" + e.getClass().getSimpleName() + ")");
            return null;
        }
    }
}
