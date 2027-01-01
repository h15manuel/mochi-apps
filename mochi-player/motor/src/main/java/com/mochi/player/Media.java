package com.mochi.player;

import android.content.Context;
import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheEvictor;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.SimpleCache;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Caché en disco compartida y fábricas de fuentes de datos. */
final class Media {
    /**
     * Las teles con chip Realtek (la TCL) guardan comprimidos los cuadros que decodifica el hardware, y su controlador gráfico
     * a veces se cae al descomprimirlos para una foto: cierra la app entera (22/12/2026, dos veces: eglCreateImageKHR →
     * rtk_video_decompress_plane). Ahí no se le pide nunca una foto al video; verlo no pasa por ese camino.
     */
    static final boolean FOTO_PELIGROSA = android.os.Build.HARDWARE.toLowerCase(java.util.Locale.ROOT).startsWith("rtd");
    /** Solo decodificadores por software: sus cuadros vienen sin comprimir y se pueden fotografiar. */
    static final androidx.media3.exoplayer.mediacodec.MediaCodecSelector POR_SOFTWARE = (tipo, seguro, tunel) -> {
        java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> l = new java.util.ArrayList<>();
        for (androidx.media3.exoplayer.mediacodec.MediaCodecInfo c : androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfos(tipo, seguro, tunel)) if (c.softwareOnly) l.add(c);
        return l;
    };

    static final long MB = 1024L * 1024L;
    /** Espacio que siempre queda libre en el disco de la tele. */
    static final long MARGIN = 700 * MB;
    static final String UA = "Mozilla/5.0 (Linux; Android 11; Smart TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36";

    static SimpleCache cache;
    static Evictor evictor;
    static File dir;
    /** true = no usar la caché en disco (en vivo, RTSP). */
    static volatile boolean noCache;

    static synchronized void init(Context c) {
        PuenteWeb.app = c.getApplicationContext();
        if (cache != null) return;
        dir = new File(c.getCacheDir(), "media");
        evictor = new Evictor(c.getSharedPreferences("p", 0).getLong("cap", 1024 * MB));
        cache = new SimpleCache(dir, evictor, new StandaloneDatabaseProvider(c.getApplicationContext()));
    }

    static long used() { return cache == null ? 0 : cache.getCacheSpace(); }
    static long free() { return dir == null ? 0 : dir.getUsableSpace(); }

    static void clear() {
        final Cache c = cache;
        if (c == null) return;
        new Thread(() -> {
            for (String k : new ArrayList<>(c.getKeys())) { try { c.removeResource(k); } catch (Throwable ignored) {} }
        }, "cache-clear").start();
    }

    /** Borra todo, video por video, mientras [sigue]. false si se cortó antes o algo no se pudo borrar. */
    static boolean borrarMientras(java.util.function.BooleanSupplier sigue) {
        boolean todo = true;
        for (String k : new ArrayList<>(cache.getKeys())) {
            if (!sigue.getAsBoolean()) return false;
            try { cache.removeResource(k); } catch (RuntimeException e) { todo = false; }
        }
        return todo;
    }

