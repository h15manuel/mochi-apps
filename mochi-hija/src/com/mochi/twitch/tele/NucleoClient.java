package com.mochi.twitch.tele;

import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * El lado de la Hija del núcleo (3.3): recibe su Binder (NucleoProvider) y le pide procesos. Shell, Teclas y Touchpad
 * lo usan a través de Shell.newProcess, igual que antes usaban Shizuku.
 */
final class NucleoClient {
    /** Lo vigila el núcleo: si la Hija muere, mata sus procesos y le vuelve a entregar el Binder a la Hija nueva. */
    static final Binder TOKEN = new Binder();
    private static volatile IBinder core;
    private static volatile int coreVersion;
    /** Clave de la sesión del núcleo actual: solo en memoria, nunca en disco ni en el registro. */
    private static volatile byte[] secret;
    private static volatile int generation;
    /** versionCode de esta Hija: un núcleo de otra versión se reemplaza. */
    static volatile int myVersion;

    private NucleoClient() { }

    static boolean alive() { IBinder b = core; return b != null && b.isBinderAlive(); }
    static int version() { return alive() ? coreVersion : 0; }
    /** Cambia cada vez que llega un núcleo (lo usa el lanzador para saber que el nuevo respondió). */
    static int generation() { return generation; }

    /** Llega un Binder desde NucleoProvider (solo el uid shell o root pueden mandarlo). */
    /** false = rechazado: el provider no le contesta y ese núcleo, sin Hija, termina apagándose solo. */
    static synchronized boolean offer(IBinder b, int v, byte[] s) {
        if (s == null || s.length != 32) return false;   // núcleo viejo o falso: sin clave de sesión
        IBinder old = core;
        if (old != null && old != b && old.isBinderAlive()) {
            // Ya hay uno vivo: se queda el de la versión de esta Hija; al otro se le pide apagarse.
            if (coreVersion == myVersion || v != myVersion) { exit(b, s); return false; }
            exit(old, secret);
        }
        if (old == b) return true;
        core = b;
        coreVersion = v;
        secret = s;
        generation++;
        final long since = System.currentTimeMillis();
        try {
            b.linkToDeath(() -> {
                boolean wasCurrent;
                synchronized (NucleoClient.class) { wasCurrent = core == b; if (wasCurrent) core = null; }
                Log.w("NUCLEO", "El núcleo se cerró");
                // 3.4.2: relanzar ya, sin esperar la vuelta de un minuto. Si murió al nacer (< 60 s), manda la espera normal.
                if (wasCurrent && System.currentTimeMillis() - since > 60_000) NucleoLauncher.kick();
            }, 0);
        } catch (RemoteException e) {
            core = null;
            return false;
        }
        Log.i("NUCLEO", "Núcleo conectado (versión " + v + ")");
        return true;
    }

    /** Pide apagar el núcleo actual (p. ej. si se desactiva el ajuste «nucleo»). */
    static synchronized void exitCurrent() { IBinder b = core; if (b != null) exit(b, secret); }

    private static void exit(IBinder b, byte[] s) {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(Nucleo.DESCRIPTOR);
            d.writeByteArray(s);
            b.transact(Nucleo.EXIT, d, r, 0);
        } catch (Exception ignored) {
        } finally { d.recycle(); r.recycle(); }
    }

    /** Lanza un proceso con permisos de shell. Se usa como un Process normal (streams, waitFor, destroy). */
    static Process exec(String[] argv) throws Exception {
        IBinder b;
        byte[] s;
        synchronized (NucleoClient.class) { b = core; s = secret; }
        if (b == null || s == null) throw new IllegalStateException("sin núcleo");
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(Nucleo.DESCRIPTOR);
            d.writeByteArray(s);
            d.writeStringArray(argv);
            d.writeStrongBinder(TOKEN);
            b.transact(Nucleo.EXEC, d, r, 0);
            r.readException();
            ParcelFileDescriptor in = r.readFileDescriptor();
            ParcelFileDescriptor out = r.readFileDescriptor();
            IBinder ctl = r.readStrongBinder();
            if (in == null || out == null || ctl == null) throw new IllegalStateException("respuesta incompleta del núcleo");
            return new NucleoProcess(in, out, ctl, s);
        } finally { d.recycle(); r.recycle(); }
    }
}

/** Un proceso que corre en el núcleo, visto como java.lang.Process. */
final class NucleoProcess extends Process {
    private final IBinder ctl;
    private final byte[] secret;
    private final OutputStream os;
    private final InputStream is;
    private volatile int exit = Integer.MIN_VALUE;

    NucleoProcess(ParcelFileDescriptor in, ParcelFileDescriptor out, IBinder ctl, byte[] secret) {
        this.ctl = ctl;
        this.secret = secret;
        this.os = new ParcelFileDescriptor.AutoCloseOutputStream(in);
        this.is = new ParcelFileDescriptor.AutoCloseInputStream(out);
    }

    @Override public OutputStream getOutputStream() { return os; }
    @Override public InputStream getInputStream() { return is; }
    @Override public InputStream getErrorStream() { return new ByteArrayInputStream(new byte[0]); }   // stderr se descarta

