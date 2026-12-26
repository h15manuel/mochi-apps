package com.mochi.player;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Lo que Airi sabe decir: arma sus frases con datos que la app ya tiene y elige cuál toca, sin repetirse. Lógica pura (sin
 * Android, sin red, sin disco) para poder probarla con un main de Java. De dónde salen los datos: {@link AiriGuia}.
 * Todo lo que dice cabe en dos líneas de ANCHO letras: los títulos largos se acortan, los datos nunca.
 */
final class AiriSabe {
    static final int ANCHO = 42;
    static final long MIN = 60_000L, HORA = 60 * MIN, DIA = 24 * HORA;

    private AiriSabe() { }

    // ---------------------------------------------------------------- textos

    /** Acorta sin cortar palabras si se puede: «Sousou no Frieren…». */
    static String corto(String t, int max) {
        t = t == null ? "" : t.trim().replaceAll("\\s+", " ");
        if (t.length() <= max) return t;
        if (max < 2) return "…";
        int k = t.lastIndexOf(' ', max - 1);
        if (k < max / 2) k = max - 1;
        if (Character.isHighSurrogate(t.charAt(k - 1))) k--;
        return t.substring(0, k).replaceAll("[\\s,:;.·-]+$", "") + "…";
    }
    /** Una línea con el título entre medio, acortado lo justo para que quepa. */
    static String con(String antes, String titulo, String despues) {
        return antes + "«" + corto(titulo, Math.max(6, ANCHO - antes.length() - despues.length() - 2)) + "»" + despues;
    }
    static String num(double n) { return n == Math.rint(n) ? String.valueOf((long) n) : String.valueOf(n); }
    static String minutos(long ms) { long m = Math.max(1, Math.round(ms / 60000.0)); return m >= 60 ? (m / 60) + " h" + (m % 60 > 0 ? " " + m % 60 + " min" : "") : m + " min"; }
    /** «3 días», «2 semanas», «4 meses». */
    static String hace(long ms) {
        long d = Math.max(1, ms / DIA);
        return d < 14 ? d + (d == 1 ? " día" : " días") : d < 60 ? d / 7 + " semanas" : d / 30 + " meses";
    }

    // ---------------------------------------------------------------- series

    /** Lo último de una serie en «Seguir viendo». */
    static final class Serie {
        String clave, titulo;
        double cap = -1;          // el capítulo de la tarjeta
        long pos, dur, cuando;    // dónde quedó, cuánto dura, cuándo se vio (0 = no se sabe)
        boolean visto;            // ese capítulo se vio entero; si no, es el que toca
        double ultimo = -1;       // el último que ha publicado el sitio (-1 = no se sabe)
        double nuevo = -1;        // recién salido, si está en «Capítulos nuevos»
        boolean doblada;
        Boolean emision;          // null = no se sabe
        boolean sirve() { return clave != null && titulo != null && !titulo.trim().isEmpty() && cap >= 0; }
        boolean aMedias() { return !visto && pos > 0 && dur > pos; }
        /** Se abrió el capítulo 1 y no se vio: no es «lo que te toca» (puede que ya la hayas visto en otra parte). */
        boolean sinEmpezar() { return !visto && pos <= 0 && cap <= 1; }
    }

    /** Cuántos capítulos quedan por ver, contando el que toca; -1 si no se sabe. */
    static int faltan(Serie s) {
        if (s == null || s.ultimo < 0 || s.cap < 0) return -1;
        int d = (int) (Math.floor(s.ultimo) - Math.floor(s.cap));
        return Math.max(0, s.visto ? d : d + 1);
    }

    /** ¿Salió uno que todavía no ve? Solo cuenta si es de verdad el último de la serie. */
    static boolean hayNuevo(Serie s) { return s.nuevo >= 0 && s.nuevo >= s.ultimo && (s.visto || s.aMedias() ? s.nuevo > s.cap : s.nuevo >= s.cap); }

    // ---------------------------------------------------------------- frases

