package com.casita.player;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.common.util.UriUtil;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.datasource.cache.ContentMetadata;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser;
import androidx.media3.exoplayer.upstream.ParsingLoadable;
import java.util.HashMap;
import java.util.Map;

/**
 * Precarga en segundo plano por delante de la reproducción, escribiendo en la misma caché
 * que usa el reproductor. Si el video cabe en el presupuesto lo baja entero; si no, mantiene
 * una ventana por delante.
 */
final class Prefetcher extends Thread {
    static final long CHUNK = 8 * Media.MB;
    static final long WINDOW_US = 240_000_000L;

    final Cache cache;
    final CacheDataSource.Factory cacheF;
    final DataSource.Factory direct;
    final Uri uri;
    final boolean hls;

    // Lo que el hilo principal va informando
    volatile long posMs, durMs;
    volatile boolean gate;            // el reproductor tiene colchón: se puede usar la red
    volatile boolean wantFull = true; // intentar bajarlo entero
    volatile HlsMultivariantPlaylist mv;
    volatile String variantUrl, audioUrl;
    volatile long bitrate;            // bits/s estimados de la variante elegida
    volatile long windowUs = WINDOW_US;
    /** true = precarga del capítulo siguiente: resuelve sola la lista y la variante. */
    boolean resolve;

    // Lo que informa el precargador
    volatile int percent = -1;
    volatile boolean fullActive, complete;
    volatile String error;

    private volatile boolean quit;
    private volatile CacheWriter writer;
    private final Map<String, HlsMediaPlaylist> lists = new HashMap<>();

    Prefetcher(Cache cache, CacheDataSource.Factory cacheF, DataSource.Factory direct, Uri uri, boolean hls) {
        super("prefetch");
        this.cache = cache; this.cacheF = cacheF; this.direct = direct; this.uri = uri; this.hls = hls;
    }

    void shutdown() {
        quit = true;
        CacheWriter w = writer;
        if (w != null) w.cancel();
        interrupt();
    }

    @Override public void run() {
        while (!quit) {
            try {
                if (resolve && variantUrl == null) resolveNext();
                boolean worked = hls ? stepHls() : stepFile();
                if (worked) error = null; else Thread.sleep(1000);
            } catch (InterruptedException e) {
                // salir o seguir
            } catch (Throwable e) {
                if (quit) break;
                error = String.valueOf(e.getMessage());
                android.util.Log.w("MochiPlayer", "precarga", e);
                try { Thread.sleep(4000); } catch (InterruptedException ignored) {}
            }
        }
    }

    private void write(DataSpec s) throws Exception {
        CacheWriter w = new CacheWriter(cacheF.createDataSource(), s, null, null);
        writer = w;
        try { if (!quit) w.cache(); } finally { writer = null; }
    }

    // ---------- Archivo por HTTP (MP4, MKV, TS...) ----------

    private long firstHole(String key, long from, long to) {
        long p = from;
        while (p < to) {
            long l = cache.getCachedLength(key, p, to - p);
            if (l > 0) p += l; else return p;
        }
        return -1;
    }

    private boolean stepFile() throws Exception {
        long dur = durMs;
        if (dur <= 0) return false;
        String key = uri.toString();
        long len = ContentMetadata.getContentLength(cache.getContentMetadata(key));
        if (len <= 0) return false;
        long have = cache.getCachedBytes(key, 0, len);
        percent = (int) (have * 100 / len);
        complete = have >= len;
        if (complete) return false;
        long max = Media.evictor.max();
        boolean full = wantFull && len <= max;
        fullActive = full;
        long cur = Math.max(0, Math.min(len, (long) (len * ((double) posMs / dur))));
        long window = Math.min(max / 2, 256 * Media.MB);
        long end = full ? len : Math.min(len, cur + window);
        long p = firstHole(key, cur, end);
        long limit = end;
        if (p < 0 && full) { p = firstHole(key, 0, cur); limit = cur; }
        if (p < 0 || !gate) return false;
        long hole = -cache.getCachedLength(key, p, limit - p);
        if (hole <= 0) return false;
        write(new DataSpec.Builder().setUri(uri).setPosition(p).setLength(Math.min(CHUNK, hole)).build());
        return true;
    }

    // ---------- HLS bajo demanda ----------

