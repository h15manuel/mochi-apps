package com.mochi.puente;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;
import org.json.JSONObject;

/**
 * 1.11: las búsquedas de YouTube y YouTube Music salen desde el celular (YouTube responde 403 a Cloudflare).
 * Puerta cerrada: solo estos dos sitios y estas tres rutas, sin cuenta ni cookies. El conector manda datos sueltos que
 * se revisan uno por uno y aquí se arma el pedido; nunca viajan direcciones, encabezados ni cuerpos libres.
 */
final class BusquedaYt {
    private static final int MAX = 6 * 1024 * 1024;
    private static final Pattern VERSION = Pattern.compile("[12]\\.\\d{8}\\.\\d{2}\\.\\d{2}");
    private static final Pattern PARAMS = Pattern.compile("[A-Za-z0-9_=%-]{1,120}");
    private static final Pattern PAGINA = Pattern.compile("[A-Za-z0-9_-]{2,120}");
    private static final Pattern VIDEO = Pattern.compile("[A-Za-z0-9_-]{11}");

    private BusquedaYt() {}

    static JSONObject pedir(JSONObject a) throws Exception {
        boolean musica;
        switch (a.optString("sitio")) {
            case "musica": musica = true; break;
            case "youtube": musica = false; break;
            default: throw new IllegalArgumentException("Sitio no permitido");
        }
        String version = dato(a, "version", VERSION);
        JSONObject cuerpo = new JSONObject().put("context", new JSONObject().put("client", new JSONObject()
            .put("clientName", musica ? "WEB_REMIX" : "WEB").put("clientVersion", version).put("hl", "es-419").put("gl", "CL")));
        String ruta = a.optString("ruta");
        switch (ruta) {
            case "search": {
                String q = a.optString("query").trim();
                if (q.isEmpty() || q.length() > 200) throw new IllegalArgumentException("Búsqueda vacía o demasiado larga");
                cuerpo.put("query", q).put("params", dato(a, "params", PARAMS));
                break;
            }
            case "browse":
                cuerpo.put("browseId", dato(a, "browseId", PAGINA));
                break;
            case "next": {   // la radio de una canción
                String v = dato(a, "videoId", VIDEO);
                cuerpo.put("videoId", v).put("playlistId", "RDAMVM" + v).put("isAudioOnly", true);
                break;
            }
            default: throw new IllegalArgumentException("Búsqueda no permitida");
        }
        byte[] r = enviar(musica, ruta, version, cuerpo.toString().getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(b)) { z.write(r); }
        return new JSONObject().put("gz", Base64.getEncoder().encodeToString(b.toByteArray()));
    }

    private static String dato(JSONObject a, String clave, Pattern forma) {
        String v = a.optString(clave);
        if (!forma.matcher(v).matches()) throw new IllegalArgumentException("Dato inválido en la búsqueda: " + clave);
        return v;
    }

    private static byte[] enviar(boolean musica, String ruta, String version, byte[] cuerpo) throws IOException {
        String origen = musica ? "https://music.youtube.com" : "https://www.youtube.com";
        HttpURLConnection h = (HttpURLConnection) new URL(origen + "/youtubei/v1/" + ruta + "?prettyPrint=false").openConnection();
        try {
            // menos que los 25 s que espera el conector
            h.setConnectTimeout(7_000);
            h.setReadTimeout(12_000);
            h.setInstanceFollowRedirects(false);
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            h.setRequestProperty("Origin", origen);
            h.setRequestProperty("Referer", origen + "/");
            h.setRequestProperty("User-Agent", Bajador.UA);
            h.setRequestProperty("X-Youtube-Client-Name", musica ? "67" : "1");
            h.setRequestProperty("X-Youtube-Client-Version", version);
            try (OutputStream o = h.getOutputStream()) { o.write(cuerpo); }
            int codigo = h.getResponseCode();
            if (codigo != 200) throw new IOException("YouTube respondió " + codigo + " al celular");
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) {
                    b.write(buf, 0, n);
                    if (b.size() > MAX) throw new IOException("Respuesta de YouTube demasiado grande");
                }
            }
            return b.toByteArray();
        } finally { h.disconnect(); }
    }
}
