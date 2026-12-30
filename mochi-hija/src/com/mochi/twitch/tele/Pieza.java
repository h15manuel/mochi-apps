package com.mochi.twitch.tele;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tele compartida (ajuste por aparato `pieza_mode`; pensado para la TV-Box de una tele compartida).
 *
 * Con la tele apagada la Hija hace lo de siempre (Twitch/Kick automático, capturas…). Cuando alguien prende la
 * tele y la tele muestra este aparato, la Hija deja la tele libre: sale de Twitch/Kick, cierra las apps abiertas
 * y no vuelve a abrir directos mientras la tele siga prendida.
 *
 * Cómo se entera, SOLO ESCUCHANDO HDMI‑CEC (nunca manda nada que prenda la tele):
 *  • el historial de mensajes CEC de Android («dumpsys hdmi_control»): la tele eligió esta entrada
 *    (Set Stream Path / Routing Change / Routing Information con nuestra dirección), se apretó el control de la
 *    tele estando acá (User Control Pressed), la tele se apagó (Standby, Report Power Status «en espera») o eligió
 *    otra entrada (Active Source de otro aparato);
 *  • si Android dice que este aparato es la fuente activa;
 *  • si el aparato se despertó sin que la Hija lo despertara (lo prendió la tele o el control), y si se durmió
 *    (la tele mandó «Standby» al apagarse).
 * Nunca toca hdmi_cec_enabled ni manda «One Touch Play». Si «One Touch Play» aparece encendido, lo vuelve a apagar.
 *
 * La primera vuelta solo toma nota de dónde termina el historial CEC: lo viejo (de antes de arrancar o de activar el
 * ajuste) no cuenta, para no marcar la tele como prendida ni avisar de mensajes que se mandaron hace horas.
 */
final class Pieza {
    private static final Pattern MSG = Pattern.compile(
            "\\[([RS])\\] time=(\\S+ \\S+) message=<([^>]*)> ([0-9A-F])([0-9A-F]):([0-9A-F]{2})((?::[0-9A-F]{2})*)");
    private static final Pattern TV_PS = Pattern.compile("(?i)logical_address: *0x0+ .*?power_status: *(-?\\d)");
    private static final Pattern PA = Pattern.compile("(?i)physical_?address[:=]\\s*0x([0-9a-f]{4})");

    private final Core core;
    /** La tele está prendida mostrando este aparato. */
    volatile boolean busy;
    volatile String why = "";
    volatile long since;
    /** La tele se apagó: el automático vuelve recién a esta hora (ms), para no saltar al cambiar de entrada. */
    private volatile long resumeAt;
    private String lastLine;
    private String myPa;          // dirección física, "1000" (hex)
    private int myLa = -1;        // dirección lógica CEC
    private String lastWake = "";
    private boolean lastActive;
    /** Lo que Android sabía de la tele en la vuelta anterior: 0 prendida, 1 en espera, 2 prendiéndose, -1 no se sabe. */
    private int lastTv = -1;
    /** Cuándo mandó la tele su último «Standby» (elapsedRealtime): se acababa de apagar. */
    private long tvStandbyAt = -60_000;
    /** Android alguna vez dijo «somos la fuente activa» en este aparato (si nunca lo dice, no se usa esa pista). */
    private boolean activeSeen;
    private long inactiveSince;
    private long otpCheckedAt;
    private boolean warnedCecOff;
    /** Ya se leyó el historial una vez (lo de antes no cuenta). */
    private boolean primed;
    /** Lo último que la tele dijo de sí misma por HDMI‑CEC: "on", "off" o "" (no se sabe). Vale para cualquier entrada. */
    volatile String tv = "";
    // último despertar y última dormida del aparato según Android (dumpsys power): hora (uptime ms) y motivo
    // motivo del último despertar / dormida según Android (el nombre del campo cambia entre versiones)
    private static final Pattern P_WAKE_R = Pattern.compile("mLast(?:Global)?WakeReason[:=]\\s*(\\S+)"),
            P_SLEEP_R = Pattern.compile("mLast(?:Global)?SleepReason[:=]\\s*(\\S+)"),
            P_LOG_R = Pattern.compile("reason=([A-Za-z_]+)(?:, details=([^,)]*))?");
    /** Hasta cuándo no se da la tele por libre: recién se le pidió que se prenda y todavía está arrancando. */
    private volatile long holdUntil;
    private volatile long lastOnAt;
    volatile String diag = "";

