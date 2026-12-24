package com.mochi.player;

import android.content.Context;
import android.graphics.Bitmap;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Una película de Muvix Go Florida Talca, lista para mostrar: datos, días, salas y horarios que todavía se pueden comprar.
 * Las pantallas solo pintan lo que sale de aquí. Lee con {@link Muvix} (que cuida al sitio y guarda lo último leído).
 */
public final class Cine {
    private Cine() { }

    public static final String LUGAR = Muvix.CINEMA_NAME;

    /** Una función: la hora y su enlace de compra (null si Muvix no trae uno válido). */
    public static final class Funcion {
        public final String hora, enlace; public final boolean madrugada;
        Funcion(String hora, String enlace) { this.hora = hora; this.enlace = enlace; this.madrugada = hora.compareTo("05:00") < 0; }
    }

    /** Una sala con su formato («Aera Dolby Atmos · 2D doblada») y sus horarios, en orden. */
    public static final class Sala {
        public final String nombre; public final List<Funcion> funciones;
        Sala(String nombre, List<Funcion> funciones) { this.nombre = nombre; this.funciones = funciones; }
    }

    public static final class Dia {
        /** «Hoy», «Mañana» o «Mié 16 dic». */
        public final String nombre; public final int funciones; public final List<Sala> salas;
        Dia(String nombre, int funciones, List<Sala> salas) { this.nombre = nombre; this.funciones = funciones; this.salas = salas; }
    }

    /** [leida]: si ya se leyeron los horarios; si no, son los datos que se conocen de la cartelera. */
    public static final class Ficha {
        public final String clave, titulo, imagen, fondo, datos, sinopsis, personas, estreno, venta, trailer;
        public final boolean preventa, leida; public final List<Dia> dias;
        Ficha(String clave, String titulo, String imagen, String fondo, String datos, String sinopsis, String personas, String estreno, String venta, String trailer,
              boolean preventa, boolean leida, List<Dia> dias) {
            this.clave = clave; this.titulo = titulo; this.imagen = imagen; this.fondo = fondo; this.datos = datos; this.sinopsis = sinopsis; this.personas = personas;
            this.estreno = estreno; this.venta = venta; this.trailer = trailer; this.preventa = preventa; this.leida = leida; this.dias = dias;
        }
    }

    /** Muvix escribe los géneros sin tildes. */
    static String genero(String g) {
        return g.trim().replaceAll("(?i)(\\p{L})cion\\b", "$1ción").replaceAll("(?i)\\bfantasia\\b", "Fantasía").replaceAll("(?i)\\bbiografia\\b", "Biografía");
    }

    /** «14» suelto no se entiende: «+14». */
    static String edad(String r) { String e = r.trim(); return e.matches("\\d+") ? "+" + e : e; }

    /** ¿Es una clave de la cartelera? («avengers doomsday»): solo letras, números y espacios. */
    public static boolean claveValida(String s) { return s != null && s.matches("[a-z0-9][a-z0-9 ]{0,200}"); }

    /**
     * La ficha de [clave]. Sin [red], al instante con lo guardado de la cartelera (null si ya no está). Con [red], lee los
     * horarios de todas sus versiones; si no se pudo, lanza la causa. Fuera del hilo principal.
     */
    public static Ficha ficha(Context c, String clave, boolean red) throws Exception {
        if (!claveValida(clave)) return null;
        Muvix.Home h = Muvix.guardada(c);
        MuvixParse.Movie m = buscar(c, h, clave);
        if (m == null && red) { h = Muvix.home(c, false); m = buscar(c, h, clave); }
        if (m == null) return null;
        return red ? armar(m, unir(c, m), Calendar.getInstance()) : armar(m, null, Calendar.getInstance());
    }

    private static MuvixParse.Movie buscar(Context c, Muvix.Home h, String clave) {
        if (h == null) return null;
        MuvixTmdb.apply(c, h);
        for (List<MuvixParse.Film> l : java.util.Arrays.asList(h.now, h.soon)) for (MuvixParse.Movie m : MuvixParse.group(l)) if (clave.equals(m.key)) return m;
        return null;
    }

