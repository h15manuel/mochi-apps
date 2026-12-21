package com.mochi.twitch.tele;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Órdenes escritas en el chat con el bot de este aparato (solo el dueño, owner_chat).
 * En la TV-Box es la forma principal de manejarla: listas de Twitch y Kick, automático,
 * tele compartida, reparto entre teles y guardián de memoria. Todo pasa por las mismas órdenes validadas que usa Mochi TV.
 */
final class Bot {
    /** Para el menú «/» de Telegram (setMyCommands). */
    static final String[][] COMMANDS = {
            {"estado", "Cómo está la tele"},
            {"captura", "Foto de la pantalla"},
            {"encender", "Prender la tele en esta entrada"},
            {"apagar", "Apagar la tele"},
            {"twitch", "Lista de Twitch (agregar / quitar / abrir)"},
            {"kick", "Lista de Kick (agregar / quitar / abrir)"},
            {"auto", "Automático: on, off o reanudar"},
            {"compartida", "Tele compartida: on, off, auto, espera, libre"},
            {"reparto", "Reparto de directos entre teles: on u off"},
            {"memoria", "Guardián de memoria: on, off o un número"},
            {"navegador", "Twitch en el navegador de Mochi: on, off, celular, escritorio, chat, sinchat"},
            {"cec", "Qué ve la TV-Box por HDMI-CEC"},
            {"ayuda", "Lista de órdenes"},
    };

    private Bot() { }

