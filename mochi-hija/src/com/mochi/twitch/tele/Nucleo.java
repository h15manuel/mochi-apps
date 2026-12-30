package com.mochi.twitch.tele;

import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * El «núcleo» (3.3): hace lo que hacía shizuku_server, pero es parte de la Hija.
 *
 * Corre como el usuario shell (los permisos de ADB), lanzado una vez por encendido con app_process desde el APK de la
 * Hija (ver NucleoLauncher). Le entrega a la Hija un Binder por NucleoProvider y queda vivo hasta el próximo reinicio,
 * aunque la Hija se cierre o se actualice.
 *
 * Seguridad (docs/NUCLEO-MOCHI-HIJA.md, 3.3):
 *  - Cada pedido exige el uid de la Hija (Binder.getCallingUid, no se puede falsificar) y que el proceso que llama sea
 *    el principal de la Hija (no «:web», el navegador de Twitch, que tiene el mismo uid).
 *  - No abre ningún puerto. Nunca registra órdenes ni datos: solo android.util.Log con la etiqueta «mochi-nucleo».
 *  - Tope de procesos a la vez; si la Hija muere, se matan los procesos que había lanzado.
 * Sin Context: aquí no hay app, solo el proceso de shell.
 */
public final class Nucleo {
    static final String TAG = "mochi-nucleo";
    static final String AUTHORITY = "com.mochi.twitch.tele.nucleo";
    static final String DESCRIPTOR = "com.mochi.twitch.tele.Nucleo";
    static final String PKG = "com.mochi.twitch.tele";
    /** Pedidos al núcleo. */
    static final int HELLO = 1, EXEC = 2, EXIT = 3;
    /** Pedidos al control de un proceso. */
    static final int WAIT = 1, KILL = 2;
    private static final int MAX_PROCS = 16;

    private static int appUid = -1;
    private static int version;
    private static String apk;
    private static final long SINCE = System.currentTimeMillis();
    private static final AtomicInteger procs = new AtomicInteger();
    /** Clave de esta sesión: solo la recibe el proceso principal de la Hija (en el provider) y va en cada pedido. */
    private static final byte[] SECRET = new byte[32];
    private static final Set<Control> live = Collections.synchronizedSet(new HashSet<>());

    private Nucleo() { }

    public static void main(String[] args) {
        try {
            for (String a : args) {
                if (a.startsWith("--uid=")) appUid = Integer.parseInt(a.substring(6));
                else if (a.startsWith("--v=")) version = Integer.parseInt(a.substring(4));
                else if (a.startsWith("--apk=")) apk = a.substring(6);
            }
        } catch (Exception e) { appUid = -1; }
        int me = android.os.Process.myUid();
        if (appUid < 10000 || (me != 2000 && me != 0)) {
            android.util.Log.e(TAG, "Argumentos o usuario inválidos: no arranco");
            System.exit(1);
        }
        new SecureRandom().nextBytes(SECRET);
        Looper.prepareMainLooper();
        final Binder core = new CoreBinder();
        Thread t = new Thread(() -> handoffLoop(core), "nucleo-entrega");
        t.setDaemon(true);
        t.start();
        android.util.Log.i(TAG, "Núcleo " + version + " listo (pid " + android.os.Process.myPid() + ")");
        Looper.loop();
    }

    // ── entrega del Binder a la Hija ────────────────────────────────────────
    /** Le entrega el Binder a la Hija y, cuando la Hija muere (o se actualiza), se lo vuelve a entregar. */
    private static void handoffLoop(Binder core) {
        int fails = 0;
        while (true) {
            IBinder token = null;
            try { token = handoff(core); } catch (Throwable t) { android.util.Log.w(TAG, "Entrega: " + t.getClass().getSimpleName()); }
            if (token != null) {
                fails = 0;
                foreground();
                final Object lock = new Object();
                try {
                    token.linkToDeath(() -> { synchronized (lock) { lock.notifyAll(); } }, 0);
                    synchronized (lock) { while (token.isBinderAlive()) lock.wait(60_000); }
                } catch (Throwable ignored) { }
                sleep(2000);   // la Hija murió o se actualizó: se le entrega de nuevo (eso la vuelve a abrir)
            } else {
                fails++;
                boolean gone = apk != null && !new File(apk).exists();
                if (gone && fails >= 3) {   // solo si desinstalaron la Hija; si no, sigue esperando (p. ej. la TCL bloquea el autoinicio)
                    android.util.Log.i(TAG, "La Hija no aparece: me apago");
                    quit();
                }
                sleep(Math.min(30_000L, 1000L << Math.min(fails, 5)));
            }
        }
    }

    /**
     * Le pide a Android el servicio de la Hija en primer plano. Lo hace el núcleo (shell) porque hay teles (la TCL) que
     * no dejan que la app lo pida si arrancó sola, y la congelan sin él. Orden fija, solo para el paquete de la Hija.
     */
    private static void foreground() {
        try {
            Process p = new ProcessBuilder("/system/bin/am", "start-foreground-service", "-n", PKG + "/.HijaService")
                    .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
            p.waitFor(10, TimeUnit.SECONDS);
        } catch (Exception e) { android.util.Log.w(TAG, "Primer plano: " + e.getClass().getSimpleName()); }
    }

