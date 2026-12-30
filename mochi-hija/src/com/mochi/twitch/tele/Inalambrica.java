package com.mochi.twitch.tele;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.provider.Settings;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 3.17: volver sola en teles sin ADB de puerto fijo (Chromecast), sin Shizuku.
 *
 * Tras un corte de luz el núcleo ya no está y nadie abre el 5555. La Hija prende la depuración inalámbrica (tiene
 * WRITE_SECURE_SETTINGS), busca el puerto que tocó esta vez, entra cifrada con su llave ya aceptada (AdbTls), lanza el núcleo
 * y la apaga. La llave se acepta una sola vez, con el 5555 abierto por un computador («adb tcpip 5555») y «Permitir siempre».
 *
 * Reglas:
 *  - Lo que prende la Hija lo apaga la Hija: se anota antes («adb_wifi_mia»), así un corte a la mitad no la deja abierta.
 *  - Nunca se rinde: si no entra, espacia los intentos (hasta 1 hora) y en el próximo encendido parte de nuevo.
 *  - Si Android apaga el ajuste, puede ser que pregunte por la red o que el Wi‑Fi recién esté partiendo (visto en el Chromecast): se
 *    reintenta espaciado y con tope, para no llenar la pantalla de avisos.
 *  - Recién aceptada la llave se ensaya una vez, con Nacho frente a la tele: ahí Android pregunta por la red, y no tras el primer corte.
 *  - En teles con puerto fijo de verdad (TCL, TV box) no hace nada, salvo que ese puerto falte más de 10 minutos.
 */
final class Inalambrica {
    static final String AUTORIZADA = "adb_autorizada";
    private static final String WIFI = "adb_wifi_enabled", MIA = "adb_wifi_mia", SIRVE = "adb_inalambrica_ok", SIN_FIJO = "adb_sin_fijo",
            FIJO_BOOT = "adb_fijo_boot", FIJO_VECES = "adb_fijo_veces", PREGUNTA = "adb_red_pregunta", VECES = "adb_red_veces";
    private static final long MIN = 60_000L, PLAZO = 45_000L, PLAZO_PREGUNTA = 2 * MIN;

    private static final long INICIO = reloj();
    private static volatile boolean corriendo;
    private static boolean vencimientoVisto;
    private static volatile long proximo;
    private static long sinLlaveDesde;
    private static int fallas;
    private static volatile String redPreguntada = "";
    private static volatile boolean esperaRespuesta;
    private static volatile boolean pedido;   // lo pidió una persona: sin esperas
    private static boolean vioCerrado, ensayado;
    private static volatile boolean recienAceptada, sinWifi;

    private Inalambrica() { }

    private static long reloj() { return android.os.SystemClock.elapsedRealtime(); }   // el reloj de pared salta al encender la tele

    static boolean autorizada(Store s) { return s.st.optBoolean(AUTORIZADA); }

    /** Lo pidió una persona (botón o Mochi TV): sin esperar y, si hace falta, volviendo a preguntar por la red. */
    static void retryNow(Store s) {
        proximo = 0;
        pedido = true;
        if (!corriendo && s.st.has(PREGUNTA)) olvidarPregunta(s);
        Core.wakeAlive();
    }

    static boolean ocupada() { return corriendo; }

    /** ¿La tele tiene en pantalla la pregunta por la red y nadie la contesta? Sin eso no puede volver. */
    static boolean preguntando() { return esperaRespuesta; }

    private static void olvidarPregunta(Store s) { s.setState(VECES, 0); s.setState(PREGUNTA, -1); }

    /** AdbLocal entró por un puerto fijo: la tele ya conoce la llave. Si eso pasa en dos encendidos distintos, el puerto es suyo. */
    static void entroPorFijo(Store s, Context ctx, boolean conAviso) {
        if (conAviso) recienAceptada = true;   // alguien aceptó recién: está frente a la tele
        if (!autorizada(s)) s.setState(AUTORIZADA, true);
        int ahora = encendido(ctx);
        if (s.st.optInt(FIJO_BOOT, -1) == ahora) return;
        s.setState(FIJO_BOOT, ahora);
        s.setState(FIJO_VECES, s.st.optInt(FIJO_VECES) + 1);
    }

    /** ¿Es de las que no tienen puerto fijo? Lo más seguro es haber entrado ya por la inalámbrica. */
    private static boolean sinFijo(Store s) { return s.st.optBoolean(SIRVE) || s.st.optBoolean(SIN_FIJO) && s.st.optInt(FIJO_VECES) < 2; }

