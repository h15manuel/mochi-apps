package com.mochi.twitch;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.SecureRandom;

/** Conexión del touchpad con la tele (solo Wi-Fi de casa). Mantiene un socket abierto y manda líneas cortas. */
final class TouchClient {
    private final Transport t;
    private Socket sock;
    private OutputStream out;

    TouchClient(Transport t) { this.t = t; }

    synchronized boolean connected() { return sock != null && sock.isConnected() && !sock.isClosed(); }

    synchronized void connect() throws Exception {
        if (connected()) return;
        String lan = t.pref("lan");
        if (lan.isEmpty()) throw new Exception("Falta la dirección de la tele");
        String host = lan.split(":")[0];
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, 8769), 3000);
        s.setTcpNoDelay(true);
        byte[] r = new byte[6];
        new SecureRandom().nextBytes(r);
        StringBuilder id = new StringBuilder();
        for (byte b : r) id.append(String.format("%02x", b & 0xff));
        long ts = System.currentTimeMillis() / 1000;
        String sig = t.sign(("touch\n" + id + "\n" + ts).getBytes("UTF-8"));
        s.getOutputStream().write(("hola " + id + " " + ts + " " + sig + "\n").getBytes("UTF-8"));
        s.setSoTimeout(8000);
        String answer = new BufferedReader(new InputStreamReader(s.getInputStream())).readLine();
        if (!"ok".equals(answer)) { s.close(); throw new Exception("La tele no aceptó el touchpad"); }
        s.setSoTimeout(0);
        sock = s;
        out = s.getOutputStream();
    }

    synchronized void send(String line) throws Exception {
        if (!connected()) connect();
        try {
            out.write((line + "\n").getBytes("UTF-8"));
            out.flush();
        } catch (Exception e) {
            close();
            connect();
            out.write((line + "\n").getBytes("UTF-8"));
            out.flush();
        }
    }

    synchronized void close() {
        try { if (sock != null) sock.close(); } catch (Exception ignored) { }
        sock = null;
        out = null;
    }
}