    private static IBinder handoff(Binder core) throws Exception {
        IBinder amBinder = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "activity");
        Object am = Class.forName("android.app.IActivityManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, amBinder);
        IBinder tok = new Binder();
        Object holder = find(am, "getContentProviderExternal", 4).invoke(am, AUTHORITY, 0, tok, "mochi-nucleo");
        if (holder == null) return null;
        try {
            Field f = holder.getClass().getField("provider");
            Object provider = f.get(holder);
            if (provider == null) return null;
            Bundle extras = new Bundle();
            extras.putBinder("nucleo", core);
            extras.putInt("v", version);
            extras.putByteArray("s", SECRET);
            Bundle r = call(provider, extras);
            if (r == null) return null;
            if (r.getInt("uid", -1) != appUid) {
                android.util.Log.i(TAG, "La Hija cambió (otro uid): me apago");
                quit();
            }
            return r.getBinder("token");
        } finally {
            try { find(am, "removeContentProviderExternalAsUser", 3).invoke(am, AUTHORITY, tok, 0); }
            catch (Throwable t) {
                try { find(am, "removeContentProviderExternal", 2).invoke(am, AUTHORITY, tok); } catch (Throwable ignored) { }
            }
        }
    }

    /** IContentProvider.call: Android 11 recibe (paquete, tag, autoridad, …); Android 12+ recibe un AttributionSource. */
    private static Bundle call(Object provider, Bundle extras) throws Exception {
        for (Method m : provider.getClass().getMethods()) {
            if (!m.getName().equals("call")) continue;
            Class<?>[] p = m.getParameterTypes();
            if (Build.VERSION.SDK_INT >= 31 && p.length == 5 && p[0].getName().equals("android.content.AttributionSource")) {
                Class<?> b = Class.forName("android.content.AttributionSource$Builder");
                Object builder = b.getConstructor(int.class).newInstance(android.os.Process.myUid());
                b.getMethod("setPackageName", String.class).invoke(builder, "com.android.shell");
                Object src = b.getMethod("build").invoke(builder);
                return (Bundle) m.invoke(provider, src, AUTHORITY, "nucleo", null, extras);
            }
            if (Build.VERSION.SDK_INT < 31 && p.length == 6 && p[0] == String.class) {
                return (Bundle) m.invoke(provider, "com.android.shell", null, AUTHORITY, "nucleo", null, extras);
            }
        }
        throw new NoSuchMethodException("IContentProvider.call");
    }

    private static Method find(Object target, String name, int params) throws NoSuchMethodException {
        for (Method m : target.getClass().getMethods()) if (m.getName().equals(name) && m.getParameterTypes().length == params) return m;
        throw new NoSuchMethodException(name);
    }

    // ── quién puede pedir ───────────────────────────────────────────────────
    /**
     * Solo el proceso principal de la Hija: mismo uid, la clave de la sesión (solo la tiene ese proceso), llamada
     * normal (no «oneway», para que el pid siga vivo al revisarlo) y nombre de proceso exacto (así queda fuera «:web»).
     */
    private static boolean allowed(Parcel data, int flags) {
        if ((flags & IBinder.FLAG_ONEWAY) != 0) return false;
        if (Binder.getCallingUid() != appUid) return false;
        byte[] got;
        try { got = data.createByteArray(); } catch (Exception e) { return false; }
        if (got == null || !MessageDigest.isEqual(got, SECRET)) return false;
        int pid = Binder.getCallingPid();
        try (FileInputStream f = new FileInputStream("/proc/" + pid + "/cmdline")) {
            byte[] b = new byte[128];
            int n = f.read(b);
            int end = 0;
            while (end < n && b[end] != 0) end++;
            return n > 0 && new String(b, 0, end, "UTF-8").equals(PKG);
        } catch (Exception e) {
            return false;
        }
    }

