package com.casita.hija;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Modo pieza (ajuste por aparato; pensado para la TV-Box de la pieza).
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
 */
final class Pieza {
    private static final Pattern MSG = Pattern.compile(
            "\\[([RS])\\] time=(\\S+ \\S+) message=<([^>]*)> ([0-9A-F])([0-9A-F]):([0-9A-F]{2})((?::[0-9A-F]{2})*)");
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
    /** Android alguna vez dijo «somos la fuente activa» en este aparato (si nunca lo dice, no se usa esa pista). */
    private boolean activeSeen;
    private long inactiveSince;
    private long otpCheckedAt;
    private boolean warnedCecOff;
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
        if (!enabled()) return "apagado";
        if (busy) return "tele prendida mostrando la TV-Box (" + why + ")";
        if (core.store.st.optBoolean("pieza_waiting")) return "tele apagada · el automático espera tu orden";
        if (System.currentTimeMillis() < resumeAt) return "tele recién apagada · el automático vuelve en unos segundos";
        return "tele apagada · automático libre";
    }

    JSONObject json() throws Exception {
        return new JSONObject().put("enabled", enabled()).put("busy", enabled() && busy).put("why", why).put("since", since / 1000)
                .put("resume", core.store.cfg.optString("pieza_resume", "auto")).put("waiting", core.store.st.optBoolean("pieza_waiting"))
                .put("text", stateText());
    }

    /** Cada ~5 s (hilo «pieza» de Core). */
    void tick() {
        if (!enabled()) {
            if (busy) setBusy(false, "Modo pieza apagado", false);
            return;
        }
        if (!Shell.ready()) return;
        guardOneTouchPlay();
        String out = Shell.run("d=$(dumpsys hdmi_control 2>/dev/null); "
                + "echo \"$d\" | grep -iE 'activesource|mDeviceInfo|physical_?address|hdmi_cec_enabled|mHdmiControlEnabled' | head -12; echo '@@MOCHI@@'; "
                + "echo \"$d\" | grep -E '\\[[RS]\\] time=' | tail -n 40; echo '@@MOCHI@@'; dumpsys power | grep -m1 mWakefulness=", 15).text();
        String[] parts = out.split("@@MOCHI@@", -1);
        if (parts.length < 3) return;
        String head = parts[0].trim(), wake = parts[2].trim().replace("mWakefulness=", "").trim();
        diag = head.trim() + "\n· " + wake;
        if (head.matches("(?is).*(hdmi_cec_enabled|mHdmiControlEnabled)[:=]\\s*(false|0).*")) {
            if (!warnedCecOff) { warnedCecOff = true; Log.w("PIEZA", "HDMI-CEC está apagado: no puedo saber si prendieron la tele"); }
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
        boolean active = head.matches("(?is).*isactivesource(\\(\\))?[:=]\\s*true.*")
                || (myPa != null && head.matches("(?is).*mActiveSource[:=][^\\n]*0x0*" + myPa + "\\b.*"));

        // mensajes nuevos desde la vuelta anterior
        int from = 0;
        if (lastLine != null) {
            for (int i = msgs.size() - 1; i >= 0; i--) if (msgs.get(i)[0].equals(lastLine)) { from = i + 1; break; }
        }
        if (!msgs.isEmpty()) lastLine = msgs.get(msgs.size() - 1)[0];
        Boolean verdict = null;
        String reason = null;
        for (int i = from; i < msgs.size(); i++) {
            String[] x = msgs.get(i);
            String dir = x[1], op = x[5], p = x[6].replace(":", "");
            int src = Integer.parseInt(x[3], 16), dst = Integer.parseInt(x[4], 16);
            if (dir.equals("S")) {
                if ((op.equals("04") || op.equals("0D")) && dst == 0)
                    Log.w("PIEZA", "¡Este aparato mandó «" + x[2] + "» a la tele! (eso la prende) · revisá One Touch Play");
                continue;
            }
            if (myLa >= 0 && src == myLa) continue;
            String addr = p.length() >= 4 ? p.substring(0, 4) : "";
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
                case "85": if (src == 0 && active) { verdict = true; reason = "la tele se prendió en esta entrada"; } break;
                case "44": if (myLa >= 0 && dst == myLa) { verdict = true; reason = "usaron el control de la tele"; } break;
                default: break;
            }
        }
        // ¿Android dice que somos la fuente activa? (solo el cambio de no → sí cuenta)
        if (active && !lastActive && verdict == null && lastWake.length() > 0) { verdict = true; reason = "la TV-Box pasó a ser la fuente activa"; }
        lastActive = active;
        if (active) { activeSeen = true; inactiveSince = 0; }
        else if (inactiveSince == 0) inactiveSince = System.currentTimeMillis();
        // Respaldo por si la tele se apaga sin avisar por CEC: 3 minutos sin ser la fuente activa = tele libre
        if (busy && verdict == null && activeSeen && !active && System.currentTimeMillis() - inactiveSince > 3 * 60_000) {
            verdict = false; reason = "la TV-Box dejó de ser la fuente activa";
        }
        // el aparato se durmió (la tele mandó Standby) o se despertó sin que lo despertáramos
        if (!wake.isEmpty() && !wake.equals(lastWake)) {
            boolean ours = android.os.SystemClock.elapsedRealtime() - Device.lastWakeAt < 30_000;
            if (wake.startsWith("Asleep")) { if (verdict == null) { verdict = false; reason = "la TV-Box se durmió (tele apagada)"; } }
            else if (wake.startsWith("Awake") && lastWake.startsWith("Asleep") && !ours && verdict == null) {
                verdict = true; reason = "alguien despertó la TV-Box";
            }
            lastWake = wake;
        }
        if (verdict != null && verdict != busy) setBusy(verdict, reason, true);
    }

    /** Lo pide el dueño (por si la detección se equivocó): marcar la tele como apagada. */
    void free() { setBusy(false, "lo pediste vos", true); core.store.setState("pieza_waiting", false); resumeAt = 0; }

    private void setBusy(boolean on, String reason, boolean act) {
        busy = on;
        why = reason;
        since = System.currentTimeMillis();
        synchronized (core.store) {
            try { core.store.st.put("pieza_busy", on).put("pieza_why", reason).put("pieza_since", since); } catch (Exception ignored) { }
        }
        core.store.saveState();
        Log.i("PIEZA", (on ? "Tele PRENDIDA: " : "Tele apagada: ") + reason);
        if (!act) return;
        if (on) {
            resumeAt = 0;
            inactiveSince = System.currentTimeMillis();   // le damos 3 min a Android para marcarnos como fuente activa
            core.pool.execute(core::tvTakenOver);
        } else {
            boolean wait = "wait".equals(core.store.cfg.optString("pieza_resume", "auto"));
            if (wait) core.store.setState("pieza_waiting", true);
            else resumeAt = System.currentTimeMillis() + 60_000;   // 1 min de gracia por si solo cambiaron de entrada
            try { core.telegram.event("pieza", new JSONObject().put("busy", false).put("why", reason).put("wait", wait)); } catch (Exception ignored) { }
            core.telegram.text("🌙 Apagaron la tele de la pieza. " + (wait ? "El automático espera a que me lo pidas (/auto reanudar)." : "En un minuto vuelvo al automático."));
            core.pool.execute(() -> { Core.sleep(61_000); core.wakeUp(); });
        }
    }

    /** One Touch Play prende la tele al despertar el aparato: en Modo pieza tiene que quedar apagado. */
    private void guardOneTouchPlay() {
        if (System.currentTimeMillis() - otpCheckedAt < 10 * 60_000) return;
        otpCheckedAt = System.currentTimeMillis();
        String v = Shell.run("settings get global hdmi_control_one_touch_play_enabled", 6).text().trim();
        if (v.equals("1")) {
            Shell.run("settings put global hdmi_control_one_touch_play_enabled 0", 6);
            Log.w("PIEZA", "One Touch Play estaba encendido: lo apagué (prendería la tele)");
        }
    }
}