    private static int encendido(Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0); } catch (Exception e) { return 0; }
    }

    /** Cada vuelta de aliveLoop. ok = hay llave. */
    static void tick(Core core, boolean ok) {
        if (corriendo) return;
        Store s = core.store;
        boolean cerrado = "cerrado".equals(AdbLocal.kind) || "dinamico".equals(AdbLocal.kind);
        if (cerrado && !s.st.optBoolean(SIN_FIJO) && s.st.optInt(FIJO_VECES) == 0 && reloj() - INICIO > 3 * MIN) s.setState(SIN_FIJO, true);
        vioCerrado |= cerrado;
        boolean abierta = "1".equals(core.llave.get(WIFI));
        boolean pregunto = s.st.optInt(PREGUNTA, -1) == encendido(core.ctx);
        if (ok) {
            fallas = 0;
            proximo = 0;
            pedido = false;
            esperaRespuesta = false;
            sinLlaveDesde = 0;
            if (!pregunto || abierta) cerrarMia(core);
            // con el núcleo andando nadie más prueba el puerto fijo: sin esto, la llave nunca se podría aceptar en un Chromecast
            if (!autorizada(s) && !"sin_permiso".equals(AdbLocal.kind)) AdbLocal.ready();   // un solo aviso: si nadie lo acepta, no insiste
            else if (autorizada(s) && sinFijo(s)) sinVencer(core);
            if (autorizada(s) && vioCerrado && recienAceptada && !ensayado && !s.st.optBoolean(SIRVE) && s.st.optInt(FIJO_VECES) < 2
                    && NucleoClient.alive() && core.llave.canWrite() && enWifi(core.ctx) && "1".equals(core.llave.get("adb_enabled"))) {
                ensayado = true;
                Log.i("LLAVE", "Ensayo cómo volver sola tras un corte de luz. Si la tele pregunta por la red, marca «Permitir siempre»");
                partir(core);
            }
            return;
        }
        if (sinLlaveDesde == 0) sinLlaveDesde = reloj();
        boolean aceptoLaRed = pregunto && abierta;   // contestó el aviso después de que se acabó el intento
        if (pregunto && !abierta && !redPreguntada.isEmpty() && !red(core.ctx).equals(redPreguntada)) {   // otra red (o la otra banda): puede ser una conocida
            s.setState(PREGUNTA, -1);   // el tope de veces se mantiene
            pregunto = false;
        }
        if (!pregunto) cerrarMia(core);   // con la pregunta pendiente la marca se queda: si aceptan tarde, igual hay que apagarla
        if (!cerrado || !autorizada(s) || !core.llave.canWrite()) return;
        if (!"1".equals(core.llave.get("adb_enabled"))) return;   // Nacho apagó la depuración: se respeta (un corte de luz no la apaga)
        long espera = pedido || sinFijo(s) ? 0 : s.st.optInt(FIJO_VECES) >= 2 ? 10 * MIN : MIN;   // un arranque lento no es falta de puerto
        if (reloj() - sinLlaveDesde < espera) return;
        if (!enWifi(core.ctx)) return;   // sin Wi‑Fi no hay nada que intentar, y esperar no cuenta como falla (router lento)
        if (!aceptoLaRed && (reloj() < proximo || s.st.optInt(PREGUNTA, -1) == encendido(core.ctx) && s.st.optInt(VECES) >= tope(s))) return;
        if (aceptoLaRed) olvidarPregunta(s);   // ya conoce la red
        partir(core);
    }

    /** Cuántas veces por encendido puede apagarse el ajuste antes de dejar de insistir. Si ya entró alguna vez, casi nunca es una pregunta. */
    private static int tope(Store s) { return s.st.optBoolean(SIRVE) ? 5 : 3; }

    private static void partir(Core core) {
        corriendo = true;
        pedido = false;
        new Thread(() -> {
            boolean bien = false;
            try { bien = intentar(core); }
            catch (Exception e) { Log.w("LLAVE", "Depuración inalámbrica: " + e.getClass().getSimpleName()); }
            finally {
                if (!sinWifi) fallas = bien ? 0 : fallas + 1;
                proximo = bien || sinWifi || pedido ? 0 : reloj() + (fallas >= 6 ? 60 * MIN : 30_000L << fallas);   // 1, 2, 4, 8, 16 min y después cada hora
                corriendo = false;
                if (bien) Core.wakeAlive();
            }
            if (!bien && !sinWifi && fallas <= 2) { Core.sleep(Math.max(0, proximo - reloj())); Core.wakeAlive(); }   // los primeros reintentos, a la hora justa
        }, "adb-inalambrica").start();
    }

    /** Apaga la que prendió la Hija y quedó encendida (p. ej. el proceso murió a la mitad). La que abrió Nacho no se toca. */
    private static void cerrarMia(Core core) {
        if (!core.store.st.optBoolean(MIA)) return;
        long falta = core.store.st.optLong("adb_open_until") - System.currentTimeMillis();
        if (falta > 0 && falta <= 4 * 60 * MIN) {   // más de 4 horas no se puede pedir: es el reloj atrasado de una tele recién enchufada
            core.store.setState(MIA, false); return; }   // ahora es de Nacho
        if (!core.llave.put(WIFI, 0)) return;   // se intenta en la próxima vuelta
        core.store.setState(MIA, false);
    }

    private static boolean intentar(Core core) throws Exception {
        Store s = core.store;
        sinWifi = !wifiListo(core.ctx);
        if (sinWifi) return false;
        boolean mia = s.st.optBoolean(MIA) || !"1".equals(core.llave.get(WIFI));
        try {
            if (mia) {
                s.setState(MIA, true);   // antes de prenderla: si el proceso muere, al volver se sabe que hay que apagarla
                if (!"1".equals(core.llave.get(WIFI)) && !core.llave.put(WIFI, 1)) return false;
            }
            return entrar(core);
        } finally {
            boolean pregunto = s.st.optInt(PREGUNTA, -1) == encendido(core.ctx);
            boolean abierta = "1".equals(core.llave.get(WIFI));
            if (mia && (abierta || !pregunto)) cerrarMia(core);   // con la pregunta todavía en pantalla, la marca se queda
        }
    }

    /** Prueba cada puerto que aparezca (otra app podría anunciar uno falso) hasta que uno lance el núcleo o se acabe el plazo. */
    private static boolean entrar(Core core) throws Exception {
        long desde = reloj(), plazo = PLAZO;
        java.util.Map<Integer, Integer> intentos = new java.util.HashMap<>();
        boolean visto = false, pregunta = false;
        try (Buscador b = new Buscador(core.ctx)) {
            while (reloj() - desde < plazo) {
                int p = b.esperar(1500);
                if (p == 0) p = propiedad();
                if (p > 0 && intentos.merge(p, 1, Integer::sum) <= 3) {
                    visto = true;
                    try (AdbLocal.Conn c = AdbLocal.cifrada(p)) {
                        if (NucleoClient.alive() || NucleoLauncher.lanzarCon(c)) {   // vivo: era el ensayo, basta con haber entrado
                            if (!core.store.st.optBoolean(SIRVE)) core.store.setState(SIRVE, true);
                            return true;
                        }
                    } catch (Exception e) {   // adbd recién parte, puerto viejo o ajeno, o llave no reconocida
                        Log.w("LLAVE", "Depuración inalámbrica, puerto " + p + ": " + (e instanceof AdbLocal.Rejected ? e.getMessage() : e.getClass().getSimpleName()));
                    }
                    if (intentos.get(p) < 3) b.repetir(p);
                    Core.sleep(1500);
                } else if (!pregunta && reloj() - desde > 3000 && !"1".equals(core.llave.get(WIFI))) {
                    // la tele no conoce esta red: apaga el ajuste y pregunta en la pantalla
                    pregunta = true;
                    redPreguntada = red(core.ctx);
                    int boot = encendido(core.ctx);
                    Store s = core.store;
                    s.setState(VECES, s.st.optInt(PREGUNTA, -1) == boot || s.st.optInt("adb_red_boot", -1) == boot ? s.st.optInt(VECES) + 1 : 1);
                    s.setState("adb_red_boot", boot);
                    s.setState(PREGUNTA, boot);
                    if (s.st.optBoolean(SIRVE) && s.st.optInt(VECES) == 1) {   // puede ser que el Wi‑Fi recién esté partiendo: se prueba una vez más
                        Log.i("LLAVE", "La tele apagó la depuración inalámbrica; pruebo de nuevo en un minuto");
                        return false;
                    }
                    // con el Wi‑Fi estable es la pregunta de Android: red nueva, u otra banda del mismo router (visto en el Chromecast)
                    esperaRespuesta = true;
                    Core.wakeAlive();   // que Mochi TV avise
                    plazo = reloj() - desde + PLAZO_PREGUNTA;
                    Log.w("LLAVE", "La tele pregunta si permite la depuración inalámbrica en esta red: marca «Permitir siempre»");
                }
            }
        }
        Log.w("LLAVE", visto ? "No pude entrar por la depuración inalámbrica. Si sigue así, hay que aceptar de nuevo a Mochi Hija con «Permitir siempre»"
                : "No apareció el puerto de la depuración inalámbrica");
        return false;
    }

    private static int propiedad() {
        try {
            String v = (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, "service.adb.tls.port");
            int p = Integer.parseInt(v.trim());
            return p > 0 && p < 65536 ? p : 0;
        } catch (Throwable e) { return 0; }   // casi ninguna tele deja leerla: para eso está el Buscador
    }

    /**
     * Android olvida las llaves que no se usan en 7 días, y entrar por la inalámbrica no cuenta como uso. Es la opción «Inhabilitar
     * tiempo de espera de autorización de ADB»: vale para todas las llaves de la tele, por eso solo se pone donde no hay puerto fijo.
     */
    private static void sinVencer(Core core) {
        if (vencimientoVisto || !core.llave.canWrite()) return;
        vencimientoVisto = true;
        if (!"0".equals(core.llave.get("adb_allowed_connection_time")) && core.llave.put("adb_allowed_connection_time", 0))
            Log.i("LLAVE", "Las autorizaciones de depuración ya no vencen en esta tele");
    }

    private static String red(Context ctx) {
        try { return String.valueOf(((ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetwork()); } catch (Exception e) { return ""; }
    }

    /** Espera a que el Wi‑Fi lleve 15 s sin cambiar: si se prende antes, Android apaga el ajuste. false = no hay Wi‑Fi. */
    private static boolean wifiListo(Context ctx) {
        long fin = reloj() + 90_000, desde = 0;
        String r = "";
        while (reloj() < fin) {
            String ahora = enWifi(ctx) ? red(ctx) : "";
            if (ahora.isEmpty() || !ahora.equals(r)) { r = ahora; desde = reloj(); }
            else if (reloj() - desde >= 15_000) return true;
            Core.sleep(1000);
        }
        return false;
    }

    private static boolean enWifi(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception e) { return false; }
    }

    /** Busca «_adb-tls-connect» en la red y se queda solo con el de esta misma tele. */
    private static final class Buscador implements AutoCloseable {
        private final NsdManager nsd;
        private final LinkedBlockingQueue<Integer> puertos = new LinkedBlockingQueue<>();
        private final LinkedBlockingQueue<NsdServiceInfo> vistos = new LinkedBlockingQueue<>();
        private volatile boolean resolviendo, cerrado;
        private boolean buscando;

        private final NsdManager.DiscoveryListener oido = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String t, int e) { Log.w("LLAVE", "No pude buscar el puerto (" + e + ")"); }
            @Override public void onStopDiscoveryFailed(String t, int e) { }
            @Override public void onDiscoveryStarted(String t) { }
            @Override public void onDiscoveryStopped(String t) { }
            @Override public void onServiceFound(NsdServiceInfo s) { vistos.offer(s); siguiente(); }
            @Override public void onServiceLost(NsdServiceInfo s) { }
        };

        Buscador(Context ctx) {
            nsd = (NsdManager) ctx.getSystemService(Context.NSD_SERVICE);
            try { nsd.discoverServices("_adb-tls-connect._tcp", NsdManager.PROTOCOL_DNS_SD, oido); buscando = true; }
            catch (Exception e) { Log.w("LLAVE", "No pude buscar el puerto: " + e.getClass().getSimpleName()); }
        }

        /** Android resuelve de a uno. */
        private synchronized void siguiente() {
            if (resolviendo || cerrado) return;
            NsdServiceInfo s = vistos.poll();
            if (s == null) return;
            resolviendo = true;
            try {
                nsd.resolveService(s, new NsdManager.ResolveListener() {
                    @Override public void onResolveFailed(NsdServiceInfo i, int e) { resolviendo = false; siguiente(); }
                    @Override public void onServiceResolved(NsdServiceInfo i) {
                        if (propia(i.getHost()) && i.getPort() > 0) puertos.offer(i.getPort());
                        resolviendo = false;
                        siguiente();
                    }
                });
            } catch (Exception e) { resolviendo = false; }
        }

        private static boolean propia(InetAddress a) {
            try { return a != null && NetworkInterface.getByInetAddress(a) != null; } catch (Exception e) { return false; }
        }

        void repetir(int p) { puertos.offer(p); }

        int esperar(long ms) throws InterruptedException { Integer p = puertos.poll(ms, TimeUnit.MILLISECONDS); return p == null ? 0 : p; }

        @Override public void close() {
            cerrado = true;
            if (buscando) try { nsd.stopServiceDiscovery(oido); } catch (Exception ignored) { }
        }
    }
}
