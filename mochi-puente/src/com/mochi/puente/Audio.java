package com.mochi.puente;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;

/**
 * 1.7: la dirección directa del audio de una canción de YouTube Music, para que el parlante la baje solo.
 * Con NewPipe Extractor. Prefiere Opus 251 (~160 kbps, la que eligió Nacho) y si no hay, AAC 140. Las direcciones van
 * atadas a la IP de la casa y duran ~6 h: se guardan en memoria hasta 30 min antes de vencer. Java puro.
 */
final class Audio {
    static final class Pista {
        final String id, url, mime;
        final int itag, kbps;
        final long duracion, vence;   // segundos; vence en ms de reloj
        Pista(String id, String url, String mime, int itag, int kbps, long duracion, long vence) {
            this.id = id; this.url = url; this.mime = mime; this.itag = itag; this.kbps = kbps;
            this.duracion = duracion; this.vence = vence;
        }
    }

    private static final Map<String, Pista> CACHE = new HashMap<>();
    private static final int INTENTOS = 3;
    private static final long PAUSA = 10 * 60_000L;
    private static volatile long pausaHasta;   // 1.11.1: YouTube pidió verificar; no se insiste para no alargar el bloqueo
    private static volatile boolean listo;

    private Audio() {}

    static synchronized void iniciar() {
        if (listo) return;
        NewPipe.init(new Bajador(), new Localization("es", "CL"), new ContentCountry("CL"));
        listo = true;
    }

    /** id de YouTube (11 caracteres) → mejor audio directo. Lanza excepción con un motivo claro si no se puede. */
    static Pista resolver(String id) throws Exception { return resolver(id, 30 * 60_000L); }
    static Pista resolver(String id, long minVigencia) throws Exception { return resolver(id, minVigencia, false); }

    /** minVigencia: lo que tiene que durar todavía la dirección guardada (para una cola larga, ~5 h).
     *  1.7.3: AAC 140 primero (el JBL no reproduce ~3 de cada 10 Opus 251: los salta sin aviso); opus=true pide Opus. */
    static Pista resolver(String id, long minVigencia, boolean opusPrimero) throws Exception {
        if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) throw new IllegalArgumentException("id de canción inválido");
        String clave = id + (opusPrimero ? "/opus" : "/aac");
        synchronized (CACHE) {
            Pista p = CACHE.get(clave);
            if (p != null && p.vence - System.currentTimeMillis() > minVigencia) return p;
        }
        iniciar();
        // 1.11.1: a veces (~1 de cada 8) YouTube da una dirección que entrega el primer mega y al resto responde 403: el
        // parlante no la puede tocar. Se revisa el final antes de usarla; si no sirve se pide otra y nunca se guarda.
        for (int intento = 0; intento < INTENTOS; intento++) {
            long falta = pausaHasta - System.currentTimeMillis();
            if (falta > 0) throw new IllegalStateException(BLOQUEO + (falta / 60_000 + 1) + " min.");
            Pista p;
            try { p = extraer(id, opusPrimero); }
            catch (Exception e) {
                if (!esBloqueo(e)) throw e;
                pausaHasta = System.currentTimeMillis() + PAUSA;
                throw new IllegalStateException(BLOQUEO + PAUSA / 60_000 + " min.", e);
            }
            if (!completa(p.url)) continue;
            synchronized (CACHE) {
                if (CACHE.size() > 300) CACHE.clear();
                CACHE.put(clave, p);
            }
            return p;
        }
        throw new IllegalStateException("YouTube está cortando el audio de " + id + " (403)");
    }

    private static final String BLOQUEO = "YouTube bloqueó por un rato el audio desde esta conexión (demasiados pedidos seguidos). No insistas: prueba de nuevo en ";

    private static boolean esBloqueo(Throwable e) {
        for (int i = 0; e != null && i < 5; i++, e = e.getCause()) {
            String m = String.valueOf(e.getMessage());
            if (m.contains("LOGIN_REQUIRED") || m.contains("not a bot") || m.contains("(429)")) return true;
        }
        return false;
    }

    /** 1.11.1: olvida las direcciones de esa canción (el parlante no pudo con ellas). */
    static void olvidar(String id) {
        synchronized (CACHE) { CACHE.remove(id + "/aac"); CACHE.remove(id + "/opus"); }
    }

    /** ¿YouTube entrega también el final? Pide solo el último kilobyte (clen= es el largo del archivo). */
    static boolean completa(String url) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[?&]clen=(\\d{1,12})").matcher(url);
        if (!m.find()) return true;   // sin largo no se puede revisar
        long largo = Long.parseLong(m.group(1));
        java.net.HttpURLConnection h = null;
        try {
            h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            h.setConnectTimeout(4_000);
            h.setReadTimeout(4_000);
            h.setRequestProperty("Range", "bytes=" + Math.max(0, largo - 1024) + "-" + (largo - 1));
            return h.getResponseCode() == 206;
        } catch (java.io.IOException e) { return false; }
        finally { if (h != null) h.disconnect(); }
    }

    private static Pista extraer(String id, boolean opusPrimero) throws Exception {
        StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=" + id);
        AudioStream opus = null, aac = null;
        for (AudioStream a : info.getAudioStreams()) {
            if (!a.isUrl() || a.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP) continue;
            if (a.getAudioTrackType() != null && a.getAudioTrackType().name().contains("DUBBED")) continue;
            if (a.getItag() == 251) opus = a;
            else if (a.getItag() == 140) aac = a;
            else if (opus == null && a.getFormat() == MediaFormat.WEBMA_OPUS && (aac == null)) opus = a;
            else if (aac == null && a.getFormat() == MediaFormat.M4A) aac = a;
        }
        AudioStream elegido = opusPrimero ? (opus != null ? opus : aac) : (aac != null ? aac : opus);
        if (elegido == null) throw new IllegalStateException("YouTube no dio un audio directo para " + id);
        boolean esOpus = elegido == opus;
        String url = elegido.getContent();
        return new Pista(id, url, esOpus ? "audio/webm; codecs=\"opus\"" : "audio/mp4", elegido.getItag(),
            Math.max(0, elegido.getAverageBitrate() > 0 ? elegido.getAverageBitrate() : elegido.getBitrate() / 1000),
            info.getDuration(), System.currentTimeMillis() + venceEn(url));
    }

    /** Lo que falta para que venza la dirección (parámetro expire=, en segundos epoch); 5 h si no viene. */
    static long venceEn(String url) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[?&]expire=(\\d{9,11})").matcher(url);
        if (!m.find()) return 5 * 3600_000L;
        return Math.max(0, Long.parseLong(m.group(1)) * 1000 - System.currentTimeMillis());
    }

    /** Para la prueba: varias de una vez, sin detenerse por una que falle. */
    static List<Object> resolverVarias(List<String> ids) {
        List<Object> r = new java.util.ArrayList<>();
        for (String id : ids) {
            try { r.add(resolver(id)); } catch (Exception e) { r.add(id + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())); }
        }
        return r;
    }
}
