package com.mochi.player;

import static org.junit.Assert.*;
import org.junit.Test;

/** La puerta interna solo acepta claves y valores conocidos: nada de escribir cualquier cosa en el archivo. */
public class PreferenciasTest {
    @Test public void clavesDeAudio() {
        assertTrue(ReglasPreferencias.prefValida("av1_audio"));
        assertTrue(ReglasPreferencias.prefValida("audio_animeflv"));
        assertFalse(ReglasPreferencias.prefValida(null));
        assertFalse(ReglasPreferencias.prefValida(""));
        assertFalse(ReglasPreferencias.prefValida("monitor"));
        assertFalse(ReglasPreferencias.prefValida("tmdb_key"));
        assertFalse(ReglasPreferencias.prefValida("audio_"));
        assertFalse(ReglasPreferencias.prefValida("audio_../x"));
        assertFalse(ReglasPreferencias.prefValida("AUDIO_X"));
    }

    @Test public void valoresDeAudio() {
        assertTrue(ReglasPreferencias.audioValido("SUB"));
        assertTrue(ReglasPreferencias.audioValido("DUB"));
        assertFalse(ReglasPreferencias.audioValido("sub"));
        assertFalse(ReglasPreferencias.audioValido(""));
        assertFalse(ReglasPreferencias.audioValido(null));
        for (String v : new String[] { "auto", "si", "no" }) assertTrue(ReglasPreferencias.paginasValida(v));
        assertFalse(ReglasPreferencias.paginasValida("siempre"));
        assertFalse(ReglasPreferencias.paginasValida(null));
    }

    @Test public void cambiosConValor() {
        assertTrue(ReglasPreferencias.valido("audio_poner", "av1_audio", true, true, "DUB"));
        assertFalse(ReglasPreferencias.valido("audio_poner", "av1_audio", true, true, "doblado"));
        assertTrue(ReglasPreferencias.valido("monitor_poner", null, true, true, null));
        assertFalse(ReglasPreferencias.valido("monitor_poner", null, true, false, null));
    }

    @Test public void metodosDesconocidosSeRechazan() {
        assertFalse(ReglasPreferencias.valido(null, "av1_audio", false, false, null));
        assertFalse(ReglasPreferencias.valido("borrar", "av1_audio", false, false, null));
        assertFalse(ReglasPreferencias.valido("audio_leer", "tmdb_key", false, false, null));
        assertTrue(ReglasPreferencias.valido("audio_leer", "av1_audio", false, false, null));
        assertTrue(ReglasPreferencias.valido("monitor_leer", null, false, false, null));
        assertFalse(ReglasPreferencias.valido("monitor_poner", null, false, false, null));
        assertFalse(ReglasPreferencias.valido("audio_poner", "av1_audio", false, false, null));
    }
}
