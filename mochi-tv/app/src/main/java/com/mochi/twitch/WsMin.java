package com.mochi.twitch;

import android.os.SystemClock;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * WebSocket cliente mínimo (wss, solo texto) para Casa (5.15; el mismo de Mochi Hija).
 * Sale del de EventSub, con lo que a ese le faltaba: largos de 16 y 64 bits al enviar, revisa
 * Sec-WebSocket-Accept, revisa el certificado contra el host, tope de 2 MB por mensaje y envíos
 * sincronizados (se manda desde varios hilos).
 */
final class WsMin implements AutoCloseable {
    static final int MAX_MSG = 2 * 1024 * 1024;
    private static final SecureRandom RND = new SecureRandom();
    private final SSLSocket socket;
    private final InputStream in;
    private final OutputStream out;
    private final Object sendLock = new Object();
    /** Primera línea de la respuesta HTTP si no hubo 101 (para el registro; nunca trae secretos). */
    final String status;

    /** Cuándo llegó algo por última vez, en el reloj que sigue corriendo con el aparato dormido. */
    private volatile long oido = SystemClock.elapsedRealtime();

    private WsMin(SSLSocket s, InputStream in, OutputStream out, String status) {
        this.socket = s; this.in = in; this.out = out; this.status = status;
    }

