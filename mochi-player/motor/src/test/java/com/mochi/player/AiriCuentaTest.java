package com.mochi.player;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class AiriCuentaTest {
    private static void cabe(String t) {
        String[] l = t.split("\n");
        assertTrue(t, l.length <= 2);
        for (String x : l) assertTrue(x + " (" + x.length() + ")", x.length() <= AiriSabe.ANCHO);
    }
    @Test public void todoCabeEnSuGlobo() {
        for (String x : AiriCuenta.CURIOSIDADES) cabe(x);
        for (String[] x : AiriCuenta.ADIVINANZAS) { assertEquals(2, x.length); cabe(x[0]); cabe(x[1]); }
        for (String[] g : AiriCuenta.LLEGA) for (String x : g) cabe(x);
        for (String[] g : new String[][] { AiriCuenta.RATO, AiriCuenta.NOCHE, AiriCuenta.LLAMADA, AiriCuenta.DESPIDE }) for (String x : g) cabe(x);
    }
    @Test public void nadaRepetido() {
        assertEquals(AiriCuenta.CURIOSIDADES.length, new HashSet<>(Arrays.asList(AiriCuenta.CURIOSIDADES)).size());
        Set<String> claves = new HashSet<>();
        for (AiriSabe.Frase f : AiriCuenta.curiosidades()) claves.add(f.clave);
        for (AiriSabe.Frase f : AiriCuenta.preguntas()) claves.add(f.clave);
        assertEquals(AiriCuenta.CURIOSIDADES.length + AiriCuenta.ADIVINANZAS.length, claves.size());
    }
    @Test public void lasPlantillasUsanDatosDeVerdad() {
        String largo = "Yahari Ore no Seishun Love Comedy wa Machigatteiru Kan";
        String[][] todo = { { "n", "1123" }, { "total", "1150" }, { "quedan", "27" }, { "fecha", "26 de septiembre" }, { "nota", "8,4" }, { "hora", "23:45" } };
        for (int i = 0; i < AiriCuenta.PLANTILLAS.length; i++) for (String p : AiriCuenta.PLANTILLAS[i]) {
            String t = AiriCuenta.llena(p, largo, todo);
            assertNotNull(p, t); cabe(t); assertFalse(t, t.contains("{"));
        }
        assertNull("sin nota no se dice", AiriCuenta.llena("«{titulo}», nota {nota}.", "X", new String[][] { { "nota", null } }));
        assertNull("campo que nadie llenó", AiriCuenta.llena("«{titulo}» {n}", "X", new String[0][]));
        assertNull(AiriCuenta.llena("«{titulo}»", " ", todo));
    }
    @Test public void lasFechasSeLeenComoSeHablan() {
        assertEquals("5 de enero", AiriCuenta.fecha("2027-01-05")); assertEquals("26 de diciembre", AiriCuenta.fecha("Sábado, 26 de Diciembre de 2026"));
        assertNull(AiriCuenta.fecha("2026")); assertNull(AiriCuenta.fecha(null)); assertNull(AiriCuenta.fecha("2026-13-01"));
    }
    @Test public void noRepiteDeLoMismo() {
        AiriSabe.Memoria m = AiriSabe.Memoria.leer(""); long ya = 1_000_000_000L;
        List<AiriSabe.Frase> l = AiriCuenta.sobre(AiriCuenta.CINE, "a", "Akira", new String[][] { { "nota", null }, { "fecha", null } });
        assertEquals("solo las que no piden datos", 2, l.size());
        m.dicho(AiriSabe.elegir(l, m, ya, new Random(1)).clave, ya);
        assertNull(AiriSabe.elegir(l, m, ya + AiriSabe.HORA, new Random(1)));
    }
}
