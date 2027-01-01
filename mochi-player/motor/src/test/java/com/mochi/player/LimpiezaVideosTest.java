package com.mochi.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.RandomAccessFile;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LimpiezaVideosTest {
    @Rule public final TemporaryFolder carpeta = new TemporaryFolder();
    private static final long T = 1_800_000_000_000L, M = 60_000L;

    @Test public void esperaMediaHoraPorSiVuelves() {
        assertFalse(LimpiezaVideos.toca(T, T + 29 * M, false, false));
        assertTrue(LimpiezaVideos.toca(T, T + 30 * M, false, false));
        assertTrue("la tele estuvo apagada", LimpiezaVideos.toca(T, T + 900 * M, false, false));
    }
    @Test public void noBorraLoQuePediste() { assertFalse(LimpiezaVideos.toca(T, T + 900 * M, true, false)); }
    @Test public void noBorraConUnVideoAbierto() { assertFalse(LimpiezaVideos.toca(T, T + 900 * M, false, true)); }
    @Test public void sinNadaPendienteNoHaceNada() { assertFalse(LimpiezaVideos.toca(0, T, false, false)); }
    @Test public void conElRelojCambiadoNoSeQuedaParaSiempre() { assertTrue(LimpiezaVideos.toca(T, T - 900 * M, false, false)); }

    private File img(String n, int peso, long cuando) throws Exception {
        File f = carpeta.newFile(n);
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) { r.setLength(peso); }
        assertTrue(f.setLastModified(cuando));
        return f;
    }
    @Test public void lasCaratulasTienenTope() throws Exception {
        File vieja = img("a.jpg", 40, T), media = img("b.jpg", 40, T + M), nueva = img("c.jpg", 40, T + 2 * M);
        LimpiezaVideos.recortar(carpeta.getRoot(), 200);
        assertEquals(3, carpeta.getRoot().list().length);
        LimpiezaVideos.recortar(carpeta.getRoot(), 100);   // queda en tres cuartos del tope: no se recorta con cada imagen
        assertFalse(vieja.exists()); assertFalse(media.exists()); assertTrue(nueva.exists());
    }
}
