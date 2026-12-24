package com.mochi.player;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 5.2: qué ofrecer mientras se ve un capítulo: saltar el opening, el resumen o el ending (con los tiempos que la gente anota
 * en AniSkip), pasar al siguiente, o deshacer un salto. A AniSkip solo se le manda el número de MyAnimeList de la serie, el
 * capítulo y lo que dura. Sin tiempos anotados, queda el salto fijo de 85 s en los primeros minutos.
 */
final class Saltos {
    static final int SALTAR = 1, SIGUIENTE = 2, FIJO = 3, DESHACER = 4;
    static final long FIJO_MS = 85000, ULTIMO = 90000, CUENTA = 15000, DESHACER_MS = 7000;

    static String reloj(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    static final class Tramo {
        final String tipo; final long ini, fin;
        Tramo(String tipo, long ini, long fin) { this.tipo = tipo; this.ini = ini; this.fin = fin; }
        // «mixed-op» contiene «ed»: se mira cómo termina
        boolean op() { return tipo.endsWith("op"); }
        boolean ed() { return tipo.endsWith("-ed") || tipo.equals("ed"); }
        String nombre() { return op() ? "opening" : ed() ? "ending" : "resumen"; }
    }
    static final class Oferta {
        final int que; final String clave, texto; final long a;   // a: a qué punto lleva
        Oferta(int que, String clave, String texto, long a) { this.que = que; this.clave = clave; this.texto = texto; this.a = a; }
    }

    volatile List<Tramo> tramos = new ArrayList<>();
    /** Lo que se ocultó o ya se usó en este capítulo. */
    final Set<String> ocultas = new HashSet<>();
    boolean pedido;
    long volverA = -1, volverHasta;

    void reiniciar() { tramos = new ArrayList<>(); ocultas.clear(); pedido = false; volverA = -1; }

    /** Se saltó desde «de»: por unos segundos se puede volver. Varios saltos seguidos vuelven al primero. */
    void saltoDesde(long de, long a, long ahora) {
        if (volverA >= 0 && ahora < volverHasta) { volverHasta = ahora + DESHACER_MS; if (Math.abs(volverA - a) < 30000) volverA = -1; return; }
        if (Math.abs(a - de) < 30000) return;
        volverA = de; volverHasta = ahora + DESHACER_MS;
    }
    Oferta deshacer(long ahora) { return volverA < 0 || ahora >= volverHasta ? null : new Oferta(DESHACER, "volver", "Volver a " + reloj(volverA), volverA); }

    /** Lo que corresponde ofrecer ahora, o null. conControles: los botones están a la vista. */
    Oferta ahora(long pos, long dur, boolean haySiguiente, boolean conControles) {
        if (dur <= 0) return null;
        boolean ed = false;
        for (Tramo t : tramos) {
            ed |= t.ed();
            if (pos < t.ini || pos > t.fin - 3000 || ocultas.contains(t.tipo)) continue;
            if (t.ed() && haySiguiente && dur - t.fin < 20000) return siguiente(pos, dur);   // después del ending no viene nada
            if (pos - t.ini > 10000 && !conControles) continue;   // a los 10 s se quita; vuelve con los controles
            return new Oferta(SALTAR, t.tipo, "Saltar " + t.nombre(), t.fin);
        }
        if (haySiguiente && dur > 300000 && dur - pos < (ed ? 20000 : ULTIMO)) return siguiente(pos, dur);
        if (tramos.isEmpty() && conControles && pos < 360000 && dur > 900000 && !ocultas.contains("fijo")) return new Oferta(FIJO, "fijo", "Saltar opening", pos + FIJO_MS);
        return null;
    }
    private Oferta siguiente(long pos, long dur) {
        if (ocultas.contains("sig")) return null;
        long q = dur - pos;
        return new Oferta(SIGUIENTE, "sig", q <= CUENTA ? "Siguiente en " + Math.max(1, (q + 999) / 1000) + " s" : "Siguiente capítulo", 0);
    }

    // ---------------------------------------------------------------- AniSkip

    /** Tramos de un capítulo; vacía si nadie los ha anotado. Usa la red. */
    static List<Tramo> pedir(long mal, double cap, long durMs) throws Exception {
        if (mal <= 0 || cap < 1 || cap != Math.rint(cap)) return new ArrayList<>();
        String u = "https://api.aniskip.com/v2/skip-times/" + mal + "/" + (long) cap + "?types[]=op&types[]=ed&types[]=mixed-op&types[]=mixed-ed&types[]=recap&episodeLength=" + durMs / 1000;
        HttpURLConnection c = (HttpURLConnection) new URL(u.replace("[", "%5B").replace("]", "%5D")).openConnection();
        try {
            c.setConnectTimeout(8000); c.setReadTimeout(8000);
            if (c.getResponseCode() == 404) return new ArrayList<>();
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0 && o.size() < 65536; ) o.write(b, 0, n);
                return leer(o.toString("UTF-8"), durMs);
            }
        } finally { c.disconnect(); }
    }

    /** Solo tramos con sentido, de una versión del capítulo que dure lo mismo (±8 s): si no, los tiempos estarían corridos. */
    static List<Tramo> leer(String json, long durMs) throws Exception {
        List<Tramo> l = new ArrayList<>();
        JSONArray a = new JSONObject(json).optJSONArray("results");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i), t = o.getJSONObject("interval");
            Tramo x = tramo(o.optString("skipType"), t.getDouble("startTime"), t.getDouble("endTime"), o.optDouble("episodeLength", 0), durMs);
            if (x == null) continue;
            boolean ya = false; for (Tramo y : l) ya |= y.tipo.equals(x.tipo);
            if (!ya) l.add(x);
        }
        return l;
    }
    static Tramo tramo(String tipo, double ini, double fin, double largo, long durMs) {
        if (!tipo.matches("(mixed-)?(op|ed)|recap") || ini < 0 || fin - ini < 10 || fin - ini > 300 || ini * 1000 > durMs) return null;
        if (largo > 0 && Math.abs(largo * 1000 - durMs) > 8000) return null;
        return new Tramo(tipo, Math.round(ini * 1000), Math.min(durMs - 500, Math.round(fin * 1000)));
    }
}