    static final class Frase {
        final String clave, texto; final int peso, tope; final long cada;
        /** peso: qué tan importante; cada: cuánto esperar para repetirla; tope: cuántas veces en la vida (0 = sin tope). */
        Frase(String clave, int peso, long cada, int tope, String texto) { this.clave = clave; this.peso = peso; this.cada = cada; this.tope = tope; this.texto = texto; }
    }
    /** Explicar una función: pocas veces, y nunca dos seguidas (ver Memoria.puede). */
    static Frase funcion(String clave, String texto) { return new Frase("fn:" + clave, 4, 4 * DIA, 2, texto); }
    static Frase consejo(String clave, String texto) { return new Frase("tip:" + clave, 3, 2 * DIA, 3, texto); }

    /** Lo que puede contar de lo que se está viendo. movil: se maneja con el dedo. prefiereDoblado: ya eligió doblado. */
    static List<Frase> deSeries(List<Serie> l, long ahora, boolean movil, boolean prefiereDoblado) {
        List<Frase> f = new ArrayList<>();
        int i = 0;
        for (Serie s : l) {
            if (s == null || !s.sirve() || ++i > 6) continue;
            String k = s.clave + ":" + num(s.cap); int faltan = faltan(s);
            long pasado = s.cuando > 0 && ahora > s.cuando ? ahora - s.cuando : 0;
            if (hayNuevo(s)) {
                int n = Math.max(1, faltan);
                f.add(new Frase("nuevo:" + s.clave + ":" + num(s.nuevo), 9, 6 * HORA, 2, con("¡Salió el " + num(s.nuevo) + " de ", s.titulo, "!")
                        + "\n" + (n == 1 ? "Es justo el que te toca ✨" : "Te faltan " + n + " para ponerte al día.")));
                continue;
            }
            if (s.sinEmpezar()) continue;
            if (s.aMedias()) {
                if (pasado > 14 * DIA) f.add(new Frase("retomar:" + s.clave, 4, 5 * DIA, 3, con("Hace " + hace(pasado) + " dejaste ", s.titulo, "")
                        + "\nen el capítulo " + num(s.cap) + ". ¿La retomamos?"));
                else f.add(new Frase("medias:" + k, 5, 12 * HORA, 3, con("Te quedan " + minutos(s.dur - s.pos) + " de ", s.titulo, "")
                        + "\nCapítulo " + num(s.cap) + ", en «Seguir viendo» ▶"));
            } else if (!s.visto) f.add(new Frase("toca:" + k, 5, 12 * HORA, 3, con("Te toca el " + num(s.cap) + " de ", s.titulo, "")
                    + "\n" + (faltan == 1 ? "Con ese quedas al día ✨" : faltan > 1 ? "Te faltan " + faltan + " para ponerte al día." : "Cuando quieras lo ponemos ▶")));
            else if (faltan == 0 && s.emision != null) f.add(new Frase("aldia:" + k, 2, 3 * DIA, 2, s.emision
                    ? con("Vas al día con ", s.titulo, " ✨") + "\nCuando salga otro, te cuento aquí."
                    : con("Llegaste al final de ", s.titulo, " 🎉") + "\n¿Buscamos otra?"));
            else if (faltan > 0) f.add(new Frase("toca:" + k, 5, 12 * HORA, 3, con("", s.titulo, " tiene más capítulos") + "\nTe " + (faltan == 1 ? "falta 1" : "faltan " + faltan) + " para ponerte al día."));
            if (s.doblada && !prefiereDoblado) f.add(new Frase("dob:" + s.clave, 3, DIA, 1, con("", s.titulo, " también está doblada") + "\nCon el video puesto, en «Subtitulado» 🎙"));
        }
        return f;
    }

    /** Una sola línea para acompañar el saludo; null si no hay nada que contar. */
    static String dato(List<Serie> l) {
        for (Serie s : l) if (s != null && s.sirve() && hayNuevo(s)) return con("Salió el " + num(s.nuevo) + " de ", s.titulo, " ✨");
        for (Serie s : l) if (s != null && s.sirve()) {
            if (s.aMedias()) return con("Quedaste en el " + num(s.cap) + " de ", s.titulo, "");
            if (!s.visto && !s.sinEmpezar()) return con("Te toca el " + num(s.cap) + " de ", s.titulo, "");
        }
        return null;
    }

