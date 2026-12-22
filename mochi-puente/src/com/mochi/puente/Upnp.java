package com.mochi.puente;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * 1.8: UPnP mínimo con el parlante (LinkPlay, puerto 49152) para el botón Moment: leer qué suena (GetInfoEx), detenerlo
 * (Stop) y suscribirse a sus avisos (GENA). Con socket directo, porque red.xml no deja HTTP sin cifrar salvo a 127.0.0.1;
 * solo se usa con la IP del parlante encontrada en la casa (mDNS).
 */
final class Upnp {
    static final int PUERTO = 49152;
    private static final String CONTROL = "/upnp/control/rendertransport1", EVENTOS = "/upnp/event/rendertransport1";

    static final class Info {
        String estado = "", medio = "", fuente = "", uri = "", titulo = "", artista = "";
        boolean sonando() { return estado.equals("PLAYING") || estado.equals("TRANSITIONING"); }
        boolean esCast() { return medio.equalsIgnoreCase("CAST") || uri.equalsIgnoreCase("CAST"); }
        JSONObject json() throws Exception {
            return new JSONObject().put("estado", estado).put("medio", medio).put("fuente", fuente).put("uri", uri).put("titulo", titulo).put("artista", artista);
        }
        static Info de(JSONObject o) {
            Info i = new Info();
            if (o == null) return i;
            i.estado = o.optString("estado"); i.medio = o.optString("medio"); i.fuente = o.optString("fuente");
            i.uri = o.optString("uri"); i.titulo = o.optString("titulo"); i.artista = o.optString("artista");
            return i;
        }
    }

    private Upnp() {}

    /** Un pedido HTTP/1.1 simple: devuelve {código, cabeceras+cuerpo}. Timeout de 3 s. */
    private static Object[] http(String ip, String metodo, String ruta, String[] cabeceras, String cuerpo) throws IOException {
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new InetSocketAddress(ip, PUERTO), 3000);
            s.setSoTimeout(3000);
            byte[] datos = cuerpo == null ? new byte[0] : cuerpo.getBytes(StandardCharsets.UTF_8);
            StringBuilder p = new StringBuilder(metodo).append(' ').append(ruta).append(" HTTP/1.1\r\nHost: ").append(ip).append(':').append(PUERTO)
                .append("\r\nConnection: close\r\nContent-Length: ").append(datos.length).append("\r\n");
            for (int i = 0; i + 1 < cabeceras.length; i += 2) p.append(cabeceras[i]).append(": ").append(cabeceras[i + 1]).append("\r\n");
            p.append("\r\n");
            OutputStream o = s.getOutputStream();
            o.write(p.toString().getBytes(StandardCharsets.UTF_8));
            o.write(datos);
            o.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) { b.write(buf, 0, n); if (b.size() > 256 * 1024) break; }
            String r = new String(b.toByteArray(), StandardCharsets.UTF_8);
            int codigo = 0;
            Matcher m = Pattern.compile("^HTTP/1\\.[01] (\\d{3})").matcher(r);
            if (m.find()) codigo = Integer.parseInt(m.group(1));
            return new Object[] {codigo, r};
        }
    }

    private static String soap(String ip, String accion, String args) throws IOException {
        String cuerpo = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
            + "<s:Body><u:" + accion + " xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\"><InstanceID>0</InstanceID>" + args + "</u:" + accion + "></s:Body></s:Envelope>";
        Object[] r = http(ip, "POST", CONTROL, new String[] {"Content-Type", "text/xml; charset=\"utf-8\"",
            "SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#" + accion + "\""}, cuerpo);
        if ((int) r[0] != 200) throw new IOException("El parlante respondió " + r[0] + " a " + accion);
        return (String) r[1];
    }

    private static String campo(String t, String nombre) {
        Matcher m = Pattern.compile("<" + nombre + ">([^<]*)</" + nombre + ">").matcher(t);
        return m.find() ? m.group(1) : "";
    }

    static String desescapar(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }

    static Info infoEx(String ip) throws IOException {
        String t = desescapar(desescapar(soap(ip, "GetInfoEx", "")));
        Info i = new Info();
        i.estado = campo(t, "CurrentTransportState");
        i.medio = campo(t, "PlayMedium");
        i.fuente = campo(t, "TrackSource");
        String u = campo(t, "TrackURI");
        int q = u.indexOf('?');
        i.uri = (q > 0 ? u.substring(0, q) : u);
        if (i.uri.length() > 200) i.uri = i.uri.substring(0, 200);
        i.titulo = campo(t, "dc:title");
        i.artista = campo(t, "upnp:artist");
        return i;
    }

    static void stop(String ip) throws IOException { soap(ip, "Stop", ""); }

    /** Suscribe (o renueva con sid). Devuelve {sid, segundos} o null si el parlante no aceptó. */
    static Object[] suscribir(String ip, String callback, String sid, int segundos) throws IOException {
        String[] h = sid == null
            ? new String[] {"CALLBACK", "<" + callback + ">", "NT", "upnp:event", "TIMEOUT", "Second-" + segundos}
            : new String[] {"SID", sid, "TIMEOUT", "Second-" + segundos};
        Object[] r = http(ip, "SUBSCRIBE", EVENTOS, h, null);
        if ((int) r[0] != 200) return null;
        String t = (String) r[1];
        Matcher m = Pattern.compile("(?im)^SID:\\s*(\\S+)").matcher(t);
        String nuevo = m.find() ? m.group(1) : sid;
        m = Pattern.compile("(?im)^TIMEOUT:\\s*Second-(\\d+)").matcher(t);
        int seg = m.find() ? Integer.parseInt(m.group(1)) : segundos;
        return new Object[] {nuevo, seg};
    }

    static void cancelar(String ip, String sid) {
        try { http(ip, "UNSUBSCRIBE", EVENTOS, new String[] {"SID", sid}, null); } catch (Exception ignorada) { }
    }
}