    Pieza(Core core) {
        this.core = core;
        busy = core.store.st.optBoolean("pieza_busy");
        why = core.store.st.optString("pieza_why");
        since = core.store.st.optLong("pieza_since");
    }

    boolean enabled() { return core.store.cfg.optBoolean("pieza_mode"); }

    /** ¿El automático tiene que esperar? (tele prendida, recién apagada o esperando que se lo pidas) */
    boolean blocksAuto() {
        if (!enabled()) return false;
        return busy || System.currentTimeMillis() < resumeAt || core.store.st.optBoolean("pieza_waiting");
    }

    String stateText() {
        if (!enabled()) return "desactivada";
        if (busy) return "tele en uso (" + why + ") · automático en pausa";
        if (core.store.st.optBoolean("pieza_waiting")) return "tele apagada · el automático espera a que lo reanudes";
        if (System.currentTimeMillis() < resumeAt) return "tele apagada · el automático se reanuda en un minuto";
        return "tele apagada · automático activado";
    }

    JSONObject json() throws Exception {
        return new JSONObject().put("enabled", enabled()).put("busy", enabled() && busy).put("why", why).put("since", since / 1000)
                .put("resume", core.store.cfg.optString("pieza_resume", "auto")).put("waiting", core.store.st.optBoolean("pieza_waiting"))
                .put("text", stateText()).put("tv", enabled() ? tv : "");
    }

