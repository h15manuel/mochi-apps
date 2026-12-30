package com.mochi.pavlok;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Archivo de alarma que vive dentro de la Pavlok 3 (lo que usa la app oficial, «Single 1»).
 * Formato TLV: etiqueta ASCII de 2 letras + largo (2 B, little endian) + valor.
 *   AH [crc16 2B] { AP nombreArchivo, HA { AN nombre, TM [00 min hora ff] BCD, WD días, WI intervalo s,
 *                   SN posponer, AO activa, MH{MC vibrar 5B}, PH{PC pitido 5B}, ZH{ZC zap 2B}, ID id } }
 * CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF) sobre el archivo entero con el campo del CRC en cero.
 */
public class Archivo {
    static int crc16(byte[] d) {
        int c = 0xffff;
        for (byte b : d) {
            c ^= (b & 255) << 8;
            for (int i = 0; i < 8; i++) c = (c & 0x8000) != 0 ? ((c << 1) ^ 0x1021) & 0xffff : (c << 1) & 0xffff;
        }
        return c;
    }

    static void tlv(ByteArrayOutputStream o, String tag, byte[] v) {
        o.write(tag.charAt(0)); o.write(tag.charAt(1));
        o.write(v.length & 255); o.write((v.length >> 8) & 255);
        o.write(v, 0, v.length);
    }
    static byte[] b(int... x) { byte[] r = new byte[x.length]; for (int i = 0; i < x.length; i++) r[i] = (byte) x[i]; return r; }
    static int bcd(int v) { return ((v / 10) << 4) | (v % 10); }
    static int deBcd(int v) { return ((v >> 4) & 15) * 10 + (v & 15); }

    /** Datos de una alarma de la pulsera. */
    static class Alarma {
        String archivo = "Single 1", nombre = "alarm";
        int hora = 7, minuto = 0, diasTm = 0xff, dias = 0x1e, intervalo = 30, id = 1;
        int sn = 1, ao = 1;   // SN y AO: en alarmas simples valen 1; con «garantías» cambian (pendiente de descifrar)
        byte[] vibrar = b(0x85, 0x0c, 100, 0xfa, 0xfa), pitido = b(0x85, 0x0c, 100, 0xfa, 0xfa), zap = b(0x82, 70);
        Map<String, byte[]> otros = new LinkedHashMap<>(); // etiquetas desconocidas, se conservan tal cual

        String texto() {
            return String.format("«%s» %02d:%02d tm4=%02x wd=%02x int=%ds sn=%02x ao=%02x vib=%s pit=%s zap=%s id=%d%s",
                nombre, hora, minuto, diasTm, dias, intervalo, sn, ao, Pulsera.hex(vibrar), Pulsera.hex(pitido),
                zap == null ? "-" : Pulsera.hex(zap), id, otros.isEmpty() ? "" : " otros=" + otros.keySet());
        }
    }

    /** Un bloque HA (una alarma). */
    static byte[] bloque(Alarma a) {
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream();
        tlv(cuerpo, "AN", a.nombre.getBytes(StandardCharsets.UTF_8));
        tlv(cuerpo, "TM", b(0, bcd(a.minuto), bcd(a.hora), a.diasTm));
        tlv(cuerpo, "WD", b(a.dias));
        tlv(cuerpo, "WI", b(a.intervalo & 255, (a.intervalo >> 8) & 255));
        tlv(cuerpo, "SN", b(a.sn));
        tlv(cuerpo, "AO", b(a.ao));
        for (Map.Entry<String, byte[]> e : a.otros.entrySet()) tlv(cuerpo, e.getKey(), e.getValue());
        ByteArrayOutputStream t = new ByteArrayOutputStream();
        tlv(t, "MC", a.vibrar); tlv(cuerpo, "MH", t.toByteArray());
        t = new ByteArrayOutputStream(); tlv(t, "PC", a.pitido); tlv(cuerpo, "PH", t.toByteArray());
        if (a.zap != null) { t = new ByteArrayOutputStream(); tlv(t, "ZC", a.zap); tlv(cuerpo, "ZH", t.toByteArray()); }
        tlv(cuerpo, "ID", b(a.id & 255, (a.id >> 8) & 255));
        ByteArrayOutputStream ha = new ByteArrayOutputStream();
        tlv(ha, "HA", cuerpo.toByteArray());
        return ha.toByteArray();
    }

