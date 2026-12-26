package com.mochi.twitch.tele;

import java.io.ByteArrayOutputStream;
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
import java.security.PrivateKey;
import java.security.spec.RSAPrivateCrtKeySpec;
import java.security.spec.RSAPrivateKeySpec;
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
 * 3.2: la «llave» sin Shizuku, para teles con ADB por red en PUERTO FIJO (p. ej. la TCL, Android TV 11, puerto 5555).
 *
 * La Hija se conecta por ADB a su propia tele (127.0.0.1) con el mismo protocolo que «adb connect IP:5555» y así
 * tiene los mismos permisos que con Shizuku. Detecta sola qué tipo de ADB tiene la tele:
 *  - puerto fijo (la tele responde ADB normal)  → usa este camino, no hace falta Shizuku ni su código;
 *  - puerto dinámico (la tele pide TLS: depuración inalámbrica de Android 11+) o puerto cerrado → Inalambrica (3.17).
 *
 * La primera vez la tele muestra «¿Permitir la depuración?» con la huella de la llave de la Hija: hay que marcar
 * «Permitir siempre» con el control. La llave RSA se crea en la tele y se guarda cifrada (Vault, secrets.enc).
 * El cliente ADB es el mismo de Mochi TV (Adb.java), con lo justo para correr órdenes.
 */
final class AdbLocal {
    private static final String HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 5555;
    private static final String KEY_NAME = "mochi-hija@tele";

    /** Tipo de ADB que se vio en la última revisión. */
    static volatile String kind = "";   // "fijo" | "dinamico" | "cerrado" | "sin_permiso" | ""
    static volatile int port = DEFAULT_PORT;
    static volatile String fingerprint = "";

    private static Store store;
    private static KeyPair kp;
    /** Módulo y exponente de la llave pública (sin depender de la clase concreta que entrega el proveedor de Android). */
    private static BigInteger pubN, pubE;
    private static volatile Conn conn;
    private static long nextTry;
    private static int fails;
    private static final Object LOCK = new Object();
    private static volatile boolean connecting;

    private AdbLocal() { }

    private static android.content.Context app;

    static void init(Store s, android.content.Context c) { store = s; app = c; }

    /** ¿Hay una conexión ADB local viva? No se conecta (barato, para llamar seguido). */
    static boolean alive() { Conn c = conn; return c != null && !c.closed; }

