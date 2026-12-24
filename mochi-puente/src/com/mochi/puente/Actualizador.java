package com.mochi.puente;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONObject;

/**
 * 1.13: Mochi Puente se actualiza sola, con un botón y sin cable. Lee una ficha fija que deja GitHub Actions al compilar,
 * baja el APK, comprueba que llegó entero (sha256), que es esta app, con la misma firma y más nueva, y se lo pasa a Android,
 * que siempre pregunta antes de instalar.
 * Solo se usa desde la pantalla de la app: no hay ninguna orden del conector (IA) ni de ADB que llegue aquí.
 */
final class Actualizador {
    enum Paso { NADA, BUSCANDO, AL_DIA, HAY, FALTA_PERMISO, BAJANDO, CONFIRMANDO, FALLO }

    static final class Version {
        final long codigo, peso; final String nombre, url, sha256;
        Version(JSONObject o) throws Exception {
            codigo = o.getLong("codigo"); peso = o.getLong("peso");
            nombre = o.getString("version"); url = o.getString("url"); sha256 = o.getString("sha256");
            if (!url.startsWith(DESDE) || !sha256.matches("[0-9a-f]{64}") || !nombre.matches("[0-9.]{1,12}") || peso <= 0 || peso > MAXIMO)
                throw new IOException("ficha rara");
        }
    }

    private static final class NoSirve extends Exception { NoSirve(String s) { super(s); } }

    private static final String DESDE = "https://github.com/h15manuel/mochi-apps/releases/download/";
    private static final String FICHAS = DESDE + "versiones-mochi-puente/";
    private static final long MAXIMO = 200L * 1024 * 1024;
    private static final String PRUEBAS = "act_pruebas", REVISADO = "act_revisado", PIDIO = "act_pidio";

    // Todo cambia en el hilo de la pantalla.
    static Paso paso = Paso.NADA;
    static Version version;
    static int avance;
    static String fallo = "";
    private static Runnable oyente;
    private static final Handler PANTALLA = new Handler(Looper.getMainLooper());

    private Actualizador() {}

    static void escuchar(Runnable r) { oyente = r; }

    private static void poner(Paso p) { paso = p; if (oyente != null) oyente.run(); }

    private static void fallar(String porque) { fallo = porque; poner(Paso.FALLO); }

