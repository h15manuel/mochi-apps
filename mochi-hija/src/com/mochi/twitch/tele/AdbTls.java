package com.mochi.twitch.tele;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.Socket;
import java.security.KeyPair;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509TrustManager;

/**
 * 3.17: el cifrado de la depuración inalámbrica (Android 11+). La tele reconoce a la Hija por su llave RSA, la misma que se
 * aceptó una vez con «Permitir siempre»; aquí va dentro de un certificado hecho en el momento. Java puro, sin librerías.
 *
 * No se comprueba quién contesta: adbd inventa un certificado distinto en cada encendido. Por eso esto solo se conecta a
 * 127.0.0.1 y solo sirve para lanzar el núcleo, que después se comprueba por su cuenta (NucleoProvider revisa el uid).
 */
final class AdbTls {
    private AdbTls() { }

    /** Pone el cifrado sobre un socket que ya acordó STLS. Lanza si no hay TLS 1.3. */
    static SSLSocket cifrar(Socket s, KeyPair kp) throws Exception {
        final X509Certificate cert = certificado(kp);
        final PrivateKey priv = kp.getPrivate();
        KeyManager km = new X509ExtendedKeyManager() {
            @Override public String[] getClientAliases(String t, Principal[] i) { return new String[]{"hija"}; }
            @Override public String chooseClientAlias(String[] t, Principal[] i, Socket s) { return "hija"; }
            @Override public String chooseEngineClientAlias(String[] t, Principal[] i, SSLEngine e) { return "hija"; }
            @Override public String[] getServerAliases(String t, Principal[] i) { return null; }
            @Override public String chooseServerAlias(String t, Principal[] i, Socket s) { return null; }
            @Override public X509Certificate[] getCertificateChain(String a) { return new X509Certificate[]{cert}; }
            @Override public PrivateKey getPrivateKey(String a) { return priv; }
        };
        TrustManager tm = new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] c, String a) { }
            @Override public void checkServerTrusted(X509Certificate[] c, String a) { }   // ver arriba: solo 127.0.0.1
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(new KeyManager[]{km}, new TrustManager[]{tm}, new SecureRandom());
        SSLSocket t = (SSLSocket) ctx.getSocketFactory().createSocket(s, "127.0.0.1", s.getPort(), true);
        t.setUseClientMode(true);
        t.setEnabledProtocols(new String[]{"TLSv1.3"});
        t.startHandshake();
        return t;
    }

    // ── certificado X.509 firmado por la misma llave (DER a mano) ──
    static X509Certificate certificado(KeyPair kp) throws Exception {
        byte[] alg = tlv(0x30, tlv(0x06, new byte[]{0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x0b}), tlv(0x05));   // sha256WithRSA
        byte[] nombre = tlv(0x30, tlv(0x31, tlv(0x30, tlv(0x06, new byte[]{0x55, 0x04, 0x03}), tlv(0x0c, "mochi-hija".getBytes("UTF-8")))));
        // fechas fijas: el reloj de una tele recién enchufada puede estar en cualquier año
        byte[] fechas = tlv(0x30, tlv(0x17, "200101000000Z".getBytes("US-ASCII")), tlv(0x17, "491231235959Z".getBytes("US-ASCII")));
        byte[] tbs = tlv(0x30, tlv(0xa0, tlv(0x02, new byte[]{2})), tlv(0x02, new byte[]{1}), alg, nombre, fechas, nombre, kp.getPublic().getEncoded());
        Signature f = Signature.getInstance("SHA256withRSA");
        f.initSign(kp.getPrivate());
        f.update(tbs);
        byte[] firma = f.sign(), bits = new byte[firma.length + 1];
        System.arraycopy(firma, 0, bits, 1, firma.length);
        return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(tlv(0x30, tbs, alg, tlv(0x03, bits))));
    }

    private static byte[] tlv(int tipo, byte[]... partes) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int n = 0;
        for (byte[] p : partes) n += p.length;
        o.write(tipo);
        if (n < 128) o.write(n);
        else if (n < 256) { o.write(0x81); o.write(n); }
        else { o.write(0x82); o.write(n >>> 8); o.write(n & 0xff); }
        for (byte[] p : partes) o.write(p, 0, p.length);
        return o.toByteArray();
    }
}
