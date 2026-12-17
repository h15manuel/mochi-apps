package com.mochi.puente;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;

/**
 * 1.7: la red de NewPipe Extractor (módulo Parlante), con HttpURLConnection. Java puro: sirve igual en el celular y en
 * la prueba de GitHub (pruebas/PruebaAudio.java). Solo habla con YouTube; nunca guarda cookies ni datos.
 */
final class Bajador extends Downloader {
    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0";
    private static final int MAX = 8 * 1024 * 1024;   // tope por respuesta

    @Override
    public Response execute(Request pedido) throws IOException, ReCaptchaException {
        HttpURLConnection h = (HttpURLConnection) new URL(pedido.url()).openConnection();
        h.setConnectTimeout(10_000);
        h.setReadTimeout(20_000);
        h.setInstanceFollowRedirects(true);
        h.setRequestMethod(pedido.httpMethod());
        h.setRequestProperty("User-Agent", UA);
        for (Map.Entry<String, List<String>> e : pedido.headers().entrySet()) {
            boolean primero = true;   // el primero reemplaza (por ejemplo el User-Agent de arriba), el resto se suma
            for (String v : e.getValue()) {
                if (primero) h.setRequestProperty(e.getKey(), v); else h.addRequestProperty(e.getKey(), v);
                primero = false;
            }
        }
        byte[] datos = pedido.dataToSend();
        if (datos != null) {
            h.setDoOutput(true);
            try (OutputStream o = h.getOutputStream()) { o.write(datos); }
        }
        int codigo = h.getResponseCode();
        if (codigo == 429) { h.disconnect(); throw new ReCaptchaException("YouTube pidió verificar (429)", pedido.url()); }
        String cuerpo = "";
        if (!"HEAD".equals(pedido.httpMethod())) {
            InputStream in = codigo >= 400 ? h.getErrorStream() : h.getInputStream();
            if (in != null) try (InputStream i = in) { cuerpo = leer(i); }
        }
        Response r = new Response(codigo, h.getResponseMessage(), h.getHeaderFields(), cuerpo, h.getURL().toString());
        h.disconnect();
        return r;
    }

    private static String leer(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            b.write(buf, 0, n);
            if (b.size() > MAX) throw new IOException("Respuesta demasiado grande");
        }
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }
}
