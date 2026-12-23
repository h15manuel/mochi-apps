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
    static final int NORMAL = 0, CALLADA = 1, SIN = 2;
    private static final String[] MODOS = { "Normal", "Callada (solo responde)", "Sin Airi" };
    private static final long ENTRE_IDEAS = 75_000L, NOTA_VALE = 45 * AiriSabe.DIA;

    private final PlayerActivity a;
    private final SharedPreferences p;
    private final AiriSabe.Memoria memoria;
    private final Random azar = new Random();
    private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "airi-guia"); t.setPriority(Thread.MIN_PRIORITY); return t; });
    // resumen del historial: solo se cambia en el hilo principal
    private List<AiriSabe.Serie> series = new ArrayList<>();
    private int aMedias; private boolean veAnime, prefiereDoblado; private long leidoA;
    int favoritos;
    private volatile FuenteWeb.Serie ficha;   // la última ficha abierta: ahí se sabe si está en emisión
    private long ultimaIdea, saludoA;
    private String pendiente;                 // la felicitación espera a que se vuelva a una pantalla
    private String linea; private LinearLayout tira; private TextView tiraTexto;

    AiriGuia(PlayerActivity act) {
        a = act; p = a.getSharedPreferences("airi", 0);
        memoria = AiriSabe.Memoria.leer(p.getString("dicho", ""));
        AiriMini.ponerLook(look());
    }

    // ---------------------------------------------------------------- modo y look

    int modo() { int m = p.getInt("modo", NORMAL); return m < NORMAL || m > SIN ? NORMAL : m; }
    /** ¿Puede hablar por su cuenta? Las respuestas a lo que se hace y los avisos del video salen en todos los modos. */
    boolean conversa() { return modo() == NORMAL; }
    int look() { return AiriLooks.hoy(p.getInt("look", AiriLooks.ORIGINAL)); }

    String resumenAjuste() { return "Airi: " + new String[] { "normal", "callada", "apagada" }[modo()]; }

    /** enPanel: desde los controles del video; si no, ventana de opciones. */
    void menu(final boolean enPanel) {
        List<PlayerActivity.Item> it = new ArrayList<>();
        for (int i = 0; i < MODOS.length; i++) { final int m = i; it.add(new PlayerActivity.Item(MODOS[i], m == modo(), () -> { if (enPanel) a.closePanel(); ponerModo(m); })); }
        if (modo() != SIN) it.add(new PlayerActivity.Item("Look: " + AiriLooks.nombre(p.getInt("look", 0)), false, () -> menuLook(enPanel)));
        if (enPanel) a.showPanel("Airi", it); else a.sheet("Airi", it);
    }
    private void menuLook(boolean enPanel) {
        List<PlayerActivity.Item> it = new ArrayList<>();
        int hoy = p.getInt("look", 0);
        for (int i = AiriLooks.FECHA; i < AiriLooks.NOMBRES.length; i++) {
            final int v = i;
            PlayerActivity.Item x = new PlayerActivity.Item(AiriLooks.nombre(v), v == hoy, () -> { if (enPanel) a.closePanel(); ponerLook(v); });
            if (v == AiriLooks.ORIGINAL) it.add(0, x); else it.add(x);
        }
        if (enPanel) a.showPanel("Look de Airi", it); else a.sheet("Look de Airi", it);
    }
    private void ponerModo(int m) {
        p.edit().putInt("modo", m).apply();
        a.airi.soloGlobo(m == SIN);
        if (!a.movil && m != SIN) a.airi.cargar(look());
        a.airi.hush();
        pintarTira(); if (a.tactil != null) a.tactil.verAiri(m != SIN);
        a.updateAiri();
        if (m == SIN) a.toast("Airi descansa. Vuelve cuando quieras desde aquí mismo");
        else if (a.movil) a.toast(m == NORMAL ? "¡Hola de nuevo!" : "Airi: calladita y contigo");
        else a.airiSay(Airi.WAVE, m == NORMAL ? "¡Aquí estoy! 💜" : "Shh… hablo solo si hace falta 🤫", 3000);
    }
    private void ponerLook(int v) {
        p.edit().putInt("look", v).apply();
        AiriMini.ponerLook(look());
        if (a.movil) { a.toast("Look de Airi: " + AiriLooks.nombre(v)); if (tira != null && tira.getChildCount() > 0) tira.getChildAt(0).invalidate(); }
        else { a.airi.cargar(look()); a.airiSay(Airi.JUMP, "¿Qué tal me queda? 💜", 3500); }
    }

    // ---------------------------------------------------------------- lo que sabe

    /** Relee el historial en segundo plano; después, listo (en el hilo principal, puede ser null). */
    void leer(final Runnable listo) {
        final String rec = a.prefs.getString("recents", "[]"), notas = p.getString("series", "{}");
        final List<FuenteWeb.Serie> nuevos = a.feed == null ? new ArrayList<>() : a.feed.anime;
        try { io.execute(() -> {
            final List<AiriSabe.Serie> l = new ArrayList<>(); int medias = 0; boolean dob = false;
            try {
                JSONObject n = new JSONObject(notas); JSONArray r = new JSONArray(rec); List<JSONObject> todo = new ArrayList<>();
                for (int i = 0; i < r.length(); i++) todo.add(r.getJSONObject(i));
                for (JSONObject o : FuenteWeb.porSerie(todo)) { if (o.optLong("p") > 0) medias++; if (l.size() < 8) { AiriSabe.Serie s = serie(o, n, nuevos); if (s != null) l.add(s); } }
                dob = "DUB".equals(a.getSharedPreferences("web", 0).getString("av1_audio", ""));
            } catch (Exception e) { android.util.Log.w("MochiPlayer", "airi: historial " + e.getClass().getSimpleName()); }
            final int m = medias; final boolean d = dob;
            a.h.post(() -> { series = l; aMedias = m; veAnime = !l.isEmpty(); prefiereDoblado = d; leidoA = System.currentTimeMillis(); if (listo != null) listo.run(); });
        }); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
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

    /** Se abrió una ficha: de las series que ya se siguen, recuerda si está en emisión y hasta dónde va. */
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
        long ya = System.currentTimeMillis();
        AiriSabe.Frase f = AiriSabe.elegir(l, memoria, ya, azar);
        if (f == null) return null;
        memoria.dicho(f.clave, ya);
        p.edit().putString("dicho", memoria.guardar()).apply();
        return f.texto;
    }

    /** Algo útil para un rato libre, según la pantalla que se ve. null = mejor no decir nada (hace un gesto y ya). */
    String idea() {
        long ya = System.currentTimeMillis();
        if (!conversa() || a.isSheetOpen() || a.adminBusy() || ya - ultimaIdea < ENTRE_IDEAS && ya >= ultimaIdea) return null;
        if (ya - leidoA > 5 * AiriSabe.MIN || ya < leidoA) leer(null);   // para la próxima
        List<AiriSabe.Frase> l = new ArrayList<>();
        if (a.cine != null && a.cine.isOpen()) {
            l.add(AiriSabe.consejo("qr", "Elige un horario y te muestro\nel QR para comprar 🎟"));
            l.add(AiriSabe.consejo("aera", "Las salas Aera tienen\nsonido Dolby Atmos 🔊"));
        } else if (a.anime != null && a.anime.isOpen()) {
            l.add(AiriSabe.consejo("visto", "Mantén OK en un capítulo y lo\nmarcas como visto o no visto."));
            l.add(AiriSabe.consejo("temporadas", "En «Temporadas» están las otras\npartes de esta historia, si hay."));
        } else if (a.catalog != null && a.catalog.isOpen()) {
            l.add(AiriSabe.consejo("id", "También puedes buscar por ID:\ntt0903747 2 5 abre T2 E5 🔎"));
            l.add(AiriSabe.consejo("subs", "En Ajustes eliges subtítulos\ny servidor 💬"));
        } else if (a.browser.getVisibility() == View.VISIBLE) {
            l.add(AiriSabe.consejo("favorito", "Mantén OK sobre un canal:\nfavorito o a un grupo tuyo ★"));
            l.add(AiriSabe.consejo("chmas", "Con CH+ y CH− cambias de canal\nsin volver aquí 📺"));
        } else if (a.home.getVisibility() == View.VISIBLE) inicio(l);
        String t = decir(l);
        if (t != null) ultimaIdea = ya;
        return t;
    }

    private void inicio(List<AiriSabe.Frase> l) {
        if (!a.hayRed()) l.add(new AiriSabe.Frase("sinred", 8, 10 * AiriSabe.MIN, 0, "Estamos sin internet…\nEn cuanto vuelva, seguimos 📡"));
        if (a.tab == 1) {
            l.add(favoritos == 0 ? AiriSabe.consejo("sinfav", "Mantén OK sobre un canal\npara dejarlo en favoritos ★")
                    : new AiriSabe.Frase("favs:" + favoritos, 3, 3 * AiriSabe.DIA, 3, "Tienes " + favoritos + (favoritos == 1 ? " canal favorito" : " canales favoritos") + " ★"));
            l.add(AiriSabe.consejo("senal", "En Opciones de una lista\nreviso qué canales tienen señal 🩺"));
            return;
        }
        l.addAll(AiriSabe.deSeries(series, System.currentTimeMillis(), a.movil, prefiereDoblado));
        l.addAll(AiriSabe.funciones(contexto()));
        if (a.tab == 2) {
            if (aMedias > 1) l.add(new AiriSabe.Frase("medias", 3, 2 * AiriSabe.DIA, 4, "Tienes " + aMedias + " videos a medias.\nOK y sigues donde quedaste ▶"));
            l.add(AiriSabe.consejo("enlace", "Pega un enlace m3u8 o mp4\ny lo abro al tiro 🔗"));
            return;
        }
        if (a.feed == null) return;
        for (MuvixParse.Movie m : a.feed.nowMovies) {
            if (m.presale) l.add(new AiriSabe.Frase("pre:" + m.key, 3, 2 * AiriSabe.DIA, 3, AiriSabe.con("", m.title, "") + "\nya está en preventa en Muvix 🎟"));
            String s = a.feed.summary(m);
            if (s != null && s.startsWith("Hoy")) l.add(new AiriSabe.Frase("hoy:" + m.key, 3, AiriSabe.DIA, 3, AiriSabe.con("", m.title, "") + "\n" + s + " 🍿"));
        }
        for (int i = 0; i < a.feed.soonMovies.size() && i < 4; i++) {
            MuvixParse.Movie m = a.feed.soonMovies.get(i);
            l.add(new AiriSabe.Frase("est:" + m.key, 3, 2 * AiriSabe.DIA, 3, "El " + Muvix.shortDate(m.date) + " llega a Muvix\n" + AiriSabe.con("", m.title, " 🎬")));
        }
        Calendar k = Calendar.getInstance();
        for (Catalog.Title t : a.feed.list("soon")) l.add(AiriSabe.estreno(t.id, t.name, AiriSabe.dias(t.date, k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH))));
        List<Catalog.Title> tr = a.feed.list("trend");
        if (!tr.isEmpty()) l.add(new AiriSabe.Frase("top:" + tr.get(0).id, 3, 3 * AiriSabe.DIA, 2, "Lo más visto de la semana:\n" + AiriSabe.con("", tr.get(0).name, " 🔥")));
    }

    /** Al llegar a la portada: felicita si terminó una serie; si no, saluda (una vez cada tanto) y cuenta lo más útil. */
    void llegar() {
        if (modo() == SIN) { pendiente = null; return; }
        leer(() -> {
            if (a.home.getVisibility() != View.VISIBLE || !a.visible) return;
            String f = pendiente; pendiente = null;
            if (!conversa()) { linea = null; pintarTira(); return; }
            Calendar k = Calendar.getInstance(); long ya = System.currentTimeMillis();
            boolean saluda = saludoA == 0 || ya < saludoA || ya - saludoA > 4 * AiriSabe.HORA;
            String d = AiriSabe.dato(series), t = f != null ? f
                    : saluda ? AiriSabe.saludo(k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.DAY_OF_MONTH), k.get(Calendar.MONTH) + 1, azar) + "\n" + (d != null ? d : algoCorto())
                    : a.movil ? idea() : null;
            if (!a.movil && f == null && a.adminBusy()) { a.adminProgress(); return; }   // está revisando canales: saluda la próxima
            if (f == null && saluda) saludoA = ya;
            if (a.movil) { if (t != null) linea = t; pintarTira(); return; }
            if (t == null) t = a.tab == 0 && d != null ? resumenVideos() : a.tabSummary(a.tab);
            a.airiCharla(f != null ? Airi.JUMP : Airi.WAVE, t, 6500);
            a.airiHold = Long.MAX_VALUE / 2;
        });
    }

    private String algoCorto() {
        if (a.feed != null && !a.feed.nowMovies.isEmpty()) return "Hay " + a.feed.nowMovies.size() + " películas en Muvix Talca 🍿";
        return favoritos > 0 ? "Tus canales favoritos están en IPTV ★" : "¿Qué vemos hoy?";
    }

    /** Volvió a la ficha del anime (tele): ahí también felicita. */
    void enFicha() { if (a.movil) return; String f = pendiente; pendiente = null; if (f != null) a.airiCharla(Airi.JUMP, f, 6500); }

    /** Lo último de la pestaña Videos, o null. */
    String resumenVideos() { String d = AiriSabe.dato(series); return d == null ? null : d + (aMedias > 1 ? "\nTienes " + aMedias + " videos a medias." : ""); }

    // ---------------------------------------------------------------- con un video

    /** Primera imagen. desde: dónde retomó. */
    String alPartir(long desde) {
        pendiente = null;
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
        if (o != null && o.que == Saltos.SALTAR && o.clave.endsWith("op")) l.add(AiriSabe.funcion("salto", "Cuando parte el opening, OK lo salta.\nEn «Opening» eliges que salte solo."));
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
        return pendiente = AiriSabe.alTerminar(v.serie == null ? FuenteWeb.nombreDe(v.id).replace('-', ' ') : v.serie, v.capitulos.size(), n, em);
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