    @Override
    public int waitFor() throws InterruptedException {
        while (true) {
            int rc = waitMs(250);   // corto: así no se quedan ocupados los hilos de Binder del núcleo
            if (rc != -1) return rc;
            if (Thread.interrupted()) throw new InterruptedException();
        }
    }

    /** Código de salida, o -1 si sigue corriendo al cumplirse el tiempo. 255 si el núcleo ya no está. */
    private int waitMs(long ms) {
        if (exit != Integer.MIN_VALUE) return exit;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeByteArray(secret);
            d.writeLong(ms);
            ctl.transact(Nucleo.WAIT, d, r, 0);
            r.readException();
            int rc = r.readInt();
            if (rc != -1) exit = rc;
            return rc;
        } catch (Exception e) {
            exit = 255;
            return 255;
        } finally { d.recycle(); r.recycle(); }
    }

    @Override
    public boolean waitFor(long timeout, java.util.concurrent.TimeUnit unit) throws InterruptedException {
        long end = System.currentTimeMillis() + unit.toMillis(timeout);
        while (true) {
            long left = end - System.currentTimeMillis();
            if (waitMs(Math.max(0, Math.min(250, left))) != -1) return true;
            if (left <= 0) return false;
            if (Thread.interrupted()) throw new InterruptedException();
        }
    }

    @Override public boolean isAlive() { return waitMs(0) == -1; }

    @Override
    public int exitValue() {
        if (exit == Integer.MIN_VALUE) throw new IllegalThreadStateException("sigue corriendo");
        return exit;
    }

    @Override
    public void destroy() {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try { d.writeByteArray(secret); ctl.transact(Nucleo.KILL, d, r, 0); } catch (Exception ignored) {
        } finally { d.recycle(); r.recycle(); }
        try { os.close(); } catch (Exception ignored) { }
        try { is.close(); } catch (Exception ignored) { }
    }
}

/**
 * Lanza el núcleo cuando hace falta (3.3), con la llave que haya: ADB de puerto fijo (AdbLocal) o Shizuku mientras dure
 * la transición. Solo con el ajuste «nucleo» activado. Lo llama Core.aliveLoop.
 */
final class NucleoLauncher {
    private static String apk;
    private static int uid;
    private static volatile boolean launching;
    private static volatile long nextTry;
    private static int fails;
    /** Con qué llave se lanzó: "adb", "shizuku", "inalambrica" o "nucleo" (lo relanzó el anterior, p. ej. al actualizar). */
    static volatile String via = "";

    private NucleoLauncher() { }

    private static Context app;

