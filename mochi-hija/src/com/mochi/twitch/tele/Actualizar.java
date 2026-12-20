package com.mochi.twitch.tele;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 3.18: actualizar Mochi Hija desde la misma tele, como Mochi Play. Mira las versiones oficiales, baja la nueva y comprueba que
 * llegó entera (tamaño y SHA‑256), que es Mochi Hija y que lleva la misma firma que la instalada; recién ahí la instala
 * con el mismo camino que usa Mochi TV (Apps). Solo se pide con el control, en la pantalla de la Hija: no hay orden remota.
 */
final class Actualizar {
    enum Paso { NADA, BUSCANDO, AL_DIA, HAY, BAJANDO, INSTALANDO, FALLO }

    /** Ficha fija que deja cada compilación: la consulta general de GitHub se agota a las 60 por hora para toda la casa. */
    private static final String FICHA = Versiones.DESDE + "mochi-hija-versiones/estable.json";
    private static final String LISTA = "https://api.github.com/repos/h15manuel/mochi-apps/releases?per_page=40";
    private static final long CADA = 12 * 3600_000L;

    private final Core core;
    volatile Paso paso = Paso.NADA;
    volatile int parte;            // % bajado
    volatile String fallo = "";
    volatile Versiones.Publicada nueva;
    volatile List<Versiones.Notas> notas = new ArrayList<>();
    private volatile boolean callada;
    private volatile long proximo;   // cuándo toca volver a mirar sola

    Actualizar(Core core) { this.core = core; }

    /** Al abrir la pantalla: en silencio y como mucho cada medio día. */
    void alAbrir() {
        if ((paso == Paso.NADA || paso == Paso.AL_DIA || paso == Paso.HAY) && SystemClock.elapsedRealtime() >= proximo) buscar(true);
    }

    synchronized void buscar(boolean callado) {
        if (!callado) callada = false;   // si ya buscaba en silencio, esta vez se cuenta cómo salió
        if (ocupado()) return;
        callada = callado;
        paso = Paso.BUSCANDO;
        hilo(() -> {
            try {
                List<Versiones.Publicada> todas = pedir();
                Versiones.Publicada v = Versiones.elegir(todas, Core.VERSION);
                if (v != null) notas = Versiones.pendientes(todas, Core.VERSION, v);
                nueva = v;
                proximo = SystemClock.elapsedRealtime() + CADA;
                paso = v != null ? Paso.HAY : Paso.AL_DIA;
            } catch (Exception e) {
                Log.w("ACTUALIZAR", "buscar: " + e.getClass().getSimpleName());
                proximo = SystemClock.elapsedRealtime() + 5 * 60_000;
                if (callada) paso = nueva != null ? Paso.HAY : Paso.NADA; else fallar("No pude revisar si hay una versión nueva. ¿Hay internet?");
            }
        });
    }

    synchronized void instalar() {
        Versiones.Publicada v = nueva;
        if (v == null || ocupado()) return;
        if (!Shell.ready()) { fallar("La tele todavía no puede instalar. Espera a que diga «Todo bien» y prueba de nuevo"); return; }
        if (core.apps.busy()) { fallar("Ya hay otra instalación en curso"); return; }
        String espacio = Apps.spaceProblem(v.peso);
        if (espacio != null) { fallar(espacio); return; }
        parte = 0;
        paso = Paso.BAJANDO;
        hilo(() -> {
            File f = core.apps.incoming("tele");
            try {
                bajar(v, f);
                comprobar(f, v);
                paso = Paso.INSTALANDO;
                Log.i("ACTUALIZAR", "Mochi Hija " + v.nombre() + " bajada y comprobada");
                core.apps.install(f, "tele");   // responde y se instala en 2 s; si sale bien, Android cierra este proceso
                Core.sleep(5000);
                while (core.running && core.apps.busy()) Core.sleep(500);
                if (!core.running) return;
                Core.sleep(3000);
                synchronized (core.store) { core.store.st.remove("pending_install"); }   // no salió: se puede volver a intentar
                core.store.saveState();
                String r = core.store.st.optString("last_result");
                fallar(r.startsWith("❌ Mochi Hija: ") ? "No se instaló: " + r.substring("❌ Mochi Hija: ".length()) : "La tele no la instaló. Prueba de nuevo");
            } catch (Exception e) {
                f.delete();
                boolean clara = e instanceof NoSirve || e instanceof IllegalStateException || e instanceof IllegalArgumentException;
                Log.w("ACTUALIZAR", clara ? e.getMessage() : e.getClass().getSimpleName());
                fallar(clara && e.getMessage() != null ? e.getMessage() : "No se pudo bajar la versión nueva. Prueba de nuevo");
            }
        });
    }

