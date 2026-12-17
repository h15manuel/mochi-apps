package com.mochi.twitch.tele;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;

import rikka.shizuku.Shizuku;

/**
 * Touchpad: el celular manda gestos por el Wi-Fi de casa (puerto 8769) y la tele mueve un
 * mouse virtual (HID por /dev/uhid, con la herramienta «hid» de Android y la llave de Shizuku).
 * Protocolo por líneas: primero «hola <id> <ts> <firma>», después «m dx dy», «w rueda», «b botón 1|0»,
 * «c botón», «k tecla», «t texto».
 */
final class Touchpad {
    static final int PORT = 8769;
    private static final int[] DESCRIPTOR = {
            // Ratón: ID 1, tres botones, X/Y relativos de 16 bits y rueda.
            0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x01, 0x09, 0x01, 0xA1, 0x00, 0x05, 0x09, 0x19, 0x01,
            0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x03, 0x81, 0x02, 0x75, 0x05, 0x95, 0x01,
            0x81, 0x03, 0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x16, 0x01, 0x80, 0x26, 0xFF, 0x7F, 0x75, 0x10,
            0x95, 0x02, 0x81, 0x06, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x01, 0x81, 0x06,
            0xC0, 0xC0,
            // Teclado: ID 2.
            0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x02, 0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00,
            0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02, 0x75, 0x08, 0x95, 0x01, 0x81, 0x03, 0x19, 0x00,
            0x29, 0x65, 0x15, 0x00, 0x25, 0x65, 0x75, 0x08, 0x95, 0x06, 0x81, 0x00, 0xC0,
            // Multimedia/sistema: ID 3.
            0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, 0x03, 0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00,
            0x2A, 0xFF, 0x03, 0x75, 0x10, 0x95, 0x01, 0x81, 0x00, 0xC0,
    };
    /** Conexiones a la vez (la del celular y una de sobra para reconectar). */
    private static final int MAX_CONN = 2;
    private final AtomicInteger active = new AtomicInteger();
    private final Core core;
    private Process hid;
    private OutputStream hidIn;
    private int buttons;

    Touchpad(Core core) { this.core = core; }

    void start() {
        Thread t = new Thread(() -> {
            while (true) {
                try (ServerSocket server = new ServerSocket(PORT, 4)) {
                    Log.i("TOUCHPAD", "Esperando al celular en el puerto " + PORT);
                    while (true) {
                        final Socket s = server.accept();
                        if (!(s.getInetAddress().isSiteLocalAddress() || s.getInetAddress().isLoopbackAddress())) { s.close(); continue; }
                        // cada conexión en su hilo, como mucho MAX_CONN a la vez: quien no tenga la clave no bloquea al celular
                        if (active.incrementAndGet() > MAX_CONN) { active.decrementAndGet(); s.close(); continue; }
                        Thread c = new Thread(() -> {
                            try { session(s); } finally { active.decrementAndGet(); }
                        }, "touchpad-c");
                        c.setDaemon(true);
                        c.start();
                    }
                } catch (Exception e) {
                    Log.w("TOUCHPAD", "servidor: " + e);
                    Core.sleep(10_000);
                }
            }
        }, "touchpad");
        t.setDaemon(true);
        t.start();
    }

    private void session(Socket s) {
        boolean authed = false;
        try (Socket sock = s) {
            sock.setTcpNoDelay(true);
            InputStream raw = sock.getInputStream();
            OutputStream out = sock.getOutputStream();
            // saludo antes de la firma: máximo 256 bytes y 5 s en total
            String[] hello = String.valueOf(helloLine(sock, raw, System.currentTimeMillis() + 5000)).split(" ");
            long ts;
            try { ts = hello.length == 4 ? Long.parseLong(hello[2]) : 0; } catch (NumberFormatException e) { ts = 0; }
            String key = core.store.secret("mailbox_key");
            // primero la firma y después el id (si no, cualquiera podría llenar la lista de ids usados)
            if (hello.length != 4 || !hello[0].equals("hola") || key.length() < 32
                    || !Lan.same(Lan.hmac(key, ("touch\n" + hello[1] + "\n" + ts).getBytes("UTF-8")), hello[3])
                    || !Lan.fresh(hello[1], ts)) {
                out.write("no\n".getBytes());
                return;
            }
            authed = true;
            sock.setSoTimeout(120_000);
            BufferedReader in = new BufferedReader(new InputStreamReader(raw, "UTF-8"));
            core.device.wake();
            ensureHid();
            out.write("ok\n".getBytes());
            out.flush();
            Log.i("TOUCHPAD", "Celular conectado");
            String line;
            while ((line = in.readLine()) != null) {
                try { handle(line); }
                catch (Exception e) { Log.w("TOUCHPAD", "orden: " + e.getMessage()); closeHid(); ensureHid(); }
            }
        } catch (Exception e) {
            Log.w("TOUCHPAD", "sesión: " + e.getMessage());
        } finally {
            // una conexión sin firma no toca el mouse del celular que sí está conectado
            if (authed) {
                try { release(); } catch (Exception ignored) { }
                Log.i("TOUCHPAD", "Celular desconectado");
            }
        }
    }

