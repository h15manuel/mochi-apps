package com.mochi.puente;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.8: el botón Moment (corazón) del JBL como atajo. En JBL One se deja el Moment con algo fácil de reconocer (una radio
 * que nunca escuches); Mochi Puente lo aprende una vez y, cada vez que lo aprietas, corta esa radio y pone una mezcla con
 * tus gustos de Mochy en la cola del parlante (que sigue sola).
 *
 * Bajo consumo: el parlante AVISA cuando cambia lo que suena (UPnP GENA); un paquete por Wi-Fi despierta al celular.
 * Receptor de avisos solo en la IP del Wi-Fi, solo acepta NOTIFY del parlante y en una ruta con un código al azar; nunca
 * ejecuta nada del cuerpo: solo hace que se vuelva a leer el estado (GetInfoEx). Fuera de la casa no hace nada.
 */
final class Moment {
    private static final String FIRMA = "moment_firma", ACTIVO = "moment_activo";
    private static final long ENFRIAR_MS = 60_000, RENOVAR_MS = 25 * 60_000L, REINTENTAR_MS = 5 * 60_000L;
    private static volatile ServerSocket servidor;
    private static volatile String token, ip, sid;
    private static volatile Upnp.Info antes;
    private static volatile long ultimoDisparo, aprenderHasta;
    private static volatile String estado = "Apagado", ultimoUso = "";
    private static final Object CANDADO = new Object();

    private Moment() {}

    static SharedPreferences ajustes(Context c) { return Servicio.ajustes(c); }
    static boolean activo(Context c) { return ajustes(c).getBoolean(ACTIVO, false); }
    static boolean aprendido(Context c) { return ajustes(c).contains(FIRMA); }
    static String estadoTexto() { return estado + (ultimoUso.isEmpty() ? "" : " · " + ultimoUso); }
    static String firmaTexto(Context c) {
        try { Upnp.Info f = Upnp.Info.de(new JSONObject(ajustes(c).getString(FIRMA, "{}"))); return (f.medio + " · " + (f.titulo.isEmpty() ? f.uri : f.titulo)).trim(); }
        catch (Exception e) { return ""; }
    }

    static void activar(Context c, boolean on) {
        ajustes(c).edit().putBoolean(ACTIVO, on).apply();
        if (on) iniciar(c); else detener(c);
    }

    // ---------- ciclo de vida ----------
    static void iniciar(Context c) {
        if (!activo(c)) return;
        Context app = c.getApplicationContext();
        new Thread(() -> mantener(app), "moment-iniciar").start();
    }

    static void detener(Context c) {
        synchronized (CANDADO) {
            if (ip != null && sid != null) { final String i = ip, s = sid; new Thread(() -> Upnp.cancelar(i, s)).start(); }
            sid = null;
            cerrarServidor();
            alarma(c.getApplicationContext(), 0);
            estado = "Apagado";
        }
        Registro.estado(null, null);
    }

    /** Se asegura de tener el receptor y la suscripción (la renueva si hace falta). Lo llaman el inicio y la alarma. */
    static void mantener(Context c) {
        if (!activo(c)) return;
        synchronized (CANDADO) {
            try {
                Descubre.Equipo eq = Parlante.ultimoEquipo();
                String i = eq != null ? eq.ip : null;
                if (i == null || !responde(i)) {
                    Descubre.Equipo e = Descubre.porNombre(c, Parlante.NOMBRE);
                    i = e == null ? null : e.ip;
                }
                if (i == null) { estado = "No encuentro el parlante (¿prendido? ¿estás en la casa?)"; alarma(c, REINTENTAR_MS); return; }
                if (!i.equals(ip)) { sid = null; cerrarServidor(); }
                ip = i;
                String cb = abrirServidor(c, i);
                Object[] r = sid != null ? Upnp.suscribir(i, null, sid, 3600) : null;
                if (r == null) { sid = null; r = Upnp.suscribir(i, cb, null, 3600); }
                if (r == null) { estado = "El parlante no aceptó los avisos"; alarma(c, REINTENTAR_MS); return; }
                sid = (String) r[0];
                estado = aprendido(c) ? "Escuchando el parlante: aprieta el corazón" : "Falta aprender el botón";
                antes = Upnp.infoEx(i);
                alarma(c, RENOVAR_MS);
            } catch (Exception e) {
                estado = "Sin avisos: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                alarma(c, REINTENTAR_MS);
            } finally { Registro.estado(null, null); }
        }
    }

