package com.mochi.puente;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.7: emisor Chromecast mínimo (protocolo Cast v2) para el módulo Parlante, sin bibliotecas. TLS al puerto del equipo
 * (8009), mensajes con protobuf hecho a mano (CastMessage: 6 campos) y JSON adentro. Una conexión por pedido: al
 * cerrarla el parlante sigue tocando solo (la cola vive en él). Solo se conecta a equipos encontrados por mDNS en la casa.
 */
final class Cast implements AutoCloseable {
    static final String RECEPTOR = "urn:x-cast:com.google.cast.receiver";
    static final String MEDIA = "urn:x-cast:com.google.cast.media";
    private static final String CONEXION = "urn:x-cast:com.google.cast.tp.connection";
    private static final String LATIDO = "urn:x-cast:com.google.cast.tp.heartbeat";
    static final String APP_MEDIA = "CC1AD845";   // Default Media Receiver: baja la URL solo

    private final SSLSocket s;
    private final DataInputStream in;
    private final OutputStream out;
    private int pedido = 1;
    private String transporte;   // transportId de la app abierta (para los mensajes de media)

    private Cast(SSLSocket s) throws IOException {
        this.s = s;
        this.in = new DataInputStream(s.getInputStream());
        this.out = s.getOutputStream();
    }

