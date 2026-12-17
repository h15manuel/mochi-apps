package com.mochi.player;

import android.app.Application;
import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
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
public final class App extends Application {
    private static final String TAG = "Importar";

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
                copy(x, new File(dst, x.getName()));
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
            File y = new File(to, x.getName());
            if (x.isDirectory()) n += copyTree(x, y);
            else if (x.isFile()) { copy(x, y); n++; }
        }
        return n;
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
