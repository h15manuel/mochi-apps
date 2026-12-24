package com.mochi.twitch.tele;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Vincular como en Mochi Play (protocolo 24, sección 5): claves nuevas cada vez y el mismo número de 6 cifras en los dos
 * aparatos. El celular se compromete con sus datos antes de ver los de la tele, así que alguien en medio no puede buscar
 * claves que den el mismo número: solo le queda adivinar, y hay 5 intentos por ventana.
 *
 * Este archivo es igual en Mochi TV y en Mochi Hija (cambia solo el paquete). Java puro, sin nada de Android, para poder
 * probarlo en el computador (pruebas/vinculo).
 */
public final class Vinculo {
    static final int INTENTOS = 5;
    static final long VENTANA_MS = 120_000, SESION_MS = 90_000;
    private static final SecureRandom AZAR = new SecureRandom();

    private Vinculo() { }

    // ── piezas ───────────────────────────────────────────────────────────────
    static byte[] azar(int n) { byte[] b = new byte[n]; AZAR.nextBytes(b); return b; }
    static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
    static byte[] deB64(String s) throws GeneralSecurityException {
        try { return Base64.getDecoder().decode(s); } catch (RuntimeException e) { throw new GeneralSecurityException("datos ilegibles"); }
    }

    static KeyPair claves() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"), AZAR);
        return g.generateKeyPair();
    }

    static byte[] compromiso(byte[] nonce, byte[] publica) throws GeneralSecurityException {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update(nonce);
        d.update(publica);
        return d.digest();
    }

    /** ECDH, revisando que el punto del otro sea de la misma curva y esté en ella: uno inventado podría revelar la clave. */
    static byte[] secreto(KeyPair mias, byte[] suya) throws GeneralSecurityException {
        ECPublicKey otra;
        try { otra = (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(suya)); }
        catch (RuntimeException e) { throw new GeneralSecurityException("clave inválida"); }
        ECParameterSpec c = ((ECPublicKey) mias.getPublic()).getParams();
        BigInteger p = ((ECFieldFp) c.getCurve().getField()).getP(), x = otra.getW().getAffineX(), y = otra.getW().getAffineY();
        boolean bien = c.getOrder().equals(otra.getParams().getOrder()) && x != null && y != null && x.signum() >= 0 && y.signum() >= 0
                && x.compareTo(p) < 0 && y.compareTo(p) < 0
                && y.multiply(y).mod(p).equals(x.multiply(x).add(c.getCurve().getA()).multiply(x).add(c.getCurve().getB()).mod(p));
        if (!bien) throw new GeneralSecurityException("clave inválida");
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(mias.getPrivate());
        ka.doPhase(otra, true);
        return ka.generateSecret();
    }

    private static byte[] hmac(byte[] clave, byte[] datos) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(clave, "HmacSHA256"));
        return m.doFinal(datos);
    }

    /** Lo acordado: el número que tienen que mostrar los dos y la clave para el último mensaje. */
    public static final class Acuerdo {
        final String numero;
        private final byte[] ida, vuelta;   // celular → tele, tele → celular
        private Acuerdo(String numero, byte[] ida, byte[] vuelta) { this.numero = numero; this.ida = ida; this.vuelta = vuelta; }

        String sellar(boolean delCelular, String texto) throws GeneralSecurityException {
            byte[] iv = azar(12);
            byte[] ct = cifra(Cipher.ENCRYPT_MODE, delCelular ? ida : vuelta, iv).doFinal(texto.getBytes(StandardCharsets.UTF_8));
            return b64(ByteBuffer.allocate(12 + ct.length).put(iv).put(ct).array());
        }
        String abrir(boolean delCelular, String sellado) throws GeneralSecurityException {
            byte[] b = deB64(sellado);
            if (b.length < 28) throw new GeneralSecurityException("datos incompletos");
            byte[] iv = java.util.Arrays.copyOf(b, 12);
            return new String(cifra(Cipher.DECRYPT_MODE, delCelular ? ida : vuelta, iv).doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8);
        }
        private static Cipher cifra(int modo, byte[] clave, byte[] iv) throws GeneralSecurityException {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(modo, new SecretKeySpec(clave, "AES"), new GCMParameterSpec(128, iv));
            return c;
        }
    }

    /** dicho: todo lo que se mandó en claro, en orden. Si alguien cambió un byte, los números no coinciden. */
    static Acuerdo acuerdo(KeyPair mias, byte[] suya, String... dicho) throws GeneralSecurityException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (String s : dicho) {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            o.write(ByteBuffer.allocate(4).putInt(b.length).array(), 0, 4);
            o.write(b, 0, b.length);
        }
        byte[] prk = hmac(MessageDigest.getInstance("SHA-256").digest(o.toByteArray()), secreto(mias, suya));
        long n = (ByteBuffer.wrap(derivar(prk, "numero")).getLong() >>> 1) % 1_000_000;
        return new Acuerdo(String.format(Locale.ROOT, "%06d", n), derivar(prk, "ida"), derivar(prk, "vuelta"));
    }

    private static byte[] derivar(byte[] prk, String para) throws GeneralSecurityException {
        return hmac(prk, ("mochi twitch vincular " + para + "\u0001").getBytes(StandardCharsets.UTF_8));
    }

    // ── el celular (llama) ───────────────────────────────────────────────────
    public static final class Llama {
        final String sid = hex(azar(16)), nombre;
        private final KeyPair k = claves();
        private final String nonce = b64(azar(32)), publica = b64(k.getPublic().getEncoded());
        final String compromiso = b64(compromiso(deB64(nonce), deB64(publica)));

        Llama(String nombre) throws GeneralSecurityException { this.nombre = nombre; }
        String nonce() { return nonce; }
        String publica() { return publica; }

        /** Con lo que contestó la tele al primer paso. Recién después se le muestran el nonce y la clave de este celular. */
        Acuerdo acordar(String publicaTele, String nonceTele, String infoTele) throws GeneralSecurityException {
            return acuerdo(k, deB64(publicaTele), sid, compromiso, nombre, publicaTele, nonceTele, infoTele, nonce, publica);
        }
    }

    // ── la tele (contesta) ───────────────────────────────────────────────────
    /** Lo que se le dice al celular cuando algo no va; el texto se puede mostrar. */
    static final class No extends Exception { No(String m) { super(m); } }

    static final class Espera {
        private long hasta, sesionHasta;
        private int intentos;
        private String sid, ip, comp, nombre, info, nonceT, pubT;
        private KeyPair k;
        private Acuerdo ac;
        private Boolean si;

        /** Alguien abrió «Vincular» en la pantalla de la tele. */
        synchronized void abrir(long ahora) { hasta = ahora + VENTANA_MS; intentos = 0; soltar(); }
        synchronized void cerrar() { hasta = 0; soltar(); }
        synchronized boolean abierta(long ahora) {
            if (hasta != 0 && ahora > (ac == null ? hasta : sesionHasta)) cerrar();
            return hasta != 0;
        }
        synchronized long queda(long ahora) { return Math.max(0, (ac == null ? hasta : sesionHasta) - ahora); }
        private void soltar() { sid = ip = comp = nombre = info = nonceT = pubT = null; k = null; ac = null; si = null; sesionHasta = 0; }

        synchronized String numero() { return ac == null ? null : ac.numero; }
        synchronized String nombre() { return nombre; }
        synchronized boolean dijoSi() { return Boolean.TRUE.equals(si); }

        /** La persona contestó en la tele. Vale solo para el número que estaba viendo. */
        synchronized boolean contestar(String numeroVisto, boolean dice) {
            if (ac == null || !ac.numero.equals(numeroVisto)) return false;
            si = dice;
            return true;
        }

        /** Primer paso: llega el compromiso del celular; la tele contesta con su clave y su nonce. */
        synchronized String[] uno(long ahora, String ip, String sid, String comp, String nombre, String info) throws GeneralSecurityException, No {
            if (!abierta(ahora)) throw new No("En la tele abre Mochi Hija y toca «Vincular un celular»");
            if (this.sid != null && ahora < sesionHasta && !ip.equals(this.ip)) throw new No("Otro celular se está vinculando. Prueba en un minuto");
            if (sid == null || !sid.matches("[0-9a-f]{32}") || comp == null || deB64(comp).length != 32 || nombre == null || nombre.length() > 60) throw new No("Pedido inválido");
            if (++intentos > INTENTOS) { cerrar(); throw new No("Demasiados intentos. Empieza de nuevo en la tele"); }
            soltar();
            this.sid = sid; this.ip = ip; this.comp = comp; this.nombre = nombre; this.info = info;
            sesionHasta = ahora + SESION_MS;
            k = claves();
            nonceT = b64(azar(32));
            pubT = b64(k.getPublic().getEncoded());
            return new String[]{pubT, nonceT};
        }

        /** Segundo paso: el celular muestra lo que prometió. Desde aquí la tele muestra el número. */
        synchronized void dos(long ahora, String ip, String sid, String nonce, String publica) throws GeneralSecurityException, No {
            seguir(ahora, ip, sid);
            if (ac != null) { soltar(); throw new No("La vinculación se cortó. Empieza de nuevo"); }
            byte[] n = deB64(nonce), p = deB64(publica);
            if (n.length != 32 || !MessageDigest.isEqual(deB64(comp), compromiso(n, p))) { soltar(); throw new No("La vinculación se cortó. Empieza de nuevo"); }
            try { ac = acuerdo(k, p, this.sid, comp, nombre, pubT, nonceT, info, nonce, publica); }
            catch (GeneralSecurityException e) { soltar(); throw e; }
        }

        /** Último paso, después del «Sí» en el celular: lo que manda, o null si en la tele todavía no contestan. */
        synchronized String fin(long ahora, String ip, String sid, String sellado) throws GeneralSecurityException, No {
            seguir(ahora, ip, sid);
            if (ac == null) { soltar(); throw new No("La vinculación se cortó. Empieza de nuevo"); }
            String claro = ac.abrir(true, sellado);
            if (si == null) return null;
            if (!si) { cerrar(); throw new No("En la tele dijeron que no"); }
            return claro;
        }

        synchronized String sellar(String respuesta) throws GeneralSecurityException { return ac.sellar(false, respuesta); }

        private void seguir(long ahora, String ip, String sid) throws No {
            if (!abierta(ahora) || this.sid == null || ahora > sesionHasta || !this.sid.equals(sid) || !ip.equals(this.ip))
                throw new No("La vinculación se cortó. Empieza de nuevo");
        }
    }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x & 0xff)); return s.toString(); }
}
