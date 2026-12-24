package com.mochi.twitch.tele;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Reparto de directos entre teles (proto 9, ajuste `share_streams`, encendido por defecto).
 *
 * Cada Hija anuncia en el canal del buzón qué directo muestra (aviso `watching`, y `showing` dentro del pulso cada
 * 10 min). Las otras Hijas que leen el mismo canal lo anotan y su automático salta ese canal: si el Chromecast está
 * con el n.º 1 de la lista, la TV-Box toma el n.º 2 en vivo, y así. Sin servidor ni Mamá: funciona solo.
 *
 * Si dos teles quieren el mismo canal, se lo queda: la que lo abrió a mano; si no, la que lo abrió primero; si empatan,
 * la de id menor. La otra pasa al siguiente en vivo de su lista.
 *
 * Seguridad: los avisos de otra tele vienen firmados con SU clave, que esta Hija no tiene, así que no se pueden verificar.
 * Por eso solo se leen tres datos con forma validada (plataforma, canal, hora) y lo único que pueden hacer es que el
 * automático de esta tele salte un canal. Nunca abren, cierran ni cambian nada. Solo llegan mensajes del canal privado,
 * donde únicamente publican tus bots administradores.
 */
final class Peers {
    /** Un anuncio vale 25 min si no se renueva (el pulso lo renueva cada 10). */
    private static final long TTL_MS = 25 * 60_000L;

    private static final class Claim {
        String pf, ch, name;
        long since;          // segundos Unix desde que esa tele muestra el canal
        boolean manual;
        long at;             // cuándo llegó (ms)
    }

    private final Core core;
    private final Map<String, Claim> others = new HashMap<>();

    Peers(Core core) { this.core = core; }

    boolean enabled() { return core.store.cfg.optBoolean("share_streams", true); }

    // ── lo que muestra esta tele ────────────────────────────────────────────
    /** Anota (y anuncia si cambió) lo que muestra esta tele. pf «twitch»/«kick»; ch vacío = nada. */
    void setMine(String pf, String ch, boolean manual) {
        String c = ch == null ? "" : ch.toLowerCase();
        String key = c.isEmpty() ? "" : pf + ":" + c;
        JSONObject cur = core.store.st.optJSONObject("showing");
        String was = cur == null || cur.optString("ch").isEmpty() ? "" : cur.optString("pf") + ":" + cur.optString("ch");
        if (was.equals(key) && (key.isEmpty() || cur.optBoolean("manual") == manual)) return;
        JSONObject mine = new JSONObject();
        try {
            if (!c.isEmpty()) mine.put("pf", pf).put("ch", c).put("since", System.currentTimeMillis() / 1000).put("manual", manual);
        } catch (Exception ignored) { }
        core.store.setState("showing", mine);
        // se anuncia siempre (aunque el reparto esté apagado en esta tele, las otras pueden evitar este canal)
        try { core.buzon.event("watching", showing().put("name", core.label()), 30 * 60_000L); } catch (Exception ignored) { }
    }

    void clearMine() { setMine("", "", false); }

    /**
     * Al arrancar: lo que mostraban las otras teles no se guarda, así que se les pide que lo repitan (`hello`).
     * Sin esto, tras un reinicio esta tele podía abrir el mismo directo que otra hasta el próximo pulso (10 min).
     */
    void hello() {
        try {
            Core.sleep(8000);   // que el buzón de Telegram ya esté escuchando
            core.buzon.event("watching", showing().put("name", core.label()).put("hello", true), 5 * 60_000L);
        } catch (Exception ignored) { }
    }

    private volatile long lastEcho;

    /** Lo que muestra esta tele, para el aviso y el pulso: {pf, ch, since, manual} o {} si nada. */
    JSONObject showing() {
        JSONObject s = core.store.st.optJSONObject("showing");
        try { return s == null ? new JSONObject() : new JSONObject(s.toString()); } catch (Exception e) { return new JSONObject(); }
    }

    // ── lo que muestran las otras ───────────────────────────────────────────
    /** Por Casa el conector ya dice de qué tele es y lo manda limpio; aquí se revisa igual que lo de Telegram. */
    void deCasa(String de, JSONObject p) {
        try { if (p != null) onEvent(new JSONObject().put("v", "").put("from", de).put("ev", "watching").put("p", p).toString()); } catch (Exception ignored) { }
    }