    /** Conecta a wss://host/path. Lanza excepción si no hay 101 con el Accept correcto. */
    static WsMin connect(String host, String path, Map<String, String> headers, int readTimeoutMs) throws Exception {
        SSLSocket s = (SSLSocket) SSLSocketFactory.getDefault().createSocket();
        try {
            s.connect(new java.net.InetSocketAddress(host, 443), 15_000);
            s.setSoTimeout(readTimeoutMs);
            s.startHandshake();
            // SSLSocketFactory no revisa que el certificado sea del servidor pedido: se revisa a mano
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s.getSession()))
                throw new Exception("el certificado no es de " + host);
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            byte[] k = new byte[16];
            RND.nextBytes(k);
            String key = Base64.encodeToString(k, Base64.NO_WRAP);
            StringBuilder req = new StringBuilder("GET ").append(path).append(" HTTP/1.1\r\nHost: ").append(host)
                    .append("\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: ").append(key)
                    .append("\r\nSec-WebSocket-Version: 13\r\nUser-Agent: MochiTV\r\n");
            if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) {
                String n = h.getKey(), v = h.getValue();
                if (n.indexOf('\r') >= 0 || n.indexOf('\n') >= 0 || n.indexOf(':') >= 0 || v.indexOf('\r') >= 0 || v.indexOf('\n') >= 0)
                    throw new IllegalArgumentException("encabezado inválido");
                req.append(n).append(": ").append(v).append("\r\n");
            }
            req.append("\r\n");
            out.write(req.toString().getBytes("UTF-8"));
            out.flush();
            String head = readHead(in);
            String first = head.split("\r\n", 2)[0];
            if (!first.startsWith("HTTP/1.1 101")) throw new HttpRefused(first);
            String expect = Base64.encodeToString(MessageDigest.getInstance("SHA-1")
                    .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes("UTF-8")), Base64.NO_WRAP);
            boolean ok = false;
            for (String line : head.split("\r\n")) {
                int c = line.indexOf(':');
                if (c > 0 && line.substring(0, c).trim().equalsIgnoreCase("Sec-WebSocket-Accept")
                        && line.substring(c + 1).trim().equals(expect)) ok = true;
            }
            if (!ok) throw new Exception("el servidor no respondió bien al WebSocket");
            return new WsMin(s, in, out, first);
        } catch (Exception e) {
            try { s.close(); } catch (Exception ignored) { }
            throw e;
        }
    }

    /** El servidor contestó sin 101 (p. ej. «HTTP/1.1 401 Unauthorized»). */
    static final class HttpRefused extends Exception {
        final int code;
        HttpRefused(String line) {
            super("el servidor no aceptó la conexión: " + line);
            int c = 0;
            try { c = Integer.parseInt(line.split(" ")[1]); } catch (Exception ignored) { }
            code = c;
        }
    }

    /** Lee el próximo mensaje de texto; contesta los ping. null = el servidor cerró. */
    String read() throws Exception {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        while (true) {
            int b0 = in.read(), b1 = in.read();
            if (b0 < 0 || b1 < 0) return null;
            oido = SystemClock.elapsedRealtime();
            if ((b1 & 0x80) != 0) throw new Exception("el servidor enmascaró un mensaje");
            int op = b0 & 0x0f;
            long len = b1 & 0x7f;
            if (len == 126) { byte[] l = readN(2); len = ((l[0] & 0xff) << 8) | (l[1] & 0xff); }
            else if (len == 127) { byte[] l = readN(8); len = 0; for (byte x : l) len = (len << 8) | (x & 0xff); }
            if (len < 0 || len > MAX_MSG || msg.size() + len > MAX_MSG) throw new Exception("mensaje demasiado grande");
            byte[] payload = readN((int) len);
            if (op == 9) { send(10, payload); continue; }
            if (op == 8) return null;
            if (op == 10) continue;
            if (op != 0 && op != 1) throw new Exception("tipo de mensaje no soportado");
            msg.write(payload);
            if ((b0 & 0x80) != 0) return msg.toString("UTF-8");
        }
    }

    /** Hace cuánto que no llega nada. */
    long callada() { return SystemClock.elapsedRealtime() - oido; }

    /**
     * Mantiene viva la conexión: «ping» a los 40 s sin oír nada (lo contesta Cloudflare sin despertar al conector). El router
     * de una casa puede botar sin avisar una conexión callada poco más de un minuto (medido: entre 70 y 85 s). Vuelve cuando
     * sigue() dice que no, y lanza excepción si el «pong» no llega en 20 s: la conexión está muerta aunque parezca abierta.
     */
    void latir(java.util.function.BooleanSupplier sigue) throws Exception {
        long ping = 0;
        while (sigue.getAsBoolean()) {
            Thread.sleep(5000);
            long ahora = SystemClock.elapsedRealtime();
            if (ping > 0 && oido >= ping) ping = 0;
            if (ping > 0) { if (ahora - ping > 20_000) throw new Exception("sin respuesta al ping"); }
            else if (ahora - oido >= 40_000) { ping = ahora; sendText("ping"); }
        }
    }

    void sendText(String s) throws Exception {
        byte[] b = s.getBytes("UTF-8");
        if (b.length > MAX_MSG) throw new IllegalArgumentException("mensaje demasiado grande");
        send(1, b);
    }

    private void send(int op, byte[] payload) throws Exception {
        ByteArrayOutputStream f = new ByteArrayOutputStream(payload.length + 14);
        f.write(0x80 | op);
        int n = payload.length;
        if (n < 126) f.write(0x80 | n);
        else if (n < 65536) { f.write(0x80 | 126); f.write(n >>> 8); f.write(n & 0xff); }
        else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write(i >= 4 ? 0 : (n >>> (8 * i)) & 0xff); }
        byte[] mask = new byte[4];
        RND.nextBytes(mask);
        f.write(mask);
        for (int i = 0; i < n; i++) f.write(payload[i] ^ mask[i & 3]);
        synchronized (sendLock) { out.write(f.toByteArray()); out.flush(); }
    }

    /** Cierra sin quedarse pegado: si el envío está trabado (red caída), se cierra el socket igual. */
    @Override public void close() {
        Thread t = new Thread(() -> { try { send(8, new byte[]{0x03, (byte) 0xe8}); } catch (Exception ignored) { } });
        t.setDaemon(true);
        t.start();
        try { t.join(1000); } catch (InterruptedException ignored) { }
        try { socket.close(); } catch (Exception ignored) { }
    }

    private static String readHead(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c, state = 0;
        while ((c = in.read()) >= 0) {
            b.write(c);
            state = (c == '\r' && (state == 0 || state == 2)) ? state + 1 : (c == '\n' && (state == 1 || state == 3)) ? state + 1 : 0;
            if (state == 4) break;
            if (b.size() > 16384) throw new Exception("respuesta demasiado larga");
        }
        return b.toString("UTF-8");
    }

    private byte[] readN(int n) throws Exception {
        byte[] buf = new byte[n];
        int off = 0, r;
        while (off < n && (r = in.read(buf, off, n - off)) > 0) { off += r; oido = SystemClock.elapsedRealtime(); }
        if (off < n) throw new Exception("conexión cortada");
        return buf;
    }
}