    /** Cada ~5 s (hilo «pieza» de Core). */
    void tick() {
        if (!enabled()) {
            if (busy) setBusy(false, "Tele compartida desactivada", false);
            primed = false;
            devolverOneTouchPlay();
            return;
        }
        if (!Shell.ready()) return;
        guardOneTouchPlay();
        String out = Shell.run("d=$(dumpsys hdmi_control 2>/dev/null); "
                + "echo \"$d\" | grep -m1 -iE 'logical_address: *0x0+ .*power_status'; "   // la tele; aparte, para que el historial no la deje fuera del head
                + "echo \"$d\" | grep -iE 'activesource|mDeviceInfo|physical_?address|hdmi_cec_enabled|mHdmiControlEnabled' | head -12; echo '@@MOCHI@@'; "
                + "echo \"$d\" | grep -E '\\[[RS]\\] time=' | tail -n 40; echo '@@MOCHI@@'; dumpsys power | grep -E 'mWakefulness=|mLast(Global)?(Wake|Sleep)Reason' | head -6", 15).text();
        String[] parts = out.split("@@MOCHI@@", -1);
        if (parts.length < 3) return;
        String power = parts[2], head = parts[0].trim(), wake = "";
        Matcher wm = Pattern.compile("mWakefulness=(\\S+)").matcher(power);
        if (wm.find()) wake = wm.group(1).trim();
        String wakeR = str(P_WAKE_R, power), sleepR = str(P_SLEEP_R, power);
        diag = head.trim() + "\n· " + wake;
        if (head.matches("(?is).*(hdmi_cec_enabled|mHdmiControlEnabled)[:=]\\s*(false|0).*")) {
            if (!warnedCecOff) { warnedCecOff = true; Log.w("COMPARTIDA", "HDMI-CEC está desactivado: no puedo saber si alguien usa la tele"); }
        } else warnedCecOff = false;

        List<String[]> msgs = new ArrayList<>();
        for (String l : parts[1].split("\n")) {
            Matcher m = MSG.matcher(l);
            if (m.find()) msgs.add(new String[]{l.trim(), m.group(1), m.group(3), m.group(4), m.group(5), m.group(6), m.group(7)});
        }
        // nuestra dirección: la que mandamos en «Report Physical Address», o la que diga el resumen
        for (String[] x : msgs) if (x[1].equals("S") && x[5].equals("84") && x[6].length() >= 6) {
            myPa = x[6].substring(1, 3) + x[6].substring(4, 6);
            myLa = Integer.parseInt(x[3], 16);
        }
        if (myPa == null) {
            for (String l : head.split("\n")) if (l.contains("mDeviceInfo")) { Matcher m = PA.matcher(l); if (m.find()) myPa = m.group(1).toUpperCase(); }
        }
        if (myLa < 0) for (String[] x : msgs) if (x[1].equals("S") && !x[3].equals("F") && !x[3].equals("0")) myLa = Integer.parseInt(x[3], 16);
        Matcher tm = TV_PS.matcher(head);
        int tvPs = tm.find() ? Integer.parseInt(tm.group(1)) : -1;
        boolean active = head.matches("(?is).*isactivesource(\\(\\))?[:=]\\s*true.*")
                || (myPa != null && head.matches("(?is).*mActiveSource[:=][^\\n]*0x0*" + myPa + "\\b.*"));

        // mensajes nuevos desde la vuelta anterior
        int from = 0;
        if (lastLine != null) {
            for (int i = msgs.size() - 1; i >= 0; i--) if (msgs.get(i)[0].equals(lastLine)) { from = i + 1; break; }
        }
        if (!msgs.isEmpty()) lastLine = msgs.get(msgs.size() - 1)[0];
        if (!primed) {
            // primera vuelta: el historial es de antes; solo se anota dónde termina y cómo estaba el aparato
            primed = true;
            from = msgs.size();
            lastActive = active;
            if (!wake.isEmpty()) lastWake = wake;
        }
        // ── La tele se prende SOLO si una persona apretó ENCENDIDO o INICIO en el control de este aparato ──
        // Cualquier otro despertar (Google Home, Cast, una app, HDMI) deja la tele como está.
        boolean woke = wake.startsWith("Awake") && !lastWake.isEmpty() && !lastWake.startsWith("Awake");
        boolean slept = wake.startsWith("Asleep") && !lastWake.isEmpty() && !lastWake.startsWith("Asleep");
        if (woke) {
            boolean ours = android.os.SystemClock.elapsedRealtime() - Device.lastWakeAt < 30_000;
            String r = reasonOf(wakeR, "Waking up|Powering on");
            boolean key = core.teclas.powerWithin(8000) || core.teclas.homeWithin(8000);
            boolean user = isUserWake(r) || key;
            Log.i("COMPARTIDA", "El aparato se despertó (antes: " + lastWake + ") · motivo de Android: " + r
                    + " · tecla del control: " + (core.teclas.powerWithin(8000) ? "ENCENDIDO" : core.teclas.homeWithin(8000) ? "INICIO" : "ninguna")
                    + (key ? " · prendo la tele" : ours ? " · lo despertó Mochi Hija" : user ? " · prendo la tele" : " · no es el control: no prendo la tele"));
            if (key || (user && !ours)) powerOn(core.teclas.homeWithin(8000) && !core.teclas.powerWithin(8000) ? "apretaste Inicio en el control" : "apretaste el botón de encendido");
        }
        if (slept) {
            String r = reasonOf(sleepR, "Going to sleep|Sleeping");
            boolean oursSleep = android.os.SystemClock.elapsedRealtime() - Device.lastSleepAt < 30_000;
            boolean pwr = r.toLowerCase().contains("power_button") || r.equals("4") || core.teclas.powerWithin(8000);
            Log.i("COMPARTIDA", "El aparato se durmió · motivo de Android: " + r + (pwr ? " · botón de encendido" : ""));
            // Aparato despierto con la tele apagada: el botón de encendido lo duerme en vez de prender la tele; se corrige.
            // Si la tele está prendida (en esta entrada o en otra), apretarlo fue para apagar: no se toca nada.
            // 3.18.1: «fuente activa» no significa tele prendida (al despertar, Android lo sigue diciendo con la tele en espera).
            // Se mira lo de la vuelta ANTERIOR: al dormirse, el aparato ya le mandó «Standby» y ahora la tele siempre sale apagada.
            // Si la tele contesta con su propio «Standby», estaba prendida: el toque era para apagar.
            // Puede haberlo leído la vuelta anterior, cuando el aparato todavía figuraba despierto.
            boolean recienApagada = android.os.SystemClock.elapsedRealtime() - tvStandbyAt < 10_000;
            for (int i = from; i < msgs.size(); i++) if (msgs.get(i)[1].equals("R") && msgs.get(i)[3].equals("0") && msgs.get(i)[5].equals("36")) recienApagada = true;
            if (pwr && !oursSleep && !busy && !recienApagada && (!lastActive || lastTv == 1) && !tv.equals("on")) {
                lastWake = wake;
                lastTv = tvPs;
                // Android dice a la vez «fuente activa» y «tele en espera»: puede ser un dato viejo (la prendieron con su propio control).
                if (lastActive && tvContesto()) { Log.i("COMPARTIDA", "La tele estaba prendida: el toque era para apagar"); return; }
                powerOn("apretaste el botón de encendido con la tele apagada");
                return;
            }
        }
        Boolean verdict = null;
        String reason = null;
        boolean tvAsks = false;   // la tele preguntó «¿quién transmite?» (se acaba de prender o cambió de entrada)
        for (int i = from; i < msgs.size(); i++) {
            String[] x = msgs.get(i);
            String dir = x[1], op = x[5], p = x[6].replace(":", "");
            int src = Integer.parseInt(x[3], 16), dst = Integer.parseInt(x[4], 16);
            if (dir.equals("S")) {
                // (si el encendido lo pidió la propia Hija por ENCENDIDO/INICIO/«Encender», es lo esperado: ni aviso ni ajuste)
                if ((op.equals("04") || op.equals("0D")) && dst == 0 && !core.turningOn()) {
                    otpCheckedAt = 0;   // revisar One Touch Play en esta misma vuelta
                    guardOneTouchPlay();
                    Log.w("COMPARTIDA", "Este aparato mandó «" + x[2] + "» a la tele (eso la prende) · reviso One Touch Play");
                }
                continue;
            }
            if (myLa >= 0 && src == myLa) continue;
            String addr = p.length() >= 4 ? p.substring(0, 4) : "";
            // ¿la tele está prendida? Lo dice ella: se apaga (36), informa su estado (90) o hace cosas de tele prendida
            if (src == 0) {
                if (op.equals("36")) { tv = "off"; tvStandbyAt = android.os.SystemClock.elapsedRealtime(); }
                else if (op.equals("90") && p.length() >= 2) tv = p.startsWith("00") || p.startsWith("02") ? "on" : "off";
                else if (op.equals("80") || op.equals("86") || op.equals("85") || op.equals("44")) tv = "on";
            } else if (op.equals("82")) tv = "on";   // otro aparato pasó a la pantalla: la tele está prendida
            switch (op) {
                case "36": if (src == 0) { verdict = false; reason = "la tele se apagó"; } break;
                case "90": if (src == 0 && p.length() >= 2) {
                    if (p.startsWith("01") || p.startsWith("03")) { verdict = false; reason = "la tele está en espera"; }
                } break;
                case "86": if (myPa != null && !addr.isEmpty()) {
                    if (addr.equals(myPa)) { verdict = true; reason = "la tele eligió esta entrada"; }
                    else { verdict = false; reason = "la tele cambió a otra entrada"; }
                } break;
                case "80": if (myPa != null && p.length() >= 8) {
                    if (p.substring(4, 8).equals(myPa)) { verdict = true; reason = "la tele cambió a esta entrada"; }
                    else if (p.substring(0, 4).equals(myPa)) { verdict = false; reason = "la tele cambió a otra entrada"; }
                } break;
                case "81": if (myPa != null && !addr.isEmpty()) {
                    if (addr.equals(myPa)) { verdict = true; reason = "la tele muestra esta entrada"; }
                } break;
                case "82": if (myPa != null && !addr.isEmpty() && !addr.equals(myPa)) { verdict = false; reason = "otro aparato pasó a la pantalla"; } break;
                case "85": if (src == 0 && active) { verdict = true; reason = "la tele se prendió en esta entrada"; }
                    if (src == 0) tvAsks = true;
                    break;
                case "44": if (myLa >= 0 && dst == myLa) { verdict = true; reason = "usaron el control de la tele"; } break;
                default: break;
            }
        }
        // La prendieron con SU control y este aparato duerme: si la tele quedó en esta entrada mostraría «sin señal».
        // Se despierta el aparato SIN pedir nada a la tele (One Touch Play en 0: no le cambia la entrada).
        if (tvAsks && wake.startsWith("Asleep") && !core.turningOn()) {
            Log.i("COMPARTIDA", "La tele se prendió y este aparato dormía: lo despierto (sin cambiarle la entrada a la tele)");
            core.pool.execute(core.device::wake);
        }
        // ¿Android dice que somos la fuente activa? (solo el cambio de no → sí cuenta)
        if (active && !lastActive && verdict == null && lastWake.length() > 0) { verdict = true; reason = "la TV-Box pasó a ser la fuente activa"; }
        lastActive = active;
        lastTv = tvPs;
        if (active) { activeSeen = true; inactiveSince = 0; }
        else if (inactiveSince == 0) inactiveSince = System.currentTimeMillis();
        // Respaldo por si la tele se apaga sin avisar por CEC: 3 minutos sin ser la fuente activa = tele libre
        if (busy && verdict == null && activeSeen && !active && System.currentTimeMillis() - inactiveSince > 3 * 60_000) {
            verdict = false; reason = "la TV-Box dejó de ser la fuente activa";
        }
        // el aparato se durmió (la tele mandó Standby) o se despertó sin que lo despertáramos
        if (!wake.isEmpty() && !wake.equals(lastWake)) {
            // Dormirse = tele libre. Despertarse ya NO cuenta como «tele en uso»: la abren Google Home o Cast sin que
            // nadie mire la tele; en uso queda solo si la prendió el botón (arriba) o si la tele lo dice por CEC.
            if (wake.startsWith("Asleep")) { if (verdict == null || verdict) { verdict = false; reason = "la TV-Box se durmió"; } holdUntil = 0; }
            lastWake = wake;
        }
        // recién se le pidió a la tele que se prenda: mientras arranca todavía dice «en espera»; no vale como «libre»
        if (verdict != null && !verdict && System.currentTimeMillis() < holdUntil) {
            Log.i("COMPARTIDA", "La tele todavía está arrancando: no la doy por libre (" + reason + ")");
            verdict = null;
        }
        if (verdict != null && verdict != busy) setBusy(verdict, reason, true);
    }

