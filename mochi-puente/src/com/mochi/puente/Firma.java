package com.mochi.puente;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * La firma del enlace de Mochy Music (protocolo v2), igual que su LinkAuth: cada llamada lleva
 * «X-Mochy-Auth: v2 <id> <hora> <nonce> <hmac>» y la clave nunca viaja. Java puro, sin Android.
 */
final class Firma {
    static final String CABECERA = "X-Mochy-Auth";
    private static final SecureRandom AZAR = new SecureRandom();

    private Firma() {}

    static String cabecera(String id, String clave, long desfase, String metodo, String ruta, Map<String, String> query, byte[] cuerpo) {
        long hora = System.currentTimeMillis() + desfase;
        byte[] n = new byte[12];
        AZAR.nextBytes(n);
        String nonce = hex(n);
        return "v2 " + id + " " + hora + " " + nonce + " " + hmac(clave, canonica(metodo, ruta, query, hora, nonce, cuerpo));
    }

    /** Comprueba una llamada que Mochy nos hace a nosotros (su saludo). */
    static boolean valida(String cabecera, String idEsperado, String clave, String metodo, String ruta, Map<String, String> query, byte[] cuerpo) {
        if (cabecera == null || clave == null) return false;
        String[] p = cabecera.split(" ");
        if (p.length != 5 || !"v2".equals(p[0]) || !p[1].equals(idEsperado)) return false;
        long hora;
        try { hora = Long.parseLong(p[2]); } catch (NumberFormatException e) { return false; }
        if (Math.abs(System.currentTimeMillis() - hora) > 10 * 60_000L) return false;
        String esperado = hmac(clave, canonica(metodo, ruta, query, hora, p[3], cuerpo));
        return MessageDigest.isEqual(esperado.getBytes(StandardCharsets.UTF_8), p[4].getBytes(StandardCharsets.UTF_8));
    }

    static String canonica(String metodo, String ruta, Map<String, String> query, long hora, String nonce, byte[] cuerpo) {
        StringBuilder campos = new StringBuilder();
        if (query != null) {
            for (Map.Entry<String, String> e : new TreeMap<>(query).entrySet()) {
                String k = e.getKey();
                if (k.equals("d") || k.equals("e") || k.equals("s")) continue;
                if (campos.length() > 0) campos.append('&');
                campos.append(k).append('=').append(e.getValue());
            }
        }
        return metodo.toUpperCase() + "\n" + ruta + "\n" + campos + "\n" + hora + "\n" + nonce + "\n" + hex(sha256(cuerpo == null ? new byte[0] : cuerpo));
    }

    static String hmac(String clave, String texto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clave.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return hex(mac.doFinal(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ---- vinculación: ECDH P-256 + el código de la pantalla + los dos ids ----
    static KeyPair parNuevo() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        return g.generateKeyPair();
    }

    static String publica(KeyPair par) { return Base64.getEncoder().encodeToString(par.getPublic().getEncoded()); }

    static String claveCompartida(KeyPair par, String otraPublica, String codigo, String idA, String idB) throws Exception {
        PublicKey otra = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(otraPublica)));
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(par.getPrivate());
        ka.doPhase(otra, true);
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update("mochy-link-v2".getBytes(StandardCharsets.UTF_8));
        d.update(ka.generateSecret());
        d.update(codigo.trim().getBytes(StandardCharsets.UTF_8));
        List<String> ids = new ArrayList<>();
        ids.add(idA); ids.add(idB);
        Collections.sort(ids);
        for (String id : ids) d.update(id.getBytes(StandardCharsets.UTF_8));
        return hex(d.digest());
    }

    static byte[] sha256(byte[] b) {
        try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
        return s.toString();
    }
}