    boolean ocupado() { return paso == Paso.BUSCANDO || paso == Paso.BAJANDO || paso == Paso.INSTALANDO; }

    /** Qué trae la versión instalada (el NOVEDADES.md con que se compiló). */
    List<Versiones.Notas> propias() {
        List<Versiones.Notas> r = new ArrayList<>();
        try (InputStream in = core.ctx.getAssets().open("novedades.md")) { r.add(new Versiones.Notas(Core.VERSION, Versiones.cambios(new String(leer(in, 64 * 1024), "UTF-8")))); }
        catch (Exception ignored) { }
        return r;
    }

    private static final class NoSirve extends Exception { NoSirve(String m) { super(m); } }

    private void fallar(String porque) { fallo = porque; paso = Paso.FALLO; }
    private static void hilo(Runnable r) { new Thread(r, "actualizar").start(); }

    private static List<Versiones.Publicada> pedir() throws Exception {
        String j = texto(FICHA, 256 * 1024);
        if (j == null) j = texto(LISTA, 3 << 20);
        if (j == null) throw new IOException("sin lista");
        JSONArray a = new JSONArray(j);
        List<Versiones.Publicada> r = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || o.optBoolean("draft") || o.optBoolean("prerelease")) continue;
            JSONArray archivos = o.optJSONArray("assets");
            JSONObject apk = null;
            for (int k = 0; archivos != null && k < archivos.length() && apk == null; k++) {
                JSONObject x = archivos.optJSONObject(k);
                if (x != null && x.optString("browser_download_url").endsWith(".apk")) apk = x;
            }
            if (apk == null) apk = new JSONObject();   // de las anteriores solo interesan las notas
            r.add(new Versiones.Publicada(o.optString("tag_name"), o.isNull("body") ? "" : o.optString("body"),
                    apk.optString("browser_download_url"), apk.optString("digest"), apk.optLong("size")));
        }
        return r;
    }

    private static HttpURLConnection abrir(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        c.setRequestProperty("User-Agent", "MochiHija");
        return c;
    }

    /** null si no existe. */
    private static String texto(String url, int max) throws Exception {
        HttpURLConnection c = abrir(url);
        try {
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code != 200 || !"https".equals(c.getURL().getProtocol())) throw new IOException("respuesta " + code);
            try (InputStream in = c.getInputStream()) { return new String(leer(in, max), "UTF-8"); }
        } finally { c.disconnect(); }
    }

    private static byte[] leer(InputStream in, int max) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] p = new byte[16384];
        for (int n; (n = in.read(p)) >= 0; ) {
            if (b.size() + n > max) throw new IOException("demasiado grande");
            b.write(p, 0, n);
        }
        return b.toByteArray();
    }

    private void bajar(Versiones.Publicada v, File f) throws Exception {
        HttpURLConnection c = abrir(v.url);
        try {
            int code = c.getResponseCode();
            if (code != 200 || !"https".equals(c.getURL().getProtocol())) throw new IOException("respuesta " + code);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            long van = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] p = new byte[65536];
                for (int n; (n = in.read(p)) >= 0; ) {
                    van += n;
                    if (van > v.peso) throw new NoSirve("El archivo no coincide con el publicado: no se instaló");
                    out.write(p, 0, n);
                    md.update(p, 0, n);
                    parte = (int) (van * 100 / v.peso);
                }
            }
            if (van != v.peso) throw new IOException("se cortó");
            if (!Vinculo.hex(md.digest()).equals(v.sha256())) throw new NoSirve("El archivo no coincide con el publicado: no se instaló");
        } finally { c.disconnect(); }
    }

    private void comprobar(File f, Versiones.Publicada v) throws Exception {
        PackageManager pm = core.ctx.getPackageManager();
        PackageInfo neu = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (neu == null) throw new NoSirve("El archivo está dañado: no se instaló");
        Set<String> mia = firmas(pm.getPackageInfo(core.ctx.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES));
        if (!core.ctx.getPackageName().equals(neu.packageName) || mia.isEmpty() || !firmas(neu).equals(mia)) throw new NoSirve("No lleva la firma de Mochi Hija: no se instaló");
        if (!v.nombre().equals(neu.versionName)) throw new NoSirve("El archivo no es la versión anunciada: no se instaló");
    }

    private static Set<String> firmas(PackageInfo p) {
        Set<String> r = new HashSet<>();
        Signature[] s = p.signingInfo == null ? null : p.signingInfo.getApkContentsSigners();
        if (s != null) for (Signature x : s) r.add(x.toCharsString());
        return r;
    }
}
