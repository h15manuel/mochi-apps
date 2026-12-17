package com.mochi.ebook;

import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

/**
 * Servicios del sistema de Bigme, llamados por binder sin su SDK (códigos sacados del firmware).
 * Cada llamada queda en logcat con la etiqueta MochiEbook: resultado o excepción.
 */
final class Bigme {
    static final String TAG = "MochiEbook";
    static final String SYS = "xrz_system_proxy_service";
    static final String SYS_DESC = "xrz.framework.manager.IXrzSystemProxy";
    static final String DISP = "xrz_display_policy_service";
    static final String DISP_DESC = "xrz.framework.manager.IDisplayPolicyManager";

    /** Último error (para mostrarlo en el panel), o null si la última llamada funcionó. */
    static volatile String lastError;

    private Bigme() {}

    interface Args { void write(Parcel p); }

    static IBinder service(String name) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, name);
            if (b == null) {
                lastError = "Android no entregó el servicio " + name + " (puede ser SELinux).";
                Log.w(TAG, "getService(" + name + ") = null");
            }
            return b;
        } catch (Throwable t) {
            lastError = "ServiceManager bloqueado: " + t.getClass().getSimpleName()
                    + ". Prueba por adb: settings put global hidden_api_policy 1";
            Log.w(TAG, "ServiceManager.getService(" + name + ") falló", t);
            return null;
        }
    }

    static boolean available(String name) { return service(name) != null; }

    /** Devuelve el int de la respuesta (0 si el método es void) o null si falló. */
    static Integer call(String svc, String desc, int code, Args args, boolean readsInt, String what) {
        IBinder b = service(svc);
        if (b == null) return null;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(desc);
            if (args != null) args.write(d);
            boolean ok = b.transact(code, d, r, 0);
            r.readException();
            int v = readsInt && r.dataAvail() >= 4 ? r.readInt() : 0;
            Log.i(TAG, what + " -> " + (ok ? "" : "(transact=false) ") + v);
            lastError = null;
            return v;
        } catch (Throwable t) {
            lastError = what + ": " + t.getClass().getSimpleName() + (t.getMessage() == null ? "" : " " + t.getMessage());
            Log.w(TAG, what + " falló", t);
            return null;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    // ----- IXrzSystemProxy -----

    static Integer setCold(int v) { return call(SYS, SYS_DESC, 5, p -> p.writeInt(v), true, "setColdlight(" + v + ")"); }

    static Integer setWarm(int v) { return call(SYS, SYS_DESC, 6, p -> p.writeInt(v), true, "setWarmlight(" + v + ")"); }

    static Integer freezeRotation(int rot) {
        return call(SYS, SYS_DESC, 16, p -> { p.writeInt(rot); p.writeInt(1); }, false, "freezeRotation(" + rot + ", true)");
    }

    static Integer thawRotation() { return call(SYS, SYS_DESC, 17, null, false, "thawRotation()"); }

    static Integer setUserOrientation(int o) { return call(SYS, SYS_DESC, 18, p -> p.writeInt(o), false, "setUserOrientation(" + o + ")"); }

    // ----- IDisplayPolicyManager -----

    static Integer refreshMode(String pkg) {
        return call(DISP, DISP_DESC, 4, p -> p.writeString(pkg), true, "getRefreshModeForPackage(" + pkg + ")");
    }

    static Integer contrast(String pkg) {
        return call(DISP, DISP_DESC, 5, p -> p.writeString(pkg), true, "getContrastForPackage(" + pkg + ")");
    }

    static Integer setRefreshMode(String pkg, int m) {
        return call(DISP, DISP_DESC, 9, p -> { p.writeString(pkg); p.writeInt(m); }, false,
                "setRefreshModeForPackage(" + pkg + ", 0x" + Integer.toHexString(m) + ")");
    }

    static Integer setContrast(String pkg, int c) {
        return call(DISP, DISP_DESC, 12, p -> { p.writeString(pkg); p.writeInt(c); }, false,
                "setContrastForPackage(" + pkg + ", " + c + ")");
    }

    static String hex(Integer v) { return v == null ? "?" : "0x" + Integer.toHexString(v); }
}