    private static boolean responde(String i) {
        try (java.net.Socket s = new java.net.Socket()) { s.connect(new InetSocketAddress(i, Upnp.PUERTO), 1500); return true; }
        catch (Exception e) { return false; }
    }

    // ---------- receptor de avisos ----------
    private static String abrirServidor(Context c, String parlante) throws Exception {
        ServerSocket s = servidor;
        InetAddress mia;
        try (DatagramSocket d = new DatagramSocket()) { d.connect(InetAddress.getByName(parlante), 9); mia = d.getLocalAddress(); }
        if (s == null || s.isClosed() || !mia.equals(s.getInetAddress())) {
            cerrarServidor();
            byte[] b = new byte[16];
            new SecureRandom().nextBytes(b);
            StringBuilder t = new StringBuilder();
            for (byte x : b) t.append(String.format("%02x", x));
            token = t.toString();
            s = new ServerSocket(0, 8, mia);   // solo en la IP del Wi-Fi (nunca en datos móviles)
            servidor = s;
            final ServerSocket srv = s;
            final Context app = c.getApplicationContext();
            Thread h = new Thread(() -> escuchar(app, srv), "moment-avisos");
            h.setDaemon(true);
            h.start();
        }
        return "http://" + mia.getHostAddress() + ":" + s.getLocalPort() + "/m/" + token + "/";
    }

    private static void cerrarServidor() {
        ServerSocket s = servidor;
        servidor = null;
        if (s != null) try { s.close(); } catch (Exception ignorada) { }
    }

