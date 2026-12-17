package com.mochi.twitch.tele;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/** Lo que se hace en la tele: abrir canales, teclas, capturas, temperatura, apps. */
final class Device {
    static final String TWITCH = "tv.twitch.android.app";
    /** Lo que informa foreground() cuando está en pantalla el navegador propio de Twitch (TwitchWeb, ajuste twitch_web). */
    static final String TWITCH_WEB = "com.mochi.twitch.tele.twitch";
    /** Proceso del navegador propio (para saber si suena). */
    static final String WEB_PROC = "com.mochi.twitch.tele:web";
    static final String YOUTUBE = "com.google.android.youtube.tv";
    /** App oficial de Kick para Android TV (se puede cambiar con «set kick_package»). */
    static final String KICK = "com.kick.mobile";
    /** Última vez que la Hija despertó el aparato o mandó una tecla (Tele compartida: no confundirlo con la tele). */
    static volatile long lastWakeAt;
    static final Map<String, int[]> KEYS = new HashMap<>();
    static {
        KEYS.put("home", new int[]{3}); KEYS.put("back", new int[]{4}); KEYS.put("up", new int[]{19}); KEYS.put("down", new int[]{20});
        KEYS.put("left", new int[]{21}); KEYS.put("right", new int[]{22}); KEYS.put("select", new int[]{23});
        KEYS.put("volume_up", new int[]{24}); KEYS.put("volume_down", new int[]{25}); KEYS.put("mute", new int[]{164});
        KEYS.put("play_pause", new int[]{85}); KEYS.put("media_next", new int[]{87}); KEYS.put("media_previous", new int[]{88});
    }
    private static final Pattern TOP = Pattern.compile("topResumedActivity=ActivityRecord\\{\\S+ u\\d+ ([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)");
    private static final Pattern TEMP = Pattern.compile("mValue=([0-9.]+), mType=-?\\d+, mName=([A-Za-z0-9_]+)");
    private final Context ctx;
    private Store store;
    final Object lock = new Object();   // una acción visible en la tele a la vez

