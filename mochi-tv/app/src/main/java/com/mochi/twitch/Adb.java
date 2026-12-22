package com.mochi.twitch;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;

/**
 * Cliente ADB mínimo (el mismo protocolo que usa «adb connect IP:5555»), sin librerías.
 * Sirve para manejar otra tele por el Wi‑Fi de casa: la tele muestra «¿Permitir la depuración?» con la
 * huella de la llave de este celular; con «Permitir siempre» no vuelve a preguntar.
 * Solo Java puro (sin clases de Android) para poder probarlo en la computadora.
 */
final class Adb {
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f,
            CLSE = 0x45534c43, WRTE = 0x45545257, STLS = 0x534c5453;
    private static final int VERSION = 0x01000001, MAX_DATA = 256 * 1024;
    private static final int AUTH_TOKEN = 1, AUTH_SIGNATURE = 2, AUTH_RSAPUBLICKEY = 3;
    /** Prefijo DigestInfo de SHA‑1: adbd firma el token como si fuera un resumen SHA‑1. */
    private static final byte[] SHA1_PREFIX = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    private Adb() { }

    // ── llave del celular ────────────────────────────────────────────────────
    /** Llave RSA nueva, guardada como PKCS#8 en base64 (Mochi TV la guarda cifrada con Vault). */
    static String newKey() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        return Base64.getEncoder().encodeToString(g.generateKeyPair().getPrivate().getEncoded());
    }

    static KeyPair keyPair(String pkcs8b64) throws Exception {
        KeyFactory f = KeyFactory.getInstance("RSA");
        RSAPrivateCrtKey priv = (RSAPrivateCrtKey) f.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pkcs8b64)));
        RSAPublicKey pub = (RSAPublicKey) f.generatePublic(new RSAPublicKeySpec(priv.getModulus(), priv.getPublicExponent()));
        return new KeyPair(pub, priv);
    }

    /** Llave pública en el formato de Android (la estructura RSAPublicKey de libmincrypt) + nombre. */
    static byte[] publicKeyPayload(RSAPublicKey pub, String name) throws Exception {
        BigInteger n = pub.getModulus();
        if (n.bitLength() != 2048) throw new IllegalArgumentException("La llave tiene que ser de 2048 bits");
        BigInteger r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger n0inv = r32.subtract(n.mod(r32).modInverse(r32));
        BigInteger rr = BigInteger.ONE.shiftLeft(4096).mod(n);
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64);
        b.putInt(n0inv.intValue());
        putLittle(b, n);
        putLittle(b, rr);
        b.putInt(pub.getPublicExponent().intValue());
        return (Base64.getEncoder().encodeToString(b.array()) + " " + name + "\0").getBytes("UTF-8");
    }

    private static void putLittle(ByteBuffer b, BigInteger v) {
        byte[] be = v.toByteArray();
        for (int i = 0; i < 256; i++) {
            int j = be.length - 1 - i;
            b.put(j >= 0 ? be[j] : 0);
        }
    }

    static byte[] sign(KeyPair kp, byte[] token) throws Exception {
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, kp.getPrivate());   // con la llave privada = firma PKCS#1 tipo 1
        c.update(SHA1_PREFIX);
        return c.doFinal(token);
    }

    /** Huella que muestra la tele (MD5 de la llave pública en base64), para comprobar a simple vista. */
    static String fingerprint(RSAPublicKey pub) throws Exception {
        byte[] p = publicKeyPayload(pub, "x");
        String b64 = new String(p, "UTF-8");
        b64 = b64.substring(0, b64.indexOf(' '));
        byte[] d = java.security.MessageDigest.getInstance("MD5").digest(Base64.getDecoder().decode(b64));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i++) sb.append(i == 0 ? "" : ":").append(String.format("%02X", d[i] & 0xff));
        return sb.toString();
    }

    // ── mensajes ─────────────────────────────────────────────────────────────
    static final class Msg {
        final int cmd, a0, a1;
        final byte[] data;
        Msg(int cmd, int a0, int a1, byte[] data) { this.cmd = cmd; this.a0 = a0; this.a1 = a1; this.data = data; }
    }

    interface AuthWait { void waiting(); }

    /** Una conexión con un aparato. Varias «corrientes» (órdenes) viajan por el mismo socket. */
    static final class Conn implements Closeable {
        private final Socket sock;
        private final DataInputStream in;
        private final OutputStream out;
        private final Map<Integer, Stream> streams = new HashMap<>();
        private int nextId = 1;
        private int maxData = 4096;
        volatile boolean closed;
        String banner = "";

        private Conn(Socket s) throws IOException {
            sock = s;
            in = new DataInputStream(new java.io.BufferedInputStream(s.getInputStream(), 65536));
            out = s.getOutputStream();
        }

        /**
         * Conecta y se autentica. Si la tele todavía no conoce la llave, manda la pública y espera hasta
         * [authSeconds] a que alguien toque «Permitir» en la pantalla (avisa con [onWait]).
         */
        static Conn open(String host, int port, KeyPair kp, String keyName, int authSeconds, AuthWait onWait) throws Exception {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port), 4000);
            s.setTcpNoDelay(true);
            s.setSoTimeout(8000);
            Conn c = new Conn(s);
            try {
                c.handshake(kp, keyName, authSeconds, onWait);
            } catch (Exception e) {
                c.close();
                throw e;
            }
            s.setSoTimeout(0);
            Thread t = new Thread(c::readLoop, "adb-" + host);
            t.setDaemon(true);
            t.start();
            return c;
        }

        private void handshake(KeyPair kp, String keyName, int authSeconds, AuthWait onWait) throws Exception {
            send(CNXN, VERSION, MAX_DATA, "host::\0".getBytes("UTF-8"));
            boolean signed = false, sentKey = false;
            while (true) {
                Msg m;
                try { m = read(); }
                catch (java.net.SocketTimeoutException e) {
                    throw new Exception(sentKey ? "Nadie aceptó en la tele: toca «Permitir» cuando aparezca el aviso" : "La tele no respondió");
                }
                if (m.cmd == CNXN) {
                    maxData = Math.max(1024, Math.min(m.a1, MAX_DATA));
                    banner = new String(m.data, "UTF-8");
                    return;
                }
                if (m.cmd == STLS) throw new Exception("Ese puerto pide TLS (depuración inalámbrica de Android 11+). Usa el puerto de «adb tcpip», normalmente 5555");
                if (m.cmd != AUTH || m.a0 != AUTH_TOKEN) throw new Exception("Respuesta inesperada de la tele");
                if (!signed) {
                    send(AUTH, AUTH_SIGNATURE, 0, sign(kp, m.data));
                    signed = true;
                } else if (!sentKey) {
                    send(AUTH, AUTH_RSAPUBLICKEY, 0, publicKeyPayload((RSAPublicKey) kp.getPublic(), keyName));
                    sentKey = true;
                    sock.setSoTimeout(authSeconds * 1000);
                    if (onWait != null) onWait.waiting();
                } else {
                    throw new Exception("La tele rechazó la llave de este celular");
                }
            }
        }

        private void send(int cmd, int a0, int a1, byte[] data) throws IOException {
            if (data == null) data = new byte[0];
            int sum = 0;
            for (byte b : data) sum += b & 0xff;
            ByteBuffer h = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
            h.putInt(cmd).putInt(a0).putInt(a1).putInt(data.length).putInt(sum).putInt(~cmd);
            synchronized (out) {
                out.write(h.array());
                out.write(data);
                out.flush();
            }
        }

        private Msg read() throws IOException {
            byte[] h = new byte[24];
            in.readFully(h);
            ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            int cmd = b.getInt(), a0 = b.getInt(), a1 = b.getInt(), len = b.getInt();
            b.getInt();
            int magic = b.getInt();
            if (magic != ~cmd || len < 0 || len > 1024 * 1024) throw new IOException("mensaje ADB inválido");
            byte[] data = new byte[len];
            in.readFully(data);
            return new Msg(cmd, a0, a1, data);
        }

        private void readLoop() {
            try {
                while (!closed) {
                    Msg m = read();
                    Stream st;
                    synchronized (streams) { st = streams.get(m.a1); }
                    if (st == null) {
                        if (m.cmd == WRTE || m.cmd == OKAY) send(CLSE, 0, m.a0, null);   // corriente que ya no existe
                        continue;
                    }
                    switch (m.cmd) {
                        case OKAY:
                            if (st.remote == 0) { st.remote = m.a0; st.opened.release(); }
                            else st.canWrite.release();
                            break;
                        case WRTE:
                            st.data.offer(m.data);
                            send(OKAY, st.local, st.remote, null);
                            break;
                        case CLSE:
                            st.finish();
                            synchronized (streams) { streams.remove(st.local); }
                            break;
                        default: break;
                    }
                }
            } catch (Exception e) {
                // conexión caída
            } finally {
                close();
            }
        }

        /** Abre un servicio, por ejemplo «exec:input keyevent 3» o «exec:hid -». */
        Stream stream(String service) throws Exception {
            if (closed) throw new IOException("Sin conexión con la tele");
            Stream st;
            synchronized (streams) {
                st = new Stream(this, nextId++);
                streams.put(st.local, st);
            }
            send(OPEN, st.local, 0, (service + "\0").getBytes("UTF-8"));
            if (!st.opened.tryAcquire(6, TimeUnit.SECONDS) || st.remote == 0) {
                synchronized (streams) { streams.remove(st.local); }
                throw new IOException(st.ended ? "La tele no aceptó la orden" : "La tele no respondió a la orden");
            }
            return st;
        }

        /** Corre una orden corta y devuelve lo que imprimió. */
        String exec(String command, int timeoutSec) throws Exception {
            Stream st = stream("exec:" + command);
            return new String(st.readAll(timeoutSec), "UTF-8");
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            try { sock.close(); } catch (Exception ignored) { }
            synchronized (streams) {
                for (Stream s : streams.values()) s.finish();
                streams.clear();
            }
        }
    }

    static final class Stream implements Closeable {
        private static final byte[] END = new byte[0];
        private final Conn c;
        final int local;
        volatile int remote;
        volatile boolean ended;
        final Semaphore opened = new Semaphore(0);
        final Semaphore canWrite = new Semaphore(0);
        final LinkedBlockingQueue<byte[]> data = new LinkedBlockingQueue<>();

        Stream(Conn c, int local) { this.c = c; this.local = local; }

        void finish() {
            if (ended) return;
            ended = true;
            opened.release();
            canWrite.release(1000);
            data.offer(END);
        }

        boolean alive() { return !ended && !c.closed; }

        /** Escribe y espera el OKAY de la tele (así lo pide el protocolo antes de mandar más). */
        synchronized void write(byte[] b) throws Exception {
            int off = 0;
            while (off < b.length) {
                if (!alive()) throw new IOException("La orden terminó");
                int n = Math.min(c.maxData, b.length - off);
                byte[] chunk = java.util.Arrays.copyOfRange(b, off, off + n);
                c.send(WRTE, local, remote, chunk);
                if (!canWrite.tryAcquire(5, TimeUnit.SECONDS)) throw new IOException("La tele no confirmó");
                if (ended) throw new IOException("La orden terminó");
                off += n;
            }
        }

        byte[] readAll(int timeoutSec) throws Exception {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            long until = System.currentTimeMillis() + timeoutSec * 1000L;
            while (true) {
                long left = until - System.currentTimeMillis();
                byte[] b = left > 0 ? data.poll(left, TimeUnit.MILLISECONDS) : null;
                if (b == null) { close(); throw new IOException("La orden tardó demasiado"); }
                if (b == END) return o.toByteArray();
                o.write(b);
            }
        }

        @Override public void close() {
            if (!ended && remote != 0) try { c.send(CLSE, local, remote, null); } catch (Exception ignored) { }
            finish();
        }
    }
}
