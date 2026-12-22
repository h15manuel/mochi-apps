package com.mochi.puente;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Lo único que el celular sabe de Mochy Music: vincularse como un dispositivo más (el código de
 * «Añadir dispositivo»), firmar y reenviar llamadas a su control remoto, y leer una copia de su
 * biblioteca. Qué rutas llamar y qué tablas leer lo decide el módulo Mochy del conector (Worker).
 */
final class Mochy {
    static final String PAQUETE = "com.mochy.mochymusic";
    static final int PUERTO_VINCULAR = 47_802, PUERTO_MOCHY = 47_801, PUERTO_SALUDO = 47_811;
    private static final long COPIA_VALE_MS = 3 * 60_000L;

    private static SQLiteDatabase copia;
    private static long copiaHora;
    private static long desfase;
    private static ServerSocket saludo;

    private Mochy() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("mochy", Context.MODE_PRIVATE); }

    static String miId(Context c) {
        String id = prefs(c).getString("mi_id", null);
        if (id == null) { id = UUID.randomUUID().toString(); prefs(c).edit().putString("mi_id", id).apply(); }
        return id;
    }

    static boolean vinculado(Context c) { return prefs(c).getString("mochy_id", null) != null && Boveda.leer(c, "mochy_clave") != null; }

    static String nombreMochy(Context c) { return prefs(c).getString("mochy_nombre", "Mochy"); }

    // ---------- vincular ----------
    /** Escribe el código que muestra Mochy en «Añadir dispositivo». Devuelve el nombre del teléfono vinculado. */
    static String vincular(Context c, String codigo) throws Exception {
        String limpio = codigo.replaceAll("\\D", "");
        if (limpio.length() != 6) throw new IOException("El código tiene 6 dígitos.");
        KeyPair par = Firma.parNuevo();
        JSONObject cuerpo = new JSONObject()
            .put("phoneId", miId(c)).put("phoneName", "Mochi Puente").put("kind", "tablet")
            .put("port", iniciarSaludo(c)).put("pub", Firma.publica(par)).put("code", limpio);
        Respuesta r = llamar(PUERTO_VINCULAR, "POST", "/pair", cuerpo.toString().getBytes(StandardCharsets.UTF_8), null);
        if (r.estado == 403) throw new IOException("Código incorrecto. Revisa el que muestra Mochy.");
        if (r.estado == 409) throw new IOException(r.texto.contains("not pairing") ? "Abre «Añadir dispositivo» en Mochy primero." : "Mochy llegó al límite de 10 dispositivos.");
        if (r.estado == 426) throw new IOException("Actualiza Mochy Music.");
        if (r.estado != 200) throw new IOException("Mochy respondió " + r.estado + ".");
        JSONObject j = new JSONObject(r.texto);
        String suId = j.getString("tvId");
        String clave = Firma.claveCompartida(par, j.getString("pub"), limpio, miId(c), suId);
        Boveda.guardar(c, "mochy_clave", clave);
        prefs(c).edit().putString("mochy_id", suId).putString("mochy_nombre", j.optString("tvName", "Mochy"))
            .putInt("mochy_puerto", j.optInt("port", PUERTO_MOCHY) > 0 ? j.optInt("port", PUERTO_MOCHY) : PUERTO_MOCHY).apply();
        Registro.estado(null, "Vinculado con " + j.optString("tvName", "Mochy"));
        return j.optString("tvName", "Mochy");
    }

    static void olvidar(Context c) {
        Boveda.guardar(c, "mochy_clave", null);
        prefs(c).edit().remove("mochy_id").remove("mochy_nombre").remove("mochy_puerto").apply();
        cerrarCopia();
        Registro.estado(null, "Sin vincular");
    }

    // ---------- llamadas firmadas al control remoto ----------
    static final class Respuesta {
        final int estado; final String texto; final Map<String, String> cabeceras;
        Respuesta(int estado, String texto, Map<String, String> cabeceras) { this.estado = estado; this.texto = texto; this.cabeceras = cabeceras; }
    }

    /** Reenvía una llamada al control remoto de Mochy, firmada. Si Mochy está cerrado, lo abre y reintenta. */
    static Respuesta http(Context c, String metodo, String ruta, String cuerpo) throws Exception {
        if (!vinculado(c)) throw new IOException("Mochi Puente no está vinculado con Mochy Music.");
        if (ruta == null || !ruta.startsWith("/") || ruta.contains("..")) throw new IOException("Ruta inválida");
        byte[] datos = cuerpo == null ? null : cuerpo.getBytes(StandardCharsets.UTF_8);
        boolean abrio = false, desperto = false;
        for (int intento = 0; intento < 14; intento++) {
            // 1.5: primero se despierta Mochy sin pantalla (su servicio de música); la app se abre solo si a los ~4 s
            // sigue sin contestar. Para música no hace falta ver nada (pedido de Nacho, 21/12/2026).
            if (desperto && !abrio && intento >= 6) { abrirMochy(c); abrio = true; Registro.anotar("Mochy no despertó en segundo plano: lo abro"); }
            try {
                Respuesta r = firmada(c, puerto(c), metodo, ruta, datos);
                if (r.estado == 401 && "clock".equals(r.cabeceras.get("x-mochy-reason")) && r.cabeceras.get("x-mochy-time") != null) {
                    desfase = Long.parseLong(r.cabeceras.get("x-mochy-time")) - System.currentTimeMillis();
                    r = firmada(c, puerto(c), metodo, ruta, datos);
                }
                if (r.estado == 409 && r.texto.contains("isn't open") && intento < 13) {
                    if (!desperto) { desperto = true; if (!despertarSinPantalla(c) && !abrio) { abrirMochy(c); abrio = true; } }
                    Thread.sleep(700);
                    continue;
                }
                Registro.estado(null, "Vinculado con " + nombreMochy(c));
                return r;
            } catch (ConnectException e) {
                // su servidor se apaga cuando Mochy no está en uso: se abre Mochy y se espera
                if (!desperto) {
                    desperto = true;
                    if (despertarSinPantalla(c)) Registro.anotar("Despertando Mochy Music en segundo plano");
                    else if (!abrio) { abrirMochy(c); abrio = true; Registro.anotar("Abriendo Mochy Music"); }
                }
                if (intento == 3 && puerto(c) != PUERTO_MOCHY) prefs(c).edit().putInt("mochy_puerto", PUERTO_MOCHY).apply();
                Thread.sleep(800);
            }
        }
        throw new IOException("Mochy Music no respondió. Ábrelo una vez a mano.");
    }

    /** Prueba si el control remoto de Mochy contesta, sin abrir Mochy. */
    static Respuesta probar(Context c) throws Exception {
        if (!vinculado(c)) throw new IOException("Sin vincular");
        Respuesta r = firmada(c, puerto(c), "GET", "/now", null);
        if (r.estado == 401 && "clock".equals(r.cabeceras.get("x-mochy-reason")) && r.cabeceras.get("x-mochy-time") != null) {
            desfase = Long.parseLong(r.cabeceras.get("x-mochy-time")) - System.currentTimeMillis();
            r = firmada(c, puerto(c), "GET", "/now", null);
        }
        return r;
    }

    private static int puerto(Context c) { return prefs(c).getInt("mochy_puerto", PUERTO_MOCHY); }

    private static Respuesta firmada(Context c, int puerto, String metodo, String ruta, byte[] cuerpo) throws IOException {
        String auth = Firma.cabecera(miId(c), Boveda.leer(c, "mochy_clave"), desfase, metodo, ruta, Collections.<String, String>emptyMap(), cuerpo);
        return llamar(puerto, metodo, ruta, cuerpo, auth);
    }

    private static Respuesta llamar(int puerto, String metodo, String ruta, byte[] cuerpo, String auth) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL("http", "127.0.0.1", puerto, ruta).openConnection();
        try {
            h.setConnectTimeout(3000);
            h.setReadTimeout(20_000);
            h.setRequestMethod(metodo);
            h.setUseCaches(false);
            h.setRequestProperty("Connection", "close");
            if (auth != null) h.setRequestProperty(Firma.CABECERA, auth);
            if (cuerpo != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                h.setFixedLengthStreamingMode(cuerpo.length);
                try (OutputStream o = h.getOutputStream()) { o.write(cuerpo); }
            }
            int estado = h.getResponseCode();
            Map<String, String> cab = new HashMap<>();
            for (Map.Entry<String, java.util.List<String>> e : h.getHeaderFields().entrySet())
                if (e.getKey() != null && !e.getValue().isEmpty()) cab.put(e.getKey().toLowerCase(), e.getValue().get(0));
            InputStream in = estado >= 400 ? h.getErrorStream() : h.getInputStream();
            return new Respuesta(estado, in == null ? "" : new String(leerTodo(in, 4 * 1024 * 1024), StandardCharsets.UTF_8), cab);
        } finally {
            h.disconnect();
        }
    }

    // ---------- 1.5: despertar Mochy sin abrir su pantalla ----------
    private static final android.os.Handler PRINCIPAL = new android.os.Handler(android.os.Looper.getMainLooper());
    private static android.media.browse.MediaBrowser navegador;
    private static final Runnable SOLTAR = () -> {
        if (navegador != null) { try { navegador.disconnect(); } catch (Exception ignored) { } navegador = null; }
    };

    /**
     * Se conecta al servicio de música de Mochy (MediaBrowserService, la misma puerta que usan Android Auto y los
     * relojes): Android levanta Mochy en segundo plano, con su reproductor y su control remoto, sin mostrar nada.
     * La conexión se suelta sola a los 10 min sin pedidos. false si Mochy no tiene ese servicio (entonces se abre la app).
     */
    static boolean despertarSinPantalla(Context c) {
        java.util.List<android.content.pm.ResolveInfo> r = c.getPackageManager().queryIntentServices(
                new Intent("android.media.browse.MediaBrowserService").setPackage(PAQUETE), 0);
        if (r.isEmpty() || r.get(0).serviceInfo == null) return false;
        final android.content.ComponentName cn = new android.content.ComponentName(PAQUETE, r.get(0).serviceInfo.name);
        final Context app = c.getApplicationContext();
        PRINCIPAL.post(() -> {
            PRINCIPAL.removeCallbacks(SOLTAR);
            PRINCIPAL.postDelayed(SOLTAR, 10 * 60_000L);
            if (navegador != null) return;   // conectado o conectándose (se pone en null si falla o se corta)
            navegador = new android.media.browse.MediaBrowser(app, cn, new android.media.browse.MediaBrowser.ConnectionCallback() {
                @Override public void onConnectionFailed() { Registro.anotar("Mochy no aceptó la conexión en segundo plano"); navegador = null; }
                @Override public void onConnectionSuspended() { navegador = null; }
            }, null);
            try { navegador.connect(); } catch (Exception e) { navegador = null; }
        });
        return true;
    }

    static void abrirMochy(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(PAQUETE);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try { c.startActivity(i); } catch (Exception e) { Registro.anotar("Android no dejó abrir Mochy (falta «Mostrar sobre otras apps»)"); }
    }

    // ---------- la biblioteca: una copia de solo lectura ----------
    /** Corre una consulta de solo lectura en la copia de la biblioteca (se renueva cada 3 minutos). */
    static synchronized JSONObject sql(Context c, String consulta, JSONArray args) throws Exception { return sql(c, consulta, args, false); }

    /** 1.8: con sinAbrir, si la copia está vieja y Mochy no contesta, usa la última copia guardada (no abre Mochy en
     *  pantalla: el botón Moment no puede abrir apps sobre lo que estés haciendo). */
    static synchronized JSONObject sql(Context c, String consulta, JSONArray args, boolean sinAbrir) throws Exception {
        String q = consulta.trim();
        String inicio = q.length() >= 6 ? q.substring(0, 6).toUpperCase() : q.toUpperCase();
        if (!(inicio.startsWith("SELECT") || inicio.startsWith("WITH")) || q.replaceAll(";\\s*$", "").contains(";"))
            throw new IOException("Solo se permiten consultas de lectura.");
        SQLiteDatabase db = sinAbrir ? copiaSinAbrir(c) : copia(c);
        String[] a = new String[args == null ? 0 : args.length()];
        for (int i = 0; i < a.length; i++) a[i] = args.isNull(i) ? "" : args.getString(i);
        JSONArray filas = new JSONArray(), columnas = new JSONArray();
        try (Cursor cur = db.rawQuery(q, a)) {
            for (String n : cur.getColumnNames()) columnas.put(n);
            int n = cur.getColumnCount();
            while (cur.moveToNext() && filas.length() < 2000) {
                JSONArray f = new JSONArray();
                for (int i = 0; i < n; i++) {
                    switch (cur.getType(i)) {
                        case Cursor.FIELD_TYPE_NULL: f.put(JSONObject.NULL); break;
                        case Cursor.FIELD_TYPE_INTEGER: f.put(cur.getLong(i)); break;
                        case Cursor.FIELD_TYPE_FLOAT: f.put(cur.getDouble(i)); break;
                        case Cursor.FIELD_TYPE_STRING: f.put(cur.getString(i)); break;
                        default: f.put(JSONObject.NULL);
                    }
                }
                filas.put(f);
            }
        }
        return new JSONObject().put("columns", columnas).put("rows", filas);
    }

    private static SQLiteDatabase copia(Context c) throws Exception {
        if (copia != null && copia.isOpen() && System.currentTimeMillis() - copiaHora < COPIA_VALE_MS) return copia;
        Respuesta prueba = null;
        File nueva = new File(c.getCacheDir(), "biblioteca-nueva.db"), lista = new File(c.getCacheDir(), "biblioteca.db");
        for (int intento = 0; intento < 2; intento++) {
            HttpURLConnection h = (HttpURLConnection) new URL("http", "127.0.0.1", puerto(c), "/library").openConnection();
            try {
                h.setConnectTimeout(3000);
                h.setReadTimeout(60_000);
                h.setRequestProperty("Connection", "close");
                h.setRequestProperty(Firma.CABECERA, Firma.cabecera(miId(c), Boveda.leer(c, "mochy_clave"), desfase, "GET", "/library", Collections.<String, String>emptyMap(), null));
                int estado;
                try { estado = h.getResponseCode(); }
                catch (ConnectException e) {
                    // Mochy cerrado: una llamada normal lo abre y espera
                    http(c, "GET", "/now", null);
                    continue;
                }
                if (estado == 403) throw new IOException("En Mochy › Integración de dispositivos, activa compartir la biblioteca con Mochi Puente.");
                if (estado != 200) throw new IOException("Mochy no entregó la biblioteca (" + estado + ").");
                try (InputStream in = new GZIPInputStream(h.getInputStream(), 64 * 1024); OutputStream o = new FileOutputStream(nueva)) {
                    byte[] b = new byte[64 * 1024];
                    for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                }
                cerrarCopia();
                if (!nueva.renameTo(lista)) throw new IOException("No se pudo guardar la copia");
                copia = SQLiteDatabase.openDatabase(lista.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                copiaHora = System.currentTimeMillis();
                return copia;
            } finally {
                h.disconnect();
            }
        }
        throw new IOException("Mochy Music no respondió.");
    }

    private static SQLiteDatabase copiaSinAbrir(Context c) throws Exception {
        if (copia != null && copia.isOpen() && System.currentTimeMillis() - copiaHora < COPIA_VALE_MS) return copia;
        boolean mochyCorre;
        try (java.net.Socket s = new java.net.Socket()) { s.connect(new java.net.InetSocketAddress("127.0.0.1", puerto(c)), 800); mochyCorre = true; }
        catch (Exception e) { mochyCorre = false; }
        if (mochyCorre) { try { return copia(c); } catch (Exception ignorada) { } }
        if (copia != null && copia.isOpen()) return copia;
        File lista = new File(c.getCacheDir(), "biblioteca.db");
        if (!lista.exists()) throw new IOException("Todavía no hay copia de la biblioteca de Mochy");
        copia = SQLiteDatabase.openDatabase(lista.getPath(), null, SQLiteDatabase.OPEN_READONLY);
        copiaHora = 0;   // vieja: la próxima consulta normal la renueva
        return copia;
    }

    private static void cerrarCopia() {
        if (copia != null) { try { copia.close(); } catch (Exception ignorada) { } copia = null; }
    }

    // ---------- el saludo: Mochy pregunta cada 20 s si seguimos ahí ----------
    /** Contesta el «/hello» de Mochy (solo en el mismo celular). Devuelve el puerto donde escucha. */
    static synchronized int iniciarSaludo(Context contexto) {
        if (saludo != null && !saludo.isClosed()) return saludo.getLocalPort();
        final Context c = contexto.getApplicationContext();
        try {
            ServerSocket s;
            try { s = new ServerSocket(PUERTO_SALUDO, 8, InetAddress.getLoopbackAddress()); }
            catch (IOException e) { s = new ServerSocket(0, 8, InetAddress.getLoopbackAddress()); }
            saludo = s;
            final ServerSocket servidor = s;
            Thread t = new Thread(() -> {
                while (!servidor.isClosed()) {
                    try (java.net.Socket con = servidor.accept()) {
                        con.setSoTimeout(5000);
                        atender(c, con);
                    } catch (Exception ignorada) { }
                }
            }, "saludo-mochy");
            t.setDaemon(true);
            t.start();
            return s.getLocalPort();
        } catch (IOException e) {
            return PUERTO_SALUDO;
        }
    }

    private static void atender(Context c, java.net.Socket con) throws Exception {
        InputStream in = con.getInputStream();
        String primera = lineaHttp(in);
        Map<String, String> cab = new HashMap<>();
        for (String l = lineaHttp(in); !l.isEmpty(); l = lineaHttp(in)) {
            int i = l.indexOf(':');
            if (i > 0) cab.put(l.substring(0, i).trim().toLowerCase(), l.substring(i + 1).trim());
        }
        String[] p = primera.split(" ");
        int codigo = 404;
        if (p.length >= 2) {
            String objetivo = p[1], ruta = objetivo.split("\\?", 2)[0];
            Map<String, String> query = new HashMap<>();
            if (objetivo.contains("?")) for (String par : objetivo.split("\\?", 2)[1].split("&")) {
                if (par.isEmpty()) continue;
                String[] kv = par.split("=", 2);
                query.put(URLDecoder.decode(kv[0], "UTF-8"), kv.length > 1 ? URLDecoder.decode(kv[1], "UTF-8") : "");
            }
            String suId = prefs(c).getString("mochy_id", null);
            if ("/hello".equals(ruta) && suId != null && Firma.valida(cab.get("x-mochy-auth"), suId, Boveda.leer(c, "mochy_clave"), p[0], ruta, query, new byte[0])) {
                codigo = 200;
                try {
                    int suPuerto = Integer.parseInt(query.containsKey("port") ? query.get("port") : "-1");
                    if (suPuerto > 0 && suPuerto != puerto(c)) prefs(c).edit().putInt("mochy_puerto", suPuerto).apply();
                } catch (NumberFormatException ignorada) { }
            }
        }
        String cuerpo = codigo == 200 ? "{}" : "";
        String resp = "HTTP/1.1 " + codigo + (codigo == 200 ? " OK" : " Not Found") + "\r\nContent-Type: application/json\r\nContent-Length: "
            + cuerpo.length() + "\r\nConnection: close\r\n\r\n" + cuerpo;
        con.getOutputStream().write(resp.getBytes(StandardCharsets.UTF_8));
        con.getOutputStream().flush();
    }

    private static String lineaHttp(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int x;
        while ((x = in.read()) != -1 && x != '\n') { if (x != '\r') b.write(x); if (b.size() > 8192) break; }
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    static byte[] leerTodo(InputStream in, int maximo) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] t = new byte[16 * 1024];
        for (int n; (n = in.read(t)) > 0; ) { b.write(t, 0, n); if (b.size() > maximo) throw new IOException("Respuesta demasiado grande"); }
        in.close();
        return b.toByteArray();
    }

    static boolean puedeAbrirseSolo(Context c) { return Build.VERSION.SDK_INT < 29 || android.provider.Settings.canDrawOverlays(c); }
}
