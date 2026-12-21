package com.mochi.puente;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Claves cifradas con el almacén de Android: la llave no sale del aparato, ni por ADB ni en un respaldo. */
final class Boveda {
    private static final String LLAVE = "mochi-puente";
    private Boveda() {}

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("boveda", Context.MODE_PRIVATE); }

    private static SecretKey llave() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(LLAVE)) return ((KeyStore.SecretKeyEntry) ks.getEntry(LLAVE, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(LLAVE, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return g.generateKey();
    }

    static synchronized void guardar(Context c, String nombre, String valor) {
        if (valor == null || valor.isEmpty()) { prefs(c).edit().remove(nombre).apply(); return; }
        try {
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.ENCRYPT_MODE, llave());
            byte[] iv = x.getIV(), ct = x.doFinal(valor.getBytes(StandardCharsets.UTF_8));
            byte[] todo = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, todo, 0, iv.length);
            System.arraycopy(ct, 0, todo, iv.length, ct.length);
            prefs(c).edit().putString(nombre, Base64.encodeToString(todo, Base64.NO_WRAP)).apply();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo guardar la clave", e);
        }
    }

    static synchronized String leer(Context c, String nombre) {
        String t = prefs(c).getString(nombre, null);
        if (t == null) return null;
        try {
            byte[] todo = Base64.decode(t, Base64.NO_WRAP);
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.DECRYPT_MODE, llave(), new GCMParameterSpec(128, todo, 0, 12));
            return new String(x.doFinal(todo, 12, todo.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
