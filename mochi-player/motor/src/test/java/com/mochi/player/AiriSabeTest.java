package com.mochi.player;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

public class AiriSabeTest {
    private static AiriSabe.Contexto todo(boolean movil) {
        AiriSabe.Contexto c = new AiriSabe.Contexto();
        c.movil = movil; c.veAnime = true; c.saltaPreguntando = true; c.iaApagada = true; c.hora = 22; c.mes = 12;
        return c;
    }

    /** Lo que explica tiene que existir en la app de ahora, y caber en dos líneas. */
    @Test public void lasExplicacionesNoMandanAPantallasViejas() {
        List<AiriSabe.Frase> l = new ArrayList<>(AiriSabe.funciones(todo(true)));
        l.addAll(AiriSabe.funciones(todo(false)));
        l.add(AiriSabe.hoySale("p1", "Un nombre larguísimo que no cabe entero en una sola línea del globo", 12, "11:30"));
        for (AiriSabe.Frase f : l) {
            assertFalse(f.texto, f.texto.contains("Inicio › Más") || f.texto.contains("Mantén"));
            String[] r = f.texto.split("\n");
            assertTrue(f.texto, r.length <= 2);
            for (String x : r) assertTrue(x + " (" + x.length() + ")", x.length() <= AiriSabe.ANCHO);
        }
    }

    @Test public void noRepiteLoQueYaDijo() {
        AiriSabe.Memoria m = AiriSabe.Memoria.leer("");
        List<AiriSabe.Frase> l = new ArrayList<>(); l.add(AiriSabe.hoySale("p1", "Serie", 3, "11:30"));
        long ya = 1_900_000_000_000L;
        AiriSabe.Frase f = AiriSabe.elegir(l, m, ya, new Random(1));
        assertNotNull(f); m.dicho(f.clave, ya);
        assertNull("recién lo dijo", AiriSabe.elegir(l, m, ya + 60_000, new Random(1)));
        assertNull("también después de guardar", AiriSabe.elegir(l, AiriSabe.Memoria.leer(m.guardar()), ya + 60_000, new Random(1)));
    }

    @Test public void losLooksEstanTodos() {
        assertEquals(12, AiriCasa.looks().length);
        assertEquals("Original", AiriCasa.nombreLook(AiriCasa.looks()[0]));
        assertEquals("Según la fecha", AiriCasa.nombreLook(AiriCasa.looks()[1]));
        assertEquals("Halloween", AiriCasa.nombreLook(AiriCasa.looks()[11]));
    }

    /** Que no moleste: un globo por minuto y tres cada diez. */
    @Test public void hablaPocoPorSuCuenta() {
        long ya = 1_900_000_000_000L, m = 60_000;
        assertTrue(AiriCasa.hayTurno(new long[3], ya, m, 3));
        assertFalse("recién habló", AiriCasa.hayTurno(new long[] { ya - 30_000, 0, 0 }, ya, m, 3));
        assertTrue("en la tele puede antes", AiriCasa.hayTurno(new long[] { ya - 30_000, 0, 0 }, ya, AiriCasa.PAUSA_TELE, AiriCasa.TOPE_TELE));
        assertTrue(AiriCasa.hayTurno(new long[] { ya - 2 * m, 0, 0 }, ya, m, 3));
        assertFalse("ya van tres", AiriCasa.hayTurno(new long[] { ya - 2 * m, ya - 4 * m, ya - 8 * m }, ya, m, 3));
        assertTrue("la primera ya pasó", AiriCasa.hayTurno(new long[] { ya - 2 * m, ya - 4 * m, ya - 11 * m }, ya, m, 3));
    }

    @Test public void miraHaciaDondeEs() {
        assertEquals("arriba", 0, AiriCasa.direccion(0, -10)); assertEquals("derecha", 4, AiriCasa.direccion(10, 0));
        assertEquals("abajo", 8, AiriCasa.direccion(0, 10)); assertEquals("izquierda", 12, AiriCasa.direccion(-10, 0));
        assertEquals("casi arriba, desde la izquierda", 0, AiriCasa.direccion(-0.1f, -10));
    }

    @Test public void soloCelebraLosDiasDeFiesta() {
        assertNotNull(AiriSabe.fiesta(24, 12)); assertNotNull(AiriSabe.fiesta(18, 9)); assertNull(AiriSabe.fiesta(10, 3));
        assertNull(AiriSabe.aMedias(1)); assertNotNull(AiriSabe.aMedias(4));
    }

    @Test public void siLaTocanMuchoSePoneVergonzosa() {
        long ya = 1_900_000_000_000L;
        assertFalse(AiriCasa.insiste(new long[4], ya));
        assertTrue(AiriCasa.insiste(new long[] { ya - 1000, ya - 2500, ya - 4000, ya - 6000 }, ya));
        assertFalse(AiriCasa.insiste(new long[] { ya - 1000, ya - 2500, ya - 4000, ya - 60_000 }, ya));
    }

    /** Todo cabe en su globo y no asume el género de nadie. */
    @Test public void susFrasesCabenYSonParaCualquiera() {
        List<AiriSabe.Frase> l = new ArrayList<>();
        for (int d = 1; d <= 7; d++) { l.addAll(AiriSabe.delDia(d, 2, 5)); l.addAll(AiriSabe.delDia(d, 20, 0)); }
        l.add(AiriSabe.fiesta(24, 12)); l.add(AiriSabe.fiesta(1, 1)); l.add(AiriSabe.fiesta(18, 9)); l.add(AiriSabe.aMedias(12));
        for (AiriSabe.Frase f : l) for (String x : f.texto.split("\n")) {
            assertTrue(x, x.length() <= AiriSabe.ANCHO);
            assertFalse(x, x.matches("(?i).*\\b(despiert[oa]|list[oa]|cansad[oa]|bienvenid[oa]|vos)\\b.*"));
        }
        for (String x : AiriSabe.COSQUILLAS) assertTrue(x, x.length() <= AiriSabe.ANCHO);
    }
}
