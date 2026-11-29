package com.casita.atajo;

import android.content.ComponentCallbacks2;
import android.os.Handler;
import android.os.Looper;

/** Gives back the memory the panel used (Airi, camera, GPU caches) once it is closed and Airi has left. */
final class Trim {
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable RUN = new Runnable() {
        @Override public void run() {
            if (PanelActivity.current != null || AiriView.live != null) { soon(); return; }
            try {
                Class<?> g = Class.forName("android.view.WindowManagerGlobal");
                Object inst = g.getMethod("getInstance").invoke(null);
                g.getMethod("trimMemory", int.class).invoke(inst, ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
            } catch (Throwable ignored) { }
            System.gc();
            System.runFinalization();
            System.gc();
        }
    };

    static void soon() {
        H.removeCallbacks(RUN);
        H.postDelayed(RUN, 4000);
    }
}
