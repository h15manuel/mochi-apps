package com.mochi.twitch.tele;

import android.content.pm.PackageManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/**
 * Órdenes de Android con permisos de ADB (la «llave»). Dos caminos, se elige solo:
 *  - Shizuku, como siempre (Chromecast, TV-Box: ADB de puerto dinámico).
 *  - 3.2: ADB local en puerto fijo (AdbLocal), para teles como la TCL que tienen «adb tcpip» en el 5555: no necesita Shizuku.
 *  - 3.3: el núcleo propio (Nucleo), lanzado una vez con cualquiera de las dos llaves: reemplaza a Shizuku.
 * Orden: núcleo, Shizuku, ADB local.
 * Cada orden es un proceso «sh -c» propio: sin sesión compartida, nada se mezcla.
 */
final class Shell {
    static final class Result {
        final int code;
        final byte[] out;
        final int len;   // bytes válidos de «out» (con runBig, «out» puede ser más grande)
        Result(int code, byte[] out) { this(code, out, out.length); }
        Result(int code, byte[] out, int len) { this.code = code; this.out = out; this.len = len; }
        String text() { try { return new String(out, "UTF-8").trim(); } catch (Exception e) { return ""; } }
        boolean ok() { return code == 0; }
    }

    private static Method newProcess;
    static volatile long lastLatencyMs = -1;

    static boolean shizukuReady() {
        try {
            return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** ¿Hay llave? Shizuku o, si no, ADB local en puerto fijo (si no está conectado, intenta conectarse en otro hilo). */
    static boolean ready() { return NucleoClient.alive() || shizukuReady() || AdbLocal.ready(); }

    /** 3.3: hay proceso de shell propio (núcleo) o, mientras dure la transición, Shizuku. */
    private static boolean procReady() { return NucleoClient.alive() || shizukuReady(); }

    /** "shizuku", "adb" (puerto fijo) o "" si no hay llave. */
    static String mode() { return NucleoClient.alive() ? "nucleo" : shizukuReady() ? "shizuku" : AdbLocal.alive() ? "adb" : ""; }

    /** Nombre de la llave para avisos y estado. */
    static String modeText() {
        String m = mode();
        return m.equals("nucleo") ? "núcleo propio" : m.equals("shizuku") ? "Shizuku" : m.equals("adb") ? "ADB fijo (puerto " + AdbLocal.port + ")" : "sin llave";
    }

    private static synchronized Method method() throws Exception {
        if (newProcess == null) {
            newProcess = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            newProcess.setAccessible(true);
        }
        return newProcess;
    }

    /**
     * Proceso con permisos de shell que queda abierto (touchpad, getevent): núcleo propio o Shizuku.
     * El ADB de puerto fijo no sirve para esto (no da un Process); quien llama debe revisar procReady/ready.
     */
    static Process newProcess(String[] argv) throws Exception {
        if (NucleoClient.alive()) {
            try { return NucleoClient.exec(argv); }
            catch (Exception e) { if (!shizukuReady()) throw e; Log.w("SHELL", "núcleo: " + e.getClass().getSimpleName()); }
        }
        return (Process) method().invoke(null, argv, null, null);
    }

    static Result run(String command, int timeoutSec) { return run(command, timeoutSec, null); }

    /** Igual que run, pero manda el archivo por la entrada estándar (p. ej. «pm install -S tamaño»). */
    static Result run(String command, int timeoutSec, java.io.File input) { return run(command, timeoutSec, input, 0); }

    /**
     * Para salidas grandes (la captura cruda pesa ~8 MB): reserva el espacio de una vez y devuelve el arreglo
     * interno sin copiarlo. Usar result.len, no out.length.
     */
    static Result runBig(String command, int timeoutSec, int sizeHint) { return run(command, timeoutSec, null, Math.max(sizeHint, 65536)); }

    /** Deja ver el arreglo interno: evita copiar megas en un aparato con poca RAM. */
    private static final class Buf extends ByteArrayOutputStream {
        Buf(int n) { super(n); }
        byte[] data() { return buf; }
    }

    private static Result run(String command, int timeoutSec, java.io.File input, int big) {
        if (!procReady()) {
            if (!AdbLocal.ready()) return new Result(255, "La tele todavía no puede ejecutar órdenes".getBytes());
            long t0 = System.currentTimeMillis();
            Result r = AdbLocal.run(command, timeoutSec, input, big);
            if (r.code != 255) lastLatencyMs = System.currentTimeMillis() - t0;
            return r;
        }
        long started = System.currentTimeMillis();
        Process p = null;
        try {
            p = newProcess(new String[]{"sh", "-c", command});
            final Process proc = p;
            if (input == null) p.getOutputStream().close();
            else new Thread(() -> {
                try (java.io.OutputStream o = proc.getOutputStream(); java.io.FileInputStream f = new java.io.FileInputStream(input)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = f.read(buf)) > 0) o.write(buf, 0, n);
                } catch (Exception e) { Log.w("SHELL", "entrada: " + e); }
            }, "sh-in").start();
            final Buf out = new Buf(big > 0 ? big : 32);
            Thread reader = new Thread(() -> copy(proc.getInputStream(), out), "sh-out");
            Thread errReader = new Thread(() -> copy(proc.getErrorStream(), new ByteArrayOutputStream()), "sh-err");
            reader.start();
            errReader.start();
            // El proceso remoto de Shizuku no admite waitFor(tiempo): se espera en otro hilo.
            final int[] code = {-1};
            Thread waiter = new Thread(() -> { try { code[0] = proc.waitFor(); } catch (Exception ignored) { } }, "sh-wait");
            waiter.start();
            waiter.join(timeoutSec * 1000L);
            if (waiter.isAlive()) {
                p.destroy();
                return new Result(124, "Tiempo de espera agotado".getBytes());
            }
            // 3.6: se espera a que llegue TODA la salida (hasta el tope de la orden), no solo 5 s: en una tele lenta
            // (TCL) la captura seguía llegando cuando ya se devolvía y quedaba cortada («La captura llegó dañada»).
            reader.join(Math.max(5000, timeoutSec * 1000L - (System.currentTimeMillis() - started)));
            lastLatencyMs = System.currentTimeMillis() - started;
            if (big > 0) synchronized (out) { return new Result(code[0], out.data(), out.size()); }
            return new Result(code[0], out.toByteArray());
        } catch (Throwable t) {
            if (p != null) p.destroy();
            // 3.3: si el núcleo no pudo lanzar la orden, en teles con ADB fijo se sigue por ahí, como en la 3.2
            if (p == null && AdbLocal.ready()) {
                Log.w("SHELL", "núcleo sin respuesta, sigo por ADB fijo: " + t.getClass().getSimpleName());
                return AdbLocal.run(command, timeoutSec, input, big);
            }
            Log.w("SHELL", command.split(" ")[0] + ": " + t);
            return new Result(255, ((NucleoClient.alive() ? "Núcleo: " : "Shizuku: ") + t.getClass().getSimpleName()).getBytes());
        }
    }

