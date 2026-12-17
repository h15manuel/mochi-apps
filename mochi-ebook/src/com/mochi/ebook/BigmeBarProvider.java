package com.mochi.ebook;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

/**
 * Atiende los botones de la barra superior de Bigme (SystemUI), que llaman a
 * content://com.xrz.LauncherProvider con call(). Antes lo respondía el launcher de fábrica.
 * call() corre en un hilo de binder: solo abre la actividad, no toca vistas.
 */
public class BigmeBarProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        StringBuilder keys = new StringBuilder();
        if (extras != null) for (String k : extras.keySet()) keys.append(keys.length() == 0 ? "" : ",").append(k);
        Log.i(Bigme.TAG, "barra de Bigme: método=" + method + " arg=" + arg + " claves=[" + keys + "]");
        String tab = null;
        if ("launcher_more".equals(method)) tab = "panel";
        else if ("launcher_app".equals(method)) tab = "apps";
        else if ("launcher_note".equals(method)) tab = "files";
        if (tab != null) open(getContext(), tab);
        return new Bundle();
    }

    static void open(Context c, String tab) {
        if (c == null) return;
        try {
            Intent i = new Intent(c, HomeActivity.class).putExtra(HomeActivity.EXTRA_TAB, tab)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            c.startActivity(i);
        } catch (Throwable t) {
            Log.w(Bigme.TAG, "barra de Bigme: no se pudo abrir " + tab, t);
        }
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
