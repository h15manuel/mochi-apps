package com.mochi.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.json.JSONObject;
import org.junit.Test;

public class DescargasTest {
    @Test public void eligeLaMejorQueCabe() {
        int[] a = { 480, 1080, 720 }, b = { 1, 3, 2 };
        assertEquals(1, Descargas.elegir(a, b, 1080)); assertEquals(2, Descargas.elegir(a, b, 720)); assertEquals(0, Descargas.elegir(a, b, 480));
        assertEquals("si todas pasan, la más chica", 0, Descargas.elegir(a, b, 240));
        assertEquals("iguales de alto: la de más datos", 1, Descargas.elegir(new int[] { 720, 720 }, new int[] { 5, 9 }, 1080));
        assertEquals(-1, Descargas.elegir(new int[0], new int[0], 1080));
    }

    @Test public void seDetieneEnElTopeYDejaEspacio() {
        long gb = 1024 * Media.MB;
        assertNull(Descargas.tope(9 * gb, 10, 50 * gb));
        assertEquals("Llegaste al tope de 10 GB", Descargas.tope(10 * gb, 10, 50 * gb));
        assertNotNull(Descargas.tope(0, 10, 2 * gb - 1)); assertNull(Descargas.tope(0, 10, 2 * gb));
    }

    @Test public void laListaLocalNoNombraInternet() {
        String s = Descargas.indice("v", new long[] { 6_000_000, 4_200_000, 3_000_000 }, new String[] { "vi0.seg", "vi0.seg", "vi1.seg" }, new boolean[] { false, false, true });
        assertFalse(s.contains("http")); assertTrue(s.startsWith("#EXTM3U\n")); assertTrue(s.endsWith("#EXT-X-ENDLIST\n"));
        assertEquals("cada arranque se anota una vez", 3, s.split("#EXT-X-MAP").length);
        assertTrue(s.contains("#EXT-X-TARGETDURATION:6\n")); assertTrue(s.contains("#EXTINF:4.200000,\nv1.seg\n")); assertTrue(s.contains("#EXT-X-DISCONTINUITY\n#EXT-X-MAP:URI=\"vi1.seg\"\n"));
        assertTrue(Descargas.maestra(0, "avc1.64001f,mp4a.40.2").contains("BANDWIDTH=1,CODECS=\"avc1.64001f,mp4a.40.2\",AUDIO=\"a\"\nvideo.m3u8"));
    }

    @Test public void alReabrirSigueDondeIba() throws Exception {
        Descargas.Item i = new Descargas.Item(); i.mal = 5; i.numero = 3; i.serie = "Ranma ½"; i.estado = Descargas.Estado.BAJANDO; i.hechos = 7; i.total = 20; i.volumen = "3B9F-F0A8"; i.plan = "x"; i.alto = 720;
        Descargas.Item r = Descargas.Item.de(new JSONObject(i.json().toString()));
        assertEquals(Descargas.Estado.COLA, r.estado); assertEquals(7, r.hechos); assertEquals(35, r.porciento()); assertEquals("3B9F-F0A8", r.volumen); assertEquals("Ranma ½ · 3", r.titulo()); assertEquals("x", r.plan); assertEquals("la calidad pedida no cambia con el ajuste", 720, r.alto);
        assertEquals("un estado desconocido no se pone a bajar solo", Descargas.Estado.PAUSADA, Descargas.Item.de(new JSONObject("{\"m\":1,\"n\":1,\"e\":\"OTRO\"}")).estado);
    }

    @Test public void soloReconoceSusArchivos() {
        assertTrue(Descargas.esLocal("file:///data/x/5_3/index.m3u8")); assertFalse(Descargas.esLocal("https://a.cl/index.m3u8")); assertFalse(Descargas.esLocal(null));
    }

    @Test public void seBorraSolaRecienAlDia() {
        long dia = Descargas.UN_DIA, t = 1_000_000_000_000L;
        Descargas.Item i = new Descargas.Item(); i.estado = Descargas.Estado.LISTA;
        assertFalse("sin terminarla aquí, nunca", Descargas.toca(i, t + 99 * dia, 99 * dia, 4));
        i.vistoEn = t; i.vistoQuieto = 5000; i.vistoVez = 4;
        assertFalse(Descargas.toca(i, t + dia - 1, 5000 + dia - 1, 4)); assertTrue(Descargas.toca(i, t + dia, 5000 + dia, 4));
        assertFalse("adelantar la hora no la borra", Descargas.toca(i, t + 30 * dia, 6000, 4));
        assertFalse("con la hora hacia atrás, tras reiniciar, se espera", Descargas.toca(i, t - dia, 10, 5)); assertTrue(Descargas.toca(i, t + dia, 10, 5));
        i.conservar = true; assertFalse(Descargas.toca(i, t + 9 * dia, 9 * dia, 4));
        i.conservar = false; i.estado = Descargas.Estado.PAUSADA; assertFalse(Descargas.toca(i, t + 9 * dia, 9 * dia, 4));
    }
}
