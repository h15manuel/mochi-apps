package com.mochi.twitch.tele;

import android.util.Base64;

import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Sobre cifrado del buzón (proto 13, Hija 2.26 / Mochi TV 4.13). Lo que viaja por Telegram (órdenes, respuestas,
 * capturas, registros y avisos) y las respuestas por Wi‑Fi van cifradas con AES‑256‑GCM: así Telegram, o cualquiera que
 * mire la red, no ve qué se pide ni qué se responde. La firma HMAC de siempre se sigue poniendo encima.
 * Clave = SHA‑256("mochi-buzon-v1|" + clave del buzón de esa tele). Formato: 12 bytes de nonce + cifrado + etiqueta.
 * «aad» (dato asociado) ata cada sobre a su uso (orden, respuesta a tal id, aviso de tal tele…) para que no se pueda
 * reusar en otro lugar.
 */
final class Sobre {
    private Sobre() { }

    static final String PREFIX = "g1:";
    private static final SecureRandom RND = new SecureRandom();

    private static SecretKeySpec key(String mailboxKey) throws Exception {
        byte[] k = MessageDigest.getInstance("SHA-256").digest(("mochi-buzon-v1|" + mailboxKey).getBytes("UTF-8"));
        return new SecretKeySpec(k, "AES");
    }

    static byte[] sealBytes(String mailboxKey, String aad, byte[] plain) throws Exception {
        byte[] nonce = new byte[12];
        RND.nextBytes(nonce);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key(mailboxKey), new GCMParameterSpec(128, nonce));
        c.updateAAD(aad.getBytes("UTF-8"));
        byte[] ct = c.doFinal(plain);
        byte[] out = new byte[12 + ct.length];
        System.arraycopy(nonce, 0, out, 0, 12);
        System.arraycopy(ct, 0, out, 12, ct.length);
        return out;
    }

    static byte[] openBytes(String mailboxKey, String aad, byte[] box) throws Exception {
        if (box == null || box.length < 12 + 16) throw new IllegalArgumentException("sobre incompleto");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(mailboxKey), new GCMParameterSpec(128, box, 0, 12));
        c.updateAAD(aad.getBytes("UTF-8"));
        return c.doFinal(box, 12, box.length - 12);
    }

    static String seal(String mailboxKey, String aad, byte[] plain) throws Exception {
        return PREFIX + Base64.encodeToString(sealBytes(mailboxKey, aad, plain), Base64.NO_WRAP);
    }

    static byte[] open(String mailboxKey, String aad, String sealed) throws Exception {
        if (sealed == null || !sealed.startsWith(PREFIX)) throw new IllegalArgumentException("sobre desconocido");
        return openBytes(mailboxKey, aad, Base64.decode(sealed.substring(PREFIX.length()), Base64.NO_WRAP));
    }
}