    /** Una tele prendida contesta con su propio «Standby» cuando el aparato se duerme (hasta 1 s después); una que ya estaba apagada, no. */
    private boolean tvContesto() {
        Core.sleep(1500);
        boolean nuevo = false, contesto = false;
        String visto = lastLine;
        for (String l : Shell.run("dumpsys hdmi_control 2>/dev/null | grep -E '\\[[RS]\\] time=' | tail -n 40", 10).text().split("\n")) {
            Matcher m = MSG.matcher(l);
            if (!m.find()) continue;
            if (nuevo && m.group(1).equals("R") && m.group(4).equals("0") && m.group(6).equals("36")) contesto = true;
            if (l.trim().equals(visto)) { nuevo = true; contesto = false; }
        }
        return contesto;
    }

    private static String str(Pattern p, String s) { Matcher m = p.matcher(s); return m.find() ? m.group(1) : "?"; }

    /**
     * Motivo del último despertar o dormida. Primero lo que diga `dumpsys power`; si esta versión de Android no lo
     * muestra ahí, la última línea del registro del sistema («Waking up from Asleep (uid=…, reason=WAKE_REASON_…»).
     * Solo se consulta cuando el aparato cambia de estado, no en cada vuelta.
     */
    private static String reasonOf(String fromDump, String what) {
        if (!fromDump.equals("?") && !fromDump.isEmpty()) return fromDump;
        String out = Shell.run("logcat -d -b system,main -t 400 2>/dev/null | grep -E '(" + what + ").*reason=' | tail -n 1", 10).text();
        Matcher m = P_LOG_R.matcher(out);
        if (!m.find()) return "?";
        return m.group(2) == null || m.group(2).isEmpty() ? m.group(1) : m.group(1) + " (" + m.group(2).trim() + ")";
    }

