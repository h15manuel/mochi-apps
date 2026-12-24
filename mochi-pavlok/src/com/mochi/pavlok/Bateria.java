package com.mochi.pavlok;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.ArrayDeque;

/**
 * Batería de la pulsera con lógica:
 *  - La pulsera avisa sola cada ~15-30 s por 156e0000/0001: [mV LE 2 B][% ][estado] (además del 2a19 estándar).
 *  - El % de la pulsera sale del voltaje: sube de golpe al enchufarla y baja de golpe al sacarla.
 *    Por eso se detecta la carga por el voltaje (o por el byte de estado si la pulsera lo marca)
 *    y el % mostrado no sube mientras se descarga ni baja mientras carga.
 *  - Avisos: batería baja (20 %), muy baja (10 %), cargando y carga completa.
 */
class Bateria {
    static final String CANAL = "bateria";
    static final int ID = 9;

    private static Bateria yo;
    static synchronized Bateria de(Context c) { if (yo == null) yo = new Bateria(c.getApplicationContext()); return yo; }

    private final Context ctx;
    private final SharedPreferences pr;
    int mv = -1, crudo = -1, mostrado = -1, estadoByte = -1;
    boolean cargando = false, completa = false;
    private long desde = 0;
    private int subidas = 0;
    private final ArrayDeque<long[]> hist = new ArrayDeque<>();   // {tiempo, mV}

    private Bateria(Context c) {
        ctx = c;
        pr = c.getSharedPreferences("bateria", 0);
        mostrado = pr.getInt("mostrado", -1);
        cargando = pr.getBoolean("cargando", false);
        desde = pr.getLong("desde", 0);
        completa = cargando && pr.getBoolean("completa", false);
    }

    /** Aviso detallado de la pulsera. */
    synchronized void detalle(int mvNuevo, int pct, int estado) {
        long ahora = System.currentTimeMillis();
        Pulsera p = Pulsera.de(ctx);
        if (estado != estadoByte) { if (estadoByte >= 0 || estado != 0) p.log("Batería: byte de estado " + estadoByte + " → " + estado + " (" + mvNuevo + " mV, " + pct + " %)"); estadoByte = estado; }
        mv = mvNuevo;
        hist.addLast(new long[]{ahora, mvNuevo});
        while (!hist.isEmpty() && ahora - hist.peekFirst()[0] > 5 * 60000) hist.removeFirst();
        long min = Long.MAX_VALUE, max = 0;
        for (long[] x : hist) { min = Math.min(min, x[1]); max = Math.max(max, x[1]); }

        boolean antes = cargando;
        // El 4.º byte de la pulsera: 0 = sin cargador (siempre 0 en horas de uso), distinto de 0 = en el cargador.
        cargando = estado != 0;
        if (cargando != antes) {
            hist.clear(); hist.addLast(new long[]{ahora, mvNuevo});
            desde = ahora; subidas = 0; pr.edit().putLong("desde", ahora).apply();
            p.log(cargando ? "Batería: se está cargando (" + mvNuevo + " mV)" : "Batería: se sacó del cargador (" + mvNuevo + " mV)");
            mostrado = pct;   // al cambiar de modo se acepta el valor nuevo tal cual
            if (cargando) { completa = false; pr.edit().putBoolean("completa", false).apply(); }
            avisoCambio(cargando);
        }
        nivel(pct, ahora);
    }

