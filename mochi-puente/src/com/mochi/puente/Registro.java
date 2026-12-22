package com.mochi.puente;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Las últimas líneas de lo que pasó, solo en memoria. Nunca se anotan claves ni lo que se escucha. */
final class Registro {
    interface Oyente { void cambio(); }

    private static final ArrayDeque<String> LINEAS = new ArrayDeque<>();
    private static volatile Oyente oyente;
    static volatile String conector = "Apagado";
    static volatile String mochy = "Sin vincular";

    private Registro() {}

    static void anotar(String texto) {
        String hora = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        synchronized (LINEAS) {
            LINEAS.addFirst(hora + "  " + texto);
            while (LINEAS.size() > 40) LINEAS.removeLast();
        }
        avisar();
    }

    static String texto() {
        synchronized (LINEAS) { return String.join("\n", LINEAS); }
    }

    static void estado(String conectorNuevo, String mochyNuevo) {
        if (conectorNuevo != null) conector = conectorNuevo;
        if (mochyNuevo != null) mochy = mochyNuevo;
        avisar();
    }

    static void escuchar(Oyente o) { oyente = o; }

    private static void avisar() { Oyente o = oyente; if (o != null) o.cambio(); }
}