    /** Llega cualquier aviso del canal ({"e": …}); solo se miran `watching` y `pulse` de otra tele. */
    void onEvent(String text) {
        try {
            JSONObject outer = new JSONObject(text);
            // proto 13: aviso cifrado {"v", "s", "from", "ev", "p"}: lo de otra tele solo se lee de «p» (sin su clave)
            JSONObject inner = outer.has("v") ? new JSONObject().put("from", outer.optString("from")).put("ev", outer.optString("ev"))
                    .put("d", outer.optJSONObject("p") == null ? JSONObject.NULL : outer.optJSONObject("p"))
                    : new JSONObject(outer.getString("e"));
            String from = inner.optString("from"), ev = inner.optString("ev");
            if (!from.matches("[A-Za-z0-9_-]{4,40}") || from.equals(core.deviceId())) return;
            JSONObject d = inner.optJSONObject("d");
            if (d == null) return;
            if (ev.equals("pulse")) {
                if (!d.has("showing")) return;
                d = d.optJSONObject("showing");
                if (d == null) return;
            } else if (!ev.equals("watching")) return;
            String pf = d.optString("pf"), ch = d.optString("ch").toLowerCase();
            // otra tele recién arrancó y pregunta: se le repite lo que muestra esta (como mucho una vez cada 20 s)
            if (d.optBoolean("hello") && System.currentTimeMillis() - lastEcho > 20_000 && !showing().optString("ch").isEmpty()) {
                lastEcho = System.currentTimeMillis();
                try { core.buzon.event("watching", showing().put("name", core.label()), 30 * 60_000L); } catch (Exception ignored) { }
            }
            boolean changed;
            synchronized (others) {
                Claim old = others.get(from);
                if (ch.isEmpty()) {
                    changed = others.remove(from) != null;
                } else {
                    if (!(pf.equals("twitch") || pf.equals("kick")) || !ch.matches("[a-z0-9_-]{2,40}")) return;
                    Claim c = new Claim();
                    c.pf = pf; c.ch = ch; c.manual = d.optBoolean("manual");
                    c.since = Math.max(0, Math.min(d.optLong("since"), System.currentTimeMillis() / 1000 + 60));
                    String n = d.optString("name").replaceAll("[\\p{Cntrl}]", "").trim();
                    c.name = n.length() > 40 ? n.substring(0, 40) : n;
                    c.at = System.currentTimeMillis();
                    changed = old == null || !old.pf.equals(pf) || !old.ch.equals(ch);
                    others.put(from, c);
                }
            }
            if (changed) {
                Log.i("REPARTO", ch.isEmpty() ? "Otra tele dejó de mostrar su directo" : "Otra tele muestra " + ch + (pf.equals("kick") ? " (Kick)" : ""));
                core.wakeUp();   // el automático vuelve a mirar ya (puede tener que ceder o tomar el que quedó libre)
            }
        } catch (Exception ignored) { }
    }

    /**
     * ¿Otra tele tiene este canal y le gana a esta? Si esta tele no lo muestra, cualquier anuncio vigente gana.
     * Si esta tele también lo muestra: gana la manual; si no, la que lo abrió antes; si empatan, el id menor.
     */
    boolean takenByOther(String pf, String ch) {
        if (!enabled() || ch == null || ch.isEmpty()) return false;
        String c = ch.toLowerCase();
        JSONObject mine = core.store.st.optJSONObject("showing");
        boolean minePf = mine != null && pf.equals(mine.optString("pf")) && c.equals(mine.optString("ch"));
        long now = System.currentTimeMillis();
        synchronized (others) {
            for (Map.Entry<String, Claim> e : others.entrySet()) {
                Claim o = e.getValue();
                if (now - o.at > TTL_MS || !o.pf.equals(pf) || !o.ch.equals(c)) continue;
                if (!minePf) return true;
                boolean myManual = mine.optBoolean("manual");
                if (o.manual != myManual) { if (o.manual) return true; continue; }
                long mySince = mine.optLong("since");
                if (o.since < mySince) return true;
                if (o.since == mySince && e.getKey().compareTo(core.deviceId()) < 0) return true;
            }
        }
        return false;
    }

    /** Para `state`: si el reparto está encendido y qué muestran las otras teles. */
    JSONObject json() throws Exception {
        JSONArray list = new JSONArray();
        long now = System.currentTimeMillis();
        synchronized (others) {
            for (Map.Entry<String, Claim> e : others.entrySet()) {
                Claim o = e.getValue();
                if (now - o.at > TTL_MS) continue;
                list.put(new JSONObject().put("id", e.getKey()).put("name", o.name).put("pf", o.pf).put("ch", o.ch).put("manual", o.manual));
            }
        }
        return new JSONObject().put("enabled", enabled()).put("mine", showing()).put("others", list);
    }

    String text() {
        if (!enabled()) return "desactivado";
        StringBuilder sb = new StringBuilder();
        long now = System.currentTimeMillis();
        synchronized (others) {
            for (Claim o : others.values()) {
                if (now - o.at > TTL_MS) continue;
                sb.append(sb.length() == 0 ? "" : ", ").append(o.name.isEmpty() ? "otra tele" : o.name).append(": ").append(o.ch)
                        .append(o.pf.equals("kick") ? " (Kick)" : "");
            }
        }
        return sb.length() == 0 ? "activado · ninguna otra tele con un directo" : "activado · " + sb;
    }
}
