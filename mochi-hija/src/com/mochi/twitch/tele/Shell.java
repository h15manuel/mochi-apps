package com.mochi.twitch.tele;

import android.content.pm.PackageManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/**
 * Órdenes de Android con permisos de ADB, prestados por Shizuku (la «llave»).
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

    static boolean ready() {
        try {
            return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private static synchronized Method method() throws Exception {
        if (newProcess == null) {
            newProcess = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            newProcess.setAccessible(true);
        }
        return newProcess;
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
        if (!ready()) return new Result(255, "Shizuku no responde".getBytes());
        long started = System.currentTimeMillis();
        Process p = null;
        try {
            p = (Process) method().invoke(null, new String[]{"sh", "-c", command}, null, null);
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
            reader.join(5000);
            lastLatencyMs = System.currentTimeMillis() - started;
            if (big > 0) synchronized (out) { return new Result(code[0], out.data(), out.size()); }
            return new Result(code[0], out.toByteArray());
        } catch (Throwable t) {
            if (p != null) p.destroy();
            Log.w("SHELL", command.split(" ")[0] + ": " + t);
            return new Result(255, ("Shizuku: " + t.getClass().getSimpleName()).getBytes());
        }
    }

    static Result run(String command) { return run(command, 15); }

    interface Lines { /** false = cortar. */ boolean line(String l); }

    /**
     * Proceso que queda abierto y entrega su salida línea por línea (p. ej. `getevent`). Vuelve cuando el proceso
     * termina o cuando el receptor devuelve false. Sin límite de tiempo: usar solo en un hilo propio.
     */
    static void stream(String command, Lines sink) throws Exception {
        if (!ready()) return;
        Process p = (Process) method().invoke(null, new String[]{"sh", "-c", command}, null, null);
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