    /** Primera línea, byte a byte (sin búfer, para no comerse lo que viene después) con tope de tamaño y de tiempo total. */
    private static String helloLine(Socket sock, InputStream in, long deadline) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        while (true) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) return null;
            sock.setSoTimeout((int) left);
            int c = in.read();
            if (c < 0 || c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 256) return null;
        }
        return b.toString("UTF-8");
    }

    private void handle(String line) throws Exception {
        if (line.isEmpty()) return;
        String[] p = line.split(" ", 3);
        switch (p[0]) {
            case "m": move(Integer.parseInt(p[1]), Integer.parseInt(p[2]), 0); break;
            case "w": move(0, 0, Integer.parseInt(p[1])); break;
            case "b": button(Integer.parseInt(p[1]), p[2].equals("1")); break;
            case "c": { int b = Integer.parseInt(p[1]); button(b, true); button(b, false); break; }
            case "k": key(p[1]); break;
            case "t": text(line.length() > 2 ? line.substring(2) : ""); break;
            case "p": break;   // ping para mantener la conexión
            default: throw new IllegalArgumentException("orden desconocida");
        }
    }

    // ── mouse virtual ───────────────────────────────────────────────────────
    private synchronized void ensureHid() throws Exception {
        if (hid != null) return;
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        hid = (Process) m.invoke(null, new String[]{"hid", "-"}, null, null);
        hidIn = hid.getOutputStream();
        final Process proc = hid;
        new Thread(() -> { try { Net.readAll(proc.getInputStream()); } catch (Exception ignored) { } }, "hid-out").start();
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < DESCRIPTOR.length; i++) d.append(i == 0 ? "" : ",").append(DESCRIPTOR[i]);
        write("{\"id\":1,\"command\":\"register\",\"name\":\"Mochi Touchpad\",\"vid\":6353,\"pid\":20552,\"bus\":\"usb\",\"descriptor\":[" + d
                + "],\"report\":[1,0,0,0,0,0,0]}");
        Core.sleep(600);   // Android tarda un instante en crear el dispositivo
    }

    private synchronized void closeHid() {
        if (hid != null) hid.destroy();
        hid = null;
        hidIn = null;
        buttons = 0;
    }

    private synchronized void write(String json) throws Exception {
        if (hidIn == null) throw new IllegalStateException("sin mouse");
        hidIn.write((json + "\n").getBytes("UTF-8"));
        hidIn.flush();
    }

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

    private void release() throws Exception {
        if (hidIn != null && buttons != 0) { buttons = 0; move(0, 0, 0); }
    }

    private void key(String name) throws Exception {
        int[] kb = null;
        switch (name) {
            case "up": kb = new int[]{0x52}; break; case "down": kb = new int[]{0x51}; break;
            case "left": kb = new int[]{0x50}; break; case "right": kb = new int[]{0x4F}; break;
            case "select": kb = new int[]{0x28}; break; case "backspace": kb = new int[]{0x2A}; break;
        }
        if (kb != null) { report(2, 0, 0, kb[0], 0, 0, 0, 0, 0); report(2, 0, 0, 0, 0, 0, 0, 0, 0); return; }
        int usage;
        switch (name) {
            case "home": usage = 0x223; break; case "back": usage = 0x224; break;
            case "volume_up": usage = 0xE9; break; case "volume_down": usage = 0xEA; break;
            case "play_pause": usage = 0xCD; break; case "mute": usage = 0xE2; break;
            default: throw new IllegalArgumentException("tecla");
        }
        report(3, usage & 0xff, usage >> 8);
        report(3, 0, 0);
    }

    /** Escribe texto en el campo que tenga el foco (ej. buscadores). */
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
            else continue;   // letras con tilde u otros signos: se omiten
            report(2, shift, 0, usage, 0, 0, 0, 0, 0);
            report(2, 0, 0, 0, 0, 0, 0, 0, 0);
        }
    }
}
