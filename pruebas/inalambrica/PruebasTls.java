package com.mochi.twitch.tele;

import java.net.*;
import java.security.*;
import java.security.cert.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** La tele de mentira acepta solo la llave que ya conoce, igual que adbd con las de «Permitir siempre». */
public class PruebasTls {
    static int bien, mal;
    static void ver(boolean ok, String que) { if (ok) bien++; else { mal++; System.out.println("MAL: " + que); } }

    static KeyPair llave() throws Exception { KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048); return g.generateKeyPair(); }

    /** Devuelve lo que leyó la Hija, o null si la tele la rechazó. */
    static String entrar(KeyPair conocida, KeyPair hija, String protocolo) throws Exception {
        KeyPair tele = llave();
        KeyStore ks = KeyStore.getInstance("PKCS12"); ks.load(null, null);
        ks.setKeyEntry("tele", tele.getPrivate(), "x".toCharArray(), new java.security.cert.Certificate[]{AdbTls.certificado(tele)});
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()); kmf.init(ks, "x".toCharArray());
        TrustManager solo = new X509ExtendedTrustManager() {
            void ver(X509Certificate[] c) throws CertificateException { if (!c[0].getPublicKey().equals(conocida.getPublic())) throw new CertificateException("no la conozco"); }
            public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException { ver(c); }
            public void checkClientTrusted(X509Certificate[] c, String a, Socket s) throws CertificateException { ver(c); }
            public void checkClientTrusted(X509Certificate[] c, String a, SSLEngine e) throws CertificateException { ver(c); }
            public void checkServerTrusted(X509Certificate[] c, String a) { }
            public void checkServerTrusted(X509Certificate[] c, String a, Socket s) { }
            public void checkServerTrusted(X509Certificate[] c, String a, SSLEngine e) { }
            // adbd manda «emisores» que no calzan con el certificado de la Hija: igual tiene que mandarlo
            public X509Certificate[] getAcceptedIssuers() { try { return new X509Certificate[]{AdbTls.certificado(tele)}; } catch (Exception e) { throw new RuntimeException(e); } }
        };
        SSLContext ctx = SSLContext.getInstance("TLS"); ctx.init(kmf.getKeyManagers(), new TrustManager[]{solo}, null);
        ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        ExecutorService ex = Executors.newSingleThreadExecutor();
        Future<?> f = ex.submit(() -> {
            try (Socket s = ss.accept()) {
                s.setSoTimeout(5000);
                s.getInputStream().read();   // la parte en claro (CNXN/STLS)
                SSLSocket t = (SSLSocket) ctx.getSocketFactory().createSocket(s, null, s.getPort(), true);
                t.setUseClientMode(false); t.setNeedClientAuth(true); t.setEnabledProtocols(new String[]{protocolo});
                t.startHandshake();
                t.getOutputStream().write("hola".getBytes()); t.getOutputStream().flush();
                t.getInputStream().read();
            } catch (Exception ignored) { }
        });
        try (Socket s = new Socket("127.0.0.1", ss.getLocalPort())) {
            s.setSoTimeout(5000);
            s.getOutputStream().write(1); s.getOutputStream().flush();
            SSLSocket t = AdbTls.cifrar(s, hija);
            byte[] b = new byte[4];
            new java.io.DataInputStream(t.getInputStream()).readFully(b);
            return new String(b);
        } catch (SSLException | java.io.EOFException | SocketException e) { return null; }
        finally { ss.close(); ex.shutdownNow(); f.get(6, TimeUnit.SECONDS); }
    }

    public static void main(String[] a) throws Exception {
        KeyPair hija = llave(), otra = llave();
        X509Certificate c = AdbTls.certificado(hija);
        c.verify(hija.getPublic()); c.checkValidity();
        ver(c.getPublicKey().equals(hija.getPublic()), "el certificado lleva la llave de la Hija");
        ver("hola".equals(entrar(hija, hija, "TLSv1.3")), "entra con la llave aceptada");
        ver(entrar(otra, hija, "TLSv1.3") == null, "no entra con una llave que la tele no conoce");
        ver(entrar(hija, hija, "TLSv1.2") == null, "no baja a un cifrado más viejo");
        System.out.println(bien + " bien, " + mal + " mal");
        if (mal > 0) System.exit(1);
    }
}
