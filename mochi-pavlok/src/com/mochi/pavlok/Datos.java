package com.mochi.pavlok;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reglas, alarmas y ajustes guardados en SharedPreferences como JSON. */
public class Datos {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("datos", Context.MODE_PRIVATE); }

    // ---- Ajustes ----
    static String mac(Context c) { return p(c).getString("mac", null); }
    static String nombre(Context c) { return p(c).getString("nombre", "Pavlok"); }
    static void pulsera(Context c, String mac, String nombre) { p(c).edit().putString("mac", mac).putString("nombre", nombre).apply(); }
    static int espera(Context c) { return p(c).getInt("espera", 15); }
    static boolean pausa(Context c) { return p(c).getBoolean("pausa", false); }
    static boolean ignorarFijas(Context c) { return true; }   // siempre: las fijas (música, descargas) se reenvían a cada rato
    static void poner(Context c, String k, int v) { p(c).edit().putInt(k, v).apply(); }
    static void poner(Context c, String k, boolean v) { p(c).edit().putBoolean(k, v).apply(); }

    // ---- Listas JSON ----
    static List<JSONObject> lista(Context c, String k) {
        List<JSONObject> l = new ArrayList<>();
        try { JSONArray a = new JSONArray(p(c).getString(k, "[]")); for (int i = 0; i < a.length(); i++) l.add(a.getJSONObject(i)); }
        catch (Exception e) { }
        return l;
    }
    static void guardarLista(Context c, String k, List<JSONObject> l) {
        JSONArray a = new JSONArray(); for (JSONObject o : l) a.put(o);
        p(c).edit().putString(k, a.toString()).apply();
    }
    static JSONObject buscar(Context c, String k, long id) {
        for (JSONObject o : lista(c, k)) if (o.optLong("id") == id) return o;
        return null;
    }
    static void guardar(Context c, String k, JSONObject o) {
        List<JSONObject> l = lista(c, k);
        boolean hecho = false;
        for (int i = 0; i < l.size(); i++) if (l.get(i).optLong("id") == o.optLong("id")) { l.set(i, o); hecho = true; }
        if (!hecho) l.add(o);
        guardarLista(c, k, l);
    }
    static void borrar(Context c, String k, long id) {
        List<JSONObject> l = lista(c, k);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).optLong("id") == id) l.remove(i);
        guardarLista(c, k, l);
    }
    static List<JSONObject> reglas(Context c) { return lista(c, "reglas"); }
    static List<JSONObject> alarmas(Context c) { return lista(c, "alarmas"); }

    // ---- Historial corto de avisos ----
    static void anotar(Context c, String s) {
        List<JSONObject> l = lista(c, "historial");
        try { JSONObject o = new JSONObject(); o.put("t", new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date())); o.put("s", s); l.add(0, o); }
        catch (Exception e) { }
        while (l.size() > 8) l.remove(l.size() - 1);
        guardarLista(c, "historial", l);
    }

    // ---- Textos ----
    static String nombreTipo(String t) {
        return "zap".equals(t) ? "Zap" : "beep".equals(t) ? "Pitido" : "Vibración";
    }
    static String describir(String tipo, int intensidad, int veces) {
        return nombreTipo(tipo) + " " + intensidad + " %" + (veces > 1 ? " × " + veces : "");
    }
    static final String[] DIAS = {"L", "M", "X", "J", "V", "S", "D"};
    /** dias: bit 0 = lunes … bit 6 = domingo; 0 = una sola vez. */
    static String textoDias(int dias) {
        if (dias == 0) return "Una vez";
        if (dias == 127) return "Todos los días";
        if (dias == 31) return "De lunes a viernes";
        if (dias == 96) return "Fines de semana";
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((dias & (1 << i)) != 0) s.append(s.length() > 0 ? " " : "").append(DIAS[i]);
        return s.toString();
    }

    /** Minúsculas y sin tildes, para comparar palabras clave. */
    static String plano(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}+", "");
    }
}