    /**
     * ¿Lo despertó una persona con el control? Botón de encendido (WAKE_REASON_POWER_BUTTON, n.º 1) o una tecla que
     * despierta, como Inicio (WAKE_REASON_WAKE_KEY, n.º 6). Todo lo demás (APPLICATION, HDMI, CAMERA_LAUNCH, UNKNOWN…:
     * Google Home, Cast, apps) queda afuera a propósito.
     */
    private static boolean isUserWake(String reason) {
        String r = reason.toLowerCase();
        return r.contains("power_button") || r.contains("wake_key") || r.equals("1") || r.equals("6");
    }

    /** Estado de encendido de la tele según Android (`dumpsys hdmi_control`, dirección lógica 0): 0 prendida, 1 en espera, -1 no se sabe. */
    static int tvPowerStatus() {
        String d = Shell.run("dumpsys hdmi_control 2>/dev/null | grep -iE 'logical_address: *0x0+ .*power_status' | head -n 1", 10).text();
        Matcher m = Pattern.compile("power_status: *(-?\\d)").matcher(d);
        try { return m.find() ? Integer.parseInt(m.group(1)) : -1; } catch (Exception e) { return -1; }
    }

    /**
     * Apretaron ENCENDIDO en el control (lo avisa [Teclas], al instante). Si el aparato estaba dormido, el botón lo
     * despierta: se pide el encendido ya, sin esperar a la próxima vuelta (que tardaba hasta ~3 s en notar el despertar).
     * Con el aparato despierto no se hace nada acá: el botón lo duerme y eso lo resuelve la vuelta normal.
     */
    void powerKey() {
        if (!enabled() || busy || tv.equals("on") || !lastWake.startsWith("Asleep")) return;
        Log.i("COMPARTIDA", "ENCENDIDO en el control con el aparato dormido · prendo la tele ya");
        powerOn("apretaste el botón de encendido");
    }

