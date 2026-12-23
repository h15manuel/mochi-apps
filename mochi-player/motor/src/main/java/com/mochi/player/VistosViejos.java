package com.mochi.player;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Pasa una sola vez los capítulos vistos que Mochi Player 5.x guardaba en sus preferencias («vistos») a la Biblioteca,
 * que desde Mochi Play es su único dueño. El original queda intacto: si hubiera que volver a la 5.7, sigue ahí.
 * Corre en segundo plano; la Biblioteca anota la migración en la base, así no se repite.
 */
final class VistosViejos {
    private VistosViejos() { }

    static void pasar(Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                String j = app.getSharedPreferences("p", 0).getString("vistos", null);
                Map<String, List<String>> vistos = leer(j);
                if (vistos.isEmpty()) return;
                int n = com.mochi.guide.data.AppGraph.Companion.get(app).getBiblioteca().importarVistosViejos(vistos);
                if (n >= 0) Log.i(PlayerActivity.TAG, "vistos de Mochi Player pasados a la biblioteca: " + n);
            } catch (Throwable t) {
                Log.w(PlayerActivity.TAG, "vistos viejos: " + t.getClass().getSimpleName());   // se reintenta al abrir otra vez
            }
        }, "vistos-viejos").start();
    }

    /** {"slug":["1","2.5"],…} → mapa. Lo que no se entiende se salta. */
    static Map<String, List<String>> leer(String j) throws org.json.JSONException {
        Map<String, List<String>> m = new HashMap<>();
        if (j == null || j.trim().isEmpty()) return m;
        JSONObject o = new JSONObject(j);
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String serie = it.next();
            JSONArray a = o.optJSONArray(serie);
            if (a == null || serie.isEmpty()) continue;
            List<String> l = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) { String n = a.optString(i, ""); if (!n.isEmpty()) l.add(n); }
            if (!l.isEmpty()) m.put(serie, l);
        }
        return m;
    }
}