    // ---- medición del consumo
    private long ultimaFila = 0; private int ultimoPctFila = -1;
    /** Anota una fila en Android/data/com.mochi.pavlok/files/bateria.csv cuando cambia el % o cada 15 min. */
    private void anotar(long ahora) {
        if (mostrado < 0 || mv < 0) return;
        if (mostrado == ultimoPctFila && ahora - ultimaFila < 15 * 60000) return;
        ultimaFila = ahora; ultimoPctFila = mostrado;
        Pulsera p = Pulsera.de(ctx);
        String fila = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new java.util.Date(ahora)) + ","
            + mv + "," + crudo + "," + mostrado + "," + (cargando ? 1 : 0) + "," + estadoByte + "," + p.estimulos + "," + (p.lista() ? 1 : 0) + "\n";
        try {
            java.io.File d = ctx.getExternalFilesDir(null);
            java.io.File f = new java.io.File(d, "bateria.csv");
            boolean nuevo = !f.exists();
            if (f.length() > 400000) { f.delete(); nuevo = true; }
            try (java.io.FileWriter w = new java.io.FileWriter(f, true)) {
                if (nuevo) w.write("fecha,mV,pulsera_pct,mostrado_pct,cargando,estado,estimulos,conectada\n");
                w.write(fila);
            }
        } catch (Throwable t) { }
        // Tasa de descarga: desde que se sacó del cargador (o desde que hay datos).
        if (cargando) { pr.edit().remove("t0").remove("p0").apply(); return; }
        // Se empieza a medir 30 min después de sacarla del cargador (al principio el % cae de golpe unos puntos).
        if (!pr.contains("t0") && ahora - desde > 30 * 60000) pr.edit().putLong("t0", ahora).putInt("p0", mostrado).apply();
    }

    /** «gasta ≈ 3,1 %/h · dura ≈ 1,3 días» si hay al menos 3 h y 3 % de datos sin cargador. */
    synchronized String consumo() {
        if (cargando || !pr.contains("t0") || mostrado < 0) return "";
        double h = (System.currentTimeMillis() - pr.getLong("t0", 0)) / 3600000.0;
        int baj = pr.getInt("p0", mostrado) - mostrado;
        if (h < 3 || baj < 3) return "midiendo el consumo (" + String.format("%.1f", h) + " h)";
        double tasa = baj / h;
        return String.format("gasta ≈ %.1f %%/h · carga completa dura ≈ %.1f días", tasa, 100 / tasa / 24);
    }

    /** Nivel estándar 2a19 (lectura o aviso). */
    synchronized void nivel(int pct) { nivel(pct, System.currentTimeMillis()); }

    private void nivel(int pct, long ahora) {
        if (pct < 0 || pct > 100) return;
        crudo = pct;
        if (mostrado < 0) mostrado = pct;
        else if (cargando) {
            if (pct > mostrado) mostrado = pct;            // cargando: solo sube
        } else {
            if (pct < mostrado) { mostrado = pct; subidas = 0; }   // descargando: solo baja
            else if (pct >= mostrado + 3 && ++subidas >= 4) { mostrado = pct; subidas = 0; }   // salvo que se mantenga más alto un rato
            else if (pct <= mostrado) subidas = 0;
        }
        // Carga completa: el % llegó a 100 y el voltaje ya no sube.
        if (cargando && !completa && mostrado >= 100 && ahora - desde > 10 * 60000) {
            completa = true; pr.edit().putBoolean("completa", true).apply();
            Pulsera.de(ctx).log("Batería: carga completa (" + mv + " mV)");
            avisar("Pulsera cargada", "Batería al 100 %. Ya puedes sacarla del cargador.", true);
        }
        if (!cargando) revisarBaja();
        anotar(ahora);
        pr.edit().putInt("mostrado", mostrado).putBoolean("cargando", cargando).apply();
    }

    private void revisarBaja() {
        int ya = pr.getInt("avisada", 101);   // último umbral avisado en esta descarga
        if (mostrado >= 30 && ya <= 20) { pr.edit().putInt("avisada", 101).apply(); return; }
        if (mostrado <= 10 && ya > 10) {
            pr.edit().putInt("avisada", 10).apply();
            avisar("Batería de la pulsera muy baja: " + mostrado + " %", "Cárgala pronto: sin batería no suenan las alarmas ni los avisos.", true);
        } else if (mostrado <= 20 && ya > 20) {
            pr.edit().putInt("avisada", 20).apply();
            avisar("Batería de la pulsera baja: " + mostrado + " %", "Conviene cargarla antes de la próxima alarma.", true);
        }
    }

    private void avisoCambio(boolean carga) {
        if (carga) { pr.edit().putInt("avisada", 101).apply(); avisar("Pulsera cargando", "Te aviso cuando llegue al 100 %.", false); }
        else quitar();
    }

    private void avisar(String titulo, String texto, boolean sonar) {
        try {
            Servicio.canales(ctx);
            PendingIntent abrir = PendingIntent.getActivity(ctx, 0, new Intent(ctx, Principal.class), PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(ctx, CANAL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                .setContentTitle(titulo).setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setContentIntent(abrir).setAutoCancel(true)
                .setOnlyAlertOnce(!sonar)
                .build();
            ctx.getSystemService(NotificationManager.class).notify(ID, n);
        } catch (Throwable t) { }
    }
    private void quitar() { try { ctx.getSystemService(NotificationManager.class).cancel(ID); } catch (Throwable t) { } }

    /** Texto corto para el estado: «batería 87 %», «cargando · 64 %», «cargada · 100 %». */
    synchronized String texto() {
        if (mostrado < 0) return "";
        if (cargando) return completa ? "cargada · 100 %" : "cargando · " + mostrado + " %";
        return "batería " + mostrado + " %";
    }
}