    /** Contexto para explicar funciones: solo las que le sirven a esta persona en este aparato. */
    static final class Contexto { boolean movil, veAnime, saltaPreguntando, dormirPuesto, iaApagada; int avisos, hora, mes; }
    static boolean tarde(int hora) { return hora >= 23 || hora < 5; }

    static List<Frase> funciones(Contexto c) {
        List<Frase> f = new ArrayList<>();
        if (c.veAnime) {
            if (c.saltaPreguntando) f.add(funcion("opening", "¿Te aburre el opening? En el video,\n«Opening y ending» lo salta solo ⏭"));
            f.add(funcion("ficha", (c.movil ? "En «Capítulos nuevos», toca uno:" : "En «Capítulos nuevos», elige uno:") + "\nves la serie entera y por dónde vas."));
            f.add(funcion("idioma", "Elige el idioma de un anime una vez\ny lo recuerdo para los que siguen."));
            f.add(funcion("velocidad", "Si cambias la velocidad de un anime,\nla guardo solo para esa serie."));
            if (c.movil && c.avisos == 0) f.add(funcion("avisos", "¿Te aviso cuando salga un capítulo?\nEn la serie, toca «Avisarme» 🔔"));
            if (!c.movil) f.add(funcion("avisos", "En tu celular te aviso si sale otro:\nen la serie, «Avisarme» 🔔"));
        }
        if (!c.dormirPuesto && (c.hora >= 21 || c.hora < 5)) f.add(funcion("dormir", "¿Ya en la cama? En «Más» del video hay un\ntemporizador que pausa solo 😴"));
        if (c.movil && c.iaApagada) f.add(funcion("ia", "Tu IA puede poner capítulos aquí.\nSe activa en Ajustes › IA, si quieres."));
        if (!c.movil) f.add(funcion("ia", "También puedes pedirle a tu IA que\nponga un canal en la tele 📺"));
        f.add(new Frase("fn:airi", 4, 30 * DIA, 1, c.mes == 12 ? "¿Me pongo el look de Navidad? 🎄\nEn Ajustes › Airi." : "¿Hablo mucho? ¿Otro color de pelo?\nEn Ajustes › Airi 💜"));
        return f;
    }

    // ---------------------------------------------------------------- elegir sin repetirse

    /** Qué ha dicho, cuántas veces y cuándo. Se guarda como «clave=veces,hora;…». */
    static final class Memoria {
        static final int MAX = 260;
        static final long ENTRE_FUNCIONES = 6 * HORA;
        final LinkedHashMap<String, long[]> m = new LinkedHashMap<>();   // lo dicho último, al final