    /** Devuelve el texto a contestar, o null si no hay nada que decir (p. ej. /captura ya mandó la foto). */
    static String handle(Core core, String raw) throws Exception {
        String text = raw.trim();
        String[] w = text.split("\\s+");
        String cmd = w[0].toLowerCase(Locale.ROOT);
        int at = cmd.indexOf('@');
        if (at > 0) cmd = cmd.substring(0, at);
        List<String> args = new ArrayList<>();
        for (int i = 1; i < w.length; i++) if (!w[i].isEmpty()) args.add(w[i]);
        String a0 = args.isEmpty() ? "" : args.get(0).toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "/captura": core.telegram.sendShot(); return null;
            case "/estado": case "/temperatura": return core.statusText();
            case "/encender": return core.action("tv_on", new JSONObject()).optString("message");
            case "/apagar": return core.action("tv_off", new JSONObject()).optString("message");
            case "/twitch": return list(core, "twitch", args);
            case "/twitch_agregar": return edit(core, "twitch", args, true);
            case "/twitch_quitar": return edit(core, "twitch", args, false);
            case "/twitch_abrir": return open(core, "twitch", args);
            case "/kick": return list(core, "kick", args);
            case "/kick_agregar": return edit(core, "kick", args, true);
            case "/kick_quitar": return edit(core, "kick", args, false);
            case "/kick_abrir": return open(core, "kick", args);
            case "/auto": {
                if (a0.equals("on") || a0.equals("si") || a0.equals("sí")) { core.action("set", new JSONObject().put("auto_enabled", true)); return "🤖 Automático activado."; }
                if (a0.equals("off") || a0.equals("no")) { core.action("set", new JSONObject().put("auto_enabled", false)); return "🤖 Automático desactivado."; }
                if (a0.startsWith("reanud") || a0.equals("ya")) {
                    core.action("resume_auto", new JSONObject());
                    return core.pieza.enabled() && core.pieza.busy ? "🤖 El automático se reanuda cuando la tele quede libre." : "🤖 Automático reanudado.";
                }
                return "🤖 Automático: " + (core.store.cfg.optBoolean("auto_enabled") ? "activado" : "desactivado")
                        + (core.pieza.blocksAuto() ? " · en pausa (tele en uso)" : core.autoPaused() ? " · en pausa por uso manual" : "")
                        + "\nUsá /auto on, /auto off o /auto reanudar.";
            }
            case "/compartida": case "/pieza": {   // /pieza queda como atajo viejo
                if (a0.equals("on")) { core.action("set", new JSONObject().put("pieza_mode", true)); return "📺 Tele compartida activada: si alguien usa la tele, dejo la pantalla libre y pongo el automático en pausa."; }
                if (a0.equals("off")) { core.action("set", new JSONObject().put("pieza_mode", false)); return "📺 Tele compartida desactivada."; }
                if (a0.equals("auto")) { core.action("set", new JSONObject().put("pieza_resume", "auto")); return "📺 Cuando la tele quede libre, el automático se reanuda en un minuto."; }
                if (a0.startsWith("espera") || a0.equals("wait")) { core.action("set", new JSONObject().put("pieza_resume", "wait")); return "📺 Cuando la tele quede libre, el automático queda en pausa hasta que lo reanudes (/auto reanudar)."; }
                if (a0.equals("libre")) { core.action("pieza_free", new JSONObject()); return "📺 Marqué la tele como libre."; }
                return "📺 Tele compartida: " + core.pieza.stateText()
                        + "\nCuando la tele queda libre: " + ("wait".equals(core.store.cfg.optString("pieza_resume", "auto")) ? "el automático espera a que lo reanudes" : "el automático se reanuda en un minuto")
                        + "\nUsá /compartida on, off, auto, espera o libre.";
            }
            case "/reparto": {
                if (a0.equals("on")) { core.action("set", new JSONObject().put("share_streams", true)); return "🔀 Reparto activado: si otra tele ya muestra un directo, el automático elige el siguiente de la lista."; }
                if (a0.equals("off")) { core.action("set", new JSONObject().put("share_streams", false)); return "🔀 Reparto desactivado: el automático no mira qué muestran las otras teles."; }
                return "🔀 Reparto entre teles: " + core.peers.text() + "\nUsá /reparto on o /reparto off.";
            }
            case "/llave": return core.action("shizuku", new JSONObject()).optString("message");   // 3.2: Shizuku o ADB fijo
            case "/adb": {   // 2.26: la depuración inalámbrica queda cerrada; esto la abre un rato para mantenimiento
                if (a0.equals("cerrar") || a0.equals("0") || a0.equals("off")) { core.adbOpen(0); return "🔒 Depuración inalámbrica cerrada."; }
                int min = a0.matches("\\d{1,3}") ? Integer.parseInt(a0) : 60;
                core.adbOpen(min);
                return "🔓 Depuración inalámbrica abierta por " + Math.max(1, Math.min(240, min)) + " min (después se cierra sola). /adb cerrar para cerrarla antes.";
            }
            case "/navegador": {
                if (a0.equals("on")) { core.action("set", new JSONObject().put("twitch_web", true)); return "🌐 Twitch se abre en el navegador de Mochi, como en una computadora."; }
                if (a0.equals("off")) { core.action("set", new JSONObject().put("twitch_web", false)); return "🌐 Twitch vuelve a abrirse en la app de Twitch."; }
                if (a0.equals("celular") || a0.equals("escritorio")) { core.action("set", new JSONObject().put("twitch_web_mode", a0.equals("celular") ? "mobile" : "desktop")); return "🌐 Twitch en modo " + a0 + "."; }
                if (a0.equals("chat")) { core.action("set", new JSONObject().put("twitch_web_chat", true)); return "💬 Twitch con el chat al costado."; }
                if (a0.equals("sinchat")) { core.action("set", new JSONObject().put("twitch_web_chat", false)); return "📺 Twitch a pantalla completa, sin chat."; }
                if (a0.startsWith("ses")) { core.action("twitch_login", new JSONObject()); return "🔑 Abrí el inicio de sesión de Twitch en la tele. Complétalo con el touchpad de Mochi TV."; }
                boolean on = core.store.cfg.optBoolean("twitch_web");
                return "🌐 Navegador de Mochi para Twitch: " + (on ? "activado" : "desactivado")
                        + " · " + (core.device.twitchWebMobile() ? "celular" : "escritorio") + (core.store.cfg.optBoolean("twitch_web_chat") ? ", con chat" : ", sin chat")
                        + "\nUsá /navegador on|off|celular|escritorio|chat|sinchat.";
            }
            case "/memoria": {
                if (a0.equals("on")) { core.action("set", new JSONObject().put("memory_guard", true)); return "🧹 Guardián de memoria activado (máximo " + core.guard.max() + " apps en segundo plano)."; }
                if (a0.equals("off")) { core.action("set", new JSONObject().put("memory_guard", false)); return "🧹 Guardián de memoria desactivado."; }
                if (a0.matches("\\d{1,2}")) { core.action("set", new JSONObject().put("memory_guard_max", Integer.parseInt(a0))); return "🧹 Máximo " + core.guard.max() + " apps en segundo plano."; }
                if (a0.equals("cuidar") && args.size() > 1) {
                    JSONArray keep = core.store.cfg.optJSONArray("guard_keep");
                    JSONArray out = keep == null ? new JSONArray() : new JSONArray(keep.toString());
                    out.put(args.get(1));
                    core.action("set", new JSONObject().put("guard_keep", out));
                    return "🧹 " + args.get(1) + " no se cierra nunca.";
                }
                JSONObject sys = core.device.system();
                List<String[]> bg = core.guard.enabled() || Shell.ready() ? core.guard.background() : new ArrayList<>();
                StringBuilder sb = new StringBuilder("🧹 Guardián de memoria: " + (core.guard.enabled() ? "activado, máximo " + core.guard.max() : "desactivado")
                        + "\nRAM: " + sys.optLong("ram_used_mb") + " de " + sys.optLong("ram_total_mb") + " MB"
                        + "\nEn segundo plano (" + bg.size() + "):");
                for (String[] a : bg) sb.append("\n• ").append(a[0]);
                return sb.append("\nUsá /memoria on, /memoria off, /memoria 3 o /memoria cuidar <paquete>.").toString();
            }
            case "/cec": return "🔌 HDMI‑CEC (solo lectura)\n" + core.action("cec_info", new JSONObject()).optString("message");
            case "/start": case "/ayuda": case "/help": return help(core);
            default:
                return "Hola ✦ Soy Mochi Hija en " + core.label() + ". Escribe /ayuda para ver lo que entiendo.";
        }
    }

    private static String help(Core core) {
        return "📺 Mochi Hija " + Core.VERSION + " · " + core.label() + "\n"
                + "/estado · /captura · /encender · /apagar\n"
                + "/twitch — lista · /twitch_agregar canal · /twitch_quitar canal · /twitch_abrir canal\n"
                + "/kick — lista · /kick_agregar canal · /kick_quitar canal · /kick_abrir canal\n"
                + "/auto on|off|reanudar\n"
                + "/llave — qué llave usa la tele (Shizuku o ADB fijo)\n"
                + "/adb [minutos|cerrar] — abre la depuración inalámbrica un rato\n"
                + "/compartida on|off|auto|espera|libre\n"
                + "/reparto on|off — no repetir el directo de otra tele\n"
                + "/memoria on|off|3|cuidar paquete\n"
                + "/navegador on|off|celular|escritorio|chat|sinchat — Twitch en el navegador de Mochi\n"
                + "/cec — diagnóstico de la tele\n"
                + "La lista va por prioridad: el primero que esté en vivo gana. Twitch va antes que Kick. "
                + "Si otra tele ya muestra ese directo, sigo con el siguiente.";
    }

    private static String[] current(Core core, String pf) { return pf.equals("kick") ? core.store.kickChannels() : core.store.channels(); }

    private static String list(Core core, String pf, List<String> args) throws Exception {
        if (!args.isEmpty()) return edit(core, pf, args, true);   // «/kick canal» = agregar
        String[] chans = current(core, pf);
        String name = pf.equals("kick") ? "Kick" : "Twitch";
        if (chans.length == 0) return "Tu lista de " + name + " está vacía. Agrega con /" + pf + "_agregar canal";
        Map<String, JSONObject> info = null;
        String err = "";
        try {
            info = pf.equals("kick") ? core.kick.info(java.util.Arrays.asList(chans), false) : core.twitch.info(java.util.Arrays.asList(chans), false);
        } catch (Exception e) { err = "\n⚠️ No pude ver quién está en vivo: " + e.getMessage(); }
        StringBuilder sb = new StringBuilder((pf.equals("kick") ? "🟢" : "🟣") + " Lista de " + name + " (por prioridad):");
        for (int i = 0; i < chans.length; i++) {
            JSONObject e = info == null ? null : info.get(chans[i].toLowerCase());
            boolean live = e != null && e.optBoolean("live");
            sb.append("\n").append(i + 1).append(". ").append(chans[i]).append(live ? " — 🔴 en vivo (" + e.optInt("viewers") + ")" + (e.optString("game").isEmpty() ? "" : " · " + e.optString("game")) : "");
        }
        if (pf.equals("kick") && !core.kick.hasKeys()) sb.append("\nℹ️ Sin claves de desarrollador de Kick (kick_client_id/secret): uso la página de Kick, que a veces bloquea.");
        if (pf.equals("kick") && !core.device.installed(core.device.kickPkg())) sb.append("\n⚠️ La app de Kick no está instalada en la tele.");
        return sb.append(err).toString();
    }

    private static String edit(Core core, String pf, List<String> args, boolean add) throws Exception {
        if (args.isEmpty()) return "Decime el canal: /" + pf + (add ? "_agregar" : "_quitar") + " nombre";
        List<String> list = new ArrayList<>(java.util.Arrays.asList(current(core, pf)));
        List<String> changed = new ArrayList<>();
        for (String raw : args) {
            String c = raw.replace("@", "").replaceAll("(?i)^https?://(www\\.)?(kick\\.com|twitch\\.tv)/", "").replaceAll("[/?#].*$", "");
            if (c.isEmpty()) continue;
            int idx = -1;
            for (int i = 0; i < list.size(); i++) if (list.get(i).equalsIgnoreCase(c)) idx = i;
            if (add && idx < 0) { list.add(c); changed.add(c); }
            if (!add && idx >= 0) { changed.add(list.remove(idx)); }
        }
        if (changed.isEmpty()) return add ? "Ya estaban en la lista." : "No estaban en la lista.";
        core.action("set", new JSONObject().put(pf.equals("kick") ? "kick_channels" : "channels", new JSONArray(list)));
        return (add ? "✅ Agregué " : "🗑 Quité ") + String.join(", ", changed) + ". La lista de " + (pf.equals("kick") ? "Kick" : "Twitch")
                + " queda: " + (list.isEmpty() ? "vacía" : String.join(", ", current(core, pf)));
    }

    private static String open(Core core, String pf, List<String> args) throws Exception {
        if (args.isEmpty()) return "Decime el canal: /" + pf + "_abrir nombre";
        String c = args.get(0).replace("@", "");
        return core.action(pf.equals("kick") ? "open_kick" : "open", new JSONObject().put("channel", c)).optString("message");
    }
}
