package com.mochi.player;

import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Une a Airi con la app: junta lo que la app ya sabe de la serie que se ve, se lo pasa a {@link AiriSabe}
 * y decide cuándo habla según el modo elegido. El historial se lee en segundo plano y se guarda resumido: al dibujar no se
 * abre ningún archivo ni JSON. Todo queda en el aparato (prefs «airi»); lo visto en privado no se anota ni se comenta.
 */
final class AiriGuia {
    static final int NORMAL = AiriCasa.NORMAL, CALLADA = AiriCasa.CALLADA, SIN = AiriCasa.SIN;
    private static final long NOTA_VALE = 45 * AiriSabe.DIA;

    private final PlayerActivity a;
    private final SharedPreferences p;
    private int modoPuesto, lookPuesto;       // lo que se ve ahora: Ajustes los puede cambiar mientras tanto
    private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "airi-guia"); t.setPriority(Thread.MIN_PRIORITY); return t; });
    // resumen del historial: solo se cambia en el hilo principal
    private List<AiriSabe.Serie> series = new ArrayList<>();
    private boolean prefiereDoblado;
    private volatile FuenteWeb.Serie ficha;   // la última ficha abierta: ahí se sabe si está en emisión

    AiriGuia(PlayerActivity act) {
        a = act; p = a.getSharedPreferences("airi", 0);
        modoPuesto = modo(); lookPuesto = look();
        AiriMini.ponerLook(lookPuesto);
    }

    // ---------------------------------------------------------------- modo y look

    int modo() { return AiriCasa.modo(a); }
    /** ¿Puede hablar por su cuenta? Las respuestas a lo que se hace y los avisos del video salen en todos los modos. */
    boolean conversa() { return modo() == NORMAL; }
    int look() { return AiriLooks.hoy(AiriCasa.look(a)); }

    /** Se vuelve al reproductor: si en Ajustes cambió cuánto habla o su look, se nota aquí. */
    void alDia() {
        int m = modo(), l = look();
        if (a.airi == null || m == modoPuesto && l == lookPuesto) return;
        modoPuesto = m; lookPuesto = l;
        AiriMini.ponerLook(l);
        a.airi.soloGlobo(m == SIN);
        if (!a.movil && m != SIN) a.airi.cargar(l);
        a.airi.hush();
        if (a.tactil != null) a.tactil.verAiri(m != SIN);
        a.updateAiri();
    }

    // ---------------------------------------------------------------- lo que sabe

    /** Relee el historial en segundo plano (después de anotar el capítulo que partió). */
    private void leer() {
        try { io.execute(() -> {
            final Leido x = historial(a, Novedades.guardadas(a));
            a.h.post(() -> { series = x.series; prefiereDoblado = x.doblado; });
        }); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    /** El historial resumido, para el reproductor y para Inicio ({@link AiriCasa}). */
    static final class Leido { final List<AiriSabe.Serie> series = new ArrayList<>(); int aMedias; boolean doblado; }
    /** Lee del disco: nunca en el hilo principal. */
    static Leido historial(android.content.Context c, List<FuenteWeb.Serie> nuevos) {
        Leido x = new Leido();
        try {
            JSONObject n = new JSONObject(c.getSharedPreferences("airi", 0).getString("series", "{}"));
            JSONArray r = new JSONArray(c.getSharedPreferences("p", 0).getString("recents", "[]")); List<JSONObject> todo = new ArrayList<>();
            for (int i = 0; i < r.length(); i++) todo.add(r.getJSONObject(i));
            for (JSONObject o : FuenteWeb.porSerie(todo)) { if (o.optLong("p") > 0) x.aMedias++; if (x.series.size() < 8) { AiriSabe.Serie s = serie(o, n, nuevos); if (s != null) x.series.add(s); } }
            x.doblado = Preferencias.DUB.equals(Preferencias.audio(c, "av1_audio"));
        } catch (Exception e) { android.util.Log.w("MochiPlayer", "airi: historial " + e.getClass().getSimpleName()); }
        return x;
    }

    /** Una tarjeta de «Seguir viendo» en limpio; null si no es de un sitio con series. */
    private static AiriSabe.Serie serie(JSONObject o, JSONObject notas, List<FuenteWeb.Serie> nuevos) {
        String u = o.optString("u"), t = FuenteWeb.titulo(u, o.optString("t")); FuenteWeb f = FuenteWeb.de(u);
        if (f == null) return null;
        AiriSabe.Serie s = new AiriSabe.Serie();
        s.clave = FuenteWeb.serieDe(u);
        try { s.cap = f.capituloDelEnlace(u); } catch (RuntimeException e) { return null; }
        JSONObject n = notas.optJSONObject(s.clave);
        int k = t.lastIndexOf(" · ");
        s.titulo = n != null && !n.optString("t").isEmpty() ? n.optString("t") : k > 0 ? t.substring(0, k) : t;
        s.pos = o.optLong("p"); s.dur = o.optLong("d"); s.cuando = o.optLong("w");
        s.visto = !o.optBoolean("sig") && s.pos <= 0 && s.dur > 0 && o.optBoolean("fin", true);
        if (n != null) {
            s.ultimo = n.optDouble("n", -1); s.doblada = n.optBoolean("dob");
            if (n.has("em") && System.currentTimeMillis() - n.optLong("ew") < NOTA_VALE) s.emision = n.optBoolean("em");
        }
        for (FuenteWeb.Serie x : nuevos) if (x.id.equals(s.clave) && x.numero > s.nuevo) s.nuevo = x.numero;
        if (s.nuevo > s.ultimo) s.ultimo = s.nuevo;
        return s;
    }

    /** Se leyó la serie de lo que se ve: de las que ya se siguen, recuerda si está en emisión y hasta dónde va. */
    void vioFicha(FuenteWeb.Serie x) {
        ficha = x;
        for (AiriSabe.Serie s : series) if (s.clave.equals(x.id)) { anotar(x.id, x.titulo, x.ultimo(), null); return; }
    }
    /** Partió un capítulo: título de verdad, cuál es el último y si está doblado. Nada si es privado. */
    void vioCapitulo(FuenteWeb.Video v) {
        if (v == null || v.id == null || a.privateNow) return;
        double u = v.numero; for (double d : v.capitulos) u = Math.max(u, d);
        anotar(v.id, v.serie, u, v.audios.containsKey("DUB") && v.audios.size() > 1);
    }
    private void anotar(final String clave, final String titulo, final double ultimo, final Boolean doblada) {
        final FuenteWeb.Serie x = ficha;
        try { io.execute(() -> {
            try {
                JSONObject t = new JSONObject(p.getString("series", "{}")), o = t.optJSONObject(clave);
                if (o == null) o = new JSONObject();
                long ya = System.currentTimeMillis();
                if (titulo != null && !titulo.isEmpty()) o.put("t", titulo);
                if (ultimo >= 0) o.put("n", ultimo);
                if (doblada != null) o.put("dob", doblada);
                if (x != null && clave.equals(x.id)) o.put("em", x.emision).put("ew", ya);
                t.put(clave, o.put("w", ya));
                while (t.length() > 40) {   // solo las últimas
                    String viejo = null; long w = Long.MAX_VALUE;
                    for (Iterator<String> i = t.keys(); i.hasNext();) { String k = i.next(); JSONObject y = t.optJSONObject(k); long q = y == null ? 0 : y.optLong("w"); if (q < w) { w = q; viejo = k; } }
                    if (viejo == null) break;
                    t.remove(viejo);
                }
                p.edit().putString("series", t.toString()).apply();
            } catch (Exception e) { android.util.Log.w("MochiPlayer", "airi: notas " + e.getClass().getSimpleName()); }
        }); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    private static int hora() { return Calendar.getInstance().get(Calendar.HOUR_OF_DAY); }
    private boolean dormirPuesto() { return !"apagado".equals(a.textoDormir()); }

    // ---------------------------------------------------------------- lo que dice

    private String decir(List<AiriSabe.Frase> l) {
        return AiriCasa.decir(a, l);   // una sola memoria: lo que contó en Inicio no lo repite aquí
    }

    // ---------------------------------------------------------------- con un video

    /** Primera imagen. desde: dónde retomó. */
    String alPartir(long desde) {
        AiriCasa.felicitar(null);
        FuenteWeb.Video v = a.webVideo;
        if (a.privateNow) return a.live ? "¡Estamos en vivo!" : "¡Listo! Que lo disfrutes";
        vioCapitulo(v);
        leer();
        boolean noche = false;
        if (!a.movil && conversa() && !a.live && AiriSabe.tarde(hora()) && !dormirPuesto()) {
            List<AiriSabe.Frase> l = new ArrayList<>();
            l.add(new AiriSabe.Frase("noche", 5, 18 * AiriSabe.HORA, 5, ""));
            noche = decir(l) != null;
        }
        return AiriSabe.alPartir(a.live, desde, v != null, v != null && v.siguiente == null && v.capitulos.size() > 1, noche);
    }

    String enPausa() {
        FuenteWeb.Video v = a.privateNow ? null : a.webVideo;
        return a.player == null ? "En pausa. Te espero aquí." : AiriSabe.enPausa(a.live, a.player.getCurrentPosition(), a.player.getDuration(), v == null ? -1 : v.numero);
    }

    /** Se abrieron los controles (en la tele Airi ya aparece con ellos): el momento de explicar lo que está ahí mismo. */
    void alAbrirControles() {
        if (a.movil || !conversa() || a.privateNow || a.live || a.airiBusy || a.airi.talking() || a.player == null || !a.player.isPlaying()) return;
        List<AiriSabe.Frase> l = new ArrayList<>();
        Saltos.Oferta o = a.oferta(true);
        if (o != null && o.que == Saltos.SALTAR && o.clave.endsWith("op")) l.add(AiriSabe.funcion("salto", "Cuando parte el opening, OK lo salta.\nEn «Más» eliges que salte solo."));
        else if (a.webVideo != null && a.webVideo.audios.size() > 1 && !prefiereDoblado) l.add(AiriSabe.funcion("audio", "Este capítulo está en dos idiomas:\nelige en «Idioma» y lo recuerdo 🎙"));
        String t = decir(l);
        if (t != null) a.airiCharla(Airi.REVIEW, t, 5000);
    }

    /** El video terminó, o se salió en los créditos: si era el último capítulo, hay algo que celebrar. Devuelve qué decir ahora, o null. */
    String alTerminar() {
        FuenteWeb.Video v = a.webVideo;
        if (v == null || v.id == null || v.siguiente != null || a.privateNow || !conversa() || a.player == null) return null;
        long d = a.player.getDuration();
        if (d <= 300_000 || a.player.getCurrentPosition() < d - 120_000) return null;
        FuenteWeb.Serie x = ficha; Boolean em = x != null && v.id.equals(x.id) ? (Boolean) x.emision : null;
        for (AiriSabe.Serie s : series) if (em == null && v.id.equals(s.clave)) em = s.emision;
        java.util.Set<String> vistos = a.vistos(v.id);   // este capítulo se marca recién al guardar
        int n = vistos.size() + (vistos.contains(FuenteWeb.numero(v.numero)) ? 0 : 1);
        String t = AiriSabe.alTerminar(v.serie == null ? FuenteWeb.nombreDe(v.id).replace('-', ' ') : v.serie, v.capitulos.size(), n, em);
        AiriCasa.felicitar(t);   // al salir, lo celebra en Inicio
        return t;
    }

    /** Alguien tocó algo y Airi estaba dormida. */
    void desperto() {
        a.airi.play(Airi.JUMP, true, Airi.IDLE);
        if (!conversa()) return;
        List<AiriSabe.Frase> l = new ArrayList<>();
        l.add(new AiriSabe.Frase("despierta", 1, 6 * AiriSabe.HORA, 0, "¡Ay! Me quedé dormida 😳"));
        String t = decir(l);
        if (t != null) a.airiCharla(Airi.JUMP, t, 2200);
    }

    void cerrar() { io.shutdown(); }
}
