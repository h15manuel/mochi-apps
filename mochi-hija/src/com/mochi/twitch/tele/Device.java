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
    private static final Pattern TOP_ALT = Pattern.compile("ResumedActivity[:=] ?ActivityRecord\\{\\S+ u\\d+ ([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)");
    private static final Pattern FOCUS = Pattern.compile("mCurrentFocus=Window\\{\\S+ u\\d+ ([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)");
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

    /**
     * 3.8: lo que suena según Android (MediaSession), sin accesibilidad: {app, titulo, estado} del reproductor que está
     * reproduciendo (o en pausa). TMPlayer, SmartTube, Mochy, Pluto y Twitch publican su título ahí. null si nada.
     */
    JSONObject mediaNow() {
        String txt = Shell.run("dumpsys media_session | grep -E 'package=|active=|state=PlaybackState|metadata:' | head -n 80", 8).text();
        String pkg = null, desc = null; int st = 0; boolean active = false;
        JSONObject mejor = null; int mejorSt = 0;
        for (String raw : (txt + "\npackage=__fin__").split("\n")) {
            String l = raw.trim();
            if (l.startsWith("package=")) {
                if (pkg != null && desc != null && (st == 3 || (st == 2 && active)) && st > mejorSt) {
                    try { mejor = new JSONObject().put("app", pkg).put("titulo", desc).put("estado", st == 3 ? "reproduciendo" : "en pausa"); mejorSt = st; }
                    catch (Exception ignored) { }
                }
                pkg = l.substring(8).trim(); desc = null; st = 0; active = false;
            } else if (l.startsWith("active=")) active = l.contains("true");
            else if (l.startsWith("state=PlaybackState")) {
                Matcher m = Pattern.compile("state=(\\d+)").matcher(l.substring(19));
                if (m.find()) st = Integer.parseInt(m.group(1));
            } else if (l.startsWith("metadata:")) {
                int i = l.indexOf("description=");
                if (i >= 0) {
                    String d = l.substring(i + 12).replaceAll("(, null)+$", "").replaceAll("[\\p{Cntrl}]", " ").trim();
                    desc = d.isEmpty() || d.equals("null") ? null : (d.length() > 150 ? d.substring(0, 150) : d);
                }
            }
        }
        return mejor;
    }

    String foreground() {
        String[] t = top();
        if (t == null) return null;
        if (t[0].equals("com.mochi.twitch.tele") && t[1].endsWith("TwitchWeb")) return TWITCH_WEB;
        return t[0];
    }

    /**
     * {paquete, actividad} en primer plano, o null si no se sabe. 3.6: si «topResumedActivity» no aparece (algunas
     * teles con Android 11 no lo escriben en ciertas pantallas, p. ej. el inicio), se prueba con «ResumedActivity» y
     * con la ventana enfocada. Donde lo primero ya funcionaba, el resultado es el mismo de antes.
     */
    String[] top() {
        Matcher m = TOP.matcher(Shell.run("dumpsys activity activities | grep -m1 topResumedActivity", 8).text());
        if (m.find()) return new String[]{m.group(1), m.group(2)};
        m = TOP_ALT.matcher(Shell.run("dumpsys activity activities | grep -m1 -E 'ResumedActivity[:=] ?ActivityRecord'", 8).text());
        if (m.find()) return new String[]{m.group(1), m.group(2)};
        m = FOCUS.matcher(Shell.run("dumpsys window | grep -m1 mCurrentFocus", 8).text());
        if (m.find()) return new String[]{m.group(1), m.group(2)};
        return null;
    }

    /** Pantallas donde nada se abre encima: instalar, permisos, ajustes. */
    private static final java.util.Set<String> SENSITIVE = new java.util.HashSet<>(java.util.Arrays.asList(
            "com.android.vending", "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.android.settings", "com.android.tv.settings", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller"));
    /** 3.6.1: avisos que, si existen en cualquier parte (aunque la tele duerma o no tengan el foco), bloquean todo open_*. */
    private static final Pattern AVISO = Pattern.compile("(?i)Debugging|UsbPermission|UsbConfirm|UsbAccessory|MediaProjection|"
            + "PackageInstaller|InstallStart|InstallStaging|UninstallerActivity|GrantPermissions|permissioncontroller|vpndialogs|DeviceAdminAdd");
    private static final Pattern PKG_EN_LINEA = Pattern.compile("([a-zA-Z][\\w.]+)/[\\w.$]+");

    /**
     * 3.6: ¿hay en pantalla algo sobre lo que Claude no debe abrir nada? Devuelve el motivo o null.
     * Antes bastaba «systemui» o no saber qué había para bloquear: con la TCL en su inicio daba falsos positivos.
     * Ahora: el launcher nunca es delicado; con la tele dormida no hay nada que tapar; de systemui solo los avisos
     * de permiso; y si de verdad no se sabe qué hay con la pantalla prendida, se sigue negando (más vale no abrir).
     */
    String sensitiveScreen() {
        // 3.6.1 (revisión de seguridad): se juntan TODAS las fuentes y basta una delicada para negar.
        // 1) Un aviso de permiso/ADB/instalador abierto en cualquier ventana, con la tele despierta o dormida.
        // 3.9.1 (velocidad): todo en UNA sola orden (antes eran tres, ~1 s cada una en la TCL). «dumpsys window windows»
        // ya trae mCurrentFocus y mFocusedApp; solo si no los trae se pregunta aparte.
        String todo = Shell.run("dumpsys window windows | grep -E 'Window #|mCurrentFocus|mFocusedApp'; echo @@MOCHI@@; "
                + "dumpsys activity activities | grep -E 'ResumedActivity'", 12).text();
        int corte = todo.indexOf("@@MOCHI@@");
        String ventanas = corte < 0 ? todo : todo.substring(0, corte);
        String reanudadas = corte < 0 ? "" : todo.substring(corte + 9);
        if (AVISO.matcher(ventanas).find()) return "Hay un aviso de permisos o de instalación abierto en la tele: no abro nada encima";
        // 2) Lo que tiene el foco y lo reanudado: ni ajustes, ni tienda, ni systemui (avisos, panel, diálogos)
        StringBuilder focoB = new StringBuilder();
        for (String l : ventanas.split("\n")) if (l.contains("mCurrentFocus") || l.contains("mFocusedApp")) focoB.append(l).append('\n');
        if (focoB.length() == 0) focoB.append(Shell.run("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'", 8).text()).append('\n');
        String foco = focoB + reanudadas;
        String home = homePackage();
        boolean algo = false;
        Matcher m = PKG_EN_LINEA.matcher(foco);
        while (m.find()) {
            String p = m.group(1);
            algo = true;
            if (!home.isEmpty() && p.equals(home)) continue;
            if (SENSITIVE.contains(p) || p.equals("com.android.systemui") || p.contains("permission") || p.contains("packageinstaller"))
                return "La tele está en una pantalla delicada (" + p + "): no abro nada encima";
        }
        // 3) Si no se sabe qué hay, se niega (más vale no abrir)
        return algo ? null : "No pude saber qué hay en la pantalla de la tele: no abro nada encima";
    }

    /** El launcher de la tele (paquete que atiende INICIO), o "" si no se sabe. */
    String homePackage() {
        try {
            ResolveInfo r = ctx.getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            String p = r == null || r.activityInfo == null ? "" : r.activityInfo.packageName;
            return "android".equals(p) ? "" : p;   // «android» = el selector: no hay uno predeterminado
        } catch (Exception e) { return ""; }
    }

    /** ¿El aparato está despierto (no suspendido ni con el protector de pantalla)? */
    boolean awake() { return Shell.run("dumpsys power | grep -m1 mWakefulness=", 5).text().contains("Awake"); }

    /** Como awake(), pero null si la tele no contestó (para no confundir una lectura fallida con «dormida»). */
    Boolean despierta() {
        String w = Shell.run("dumpsys power | grep -m1 mWakefulness=", 5).text();
        return w.contains("mWakefulness=") ? (Boolean) w.contains("Awake") : null;
    }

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

    boolean key(String name) { return key(name, 1); }

    /** 3.9: la misma tecla varias veces en un solo «input keyevent» (un proceso en vez de uno por toque). */
    boolean key(String name, int veces) {
        int[] k = KEYS.get(name);
        if (k == null) throw new IllegalArgumentException("botón desconocido");
        lastWakeAt = android.os.SystemClock.elapsedRealtime();
        StringBuilder b = new StringBuilder("input keyevent");
        for (int i = 0; i < Math.max(1, Math.min(30, veces)); i++) b.append(' ').append(k[0]);
        return Shell.run(b.toString(), 6 + veces).code == 0;
    }

    void home() { Shell.run("input keyevent 3", 6); }

    // ── capturas ──
    private byte[] screenshotPng() throws Exception {
        synchronized (lock) {
            String why = "";
            for (int i = 0; i < 2; i++) {
                Shell.Result r = Shell.run("screencap -p", 25);
                // 3.6: algunas teles escriben un aviso por la salida antes del PNG: se busca la firma y se corta ahí
                byte[] png = r.code == 0 ? fromPngSignature(r.out) : null;
                if (pngIntact(png)) return png;
                why = "rc=" + r.code + ", " + r.out.length + " bytes" + (r.out.length > 0 && png == null ? ", sin PNG" : "");
                Log.w("CAPTURA", "directa dañada o fallida (" + why + ", llave " + Shell.mode() + ")");
            }
            Shell.Result r = Shell.run("screencap -p | base64", 30);   // respaldo
            String b64 = r.text().replaceAll("[^A-Za-z0-9+/=]", "");
            int at = b64.indexOf("iVBORw0KGgo");   // «\x89PNG\r\n\x1a\n» en base64
            byte[] png = at < 0 ? null : Base64.decode(b64.substring(at), Base64.DEFAULT);
            if (pngIntact(png)) return png;
            Log.w("CAPTURA", "respaldo base64 tampoco sirvió (rc=" + r.code + ", " + b64.length() + " letras)");
            // el motivo va en el error para poder arreglarlo sin el registro (no lleva nada privado)
            throw new Exception("La captura llegó dañada (" + why + ", llave " + Shell.modeText() + ")");
        }
    }

    /** Desde la firma PNG (puede venir texto antes); null si no aparece en los primeros 64 kB. */
    static byte[] fromPngSignature(byte[] d) {
        if (d == null) return null;
        int lim = Math.min(d.length - 8, 65536);
        for (int i = 0; i <= lim; i++) {
            if ((d[i] & 0xff) == 0x89 && d[i + 1] == 'P' && d[i + 2] == 'N' && d[i + 3] == 'G' && d[i + 4] == '\r' && d[i + 5] == '\n') {
                return i == 0 ? d : java.util.Arrays.copyOfRange(d, i, d.length);
            }
        }
        return null;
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
        // 3.6: el encabezado normalmente está al principio, pero algunas teles escriben un aviso antes: se busca dónde
        // empieza (ancho, alto y formato que cuadren exacto con el largo). Formatos: 1 RGBA, 2 RGBX, 5 BGRA.
        java.nio.ByteBuffer hb = java.nio.ByteBuffer.wrap(d, 0, n).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int w = 0, h = 0, f = 0, head = -1;
        for (int o = 0; o <= Math.min(4096, n - 16) && head < 0; o++) {
            int ww = hb.getInt(o), hh = hb.getInt(o + 4), ff = hb.getInt(o + 8);
            if (ww <= 0 || hh <= 0 || ww > 4096 || hh > 4096 || (ff != 1 && ff != 2 && ff != 5)) continue;
            long rest = (long) n - o - (long) ww * hh * 4;
            if (rest == 12 || rest == 16) { w = ww; h = hh; f = ff; head = (int) (o + rest); }
        }
        if (head < 0) return null;
        int px = w * h * 4;
        rawHint = n;
        System.arraycopy(d, head, d, 0, px);   // los píxeles al principio, sin otro arreglo de 8 MB
        if (f == 5) for (int i = 0; i < px; i += 4) { byte t = d[i]; d[i] = d[i + 2]; d[i + 2] = t; }   // BGRA → RGBA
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
    /** 3.6: SmartTube (código abierto). En la TCL no hay YouTube oficial: los enlaces de YouTube van aquí primero. */
    static final String SMARTTUBE = "org.smarttube.stable";
    /** 3.16: Mochi Tube suena la música en la tele, con su letra (mismos enlaces). Va primero; Mochy Music queda por si está. */
    static final String MOCHI_TUBE = "com.mochi.tube";
    /** 3.6: Mochy Music en la tele (enlaces music.youtube.com/watch?v=…). */
    static final String MOCHY = "com.mochy.mochymusic";
    /** 3.6: TMPlayer, reproduce los videos de posts de Telegram (t.me/<canal>/<n>). */
    static final String TMPLAYER = "com.tmplayer";
    /** Post de Telegram con número: t.me/<canal>/<n> o t.me/c/<id>/<n> (nada de invitaciones, bots ni «joinchat»). */
    private static final Pattern TG_POST = Pattern.compile("^/(?:c/\\d{1,20}|s/[A-Za-z0-9_]{4,32}|[A-Za-z0-9_]{4,32})/\\d{1,12}/?$");

    /**
     * Qué tipo de enlace es (la familia): YouTube, YouTube Music, Pluto TV, Twitch o Telegram. null si no se reconoce.
     * Sirve para etiquetas y validar; la app que de verdad lo abre la elige {@link #target}.
     */
    static String appFor(String url) {
        try {
            java.net.URI u = new java.net.URI(url);
            String h = u.getHost() == null ? "" : u.getHost().toLowerCase(java.util.Locale.ROOT);
            if (!"https".equals(u.getScheme()) && !"http".equals(u.getScheme())) return null;
            if (h.equals("music.youtube.com")) return YT_MUSIC;
            if (inDomain(h, "youtube.com") || h.equals("youtu.be")) return YOUTUBE;
            if (inDomain(h, "pluto.tv")) return PLUTO;
            if (inDomain(h, "twitch.tv")) return TWITCH;
            if (h.equals("t.me") || h.equals("telegram.me")) return TMPLAYER;
        } catch (Exception ignored) { }
        return null;
    }

    static final String PLAYER = "com.mochi.player";
    /** Primera versión de Mochi Player que entiende los videos de redes (5.6). */
    static final int PLAYER_REDES = 40;
    /** Un canal de Twitch en un enlace; no clips, videos guardados ni otras páginas. */
    static final java.util.regex.Pattern TWITCH_CANAL = java.util.regex.Pattern.compile("(?i)^https?://(?!clips\\.)(?:[a-z-]+\\.)?twitch\\.tv/"
            + "(?!(?:videos|directory|clip|team|downloads)(?:[/?#]|$))([a-z0-9_]{1,25})(?!/(?:clip|video|v)/)(?:[/?#]|$)");

    /** 3.11: redes cuyos videos se ven en Mochi Player. Es también lo ÚNICO sin app propia que puede mandar la IA. */
    static final String[] REDES = {"facebook.com", "fb.watch", "tiktok.com", "instagram.com", "instagr.am",
            "x.com", "twitter.com", "vimeo.com", "dailymotion.com", "dai.ly", "streamable.com"};
    /** Un canal de Kick: la misma regla para revisar y para abrir. */
    static final java.util.regex.Pattern KICK_CANAL = java.util.regex.Pattern.compile("(?i)^https?://(?:www\\.)?kick\\.com/([A-Za-z0-9_-]{2,40})/?(?:[?#].*)?$");
    static boolean red(String url) {
        try {
            java.net.URI u = new java.net.URI(url);
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getRawUserInfo() != null) return false;
            String h = u.getHost().toLowerCase(java.util.Locale.ROOT);
            if (h.startsWith("l.") || h.startsWith("lm.") || "/l.php".equals(u.getPath())) return false;   // «salidas» de Facebook e Instagram: llevan a otro sitio
            for (String d : REDES) if (inDomain(h, d)) return true;
        } catch (Exception ignored) { }
        return false;
    }
    /** Enlace web bien formado (http o https, con sitio, sin usuario ni clave adentro). */
    static boolean webNormal(String url) {
        try {
            java.net.URI u = new java.net.URI(url);
            String s = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
            return url.length() <= 4096 && (s.equals("https") || s.equals("http")) && u.getHost() != null && u.getRawUserInfo() == null;
        } catch (Exception e) { return false; }
    }
    /** Por qué Mochi Player no puede con este enlace en esta tele, o null si puede. */
    /** Desde esta versión Mochi Player recibe anime, estado y controles en la tele. */
    static final int PLAYER_IA = 41;
    long playerVersion() {
        try { return ctx.getPackageManager().getPackageInfo(PLAYER, 0).getLongVersionCode(); } catch (Exception e) { return 0; }
    }
    String playerProblem(String url) {
        if (!webNormal(url)) return "Ese enlace no está bien escrito";
        try {
            long v = ctx.getPackageManager().getPackageInfo(PLAYER, 0).getLongVersionCode();
            return red(url) && v < PLAYER_REDES ? "Actualiza Mochi Player en esta tele (5.6 o más nueva) para ver ese video" : null;
        } catch (Exception e) { return "Para ver ese enlace falta Mochi Player en esta tele"; }
    }
    /** Abre el enlace en Mochi Player y espera a que quede adelante. null = bien. */
    String openPlayer(String url) {
        wake();
        Shell.Result r = Shell.run("am start -n " + PLAYER + "/.PlayerActivity -a android.intent.action.VIEW -d " + Shell.q(url) + " -f 0x10000000", 15);
        if (r.code != 0 || r.text().matches("(?s).*(^|\\n)Error.*")) return "Android no aceptó abrir Mochi Player";
        for (int i = 0; i < 6; i++) { Core.sleep(1000); if (PLAYER.equals(foreground())) return null; }
        return "Lo mandé a Mochi Player, pero no quedó en pantalla";
    }

    /** Apps que pueden abrir cada familia, en orden de preferencia. */
    static String[] candidates(String family) {
        if (YOUTUBE.equals(family)) return new String[]{SMARTTUBE, YOUTUBE};
        if (YT_MUSIC.equals(family)) return new String[]{MOCHI_TUBE, MOCHY, YT_MUSIC};
        if (family == null) return new String[0];
        return new String[]{family};
    }

    /** Nombre para mostrar de las apps de enlaces. */
    static String appName(String pkg) {
        if (SMARTTUBE.equals(pkg)) return "SmartTube";
        if (YOUTUBE.equals(pkg)) return "YouTube";
        if (MOCHI_TUBE.equals(pkg)) return "Mochi Tube";
        if (MOCHY.equals(pkg)) return "Mochy Music";
        if (YT_MUSIC.equals(pkg)) return "YouTube Music";
        if (PLUTO.equals(pkg)) return "Pluto TV";
        if (TWITCH.equals(pkg)) return "Twitch";
        if (TMPLAYER.equals(pkg)) return "TMPlayer";
        if (PLAYER.equals(pkg)) return "Mochi Player";
        return pkg;
    }

    /** ¿Esa app está instalada y acepta el enlace? (Android lo resuelve sin abrir nada) */
    boolean accepts(String pkg, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).setPackage(pkg);
            return !ctx.getPackageManager().queryIntentActivities(i, 0).isEmpty();
        } catch (Exception e) { return false; }
    }

    /**
     * La app de esta tele que abre el enlace (3.6): la primera de {@link #candidates} que esté instalada y lo acepte.
     * null si ninguna (así se avisa el error en vez de decir «Abriendo…»).
     */
    String target(String url) { return target(url, null); }

    /** Lo mismo, pero solo entre las que [ok] deja (lo que pide la IA). null = todas. */
    String target(String url, java.util.function.Predicate<String> ok) {
        for (String p : candidates(appFor(url))) if ((ok == null || ok.test(p)) && accepts(p, url)) return p;
        return null;
    }

    /** Revisa el enlace antes de abrirlo. Devuelve el motivo si no se puede, o null si está bien. */
    static String linkProblem(String url) {
        String fam = appFor(url);
        if (fam == null) return "Ese enlace no es de YouTube, YouTube Music, Twitch, Pluto TV ni Telegram";
        try {
            java.net.URI u = new java.net.URI(url);
            String path = u.getRawPath() == null ? "" : u.getRawPath();
            if (PLUTO.equals(fam) && path.matches("(?i).*/live-tv/.+") && !path.matches("(?i).*/live-tv/[0-9a-f]{24}.*"))
                return "Pluto TV solo abre canales por id (24 letras y números): por nombre muestra la pantalla de crear cuenta. Busca el id con pluto_find";
            if (TMPLAYER.equals(fam) && !TG_POST.matcher(path).matches())
                return "De Telegram solo se abren posts con video (t.me/<canal>/<número>)";
        } catch (Exception e) { return "Enlace inválido"; }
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
     * 3.6: la app la elige {@link #target} (SmartTube antes que YouTube, Mochi Tube y Mochy antes que YouTube Music, TMPlayer para t.me).
     */
    String openAndPlay(String url) { return openAndPlay(url, target(url)); }

    /** Con la app ya elegida: la que se autorizó es la que se abre. */
    String openAndPlay(String url, String pkg) {
        String bad = linkProblem(url);
        if (bad != null) return bad;
        if (pkg == null) return "Ninguna app de la tele abre ese enlace";
        if (pkg.equals(PLUTO)) return openPluto(url);
        if (!openUrl(url, pkg)) return "Android no aceptó abrir el enlace en " + appName(pkg);
        // 3.6.1: una búsqueda o un listado no suena: basta con que la app quede adelante
        if (url.matches("(?i).*(/results\\?|search_query=|/search\\b|/playlist\\?|/channel/|/c/|/@).*") && !url.contains("method=play")) {
            for (int i = 0; i < 5; i++) { Core.sleep(1500); if (pkg.equals(foreground())) return null; }
            return "Lo mandé a " + appName(pkg) + ", pero no quedó en pantalla";
        }
        // solo la app oficial de YouTube muestra «¿Quién está mirando?»; en las otras, Aceptar podría pausar o elegir otra cosa
        boolean officialYt = pkg.startsWith("com.google.android.youtube");
        for (int attempt = 0; attempt < 3; attempt++) {
            for (int i = 0; i < 6; i++) {
                Core.sleep(2000);
                if (playing(pkg)) return null;
            }
            if (!pkg.equals(foreground())) { openUrl(url, pkg); continue; }
            if (!officialYt) break;
            Log.i("ENLACE", "No arrancó: elijo la cuenta/opción marcada y lo pido de nuevo");
            Shell.run("input keyevent 23", 5);   // Aceptar sobre la cuenta seleccionada
            Core.sleep(2500);
            openUrl(url, pkg);
        }
        return "Lo abrí en " + appName(pkg) + ", pero no empezó a reproducirse";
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
        boolean channel = url.matches("(?i).*/live-tv/[0-9a-f]{24}.*");   // 3.6: por nombre nunca (muestra «crear cuenta»)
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
