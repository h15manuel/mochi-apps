package com.mochi.puente;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Cliente WebSocket mínimo (RFC 6455), sin bibliotecas: solo texto, ping/pong y cierre.
 * Con wss revisa el certificado y el nombre del servidor como el navegador. Java puro, sin Android.
 */
final class Socket implements AutoCloseable {
    interface Oyente {
        void mensaje(String texto);
        void cerrado(String motivo);
    }

    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final SecureRandom AZAR = new SecureRandom();

    private final java.net.Socket conexion;
    private final DataInputStream entrada;
    private final OutputStream salida;
    private volatile boolean cerrado;

    private Socket(java.net.Socket conexion, DataInputStream entrada, OutputStream salida) {
        this.conexion = conexion; this.entrada = entrada; this.salida = salida;
    }

    /** Abre la conexión; la cabecera Authorization va en el saludo HTTP (nunca en la dirección). */
    static Socket abrir(String direccion, String autorizacion, int esperaLecturaMs) throws IOException {
        URI u = URI.create(direccion);
        boolean seguro = "wss".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme());
        String host = u.getHost();
        if (host == null) throw new IOException("Dirección inválida");
        int puerto = u.getPort() > 0 ? u.getPort() : (seguro ? 443 : 80);
        String ruta = (u.getRawPath() == null || u.getRawPath().isEmpty() ? "/" : u.getRawPath()) + (u.getRawQuery() != null ? "?" + u.getRawQuery() : "");

        java.net.Socket s;
        if (seguro) {
            java.net.Socket plano = new java.net.Socket();
            plano.connect(new InetSocketAddress(host, puerto), 10_000);
            SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plano, host, puerto, true);
            ssl.setSoTimeout(15_000);
            ssl.startHandshake();
            HostnameVerifier v = HttpsURLConnection.getDefaultHostnameVerifier();
            if (!v.verify(host, ssl.getSession())) { ssl.close(); throw new IOException("Certificado que no corresponde a " + host); }
            s = ssl;
        } else {
            s = new java.net.Socket();
            s.connect(new InetSocketAddress(host, puerto), 10_000);
        }
        s.setSoTimeout(15_000);
        s.setTcpNoDelay(true);
        OutputStream out = s.getOutputStream();
        DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));

        byte[] k = new byte[16];
        AZAR.nextBytes(k);
        String llave = Base64.getEncoder().encodeToString(k);
        StringBuilder pedido = new StringBuilder()
            .append("GET ").append(ruta).append(" HTTP/1.1\r\n")
            .append("Host: ").append(host).append(u.getPort() > 0 ? ":" + puerto : "").append("\r\n")
            .append("Upgrade: websocket\r\nConnection: Upgrade\r\n")
            .append("Sec-WebSocket-Key: ").append(llave).append("\r\n")
            .append("Sec-WebSocket-Version: 13\r\n")
            .append("User-Agent: MochiPuente\r\n");
        if (autorizacion != null) pedido.append("Authorization: ").append(autorizacion).append("\r\n");
        pedido.append("\r\n");
        out.write(pedido.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();

        String estado = linea(in);
        if (!estado.startsWith("HTTP/1.1 101")) {
            s.close();
            String codigo = estado.length() >= 12 ? estado.substring(9, 12) : estado;
            throw new IOException("El servidor no aceptó la conexión (" + codigo + ")");
        }
        String aceptado = null;
        for (String l = linea(in); !l.isEmpty(); l = linea(in)) {
            int i = l.indexOf(':');
            if (i > 0 && l.substring(0, i).trim().equalsIgnoreCase("Sec-WebSocket-Accept")) aceptado = l.substring(i + 1).trim();
        }
        String esperado;
        try {
            esperado = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((llave + GUID).getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception e) { throw new IOException(e); }
        if (!esperado.equals(aceptado)) { s.close(); throw new IOException("Saludo WebSocket inválido"); }
        s.setSoTimeout(esperaLecturaMs);
        return new Socket(s, in, out);
    }

    private static String linea(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) throw new IOException("Cabecera demasiado larga");
        }
        if (c == -1 && b.size() == 0) throw new EOFException();
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    void enviar(String texto) throws IOException { marco(0x1, texto.getBytes(StandardCharsets.UTF_8)); }

    private synchronized void marco(int opcode, byte[] datos) throws IOException {
        if (cerrado) throw new IOException("Conexión cerrada");
        ByteArrayOutputStream b = new ByteArrayOutputStream(datos.length + 14);
        b.write(0x80 | opcode);
        int n = datos.length;
        if (n < 126) b.write(0x80 | n);
        else if (n < 65536) { b.write(0x80 | 126); b.write(n >>> 8); b.write(n & 0xFF); }
        else { b.write(0x80 | 127); for (int i = 7; i >= 0; i--) b.write((int) (((long) n >>> (8 * i)) & 0xFF)); }
        byte[] mascara = new byte[4];
        AZAR.nextBytes(mascara);
        b.write(mascara, 0, 4);
        for (int i = 0; i < n; i++) b.write(datos[i] ^ mascara[i & 3]);
        salida.write(b.toByteArray());
        salida.flush();
    }

    /** Lee hasta que se corte; avisa cada mensaje de texto. Bloquea: correrlo en su propio hilo. */
    void escuchar(Oyente oyente) {
        String motivo = "cerrada";
        ByteArrayOutputStream partes = new ByteArrayOutputStream();
        try {
            while (!cerrado) {
                int b0 = entrada.readUnsignedByte(), b1 = entrada.readUnsignedByte();
                boolean fin = (b0 & 0x80) != 0;
                int op = b0 & 0x0F;
                long n = b1 & 0x7F;
                if (n == 126) n = entrada.readUnsignedShort();
                else if (n == 127) n = entrada.readLong();
                if (n < 0 || n > 16L * 1024 * 1024) throw new IOException("Mensaje demasiado grande");
                byte[] m = null;
                if ((b1 & 0x80) != 0) { m = new byte[4]; entrada.readFully(m); }
                byte[] datos = new byte[(int) n];
                entrada.readFully(datos);
                if (m != null) for (int i = 0; i < datos.length; i++) datos[i] ^= m[i & 3];
                if (op == 0x8) {
                    try { marco(0x8, new byte[0]); } catch (IOException ignorada) { }
                    motivo = datos.length >= 2 ? "el servidor cerró (" + (((datos[0] & 0xFF) << 8) | (datos[1] & 0xFF)) + ")" : "el servidor cerró";
                    break;
                } else if (op == 0x9) {
                    marco(0xA, datos);
                } else if (op == 0x1 || op == 0x0) {
                    partes.write(datos);
                    if (fin) {
                        String texto = new String(partes.toByteArray(), StandardCharsets.UTF_8);
                        partes.reset();
                        oyente.mensaje(texto);
                    }
                }
            }
        } catch (java.net.SocketTimeoutException e) {
            motivo = "sin respuesta del servidor";
        } catch (IOException e) {
            if (!cerrado) motivo = e.getMessage() == null ? "se cortó la conexión" : e.getMessage();
        }
        close();
        oyente.cerrado(motivo);
    }

    @Override
    public void close() {
        if (cerrado) return;
        try { marco(0x8, new byte[] {0x03, (byte) 0xE8}); } catch (IOException ignorada) { }
        cerrado = true;
        try { conexion.close(); } catch (IOException ignorada) { }
    }

    boolean abierto() { return !cerrado; }
}
