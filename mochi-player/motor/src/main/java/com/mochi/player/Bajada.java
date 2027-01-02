package com.mochi.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.util.UriUtil;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser;
import androidx.media3.exoplayer.upstream.ParsingLoadable;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.ForegroundInfo;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Baja la cola de {@link Descargas}, de a un capítulo, con su aviso. Solo con Wi-Fi, salvo que se permitan los datos. */
public final class Bajada extends Worker {
    private static final String TRABAJO = "descargas", CANAL = "descargas";
    private static final int AVISO = 7301;

    public Bajada(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    static void partir(Context c) { encolar(c, ExistingWorkPolicy.APPEND_OR_REPLACE); }
    /** Cambió si se permiten los datos: lo que espera se pide de nuevo con la regla nueva. */
    static void reprogramar(Context c) { for (Descargas.Item i : Descargas.lista(c)) if (i.estado == Descargas.Estado.COLA || i.estado == Descargas.Estado.BAJANDO) { encolar(c, ExistingWorkPolicy.REPLACE); return; } }
    private static void encolar(Context c, ExistingWorkPolicy como) {
        WorkManager.getInstance(c).enqueueUniqueWork(TRABAJO, como, new OneTimeWorkRequest.Builder(Bajada.class)
            .setConstraints(new Constraints.Builder().setRequiredNetworkType(Descargas.conDatos(c) ? NetworkType.CONNECTED : NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build()).build());
    }

    /** Una sola bajada a la vez: al reemplazar un trabajo, el nuevo espera a que el viejo suelte sus archivos. */
    private static final Object TURNO = new Object();
    @NonNull @Override public Result doWork() { synchronized (TURNO) { return isStopped() ? Result.success() : cola(); } }

    private Result cola() {
        Context c = getApplicationContext();
        Media.init(c);
        Descargas.Item i;
        while (!isStopped() && (i = proximo(c)) != null) {
            final String k = i.clave();
            try {
                Descargas.cambiar(c, k, true, x -> { x.estado = Descargas.Estado.BAJANDO; x.motivo = ""; });
                avisar(i, 0);
                bajar(c, i);
            } catch (Detenida e) {
                if (e.motivo != null) Descargas.cambiar(c, k, true, x -> { x.estado = Descargas.Estado.PAUSADA; x.motivo = e.motivo; });
            } catch (FuenteWeb.SinVideo | Catalog.CatalogException | Descargas.SinTarjeta e) {
                fallo(c, k, e.getMessage());
            } catch (Exception e) {
                Log.w(PlayerActivity.TAG, "descarga: " + e.getClass().getSimpleName());
                if (isStopped()) break;
                Descargas.Item x = Descargas.de(c, i.mal, i.numero);
                if (x == null || x.estado != Descargas.Estado.BAJANDO) continue;   // la sacaste o la pausaste justo ahora
                if (!hayRed(c)) { enCola(c); return Result.retry(); }   // no es culpa del capítulo: se espera a internet
                if (x.intentos >= 3) fallo(c, k, "Se cortó varias veces. Toca para seguir");
                else { Descargas.alFinal(c, k); android.os.SystemClock.sleep(4000); }
            }
        }
        enCola(c);
        return Result.success();
    }

    private static boolean hayRed(Context c) {
        android.net.ConnectivityManager m = c.getSystemService(android.net.ConnectivityManager.class);
        android.net.NetworkCapabilities n = m.getNetworkCapabilities(m.getActiveNetwork());
        return n != null && n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
    private static void fallo(Context c, String k, String m) { Descargas.cambiar(c, k, true, x -> { x.estado = Descargas.Estado.FALLO; x.motivo = m == null ? "No se pudo descargar" : m; }); }
    private static void enCola(Context c) { for (Descargas.Item i : Descargas.lista(c)) if (i.estado == Descargas.Estado.BAJANDO) Descargas.cambiar(c, i.clave(), true, x -> x.estado = Descargas.Estado.COLA); }
    private static Descargas.Item proximo(Context c) { for (Descargas.Item i : Descargas.lista(c)) if (i.estado == Descargas.Estado.COLA) return i; return null; }

    /** La persona la pausó o la sacó (sin motivo), o algo no deja seguir (con motivo). */
    private static final class Detenida extends Exception { final String motivo; Detenida(String m) { motivo = m; } }

    private void mirar(Context c, String k, File d) throws Detenida, Descargas.SinTarjeta {
        if (isStopped()) throw new Detenida(null);
        long[] p = k.contains("_") ? new long[] { Long.parseLong(k.substring(0, k.indexOf('_'))), Long.parseLong(k.substring(k.indexOf('_') + 1)) } : new long[2];
        Descargas.Item i = Descargas.de(c, p[0], (int) p[1]);
        if (i == null || i.estado != Descargas.Estado.BAJANDO) throw new Detenida(null);
        if (!Descargas.conectada(c, i)) throw new Descargas.SinTarjeta();
        String m = Descargas.tope(Descargas.usados(c), Descargas.topeGb(c), d.getUsableSpace());
        if (m != null) throw new Detenida(m);
    }

    private void bajar(Context c, Descargas.Item i) throws Exception {
        final String k = i.clave();
        File d = Descargas.preparar(c, i);
        mirar(c, k, d);
        // El enlace se pide siempre de nuevo: los del sitio vencen.
        String pagina = AnimeAv1.enlacePorMal(i.mal, i.numero, () -> { });
        FuenteWeb f = FuenteWeb.de(pagina);
        if (f == null) throw new FuenteWeb.SinVideo("Ese sitio no se puede descargar");
        FuenteWeb.Video v = f.leer(pagina);
        String quiero = !i.audio.isEmpty() ? i.audio : Preferencias.audio(c, f.prefAudio());
        String audio = v.audios.containsKey(quiero) ? quiero : v.audios.keySet().iterator().next();
        DataSource.Factory red = Media.direct(c, v.headers);

        HlsPlaylist r = ParsingLoadable.load(red.createDataSource(), new HlsPlaylistParser(), Uri.parse(v.audios.get(audio)), C.DATA_TYPE_MANIFEST);
        HlsMediaPlaylist pv, pa = null; int bitrate = 0; String codecs = null, calidad = "";
        if (r instanceof HlsMultivariantPlaylist) {
            HlsMultivariantPlaylist m = (HlsMultivariantPlaylist) r;
            int n = m.variants.size(); int[] altos = new int[n], br = new int[n];
            for (int x = 0; x < n; x++) { altos[x] = Math.max(0, m.variants.get(x).format.height); br[x] = m.variants.get(x).format.bitrate; }
            int e = Descargas.elegir(altos, br, i.alto);
            if (e < 0) throw new FuenteWeb.SinVideo("El sitio no entregó el video");
            HlsMultivariantPlaylist.Variant w = m.variants.get(e);
            bitrate = br[e]; codecs = w.format.codecs; calidad = altos[e] > 0 ? altos[e] + "p" : "";
            pv = media(red, m, w.url);
            for (HlsMultivariantPlaylist.Rendition x : m.audios) if (x.url != null && x.groupId != null && x.groupId.equals(w.audioGroupId)) { pa = media(red, m, x.url); break; }
        } else pv = entera(r);

        final String plan = Descargas.plan(pv, pa, audio, calidad);
        if (!plan.equals(i.plan)) Descargas.vaciar(d);   // primera vez, o el sitio cambió el video
        final int total = pv.segments.size() + (pa == null ? 0 : pa.segments.size());
        final String fCalidad = calidad;
        final org.json.JSONObject datos = Descargas.datos(v);
        if (!Descargas.cambiar(c, k, true, x -> { x.pagina = pagina; x.audio = audio; x.plan = plan; x.calidad = fCalidad; x.datos = datos; x.total = total; x.hechos = 0; x.bytes = tamano(d); })) { d.delete(); throw new Detenida(null); }
        escribir(new File(d, Descargas.FICHA), Descargas.de(c, i.mal, i.numero).json().toString());

        int hechos = trozos(c, i, d, red, pv, "v", 0, total);
        if (pa != null) {
            trozos(c, i, d, red, pa, "a", hechos, total);
            escribir(new File(d, "audio.m3u8"), indice(pa, "a")); escribir(new File(d, "video.m3u8"), indice(pv, "v"));
        }
        escribir(new File(d, Descargas.INDICE), pa == null ? indice(pv, "v") : Descargas.maestra(bitrate, codecs));   // al final: con índice, está entero
        Descargas.cambiar(c, k, true, x -> { x.estado = Descargas.Estado.LISTA; x.hechos = total; x.bytes = tamano(d); x.motivo = ""; });
    }

    private static HlsMediaPlaylist media(DataSource.Factory red, HlsMultivariantPlaylist m, Uri u) throws IOException { return entera(ParsingLoadable.load(red.createDataSource(), new HlsPlaylistParser(m, null), u, C.DATA_TYPE_MANIFEST)); }
    private static HlsMediaPlaylist entera(HlsPlaylist r) throws IOException {
        if (!(r instanceof HlsMediaPlaylist) || !((HlsMediaPlaylist) r).hasEndTag || ((HlsMediaPlaylist) r).segments.isEmpty()) throw new FuenteWeb.SinVideo("Este video no se puede descargar");
        for (HlsMediaPlaylist.Segment s : ((HlsMediaPlaylist) r).segments) if (s.fullSegmentEncryptionKeyUri != null || s.drmInitData != null) throw new FuenteWeb.SinVideo("Este video viene protegido: no se descarga");
        return (HlsMediaPlaylist) r;
    }

    private int trozos(Context c, Descargas.Item i, File d, DataSource.Factory red, HlsMediaPlaylist p, String pre, int desde, int total) throws Exception {
        Map<String, String> inicios = inicios(p, pre);
        int n = desde, j = 0; long visto = 0;
        for (HlsMediaPlaylist.Segment s : p.segments) {
            if (s.initializationSegment != null) uno(red, p, s.initializationSegment, new File(d, inicios.get(llave(s.initializationSegment))));
            File f = new File(d, pre + j++ + ".seg");
            final long b = f.isFile() ? 0 : uno(red, p, s, f);
            final int h = ++n;
            long ya = android.os.SystemClock.elapsedRealtime();
            if (b > 0 || h == total) Descargas.cambiar(c, i.clave(), h % 20 == 0, x -> { x.hechos = h; x.bytes += b; });
            if (b > 0) { mirar(c, i.clave(), d); if (ya - visto > 1500) { visto = ya; avisar(i, h * 100 / Math.max(1, total)); } }
        }
        return n;
    }

    /** Baja un trozo entero o nada: primero con otro nombre. */
    private long uno(DataSource.Factory red, HlsMediaPlaylist p, HlsMediaPlaylist.SegmentBase s, File f) throws IOException {
        if (f.isFile()) return 0;
        File t = new File(f.getPath() + ".parte");
        DataSource ds = red.createDataSource(); long n = 0;
        try (FileOutputStream o = new FileOutputStream(t)) {
            long largo = ds.open(new DataSpec.Builder().setUri(UriUtil.resolveToUri(p.baseUri, s.url)).setPosition(s.byteRangeOffset).setLength(s.byteRangeLength).build());
            byte[] b = new byte[64 * 1024]; int x;
            while ((x = ds.read(b, 0, b.length)) != C.RESULT_END_OF_INPUT) { o.write(b, 0, x); n += x; if (isStopped()) throw new IOException("detenida"); }
            if (n == 0 || largo > 0 && n != largo) throw new IOException("trozo incompleto");
            o.getFD().sync();
        } catch (IOException e) { t.delete(); throw e; } finally { ds.close(); }
        if (!t.renameTo(f)) { t.delete(); throw new IOException("no se pudo guardar"); }
        return n;
    }

    private static String llave(HlsMediaPlaylist.SegmentBase s) { return s.url + "@" + s.byteRangeOffset; }
    private static Map<String, String> inicios(HlsMediaPlaylist p, String pre) {
        Map<String, String> m = new HashMap<>();
        for (HlsMediaPlaylist.Segment s : p.segments) if (s.initializationSegment != null && !m.containsKey(llave(s.initializationSegment))) m.put(llave(s.initializationSegment), pre + "i" + m.size() + ".seg");
        return m;
    }
    private static String indice(HlsMediaPlaylist p, String pre) {
        Map<String, String> m = inicios(p, pre); List<HlsMediaPlaylist.Segment> l = p.segments; int n = l.size();
        long[] d = new long[n]; String[] ini = new String[n]; boolean[] corte = new boolean[n];
        for (int i = 0; i < n; i++) {
            HlsMediaPlaylist.Segment s = l.get(i);
            d[i] = s.durationUs; ini[i] = s.initializationSegment == null ? null : m.get(llave(s.initializationSegment));
            corte[i] = i > 0 && s.relativeDiscontinuitySequence != l.get(i - 1).relativeDiscontinuitySequence;
        }
        return Descargas.indice(pre, d, ini, corte);
    }
    private static void escribir(File f, String s) throws IOException { try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); o.getFD().sync(); } }
    private static long tamano(File d) { long n = 0; File[] l = d.listFiles(); if (l != null) for (File f : l) n += f.length(); return n; }

    private void avisar(Descargas.Item i, int porciento) {
        Context c = getApplicationContext();
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CANAL, "Descargas", NotificationManager.IMPORTANCE_LOW));
        Intent v = new Intent().setClassName(c, "com.mochi.guide.MainActivity").putExtra(com.mochi.guide.data.ImportarKt.EXTRA_ABRIR, "descargas").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Notification n = new Notification.Builder(c, CANAL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(i.titulo()).setContentText("Descargando · " + porciento + " %")
            .setProgress(100, porciento, false).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(PendingIntent.getActivity(c, AVISO, v, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build();
        // Con la app atrás, Android puede no dejar: se baja igual, y si la corta sigue después donde iba.
        try { setForegroundAsync(Build.VERSION.SDK_INT >= 29 ? new ForegroundInfo(AVISO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) : new ForegroundInfo(AVISO, n)); }
        catch (RuntimeException e) { Log.i(PlayerActivity.TAG, "descarga sin aviso: " + e.getClass().getSimpleName()); }
    }
}
