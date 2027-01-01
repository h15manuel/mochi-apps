package com.mochi.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

/**
 * Airi en Mochi Play: lo que muestran Inicio, la ficha de cine y Ajustes. Es la misma del reproductor: único dueño de cuánto
 * habla, su look y lo que ya dijo (así no se repite de una pantalla a otra). Nada de esto sale del aparato.
 */
public final class AiriCasa {
    private AiriCasa() { }
    public static final int NORMAL = 0, CALLADA = 1, SIN = 2;
    /** Gestos. */
    public static final int SALUDA = Airi.WAVE, SALTA = Airi.JUMP;
    /** Lo que dice en Ajustes al cambiarla. */
    public static final String HOLA = "¡Hola! Aquí estoy 💜", DE_NUEVO = "¡Hola de nuevo! 💜", CALLADITA = "Shh… hablo solo si me tocas 🤫", LOOK_NUEVO = "¿Qué tal me queda? 💜";
    private static final long DURA = 10 * AiriSabe.MIN;
    private static final Random AZAR = new Random();

    /** Lo que dice y con qué gesto. [texto] null = nada. */
    public static final class Dicho {
        public final String texto; public final int gesto;
        Dicho(String texto, int gesto) { this.texto = texto; this.gesto = gesto; }
    }
    /** Un capítulo que se emite hoy de algo que estás viendo. */
    public static final class Hoy {
        final String clave, titulo, hora; final int episodio;
        public Hoy(String clave, String titulo, int episodio, String hora) { this.clave = clave; this.titulo = titulo; this.episodio = episodio; this.hora = hora; }
    }

