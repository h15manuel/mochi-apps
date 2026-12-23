package com.mochi.player;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

/** «Seguir viendo» de Inicio usa la misma regla que la portada: lo último de cada serie, y después se filtra. */
public class SeguirTest {
    private static final String F = "https://animeav1.com/media/sousou-no-frieren/";

    private static JSONObject r(String u, long p, boolean fin, boolean sig) throws Exception {
        return new JSONObject().put("u", u).put("p", p).put("d", 1_440_000).put("fin", fin).put("sig", sig);
    }

    @Test public void alTerminarApareceElSiguienteNoUnoViejo() throws Exception {
        List<JSONObject> l = new ArrayList<>();
        l.add(r(F + "9", 0, false, true));     // lo dejó listo el reproductor al terminar el 8
        l.add(r(F + "8", 1_400_000, true, false));
        l.add(r(F + "3", 300_000, false, false));   // uno viejo a medias: no debe aparecer
        List<JSONObject> s = Motor.paraSeguir(l);
        assertEquals(1, s.size());
        assertEquals(F + "9", s.get(0).getString("u"));
    }

    @Test public void loTerminadoSinSiguienteNoAparece() throws Exception {
        List<JSONObject> l = new ArrayList<>();
        l.add(r(F + "12", 1_400_000, true, false));
        l.add(r(F + "5", 300_000, false, false));
        assertEquals(0, Motor.paraSeguir(l).size());
    }

    @Test public void loAMediasApareceUnaVezPorSerie() throws Exception {
        List<JSONObject> l = new ArrayList<>();
        l.add(r(F + "4", 600_000, false, false));
        l.add(r("https://animeav1.com/media/kusuriya-no-hitorigoto/2", 100_000, false, false));
        l.add(r(F + "3", 300_000, false, false));
        l.add(r("https://animeav1.com/media/dandadan/1", 0, false, false));   // sin empezar y sin «sig»: fuera
        List<JSONObject> s = Motor.paraSeguir(l);
        assertEquals(2, s.size());
        assertEquals(F + "4", s.get(0).getString("u"));
    }
}