    private static PackageInfo yo(Context c, int como) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), como); }
        catch (PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
    }

    static String nombre(Context c) { return yo(c, 0).versionName; }
    static long codigo(Context c) { return yo(c, 0).getLongVersionCode(); }

    static boolean conPruebas(Context c) { return Servicio.ajustes(c).getBoolean(PRUEBAS, false); }
    static void ponerPruebas(Context c, boolean si) {
        Servicio.ajustes(c).edit().putBoolean(PRUEBAS, si).apply();
        buscar(c);
    }

    static boolean ocupado() { return paso == Paso.BUSCANDO || paso == Paso.BAJANDO || paso == Paso.CONFIRMANDO; }

    /** Al abrir la app: mira sola cada seis horas, y sigue si vienes de darle el permiso. */
    static void alAbrir(Context c) {
        long ahora = System.currentTimeMillis();
        boolean viene = ahora - Servicio.ajustes(c).getLong(PIDIO, 0) < 5 * 60_000 && puedeInstalar(c);
        // Si cerraste la pregunta de Android sin responder, el botón vuelve a servir.
        if (paso == Paso.CONFIRMANDO) poner(version == null ? Paso.NADA : Paso.HAY);
        if (viene) {
            Servicio.ajustes(c).edit().remove(PIDIO).apply();
            if (version != null) { if (paso == Paso.FALTA_PERMISO) paso = Paso.HAY; actualizar(c); } else revisar(c, true);
        } else if (!ocupado() && ahora - Servicio.ajustes(c).getLong(REVISADO, 0) > 6 * 3600_000L) buscar(c);
        else if (paso == Paso.NADA) revisar(c, false);
    }

    static void buscar(Context c) { revisar(c, false); }

    private static void revisar(Context contexto, boolean seguir) {
        if (ocupado()) return;
        Context c = contexto.getApplicationContext();
        boolean pruebas = conPruebas(c);
        poner(Paso.BUSCANDO);
        new Thread(() -> {
            try {
                Version v = ficha("estable");
                if (pruebas) { Version p = ficha("prueba"); if (p != null && (v == null || p.codigo > v.codigo)) v = p; }
                final Version nueva = v != null && v.codigo > codigo(c) ? v : null;
                PANTALLA.post(() -> {
                    Servicio.ajustes(c).edit().putLong(REVISADO, System.currentTimeMillis()).apply();
                    version = nueva;
                    poner(nueva == null ? Paso.AL_DIA : Paso.HAY);
                    if (seguir && nueva != null) actualizar(c);
                });
            } catch (Exception e) {
                PANTALLA.post(() -> fallar("No pude revisar si hay una versión nueva. Mira el internet e inténtalo de nuevo."));
            }
        }).start();
    }

    /** null si esa ficha todavía no existe. */
    private static Version ficha(String cual) throws Exception {
        HttpURLConnection h = abrir(FICHAS + cual + ".json");
        try {
            int r = h.getResponseCode();
            if (r == 404) return null;
            if (r != 200 || !"https".equals(h.getURL().getProtocol())) throw new IOException("respuesta " + r);
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] parte = new byte[8192];
            try (InputStream e = h.getInputStream()) {
                for (int n; (n = e.read(parte)) > 0; ) { b.write(parte, 0, n); if (b.size() > 64 * 1024) throw new IOException("ficha enorme"); }
            }
            return new Version(new JSONObject(b.toString("UTF-8")));
        } finally { h.disconnect(); }
    }

    private static HttpURLConnection abrir(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15_000); h.setReadTimeout(30_000);
        h.setRequestProperty("User-Agent", "MochiPuente");
        return h;
    }

    static boolean puedeInstalar(Context c) { return c.getPackageManager().canRequestPackageInstalls(); }

    /** La pantalla de Android donde se da el permiso. */
    static boolean pedirPermiso(Context c) {
        Servicio.ajustes(c).edit().putLong(PIDIO, System.currentTimeMillis()).apply();
        try { c.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()))); return true; }
        catch (RuntimeException e) { return false; }
    }

    static void actualizar(Context contexto) {
        Context c = contexto.getApplicationContext();
        Version v = version;
        if (v == null || ocupado()) return;
        if (!puedeInstalar(c)) { poner(Paso.FALTA_PERMISO); return; }
        avance = 0;
        poner(Paso.BAJANDO);
        new Thread(() -> {
            try {
                File f = bajar(c, v);
                comprobar(c, f, v);
                instalar(c, f);
            } catch (Exception e) {
                limpiar(c);
                PANTALLA.post(() -> fallar(e instanceof NoSirve ? e.getMessage() : "No se pudo bajar la versión nueva. Inténtalo de nuevo."));
            }
        }).start();
    }

    private static File carpeta(Context c) { return new File(c.getCacheDir(), "actualizar"); }

    static void limpiar(Context c) {
        File[] fs = carpeta(c).listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    private static File bajar(Context c, Version v) throws Exception {
        limpiar(c);
        carpeta(c).mkdirs();
        File f = new File(carpeta(c), "nueva.apk");
        HttpURLConnection h = abrir(v.url);
        try {
            if (h.getResponseCode() != 200 || !"https".equals(h.getURL().getProtocol())) throw new IOException("respuesta " + h.getResponseCode());
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            long van = 0; int marcado = 0;
            byte[] parte = new byte[128 * 1024];
            try (InputStream e = h.getInputStream(); OutputStream s = new FileOutputStream(f)) {
                for (int n; (n = e.read(parte)) > 0; ) {
                    van += n;
                    if (van > v.peso) throw new NoSirve("El archivo no es el publicado: no se instaló.");
                    s.write(parte, 0, n); md.update(parte, 0, n);
                    int ahora = (int) (van * 100 / v.peso);
                    if (ahora != marcado) { marcado = ahora; PANTALLA.post(() -> { avance = ahora; if (oyente != null) oyente.run(); }); }
                }
            }
            if (van != v.peso) throw new IOException("se cortó");
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(String.format("%02x", b));
            if (!hex.toString().equals(v.sha256)) throw new NoSirve("El archivo no es el publicado: no se instaló.");
        } finally { h.disconnect(); }
        return f;
    }

    private static Set<String> firmas(PackageInfo p) {
        Set<String> s = new HashSet<>();
        if (p.signingInfo != null && p.signingInfo.getApkContentsSigners() != null)
            for (Signature f : p.signingInfo.getApkContentsSigners()) s.add(f.toCharsString());
        return s;
    }

    private static void comprobar(Context c, File f, Version v) throws NoSirve {
        PackageInfo nueva = c.getPackageManager().getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (nueva == null) throw new NoSirve("El archivo está dañado: no se instaló.");
        Set<String> mia = firmas(yo(c, PackageManager.GET_SIGNING_CERTIFICATES));
        if (!c.getPackageName().equals(nueva.packageName) || mia.isEmpty() || !firmas(nueva).equals(mia))
            throw new NoSirve("No lleva la firma de Mochi Puente: no se instaló.");
        if (nueva.getLongVersionCode() != v.codigo || v.codigo <= codigo(c)) throw new NoSirve("No es más nueva que la que tienes.");
    }

    private static void instalar(Context c, File f) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(f.length());
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (OutputStream o = s.openWrite("base.apk", 0, f.length()); InputStream e = new FileInputStream(f)) {
                byte[] parte = new byte[128 * 1024];
                for (int n; (n = e.read(parte)) > 0; ) o.write(parte, 0, n);
                s.fsync(o);
            }
            // Android completa este aviso con el resultado: tiene que poder cambiarse, y por eso va dirigido solo a Resultado (no exportado).
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Resultado.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
        } catch (IOException | RuntimeException e) {
            try { pi.abandonSession(id); } catch (RuntimeException ya) { /* ya estaba cerrada */ }
            throw e;
        }
    }

    /** Lo que responde Android. No se exporta: solo lo llama el instalador con el aviso de esta app. */
    public static class Resultado extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            int r = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (r == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent pregunta = i.getParcelableExtra(Intent.EXTRA_INTENT);
                poner(Paso.CONFIRMANDO);
                try { c.startActivity(pregunta.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (RuntimeException e) { fallar("Android no mostró la pregunta para instalar."); }
                return;
            }
            limpiar(c);
            if (r == PackageInstaller.STATUS_SUCCESS) { version = null; Registro.anotar("Mochi Puente se actualizó"); poner(Paso.AL_DIA); }
            else if (r == PackageInstaller.STATUS_FAILURE_ABORTED && version != null) poner(Paso.HAY);   // dijo que no: queda ofrecida
            else if (r == PackageInstaller.STATUS_FAILURE_STORAGE) fallar("No hay espacio para instalarla.");
            else fallar("Android no la pudo instalar.");
        }
    }
}
