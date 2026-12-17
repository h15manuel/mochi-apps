package com.mochi.player;

import static org.junit.Assert.*;

import com.mochi.guide.domain.Sincronia;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

/** «Seguir viendo» entre aparatos: qué viaja y cómo entra. */
public class RecientesSyncTest {
    private static String u(int n) { return FuenteWeb.enlace("lain", n); }
    private static JSONObject r(String u, long p, long w) throws Exception { return new JSONObject().put("u", u).put("t", "x").put("p", p).put("w", w); }
    private static Sincronia.Reciente llega(String u, long p, long w) throws Exception { return new Sincronia.Reciente(u, RecientesSync.datos(r(u, p, w)), w); }
    private static List<String> urls(List<JSONObject> l) { List<String> o = new ArrayList<>(); for (JSONObject x : l) o.add(x.optString("u")); return o; }

    @Test public void losEnlacesSueltosNuncaViajan() {
        assertTrue(RecientesSync.viaja(u(2)));
        for (String s : new String[] { "https://usuario:clave@casa.cl/v.m3u8", "https://ejemplo.cl/v.mp4", "file:///sdcard/a.mp4", "", null }) assertFalse("" + s, RecientesSync.viaja(s));
    }

    @Test public void lasCabecerasNoSalen() throws Exception {
        String d = RecientesSync.datos(r(u(1), 5, 9).put("h", new JSONObject().put("Cookie", "secreto")).put("im", "http://inseguro/x.jpg"));
        assertFalse(d, d.contains("secreto") || d.contains("inseguro"));
        assertEquals("lo mismo da el mismo texto", d, RecientesSync.datos(new JSONObject(d)));
    }

    @Test public void loQueLlegaEntraSegunCuandoSeVio() throws Exception {
        List<JSONObject> aqui = Arrays.asList(r(u(9), 1, 900), r("https://ejemplo.cl/v.mp4", 1, 500), r(u(3), 1, 300));
        List<JSONObject> l = RecientesSync.juntar(aqui, Arrays.asList(llega(u(5), 7, 600), llega(u(3), 8, 950)));
        assertEquals(Arrays.asList(u(3), u(9), u(5), "https://ejemplo.cl/v.mp4"), urls(l));
        assertEquals(8, l.get(0).optLong("p"));
    }

    @Test public void siMientrasTantoLoSeguisteAquiGanaLoDeAqui() throws Exception {
        List<JSONObject> l = RecientesSync.juntar(Collections.singletonList(r(u(3), 99, 1000)), Collections.singletonList(llega(u(3), 1, 500)));
        assertEquals(1, l.size()); assertEquals(99, l.get(0).optLong("p"));
    }

    @Test public void loQuitadoSaleYUnEnlaceRaroNoEntra() throws Exception {
        List<JSONObject> l = RecientesSync.juntar(Collections.singletonList(r(u(3), 1, 100)),
                Arrays.asList(new Sincronia.Reciente(u(3), "", 200), llega("https://malo.cl/v.mp4", 1, 900), new Sincronia.Reciente(u(4), "basura", 900)));
        assertTrue("" + l, l.isEmpty());
    }

    /** Con el historial lleno, lo más viejo no cabe: no puede contar como novedad cada vez (se mandarían cosas para siempre). */
    @Test public void loQueNoCabeNoCuentaComoCambio() throws Exception {
        List<JSONObject> lleno = new ArrayList<>();
        for (int i = 0; i < 80; i++) lleno.add(r(u(100 + i), 1, 5000 - i));
        assertEquals(80, RecientesSync.juntar(lleno, Collections.singletonList(llega(u(1), 1, 10))).size());
        assertTrue(RecientesSync.sirven(lleno, Collections.singletonList(llega(u(1), 1, 10))).isEmpty());
        assertEquals(1, RecientesSync.sirven(lleno, Collections.singletonList(llega(u(1), 1, 9000))).size());
    }
}
