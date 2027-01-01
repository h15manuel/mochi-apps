package com.mochi.player;

import android.app.Application;
import android.content.Context;
import android.util.Log;

import androidx.work.Configuration;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Importa una sola vez los datos de la Mochi Player vieja (paquete com.casita.player) al pasar a com.mochi.player.
 *
 * Origen: /sdcard/Android/data/com.mochi.player/files/importar/ con las carpetas «sp» (shared_prefs) y «f» (files)
 * tal como salen de «adb backup» (apps/com.casita.player/sp y /f; pasos en LEEME.md). Solo ADB y esta app pueden
 * escribir ahí. Corre en attachBaseContext, antes de que nada lea las preferencias. Al terminar borra «importar».
 * No importa «secrets.xml»: va cifrada con la llave de la app vieja; la clave de TMDB se vuelve a cargar.
 */
public final class App extends Application implements Configuration.Provider {
    private static final String TAG = "Importar";

    /**
     * WorkManager (avisos y copias) comparte el programador de Android con {@link Avisos}, que usa el trabajo 51. Se le
     * da su propio rango para que nunca se pisen: en Android 11 (la TCL) los números son de toda la app.
     */
    @Override public Configuration getWorkManagerConfiguration() {
        return new Configuration.Builder().setJobSchedulerJobIdRange(10_000, Integer.MAX_VALUE).build();
    }

    @Override public void onCreate() {
        super.onCreate();
        // Solo en el proceso principal: «:web» (navegador de Mochi) no toca datos.
        if (!principal()) return;
        try { ClaveVieja.migrar(this); } catch (Throwable t) { Log.w(TAG, "Clave: " + t.getClass().getSimpleName()); }
        VistosViejos.pasar(this);
        final RecientesSync recientes = new RecientesSync(this);
        Historial.alCambiar = () -> com.mochi.guide.enlace.Dispositivos.cambioReciente(this);
        // Tus aparatos se sincronizan mientras alguna pantalla de la app está abierta, también el reproductor.
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            private int abiertas;
            @Override public void onActivityStarted(android.app.Activity a) { if (abiertas++ == 0) com.mochi.guide.enlace.Dispositivos.aLaVista(App.this, true, recientes); }
            @Override public void onActivityStopped(android.app.Activity a) { if (--abiertas == 0) com.mochi.guide.enlace.Dispositivos.aLaVista(App.this, false, recientes); }
            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityResumed(android.app.Activity a) { }
            @Override public void onActivityPaused(android.app.Activity a) { }
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityDestroyed(android.app.Activity a) { }
        });
        // Videos que quedaron guardados porque la tele se apagó o Android cerró la app
        new Thread(() -> { try { LimpiezaVideos.siToca(this); } catch (RuntimeException e) { Log.w(TAG, "Limpieza: " + e.getClass().getSimpleName()); } }, "limpiar-videos").start();
        // Si Android perdió la revisión de capítulos (al forzar la detención, por ejemplo), vuelve al abrir la app.
        try { Avisos.programar(this); } catch (RuntimeException e) { Log.w(TAG, "Avisos: " + e.getClass().getSimpleName()); }
    }

    /** ¿Es el proceso principal? (getProcessName es de Android 9; la TCL y minSdk 26 necesitan leerlo así). */
    static boolean principal() {
        try (java.io.FileInputStream in = new java.io.FileInputStream("/proc/self/cmdline")) {
            byte[] b = new byte[256]; int n = in.read(b), k = 0;
            while (k < n && b[k] != 0) k++;
            return !new String(b, 0, Math.max(k, 0), "UTF-8").contains(":");
        } catch (Exception e) { return true; }
    }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try { importar(base); } catch (Throwable t) { Log.w(TAG, "No se pudo importar: " + t); }
    }

    private static void importar(Context c) throws Exception {
        File ext = c.getExternalFilesDir(null);
        if (ext == null) return;
        File src = new File(ext, "importar");
        if (!src.isDirectory()) return;
        File data = c.getFilesDir().getParentFile();
        int n = 0;
        File sp = new File(src, "sp");
        if (sp.isDirectory()) {
            File dst = new File(data, "shared_prefs");
            File[] xs = sp.listFiles();
            if (xs != null) for (File x : xs) {
                if (!x.isFile() || !x.getName().endsWith(".xml") || x.getName().equals("secrets.xml")) continue;
                if (!safeName(x.getName()) || !inside(sp, x)) { Log.w(TAG, "Se salta un nombre raro: " + x.getName()); continue; }
                File y = new File(dst, x.getName());
                if (!inside(dst, y)) continue;
                copy(x, y);
                n++;
            }
        }
        File f = new File(src, "f");
        if (f.isDirectory()) n += copyTree(f, c.getFilesDir());
        delete(src);
        Log.i(TAG, "Datos de la versión anterior importados (" + n + " archivos)");
    }

    private static int copyTree(File from, File to) throws Exception {
        int n = 0;
        File[] xs = from.listFiles();
        if (xs == null) return 0;
        for (File x : xs) {
            // nada de «..», «/» ni enlaces que lleven fuera de la carpeta: todo queda dentro de los datos de la app
            if (!safeName(x.getName()) || !inside(from, x)) { Log.w(TAG, "Se salta un nombre raro: " + x.getName()); continue; }
            File y = new File(to, x.getName());
            if (!inside(to, y)) continue;
            if (x.isDirectory()) n += copyTree(x, y);
            else if (x.isFile()) { copy(x, y); n++; }
        }
        return n;
    }

    /** Un solo nombre de archivo, sin «..», «/», «\\» ni caracteres nulos. */
    static boolean safeName(String n) {
        return n != null && !n.isEmpty() && !n.contains("..") && n.indexOf('/') < 0 && n.indexOf('\\') < 0 && n.indexOf('\0') < 0;
    }

    /** ¿f queda de verdad dentro de dir (resolviendo enlaces)? */
    static boolean inside(File dir, File f) {
        try {
            String d = dir.getCanonicalPath() + File.separator;
            return f.getCanonicalPath().startsWith(d);
        } catch (IOException e) {
            return false;
        }
    }

    private static void copy(File from, File to) throws Exception {
        File dir = to.getParentFile();
        if (dir != null) dir.mkdirs();
        File tmp = new File(to.getPath() + ".tmp");
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(tmp)) {
            byte[] b = new byte[64 * 1024];
            for (int r; (r = in.read(b)) > 0; ) out.write(b, 0, r);
        }
        if (!tmp.renameTo(to)) { to.delete(); if (!tmp.renameTo(to)) throw new IllegalStateException("no se pudo escribir " + to.getName()); }
    }

    private static void delete(File f) {
        File[] xs = f.listFiles();
        if (xs != null) for (File x : xs) delete(x);
        f.delete();
    }
}
