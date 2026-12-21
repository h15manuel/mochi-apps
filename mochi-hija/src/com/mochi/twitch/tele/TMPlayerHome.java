package com.mochi.twitch.tele;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 3.7: TMPlayer por comandos (docs/PUENTE-APPS.md). TMPlayer (github.com/dracu-lah/TMPlayer) publica en la pantalla
 * de inicio de la tele su fila «Seguir viendo» (Watch Next) y su canal «Recién agregados» (preview programs). Cada
 * tarjeta trae el título del video, el nombre del chat, cuándo se vio y la orden para reproducirlo directo:
 * action com.tmplayer.action.PLAY_FROM_HOME con wn_chat, wn_message y wn_file (MainActivity está exportada y la
 * acepta, respetando el bloqueo de la app y el infantil de TMPlayer).
 *
 * La Hija lee esas tarjetas con «content query» (núcleo, permisos de shell) y solo reproduce una que esté en la
 * lista que acaba de leer: Claude no puede inventar chats ni mensajes.
 */
final class TMPlayerHome {
    static final String PKG = "com.tmplayer";
    private static final String PLAY = "com.tmplayer.action.PLAY_FROM_HOME";
    private static final Pattern CHAT = Pattern.compile("l\\.wn_chat=(-?\\d{1,20})");
    private static final Pattern MSG = Pattern.compile("l\\.wn_message=(\\d{1,20})");
    private static final Pattern FILE = Pattern.compile("i\\.wn_file=(\\d{1,10})");
    private static final Pattern TITLE = Pattern.compile("S\\.wn_title=([^;]*)");
    private static final Pattern CHAT_TITLE = Pattern.compile("S\\.wn_chat_title=([^;]*)");
    private static final Pattern ENGAGE = Pattern.compile("last_engagement_time_utc_millis=(\\d{1,15})");

    private TMPlayerHome() { }

    /** Tarjetas de TMPlayer: primero «Seguir viendo» (la más reciente primero), después «Recién agregados». */
    static JSONArray list() throws Exception {
        List<JSONObject> seguir = read("watch_next_program", "seguir");
        seguir.sort((x, y) -> Long.compare(y.optLong("visto"), x.optLong("visto")));
        List<JSONObject> nuevos = read("preview_program", "nuevo");
        JSONArray out = new JSONArray();
        java.util.Set<String> vistos = new java.util.HashSet<>();
        for (JSONObject o : seguir) if (out.length() < 30 && vistos.add(o.getString("id"))) out.put(o);
        for (JSONObject o : nuevos) if (out.length() < 40 && vistos.add(o.getString("id"))) out.put(o);
        return out;
    }

    private static List<JSONObject> read(String table, String kind) throws Exception {
        Shell.Result r = Shell.run("content query --uri content://android.media.tv/" + table
                + " --projection intent_uri:last_engagement_time_utc_millis"
                + " --where \"package_name='" + PKG + "'\"", 15);
        String txt = r.text();
        if (txt.contains("SecurityException") || txt.contains("Permission Denial"))
            throw new IllegalStateException("La tele no deja leer las tarjetas de TMPlayer de la pantalla de inicio");
        List<JSONObject> out = new ArrayList<>();
        for (String line : txt.split("\n")) {
            if (!line.startsWith("Row:") || !line.contains(PLAY)) continue;   // solo las que reproducen un video
            Matcher c = CHAT.matcher(line), m = MSG.matcher(line), f = FILE.matcher(line);
            if (!c.find() || !m.find() || !f.find()) continue;
            String id = c.group(1) + ":" + m.group(1) + ":" + f.group(1);
            Matcher e = ENGAGE.matcher(line);
            out.add(new JSONObject().put("id", id).put("tipo", kind)
                    .put("titulo", texto(TITLE, line)).put("chat", texto(CHAT_TITLE, line))
                    .put("visto", e.find() ? Long.parseLong(e.group(1)) : 0));
            if (out.size() >= 200) break;   // tope de memoria; se ordena y se recorta después
        }
        return out;
    }

    private static String texto(Pattern p, String line) {
        Matcher m = p.matcher(line);
        if (!m.find()) return "";
        String s;
        try { s = URLDecoder.decode(m.group(1).replace("+", "%2B"), "UTF-8"); } catch (Exception ex) { s = m.group(1); }
        s = s.replaceAll("[\\p{Cntrl}]", " ").trim();
        return s.length() > 120 ? s.substring(0, 120) : s;
    }

    /** Reproduce una tarjeta de la lista recién leída (por su id). */
    static String play(String id) throws Exception {
        if (!id.matches("-?\\d{1,18}:\\d{1,18}:\\d{1,9}")) throw new IllegalArgumentException("Id de video inválido");
        JSONObject elegido = null;
        JSONArray all = list();
        for (int i = 0; i < all.length(); i++) if (all.getJSONObject(i).getString("id").equals(id)) elegido = all.getJSONObject(i);
        if (elegido == null) throw new IllegalArgumentException("Ese video ya no está en «Seguir viendo» ni en «Recién agregados» de TMPlayer");
        String[] p = id.split(":");
        Shell.Result r = Shell.run("am start -a " + PLAY + " -n " + PKG + "/.MainActivity"
                + " --el wn_chat " + Long.parseLong(p[0]) + " --el wn_message " + Long.parseLong(p[1])
                + " --ei wn_file " + Integer.parseInt(p[2])
                + " --es wn_title " + Shell.q(elegido.optString("titulo"))
                + " --es wn_chat_title " + Shell.q(elegido.optString("chat")), 15);
        if (!r.ok() || r.text().matches("(?s).*(^|\\n)Error.*")) throw new IllegalStateException("Android no aceptó abrir el video en TMPlayer");
        return elegido.optString("chat");
    }

    /** Abre TMPlayer en su fila «Seguir viendo» (respaldo si la tele no deja leer las tarjetas). */
    static void openContinue() {
        Shell.Result r = Shell.run("am start -n " + PKG + "/.MainActivity --es com.tmplayer.extra.OPEN continue", 15);
        if (!r.ok() || r.text().matches("(?s).*(^|\\n)Error.*")) throw new IllegalStateException("Android no aceptó abrir TMPlayer");
    }
}