    static void init(Context ctx) {
        app = ctx.getApplicationContext();
        apk = ctx.getApplicationInfo().sourceDir;
        uid = android.os.Process.myUid();
        try {
            NucleoClient.myVersion = (int) ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).getLongVersionCode();
        } catch (Exception e) { NucleoClient.myVersion = 1; }
    }

    private static volatile boolean granted;

    /**
     * Una vez por arranque, con el núcleo: la Hija se deja sola todo lo que necesita para volver a abrirse en cualquier
     * aparato, sin lista de marcas. Revisa qué le bloquea Android en ESTE aparato y lo desbloquea:
     *  - permisos estándar (WRITE_SECURE_SETTINGS, fuera del ahorro de batería, segundo plano, grupo «activa»);
     *  - cualquier permiso propio del fabricante que suene a autoinicio o segundo plano y esté negado (la TCL tiene
     *    APP_AUTO_START; otras marcas usan otros nombres: se buscan por nombre, no por marca).
     * Siempre para su propio paquete y con nombres validados; nada que venga de afuera. Anota en el registro qué cambió.
     */
    private static void selfGrants() {
        String pkg = "com.mochi.twitch.tele";
        StringBuilder done = new StringBuilder();
        if (Shell.run("pm grant " + pkg + " android.permission.WRITE_SECURE_SETTINGS", 10).ok()) done.append("ajustes ");
        // 3.4: con WRITE_SECURE_SETTINGS ya puesto, la accesibilidad vacía (TCL: primer plano y sin congelar). Por la API, no por shell.
        if (app != null && Acceso.activar(app)) done.append("accesibilidad ");
        if (!Shell.run("dumpsys deviceidle whitelist", 10).text().contains(pkg)
                && Shell.run("dumpsys deviceidle whitelist +" + pkg + " >/dev/null", 10).ok()) done.append("batería ");
        Shell.run("am set-standby-bucket " + pkg + " active", 10);
        for (String op : new String[]{"RUN_IN_BACKGROUND", "RUN_ANY_IN_BACKGROUND", "START_FOREGROUND"}) Shell.run("appops set " + pkg + " " + op + " allow", 10);
        // Permisos del fabricante: todo op negado cuyo nombre hable de autoinicio, arranque o segundo plano.
        String ops = Shell.run("appops get " + pkg, 10).text();
        for (String line : ops.split("\n")) {
            int c = line.indexOf(':');
            if (c <= 0) continue;
            String op = line.substring(0, c).trim();
            String mode = line.substring(c + 1).trim();
            if (!op.matches("[A-Z0-9_]{3,60}")) continue;   // solo nombres de op normales (nada raro entra a la orden)
            boolean blocked = mode.startsWith("ignore") || mode.startsWith("deny") || mode.startsWith("errored");
            boolean relevant = op.contains("AUTO_START") || op.contains("AUTOSTART") || op.contains("BOOT")
                    || op.startsWith("RUN_") || op.equals("START_FOREGROUND") || op.equals("WAKE_LOCK");
            if (blocked && relevant && Shell.run("appops set " + pkg + " " + op + " allow", 10).ok()) done.append(op).append(' ');
        }
        Log.i("NUCLEO", "Permisos para volver sola en " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ": "
                + (done.length() == 0 ? "ya estaban" : done.toString().trim()));
    }

    static void tick(Store store) {
        if (NucleoClient.alive() && !granted) { granted = true; new Thread(NucleoLauncher::selfGrants, "nucleo-permisos").start(); }
        boolean need = !NucleoClient.alive() || NucleoClient.version() != NucleoClient.myVersion;
        if (!need || launching || System.currentTimeMillis() < nextTry) return;
        if (!NucleoClient.alive() && !Shell.shizukuReady() && !AdbLocal.ready()) return;   // sin llave con qué lanzarlo
        synchronized (NucleoLauncher.class) {
            if (launching) return;
            launching = true;
        }
        new Thread(() -> launch(), "nucleo-lanzar").start();
    }

    /** Pide revisar ya (p. ej. desde /llave o al cambiar el ajuste). */
    static void retryNow() { nextTry = 0; }

    /**
     * 3.4.2: el núcleo se cayó. Reabre el ADB local (si es la llave) y adelanta la vuelta de aliveLoop.
     * No lanza nada por su cuenta: el lanzamiento sigue pasando solo por tick() → launch().
     */
    static void kick() {
        if (stopping || !kicking.compareAndSet(false, true)) return;   // la Hija se está cerrando, o ya hay uno en curso
        new Thread(() -> {
            try {
                if (!Shell.shizukuReady()) {
                    AdbLocal.retryNow();
                    for (int i = 0; i < 20 && !stopping && !AdbLocal.ready(); i++) Core.sleep(500);   // ready() abre la conexión; hasta 10 s
                }
                if (stopping) return;
                nextTry = 0;
                Core.wakeAlive();
            } finally { kicking.set(false); }
        }, "nucleo-kick").start();
    }

    /** La Hija se está cerrando (Core.stop): no se reabre nada. */
    static volatile boolean stopping;
    private static final java.util.concurrent.atomic.AtomicBoolean kicking = new java.util.concurrent.atomic.AtomicBoolean();

    /** 3.17: lo lanza con una conexión prestada (Inalambrica). true = el núcleo ya se presentó. */
    static boolean lanzarCon(AdbLocal.Conn c) {
        synchronized (NucleoLauncher.class) {
            if (launching) return false;
            launching = true;
        }
        launch(c);
        return NucleoClient.alive();
    }

    private static void launch() { launch(null); }

    private static void launch(AdbLocal.Conn prestada) {
        try {
            // La ruta va en una orden de shell: solo caracteres seguros (las rutas de /data/app lo son).
            if (apk == null || !apk.matches("[A-Za-z0-9/._=~+-]+")) { Log.w("NUCLEO", "Ruta del APK inesperada: no lanzo el núcleo"); fails++; return; }
            String by = prestada != null ? "inalambrica" : Shell.mode();
            String cmd = "CLASSPATH=" + apk + " /system/bin/setsid /system/bin/app_process /system/bin --nice-name=mochi_nucleo "
                    + "com.mochi.twitch.tele.Nucleo --uid=" + uid + " --v=" + NucleoClient.myVersion + " --apk=" + apk
                    + " </dev/null >/dev/null 2>&1 &";
            int before = NucleoClient.generation();
            Shell.Result r = prestada != null ? AdbLocal.run(prestada, cmd, 15, null, 0) : Shell.run(cmd, 15);
            for (int i = 0; i < 30 && NucleoClient.generation() == before; i++) Core.sleep(500);
            if (NucleoClient.generation() != before && NucleoClient.alive()) {
                fails = 0;
                via = by;
                Log.i("NUCLEO", "Núcleo lanzado (con " + (by.equals("adb") ? "ADB fijo" : by.equals("shizuku") ? "Shizuku" : by.equals("inalambrica") ? "la depuración inalámbrica" : "el núcleo anterior") + ")");
            } else {
                fails++;
                Log.w("NUCLEO", "El núcleo no respondió (código " + r.code + ")");
            }
        } catch (Exception e) {
            fails++;
            Log.w("NUCLEO", "Lanzar: " + e.getClass().getSimpleName());
        } finally {
            nextTry = System.currentTimeMillis() + (fails == 0 ? 30_000L : Math.min(15 * 60_000L, 30_000L << Math.min(fails, 5)));
            launching = false;
        }
    }
}