    Device(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    void setStore(Store s) { store = s; }

    private Kick kick;
    void setKick(Kick k) { kick = k; }

    /** ¿La app de Kick está en pantalla? (su video sale como hueco en la captura) */
    private boolean kickUp() {
        try { return kick != null && store != null && kickPkg().equals(foreground()); } catch (Exception e) { return false; }
    }

    String kickPkg() {
        String p = store == null ? "" : store.cfg.optString("kick_package", "");
        return p.matches("[A-Za-z0-9_.]{3,100}") ? p : KICK;
    }

    boolean installed(String pkg) {
        try { ctx.getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    /** Cuándo durmió la Hija el aparato a propósito («Apagar la tele»): no es el botón de encendido. */
    static volatile long lastSleepAt;

    /** Versión instalada de una app (para el registro), o «?». */
    String versionOf(String pkg) {
        try { return ctx.getPackageManager().getPackageInfo(pkg, 0).versionName; } catch (Exception e) { return "?"; }
    }

    /** Formas de abrir un canal en la app de Kick (cada aparato recuerda la que le funcionó). */
    static final String[] KICK_METHODS = {"puente de Mochi", "puente con Kick reiniciado"};

    /**
     * Abre un canal de Kick por el puente ([KickPuente]): Kick TV no acepta enlaces, pero sí el «deep link» de su
     * navegación, que solo se puede mandar desde una app. method 0 = puente; 1 = Kick cerrado del todo y puente
     * (por si quedó trabada en una pantalla que no suelta).
     */
    boolean openKick(String slug, int method) {
        wake();
        String pkg = kickPkg();
        if (method == 1) { Shell.run("am force-stop " + Shell.q(pkg), 8); Core.sleep(800); }
        Shell.Result r = Shell.run("am start -n com.mochi.twitch.tele/.KickPuente --es slug " + Shell.q(slug.toLowerCase())
                + " --es pkg " + Shell.q(pkg) + " -f 0x10000000", 10);
        // qué contestó Android (sirve para las pruebas)
        String t = r.text().replaceAll("\\s+", " ").trim();
        Log.i("KICK", KICK_METHODS[method] + " → " + (t.length() > 220 ? t.substring(0, 220) : t));
        return r.code == 0 && !t.contains("Error");
    }

    /** Lo que Android anotó sobre Kick hace poco (arranques, cierres, errores): solo para el registro cuando falla. */
    String kickTrace() {
        String pkg = kickPkg();
        String t = Shell.run("logcat -d -t 400 2>/dev/null | grep -E '" + pkg.replace(".", "\\.") + "|FATAL EXCEPTION' | grep -vE 'casita' | tail -n 6", 10).text().trim();
        return t.isEmpty() ? "(sin rastros de Kick en el registro de Android)" : t.replaceAll("\\s+", " ");
    }

    String foreground() {
        Shell.Result r = Shell.run("dumpsys activity activities | grep -m1 topResumedActivity", 8);
        Matcher m = TOP.matcher(r.text());
        if (!m.find()) return null;
        if (m.group(1).equals("com.mochi.twitch.tele") && m.group(2).endsWith("TwitchWeb")) return TWITCH_WEB;
        return m.group(1);
    }

    /** ¿El aparato está despierto (no suspendido ni con el protector de pantalla)? */
    boolean awake() { return Shell.run("dumpsys power | grep -m1 mWakefulness=", 5).text().contains("Awake"); }

    /** ¿Twitch en pantalla? (la app de Twitch o el navegador propio) */
    static boolean isTwitch(String fg) { return TWITCH.equals(fg) || TWITCH_WEB.equals(fg); }

    /** Ajuste por aparato (Hija 2.24): ver Twitch en el navegador propio en vez de la app de Twitch para TV. */
    boolean twitchWeb() { return store != null && store.cfg.optBoolean("twitch_web"); }

    /** Modo del navegador: celular (m.twitch.tv, por defecto) o escritorio. */
    boolean twitchWebMobile() { return store == null || !"desktop".equals(store.cfg.optString("twitch_web_mode", "mobile")); }

    /** ¿Twitch está reproduciendo? (su proceso tiene un reproductor de audio en marcha) */
    Boolean twitchPlaying() {
        // la app de Twitch o el proceso del navegador propio (pidof puede devolver varios)
        Shell.Result r = Shell.run("p=$(pidof " + TWITCH + " " + WEB_PROC + " | tr ' ' '|'); [ -n \"$p\" ] || { echo none; exit 0; }; "
                + "echo audio=$(dumpsys audio | grep -cE \"u/pid:[0-9]*/($p) state:started\")", 10);
        if (r.code != 0) return null;
        String t = r.text();
        if (t.contains("none")) return false;
        Matcher m = Pattern.compile("audio=(\\d+)").matcher(t);
        return m.find() ? Integer.parseInt(m.group(1)) > 0 : null;
    }

    /** Si la tele está en modo ambiente (fondos de Google) o dormida, la despierta antes de abrir algo. */
    void wake() {
        String w = Shell.run("dumpsys power | grep -m1 mWakefulness=", 5).text();
        if (w.contains("Awake")) return;
        if (store != null && store.cfg.optBoolean("pieza_mode")) {
            // Tele compartida: despertar el aparato nunca debe prender la tele. One Touch Play apagado ANTES de la tecla.
            String otp = Shell.run("settings get global hdmi_control_one_touch_play_enabled", 5).text().trim();
            if (otp.equals("1")) {
                Shell.run("settings put global hdmi_control_one_touch_play_enabled 0", 5);
                Log.w("COMPARTIDA", "One Touch Play estaba activado: lo desactivé antes de despertar el aparato");
            }
        }
        lastWakeAt = android.os.SystemClock.elapsedRealtime();
        Shell.run("input keyevent 224", 5);   // KEYCODE_WAKEUP: sale del modo ambiente / protector de pantalla
        // esperar a que esté despierto de verdad (si no, la apertura queda detrás del inicio que aparece al despertar)
        boolean awake = false;
        for (int i = 0; i < 8 && !awake; i++) {
            Core.sleep(700);
            awake = Shell.run("dumpsys power | grep -m1 mWakefulness=", 5).text().contains("Awake");
            if (!awake && i == 3) { lastWakeAt = android.os.SystemClock.elapsedRealtime(); Shell.run("input keyevent 224", 5); }
        }
        Core.sleep(1500);   // el inicio termina de dibujarse antes de abrir encima
        Log.i("PANTALLA", "Desperté el aparato (" + w.replace("mWakefulness=", "").trim() + ")" + (awake ? "" : " · no confirmó que despertó"));
    }

    boolean openChannel(String channel) {
        wake();
        if (twitchWeb()) return openWeb("https://www.twitch.tv/" + channel.toLowerCase());
        Shell.Result r = Shell.run("am start -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d "
                + Shell.q("twitch://stream/" + channel.toLowerCase()) + " -p " + TWITCH + " -f 0x10000000", 10);
        return r.code == 0 && !r.text().contains("Error");
    }

    /** Abre una página de Twitch en el navegador propio. La app de Twitch se cierra para no ocupar memoria. */
    boolean openWeb(String url) {
        Shell.Result r = Shell.run("pidof " + TWITCH + " >/dev/null && am force-stop " + TWITCH + "; "
                + "am start -n com.mochi.twitch.tele/.TwitchWeb -a android.intent.action.VIEW -d " + Shell.q(url)
                + " --es mode " + (twitchWebMobile() ? "mobile" : "desktop") + " --ez chat " + (store != null && store.cfg.optBoolean("twitch_web_chat"))
                + " -f 0x10000000", 10);
        return r.code == 0 && !r.text().contains("Error");
    }

    boolean key(String name) {
        int[] k = KEYS.get(name);
        if (k == null) throw new IllegalArgumentException("botón desconocido");
        lastWakeAt = android.os.SystemClock.elapsedRealtime();
        return Shell.run("input keyevent " + k[0], 6).code == 0;
    }

    void home() { Shell.run("input keyevent 3", 6); }

    // ── capturas ──
    /** Captura para tarjetas (PNG; con Kick en pantalla, JPEG con la vista previa del directo). */
    byte[] screenshot() throws Exception {
        byte[] png = screenshotPng();
        if (kickUp()) { byte[] k = KickShot.compose(this, kick, store, png, 1920); if (k != null) return k; }
        return png;
    }

    private byte[] screenshotPng() throws Exception {
        synchronized (lock) {
            for (int i = 0; i < 2; i++) {
                Shell.Result r = Shell.run("screencap -p", 25);
                if (r.code == 0 && pngIntact(r.out)) return r.out;
                Log.w("CAPTURA", "directa dañada o fallida (rc=" + r.code + ", " + r.out.length + " bytes)");
            }
            Shell.Result r = Shell.run("screencap -p | base64", 30);   // respaldo
            byte[] png = Base64.decode(r.text().replaceAll("[^A-Za-z0-9+/=]", ""), Base64.DEFAULT);
            if (pngIntact(png)) return png;
            throw new Exception("La captura llegó dañada");
        }
    }

    /** Tamaño de la última captura cruda (para reservar la memoria justa la próxima vez). */
    private static volatile int rawHint = 1920 * 1080 * 4 + 16;

    /**
     * Captura rápida para mandar: pide la imagen cruda (sin el PNG, que es lo que más tarda en un procesador
     * chico) y la deja en un JPEG de hasta maxW de ancho (~150 kB en vez de 2-4 MB). Si el formato no es el
     * esperado, usa la captura PNG de siempre.
     */
    byte[] screenshotJpeg(int maxW) throws Exception {
        if (kickUp()) {
            byte[] k = KickShot.compose(this, kick, store, screenshotPng(), maxW);
            if (k != null) return k;
        }
        synchronized (lock) {
            long t0 = android.os.SystemClock.elapsedRealtime();
            Shell.Result r = Shell.runBig("screencap", 25, rawHint);
            byte[] jpeg = r.code == 0 ? rawToJpeg(r.out, r.len, maxW) : null;
            if (jpeg != null) {
                Log.i("CAPTURA", (jpeg.length >> 10) + " kB en " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms");
                return jpeg;
            }
            Log.w("CAPTURA", "cruda no sirvió (rc=" + r.code + ", " + r.len + " bytes); uso PNG");
        }
        return Cards.toJpeg(screenshotPng(), maxW);
    }

    /** Formato de «screencap» sin -p: ancho, alto, formato (1 = RGBA_8888) [y espacio de color], luego los píxeles. */
    static byte[] rawToJpeg(byte[] d, int n, int maxW) {
        if (d == null || n < 16) return null;
        java.nio.ByteBuffer hb = java.nio.ByteBuffer.wrap(d, 0, 16).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int w = hb.getInt(0), h = hb.getInt(4), f = hb.getInt(8);
        if (w <= 0 || h <= 0 || w > 4096 || h > 4096 || f != 1) return null;
        int px = w * h * 4;
        int head = n - px;
        if (head != 12 && head != 16) return null;
        rawHint = n;
        System.arraycopy(d, head, d, 0, px);   // los píxeles al principio, sin otro arreglo de 8 MB
        android.graphics.Bitmap b = null;
        try {
            b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
            b.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(d, 0, px));
            b.setHasAlpha(false);              // la pantalla es opaca: el JPEG ignora el canal alfa
            if (w > maxW) {
                android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(b, maxW, Math.round(h * maxW / (float) w), true);
                b.recycle();
                b = s;
            }
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(256 * 1024);
            if (!b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, o)) return null;
            return o.toByteArray();
        } catch (Throwable t) {
            Log.w("CAPTURA", "cruda → JPEG: " + t);
            return null;
        } finally {
            if (b != null) b.recycle();
        }
    }

    static boolean pngIntact(byte[] png) {
        if (png == null || png.length < 33 || (png[0] & 0xff) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') return false;
        int pos = 8;
        while (pos + 12 <= png.length) {
            long len = ((png[pos] & 0xffL) << 24) | ((png[pos + 1] & 0xff) << 16) | ((png[pos + 2] & 0xff) << 8) | (png[pos + 3] & 0xff);
            long end = pos + 12 + len;
            if (end > png.length) return false;
            CRC32 crc = new CRC32();
            crc.update(png, pos + 4, (int) len + 4);
            int e = (int) end;
            long want = ((png[e - 4] & 0xffL) << 24) | ((png[e - 3] & 0xff) << 16) | ((png[e - 2] & 0xff) << 8) | (png[e - 1] & 0xff);
            if (crc.getValue() != want) return false;
            if (png[pos + 4] == 'I' && png[pos + 5] == 'E' && png[pos + 6] == 'N' && png[pos + 7] == 'D') return true;
            pos = e;
        }
        return false;
    }

    // ── temperatura ──
    double[] temperatures() {
        String t = Shell.run("dumpsys thermalservice", 8).text();
        int a = t.indexOf("Current temperatures from HAL");
        if (a < 0) return null;
        int b = t.indexOf("Current cooling", a);
        String block = t.substring(a, b > a ? b : t.length());
        Matcher m = TEMP.matcher(block);
        double chip = 0, board = 0;
        while (m.find()) {
            double v = Double.parseDouble(m.group(1));
            if (m.group(2).startsWith("soc_")) chip = Math.max(chip, v);
            if (m.group(2).equals("board_soc_thermal")) board = v;
        }
        return chip > 0 ? new double[]{chip, board} : null;
    }

    static final String YT_MUSIC = "com.google.android.youtube.tvmusic";
    static final String PLUTO = "tv.pluto.android";

    /** Qué app abre un enlace: YouTube, YouTube Music, Pluto TV o Twitch. null si no se reconoce. */
    static String appFor(String url) {
        try {
            java.net.URI u = new java.net.URI(url);
            String h = u.getHost() == null ? "" : u.getHost().toLowerCase();
            if (!"https".equals(u.getScheme()) && !"http".equals(u.getScheme())) return null;
            if (h.equals("music.youtube.com")) return YT_MUSIC;
            if (inDomain(h, "youtube.com") || h.equals("youtu.be")) return YOUTUBE;
            if (inDomain(h, "pluto.tv")) return PLUTO;
            if (inDomain(h, "twitch.tv")) return TWITCH;
        } catch (Exception ignored) { }
        return null;
    }

    /** El dominio exacto o uno de sus subdominios (no «eviltwitch.tv»). */
    private static boolean inDomain(String host, String d) { return host.equals(d) || host.endsWith("." + d); }

    /** ¿La app tiene sonido en marcha? (señal de que el video o la música empezó) */
    boolean playing(String pkg) {
        Shell.Result r = Shell.run("p=$(pidof " + pkg + "); [ -n \"$p\" ] || { echo 0; exit 0; }; "
                + "dumpsys audio | grep -c \"u/pid:[0-9]*/$p state:started\"", 10);
        try { return Integer.parseInt(r.text().trim()) > 0; } catch (Exception e) { return false; }
    }

    /**
     * Abre un enlace y se asegura de que arranque: si YouTube muestra «¿Quién está mirando?»
     * (o cualquier pantalla que frene la reproducción), elige la cuenta marcada y vuelve a pedir el enlace.
     */
    String openAndPlay(String url) {
        String pkg = appFor(url);
        if (pkg == null) return "Ese enlace no es de YouTube, YouTube Music, Pluto TV ni Twitch";
        if (pkg.equals(PLUTO)) return openPluto(url);
        if (!openUrl(url, pkg)) return "Android no aceptó abrir el enlace";
        for (int attempt = 0; attempt < 3; attempt++) {
            for (int i = 0; i < 6; i++) {
                Core.sleep(2000);
                if (playing(pkg)) return null;
            }
            if (!pkg.equals(foreground())) { openUrl(url, pkg); continue; }
            Log.i("ENLACE", "No arrancó: elijo la cuenta/opción marcada y lo pido de nuevo");
            Shell.run("input keyevent 23", 5);   // Aceptar sobre la cuenta seleccionada
            Core.sleep(2500);
            openUrl(url, pkg);
        }
        return pkg.equals(PLUTO) ? null : "Lo abrí, pero no empezó a reproducirse";
    }

    /**
     * Pluto TV ignora el enlace si la app arranca en frío (abre su inicio o el último canal).
     * Por eso: 1) se abre la app y se espera a que termine de cargar, 2) se manda el enlace del canal
     * con la app ya abierta, 3) se repite una vez por si la primera la tomó mientras cargaba.
     * Sin canal en el enlace (pluto.tv a secas) solo se abre la app.
     */
    String openPluto(String url) {
        // Formato probado: https://pluto.tv/live-tv/<id de 24> (sin /en/ ni /latam/; por nombre no funciona)
        java.util.regex.Matcher id = java.util.regex.Pattern.compile("(?i)live-tv/([0-9a-f]{24})").matcher(url);
        if (id.find()) url = "https://pluto.tv/live-tv/" + id.group(1).toLowerCase();
        boolean channel = url.matches("(?i).*/live-tv/[^/?#]+.*");
        if (!PLUTO.equals(foreground())) {
            if (!launch(PLUTO)) return "No pude abrir Pluto TV";
            for (int i = 0; i < 15 && !PLUTO.equals(foreground()); i++) Core.sleep(1000);
            Core.sleep(channel ? 7000 : 0);       // pantalla de carga de Pluto
        }
        if (!channel) return null;
        Log.i("PLUTO", "Abro el canal con la app ya cargada");
        if (!openUrl(url, PLUTO)) return "Android no aceptó abrir el canal";
        Core.sleep(5000);
        openUrl(url, PLUTO);
        for (int i = 0; i < 8; i++) { Core.sleep(2000); if (playing(PLUTO)) return null; }
        return "Pluto TV abrió, pero el canal no empezó a sonar";
    }

    /** RAM y almacenamiento del aparato. */
    JSONObject system() {
        JSONObject o = new JSONObject();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/meminfo"))) {
            long total = 0, avail = 0;
            String l;
            while ((l = r.readLine()) != null) {
                if (l.startsWith("MemTotal:")) total = Long.parseLong(l.replaceAll("\\D", ""));
                if (l.startsWith("MemAvailable:")) avail = Long.parseLong(l.replaceAll("\\D", ""));
            }
            o.put("ram_total_mb", total / 1024).put("ram_used_mb", (total - avail) / 1024);
            android.os.StatFs fs = new android.os.StatFs("/data");
            o.put("disk_total_mb", fs.getTotalBytes() / 1048576).put("disk_used_mb", (fs.getTotalBytes() - fs.getAvailableBytes()) / 1048576);
        } catch (Exception ignored) { }
        return o;
    }

    String bootReason() { return Shell.run("getprop sys.boot.reason", 5).text(); }

    // ── apps ──
    JSONArray apps(boolean music) throws Exception {
        PackageManager pm = ctx.getPackageManager();
        List<JSONObject> list = new ArrayList<>();
        for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    && !ai.packageName.startsWith("com.google.android.youtube")) continue;
            if (launchComponent(ai.packageName) == null || ai.packageName.equals(ctx.getPackageName())) continue;
            String p = ai.packageName.toLowerCase();
            if (music && !(p.contains("music") || p.contains("spotify") || p.contains("deezer") || p.contains("tidal") || p.contains("youtube"))) continue;
            list.add(new JSONObject().put("package", ai.packageName).put("name", String.valueOf(pm.getApplicationLabel(ai))));
        }
        Collections.sort(list, (x, y) -> x.optString("name").compareToIgnoreCase(y.optString("name")));
        JSONArray out = new JSONArray();
        for (JSONObject o : list) out.put(o);
        return out;
    }

    String launchComponent(String pkg) {
        PackageManager pm = ctx.getPackageManager();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat).setPackage(pkg);
            List<ResolveInfo> r = pm.queryIntentActivities(i, 0);
            if (!r.isEmpty()) return pkg + "/" + r.get(0).activityInfo.name;
        }
        return null;
    }

    boolean launch(String pkg) {
        wake();
        String comp = launchComponent(pkg);
        return comp != null && Shell.run("am start -n " + Shell.q(comp) + " -f 0x10000000", 10).code == 0;
    }

    boolean openUrl(String url, String pkg) {
        wake();
        return Shell.run("am start -a android.intent.action.VIEW -d " + Shell.q(url) + " -p " + pkg + " -f 0x10000000", 10).code == 0;
    }
}
