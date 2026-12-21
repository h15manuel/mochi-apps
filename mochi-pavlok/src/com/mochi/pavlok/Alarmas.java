package com.mochi.pavlok;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import java.util.Calendar;
import org.json.JSONObject;

/** Programa la próxima alarma con AlarmManager.setAlarmClock (despierta al teléfono aunque esté en reposo). */
public class Alarmas {
    static long proxima(JSONObject a, long desde) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(desde);
        c.set(Calendar.HOUR_OF_DAY, a.optInt("hora", 7));
        c.set(Calendar.MINUTE, a.optInt("minuto", 0));
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= desde) c.add(Calendar.DAY_OF_YEAR, 1);
        int dias = a.optInt("dias", 0);
        if (dias == 0) return c.getTimeInMillis();
        for (int i = 0; i < 8; i++) {
            int indice = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7; // lunes = 0
            if ((dias & (1 << indice)) != 0) return c.getTimeInMillis();
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return -1;
    }

    /** Vuelve a calcular cuál es la próxima alarma y la deja programada. */
    static void programar(Context c) {
        long ahora = System.currentTimeMillis(), mejor = Long.MAX_VALUE, id = -1;
        for (JSONObject a : Datos.alarmas(c)) {
            migrar(a);
            if (!a.optBoolean("activa", true)) continue;
            // Las que viven solo en la pulsera no necesitan alarma del teléfono (salvo con respaldo).
            if (a.optBoolean("pulsera", false) && !a.optBoolean("garantia", false)) continue;
            long t = proxima(a, ahora);
            if (t > 0 && t < mejor) { mejor = t; id = a.optLong("id"); }
        }
        long posp = Datos.p(c).getLong("pospuestaT", 0);
        if (posp > ahora && posp < mejor) { mejor = posp; id = Datos.p(c).getLong("pospuestaId", -1); }

        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent viejo = PendingIntent.getActivity(c, 7, new Intent(c, Despertar.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
        if (viejo != null) { am.cancel(viejo); viejo.cancel(); }
        Datos.p(c).edit().putLong("proximaT", id < 0 ? 0 : mejor).apply();
        if (id < 0) return;

        Intent i = new Intent(c, Despertar.class).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent disparo = PendingIntent.getActivity(c, 7, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent mostrar = PendingIntent.getActivity(c, 8, new Intent(c, Principal.class), PendingIntent.FLAG_IMMUTABLE);
        try { am.setAlarmClock(new AlarmManager.AlarmClockInfo(mejor, mostrar), disparo); }
        catch (SecurityException e) { Pulsera.de(c).log("Sin permiso de alarmas exactas: " + e.getMessage()); }
    }

    /** Alarma nueva con los valores de la app oficial: vibración y pitido al 100 %, zap apagado. */
    static JSONObject nueva() {
        JSONObject a = new JSONObject();
        try {
            a.put("id", System.currentTimeMillis()); a.put("hora", 7); a.put("minuto", 0); a.put("dias", 127); a.put("activa", true);
            a.put("nombre", ""); a.put("vib", 100); a.put("pit", 100); a.put("zap", 0);
            a.put("intervalo", 15); a.put("posponer", true); a.put("vibN", 5); a.put("pitN", 5); a.put("zapN", 2); a.put("pulsera", true); a.put("garantia", false); a.put("intentos", 3);
        } catch (Exception e) { }
        return a;
    }

    /** Pasa las alarmas de la 0.1 (tipo/intensidad/zap) al formato nuevo (vib/pit/zap %). */
    static void migrar(JSONObject a) {
        if (a.has("vib")) return;
        try {
            int inten = a.optInt("intensidad", 60);
            boolean beep = "beep".equals(a.optString("tipo"));
            a.put("vib", beep ? 0 : inten);
            a.put("pit", beep || a.optBoolean("pitido", true) ? inten : 0);
            boolean zap = a.optBoolean("zap", false);
            a.put("zap", zap ? a.optInt("zapIntensidad", 30) : 0);
            a.put("garantia", true);   // las viejas vivían en el teléfono
            a.put("pulsera", false);
        } catch (Exception e) { }
    }

    /** Días: Mochi usa bit 0 = lunes … bit 6 = domingo. La pulsera (4.º byte de TM) usa bit 0 = domingo,
     *  bit 1 = lunes … bit 6 = sábado, y bit 7 = «se repite». Confirmado: todos = ff, mié+vie+sáb = e8. */
    static boolean diasConfirmados = true;
    static int diasPulsera(int dias) {
        int b = 0;
        for (int i = 0; i < 7; i++) if ((dias & (1 << i)) != 0) b |= 1 << ((i + 1) % 7);
        return b == 0 ? 0 : 0x80 | b;
    }
    static int diasDesdePulsera(int b) {
        int d = 0;
        for (int i = 0; i < 7; i++) if ((b & (1 << ((i + 1) % 7))) != 0) d |= 1 << i;
        return d;
    }

    static int pct(byte[] c, int idx) { return c == null || c.length <= idx || (c[0] & 0x7f) == 0 ? 0 : c[idx] & 255; }

    /** JSON de Mochi → bloque de la pulsera. Conserva lo que vino de la pulsera y no sabemos editar. */
    static Archivo.Alarma archivoDe(Context c, JSONObject a, int id) {
        Archivo.Alarma f = new Archivo.Alarma();
        String n = a.optString("nombre", "").trim();
        f.nombre = n.isEmpty() ? "alarm" : java.text.Normalizer.normalize(n, java.text.Normalizer.Form.NFD).replaceAll("[^\\x20-\\x7e]", "");
        if (f.nombre.isEmpty()) f.nombre = "alarm";
        f.hora = a.optInt("hora", 7); f.minuto = a.optInt("minuto", 0);
        f.diasTm = a.has("tm4") && a.optInt("dias") == a.optInt("diasImportados", -1) ? a.optInt("tm4") : diasPulsera(a.optInt("dias", 127));
        f.dias = a.optInt("wd", 0x1e);
        f.intervalo = a.optInt("intervalo", 30);
        f.sn = a.has("sn") ? a.optInt("sn") : (a.optBoolean("posponer", true) ? 1 : 0);
        f.ao = a.has("ao") ? a.optInt("ao") : 1;   // AO = forma de apagarla (01 normal; otras = «garantías» de la app oficial)
        int vib = a.optInt("vib", 100), pit = a.optInt("pit", 100), zap = a.optInt("zap", 0);
        f.vibrar = Archivo.b(vib > 0 ? 0x80 | a.optInt("vibN", 5) : 0x80, 0x0c, vib, 0xfa, 0xfa);
        f.pitido = Archivo.b(pit > 0 ? 0x80 | a.optInt("pitN", 5) : 0x80, 0x0c, pit, 0xfa, 0xfa);
        f.zap = Archivo.b(zap > 0 ? 0x80 | a.optInt("zapN", 2) : 0x80, zap);
        f.id = id;
        String extra = a.optString("extra", "");
        if (!extra.isEmpty()) try {
            JSONObject e = new JSONObject(extra);
            for (java.util.Iterator<String> it = e.keys(); it.hasNext(); ) { String k = it.next(); f.otros.put(k, Pulsera.deHex(e.getString(k))); }
        } catch (Exception ex) { }
        return f;
    }

    /** Bloque de la pulsera → JSON de Mochi. */
    static JSONObject desdePulsera(Archivo.Alarma f, long id) {
        JSONObject a = new JSONObject();
        try {
            a.put("id", id); a.put("pulsera", true); a.put("garantia", false); a.put("intentos", 3);
            a.put("nombre", "alarm".equals(f.nombre) ? "" : f.nombre);
            a.put("hora", f.hora); a.put("minuto", f.minuto);
            int d = diasDesdePulsera(f.diasTm);
            a.put("dias", d); a.put("diasImportados", d); a.put("tm4", f.diasTm); a.put("wd", f.dias);
            a.put("intervalo", f.intervalo); a.put("sn", f.sn); a.put("ao", f.ao);
            a.put("posponer", f.sn != 0); a.put("activa", true);
            a.put("vib", pct(f.vibrar, 2)); a.put("vibN", f.vibrar != null ? Math.max(1, f.vibrar[0] & 0x7f) : 5);
            a.put("pit", pct(f.pitido, 2)); a.put("pitN", f.pitido != null ? Math.max(1, f.pitido[0] & 0x7f) : 5);
            a.put("zap", pct(f.zap, 1)); a.put("zapN", f.zap != null ? Math.max(1, f.zap[0] & 0x7f) : 2);
            if (!f.otros.isEmpty()) {
                JSONObject e = new JSONObject();
                for (java.util.Map.Entry<String, byte[]> en : f.otros.entrySet()) e.put(en.getKey(), Pulsera.hex(en.getValue()));
                a.put("extra", e.toString());
            }
        } catch (Exception e) { }
        return a;
    }

    /** Lista de alarmas de Mochi que van en la pulsera, en orden de creación. */
    static java.util.List<JSONObject> deLaPulsera(Context c) {
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        // Las apagadas no se mandan: la pulsera no tiene un campo «apagada», así que salen del archivo.
        for (JSONObject a : Datos.alarmas(c)) if (a.optBoolean("pulsera", false) && a.optBoolean("activa", true)) l.add(a);
        java.util.Collections.sort(l, (x, y) -> Long.compare(x.optLong("id"), y.optLong("id")));
        return l;
    }

    /** Escribe en la pulsera TODAS las alarmas marcadas «en la pulsera». Si no está conectada, queda pendiente. */
    static void sincronizarPulsera(Context c, JSONObject cambiada, java.util.function.Consumer<Boolean> cb) {
        Datos.p(c).edit().putBoolean("pulseraPendiente", true).apply();
        Pulsera p = Pulsera.de(c);
        if (!p.lista()) { p.conectar(); if (cb != null) cb.accept(false); return; }
        java.util.List<Archivo.Alarma> lista = new java.util.ArrayList<>();
        int n = 1;
        for (JSONObject a : deLaPulsera(c)) lista.add(archivoDe(c, a, n++));
        byte[] f = Archivo.construir("Single 1", lista);
        p.escribirArchivo("Single 1", f, ok -> {
            if (ok) { Datos.p(c).edit().remove("pulseraPendiente").apply(); Datos.anotar(c, lista.size() + (lista.size() == 1 ? " alarma guardada" : " alarmas guardadas") + " en la pulsera"); }
            if (cb != null) cb.accept(ok);
        });
    }

    /** Trae las alarmas de la pulsera a Mochi (reemplaza las marcadas «en la pulsera»). */
    static void importar(Context c, java.util.function.Consumer<Integer> cb) {
        Pulsera.de(c).leerArchivo("Single 1", f -> {
            if (f == null || !Archivo.crcOk(f)) { if (cb != null) cb.accept(-1); return; }
            java.util.List<Archivo.Alarma> l = Archivo.leerTodas(f);
            java.util.List<JSONObject> todas = Datos.alarmas(c);
            // La pulsera manda: se reemplazan las prendidas por lo que dice la pulsera (las apagadas solo viven en Mochi).
            // Se reusan los id en el mismo orden, para no duplicar una alarma que estés editando justo al reconectar.
            java.util.List<Long> ids = new java.util.ArrayList<>();
            for (JSONObject x : deLaPulsera(c)) ids.add(x.optLong("id"));
            for (int i = todas.size() - 1; i >= 0; i--) if (todas.get(i).optBoolean("pulsera", false) && todas.get(i).optBoolean("activa", true)) todas.remove(i);
            long base = System.currentTimeMillis();
            for (int i = 0; i < l.size(); i++) todas.add(desdePulsera(l.get(i), i < ids.size() ? ids.get(i) : base + i));
            Datos.guardarLista(c, "alarmas", todas);
            Datos.p(c).edit().putBoolean("importado", true).putLong("cambioAlarmas", System.currentTimeMillis()).apply();
            programar(c);
            Pulsera.de(c).log(l.size() + " alarmas leídas de la pulsera");
            if (cb != null) cb.accept(l.size());
        });
    }

    /** Al conectarse la pulsera: reloj en hora; si hay cambios pendientes los manda; y siempre lee lo que tiene la pulsera. */
    static void alConectar(Context c) {
        Pulsera.de(c).ponerReloj();
        if (Datos.p(c).getInt("esquema", 0) < 2) {   // 0.6: días y «activa» corregidos → volver a traer de la pulsera
            java.util.List<JSONObject> todas = Datos.alarmas(c);
            for (int i = todas.size() - 1; i >= 0; i--) if (todas.get(i).optBoolean("pulsera", false)) todas.remove(i);
            Datos.guardarLista(c, "alarmas", todas);
            Datos.p(c).edit().putInt("esquema", 2).putBoolean("importado", false).remove("pulseraPendiente").apply();
        }
        if (Datos.p(c).getBoolean("pulseraPendiente", false)) sincronizarPulsera(c, null, ok -> { if (ok) importar(c, null); });   // si falla, el cambio queda pendiente y no se pisa
        else importar(c, null);
    }

    static void posponer(Context c, long id, int minutos) {
        Datos.p(c).edit().putLong("pospuestaT", System.currentTimeMillis() + minutos * 60000L).putLong("pospuestaId", id).apply();
        programar(c);
    }
    static void limpiarPospuesta(Context c) { Datos.p(c).edit().remove("pospuestaT").remove("pospuestaId").apply(); }

    static String falta(long t) {
        long m = Math.max(0, (t - System.currentTimeMillis()) / 60000);
        if (m < 60) return "en " + m + " min";
        long h = m / 60; m %= 60;
        return "en " + h + " h" + (m > 0 ? " " + m + " min" : "");
    }
}
