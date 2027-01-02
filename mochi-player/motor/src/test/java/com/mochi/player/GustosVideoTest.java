package com.mochi.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class GustosVideoTest {
    @Test public void unValorRaroVuelveAlDeFabrica() {
        assertEquals(1, GustosVideo.valido(-1, 3, 1)); assertEquals(1, GustosVideo.valido(3, 3, 1)); assertEquals(2, GustosVideo.valido(2, 3, 1));
    }
    @Test public void cadaTamanoEsMasGrandeQueElAnterior() {
        for (int i = 1; i < GustosVideo.TAMANOS.length; i++) assertTrue(GustosVideo.letra(i) > GustosVideo.letra(i - 1));
        assertTrue(GustosVideo.margen(1) > GustosVideo.margen(0));
    }
}