    private static void escuchar(Context c, ServerSocket srv) {
        while (!srv.isClosed()) {
            try (java.net.Socket con = srv.accept()) {
                con.setSoTimeout(5000);
                String desde = con.getInetAddress().getHostAddress();
                InputStream in = con.getInputStream();
                byte[] buf = new byte[4096];
                int n = in.read(buf);
                String cab = n > 0 ? new String(buf, 0, n, StandardCharsets.ISO_8859_1) : "";
                // solo el parlante, solo NOTIFY y solo nuestra ruta secreta; el cuerpo no se usa
                boolean valido = desde.equals(ip) && cab.startsWith("NOTIFY /m/" + token + "/");
                long leidos = Math.max(0, n);
                while (valido && leidos < 64 * 1024 && in.available() > 0) { int m = in.read(buf); if (m <= 0) break; leidos += m; }
                OutputStream o = con.getOutputStream();
                o.write((valido ? "HTTP/1.1 200 OK" : "HTTP/1.1 403 Forbidden").concat("\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                o.flush();
                if (valido) alAviso(c);
            } catch (Exception ignorada) { }
        }
    }

    /** Un aviso: se lee el estado al tiro y otra vez al rato (el título llega con atraso). */
    private static void alAviso(Context c) {
        new Thread(() -> {
            revisar(c);
            SystemClock.sleep(1500);
            revisar(c);
        }, "moment-revisar").start();
    }

    // ---------- decidir ----------
    static synchronized void revisar(Context c) {
        String i = ip;
        if (i == null) return;
        Upnp.Info ahora;
        try { ahora = Upnp.infoEx(i); } catch (Exception e) { return; }
        Upnp.Info previo = antes;
        antes = ahora;
        if (System.currentTimeMillis() < aprenderHasta) {
            if (ahora.sonando() && !ahora.esCast()) {
                try { ajustes(c).edit().putString(FIRMA, ahora.json().toString()).apply(); } catch (Exception ignorada) { }
                aprenderHasta = 0;
                estado = "Aprendido: " + firmaTexto(c);
                Registro.anotar("Moment aprendido (" + firmaTexto(c) + ")");
                Registro.estado(null, null);
            }
            return;
        }
        Upnp.Info firma;
        try { firma = Upnp.Info.de(new JSONObject(ajustes(c).getString(FIRMA, ""))); } catch (Exception e) { return; }
        if (coincide(previo, ahora, firma, System.currentTimeMillis() - ultimoDisparo)) disparar(c, i);
    }

    /** Pura (para probarla): ¿empezó recién lo del Moment? */
    static boolean coincide(Upnp.Info antes, Upnp.Info ahora, Upnp.Info firma, long desdeUltimo) {
        if (firma == null || firma.medio.isEmpty() || ahora == null || !ahora.sonando() || ahora.esCast()) return false;
        if (desdeUltimo < ENFRIAR_MS) return false;
        boolean es = ahora.medio.equalsIgnoreCase(firma.medio) && ahora.fuente.equalsIgnoreCase(firma.fuente)
            && ((!firma.uri.isEmpty() && ahora.uri.equals(firma.uri)) || (!firma.titulo.isEmpty() && ahora.titulo.equals(firma.titulo)));
        if (!es) return false;
        boolean yaEra = antes != null && antes.sonando() && antes.medio.equalsIgnoreCase(firma.medio) && antes.fuente.equalsIgnoreCase(firma.fuente)
            && (antes.uri.equals(ahora.uri) || antes.titulo.equals(ahora.titulo));
        return !yaEra;   // se dispara al entrar, no mientras dura
    }

    /** «Aprender»: lo próximo que empiece a sonar (que no sea Cast) en los siguientes 30 s queda como firma del Moment. */
    static void aprender(Context c) {
        aprenderHasta = System.currentTimeMillis() + 30_000;
        estado = "Aprieta el corazón del parlante (30 s)…";
        Registro.estado(null, null);
        Context app = c.getApplicationContext();
        new Thread(() -> {   // por si no llegan avisos: se mira cada 2 s mientras dura
            if (ip == null) mantener(app);
            while (System.currentTimeMillis() < aprenderHasta) { SystemClock.sleep(2000); revisar(app); }
            if (estado.startsWith("Aprieta")) { estado = "No escuché el botón: vuelve a intentarlo"; Registro.estado(null, null); }
        }, "moment-aprender").start();
    }

    /** Probar sin apretar el botón. */
    static void probar(Context c) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            Descubre.Equipo u = Parlante.ultimoEquipo();
            disparar(app, ip != null ? ip : (u == null ? null : u.ip));
        }, "moment-probar").start();
    }

    // ---------- reemplazar por tu música ----------
    private static void disparar(Context c, String i) {
        ultimoDisparo = System.currentTimeMillis();
        PowerManager.WakeLock wl = c.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mochipuente:moment");
        wl.acquire(45_000);
        try {
            Registro.anotar("Moment: pongo tu mezcla en el parlante");
            if (i != null) try { Upnp.stop(i); } catch (Exception ignorada) { }   // corta la radio al tiro («te escuché»)
            JSONArray canciones = mezcla(c, 80);
            if (canciones.length() == 0) { Registro.anotar("Moment: no hay canciones (¿Mochy vinculado?)"); return; }
            JSONObject r = Parlante.pedir(c, new JSONObject().put("accion", "cargar").put("canciones", canciones).put("relanzar", true));
            ultimoUso = "Último: " + new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date()) + ", " + r.optInt("en_cola") + " canciones";
            ultimoDisparo = System.currentTimeMillis();
        } catch (Exception e) {
            Registro.anotar("Moment: no pude poner la mezcla (" + e.getMessage() + ")");
        } finally {
            if (wl.isHeld()) wl.release();
            Registro.estado(null, null);
        }
    }

    /** Tus gustos de Mochy (favoritas al azar + más escuchadas en 90 días, intercaladas), sin abrir Mochy. */
    static JSONArray mezcla(Context c, int n) throws Exception {
        long desde = System.currentTimeMillis() - 90L * 86_400_000L;
        JSONObject fav = Mochy.sql(c, "SELECT s.id AS id, s.title AS title, s.thumbnailUrl AS thumb FROM song s WHERE s.liked = 1 ORDER BY RANDOM() LIMIT " + n, new JSONArray(), true);
        JSONObject top = Mochy.sql(c, "SELECT s.id AS id, s.title AS title, s.thumbnailUrl AS thumb FROM (SELECT songId, COUNT(*) AS plays FROM event WHERE timestamp >= "
            + desde + " GROUP BY songId) e JOIN song s ON s.id = e.songId ORDER BY e.plays DESC LIMIT " + n, new JSONArray(), true);
        List<String[]> a = filas(fav), b = filas(top);
        java.util.Collections.shuffle(b);
        LinkedHashMap<String, String[]> todas = new LinkedHashMap<>();
        for (int k = 0; todas.size() < n && (k < a.size() || k < b.size()); k++) {
            if (k < a.size()) todas.putIfAbsent(a.get(k)[0], a.get(k));
            if (k < b.size() && todas.size() < n) todas.putIfAbsent(b.get(k)[0], b.get(k));
        }
        Map<String, String> artistas = artistas(c, new ArrayList<>(todas.keySet()));
        JSONArray out = new JSONArray();
        for (String[] f : todas.values())
            out.put(new JSONObject().put("id", f[0]).put("title", f[1]).put("artist", artistas.getOrDefault(f[0], "")).put("thumb", f[2]));
        return out;
    }

    private static List<String[]> filas(JSONObject r) {
        List<String[]> l = new ArrayList<>();
        JSONArray rows = r.optJSONArray("rows");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONArray f = rows.optJSONArray(i);
            if (f != null && f.optString(0).matches("[A-Za-z0-9_-]{11}")) l.add(new String[] {f.optString(0), f.optString(1), f.isNull(2) ? "" : f.optString(2)});
        }
        return l;
    }

    private static Map<String, String> artistas(Context c, List<String> ids) throws Exception {
        Map<String, String> m = new HashMap<>();
        if (ids.isEmpty()) return m;
        StringBuilder marcas = new StringBuilder();
        JSONArray args = new JSONArray();
        for (String id : ids) { if (marcas.length() > 0) marcas.append(','); marcas.append('?'); args.put(id); }
        JSONObject r = Mochy.sql(c, "SELECT m.songId AS songId, a.name AS name FROM song_artist_map m JOIN artist a ON a.id = m.artistId WHERE m.songId IN ("
            + marcas + ") ORDER BY m.songId, m.position", args, true);
        JSONArray rows = r.optJSONArray("rows");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONArray f = rows.optJSONArray(i);
            String id = f.optString(0), nom = f.optString(1);
            m.put(id, m.containsKey(id) ? m.get(id) + ", " + nom : nom);
        }
        return m;
    }

    // ---------- alarma de renovación (no exacta; sirve en Doze) ----------
    private static void alarma(Context c, long enMs) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7, new Intent(c, Renovar.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        if (enMs > 0) am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + enMs, pi);
    }

    /** La alarma: renueva la suscripción o vuelve a buscar el parlante. No se exporta. */
    public static class Renovar extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            final PendingResult pr = goAsync();
            final Context app = c.getApplicationContext();
            new Thread(() -> { try { mantener(app); } finally { pr.finish(); } }, "moment-renovar").start();
        }
    }
}
