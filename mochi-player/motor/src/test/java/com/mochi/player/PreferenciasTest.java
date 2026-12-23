package com.mochi.player;

import static org.junit.Assert.*;
import org.junit.Test;

/** La puerta interna solo acepta claves y valores conocidos: nada de escribir cualquier cosa en el archivo. */
public class PreferenciasTest {
    @Test public void clavesDeAudio() {
        assertTrue(ReglasReglasPreferencias.prefValida("av1_audio"));
        assertTrue(ReglasReglasPreferencias.prefValida("audio_animeflv"));
        assertFalse(ReglasReglasPreferencias.prefValida(null));
        assertFalse(ReglasReglasPreferencias.prefValida(""));
        assertFalse(ReglasReglasPreferencias.prefValida("monitor"));
        assertFalse(ReglasReglasPreferencias.prefValida("tmdb_key"));
        assertFalse(ReglasReglasPreferencias.prefValida("audio_"));
        assertFalse(ReglasReglasPreferencias.prefValida("audio_../x"));
        assertFalse(ReglasReglasPreferencias.prefValida("AUDIO_X"));
    }

    @Test public void valoresDeAudio() {
        assertTrue(ReglasReglasPreferencias.audioValido("SUB"));
        assertTrue(ReglasReglasPreferencias.audioValido("DUB"));
        assertFalse(ReglasReglasPreferencias.audioValido("sub"));
        assertFalse(ReglasReglasPreferencias.audioValido(""));
        assertFalse(ReglasReglasPreferencias.audioValido(null));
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