    /**
     * Devuelve true si hay conexión; si no hay, intenta conectarse (con pausas entre intentos para no insistir).
     * La primera conexión puede esperar hasta 2 min a que alguien acepte el aviso en la tele: por eso corre en otro hilo.
     */
    static boolean ready() {
        if (alive()) return true;
        if (store == null || connecting) return false;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (now < nextTry || connecting) return false;
            connecting = true;
        }
        new Thread(AdbLocal::connect, "adb-local").start();
        return false;
    }

    private static void connect() {
        try {
            KeyPair k = key();
            fingerprint = fingerprint();
            int[] ports = candidatePorts();
            String seen = "cerrado";
            for (int p : ports) {
                try {
                    Conn c = Conn.open(HOST, p, k, KEY_NAME, 120, () -> {
                        kind = "sin_permiso";   // desde que aparece el aviso, para que las pantallas digan qué hacer
                        Log.w("LLAVE", "En la tele apareció «¿Permitir la depuración?»: marca «Permitir siempre» y toca Permitir (huella " + fingerprint + ")");
                    });
                    conn = c;
                    port = p;
                    boolean conAviso = "sin_permiso".equals(kind);
                    kind = "fijo";
                    fails = 0;
                    Inalambrica.entroPorFijo(store, app, conAviso);
                    Log.i("LLAVE", "ADB en puerto fijo (" + p + "): la Hija maneja la tele sin Shizuku");
                    Core.wakeAlive();   // que lance el núcleo ahora y no en la próxima vuelta (hasta 1 min después)
                    return;
                } catch (TlsPort e) {
                    seen = "dinamico";
                } catch (Rejected e) {
                    seen = "sin_permiso";
                    Log.w("LLAVE", "ADB en el puerto " + p + ": " + e.getMessage());
                } catch (Exception e) {
                    // puerto cerrado o algo que no habla ADB: se prueba el siguiente
                }
            }
            // cortado a propósito por «Pedir permiso»: lo que falta sigue siendo el permiso
            synchronized (LOCK) { if (otraVez && "sin_permiso".equals(kind)) seen = kind; }
            if (!seen.equals(kind)) {
                if (seen.equals("dinamico")) Log.i("LLAVE", "ADB con puerto dinámico (pide TLS)");
                else if (seen.equals("cerrado")) Log.i("LLAVE", "Sin ADB por red en puerto fijo");
            }
            boolean nuevo = !seen.equals(kind);
            kind = seen;
            fails++;
            if (nuevo) Core.wakeAlive();   // ya se sabe que no hay puerto fijo: Inalambrica no espera la próxima vuelta
        } catch (Exception e) {
            StackTraceElement[] st = e.getStackTrace();
            Log.w("LLAVE", "ADB local: " + e.getClass().getSimpleName() + (st.length > 0 ? " (" + st[0].getFileName() + ":" + st[0].getLineNumber() + ")" : ""));
            fails++;
        } finally {
            // 1, 2, 4, 8 y después cada 10 min; tras un aviso sin respuesta, 10 min para no llenar la pantalla de avisos
            long wait = "sin_permiso".equals(kind) ? 10 * 60_000L : Math.min(10 * 60_000L, 60_000L << Math.min(fails, 4));
            if (alive()) wait = 0;
            boolean ya;
            synchronized (LOCK) { ya = otraVez && !alive(); otraVez = false; nextTry = ya ? 0 : System.currentTimeMillis() + wait; connecting = false; }
            if (ya) ready();
        }
    }

    /** Pide una revisión ya. */
    static void retryNow() { synchronized (LOCK) { nextTry = 0; } }

    private static volatile Conn pendiente;   // la que espera que alguien acepte el aviso
    private static boolean otraVez;

    /** «Pedir permiso»: si había un aviso esperando (quizás lo cerraron con Atrás), se corta y la tele vuelve a preguntar. */
    static void preguntar() {
        Conn c;
        synchronized (LOCK) { nextTry = 0; otraVez = connecting; c = pendiente; }
        if (c != null) c.close();
        ready();
    }

    /** Puertos a probar: el que diga Android (adb tcpip / ajuste de la tele) y 5555. */
    private static int[] candidatePorts() {
        java.util.LinkedHashSet<Integer> set = new java.util.LinkedHashSet<>();
        int cfg = store.cfg.optInt("adb_port", 0);
        if (cfg > 0 && cfg < 65536) set.add(cfg);
        for (String prop : new String[]{"service.adb.tcp.port", "persist.adb.tcp.port"}) {
            try {
                Class<?> sp = Class.forName("android.os.SystemProperties");
                String v = (String) sp.getMethod("get", String.class).invoke(null, prop);
                int p = Integer.parseInt(v.trim());
                if (p > 0 && p < 65536) set.add(p);
            } catch (Throwable ignored) { }
        }
        set.add(DEFAULT_PORT);
        int[] out = new int[set.size()];
        int i = 0;
        for (int p : set) out[i++] = p;
        return out;
    }

    private static synchronized KeyPair key() throws Exception {
        if (kp != null) return kp;
        String b64 = store.secrets.optString("adb_local_key", "");
        if (b64.isEmpty()) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            b64 = Base64.getEncoder().encodeToString(g.generateKeyPair().getPrivate().getEncoded());
            store.secrets.put("adb_local_key", b64);
            store.saveSecrets();
            Log.i("LLAVE", "Llave ADB nueva creada en esta tele (guardada cifrada)");
        }
        KeyFactory f = KeyFactory.getInstance("RSA");
        // 3.2.1: sin casts a clases concretas (en la TCL, Android 11, el proveedor no entrega RSAPrivateCrtKey → ClassCastException).
        PrivateKey priv = f.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64)));
        BigInteger n, e;
        try {
            RSAPrivateCrtKeySpec crt = f.getKeySpec(priv, RSAPrivateCrtKeySpec.class);
            n = crt.getModulus();
            e = crt.getPublicExponent();
        } catch (Exception noCrt) {
            n = f.getKeySpec(priv, RSAPrivateKeySpec.class).getModulus();
            e = BigInteger.valueOf(65537);   // el exponente que usa KeyPairGenerator por defecto (F4)
        }
        pubN = n;
        pubE = e;
        kp = new KeyPair(f.generatePublic(new RSAPublicKeySpec(n, e)), priv);
        return kp;
    }

    // ── órdenes ──────────────────────────────────────────────────────────────
    private static final String RC = "\u001eMOCHIRC";

    /** 3.17: conexión cifrada y corta con la depuración inalámbrica de esta tele (Inalambrica). No reemplaza a la de puerto fijo. */
    static Conn cifrada(int puerto) throws Exception { return Conn.openTls(puerto, key()); }

    /** Corre una orden con sh y devuelve su código de salida (como Shell con Shizuku). */
    static Shell.Result run(String command, int timeoutSec, java.io.File input, int sizeHint) { return run(conn, command, timeoutSec, input, sizeHint); }

    static Shell.Result run(Conn c, String command, int timeoutSec, java.io.File input, int sizeHint) {
        if (c == null || c.closed) return new Shell.Result(255, "ADB local sin conexión".getBytes());
        Stream st = null;
        try {
            // Igual que con Shizuku: stderr se descarta y, sin entrada, stdin queda cerrado (nada se cuelga esperando EOF).
            st = c.stream("exec:sh -c " + Shell.q(command) + " 2>/dev/null" + (input == null ? " </dev/null" : "") + "; printf '" + RC + "%d' $?");
            if (input != null) {
                final Stream s = st;
                new Thread(() -> {
                    try (java.io.FileInputStream f = new java.io.FileInputStream(input)) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = f.read(buf)) > 0) s.write(java.util.Arrays.copyOf(buf, n));
                    } catch (Exception e) { Log.w("SHELL", "entrada (adb): " + e.getClass().getSimpleName()); }
                }, "adb-in").start();
            }
            Buf out = new Buf(Math.max(sizeHint, 64));
            if (!st.readInto(out, timeoutSec)) return new Shell.Result(124, "Tiempo de espera agotado".getBytes());
            byte[] d = out.data();
            int len = out.size();
            int code = 255;
            byte[] tag = RC.getBytes("UTF-8");
            for (int i = len - tag.length; i >= Math.max(0, len - tag.length - 16); i--) {
                if (matches(d, i, tag)) {
                    try { code = Integer.parseInt(new String(d, i + tag.length, len - i - tag.length, "UTF-8").trim()); } catch (Exception ignored) { }
                    len = i;
                    break;
                }
            }
            if (sizeHint > 0) return new Shell.Result(code, d, len);
            return new Shell.Result(code, java.util.Arrays.copyOf(d, len));
        } catch (Exception e) {
            if (st != null) st.close();
            Log.w("SHELL", "adb " + command.split(" ")[0] + ": " + e.getClass().getSimpleName());
            return new Shell.Result(255, ("ADB local: " + e.getClass().getSimpleName()).getBytes());
        }
    }

    /** Orden que queda abierta y entrega su salida línea por línea (getevent). */
    static void stream(String command, Shell.Lines sink) throws Exception {
        Conn c = conn;
        if (c == null || c.closed) return;
        Stream st = c.stream("exec:" + command);
        try {
            StringBuilder line = new StringBuilder();
            while (true) {
                byte[] b = st.data.take();
                if (b == Stream.END) return;
                for (byte x : b) {
                    if (x == '\n') {
                        if (!sink.line(line.toString())) return;
                        line.setLength(0);
                    } else if (x != '\r') line.append((char) (x & 0xff));
                }
            }
        } finally {
            st.close();
        }
    }

    private static boolean matches(byte[] d, int at, byte[] tag) {
        if (at < 0 || at + tag.length > d.length) return false;
        for (int i = 0; i < tag.length; i++) if (d[at + i] != tag[i]) return false;
        return true;
    }

    private static final class Buf extends ByteArrayOutputStream {
        Buf(int n) { super(n); }
        byte[] data() { return buf; }
    }

    // ── protocolo ADB (copiado de Mochi TV, Adb.java) ────────────────────────
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f,
            CLSE = 0x45534c43, WRTE = 0x45545257, STLS = 0x534c5453;
    private static final int STLS_VERSION = 0x01000000;
    private static final int VERSION = 0x01000001, MAX_DATA = 256 * 1024;
    private static final int AUTH_TOKEN = 1, AUTH_SIGNATURE = 2, AUTH_RSAPUBLICKEY = 3;
    private static final byte[] SHA1_PREFIX = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    static final class TlsPort extends Exception { TlsPort() { super("El puerto pide TLS (puerto dinámico)"); } }
    static final class Rejected extends Exception { Rejected(String m) { super(m); } }

    private static byte[] publicKeyPayload(String name) throws Exception {
        BigInteger n = pubN;
        BigInteger r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger n0inv = r32.subtract(n.mod(r32).modInverse(r32));
        BigInteger rr = BigInteger.ONE.shiftLeft(4096).mod(n);
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64);
        b.putInt(n0inv.intValue());
        putLittle(b, n);
        putLittle(b, rr);
        b.putInt(pubE.intValue());
        return (Base64.getEncoder().encodeToString(b.array()) + " " + name + "\0").getBytes("UTF-8");
    }

    private static void putLittle(ByteBuffer b, BigInteger v) {
        byte[] be = v.toByteArray();
        for (int i = 0; i < 256; i++) {
            int j = be.length - 1 - i;
            b.put(j >= 0 ? be[j] : 0);
        }
    }

    private static byte[] sign(KeyPair kp, byte[] token) throws Exception {
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, kp.getPrivate());
        c.update(SHA1_PREFIX);
        return c.doFinal(token);
    }

    /** Huella que muestra la tele en el aviso (MD5 de la llave pública). */
    private static String fingerprint() throws Exception {
        String p = new String(publicKeyPayload("x"), "UTF-8");
        byte[] d = java.security.MessageDigest.getInstance("MD5").digest(Base64.getDecoder().decode(p.substring(0, p.indexOf(' '))));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i++) sb.append(i == 0 ? "" : ":").append(String.format("%02X", d[i] & 0xff));
        return sb.toString();
    }

    interface AuthWait { void waiting(); }

    static final class Conn implements Closeable {
        private Socket sock;
        private DataInputStream in;
        private OutputStream out;
        private final Object salida = new Object();
        private final Map<Integer, Stream> streams = new HashMap<>();
        private int nextId = 1;
        private int maxData = 4096;
        volatile boolean closed;

        private Conn(Socket s) throws IOException { usar(s); }

        private void usar(Socket s) throws IOException {
            sock = s;
            in = new DataInputStream(new java.io.BufferedInputStream(s.getInputStream(), 65536));
            out = s.getOutputStream();
        }

        static Conn open(String host, int port, KeyPair kp, String keyName, int authSeconds, AuthWait onWait) throws Exception {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port), 3000);
            s.setTcpNoDelay(true);
            s.setSoTimeout(8000);
            Conn c = new Conn(s);
            try {
                c.handshake(kp, keyName, authSeconds, () -> { pendiente = c; if (onWait != null) onWait.waiting(); });
            } catch (Exception e) {
                c.close();
                throw e;
            } finally { pendiente = null; }
            c.escuchar();
            return c;
        }

        static Conn openTls(int port, KeyPair kp) throws Exception {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(HOST, port), 3000);
            s.setTcpNoDelay(true);
            s.setSoTimeout(10_000);
            Conn c = new Conn(s);
            try { c.handshakeTls(kp); } catch (Exception e) { c.close(); throw e; }
            c.escuchar();
            return c;
        }

        private void escuchar() throws IOException {
            sock.setSoTimeout(0);
            Thread t = new Thread(this::readLoop, "adb-local-read");
            t.setDaemon(true);
            t.start();
        }

        private void handshake(KeyPair kp, String keyName, int authSeconds, AuthWait onWait) throws Exception {
            send(CNXN, VERSION, MAX_DATA, "host::\0".getBytes("UTF-8"));
            boolean signed = false, sentKey = false;
            while (true) {
                Msg m;
                try { m = read(); }
                catch (java.net.SocketTimeoutException e) {
                    throw new Rejected(sentKey ? "nadie aceptó el aviso en la tele" : "la tele no respondió");
                }
                if (m.cmd == CNXN) {
                    maxData = Math.max(1024, Math.min(m.a1, MAX_DATA));
                    return;
                }
                if (m.cmd == STLS) throw new TlsPort();
                if (m.cmd != AUTH || m.a0 != AUTH_TOKEN) throw new IOException("respuesta inesperada");
                if (!signed) {
                    send(AUTH, AUTH_SIGNATURE, 0, sign(kp, m.data));
                    signed = true;
                } else if (!sentKey) {
                    send(AUTH, AUTH_RSAPUBLICKEY, 0, publicKeyPayload(keyName));
                    sentKey = true;
                    sock.setSoTimeout(authSeconds * 1000);
                    if (onWait != null) onWait.waiting();
                } else {
                    throw new Rejected("la tele rechazó la llave");
                }
            }
        }

        /** Depuración inalámbrica: CNXN → STLS → cifrado → CNXN. La llave se comprueba dentro del cifrado; no aparece ningún aviso. */
        private void handshakeTls(KeyPair kp) throws Exception {
            send(CNXN, VERSION, MAX_DATA, "host::\0".getBytes("UTF-8"));
            Msg m = read();
            if (m.cmd != STLS) throw new IOException("la tele no pidió cifrado");
            send(STLS, STLS_VERSION, 0, null);
            try {
                usar(AdbTls.cifrar(sock, kp));
                m = read();   // con TLS 1.3, el rechazo de la llave recién se nota al leer
            } catch (javax.net.ssl.SSLException | java.io.EOFException | java.net.SocketException e) {
                throw new Rejected("la tele cortó al presentar la llave (" + e.getClass().getSimpleName() + ")");
            }
            if (m.cmd != CNXN) throw new IOException("respuesta inesperada");
            maxData = Math.max(1024, Math.min(m.a1, MAX_DATA));
        }

        private void send(int cmd, int a0, int a1, byte[] data) throws IOException {
            if (data == null) data = new byte[0];
            int sum = 0;
            for (byte b : data) sum += b & 0xff;
            ByteBuffer h = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
            h.putInt(cmd).putInt(a0).putInt(a1).putInt(data.length).putInt(sum).putInt(~cmd);
            synchronized (salida) {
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
                        if (m.cmd == WRTE || m.cmd == OKAY) send(CLSE, 0, m.a0, null);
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
                if (!closed) Log.w("LLAVE", "Se cortó la conexión ADB local");
            } finally {
                close();
            }
        }

        Stream stream(String service) throws Exception {
            if (closed) throw new IOException("sin conexión");
            Stream st;
            synchronized (streams) {
                st = new Stream(this, nextId++);
                streams.put(st.local, st);
            }
            send(OPEN, st.local, 0, (service + "\0").getBytes("UTF-8"));
            if (!st.opened.tryAcquire(6, TimeUnit.SECONDS) || st.remote == 0) {
                synchronized (streams) { streams.remove(st.local); }
                throw new IOException("la tele no aceptó la orden");
            }
            return st;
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

    static final class Msg {
        final int cmd, a0, a1;
        final byte[] data;
        Msg(int cmd, int a0, int a1, byte[] data) { this.cmd = cmd; this.a0 = a0; this.a1 = a1; this.data = data; }
    }

    static final class Stream implements Closeable {
        static final byte[] END = new byte[0];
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

        synchronized void write(byte[] b) throws Exception {
            int off = 0;
            while (off < b.length) {
                if (ended || c.closed) throw new IOException("la orden terminó");
                int n = Math.min(c.maxData, b.length - off);
                c.send(WRTE, local, remote, java.util.Arrays.copyOfRange(b, off, off + n));
                if (!canWrite.tryAcquire(30, TimeUnit.SECONDS)) throw new IOException("la tele no confirmó");
                if (ended) throw new IOException("la orden terminó");
                off += n;
            }
        }

        /** Lee hasta que la orden termina. false = se acabó el tiempo (la orden se corta). */
        boolean readInto(ByteArrayOutputStream o, int timeoutSec) throws Exception {
            long until = System.currentTimeMillis() + timeoutSec * 1000L;
            while (true) {
                long left = until - System.currentTimeMillis();
                byte[] b = left > 0 ? data.poll(left, TimeUnit.MILLISECONDS) : null;
                if (b == null) { close(); return false; }
                if (b == END) return true;
                o.write(b);
            }
        }

        @Override public void close() {
            if (!ended && remote != 0) try { c.send(CLSE, local, remote, null); } catch (Exception ignored) { }
            finish();
        }
    }
}
