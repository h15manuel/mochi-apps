package com.mochi.twitch.tele;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;

import org.json.JSONObject;

import java.net.InetAddress;

/**
 * Vincular con Mochi TV (proto 24): los dos muestran el mismo número y la persona dice «Sí» en los dos. La parte
 * delicada está en Vinculo; aquí están el anuncio en el Wi‑Fi y las claves que se pasan al final.
 *
 *  • sin claves («recibir»):  Mochi TV se las manda.
 *  • con claves («entregar»): la tele le pasa las suyas a un celular nuevo.
 *
 * Solo mientras la pantalla de Mochi Hija está abierta en «Vincular», por la red de casa. Nunca por una orden remota ni por la IA.
 * El número y las claves no se escriben en el registro.
 */
final class Pairing {
    static final String SERVICE = "_mochihija._tcp";
    /** Lo que se puede recibir o entregar: las claves de la tele (no hay otras). */
    static final String[] KEYS_TEXT = {"telegram_token", "mailbox_key", "twitch_client_id", "twitch_client_secret", "eventsub_refresh_token",
            "kick_client_id", "kick_client_secret"};
    static final String[] KEYS_NUM = {"mailbox_channel", "owner_chat"};

    private final Core core;
    private final Vinculo.Espera espera = new Vinculo.Espera();
    private boolean abierta;
    private String mode, resultado;
    private long ultimaHasta;
    private String ultimoSid, ultimaRespuesta;   // si se perdió en el camino, el celular la pide otra vez
    private NsdManager.RegistrationListener nsdListener;

    Pairing(Core core) { this.core = core; }

    /** Nombre del aparato como lo muestra Android TV (Ajustes → Acerca de → Nombre), para que Mochi TV lo reconozca. */
    static String deviceName(Context ctx) {
        String n = null;
        try { n = android.provider.Settings.Global.getString(ctx.getContentResolver(), "device_name"); } catch (Exception ignored) { }
        if (n == null || n.trim().isEmpty()) n = android.os.Build.MODEL;
        n = n.replaceAll("[\\p{Cntrl}]", "").trim();
        return n.length() > 40 ? n.substring(0, 40) : n;
    }

    static boolean hasKeys(Store s) { return s.secret("mailbox_key").length() >= 32; }
    private static long ahora() { return android.os.SystemClock.elapsedRealtime(); }

    // ── desde la pantalla de la tele ─────────────────────────────────────────
    synchronized void abrir() {
        mode = hasKeys(core.store) ? "entregar" : "recibir";
        espera.abrir(ahora());
        abierta = true;
        resultado = null;
        ultimoSid = ultimaRespuesta = null;
        advertise(true);
        Log.i("VINCULAR", "Esperando a un celular");
    }

    synchronized void cerrar(String porque) {
        if (!abierta) return;
        abierta = false;
        espera.cerrar();
        advertise(false);
        resultado = porque;
        Log.i("VINCULAR", porque == null ? "Cerrada" : porque);
    }

    synchronized void contestar(String numero, boolean si) {
        if (!espera.contestar(numero, si)) return;
        Log.i("VINCULAR", si ? "En la tele dijeron que sí" : "En la tele dijeron que no");
        if (!si) cerrar("No se vinculó: los números no eran iguales");
    }

    /** Para la pantalla. null si no hay vinculación abierta. */
    synchronized JSONObject screen() {
        if (abierta && !espera.abierta(ahora())) cerrar("Se acabó el tiempo. Toca «Vincular un celular» para seguir");
        if (!abierta) return null;
        try {
            String n = espera.numero();
            return new JSONObject().put("numero", n == null ? "" : n).put("celular", n == null ? "" : espera.nombre())
                    .put("si", espera.dijoSi()).put("seconds", espera.queda(ahora()) / 1000);
        } catch (Exception e) { return null; }
    }

    synchronized String resultado() { return resultado; }

    // ── anuncio en el Wi-Fi (NSD / mDNS) ─────────────────────────────────────
    private void advertise(boolean on) {
        try {
            NsdManager nsd = (NsdManager) core.ctx.getSystemService(Context.NSD_SERVICE);
            if (nsdListener != null) { try { nsd.unregisterService(nsdListener); } catch (Exception ignored) { } nsdListener = null; }
            if (!on) return;
            NsdServiceInfo si = new NsdServiceInfo();
            si.setServiceName("Mochi Hija " + core.label());
            si.setServiceType(SERVICE);
            si.setPort(core.store.cfg.optInt("lan_port", 8767));
            si.setAttribute("modo", mode);
            si.setAttribute("v", "2");
            si.setAttribute("nombre", core.label());
            nsdListener = new NsdManager.RegistrationListener() {
                @Override public void onServiceRegistered(NsdServiceInfo s) { }
                @Override public void onRegistrationFailed(NsdServiceInfo s, int e) { Log.w("VINCULAR", "No pude anunciarme en el Wi-Fi (" + e + ")"); }
                @Override public void onServiceUnregistered(NsdServiceInfo s) { }
                @Override public void onUnregistrationFailed(NsdServiceInfo s, int e) { }
            };
            nsd.registerService(si, NsdManager.PROTOCOL_DNS_SD, nsdListener);
        } catch (Exception e) { Log.w("VINCULAR", "NSD: " + e.getClass().getSimpleName()); }
    }

