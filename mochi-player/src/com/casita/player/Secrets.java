package com.casita.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Claves de servicios (hoy: la de TMDB), guardadas SOLO en el aparato y cifradas con AES-GCM usando una llave
 * del almacén de claves de Android (no se puede sacar del equipo). Nunca van en el código, en el APK ni en los
 * registros. Se cargan desde la pantalla de Películas y series (Ajustes) o por ADB con {@link SetupReceiver}.
 */
final class Secrets {
    private Secrets() { }

    static final String TMDB = "tmdb_key";
    private static final String ALIAS = "mochi_player_secrets", FILE = "secrets";

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return g.generateKey();
    }

    private static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences(FILE, 0); }

    static synchronized boolean put(Context c, String name, String value) {
        if (value == null || value.trim().isEmpty()) { prefs(c).edit().remove(name).apply(); return true; }
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = ci.getIV(), ct = ci.doFinal(value.trim().getBytes("UTF-8"));
            prefs(c).edit().putString(name, Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)).apply();
            return true;
        } catch (Exception e) {
            android.util.Log.w(PlayerActivity.TAG, "No se pudo guardar una clave (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    static synchronized String get(Context c, String name) {
        String s = prefs(c).getString(name, null);
        if (s == null) return null;
        try {
            int k = s.indexOf(':');
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(s.substring(0, k), Base64.NO_WRAP)));
            return new String(ci.doFinal(Base64.decode(s.substring(k + 1), Base64.NO_WRAP)), "UTF-8");
        } catch (Exception e) {
            android.util.Log.w(PlayerActivity.TAG, "No se pudo leer una clave (" + e.getClass().getSimpleName() + ")");
            return null;
        }
    }

    static boolean has(Context c, String name) { return prefs(c).contains(name); }
}