    /** Apretaron INICIO en el control (lo avisa [Teclas]). Con el aparato despierto y la tele apagada, la prende. */
    void homeKey() {
        if (!enabled()) return;
        if (busy) { Log.i("COMPARTIDA", "INICIO en el control · la tele ya está en uso: no hago nada"); return; }
        if (android.os.SystemClock.elapsedRealtime() - lastOnAt < 20_000 || core.turningOn()) { Log.i("COMPARTIDA", "INICIO en el control · ya hay un encendido en curso"); return; }
        if (!lastWake.startsWith("Awake")) {
            // En la TV-Box, INICIO no despierta el aparato dormido (solo ENCENDIDO lo hace): no hay despertar que esperar.
            // tvOn() lo despierta (despertar propio, con One Touch Play en 0) y le pide a la tele que se prenda.
            Log.i("COMPARTIDA", "INICIO en el control · el aparato estaba dormido (" + lastWake + "): lo despierto y prendo la tele");
            powerOn("apretaste Inicio en el control");
            return;
        }
        int ps = tvPowerStatus();
        boolean off = tv.equals("off") || ps != 0;   // lo último que dijo la tele manda sobre el dato guardado de Android
        Log.i("COMPARTIDA", "INICIO en el control · tele: " + (ps == 0 ? "prendida" : ps < 0 ? "estado desconocido" : "en espera (power_status " + ps + ")")
                + (tv.isEmpty() ? "" : " · último aviso de la tele: " + tv) + (off ? " · la prendo" : " · no hago nada"));
        if (off) powerOn("apretaste Inicio en el control");
    }

