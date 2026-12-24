package com.mochi.twitch;

import java.security.KeyPair;

/**
 * Otra tele manejada directo por ADB desde el celular (sin Mochi Hija): botones del control y touchpad.
 * Entiende las mismas líneas que el touchpad de la Hija («m dx dy», «w n», «b botón 1|0», «c botón»,
 * «k tecla», «t texto», «p») y las convierte en un mouse y un teclado virtuales con la herramienta
 * «hid» de Android. Si esa tele no la tiene, las teclas van con «input keyevent» (más lento).
 */
final class AdbTv {
    /** Igual que en Touchpad.java de la Hija: mouse (1), teclado (2) y teclas multimedia (3). */
    private static final int[] DESCRIPTOR = {
            0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x01, 0x09, 0x01, 0xA1, 0x00, 0x05, 0x09, 0x19, 0x01,
            0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x03, 0x81, 0x02, 0x75, 0x05, 0x95, 0x01,
            0x81, 0x03, 0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x16, 0x01, 0x80, 0x26, 0xFF, 0x7F, 0x75, 0x10,
            0x95, 0x02, 0x81, 0x06, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x01, 0x81, 0x06,
            0xC0, 0xC0,
            0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x02, 0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00,
            0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02, 0x75, 0x08, 0x95, 0x01, 0x81, 0x03, 0x19, 0x00,
            0x29, 0x65, 0x15, 0x00, 0x25, 0x65, 0x75, 0x08, 0x95, 0x06, 0x81, 0x00, 0xC0,
            0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, 0x03, 0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00,
            0x2A, 0xFF, 0x03, 0x75, 0x10, 0x95, 0x01, 0x81, 0x00, 0xC0,
    };

    final String host;
    final int port;
    private final KeyPair keys;
    private Adb.Conn conn;
    private Adb.Stream hid;
    private boolean noHid;        // esta tele no tiene «hid»: solo teclas con input
    private boolean withBus = true;
    private int buttons;

    AdbTv(String host, int port, KeyPair keys) { this.host = host; this.port = port; this.keys = keys; }

    /** Nombre que usa la tele para la llave de este celular (aparece en su lista de equipos permitidos). */
    static final String KEY_NAME = "mochi@MochiTV";

    synchronized Adb.Conn conn(int authSeconds, Adb.AuthWait onWait) throws Exception {
        if (conn != null && !conn.closed) return conn;
        closeHid();
        conn = Adb.Conn.open(host, port, keys, KEY_NAME, authSeconds, onWait);
        return conn;
    }

    private Adb.Conn conn() throws Exception { return conn(15, null); }

    /** Nombre del aparato según lo que anuncia al conectar («ro.product.model=…»). */
    synchronized String model() {
        String b = conn == null ? "" : conn.banner;
        int i = b.indexOf("::");
        for (String part : (i >= 0 ? b.substring(i + 2) : b).split(";")) {
            if (part.startsWith("ro.product.model=")) return part.substring(17).trim();
        }
        return "";
    }

    synchronized void close() {
        closeHid();
        if (conn != null) conn.close();
        conn = null;
    }

    // ── líneas del control / touchpad ─────────────────────────────────────────
    synchronized void send(String line) throws Exception {
        if (line.isEmpty()) return;
        String[] p = line.split(" ", 3);
        if (p[0].equals("p")) { conn(); if (!noHid) ensureHid(); return; }
        if (p[0].equals("k") && (noHid || !ensureHidQuiet())) { keyevent(p[1]); return; }
        if (p[0].equals("t") && (noHid || !ensureHidQuiet())) { inputText(line.length() > 2 ? line.substring(2) : ""); return; }
        ensureHid();
        try {
            handle(p, line);
        } catch (Exception e) {
            closeHid();   // la próxima línea vuelve a crear el mouse
            throw e;
        }
    }

    private void handle(String[] p, String line) throws Exception {
        switch (p[0]) {
            case "m": move(Integer.parseInt(p[1]), Integer.parseInt(p[2]), 0); break;
            case "w": move(0, 0, Integer.parseInt(p[1])); break;
            case "b": button(Integer.parseInt(p[1]), p[2].equals("1")); break;
            case "c": { int b = Integer.parseInt(p[1]); button(b, true); button(b, false); break; }
            case "k": key(p[1]); break;
            case "t": text(line.length() > 2 ? line.substring(2) : ""); break;
            default: throw new IllegalArgumentException("orden desconocida");
        }
    }

    // ── mouse y teclado virtuales ─────────────────────────────────────────────
    private boolean ensureHidQuiet() {
        try { ensureHid(); return true; } catch (Exception e) { return false; }
    }