    // ── pedidos del celular: POST /pair/<paso> ───────────────────────────────
    /** Solo IPs privadas (192.168/16, 10/8, 172.16/12 o de enlace local); nunca la propia tele. */
    static boolean privatePeer(InetAddress a) { return (a.isSiteLocalAddress() || a.isLinkLocalAddress()) && !a.isLoopbackAddress(); }

    synchronized JSONObject handle(String step, JSONObject in, InetAddress from) throws Exception {
        String ip = from.getHostAddress(), sid = in.optString("sid");
        // la respuesta final se puede pedir de nuevo un ratito, aunque ya se haya cerrado
        if (step.equals("fin") && ultimaRespuesta != null && sid.equals(ultimoSid) && ahora() < ultimaHasta) return new JSONObject().put("m", ultimaRespuesta);
        if (screen() == null) throw new IllegalStateException(resultado != null && !step.equals("hola") ? resultado : "En la tele abre Mochi Hija y toca «Vincular un celular»");
        try {
            switch (step) {
                case "hola": return new JSONObject().put("mode", mode).put("v", 2).put("device", core.label());
                case "uno": {
                    String info = new JSONObject().put("device", core.label()).put("id", core.deviceId()).put("mode", mode).put("version", Core.VERSION).toString();
                    String[] r = espera.uno(ahora(), ip, sid, in.optString("c"), in.optString("nombre"), info);
                    return new JSONObject().put("pub", r[0]).put("n", r[1]).put("info", info);
                }
                case "dos":
                    espera.dos(ahora(), ip, sid, in.optString("n"), in.optString("pub"));
                    return new JSONObject().put("ok", true);
                case "fin": {
                    String claro = espera.fin(ahora(), ip, sid, in.optString("m"));
                    if (claro == null) return new JSONObject().put("espera", true);
                    JSONObject msg = new JSONObject(claro), reply = new JSONObject().put("ok", true).put("address", core.lanAddress()).put("proto", Core.PROTO);
                    if (mode.equals("recibir")) receive(msg.getJSONObject("claves"));
                    else if (msg.optBoolean("pedir")) reply.put("claves", export());
                    else throw new IllegalArgumentException("Esta tele ya tenía claves: empieza de nuevo");
                    String quien = espera.nombre();
                    ultimaRespuesta = espera.sellar(reply.toString());
                    ultimoSid = sid;
                    ultimaHasta = ahora() + 60_000;
                    cerrar("Vinculada con " + quien);
                    return new JSONObject().put("m", ultimaRespuesta);
                }
                default: throw new IllegalArgumentException("Actualiza Mochi TV para vincular esta tele");
            }
        } catch (Vinculo.No e) { throw new IllegalStateException(e.getMessage()); }
    }

    // ── guardar / exportar claves ────────────────────────────────────────────
    private void receive(JSONObject k) throws Exception {
        if (k.optString("mailbox_key").length() < 32) throw new IllegalArgumentException("Falta la clave del buzón");
        Store s = core.store;
        synchronized (s) {
            for (String n : KEYS_TEXT) if (k.has(n) && !k.isNull(n)) s.secrets.put(n, k.getString(n));
            for (String n : KEYS_NUM) if (k.has(n) && !k.isNull(n)) s.secrets.put(n, k.getLong(n));
            s.saveSecrets();
        }
        // Telegram queda encendido si llegó el token; EventSub si llegó su llave. Todo toma las claves sin reiniciar.
        if (s.secret("telegram_token").length() > 20) s.setCfg("telegram_enabled", true);
        if (!s.secret("eventsub_refresh_token").isEmpty()) s.setCfg("eventsub_enabled", true);
        Log.i("VINCULAR", "Claves guardadas (cifradas)");
    }

    private JSONObject export() throws Exception {
        JSONObject k = new JSONObject();
        Store s = core.store;
        synchronized (s) {
            for (String n : KEYS_TEXT) if (!s.secret(n).isEmpty()) k.put(n, s.secret(n));
            for (String n : KEYS_NUM) if (s.secrets.optLong(n, 0) != 0) k.put(n, s.secrets.optLong(n));
        }
        return k;
    }
}
