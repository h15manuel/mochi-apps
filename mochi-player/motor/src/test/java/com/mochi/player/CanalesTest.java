package com.mochi.player;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** Favoritos, grupos y nombres: las reglas con que se guardan, y que nada muestre la dirección de una lista. */
public class CanalesTest {
    private static JSONObject con(String col, String... urls) throws Exception {
        JSONObject o = new JSONObject();
        for (String u : urls) Canales.alternar(o, col, "L", u);
        return o;
    }

    @Test public void favoritoSePoneYSeQuita() throws Exception {
        JSONObject o = new JSONObject();
        assertTrue(Canales.alternar(o, Canales.FAV, "L", "a"));
        assertEquals(0, Canales.lugar(o.optJSONArray(Canales.FAV), "L", "a"));
        assertEquals("el mismo canal en otra lista es otro", -1, Canales.lugar(o.optJSONArray(Canales.FAV), "M", "a"));
        assertFalse(Canales.alternar(o, Canales.FAV, "L", "a"));
        assertEquals(-1, Canales.lugar(o.optJSONArray(Canales.FAV), "L", "a"));
        assertEquals(-1, Canales.lugar(null, "L", "a"));
    }

    @Test public void ponerPrimeroNoPierdeNinguno() throws Exception {
        JSONObject o = con("Noche", "a", "b", "c");
        Canales.alFrente(o, "Noche", "L", "c");
        JSONArray a = o.getJSONArray("Noche");
        assertEquals(3, a.length());
        assertEquals("c", a.getJSONObject(0).getString("u"));
        assertEquals("a", a.getJSONObject(1).getString("u"));
        Canales.alFrente(o, "Noche", "L", "no está");
        assertEquals(3, o.getJSONArray("Noche").length());
    }

    @Test public void renombrarGrupoConservaSusCanales() throws Exception {
        JSONObject o = con("Noche", "a", "b");
        Canales.alternar(o, Canales.FAV, "L", "z");
        JSONObject n = Canales.renombrado(o, "Noche", "Para dormir");
        assertFalse(n.has("Noche"));
        assertEquals(2, n.getJSONArray("Para dormir").length());
        assertEquals(1, n.getJSONArray(Canales.FAV).length());
    }

    @Test public void losFavoritosNoSonUnGrupo() throws Exception {
        JSONObject o = con(Canales.FAV, "a");
        Canales.alternar(o, "Noche", "L", "a");
        assertEquals(Arrays.asList("Noche"), Canales.nombresDeGrupos(o));
        assertNotNull(Canales.nombreDeGrupo(o, Canales.FAV));
        assertNotNull(Canales.nombreDeGrupo(o, " Noche "));
        assertNotNull(Canales.nombreDeGrupo(o, "  "));
        assertNull(Canales.nombreDeGrupo(o, "Deportes"));
    }

    @Test public void nombresLimpiosYBusquedaSinTildes() {
        assertEquals("TVN", Canales.limpio("★ TVN | CL"));
        assertEquals("★", Canales.limpio("★"));
        Iptv.Ch ch = new Iptv.Ch(); ch.name = "Canción Más | CL"; ch.list = "L"; ch.url = "u";
        Canales.Canal k = new Canales.Canal(ch, "k0", "Mi lista", false, false, 0);
        assertTrue(Canales.coincide(k, " cancion mas "));
        assertTrue(Canales.coincide(k, ""));
        assertFalse(Canales.coincide(k, "tvn"));
    }

    @Test public void losMotivosNoTraenLaDireccion() {
        String secreto = "http://servidor/get.php?username=yo&password=clave";
        for (Exception e : new Exception[] { new java.io.FileNotFoundException(secreto), new java.net.UnknownHostException("servidor"), new java.net.SocketTimeoutException(secreto), new RuntimeException(secreto), new java.io.IOException((String) null) }) {
            String m = Canales.motivo(e);
            assertFalse(m, m.contains("servidor/") || m.contains("clave") || m.contains("http"));
        }
        assertEquals("El servidor respondió 404", Canales.motivo(new java.io.IOException("El servidor respondió 404")));
    }

    @Test public void soloIdsOpacos() {
        assertTrue(Canales.idValido("fav"));
        assertTrue(Canales.idValido("l0123456789abcdef"));
        assertTrue(Canales.idValido("g0123456789abcdef"));
        for (String x : new String[] { null, "", "c0123456789abcdef", "http://x", "l0123", "g0123456789abcdeF" }) assertFalse(Canales.idValido(x));
    }

    @Test public void haceCuanto() {
        long t = 1_000_000_000_000L, min = 60_000;
        assertEquals("", Canales.hace(0, t));
        assertEquals("recién", Canales.hace(t, t));
        assertEquals("hace 5 min", Canales.hace(t - 5 * min, t));
        assertEquals("hace 3 h", Canales.hace(t - 180 * min, t));
        assertEquals("ayer", Canales.hace(t - 30 * 60 * min, t));
        assertEquals("hace 3 días", Canales.hace(t - 72 * 60 * min, t));
    }

    @Test public void unVideoPorPartesNoEsUnaLista() {
        assertTrue(Iptv.esListaDeCanales("#EXTM3U\n#EXTINF:-1,TVN\nhttp://a"));
        assertFalse(Iptv.esListaDeCanales("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\na.ts"));
        assertFalse(Iptv.esListaDeCanales("<html></html>"));
    }

    @Test public void nombreDeUnVideo() throws Exception {
        assertEquals("Psyren · Cap. 9", Historial.nombreEn(new JSONObject().put("s", "Psyren").put("e", 9)));
        assertEquals("Título de la página", Historial.nombreEn(new JSONObject().put("t", "Título de la página")));
        assertNull(Historial.nombreEn(new JSONObject()));
    }
}