    private void ensureHid() throws Exception {
        if (hid != null && hid.alive()) return;
        if (noHid) throw new Exception("Esta tele no permite el touchpad (no tiene la herramienta «hid»). Los botones del control sí funcionan.");
        Adb.Conn c = conn();
        for (int attempt = 0; attempt < 2; attempt++) {
            hid = c.stream("exec:hid -");
            StringBuilder d = new StringBuilder();
            for (int i = 0; i < DESCRIPTOR.length; i++) d.append(i == 0 ? "" : ",").append(DESCRIPTOR[i]);
            try {
                write("{\"id\":1,\"command\":\"register\",\"name\":\"Mochi Touchpad\",\"vid\":6353,\"pid\":20552,"
                        + (withBus ? "\"bus\":\"usb\"," : "") + "\"descriptor\":[" + d + "],\"report\":[1,0,0,0,0,0,0]}");
                Thread.sleep(700);   // Android tarda un instante en crear el dispositivo
            } catch (java.io.IOException e) { /* «hid» se cerró enseguida: se ve abajo */ }
            if (hid.alive()) { buttons = 0; return; }
            if (c.closed) { hid = null; throw new Exception("Se cortó la conexión con la tele"); }
            if (withBus) { withBus = false; continue; }   // Android viejo: no conoce «bus»
        }
        hid = null;
        noHid = true;
        throw new Exception("Esta tele no permite el touchpad (no tiene la herramienta «hid»). Los botones del control sí funcionan.");
    }

    private void closeHid() {
        if (hid != null) hid.close();
        hid = null;
        buttons = 0;
    }

    private void write(String json) throws Exception { hid.write((json + "\n").getBytes("UTF-8")); }

    private void report(int... bytes) throws Exception {
        StringBuilder sb = new StringBuilder("{\"id\":1,\"command\":\"report\",\"report\":[");
        for (int i = 0; i < bytes.length; i++) sb.append(i == 0 ? "" : ",").append(bytes[i] & 0xff);
        write(sb.append("]}").toString());
    }

    private static int clamp(int v, int lim) { return Math.max(-lim, Math.min(lim, v)); }

    private void move(int dx, int dy, int wheel) throws Exception {
        dx = clamp(dx, 32767);
        dy = clamp(dy, 32767);
        wheel = clamp(wheel, 127);
        report(1, buttons, dx, dx >> 8, dy, dy >> 8, wheel);
    }

    private void button(int b, boolean down) throws Exception {
        if (b != 1 && b != 2 && b != 4) throw new IllegalArgumentException("botón");
        buttons = down ? (buttons | b) : (buttons & ~b);
        move(0, 0, 0);
    }

    private void key(String name) throws Exception {
        int kb = -1;
        switch (name) {
            case "up": kb = 0x52; break; case "down": kb = 0x51; break;
            case "left": kb = 0x50; break; case "right": kb = 0x4F; break;
            case "select": kb = 0x28; break; case "backspace": kb = 0x2A; break;
        }
        if (kb >= 0) { report(2, 0, 0, kb, 0, 0, 0, 0, 0); report(2, 0, 0, 0, 0, 0, 0, 0, 0); return; }
        int usage;
        switch (name) {
            case "home": usage = 0x223; break; case "back": usage = 0x224; break;
            case "volume_up": usage = 0xE9; break; case "volume_down": usage = 0xEA; break;
            case "play_pause": usage = 0xCD; break; case "mute": usage = 0xE2; break;
            case "media_next": usage = 0xB5; break; case "media_previous": usage = 0xB6; break;
            default: throw new IllegalArgumentException("tecla");
        }
        report(3, usage & 0xff, usage >> 8);
        report(3, 0, 0);
    }

    private void text(String t) throws Exception {
        if (t.length() > 200) t = t.substring(0, 200);
        String plain = "1234567890-=[]\\;'`,./", shifted = "!@#$%^&*()_+{}|:\"~<>?";
        int[] usages = {30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 45, 46, 47, 48, 49, 51, 52, 53, 54, 55, 56};
        for (char ch : t.toCharArray()) {
            int usage, shift = 0;
            char lo = Character.toLowerCase(ch);
            if (lo >= 'a' && lo <= 'z') { usage = lo - 'a' + 4; shift = Character.isUpperCase(ch) ? 2 : 0; }
            else if (plain.indexOf(ch) >= 0) usage = usages[plain.indexOf(ch)];
            else if (shifted.indexOf(ch) >= 0) { usage = usages[shifted.indexOf(ch)]; shift = 2; }
            else if (ch == ' ') usage = 0x2C;
            else if (ch == '\n') usage = 0x28;
            else continue;
            report(2, shift, 0, usage, 0, 0, 0, 0, 0);
            report(2, 0, 0, 0, 0, 0, 0, 0, 0);
        }
    }

    // ── respaldo sin «hid» ────────────────────────────────────────────────────
    private void keyevent(String name) throws Exception {
        int code;
        switch (name) {
            case "up": code = 19; break; case "down": code = 20; break; case "left": code = 21; break; case "right": code = 22; break;
            case "select": code = 23; break; case "back": code = 4; break; case "home": code = 3; break;
            case "play_pause": code = 85; break; case "volume_up": code = 24; break; case "volume_down": code = 25; break;
            case "media_next": code = 87; break; case "media_previous": code = 88; break;
            case "mute": code = 164; break; case "backspace": code = 67; break;
            default: throw new IllegalArgumentException("tecla");
        }
        conn().exec("input keyevent " + code, 8);
    }

    private void inputText(String t) throws Exception {
        String clean = t.replaceAll("[^A-Za-z0-9 .,@_-]", "");
        if (clean.isEmpty()) return;
        conn().exec("input text '" + clean.replace(" ", "%s") + "'", 8);
    }
}