    static DataSource.Factory http(Map<String, String> headers) {
        Map<String, String> h = new HashMap<>();
        String ua = UA;
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) {
            if ("user-agent".equalsIgnoreCase(e.getKey())) ua = e.getValue(); else h.put(e.getKey(), e.getValue());
        }
        return new DefaultHttpDataSource.Factory().setUserAgent(ua).setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12000).setReadTimeoutMs(15000).setDefaultRequestProperties(h);
    }

    /** Fuente directa: HTTP/HTTPS y archivos por la vía normal; ftp:// y smb:// con sus propias fuentes. */
    static DataSource.Factory direct(Context c, Map<String, String> headers) {
        final DataSource.Factory def = new DefaultDataSource.Factory(c, http(headers));
        return () -> new Dispatch(def.createDataSource());
    }

    static final class Dispatch implements DataSource {
        final DataSource def;
        final List<TransferListener> listeners = new ArrayList<>();
        DataSource cur;
        Dispatch(DataSource def) { this.def = def; }
        private long abrir(DataSource d, DataSpec s) throws IOException {
            if (d != def) for (TransferListener t : listeners) d.addTransferListener(t);
            cur = d;
            return d.open(s);
        }
        @Override public long open(DataSpec s) throws IOException {
            String sc = s.uri.getScheme() == null ? "" : s.uri.getScheme().toLowerCase();
            if (sc.equals("ftp")) return abrir(new FtpDataSource(), s);
            if (PuenteWeb.usa(s.uri)) return abrir(new PuenteWeb.Fuente(), s);
            try { return abrir(def, s); }
            catch (HttpDataSource.InvalidResponseCodeException e) {
                // 5.0: el sitio solo atiende a navegadores: estos datos los baja el del sistema
                if (!PlayerActivity.esCloudflare(e) || !PuenteWeb.probar(s.uri)) throw e;
                try { def.close(); } catch (IOException ignored) { }
                try { long n = abrir(new PuenteWeb.Fuente(), s); PuenteWeb.sirvio(s.uri); return n; }
                catch (HttpDataSource.InvalidResponseCodeException x) { PuenteWeb.noSirvio(s.uri); throw e; }
            }
        }
        @Override public int read(byte[] b, int o, int l) throws IOException { return cur.read(b, o, l); }
        @Override public Uri getUri() { return cur == null ? null : cur.getUri(); }
        @Override public Map<String, List<String>> getResponseHeaders() {
            return cur == null ? java.util.Collections.<String, List<String>>emptyMap() : cur.getResponseHeaders();
        }
        @Override public void close() throws IOException { if (cur != null) { try { cur.close(); } finally { cur = null; } } }
        @Override public void addTransferListener(TransferListener t) { listeners.add(t); def.addTransferListener(t); }
    }

    static CacheDataSource.Factory cached(Context c, Map<String, String> headers) {
        return new CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(direct(c, headers))
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }

    /** Listas (m3u8/mpd) y todo lo que sea en vivo van directo; los segmentos y archivos pasan por la caché. */
    static DataSource.Factory routing(Context c, Map<String, String> headers) {
        final DataSource.Factory d = direct(c, headers);
        final CacheDataSource.Factory k = cached(c, headers);
        return () -> new Routing(k.createDataSource(), d.createDataSource());
    }

    static boolean isPlaylist(Uri u) {
        String p = u.getPath() == null ? "" : u.getPath().toLowerCase();
        return p.endsWith(".m3u8") || p.endsWith(".m3u") || p.endsWith(".mpd") || p.startsWith("/m3u8/");
    }

    static final class Routing implements DataSource {
        final DataSource cachedSrc, directSrc;
        DataSource cur;
        Routing(DataSource k, DataSource d) { cachedSrc = k; directSrc = d; }
        @Override public long open(DataSpec s) throws IOException {
            String sc = s.uri.getScheme();
            boolean web = "http".equals(sc) || "https".equals(sc) || "ftp".equals(sc);
            boolean dir = noCache || !web || s.isFlagSet(DataSpec.FLAG_ALLOW_GZIP) || isPlaylist(s.uri);
            cur = dir ? directSrc : cachedSrc;
            return cur.open(s);
        }
        @Override public int read(byte[] b, int o, int l) throws IOException { return cur.read(b, o, l); }
        @Override public Uri getUri() { return cur == null ? null : cur.getUri(); }
        @Override public Map<String, List<String>> getResponseHeaders() {
            return cur == null ? java.util.Collections.<String, List<String>>emptyMap() : cur.getResponseHeaders();
        }
        @Override public void close() throws IOException { if (cur != null) { try { cur.close(); } finally { cur = null; } } }
        @Override public void addTransferListener(TransferListener t) { cachedSrc.addTransferListener(t); directSrc.addTransferListener(t); }
    }

    /** LRU con tope que se puede cambiar y que además respeta el espacio libre real del disco. */
    static final class Evictor implements CacheEvictor {
        volatile long cap;
        private final TreeSet<CacheSpan> spans = new TreeSet<>((a, b) -> {
            long d = a.lastTouchTimestamp - b.lastTouchTimestamp;
            return d == 0 ? a.compareTo(b) : (d < 0 ? -1 : 1);
        });
        private long size;
        Evictor(long cap) { this.cap = cap; }

        /** Presupuesto real: el tope elegido, pero nunca dejando menos de MARGIN libre. */
        long max() {
            long room = free() + size - MARGIN;
            return Math.max(8 * MB, Math.min(cap, room));
        }
        @Override public boolean requiresCacheSpanTouches() { return true; }
        @Override public void onCacheInitialized() {}
        @Override public void onStartFile(Cache c, String key, long pos, long len) { if (len != C.LENGTH_UNSET) evict(c, len); }
        @Override public synchronized void onSpanAdded(Cache c, CacheSpan s) { spans.add(s); size += s.length; evict(c, 0); }
        @Override public synchronized void onSpanRemoved(Cache c, CacheSpan s) { if (spans.remove(s)) size -= s.length; }
        @Override public void onSpanTouched(Cache c, CacheSpan o, CacheSpan n) { onSpanRemoved(c, o); onSpanAdded(c, n); }
        private synchronized void evict(Cache c, long need) {
            long m = max();
            while (size + need > m && !spans.isEmpty()) c.removeSpan(spans.first());
        }
    }
}