    private HlsMediaPlaylist list(String url) throws Exception {
        HlsMediaPlaylist pl = lists.get(url);
        if (pl != null) return pl;
        HlsMultivariantPlaylist m = mv;
        HlsPlaylistParser parser = m == null ? new HlsPlaylistParser() : new HlsPlaylistParser(m, null);
        HlsPlaylist r = ParsingLoadable.load(direct.createDataSource(), parser, Uri.parse(url), C.DATA_TYPE_MANIFEST);
        if (!(r instanceof HlsMediaPlaylist)) return null;
        pl = (HlsMediaPlaylist) r;
        if (pl.hasEndTag) lists.put(url, pl);
        return pl;
    }

    /** Para el capítulo siguiente: baja la lista maestra y elige la mejor variante. */
    private void resolveNext() throws Exception {
        HlsPlaylist r = ParsingLoadable.load(direct.createDataSource(), new HlsPlaylistParser(), uri, C.DATA_TYPE_MANIFEST);
        if (r instanceof HlsMultivariantPlaylist) {
            HlsMultivariantPlaylist m = (HlsMultivariantPlaylist) r;
            HlsMultivariantPlaylist.Variant best = null;
            for (HlsMultivariantPlaylist.Variant v : m.variants)
                if (best == null || v.format.bitrate > best.format.bitrate) best = v;
            if (best == null) throw new java.io.IOException("lista sin variantes");
            String a = null;
            for (HlsMultivariantPlaylist.Rendition x : m.audios)
                if (x.url != null && x.groupId != null && x.groupId.equals(best.audioGroupId)) { a = x.url.toString(); break; }
            mv = m; audioUrl = a; bitrate = Math.max(0, best.format.bitrate); variantUrl = best.url.toString();
        } else if (r instanceof HlsMediaPlaylist) {
            HlsMediaPlaylist pl = (HlsMediaPlaylist) r;
            if (pl.hasEndTag) lists.put(uri.toString(), pl);
            variantUrl = uri.toString();
        }
    }

    private static DataSpec spec(HlsMediaPlaylist pl, HlsMediaPlaylist.SegmentBase s) {
        return new DataSpec.Builder().setUri(UriUtil.resolveToUri(pl.baseUri, s.url))
                .setPosition(s.byteRangeOffset).setLength(s.byteRangeLength).build();
    }

    private boolean done(DataSpec s) {
        String k = s.uri.toString();
        if (s.length != C.LENGTH_UNSET) return cache.isCached(k, s.position, s.length);
        long len = ContentMetadata.getContentLength(cache.getContentMetadata(k));
        return len > 0 && cache.isCached(k, 0, len);
    }

    private boolean stepHls() throws Exception {
        String v = variantUrl, a = audioUrl;
        if (v == null) return false;
        HlsMediaPlaylist[] pls = { list(v), a == null ? null : list(a) };
        if (pls[0] == null || !pls[0].hasEndTag) return false;
        long durUs = pls[0].durationUs;
        long max = Media.evictor.max();
        long est = bitrate > 0 ? bitrate / 8 * (durUs / 1_000_000L) : 0;
        boolean full = wantFull && est <= max && Media.used() + 16 * Media.MB < max;
        fullActive = full;
        long posUs = posMs * 1000L;
        long endUs = full ? Long.MAX_VALUE : posUs + windowUs;

        int total = 0, ok = 0;
        HlsMediaPlaylist bestPl = null; HlsMediaPlaylist.Segment best = null; long bestRank = Long.MAX_VALUE;
        for (HlsMediaPlaylist pl : pls) {
            if (pl == null) continue;
            for (HlsMediaPlaylist.Segment s : pl.segments) {
                total++;
                if (done(spec(pl, s))) { ok++; continue; }
                long start = s.relativeStartTimeUs, endSeg = start + s.durationUs;
                long rank;
                if (endSeg > posUs && start < endUs) rank = start;                 // por delante: primero
                else if (full && endSeg <= posUs) rank = durUs + start;             // lo ya visto: al final
                else continue;
                if (rank < bestRank) { bestRank = rank; best = s; bestPl = pl; }
            }
        }
        percent = total == 0 ? -1 : ok * 100 / total;
        complete = total > 0 && ok == total;
        if (best == null || !gate) return false;
        if (best.initializationSegment != null) {
            DataSpec init = spec(bestPl, best.initializationSegment);
            if (!done(init)) write(init);
        }
        write(spec(bestPl, best));
        return true;
    }
}
