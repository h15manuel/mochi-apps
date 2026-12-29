package com.mochi.pavlok;

import android.app.Notification;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/** Lee las notificaciones y, si alguna calza con una regla, avisa en la pulsera. */
public class Oyente extends NotificationListenerService {
    private final Map<String, Long> vistas = new HashMap<>();   // texto ya avisado → cuándo
    private final Map<Long, Long> ultimaRegla = new HashMap<>(); // regla → último aviso

    @Override public void onListenerConnected() { Servicio.iniciar(this); }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try { revisar(sbn); } catch (Throwable t) { Pulsera.de(this).log("Error leyendo notificación: " + t); }
    }

    private void revisar(StatusBarNotification sbn) {
        if (Datos.pausa(this)) return;
        String pkg = sbn.getPackageName();
        if (pkg.equals(getPackageName())) return;
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if (Datos.ignorarFijas(this) && (sbn.isOngoing() || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0)) return;

        String texto = textoDe(n);
        long ahora = System.currentTimeMillis();
        // Las apps actualizan la misma notificación varias veces: no repetir el mismo texto en 60 s.
        String clave = pkg + "|" + texto;
        for (Iterator<Map.Entry<String, Long>> it = vistas.entrySet().iterator(); it.hasNext(); )
            if (ahora - it.next().getValue() > 60000) it.remove();
        if (vistas.containsKey(clave)) return;

        // «De quién» solo existe en apps de mensajería: en las demás no se leen ni se guardan nombres.
        boolean chat = Mensajeria.detectar(this, pkg, n);
        List<String> quien = chat ? remitentes(n) : new java.util.ArrayList<>();
        String mensaje = chat ? mensajeDe(n) : texto;
        if (chat) recordar(pkg, quien);
        JSONObject regla = elegir(pkg, quien, Datos.plano(mensaje));
        if (regla == null) return;
        vistas.put(clave, ahora);

        long id = regla.optLong("id");
        Long antes = ultimaRegla.get(id);
        if (antes != null && ahora - antes < Datos.espera(this) * 1000L) return;
        ultimaRegla.put(id, ahora);

        String tipo = regla.optString("tipo", "vibe");
        int inten = regla.optInt("intensidad", 50), veces = regla.optInt("veces", 1);
        String app = regla.optString("appNombre", nombreApp(pkg));
        String de = quien.isEmpty() ? "" : " (" + quien.get(0) + ")";
        Pulsera.de(this).estimulo(tipo, inten, veces, app + de);
        Datos.anotar(this, app + de + " → " + Datos.describir(tipo, inten, veces));
    }

    /**
     * Elige la regla más específica que calce: «de quién» vale más que «palabras», y una app concreta más que «cualquier app».
     * de: nombres separados por coma; basta con que uno aparezca en el remitente o en el grupo.
     * palabras: separadas por coma; basta con que una aparezca en el mensaje.
     */
    private JSONObject elegir(String pkg, List<String> quien, String mensaje) {
        JSONObject mejor = null; int puntos = -1;
        for (JSONObject r : Datos.reglas(this)) {
            if (!r.optBoolean("activa", true)) continue;
            String app = r.optString("app", "*");
            if (!app.equals("*") && !app.equals(pkg)) continue;
            String de = r.optString("de", "").trim(), palabras = r.optString("palabras", "").trim();
            if (!de.isEmpty() && (quien.isEmpty() || !calza(de, quien))) continue;
            if (!palabras.isEmpty() && !contiene(palabras, mensaje)) continue;
            int p = (de.isEmpty() ? 0 : 4) + (palabras.isEmpty() ? 0 : 2) + (app.equals("*") ? 0 : 1);
            if (p > puntos) { puntos = p; mejor = r; }
        }
        return mejor;
    }

    static boolean calza(String nombres, List<String> quien) {
        for (String n : nombres.split(",")) {
            String q = Datos.plano(n.trim());
            if (q.isEmpty()) continue;
            for (String x : quien) if (Datos.plano(x).contains(q)) return true;
        }
        return false;
    }
    static boolean contiene(String palabras, String mensaje) {
        for (String p : palabras.split(",")) {
            String q = Datos.plano(p.trim());
            if (!q.isEmpty() && mensaje.contains(q)) return true;
        }
        return false;
    }

    /** Quién escribió: persona y, si es un grupo, el nombre del grupo (WhatsApp, Telegram, Mensajes…). */
    static List<String> remitentes(Notification n) {
        java.util.LinkedHashSet<String> r = new java.util.LinkedHashSet<>();
        Bundle e = n.extras;
        CharSequence conv = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        android.os.Parcelable[] msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle m = (Bundle) msgs[msgs.length - 1];
            CharSequence s = m.getCharSequence("sender");
            Object pp = m.get("sender_person");
            if (pp instanceof android.app.Person && ((android.app.Person) pp).getName() != null) s = ((android.app.Person) pp).getName();
            if (s != null) agregar(r, s.toString());
        }
        CharSequence t = e.getCharSequence(Notification.EXTRA_TITLE);
        if (t != null) {
            String ts = t.toString();
            // WhatsApp en grupos: «Grupo: Persona» o «Grupo (3 mensajes): Persona»
            int k = ts.indexOf(": ");
            if (k > 0) { agregar(r, ts.substring(k + 2)); agregar(r, ts.substring(0, k)); }
            else agregar(r, ts);
        }
        if (conv != null) agregar(r, conv.toString());
        return new java.util.ArrayList<>(r);
    }
    private static void agregar(java.util.Set<String> r, String s) {
        s = s.replaceAll("\\s*\\(\\d+[^)]*\\)\\s*$", "").replace("\u200e", "").replace("\u202a", "").replace("\u202c", "").trim();
        if (!s.isEmpty() && s.length() <= 60) r.add(s);
    }

    /** El mensaje en sí (sin el nombre de quien lo manda). */
    static String mensajeDe(Notification n) {
        Bundle e = n.extras;
        StringBuilder s = new StringBuilder();
        android.os.Parcelable[] msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            CharSequence t = ((Bundle) msgs[msgs.length - 1]).getCharSequence("text");
            if (t != null) s.append(t).append('\n');
        }
        for (String k : new String[]{Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT}) {
            CharSequence v = e.getCharSequence(k);
            if (v != null) s.append(v).append('\n');
        }
        CharSequence[] lineas = e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lineas != null) for (CharSequence l : lineas) s.append(l).append('\n');
        return s.toString();
    }

    /** Guarda los últimos nombres que escribieron en cada app (solo en el teléfono), para elegirlos al crear una regla. */
    private void recordar(String pkg, List<String> quien) {
        if (quien.isEmpty()) return;
        try {
            JSONObject todos = new JSONObject(Datos.p(this).getString("recientes", "{}"));
            for (java.util.Iterator<String> it = todos.keys(); it.hasNext(); ) if (!Mensajeria.es(this, it.next())) it.remove();
            org.json.JSONArray viejo = todos.optJSONArray(pkg);
            java.util.List<String> l = new java.util.ArrayList<>(quien);
            if (viejo != null) for (int i = 0; i < viejo.length() && l.size() < 30; i++) if (!l.contains(viejo.getString(i))) l.add(viejo.getString(i));
            todos.put(pkg, new org.json.JSONArray(l));
            Datos.p(this).edit().putString("recientes", todos.toString()).apply();
        } catch (Exception ex) { }
    }

    static List<String> recientes(android.content.Context c, String pkg) {
        java.util.List<String> l = new java.util.ArrayList<>();
        if (!Mensajeria.es(c, pkg)) return l;
        try {
            org.json.JSONArray a = new JSONObject(Datos.p(c).getString("recientes", "{}")).optJSONArray(pkg);
            if (a != null) for (int i = 0; i < a.length(); i++) l.add(a.getString(i));
        } catch (Exception e) { }
        return l;
    }

    static String textoDe(Notification n) {
        Bundle e = n.extras;
        StringBuilder s = new StringBuilder();
        for (String k : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT}) {
            CharSequence v = e.getCharSequence(k);
            if (v != null) s.append(v).append('\n');
        }
        CharSequence[] lineas = e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lineas != null) for (CharSequence l : lineas) s.append(l).append('\n');
        if (n.tickerText != null) s.append(n.tickerText);
        return s.toString();
    }

    private String nombreApp(String pkg) {
        try { PackageManager pm = getPackageManager(); return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); }
        catch (Exception e) { return pkg; }
    }
}