    static Cast abrir(String host, int puerto) throws Exception {
        // el Chromecast trae un certificado propio (sin cadena pública): se acepta, pero solo para equipos de la casa
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[] {new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) { }
            public void checkServerTrusted(X509Certificate[] c, String a) { }
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }}, null);
        java.net.Socket plano = new java.net.Socket();
        try {
            plano.connect(new InetSocketAddress(host, puerto), 5000);
            SSLSocket ssl = (SSLSocket) ctx.getSocketFactory().createSocket(plano, host, puerto, true);
            ssl.setSoTimeout(12_000);
            ssl.startHandshake();
            Cast c = new Cast(ssl);
            c.enviar("receiver-0", CONEXION, new JSONObject().put("type", "CONNECT"));
            return c;
        } catch (Exception e) {
            try { plano.close(); } catch (IOException ignorada) { }
            throw e;
        }
    }

    // ---------- protobuf CastMessage ----------
    private synchronized void enviar(String destino, String ns, JSONObject json) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        varint(b, (1 << 3)); varint(b, 0);                 // protocol_version = CASTV2_1_0
        texto(b, 2, "sender-0");                            // source_id
        texto(b, 3, destino);                               // destination_id
        texto(b, 4, ns);                                    // namespace
        varint(b, (5 << 3)); varint(b, 0);                  // payload_type = STRING
        texto(b, 6, json.toString());                       // payload_utf8
        byte[] m = b.toByteArray();
        out.write(new byte[] {(byte) (m.length >>> 24), (byte) (m.length >>> 16), (byte) (m.length >>> 8), (byte) m.length});
        out.write(m);
        out.flush();
    }

    private static void texto(ByteArrayOutputStream b, int campo, String v) {
        byte[] d = v.getBytes(StandardCharsets.UTF_8);
        varint(b, (campo << 3) | 2);
        varint(b, d.length);
        b.write(d, 0, d.length);
    }

    private static void varint(ByteArrayOutputStream b, long v) {
        while ((v & ~0x7FL) != 0) { b.write((int) ((v & 0x7F) | 0x80)); v >>>= 7; }
        b.write((int) v);
    }

    /** Lee un mensaje: {ns, origen, json}, hasta el plazo `fin` (ms de reloj). Contesta los PING solo. */
    private Object[] leer(long fin) throws Exception {
        while (true) {
            long queda = fin - System.currentTimeMillis();
            if (queda <= 0) throw new java.net.SocketTimeoutException("El parlante no contestó a tiempo");
            s.setSoTimeout((int) Math.max(200, Math.min(queda, 12_000)));
            int n = in.readInt();
            if (n <= 0 || n > 4 * 1024 * 1024) throw new IOException("Mensaje Cast inválido");
            byte[] m = new byte[n];
            in.readFully(m);
            String origen = null, ns = null, carga = null;
            int i = 0;
            while (i < m.length) {
                long[] r = leerVarint(m, i); int clave = (int) r[0]; i = (int) r[1];
                int campo = clave >>> 3, tipo = clave & 7;
                if (tipo == 0) { i = (int) leerVarint(m, i)[1]; continue; }
                if (tipo != 2) throw new IOException("Mensaje Cast raro");
                long[] l = leerVarint(m, i); int largo = (int) l[0]; i = (int) l[1];
                if (largo < 0 || i + largo > m.length) throw new IOException("Mensaje Cast cortado");
                String v = new String(m, i, largo, StandardCharsets.UTF_8);
                i += largo;
                if (campo == 2) origen = v; else if (campo == 4) ns = v; else if (campo == 6) carga = v;
            }
            if (carga == null) continue;
            JSONObject j;
            try { j = new JSONObject(carga); } catch (Exception e) { continue; }
            if (CONEXION.equals(ns) && "CLOSE".equals(j.optString("type"))) throw new IOException("El parlante cerró la conexión");
            if (LATIDO.equals(ns) && "PING".equals(j.optString("type"))) {
                enviar(origen == null ? "receiver-0" : origen, LATIDO, new JSONObject().put("type", "PONG"));
                continue;
            }
            return new Object[] {ns, origen, j};
        }
    }

    private static long[] leerVarint(byte[] m, int i) throws IOException {
        long v = 0; int corr = 0;
        while (true) {
            if (i >= m.length || corr > 63) throw new IOException("Mensaje Cast cortado");
            int b = m[i++] & 0xFF;
            v |= (long) (b & 0x7F) << corr;
            if ((b & 0x80) == 0) return new long[] {v, i};
            corr += 7;
        }
    }

    /** Manda un pedido y espera la respuesta con el mismo requestId (o un error). */
    JSONObject pedir(String destino, String ns, JSONObject json) throws Exception {
        int id = pedido++;
        json.put("requestId", id);
        enviar(destino, ns, json);
        long fin = System.currentTimeMillis() + 12_000;
        while (true) {
            JSONObject r = (JSONObject) leer(fin)[2];
            if (r.optInt("requestId", -1) != id) continue;
            String t = r.optString("type");
            if (t.equals("INVALID_REQUEST") || t.equals("INVALID_PLAYER_STATE") || t.equals("LOAD_FAILED") || t.equals("LOAD_CANCELLED") || t.equals("LAUNCH_ERROR") || t.equals("ERROR"))
                throw new IllegalStateException("El parlante respondió " + t + (r.has("reason") ? " (" + r.optString("reason") + ")" : ""));
            return r;
        }
    }

    // ---------- receptor (la app abierta y el volumen) ----------
    JSONObject estadoReceptor() throws Exception {
        return pedir("receiver-0", RECEPTOR, new JSONObject().put("type", "GET_STATUS")).optJSONObject("status");
    }

    static JSONObject app(JSONObject estado) {
        JSONArray a = estado == null ? null : estado.optJSONArray("applications");
        return a == null || a.length() == 0 ? null : a.optJSONObject(0);
    }

    /** Deja abierta la app pedida (la abre si hace falta) y se conecta a ella. Devuelve true si la tuvo que abrir. */
    boolean asegurarApp(String appId) throws Exception {
        JSONObject a = app(estadoReceptor());
        boolean abrio = false;
        if (a == null || !appId.equals(a.optString("appId"))) {
            JSONObject r = pedir("receiver-0", RECEPTOR, new JSONObject().put("type", "LAUNCH").put("appId", appId));
            a = app(r.optJSONObject("status"));
            long fin = System.currentTimeMillis() + 15_000;
            while ((a == null || !appId.equals(a.optString("appId"))) && System.currentTimeMillis() < fin) {
                Thread.sleep(500);
                a = app(estadoReceptor());
            }
            if (a == null || !appId.equals(a.optString("appId"))) throw new IllegalStateException("El parlante no abrió el reproductor");
            abrio = true;
        }
        conectar(a.optString("transportId"));
        return abrio;
    }

    /** Se conecta al reproductor de media si es el que está abierto (sin abrir nada). null si hay otra app o ninguna;
     *  si no, el sessionId de esa sesión (para no meter canciones en la cola de otra carga). */
    String conectarReproductor() throws Exception {
        JSONObject a = app(estadoReceptor());
        if (a == null || !APP_MEDIA.equals(a.optString("appId")) || a.optString("transportId").isEmpty()) return null;
        conectar(a.optString("transportId"));
        return a.optString("sessionId");
    }

    private void conectar(String t) throws Exception {
        transporte = t;
        enviar(t, CONEXION, new JSONObject().put("type", "CONNECT"));
    }

    JSONObject receptor(JSONObject json) throws Exception { return pedir("receiver-0", RECEPTOR, json); }

    /** Cierra la app del parlante (para la música). */
    void cerrarApp() throws Exception {
        JSONObject a = app(estadoReceptor());
        if (a != null) receptor(new JSONObject().put("type", "STOP").put("sessionId", a.optString("sessionId")));
    }

    // ---------- media (cola, controles) ----------
    JSONObject media(JSONObject json) throws Exception {
        if (transporte == null) throw new IllegalStateException("No hay reproductor abierto en el parlante");
        return pedir(transporte, MEDIA, json);
    }

    /** El estado de la reproducción (primer elemento de status), o null si no hay nada cargado. */
    JSONObject estadoMedia() throws Exception {
        JSONArray st = media(new JSONObject().put("type", "GET_STATUS")).optJSONArray("status");
        return st == null || st.length() == 0 ? null : st.optJSONObject(0);
    }

    @Override public void close() { try { s.close(); } catch (IOException ignorada) { } }
}