        static Memoria leer(String s) {
            Memoria r = new Memoria();
            if (s != null) for (String x : s.split(";")) {
                int i = x.lastIndexOf('='), c = x.indexOf(',', i + 1);
                if (i <= 0 || c < 0) continue;
                try { r.m.put(x.substring(0, i), new long[] { Long.parseLong(x.substring(i + 1, c)), Long.parseLong(x.substring(c + 1)) }); } catch (NumberFormatException ignored) { }
            }
            return r;
        }
        String guardar() {
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, long[]> e : m.entrySet()) b.append(b.length() > 0 ? ";" : "").append(e.getKey()).append('=').append(e.getValue()[0]).append(',').append(e.getValue()[1]);
            return b.toString();
        }
        private static String limpia(String k) { return k.replaceAll("[;=,]", "_"); }
        void dicho(String clave, long ahora) {
            long[] v = m.remove(limpia(clave));
            m.put(limpia(clave), new long[] { v == null ? 1 : v[0] + 1, ahora });
            if (clave.startsWith("fn:")) { m.remove("ultima_fn"); m.put("ultima_fn", new long[] { 1, ahora }); }
            // al llenarse se olvida lo más viejo, pero nunca las explicaciones: volverían a empezar
            for (java.util.Iterator<String> it = m.keySet().iterator(); m.size() > MAX && it.hasNext();) { String k = it.next(); if (!k.startsWith("fn:") && !k.startsWith("tip:")) it.remove(); }
        }
        /** Si la hora guardada está en el futuro (la tele partió con la fecha mala), no cuenta como reciente. */
        private boolean reciente(long[] v, long ahora, long cada) { return v != null && ahora >= v[1] && ahora - v[1] < cada; }
        boolean puede(Frase f, long ahora) {
            long[] v = m.get(limpia(f.clave));
            if (v != null && f.tope > 0 && v[0] >= f.tope) return false;
            if (f.clave.startsWith("fn:") && reciente(m.get("ultima_fn"), ahora, ENTRE_FUNCIONES)) return false;
            return !reciente(v, ahora, f.cada);
        }
    }

    /** La más importante que todavía se puede decir (al azar entre las parecidas); null = mejor callarse. */
    static Frase elegir(List<Frase> l, Memoria m, long ahora, Random r) {
        List<Frase> ok = new ArrayList<>(); int alto = 0;
        for (Frase f : l) if (f != null && m.puede(f, ahora)) { ok.add(f); alto = Math.max(alto, f.peso); }
        for (int i = ok.size() - 1; i >= 0; i--) if (ok.get(i).peso < alto - 1) ok.remove(i);
        return ok.isEmpty() ? null : ok.get(r.nextInt(ok.size()));
    }

    // ---------------------------------------------------------------- momentos

    /** Al partir un video. desde: dónde retoma (0 = del comienzo). ofrecerDormir: es tarde y no se ha ofrecido esta noche. */
    static String alPartir(boolean vivo, long desde, boolean esCapitulo, boolean esUltimo, boolean ofrecerDormir) {
        if (ofrecerDormir) return "Si te da sueño, en «Más» hay un\ntemporizador que pausa solo 😴";
        if (vivo) return "¡Estamos en vivo!";
        if (desde > 0) return "Seguimos desde " + Saltos.reloj(desde) + " ✨";
        if (esCapitulo && esUltimo) return "Este es el último que ha salido.\n¡Que lo disfrutes!";
        return "¡Listo! Que lo disfrutes";
    }

    static String enPausa(boolean vivo, long pos, long dur, double cap) {
        if (vivo || dur <= 0 || pos < 0 || pos >= dur) return "En pausa. Te espero aquí.";
        String q = cap >= 0 ? " del " + num(cap) : "";
        return dur - pos < MIN ? "En pausa. Queda menos de un minuto." : "En pausa. Quedan " + minutos(dur - pos) + q + ".";
    }

    /** Se acabó lo que había. vistos: cuántos capítulos de la serie están vistos; total: cuántos tiene. */
    static String alTerminar(String serie, int total, int vistos, Boolean emision) {
        if (total <= 1) return con("Se acabó ", serie, "") + "\n¿Qué tal estuvo? 🍿";
        if (emision == null) return con("Ese era el último de ", serie, "") + "\nSi sale otro, te cuento aquí ✨";
        if (emision) return con("¡Vas al día con ", serie, "! ✨") + "\nAhora a esperar el que sigue.";
        return con("¡Terminaste ", serie, "! 🎉") + "\n" + (vistos >= total ? "Fueron " + total + " capítulos. ¡Qué viaje!" : "Ese era el último capítulo.");
    }

    static final String SIN_RED = "Se fue el internet, no eres tú.\nTu lugar está guardado; sigo probando…", VOLVIO = "¡Volvió el internet!";

    /** Días desde hoy hasta una fecha «2026-12-25»; Integer.MIN_VALUE si no se entiende. */
    static int dias(String iso, int a, int m, int d) {
        if (iso == null || !iso.matches("\\d{4}-\\d{2}-\\d{2}.*")) return Integer.MIN_VALUE;
        return (int) (dia(Integer.parseInt(iso.substring(0, 4)), Integer.parseInt(iso.substring(5, 7)), Integer.parseInt(iso.substring(8, 10))) - dia(a, m, d));
    }
    private static long dia(int a, int m, int d) {   // número de día corrido (calendario gregoriano)
        if (m <= 2) { a--; m += 12; }
        return 365L * a + a / 4 - a / 100 + a / 400 + (153 * (m - 3) + 2) / 5 + d;
    }
    /** Un día especial: se dice una sola vez ese día. null si es un día cualquiera. */
    static Frase fiesta(int dia, int mes) {
        String t = mes == 12 && (dia == 24 || dia == 25) ? "¡Feliz Navidad! 🎄\nGracias por ver anime conmigo."
                : mes == 1 && dia == 1 ? "¡Feliz año nuevo! 🎆\n¿Con qué serie partimos?"
                : mes == 9 && (dia == 18 || dia == 19) ? "¡Felices Fiestas Patrias! 🇨🇱\nUn capítulo y una empanada." : null;
        return t == null ? null : new Frase("fiesta:" + mes + "-" + dia, 12, 20 * HORA, 1, t);
    }
    /** Su carácter, el mismo de Mochi Home: cercana, juguetona y un poquito orgullosa. */
    static final String[] COSQUILLAS = { "¡Oye, me haces cosquillas! 😳", "¡Ya, ya! Te escucho… 😤", "¿Otra vez? No es que me moleste, ¿eh? 🙄", "Hmph. Ya te conté todo lo que sé 😌" };
    /** Según el día, la hora y cuánto hace que no entrabas ([fuera], en días). Poco peso: lo útil va primero. */
    static List<Frase> delDia(int dia, int hora, int fuera) {
        List<Frase> f = new ArrayList<>();
        if (fuera >= 3) f.add(new Frase("volviste", 7, 3 * DIA, 0, "¡Volviste! Te guardé el puesto 💜\nSeguimos donde quedaste."));
        if (hora >= 21) for (int i = 0; i < AiriCuenta.NOCHE.length; i++) f.add(new Frase("d:noche" + i, 2, 6 * DIA, 0, AiriCuenta.NOCHE[i]));
        if (hora < 5) f.add(new Frase("d:tarde", 2, 3 * DIA, 0, "Shh… a esta hora solo estamos\ntú, yo y los búhos 🦉"));
        else if (dia == Calendar.MONDAY) f.add(new Frase("d:lunes", 2, 7 * DIA, 0, "Lunes… ánimo, que se pasa rápido 💪\nUn capítulo ayuda."));
        else if (dia == Calendar.FRIDAY) f.add(new Frase("d:viernes", 2, 7 * DIA, 0, "¡Por fin viernes! 🎉\nHoy sí que se ve algo bueno."));
        else if (dia == Calendar.SATURDAY || dia == Calendar.SUNDAY) f.add(new Frase("d:finde", 2, 7 * DIA, 0, "¡Fin de semana! ¿Maratón? 🍿\nYo te acompaño."));
        return f;
    }
    static Frase aMedias(int n) { return n < 2 ? null : new Frase("medias:" + n, 3, 2 * DIA, 2, "Tienes " + n + " videos a medias.\nEstán en «Seguir viendo» ▶"); }

    /** Hoy se emite un capítulo de algo que se está viendo. [hora]: «11:30». */
    static Frase hoySale(String clave, String titulo, int episodio, String hora) {
        return new Frase("hoysale:" + clave + ":" + episodio, 8, 6 * HORA, 2, con("Hoy sale el " + episodio + " de ", titulo, "") + "\nSe estrena a las " + hora + ", hora de Chile 📺");
    }

    /** Un estreno cercano; null si ya pasó o falta mucho. */
    static Frase estreno(String id, String titulo, int dias) {
        if (dias < 0 || dias > 21 || titulo == null) return null;
        String c = dias == 0 ? "Hoy" : dias == 1 ? "Mañana" : "En " + dias + " días";
        return new Frase("est:" + id, dias <= 2 ? 4 : 3, DIA, 3, c + " se estrena en cines de Chile\n" + con("", titulo, " 🎬"));
    }
}
