package com.mochi.puente;

import android.content.Context;
import android.net.wifi.WifiManager;
import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.7: encuentra los equipos Chromecast de la casa (el parlante JBL, las teles, los grupos) por mDNS, por su NOMBRE:
 * la IP del parlante cambia cada vez que se apaga. Pregunta por _googlecast._tcp y lee de la respuesta el nombre (fn),
 * el modelo (md), el puerto (SRV) y la IP (A). Solo red local.
 */
final class Descubre {
    static final class Equipo {
        final String nombre, modelo, ip;
        final int puerto;
        final boolean video;   // 1.7.4: tiene salida de video (una tele): el módulo Parlante no la toca
        Equipo(String nombre, String modelo, String ip, int puerto, boolean video) { this.nombre = nombre; this.modelo = modelo; this.ip = ip; this.puerto = puerto; this.video = video; }
    }

    private Descubre() {}

    /** Busca durante `ms`; si se da `nombre`, termina apenas lo encuentra. */
    static List<Equipo> buscar(Context c, int ms, String nombre) throws Exception {
        WifiManager wm = c.getApplicationContext().getSystemService(WifiManager.class);
        WifiManager.MulticastLock lock = wm.createMulticastLock("mochi-puente-parlante");
        lock.setReferenceCounted(false);
        lock.acquire();
        Map<String, String[]> instancias = new HashMap<>();   // instancia → {fn, md, objetivo, puerto, ca}
        Map<String, String> ips = new HashMap<>();            // host.local → ip
        Map<String, String> origen = new HashMap<>();         // instancia → ip de quien respondió (respaldo)
        try (MulticastSocket s = new MulticastSocket()) {
            s.setSoTimeout(400);
            s.setTimeToLive(255);
            byte[] q = consulta("_googlecast._tcp.local");
            InetAddress grupo = InetAddress.getByName("224.0.0.251");
            long fin = System.currentTimeMillis() + ms;
            int envios = 0;
            byte[] buf = new byte[9000];
            while (System.currentTimeMillis() < fin) {
                if (envios < 3 && System.currentTimeMillis() > fin - ms + envios * 700L) { s.send(new DatagramPacket(q, q.length, grupo, 5353)); envios++; }
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try { s.receive(p); } catch (SocketTimeoutException e) { continue; }
                try { leer(p.getData(), p.getLength(), p.getAddress().getHostAddress(), instancias, ips, origen); } catch (Exception ignorada) { }
                if (nombre != null && !armar(instancias, ips, origen, nombre).isEmpty()) break;   // ya está: no esperar más
            }
        } finally { lock.release(); }
        return armar(instancias, ips, origen, null);
    }

    private static List<Equipo> armar(Map<String, String[]> instancias, Map<String, String> ips, Map<String, String> origen, String solo) {
        List<Equipo> out = new ArrayList<>();
        for (Map.Entry<String, String[]> e : instancias.entrySet()) {
            String[] v = e.getValue();
            if (v[0] == null) continue;
            String ip = v[2] != null ? ips.get(v[2].toLowerCase(java.util.Locale.ROOT)) : null;
            if (ip == null) ip = origen.get(e.getKey());
            if (solo != null && !v[0].equalsIgnoreCase(solo.trim())) continue;
            int puerto = v[3] == null ? 8009 : Integer.parseInt(v[3]);
            // solo equipos de la casa (una respuesta falsa no puede mandarnos a una IP de internet)
            // «ca» es la máscara de capacidades de Cast: el bit 1 es salida de video (teles, Chromecast con pantalla)
            boolean video = true;
            try { video = v[4] == null || (Long.parseLong(v[4]) & 1) != 0; } catch (Exception ignorada) { }
            if (ip != null && casa(ip)) out.add(new Equipo(v[0], v[1] == null ? "" : v[1], ip, puerto, video));
        }
        return out;
    }

    /** El equipo con ese nombre exacto (sin mayúsculas). null si no está en la red. */
    static Equipo porNombre(Context c, String nombre) throws Exception {
        for (Equipo e : buscar(c, 3000, nombre)) if (e.nombre.equalsIgnoreCase(nombre.trim())) return e;
        return null;
    }

    private static boolean casa(String ip) {
        try { InetAddress a = InetAddress.getByName(ip); return a.isSiteLocalAddress() || a.isLinkLocalAddress(); }
        catch (Exception e) { return false; }
    }