    /** Los horarios de todas las versiones de una película (2D, 3D, Infinity Vision…), juntos. */
    static MuvixParse.Detail unir(Context c, MuvixParse.Movie m) throws Exception {
        List<MuvixParse.Detail> ds = new ArrayList<>();
        Exception causa = null;
        boolean alguna = false;
        for (MuvixParse.Film f : m.variants) {
            try { ds.add(Muvix.detail(c, f)); alguna = true; } catch (Exception e) { ds.add(null); causa = e; }
        }
        if (!alguna) throw causa != null ? causa : new Exception("Sin ficha");
        return MuvixParse.merge(m, ds);
    }

    private static final List<String> MESES = java.util.Arrays.asList("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre");

    /** «jueves, 17 de diciembre de 2026»: ¿ese día ya llegó? Si no se entiende la fecha, no. */
    static boolean yaPaso(String fecha, Calendar ahora) {
        java.util.regex.Matcher x = java.util.regex.Pattern.compile("(\\d{1,2}) de (\\p{L}+) de (\\d{4})").matcher(vacio(fecha).toLowerCase(Locale.ROOT));
        if (!x.find()) return false;
        int mes = MESES.indexOf(x.group(2));
        if (mes < 0) return false;
        int dia = Integer.parseInt(x.group(3)) * 10000 + mes * 100 + Integer.parseInt(x.group(1));
        return dia <= ahora.get(Calendar.YEAR) * 10000 + ahora.get(Calendar.MONTH) * 100 + ahora.get(Calendar.DAY_OF_MONTH);
    }

    static Ficha armar(MuvixParse.Movie m, MuvixParse.Detail d, Calendar ahora) {
        MuvixParse.Film f = m.main();
        String fondo = f.tBackdrop != null ? f.tBackdrop : d != null ? d.backdrop : null;
        String imagen = f.tPoster == null && d != null && d.poster != null ? d.poster : m.poster();
        String estreno = d != null && d.release != null ? d.release : m.date;
        // La preventa la dice Muvix, igual que en Inicio. Una fecha que ya pasó no se muestra: confunde.
        if (yaPaso(estreno, ahora)) estreno = null;
        if (d == null) return new Ficha(m.key, m.title, imagen, fondo, m.presale ? "Preventa" : "", vacio(f.tOverview), "", estreno, null, null, m.presale, false, new ArrayList<>());

        List<MuvixParse.Day> quedan = porVenir(d, ahora);
        List<Dia> dias = new ArrayList<>();
        for (MuvixParse.Day day : quedan) {
            List<MuvixParse.Group> gs = new ArrayList<>(day.groups);
            for (MuvixParse.Group g : gs) Collections.sort(g.shows, (x, y) -> x.iso.compareTo(y.iso));
            Collections.sort(gs, (x, y) -> x.shows.get(0).iso.compareTo(y.shows.get(0).iso));
            List<Sala> salas = new ArrayList<>();
            int n = 0;
            for (MuvixParse.Group g : gs) {
                List<Funcion> fs = new ArrayList<>();
                for (MuvixParse.Show s : g.shows) fs.add(new Funcion(s.time, MuvixParse.isBuyUrl(s.buyUrl) ? s.buyUrl : null));
                n += fs.size();
                salas.add(new Sala(sala(g), fs));
            }
            dias.add(new Dia(mayuscula(MuvixParse.dayName(day.date, ahora)), n, salas));
        }

        List<String> datos = new ArrayList<>();
        if (d.minutes > 0) datos.add(d.minutes < 60 ? d.minutes + " min" : d.minutes / 60 + " h " + d.minutes % 60 + " min");
        if (!vacio(d.genre).isEmpty()) datos.add(genero(d.genre));
        if (!vacio(d.rating).isEmpty()) datos.add(edad(d.rating));
        if (f.tRating > 0) datos.add("★ " + String.format(Locale.ROOT, "%.1f", f.tRating));
        datos.addAll(m.rooms);
        if (m.variants.size() > 1) datos.add(m.variants.size() + " versiones");

        String venta;
        if (dias.isEmpty()) venta = d.days.isEmpty() ? "Muvix todavía no publica funciones en Talca" : "Ya pasaron todas las funciones publicadas en Talca";
        else venta = (m.presale ? "Preventa abierta" : "Entradas a la venta") + " · funciones " + MuvixParse.range(con(quedan), ahora);

        List<String> gente = new ArrayList<>();
        if (!vacio(d.director).isEmpty()) gente.add("Dirección: " + d.director);
        if (!vacio(d.actors).isEmpty()) gente.add("Reparto: " + d.actors);
        return new Ficha(m.key, m.title, imagen, fondo, String.join(" · ", datos), vacio(d.synopsis).isEmpty() ? vacio(f.tOverview) : d.synopsis,
                String.join("\n", gente), estreno, venta, deYoutube(d.trailer) ? d.trailer : null, m.presale, true, dias);
    }

