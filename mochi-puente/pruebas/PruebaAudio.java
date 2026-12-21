package com.mochi.puente;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;

/**
 * Prueba del módulo Parlante (la corre GitHub Actions antes de compilar el APK): con NewPipe Extractor saca el audio
 * directo de unas canciones y comprueba que se pueda bajar con un GET simple, como lo hará el parlante.
 * No imprime las direcciones (llevan la IP del que las pide). Sale con error si ninguna funciona.
 */
public final class PruebaAudio {
    public static void main(String[] a) throws Exception {
        String[] ids = a.length > 0 ? a : new String[] {"twOUCvWppnY", "gh87sZtbYTA", "p_hf6YBzhw0"};
        int bien = 0;
        for (Object r : Audio.resolverVarias(Arrays.asList(ids))) {
            if (!(r instanceof Audio.Pista)) { System.out.println("FALLÓ  " + r); continue; }
            Audio.Pista p = (Audio.Pista) r;
            HttpURLConnection h = (HttpURLConnection) new URL(p.url).openConnection();
            h.setRequestProperty("Range", "bytes=0-65535");
            int c = h.getResponseCode();
            h.disconnect();
            System.out.println((c == 206 || c == 200 ? "OK     " : "NO BAJA ") + p.id + "  itag " + p.itag + "  " + p.mime
                + "  " + p.kbps + " kbps  " + p.duracion + " s  vence en " + (Audio.venceEn(p.url) / 60_000) + " min  HTTP " + c);
            if (c == 206 || c == 200) bien++;
        }
        System.out.println(bien + " de " + ids.length + " canciones con audio directo");
        if (bien == 0) System.exit(1);
    }
}