    // ---------- DNS mínimo ----------
    private static byte[] consulta(String nombre) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0); b.write(0); b.write(0); b.write(0);   // id, flags
        b.write(0); b.write(1); b.write(0); b.write(0); b.write(0); b.write(0); b.write(0); b.write(0);   // 1 pregunta
        for (String parte : nombre.split("\\.")) { byte[] d = parte.getBytes(StandardCharsets.UTF_8); b.write(d.length); b.write(d, 0, d.length); }
        b.write(0);
        b.write(0); b.write(12);   // PTR
        b.write(0); b.write(1);    // IN
        return b.toByteArray();
    }

    private static void leer(byte[] m, int n, String desde, Map<String, String[]> inst, Map<String, String> ips, Map<String, String> origen) {
        int qd = u16(m, 4), total = u16(m, 6) + u16(m, 8) + u16(m, 10);
        int[] pos = {12};
        for (int i = 0; i < qd; i++) { nombre(m, n, pos); pos[0] += 4; }
        for (int i = 0; i < total && pos[0] < n; i++) {
            String dueno = nombre(m, n, pos);
            int tipo = u16(m, pos[0]), largo = u16(m, pos[0] + 8);
            int datos = pos[0] + 10;
            if (datos + largo > n) return;
            String clave = dueno.toLowerCase(java.util.Locale.ROOT);
            if (tipo == 12) {   // PTR → la instancia
                int[] p = {datos};
                String in = nombre(m, n, p);
                if (in.toLowerCase(java.util.Locale.ROOT).endsWith("_googlecast._tcp.local")) { inst.putIfAbsent(in.toLowerCase(java.util.Locale.ROOT), new String[5]); origen.put(in.toLowerCase(java.util.Locale.ROOT), desde); }
            } else if (tipo == 16 && clave.endsWith("_googlecast._tcp.local")) {   // TXT
                String[] v = inst.computeIfAbsent(clave, k -> new String[5]);
                origen.putIfAbsent(clave, desde);
                int i2 = datos;
                while (i2 < datos + largo) {
                    int l = m[i2] & 0xFF;
                    if (i2 + 1 + l > datos + largo) break;
                    String t = new String(m, i2 + 1, l, StandardCharsets.UTF_8);
                    if (t.startsWith("fn=")) v[0] = t.substring(3);
                    else if (t.startsWith("md=")) v[1] = t.substring(3);
                    else if (t.startsWith("ca=")) v[4] = t.substring(3);
                    i2 += 1 + l;
                }
            } else if (tipo == 33 && clave.endsWith("_googlecast._tcp.local")) {   // SRV → puerto y host
                String[] v = inst.computeIfAbsent(clave, k -> new String[5]);
                v[3] = String.valueOf(u16(m, datos + 4));
                int[] p = {datos + 6};
                v[2] = nombre(m, n, p);
            } else if (tipo == 1 && largo == 4) {   // A
                ips.put(clave, (m[datos] & 0xFF) + "." + (m[datos + 1] & 0xFF) + "." + (m[datos + 2] & 0xFF) + "." + (m[datos + 3] & 0xFF));
            }
            pos[0] = datos + largo;
        }
    }

    private static int u16(byte[] m, int i) { return ((m[i] & 0xFF) << 8) | (m[i + 1] & 0xFF); }

    /** Lee un nombre DNS (con punteros de compresión). Avanza pos. */
    private static String nombre(byte[] m, int n, int[] pos) {
        StringBuilder b = new StringBuilder();
        int i = pos[0], saltos = 0;
        boolean salto = false;
        while (i < n) {
            int l = m[i] & 0xFF;
            if (l == 0) { i++; break; }
            if ((l & 0xC0) == 0xC0) {
                if (!salto) pos[0] = i + 2;
                salto = true;
                i = ((l & 0x3F) << 8) | (m[i + 1] & 0xFF);
                if (++saltos > 20) break;
                continue;
            }
            if (b.length() > 0) b.append('.');
            b.append(new String(m, i + 1, Math.min(l, n - i - 1), StandardCharsets.UTF_8));
            i += 1 + l;
        }
        if (!salto) pos[0] = i;
        return b.toString();
    }
}