    /** Días con funciones que todavía se pueden comprar: en «Hoy» se quitan las que ya pasaron. No cambia lo leído. */
    static List<MuvixParse.Day> porVenir(MuvixParse.Detail d, Calendar ahora) {
        String ya = String.format(Locale.ROOT, "%04d-%02d-%02dT%02d:%02d", ahora.get(Calendar.YEAR), ahora.get(Calendar.MONTH) + 1,
                ahora.get(Calendar.DAY_OF_MONTH), ahora.get(Calendar.HOUR_OF_DAY), ahora.get(Calendar.MINUTE));
        List<MuvixParse.Day> out = new ArrayList<>();
        for (MuvixParse.Day day : d.days) {
            MuvixParse.Day nd = new MuvixParse.Day();
            nd.date = day.date; nd.label = day.label;
            for (MuvixParse.Group g : day.groups) {
                MuvixParse.Group ng = new MuvixParse.Group();
                ng.room = g.room; ng.format = g.format;
                for (MuvixParse.Show s : g.shows) if (s.iso.compareTo(ya) > 0) ng.shows.add(s);
                if (!ng.shows.isEmpty()) nd.groups.add(ng);
            }
            if (!nd.groups.isEmpty()) out.add(nd);
        }
        return out;
    }

    static MuvixParse.Detail con(List<MuvixParse.Day> dias) { MuvixParse.Detail x = new MuvixParse.Detail(); x.days.addAll(dias); return x; }

    /** «Aera Dolby Atmos · 2D doblada · Infinity Vision». */
    static String sala(MuvixParse.Group g) {
        String fmt = g.format == null ? "" : g.format.replace(" | ", " · ");
        String[] p = fmt.split(" · ");
        StringBuilder b = new StringBuilder(g.room);
        if (p.length >= 2) b.append(" · ").append(p[0]).append(" ").append(p[1].toLowerCase(Locale.ROOT));
        else if (!fmt.isEmpty()) b.append(" · ").append(fmt);
        for (int i = 2; i < p.length; i++) b.append(" · ").append(p[i]);
        return b.toString();
    }

    static String mayuscula(String s) { return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private static String vacio(String s) { return s == null ? "" : s; }

    /** Solo se abre un tráiler de YouTube: cualquier otra dirección de la página se ignora. */
    static boolean deYoutube(String u) {
        if (u == null) return false;
        try {
            java.net.URI x = new java.net.URI(u);
            String h = x.getHost();
            return "https".equals(x.getScheme()) && h != null && (h.equals("youtu.be") || h.equals("youtube.com") || h.endsWith(".youtube.com"));
        } catch (Exception e) { return false; }
    }

    /** El código QR de la compra, para pagar en el teléfono; null si el enlace no es de la boletería de Muvix. */
    public static Bitmap qr(String enlace, int px) {
        if (!MuvixParse.isBuyUrl(enlace)) return null;
        try { return Qr.of(enlace, px); } catch (RuntimeException e) { return null; }
    }
}
