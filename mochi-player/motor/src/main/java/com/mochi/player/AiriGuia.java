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
 * Une a Airi con la app: junta lo que la app ya sabe (historial, capítulos nuevos, cartelera), se lo pasa a {@link AiriSabe}
 * y decide cuándo habla según el modo elegido. El historial se lee en segundo plano y se guarda resumido: al dibujar no se
 * abre ningún archivo ni JSON. Todo queda en el aparato (prefs «airi»); lo visto en privado no se anota ni se comenta.
 */
final class AiriGuia {
    static final int NORMAL = AiriCasa.NORMAL, CALLADA = AiriCasa.CALLADA, SIN = AiriCasa.SIN;
    private static final long ENTRE_IDEAS = 75_000L, NOTA_VALE = 45 * AiriSabe.DIA;

    private final PlayerActivity a;
    private final SharedPreferences p;
    private final Random azar = new Random();
    private int modoPuesto, lookPuesto;       // lo que se ve ahora: Ajustes los puede cambiar mientras tanto
    private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "airi-guia"); t.setPriority(Thread.MIN_PRIORITY); return t; });
    // resumen del historial: solo se cambia en el hilo principal
    private List<AiriSabe.Serie> series = new ArrayList<>();
    private int aMedias; private boolean veAnime, prefiereDoblado; private long leidoA;
    private volatile FuenteWeb.Serie ficha;   // la última ficha abierta: ahí se sabe si está en emisión
    private long ultimaIdea, saludoA;
    private String pendiente;                 // la felicitación espera a que se vuelva a una pantalla
    private String linea; private LinearLayout tira; private TextView tiraTexto;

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
        pintarTira(); if (a.tactil != null) a.tactil.verAiri(m != SIN);
        a.updateAiri();
    }

    // ---------------------------------------------------------------- lo que sabe

    /** Relee el historial en segundo plano; después, listo (en el hilo principal, puede ser null). */
    void leer(final Runnable listo) {
        final List<FuenteWeb.Serie> nuevos = a.feed == null ? new ArrayList<>() : a.feed.anime;
        try { io.execute(() -> {
            final Leido x = historial(a, nuevos);
            a.h.post(() -> { series = x.series; aMedias = x.aMedias; veAnime = !x.series.isEmpty(); prefiereDoblado = x.doblado; leidoA = System.currentTimeMillis(); if (listo != null) listo.run(); });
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

    private AiriSabe.Contexto contexto() {
        AiriSabe.Contexto c = new AiriSabe.Contexto();
        c.movil = a.movil; c.veAnime = veAnime; c.saltaPreguntando = "boton".equals(a.modoSaltar()); c.dormirPuesto = dormirPuesto();
        c.iaApagada = !ProveedorIA.permitida(a); c.avisos = a.movil ? Avisos.cuantas(a) : 0; c.hora = hora(); c.mes = Calendar.getInstance().get(Calendar.MONTH) + 1;
        return c;
    }

    // ---------------------------------------------------------------- lo que dice

    private String decir(List<AiriSabe.Frase> l) {
        return AiriCasa.decir(a, l);   // una sola memoria: lo que contó en Inicio no lo repite aquí
    }

    /** Algo útil para un rato libre, según la pantalla que se ve. null = mejor no decir nada (hace un gesto y ya). */
    String idea() {
        long ya = System.currentTimeMillis();
        if (!conversa() || a.isSheetOpen() || ya - ultimaIdea < ENTRE_IDEAS && ya >= ultimaIdea) return null;
        if (ya - leidoA > 5 * AiriSabe.MIN || ya < leidoA) leer(null);   // para la próxima
        List<AiriSabe.Frase> l = new ArrayList<>();
        if (a.home.getVisibility() == View.VISIBLE) inicio(l);
        String t = decir(l);
        if (t != null) ultimaIdea = ya;
        return t;
    }

    private void inicio(List<AiriSabe.Frase> l) {
        if (!a.hayRed()) l.add(new AiriSabe.Frase("sinred", 8, 10 * AiriSabe.MIN, 0, "Estamos sin internet…\nEn cuanto vuelva, seguimos 📡"));
        l.addAll(AiriSabe.deSeries(series, System.currentTimeMillis(), a.movil, prefiereDoblado));
        l.addAll(AiriSabe.funciones(contexto()));
        if (a.feed == null) return;
        AiriCasa.deCine(l, a.feed.nowMovies, a.feed.soonMovies, a.feed::summary);
        AiriCasa.deTmdb(l, a.feed.list("soon"), a.feed.list("trend"));
    }

    /** Al llegar a la portada: felicita si terminó una serie; si no, saluda (una vez cada tanto) y cuenta lo más útil. */
    void llegar() {
        if (modo() == SIN) { pendiente = null; return; }
        leer(() -> {
            if (a.home.getVisibility() != View.VISIBLE || !a.visible) return;
            String f = pendiente; pendiente = null; AiriCasa.felicitar(null);
            if (!conversa()) { linea = null; pintarTira(); return; }
            Calendar k = Calendar.getInstance(); long ya = System.currentTimeMillis();
            boolean saluda = saludoA == 0 || ya < saludoA || ya - saludoA > 4 * AiriSabe.HORA;
            String d = AiriSabe.dato(series), t = f != null ? f
                    : saluda ? AiriSabe.saludo(k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.DAY_OF_MONTH), k.get(Calendar.MONTH) + 1, azar) + "\n" + (d != null ? d : algoCorto())
                    : a.movil ? idea() : null;
            if (f == null && saluda) saludoA = ya;
            if (a.movil) { if (t != null) linea = t; pintarTira(); return; }
            if (t == null) t = d != null ? resumenVideos() : algoCorto();
            a.airiCharla(f != null ? Airi.JUMP : Airi.WAVE, t, 6500);
            a.airiHold = Long.MAX_VALUE / 2;
        });
    }

    private String algoCorto() {
        if (a.feed != null && !a.feed.nowMovies.isEmpty()) return "Hay " + a.feed.nowMovies.size() + " películas en Muvix Talca 🍿";
        return "¿Qué vemos hoy?";
    }

    /** Lo último de la pestaña Videos, o null. */
    String resumenVideos() { String d = AiriSabe.dato(series); return d == null ? null : d + (aMedias > 1 ? "\nTienes " + aMedias + " videos a medias." : ""); }

    // ---------------------------------------------------------------- con un video

    /** Primera imagen. desde: dónde retomó. */
    String alPartir(long desde) {
        pendiente = null; AiriCasa.felicitar(null);
        FuenteWeb.Video v = a.webVideo;
        if (a.privateNow) return a.live ? "¡Estamos en vivo!" : "¡Listo! Que lo disfrutes";
        vioCapitulo(v);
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
        pendiente = AiriSabe.alTerminar(v.serie == null ? FuenteWeb.nombreDe(v.id).replace('-', ' ') : v.serie, v.capitulos.size(), n, em);
        AiriCasa.felicitar(pendiente);   // si al salir se vuelve a Inicio, lo celebra ahí
        return pendiente;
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

    // ---------------------------------------------------------------- celular: una línea dentro del Inicio

    /** Airi chica con su texto al lado. Va en la lista como una fila más: no tapa nada ni recibe toques. */
    View fila(String texto, int gesto) {
        LinearLayout l = new LinearLayout(a); l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(a.dp(10), a.dp(8), a.dp(20), a.dp(4));
        l.addView(new AiriMini(a, gesto, 3), new LinearLayout.LayoutParams(a.dp(46), a.dp(70)));
        TextView t = a.label(texto, 13, Ui.ON_SURFACE); t.setBackground(a.box(Ui.SURFACE_HIGH, 18)); t.setPadding(a.dp(14), a.dp(9), a.dp(14), a.dp(9)); t.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(-2, -2); p2.leftMargin = a.dp(6);
        l.addView(t, p2);
        return l;
    }
    /** La línea del Inicio (se rehace con la portada, pero dice lo mismo hasta la próxima visita). */
    void ponerTira(LinearLayout filas) {
        tira = (LinearLayout) fila(linea == null ? "" : linea, Airi.WAVE); tiraTexto = (TextView) tira.getChildAt(1);
        filas.addView(tira, new LinearLayout.LayoutParams(-1, -2));
        pintarTira();
    }
    private void pintarTira() {
        if (tira == null) return;
        boolean ver = linea != null && conversa();
        if (ver) tiraTexto.setText(linea);
        tira.setVisibility(ver ? View.VISIBLE : View.GONE);
    }

    void cerrar() { io.shutdown(); }
}