    /**
     * Apretaste el botón de encendido: la intención es usar la tele. Es la única excepción a «nunca prender la tele»:
     * despierta el aparato, le pide a la tele que se prenda en esta entrada (One Touch Play) y la marca en uso.
     */
    private void powerOn(String why) {
        if (busy) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastOnAt < 20_000) return;   // ENCENDIDO e INICIO juntos, o la misma tecla vista por dos caminos
        lastOnAt = now;
        holdFor(75_000);   // tvOn lo vuelve a fijar al empezar; acá cubre la espera en la cola
        core.pool.execute(() -> core.tvOn(why));
    }

    /** La tele quedó en uso por una orden explícita (botón de encendido, Inicio, o «Encender la tele» en Mochi TV). */
    /** No dar la tele por libre durante [ms] (0 = quitar el margen). */
    void holdFor(long ms) { holdUntil = ms <= 0 ? 0 : System.currentTimeMillis() + ms; }

    void inUse(String why) {
        if (!enabled()) return;
        holdUntil = Math.max(holdUntil, System.currentTimeMillis() + 15_000);   // margen para que la tele termine de arrancar
        if (!busy) setBusy(true, why, true);
    }

    /** Lo pide el dueño (por si la detección se equivocó): marcar la tele como apagada. */
    void free() { setBusy(false, "lo marcaste a mano", true); core.store.setState("pieza_waiting", false); resumeAt = 0; }

    private void setBusy(boolean on, String reason, boolean act) {
        busy = on;
        why = reason;
        since = System.currentTimeMillis();
        synchronized (core.store) {
            try { core.store.st.put("pieza_busy", on).put("pieza_why", reason).put("pieza_since", since); } catch (Exception ignored) { }
        }
        core.store.saveState();
        Log.i("COMPARTIDA", (on ? "Tele en uso: " : "Tele libre: ") + reason);
        if (!act) return;
        if (on) {
            resumeAt = 0;
            inactiveSince = System.currentTimeMillis();   // le damos 3 min a Android para marcarnos como fuente activa
            core.pool.execute(core::tvTakenOver);
        } else {
            boolean wait = "wait".equals(core.store.cfg.optString("pieza_resume", "auto"));
            if (wait) core.store.setState("pieza_waiting", true);
            else resumeAt = System.currentTimeMillis() + 60_000;   // 1 min de gracia por si solo cambiaron de entrada
            try { core.buzon.event("pieza", new JSONObject().put("busy", false).put("why", reason).put("wait", wait)); } catch (Exception ignored) { }
            core.pool.execute(() -> { Core.sleep(61_000); core.wakeUp(); });
        }
    }

    /** Shizuku volvió tras dejar la tele normal (Llave): One Touch Play vuelve a 0 ya, sin esperar los 10 minutos. */
    void recheckOneTouchPlay() {
        otpCheckedAt = 0;
        guardOneTouchPlay();
    }

    /** 3.18.1: sin Tele compartida nadie escucha el botón: si One Touch Play siguiera en 0, la tele no volvería a prenderse con el control. */
    private void devolverOneTouchPlay() {
        // una tele que usó Tele compartida antes de la 3.18.1 no tiene la marca, y pudo quedar en 0
        boolean antigua = !core.store.st.has(OTP_APAGADO) && core.store.st.has("pieza_busy");
        if (!antigua && !core.store.st.optBoolean(OTP_APAGADO) || core.turningOn()) return;
        String k = "hdmi_control_one_touch_play_enabled";
        if (!(core.llave.canWrite() && core.llave.put(k, 1)) && !(Shell.ready() && Shell.run("settings put global " + k + " 1", 6).ok())) return;   // se intenta en la próxima vuelta
        core.store.setState(OTP_APAGADO, false);
        otpCheckedAt = 0;
        Log.i("COMPARTIDA", "Tele compartida desactivada: el control vuelve a prender la tele como de fábrica");
    }
    private static final String OTP_APAGADO = "otp_apagado";

    /** One Touch Play prende la tele al despertar el aparato: con «Tele compartida» tiene que quedar apagado. */
    void guardOneTouchPlay() {
        if (core.turningOn()) return;   // durante un encendido a pedido el ajuste está en 1 a propósito
        if (System.currentTimeMillis() - otpCheckedAt < 10 * 60_000) return;
        otpCheckedAt = System.currentTimeMillis();
        if (!core.store.st.optBoolean(OTP_APAGADO)) core.store.setState(OTP_APAGADO, true);   // está en 0 por Tele compartida: al desactivarla hay que devolverlo
        String v = Shell.run("settings get global hdmi_control_one_touch_play_enabled", 6).text().trim();
        if (v.equals("1")) {
            Shell.run("settings put global hdmi_control_one_touch_play_enabled 0", 6);
            Log.w("COMPARTIDA", "One Touch Play estaba activado: lo desactivé (prendería la tele)");
        }
    }
}