    private static final class CoreBinder extends Binder {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code < HELLO || code > EXIT) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(DESCRIPTOR);
            if (!allowed(data, flags)) {
                android.util.Log.w(TAG, "Pedido rechazado (uid " + Binder.getCallingUid() + ")");
                throw new SecurityException("Solo Mochi Hija");
            }
            try {
                switch (code) {
                    case HELLO:
                        reply.writeNoException();
                        reply.writeInt(version);
                        reply.writeInt(android.os.Process.myPid());
                        reply.writeLong(SINCE);
                        reply.writeInt(procs.get());
                        return true;
                    case EXEC:
                        exec(data, reply);
                        return true;
                    case EXIT:
                        reply.writeNoException();
                        Thread t = new Thread(() -> { sleep(300); android.util.Log.i(TAG, "Me apago (lo pidió la Hija)"); quit(); });
                        t.start();
                        return true;
                    default:
                        return false;
                }
            } catch (SecurityException e) {
                throw e;
            } catch (Exception e) {
                reply.writeException(new IllegalStateException(e.getClass().getSimpleName()));
                return true;
            }
        }
    }

    // ── procesos ────────────────────────────────────────────────────────────
    private static void exec(Parcel data, Parcel reply) throws Exception {
        String[] argv = data.createStringArray();
        IBinder client = data.readStrongBinder();
        if (argv == null || argv.length == 0 || argv.length > 64) throw new IllegalArgumentException("orden vacía");
        if (procs.incrementAndGet() > MAX_PROCS) {
            procs.decrementAndGet();
            throw new IllegalStateException("demasiados procesos");
        }
        ParcelFileDescriptor[] in = ParcelFileDescriptor.createPipe();    // la Hija escribe en [1]; el proceso lee de [0]
        ParcelFileDescriptor[] out = ParcelFileDescriptor.createPipe();   // el proceso escribe en [1]; la Hija lee de [0]
        Process p;
        try {
            // setsid: el proceso queda en su propio grupo, así KILL corta también a sus hijos (p. ej. «screencap | base64»)
            // 3.6.3: «-w» = setsid espera a su hijo. Sin eso, si el proceso ya encabeza su grupo (TCL, Android 11) setsid
            // se duplica y el original termina al tiro: Java da la orden por terminada y corta su salida (la captura
            // llegaba con 8 bytes). Con -w, el proceso que ve el núcleo es el que de verdad escribe.
            String[] full = new String[argv.length + 2];
            full[0] = "/system/bin/setsid";
            full[1] = "-w";
            System.arraycopy(argv, 0, full, 2, argv.length);
            ProcessBuilder pb = new ProcessBuilder(full);
            pb.redirectError(new File("/dev/null"));   // igual que con Shizuku: stderr se descarta
            p = pb.start();
        } catch (Exception e) {
            procs.decrementAndGet();
            for (ParcelFileDescriptor f : new ParcelFileDescriptor[]{in[0], in[1], out[0], out[1]}) close(f);
            throw e;
        }
        pump(new ParcelFileDescriptor.AutoCloseInputStream(in[0]), p.getOutputStream(), "nucleo-in");
        pump(p.getInputStream(), new ParcelFileDescriptor.AutoCloseOutputStream(out[1]), "nucleo-out");
        Control c = new Control(p, client);
        reply.writeNoException();
        reply.writeFileDescriptor(in[1].getFileDescriptor());    // Parcel duplica el descriptor: se puede cerrar el nuestro
        reply.writeFileDescriptor(out[0].getFileDescriptor());
        reply.writeStrongBinder(c);
        in[1].close();
        out[0].close();
    }

    private static final class Control extends Binder implements IBinder.DeathRecipient {
        private final Process p;
        private final IBinder client;
        private final AtomicBoolean done = new AtomicBoolean();

        Control(Process p, IBinder client) {
            this.p = p;
            this.client = client;
            live.add(this);
            if (client != null) try { client.linkToDeath(this, 0); } catch (RemoteException e) { kill(); }
            Thread w = new Thread(() -> {
                try { p.waitFor(); } catch (Exception ignored) { }
                finish();
            }, "nucleo-espera");
            w.setDaemon(true);
            w.start();
        }

        private void finish() {
            if (done.compareAndSet(false, true)) {
                procs.decrementAndGet();
                live.remove(this);
                if (client != null) try { client.unlinkToDeath(this, 0); } catch (Exception ignored) { }
            }
        }

        /** La Hija murió: se matan los procesos que había lanzado (como hacía Shizuku). */
        @Override public void binderDied() { kill(); }

        void kill() {
            if (done.get()) return;   // ya terminó: su pid pudo pasar a otro proceso
            try {
                Field f = p.getClass().getDeclaredField("pid");
                f.setAccessible(true);
                int pid = f.getInt(p);
                if (pid > 0) android.system.Os.kill(-pid, 9);
            } catch (Throwable ignored) { }
            p.destroy();
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code != WAIT && code != KILL) return super.onTransact(code, data, reply, flags);
            if (!allowed(data, flags)) throw new SecurityException("Solo Mochi Hija");
            if (code == WAIT) {
                long ms = Math.max(0, Math.min(2000, data.readLong()));   // corto: no ocupa los hilos de Binder
                int rc = -1;
                try { if (p.waitFor(ms, TimeUnit.MILLISECONDS)) rc = p.exitValue(); } catch (InterruptedException ignored) { }
                reply.writeNoException();
                reply.writeInt(rc);
                return true;
            }
            kill();
            reply.writeNoException();
            return true;
        }
    }

    private static void pump(InputStream in, OutputStream out, String name) {
        Thread t = new Thread(() -> {
            byte[] b = new byte[65536];
            int n;
            try {
                while ((n = in.read(b)) > 0) { out.write(b, 0, n); out.flush(); }
            } catch (Exception ignored) {
            } finally {
                close(in);
                close(out);
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    /** Se apaga matando antes lo que lanzó (si no, quedarían huérfanos en su propia sesión). */
    private static void quit() {
        Control[] all;
        synchronized (live) { all = live.toArray(new Control[0]); }
        for (Control c : all) c.kill();
        System.exit(0);
    }

    private static void close(Closeable c) { try { c.close(); } catch (Exception ignored) { } }

    private static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }
}