    static Result run(String command) { return run(command, 15); }

    interface Lines { /** false = cortar. */ boolean line(String l); }

    /**
     * Proceso que queda abierto y entrega su salida línea por línea (p. ej. `getevent`). Vuelve cuando el proceso
     * termina o cuando el receptor devuelve false. Sin límite de tiempo: usar solo en un hilo propio.
     */
    static void stream(String command, Lines sink) throws Exception {
        if (!procReady()) {
            if (AdbLocal.ready()) AdbLocal.stream(command, sink);
            return;
        }
        Process p;
        try { p = newProcess(new String[]{"sh", "-c", command}); }
        catch (Exception e) {
            if (!AdbLocal.ready()) throw e;
            AdbLocal.stream(command, sink);   // 3.3: núcleo sin respuesta, sigue por ADB fijo
            return;
        }
        try {
            p.getOutputStream().close();
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), "UTF-8"), 512);
            String l;
            while ((l = r.readLine()) != null) if (!sink.line(l)) break;
        } finally {
            try { p.destroy(); } catch (Throwable ignored) { }
        }
    }

    private static void copy(InputStream in, ByteArrayOutputStream out) {
        byte[] buf = new byte[65536];
        int n;
        try {
            while ((n = in.read(buf)) > 0) {
                synchronized (out) { out.write(buf, 0, n); }
            }
        } catch (Exception ignored) {
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    /** Cita un argumento para sh. */
    static String q(String s) { return "'" + s.replace("'", "'\\''") + "'"; }
}