    static byte[] construir(Alarma a) { java.util.List<Alarma> l = new java.util.ArrayList<>(); l.add(a); return construir(a.archivo, l); }

    /** Archivo completo: AH + CRC, AP nombre y un bloque HA por alarma. */
    static byte[] construir(String archivo, java.util.List<Alarma> alarmas) {
        ByteArrayOutputStream resto = new ByteArrayOutputStream();
        tlv(resto, "AP", archivo.getBytes(StandardCharsets.UTF_8));
        for (Alarma a : alarmas) { byte[] x = bloque(a); resto.write(x, 0, x.length); }
        byte[] r = resto.toByteArray();
        int largo = 2 + r.length;
        byte[] f = new byte[4 + largo];
        f[0] = 'A'; f[1] = 'H'; f[2] = (byte) largo; f[3] = (byte) (largo >> 8);
        System.arraycopy(r, 0, f, 6, r.length);
        int c = crc16(f);           // con el campo del CRC en cero
        f[4] = (byte) c; f[5] = (byte) (c >> 8);
        return f;
    }

    /** Largo total esperado según la cabecera AH, o -1 si aún no hay 4 bytes. */
    static int largoTotal(byte[] f) { return f.length < 4 ? -1 : 4 + ((f[2] & 255) | ((f[3] & 255) << 8)); }

    static boolean crcOk(byte[] f) {
        byte[] g = f.clone(); g[4] = 0; g[5] = 0;
        int c = crc16(g);
        return (f[4] & 255) == (c & 255) && (f[5] & 255) == ((c >> 8) & 255);
    }

    static Alarma leer(byte[] f) { java.util.List<Alarma> l = leerTodas(f); return l.isEmpty() ? new Alarma() : l.get(0); }

    /** Todas las alarmas del archivo, en orden. */
    static java.util.List<Alarma> leerTodas(byte[] f) {
        java.util.List<Alarma> lista = new java.util.ArrayList<>();
        String archivo = "Single 1";
        Alarma a = null;
        int i = 6;
        while (i + 4 <= f.length) {
            String tag = "" + (char) f[i] + (char) f[i + 1];
            int n = (f[i + 2] & 255) | ((f[i + 3] & 255) << 8);
            if (tag.equals("HA")) { a = new Alarma(); a.archivo = archivo; a.zap = null; lista.add(a); i += 4; continue; }
            if (tag.equals("MH") || tag.equals("PH") || tag.equals("ZH")) { i += 4; continue; }
            byte[] v = new byte[Math.max(0, Math.min(n, f.length - i - 4))];
            System.arraycopy(f, i + 4, v, 0, v.length);
            if (tag.equals("AP")) archivo = new String(v, StandardCharsets.UTF_8);
            else if (a != null && v.length > 0) switch (tag) {
                case "AN": a.nombre = new String(v, StandardCharsets.UTF_8); break;
                case "TM": a.minuto = deBcd(v[1] & 255); a.hora = deBcd(v[2] & 255); if (v.length > 3) a.diasTm = v[3] & 255; break;
                case "WD": a.dias = v[0] & 255; break;
                case "WI": a.intervalo = (v[0] & 255) | ((v.length > 1 ? v[1] & 255 : 0) << 8); break;
                case "SN": a.sn = v[0] & 255; break;
                case "AO": a.ao = v[0] & 255; break;
                case "MC": a.vibrar = v; break;
                case "PC": a.pitido = v; break;
                case "ZC": a.zap = v; break;
                case "ID": a.id = (v[0] & 255) | ((v.length > 1 ? v[1] & 255 : 0) << 8); break;
                default: a.otros.put(tag, v);
            }
            i += 4 + n;
        }
        return lista;
    }

    /** Reloj de la pulsera (1005): seg min hora día díaSemana mes año (BCD) + zona en cuartos de hora. */
    static byte[] reloj() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int dow = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 + 1; // lunes = 1
        int tz = (c.get(java.util.Calendar.ZONE_OFFSET) + c.get(java.util.Calendar.DST_OFFSET)) / (15 * 60000);
        return b(bcd(c.get(java.util.Calendar.SECOND)), bcd(c.get(java.util.Calendar.MINUTE)), bcd(c.get(java.util.Calendar.HOUR_OF_DAY)),
            bcd(c.get(java.util.Calendar.DAY_OF_MONTH)), dow, bcd(c.get(java.util.Calendar.MONTH) + 1), bcd(c.get(java.util.Calendar.YEAR) % 100), tz & 255);
    }
}