    // ---------------------------------------------------------------- modo y look

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("airi", 0); }
    public static int modo(Context c) { int m = p(c).getInt("modo", NORMAL); return m < NORMAL || m > SIN ? NORMAL : m; }
    public static void ponerModo(Context c, int m) { if (m >= NORMAL && m <= SIN) p(c).edit().putInt("modo", m).apply(); }

    /** El elegido (-1 = según la fecha). */
    public static int look(Context c) { return p(c).getInt("look", AiriLooks.ORIGINAL); }
    public static void ponerLook(Context c, int v) {
        if (v < AiriLooks.FECHA || v >= AiriLooks.NOMBRES.length) return;
        p(c).edit().putInt("look", v).apply();
        AiriMini.ponerLook(AiriLooks.hoy(v));
    }
    public static int[] looks() {
        int[] l = new int[AiriLooks.NOMBRES.length + 1];
        l[1] = AiriLooks.FECHA;   // primero el original, después «según la fecha» y el resto
        for (int i = 1; i < AiriLooks.NOMBRES.length; i++) l[i + 1] = i;
        return l;
    }
    public static String nombreLook(int v) { return AiriLooks.nombre(v); }

    /** Su figura. Repite el gesto [vueltas] veces y se queda tranquila; [fija]: no se mueve. Solo en el hilo principal. */
    public static View figura(Context c, int gesto, int vueltas, boolean fija) {
        AiriMini.ponerLook(AiriLooks.hoy(look(c)));
        AiriMini v = new AiriMini(c, gesto, vueltas); v.fija = fija;
        return v;
    }

    /** La figura que vive en las pantallas: se crea una vez y se le pide qué hacer. Solo en el hilo principal. */
    public static View viva(Context c) { AiriMini.ponerLook(AiriLooks.hoy(look(c))); AiriMini v = new AiriMini(c, Airi.IDLE, 2); return v; }
    /** Gestos para {@link #gesto}. */
    public static final int REPOSO = Airi.IDLE, DERECHA = Airi.RUN_R, IZQUIERDA = Airi.RUN_L, PENA = Airi.FAILED, ESPERA = Airi.WAITING, TRABAJA = Airi.WORK, REVISA = Airi.REVIEW;
    public static void gesto(View v, int gesto, int veces) { if (v instanceof AiriMini) ((AiriMini) v).gesto(gesto, veces); }
    /** Mira hacia un punto: [dx] y [dy] desde su cabeza. */
    public static void mirar(View v, float dx, float dy) { if (v instanceof AiriMini) ((AiriMini) v).mirar(direccion(dx, dy)); }
    public static void camina(View v, boolean derecha, float px) { if (v instanceof AiriMini) ((AiriMini) v).camina(derecha, px); }
    /** Un cuadro de su vuelta: [i] de 0 a 16. */
    public static void vuelta(View v, int i) { if (v instanceof AiriMini) ((AiriMini) v).mirar((8 + i) & 15); }
    public static void quieta(View v, boolean dormida) { if (v instanceof AiriMini) ((AiriMini) v).quieta(Airi.IDLE, dormida ? 3 : 0); }
    static int direccion(float dx, float dy) { double g = Math.toDegrees(Math.atan2(dx, -dy)); return ((int) Math.round(g / 22.5) + 16) % 16; }
    /** Suelta sus dibujos (la app quedó atrás). */
    public static void soltar() { AiriMini.soltar(); }

    // ---------------------------------------------------------------- lo que dice

    private static AiriSabe.Memoria memoria;
    private static String felicita, linea; private static long lineaA;

    /** La más útil que todavía no ha repetido; null = mejor callarse. */
    static synchronized String decir(Context c, List<AiriSabe.Frase> l) {
        if (memoria == null) memoria = AiriSabe.Memoria.leer(p(c).getString("dicho", ""));
        long ya = System.currentTimeMillis();
        AiriSabe.Frase f = AiriSabe.elegir(l, memoria, ya, AZAR);
        if (f == null) return null;
        memoria.dicho(f.clave, ya);
        p(c).edit().putString("dicho", memoria.guardar()).apply();
        return f.texto;
    }

    /** Terminaste una serie: lo celebra en la próxima pantalla. null = ya lo hizo. */
    static synchronized void felicitar(String t) { felicita = t; }

    static void deCine(List<AiriSabe.Frase> l, List<MuvixParse.Movie> hoy, List<MuvixParse.Movie> pronto, java.util.function.Function<MuvixParse.Movie, String> resumen) {
        for (MuvixParse.Movie m : hoy) {
            if (m.presale) l.add(new AiriSabe.Frase("pre:" + m.key, 3, 2 * AiriSabe.DIA, 3, AiriSabe.con("", m.title, "") + "\nya está en preventa en Muvix 🎟"));
            String s = resumen.apply(m);
            if (s != null && s.startsWith("Hoy")) l.add(new AiriSabe.Frase("hoy:" + m.key, 3, AiriSabe.DIA, 3, AiriSabe.con("", m.title, "") + "\n" + s + " 🍿"));
        }
        for (int i = 0; i < pronto.size() && i < 4; i++) {
            MuvixParse.Movie m = pronto.get(i);
            if (m.date != null) l.add(new AiriSabe.Frase("est:" + m.key, 3, 2 * AiriSabe.DIA, 3, "El " + Muvix.shortDate(m.date) + " llega a Muvix\n" + AiriSabe.con("", m.title, " 🎬")));
        }
    }
    static void deTmdb(List<AiriSabe.Frase> l, List<Catalog.Title> pronto, List<Catalog.Title> top) {
        Calendar k = Calendar.getInstance();
        for (Catalog.Title t : pronto) l.add(AiriSabe.estreno(t.id, t.name, AiriSabe.dias(t.date, k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH))));
        if (!top.isEmpty()) l.add(new AiriSabe.Frase("top:" + top.get(0).id, 3, 3 * AiriSabe.DIA, 2, "Lo más visto de la semana:\n" + AiriSabe.con("", top.get(0).name, " 🔥")));
    }

    private static boolean hayRed(Context c) {
        try {
            android.net.ConnectivityManager m = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            return m == null || m.getActiveNetwork() != null;
        } catch (RuntimeException e) { return true; }
    }

    /**
     * Lo que cuenta en Inicio. Dura 10 minutos (no cambia al ir y volver); [otra]: la tocaron y quiere contar algo más.
     * Solo usa lo que ya está guardado. Lee del disco: nunca en el hilo principal.
     */
    public static Dicho enInicio(Context c, boolean tele, List<Hoy> hoy, boolean otra) { synchronized (INICIO) { return arma(c, tele, hoy, otra); } }
    /** Candado propio: arma leyendo del disco, y lo demás se pregunta desde el hilo principal y no puede esperarlo. */
    private static final Object INICIO = new Object();
    private static synchronized String porFelicitar() { String f = felicita; felicita = null; return f; }
    private static Dicho arma(Context c, boolean tele, List<Hoy> hoy, boolean otra) {
        int modo = modo(c); long ya = System.currentTimeMillis();
        if (modo == SIN || modo == CALLADA && !otra) return new Dicho(null, SALUDA);
        String antes, fin = porFelicitar();
        if (fin != null) { linea = fin; lineaA = ya; return new Dicho(linea, SALTA); }
        if (!otra && linea != null && ya >= lineaA && ya - lineaA < DURA) return new Dicho(linea, SALUDA);
        antes = linea;
        AiriGuia.Leido x = AiriGuia.historial(c, Novedades.guardadas(c));
        Muvix.Home h = Muvix.guardada(c);
        List<MuvixParse.Movie> cartelera = h == null ? new ArrayList<>() : MuvixParse.group(h.now), pronto = h == null ? new ArrayList<>() : MuvixParse.group(h.soon);
        List<AiriSabe.Frase> l = new ArrayList<>();
        if (!hayRed(c)) l.add(new AiriSabe.Frase("sinred", 8, 10 * AiriSabe.MIN, 0, "Estamos sin internet…\nEn cuanto vuelva, seguimos 📡"));
        l.add(AiriSabe.aMedias(x.aMedias));
        for (Hoy s : hoy) l.add(AiriSabe.hoySale(s.clave, s.titulo, s.episodio, s.hora));
        l.addAll(AiriSabe.deSeries(x.series, ya, !tele, x.doblado));
        Calendar k = Calendar.getInstance();
        AiriSabe.Contexto t = new AiriSabe.Contexto();
        t.movil = !tele; t.veAnime = !x.series.isEmpty(); t.saltaPreguntando = "boton".equals(c.getSharedPreferences("p", 0).getString("saltar", "boton"));
        t.iaApagada = !ProveedorIA.permitida(c); t.avisos = tele ? 0 : Avisos.cuantas(c) + com.mochi.guide.data.AppGraph.Companion.get(c).getAvisador().lista().size(); t.hora = k.get(Calendar.HOUR_OF_DAY); t.mes = k.get(Calendar.MONTH) + 1;
        l.addAll(AiriSabe.funciones(t));
        long antes0 = p(c).getLong("visto", 0);
        int fuera = antes0 > 0 && ya > antes0 ? (int) ((ya - antes0) / AiriSabe.DIA) : 0;
        if (ya - antes0 > AiriSabe.HORA || ya < antes0) p(c).edit().putLong("visto", ya).apply();
        l.addAll(AiriSabe.delDia(k.get(Calendar.DAY_OF_WEEK), t.hora, fuera));
        l.add(AiriSabe.fiesta(k.get(Calendar.DAY_OF_MONTH), t.mes));
        deCine(l, cartelera, pronto, m -> { MuvixParse.Detail d = Muvix.guardado(c, m.main()); return d == null ? null : MuvixParse.summary(d, k); });
        HomeFeed.Listas g = HomeFeed.guardadas(c);
        deTmdb(l, g.de.getOrDefault("soon", new ArrayList<>()), g.de.getOrDefault("trend", new ArrayList<>()));
        String d = decir(c, l);
        if (d == null || d.equals(antes)) d = AiriSabe.dato(x.series);
        if (d == null || d.equals(antes)) d = cartelera.isEmpty() ? "¿Qué vemos hoy?" : "Hay " + cartelera.size() + " películas en Muvix 🍿";
        if (d.equals(antes)) d = "Por ahora es todo lo que sé.\n¡Que lo disfrutes! 💜";
        linea = d; lineaA = ya;
        return new Dicho(d, otra ? SALTA : SALUDA);
    }

    private static final long[] toques = new long[4]; private static int cualToque;
    /** La tocaron. Si es muchas veces seguidas, se pone vergonzosa y no cuenta nada más; null = lo de siempre. */
    public static synchronized String cosquillas() {
        long ya = System.currentTimeMillis();
        boolean seguidas = insiste(toques, ya);
        toques[cualToque = (cualToque + 1) % toques.length] = ya;
        return seguidas ? AiriSabe.COSQUILLAS[AZAR.nextInt(AiriSabe.COSQUILLAS.length)] : null;
    }
    static boolean insiste(long[] t, long ya) { for (long x : t) if (x <= 0 || ya - x > 12_000L || x > ya) return false; return true; }
    public static String dormida(Context c) { List<AiriSabe.Frase> l = new ArrayList<>(); l.add(new AiriSabe.Frase("despierta", 1, 6 * AiriSabe.HORA, 0, "¡Ay! Me quedé dormida 😳")); return puedeHablar(c) ? decir(c, l) : null; }

    // ---------------------------------------------------------------- que no moleste

    private static final long[] habladas = new long[10]; private static int cual;
    /** En la tele hay lugar de sobra y se mira de lejos: conversa más. En el celular, menos. */
    static final long PAUSA_TELE = 30_000L, PAUSA_MOVIL = 45_000L, PAUSA_ELEGIDO = 12_000L;
    static final int TOPE_TELE = 8, TOPE_MOVIL = 5;
    /** ¿Puede hablar por su cuenta ahora? En toda la app: una pausa entre globos y un tope cada diez minutos. Lo que le preguntan no cuenta. */
    public static boolean puedeHablar(Context c) { return puedeHablar(c, false); }
    /** [deLoElegido]: es información de lo que estás mirando. Sirve en el momento, así que espera menos. */
    public static synchronized boolean puedeHablar(Context c, boolean deLoElegido) {
        boolean tele = enTele(c);
        return modo(c) == NORMAL && hayTurno(habladas, System.currentTimeMillis(), deLoElegido ? PAUSA_ELEGIDO : tele ? PAUSA_TELE : PAUSA_MOVIL, tele ? TOPE_TELE : TOPE_MOVIL);
    }
    private static boolean enTele(Context c) { return (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION; }
    static boolean hayTurno(long[] h, long ya, long pausa, int tope) {
        int n = 0;
        for (long x : h) { if (x <= 0 || x > ya) continue; if (ya - x < pausa) return false; if (ya - x < 10 * AiriSabe.MIN) n++; }
        return n < tope;
    }
    public static synchronized void hablo() { habladas[cual = (cual + 1) % habladas.length] = System.currentTimeMillis(); }

    public static final int VACIO = 1, ERROR = 2, SIN_RED = 3, RED_VOLVIO = 4;
    /** Lo que comenta de algo que acaba de pasar; null = solo el gesto. */
    public static String comenta(Context c, int que) {
        if (!puedeHablar(c)) return null;
        List<AiriSabe.Frase> l = new ArrayList<>();
        switch (que) {
            case VACIO: l.add(new AiriSabe.Frase("m:vacio", 3, 6 * AiriSabe.HORA, 0, "No encontré nada así.\n¿Probamos con el nombre original?")); break;
            case ERROR: l.add(new AiriSabe.Frase("m:error", 3, 30 * AiriSabe.MIN, 0, "No pude cargar esto.\nPuede ser la conexión 📡")); break;
            case SIN_RED: l.add(new AiriSabe.Frase("m:sinred", 3, 10 * AiriSabe.MIN, 0, "Se fue el internet, no eres tú.\nLo guardado sigue aquí.")); break;
            case RED_VOLVIO: l.add(new AiriSabe.Frase("m:red", 3, 10 * AiriSabe.MIN, 0, AiriSabe.VOLVIO)); break;
            default: return null;
        }
        return decir(c, l);
    }
    /** Terminaste una serie marcándola a mano: lo celebra en la próxima pantalla. */
    public static void celebrar(String titulo) { if (titulo != null && !titulo.trim().isEmpty()) felicitar(AiriSabe.con("¡Terminaste ", titulo, "! 🎉") + "\n¿Qué tal estuvo?"); }
    /** ¿Hay algo que celebrar? */
    public static synchronized boolean porCelebrar() { return felicita != null; }

    // ---------------------------------------------------------------- conversar

    /** Lo que dice de lo elegido. [tipo]: uno de estos. [datos]: {campo, valor}; lo que no se sabe va en null y esa frase no se dice. */
    public static final int VIENDO = AiriCuenta.VIENDO, TERMINADA = AiriCuenta.TERMINADA;
    public static String sobre(Context c, int tipo, String clave, String titulo, String[][] datos) { return decir(c, AiriCuenta.sobre(tipo, clave, titulo, datos)); }

    /**
     * Lo que sabe de una película o serie por su nombre exacto, con lo que ya está guardado: si está en Muvix, si se estrena o si es
     * tendencia. [textos]: lo escrito en lo elegido. Lee del disco: nunca en el hilo principal.
     */
    public static String sobreTitulo(Context c, List<String> textos) {
        Muvix.Home h = Muvix.guardada(c); HomeFeed.Listas g = HomeFeed.guardadas(c);
        List<Catalog.Title> pronto = g.de.getOrDefault("soon", new ArrayList<>()), tendencia = g.de.getOrDefault("trend", new ArrayList<>());
        Calendar k = Calendar.getInstance();
        for (String t : textos) {
            if (t == null || t.length() < 2) continue;
            if (h != null) {
                for (MuvixParse.Movie m : MuvixParse.group(h.now)) if (!m.presale && t.equalsIgnoreCase(m.title)) return sobre(c, AiriCuenta.CINE, "m" + m.key, m.title, new String[][] { { "nota", null }, { "fecha", null } });
                for (MuvixParse.Movie m : MuvixParse.group(h.soon)) if (t.equalsIgnoreCase(m.title)) return sobre(c, AiriCuenta.ESTRENO, "m" + m.key, m.title, new String[][] { { "fecha", AiriCuenta.fecha(m.date) }, { "quedan", null } });
            }
            for (Catalog.Title x : pronto) if (t.equalsIgnoreCase(x.name)) {
                int d = AiriSabe.dias(x.date, k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH));
                if (d >= 0) return sobre(c, AiriCuenta.ESTRENO, "t" + x.id, x.name, new String[][] { { "fecha", AiriCuenta.fecha(x.date) }, { "quedan", d > 1 ? String.valueOf(d) : null } });
            }
            for (Catalog.Title x : tendencia) if (t.equalsIgnoreCase(x.name)) return sobre(c, AiriCuenta.TENDENCIA, "t" + x.id, x.name, new String[][] { { "nota", x.rating > 0 ? String.format(java.util.Locale.forLanguageTag("es-CL"), "%.1f", x.rating) : null } });
        }
        return null;
    }

    /** Una curiosidad que no haya contado este mes; si las contó todas, cualquiera menos la última. */
    public static String curiosidad(Context c) {
        String d = decir(c, AiriCuenta.curiosidades());
        return ultima = d != null ? d : AiriCuenta.una(AiriCuenta.CURIOSIDADES, ultima, AZAR);
    }
    /** {pregunta, respuesta}. */
    public static String[] adivinanza(Context c) {
        String q = decir(c, AiriCuenta.preguntas());
        if (q == null) q = AiriCuenta.ADIVINANZAS[AZAR.nextInt(AiriCuenta.ADIVINANZAS.length)][0];
        return new String[] { q, AiriCuenta.respuesta(q) };
    }
    private static String ultima, saludo;
    /** Al llegar a una sección: 0 Explorar, 1 Calendario, 2 Biblioteca, 3 En vivo. Una vez cada medio día por sección. */
    public static String llega(Context c, int seccion) {
        if (seccion < 0 || seccion >= AiriCuenta.LLEGA.length) return null;
        List<AiriSabe.Frase> l = new ArrayList<>();
        for (String x : AiriCuenta.LLEGA[seccion]) l.add(new AiriSabe.Frase("ll:" + seccion, 3, 12 * AiriSabe.HORA, 0, x));
        return decir(c, l);
    }
    /** Llevas un rato en lo mismo sin elegir. */
    public static String rato(Context c) {
        List<AiriSabe.Frase> l = new ArrayList<>();
        for (int i = 0; i < AiriCuenta.RATO.length; i++) l.add(new AiriSabe.Frase("ra:" + i, 3, 2 * AiriSabe.DIA, 0, AiriCuenta.RATO[i]));
        return decir(c, l);
    }
    /** La llamaron y se despide. */
    public static String saluda() { return saludo = AiriCuenta.una(AiriCuenta.LLAMADA, saludo, AZAR); }
    public static String despide() { return AiriCuenta.una(AiriCuenta.DESPIDE, null, AZAR); }

    /** Un consejo en la ficha de cine; null = nada nuevo que decir. */
    public static String enCine(Context c) {
        if (modo(c) != NORMAL) return null;
        List<AiriSabe.Frase> l = new ArrayList<>();
        l.add(AiriSabe.consejo("qr", "Elige un horario y te muestro\ncómo comprar tu entrada 🎟"));
        l.add(AiriSabe.consejo("aera", "Las salas Aera tienen\nsonido Dolby Atmos 🔊"));
        return decir(c, l);
    }
}
