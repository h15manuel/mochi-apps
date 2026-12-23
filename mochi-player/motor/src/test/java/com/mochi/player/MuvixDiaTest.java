package com.mochi.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.time.LocalDate;
import org.junit.Test;

/** 6.0: la fecha de estreno de Muvix pasa al calendario, y lo pegado en Explorar solo se abre si es http(s). */
public class MuvixDiaTest {
    @Test public void leeLaFechaCompleta() {
        assertEquals(LocalDate.of(2026, 12, 3).toEpochDay(), Muvix.dia("jueves, 03 de diciembre de 2026"));
        assertEquals(LocalDate.of(2027, 1, 15).toEpochDay(), Muvix.dia("Viernes, 15 de Enero de 2027"));
    }

    @Test public void loQueNoEntiendeNoVaAlCalendario() {
        assertEquals(-1, Muvix.dia(null));
        assertEquals(-1, Muvix.dia("Próximamente"));
        assertEquals(-1, Muvix.dia("jueves, 31 de febrero de 2027"));   // no existe
        assertEquals(-1, Muvix.dia("03 de brumario de 2026"));
    }

    @Test public void enlacePegado() {
        assertEquals("https://animeav1.com/media/frieren", Motor.enlaceEn("mira esto https://animeav1.com/media/frieren"));
        assertNull(Motor.enlaceEn("frieren"));
        assertEquals("rtsp://camara.local/1", Motor.enlaceEn("rtsp://camara.local/1"));   // como «Abrir enlace»
        assertNull(Motor.enlaceEn("file:///sdcard/x.mp4"));      // nunca archivos del equipo
        assertNull(Motor.enlaceEn(null));
        assertEquals("https://www.ejemplo.cl/v.mp4", Motor.enlaceEn("www.ejemplo.cl/v.mp4"));   // como «Abrir enlace»
        assertNull(Motor.enlaceEn("www"));
    }

    @Test public void lopegadoNoTraeCabecerasOcultas() {
        assertEquals("https://x.cl/v.m3u8", Motor.enlaceEn("https://x.cl/v.m3u8|Referer=https://otro.cl"));
    }
}
