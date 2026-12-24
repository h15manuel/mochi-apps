package com.mochi.player;

import static org.junit.Assert.*;

import java.util.Calendar;
import java.util.GregorianCalendar;
import org.junit.Test;

public class CineTest {
    private static final String COMPRA = "https://muvix.cl/Ticketing/visSelectTickets.aspx?cinemacode=02&txtSessionId=1";
    private static final Calendar AHORA = new GregorianCalendar(2026, Calendar.DECEMBER, 23, 18, 0);

    private static MuvixParse.Show show(String hora, String iso, String url) { MuvixParse.Show s = new MuvixParse.Show(); s.time = hora; s.iso = iso; s.buyUrl = url; return s; }
    private static MuvixParse.Group grupo(String sala, String formato, MuvixParse.Show... l) { MuvixParse.Group g = new MuvixParse.Group(); g.room = sala; g.format = formato; g.shows.addAll(java.util.Arrays.asList(l)); return g; }
    private static MuvixParse.Day dia(String fecha, MuvixParse.Group... l) { MuvixParse.Day d = new MuvixParse.Day(); d.date = fecha; d.groups.addAll(java.util.Arrays.asList(l)); return d; }
    private static MuvixParse.Movie peli() {
        MuvixParse.Film f = new MuvixParse.Film(); f.title = "PRUEBA"; f.poster = "https://muvix.cl/p.jpg";
        MuvixParse.Movie m = new MuvixParse.Movie(); m.key = "prueba"; m.title = "Prueba"; m.variants.add(f);
        return m;
    }

    @Test public void soloQuedanLasFuncionesQueSePuedenComprar() {
        MuvixParse.Detail d = new MuvixParse.Detail(); d.title = "Prueba";
        d.days.add(dia("23-12-2026", grupo("Tradicional", "2D | DOBLADA", show("21:00", "2026-12-23T21:00", COMPRA), show("15:00", "2026-12-23T15:00", COMPRA), show("19:30", "2026-12-23T19:30", COMPRA))));
        d.days.add(dia("24-12-2026", grupo("MX4D", "3D | SUBTITULADA", show("12:00", "2026-12-24T12:00", COMPRA))));
        Cine.Ficha f = Cine.armar(peli(), d, AHORA);
        assertTrue(f.leida); assertEquals(2, f.dias.size());
        assertEquals("Hoy", f.dias.get(0).nombre); assertEquals(2, f.dias.get(0).funciones);
        assertEquals("19:30", f.dias.get(0).salas.get(0).funciones.get(0).hora);
        assertEquals("Mañana", f.dias.get(1).nombre); assertEquals("MX4D · 3D subtitulada", f.dias.get(1).salas.get(0).nombre);
        assertTrue(f.venta, f.venta.startsWith("Entradas a la venta"));
        assertEquals("lo leído no cambia", 3, d.days.get(0).groups.get(0).shows.size());
    }

    @Test public void sinFuncionesSeDiceElMotivo() {
        MuvixParse.Detail d = new MuvixParse.Detail();
        assertEquals("Muvix todavía no publica funciones en Talca", Cine.armar(peli(), d, AHORA).venta);
        d.days.add(dia("23-12-2026", grupo("Tradicional", null, show("15:00", "2026-12-23T15:00", COMPRA))));
        Cine.Ficha f = Cine.armar(peli(), d, AHORA);
        assertTrue(f.dias.isEmpty()); assertEquals("Ya pasaron todas las funciones publicadas en Talca", f.venta);
    }

    @Test public void antesDeLeerLosHorariosSeVeLoDeLaCartelera() {
        MuvixParse.Movie m = peli(); m.presale = true; m.date = "jueves, 31 de diciembre de 2026";
        Cine.Ficha f = Cine.armar(m, null, AHORA);
        assertFalse(f.leida); assertEquals("Preventa", f.datos); assertEquals(m.date, f.estreno); assertNull(f.venta);
    }

    @Test public void soloSeCompraEnLaBoleteriaDeMuvix() {
        MuvixParse.Detail d = new MuvixParse.Detail();
        d.days.add(dia("24-12-2026", grupo("Tradicional", "2D | DOBLADA", show("12:00", "2026-12-24T12:00", "https://otro.sitio/pagar"), show("01:10", "2026-12-24T01:10", COMPRA))));
        java.util.List<Cine.Funcion> l = Cine.armar(peli(), d, AHORA).dias.get(0).salas.get(0).funciones;
        assertTrue(l.get(0).madrugada); assertEquals(COMPRA, l.get(0).enlace);
        assertNull("un enlace ajeno no se ofrece", l.get(1).enlace);
        assertNull(Cine.qr("https://otro.sitio/pagar", 200));
    }

    @Test public void elTrailerSoloEsDeYoutube() {
        assertTrue(Cine.deYoutube("https://www.youtube.com/watch?v=abc")); assertTrue(Cine.deYoutube("https://youtu.be/abc"));
        for (String u : new String[] { null, "", "http://youtube.com/x", "https://malyoutube.com/x", "https://youtube.com.otro.cl/x", "intent://youtube.com" }) assertFalse(String.valueOf(u), Cine.deYoutube(u));
    }

    @Test public void unaFechaQueYaPasoNoSeMuestra() {
        assertTrue(Cine.yaPaso("jueves, 17 de diciembre de 2026", AHORA)); assertTrue(Cine.yaPaso("miércoles, 23 de diciembre de 2026", AHORA));
        assertFalse(Cine.yaPaso("viernes, 1 de enero de 2027", AHORA)); assertFalse(Cine.yaPaso("pronto", AHORA)); assertFalse(Cine.yaPaso(null, AHORA));
        MuvixParse.Movie m = peli(); m.presale = true; m.date = "jueves, 17 de diciembre de 2026";
        assertNull(Cine.armar(m, null, AHORA).estreno);
    }

    @Test public void losDatosSeLeenBien() {
        assertEquals("Acción", Cine.genero("Accion")); assertEquals("Animación", Cine.genero(" Animacion "));
        assertEquals("Ciencia Ficción", Cine.genero("Ciencia Ficcion")); assertEquals("Drama", Cine.genero("Drama"));
        assertEquals("+14", Cine.edad(" 14")); assertEquals("TE", Cine.edad("TE"));
    }

    @Test public void unaClaveEsSoloTexto() {
        assertTrue(Cine.claveValida("avengers doomsday")); assertTrue(Cine.claveValida("duna parte 1 2021"));
        for (String s : new String[] { null, "", "../x", "https://a", "a:b", "ÑA" }) assertFalse(String.valueOf(s), Cine.claveValida(s));
    }
}
