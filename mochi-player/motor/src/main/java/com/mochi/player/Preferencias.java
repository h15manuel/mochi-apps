package com.mochi.player;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

/**
 * Dueño de dos ajustes del reproductor que se cambian desde dos procesos: el audio preferido de cada sitio
 * (doblado o subtitulado) y el monitor de FPS y cortes.
 *
 * Antes el reproductor, la IA y el navegador de Mochi (proceso «:web») escribían cada uno el archivo por su cuenta. Cada
 * proceso guarda su copia del archivo entero, así que uno podía pisar lo que cambió el otro, y en el navegador el
 * monitor ni se guardaba. Ahora todos piden aquí, y el único que escribe es el proceso principal, a través de esta
 * puerta interna: no está exportada, así que ninguna otra app puede usarla.
 */
public final class Preferencias extends ContentProvider {
    static final Uri PUERTA = Uri.parse("content://com.mochi.player.interno");
    static final String SUB = "SUB", DUB = "DUB";
    private static final String AUDIO_LEER = "audio_leer", AUDIO_PONER = "audio_poner", MONITOR_LEER = "monitor_leer", MONITOR_PONER = "monitor_poner";

    // ---------------------------------------------------------------- lo que usa el resto de la app

    /** Audio preferido en ese sitio («SUB», «DUB») o "" si nunca elegiste. */
    static String audio(Context c, String pref) {
        Bundle r = pedir(c, AUDIO_LEER, pref, null);
        return r == null ? "" : r.getString("v", "");
    }

    /** Recuerda el audio de ese sitio. false si no se pudo (el control vuelve a mostrar lo guardado). */
    static boolean ponerAudio(Context c, String pref, String v) {
        Bundle x = new Bundle(); x.putString("v", v);
        return pedir(c, AUDIO_PONER, pref, x) != null;
    }

    static boolean monitor(Context c) {
        Bundle r = pedir(c, MONITOR_LEER, null, null);
        return r != null && r.getBoolean("v", false);
    }

    static boolean ponerMonitor(Context c, boolean v) {
        Bundle x = new Bundle(); x.putBoolean("v", v);
        return pedir(c, MONITOR_PONER, null, x) != null;
    }

    private static Bundle pedir(Context c, String metodo, String arg, Bundle x) {
        try { return c.getContentResolver().call(PUERTA, metodo, arg, x); }
        catch (Exception e) { Log.w(PlayerActivity.TAG, "preferencias: " + metodo + " " + e.getClass().getSimpleName()); return null; }
    }

    // ---------------------------------------------------------------- reglas (sin Android: PreferenciasTest)

    /** Solo claves de audio conocidas: «av1_audio» o «audio_<sitio>». */
    static boolean prefValida(String pref) { return pref != null && pref.matches("av1_audio|audio_[a-z0-9_]{1,24}"); }

    /** ¿Se acepta este pedido tal como viene? */
    static boolean valido(String metodo, String arg, Bundle x) {
        if (metodo == null) return false;
        switch (metodo) {
            case AUDIO_LEER: return prefValida(arg);
            case AUDIO_PONER: return prefValida(arg) && x != null && audioValido(x.getString("v"));
            case MONITOR_LEER: return true;
            case MONITOR_PONER: return x != null && x.containsKey("v");
            default: return false;
        }
    }

    static boolean audioValido(String v) { return SUB.equals(v) || DUB.equals(v); }

    // ---------------------------------------------------------------- la puerta (corre en el proceso principal)

    @Override public Bundle call(String metodo, String arg, Bundle x) {
        Context c = getContext();
        if (c == null || !valido(metodo, arg, x)) return null;
        SharedPreferences web = c.getSharedPreferences("web", 0), p = c.getSharedPreferences("p", 0);
        Bundle r = new Bundle();
        switch (metodo) {
            case AUDIO_LEER: r.putString("v", web.getString(arg, "")); break;
            case AUDIO_PONER: if (!web.edit().putString(arg, x.getString("v")).commit()) return null; break;
            case MONITOR_LEER: r.putBoolean("v", p.getBoolean("monitor", false)); break;
            case MONITOR_PONER: if (!p.edit().putBoolean("monitor", x.getBoolean("v")).commit()) return null; break;
            default: return null;
        }
        return r;
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
