package com.mochi.player;

import static org.junit.Assert.*;
import org.junit.Test;

/** La puerta interna solo acepta claves y valores conocidos: nada de escribir cualquier cosa en el archivo. */
public class PreferenciasTest {
    @Test public void clavesDeAudio() {
        assertTrue(Preferencias.prefValida("av1_audio"));
        assertTrue(Preferencias.prefValida("audio_animeflv"));
        assertFalse(Preferencias.prefValida(null));
        assertFalse(Preferencias.prefValida(""));
        assertFalse(Preferencias.prefValida("monitor"));
        assertFalse(Preferencias.prefValida("tmdb_key"));
        assertFalse(Preferencias.prefValida("audio_"));
        assertFalse(Preferencias.prefValida("audio_../x"));
        assertFalse(Preferencias.prefValida("AUDIO_X"));
    }

    @Test public void valoresDeAudio() {
        assertTrue(Preferencias.audioValido("SUB"));
        assertTrue(Preferencias.audioValido("DUB"));
        assertFalse(Preferencias.audioValido("sub"));
        assertFalse(Preferencias.audioValido(""));
        assertFalse(Preferencias.audioValido(null));
    }

    @Test public void metodosDesconocidosSeRechazan() {
        assertFalse(Preferencias.valido(null, "av1_audio", null));
        assertFalse(Preferencias.valido("borrar", "av1_audio", null));
        assertFalse(Preferencias.valido("audio_leer", "tmdb_key", null));
        assertTrue(Preferencias.valido("audio_leer", "av1_audio", null));
        assertTrue(Preferencias.valido("monitor_leer", null, null));
        assertFalse(Preferencias.valido("monitor_poner", null, null));
        assertFalse(Preferencias.valido("audio_poner", "av1_audio", null));
    }
}
