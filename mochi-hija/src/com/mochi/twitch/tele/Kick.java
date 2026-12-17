package com.mochi.twitch.tele;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Kick: quién está en vivo de la lista de Kick (igual que Twitch, pero aparte).
 *
 * Camino principal: la API oficial (api.kick.com/public/v1) con una «app» de desarrollador de Kick
 * (kick_client_id / kick_client_secret, cargadas como las de Twitch). Sin esas claves se prueba la API
 * de la página (kick.com/api/v2), que no es oficial y a veces Cloudflare la bloquea.
 */
final class Kick {
    /** Nombres de canal de Kick: letras, números, guion y guion bajo. */
    static final Pattern CHANNEL = Pattern.compile("[A-Za-z0-9_-]{2,40}");
    private final Store store;
    private String token;
    private long tokenExpires;
    private final Map<String, JSONObject> infoCache = new HashMap<>();
    private long infoAt;
    /** user_id → [nombre, foto]: cambia poco, se guarda 6 h. */
    private final Map<Long, String[]> users = new HashMap<>();
    private long usersAt;
    volatile String lastError = "";

    Kick(Store store) { this.store = store; }

    boolean hasKeys() { return store.secret("kick_client_id").length() > 5 && store.secret("kick_client_secret").length() > 5; }

    private synchronized String token() throws Exception {
        if (token == null || System.currentTimeMillis() > tokenExpires - 60_000) {
            JSONObject j = Net.json("POST", "https://id.kick.com/oauth/token", null,
                    Net.form("grant_type", "client_credentials", "client_id", store.secret("kick_client_id"),
                            "client_secret", store.secret("kick_client_secret")).getBytes("UTF-8"),
                    "application/x-www-form-urlencoded", 20000);
            token = j.getString("access_token");
            tokenExpires = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000;
        }
        return token;
    }

    private JSONObject api(String path, String query) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            Map<String, String> h = new HashMap<>();
            h.put("Authorization", "Bearer " + token());
            h.put("Accept", "application/json");
            try {
                return Net.json("GET", "https://api.kick.com/public/v1/" + path + "?" + query, h, null, null, 20000);
            } catch (Net.HttpError e) {
                if (e.code != 401 || attempt == 1) throw e;
                synchronized (this) { token = null; }
            }
        }
        throw new Exception("Kick no respondió");
    }

    /** slug → {name, avatar, live, game, viewers, started_at, title}. Caché de 3 minutos, como Twitch. */
    synchronized Map<String, JSONObject> info(List<String> slugs, boolean fresh) throws Exception {
        boolean missing = false;
        for (String n : slugs) if (!infoCache.containsKey(n.toLowerCase())) missing = true;
        if (!fresh && !missing && System.currentTimeMillis() - infoAt < 180_000) return infoCache;
        if (slugs.isEmpty()) return infoCache;
        Map<String, JSONObject> out;
        try {
            out = hasKeys() ? official(slugs) : web(slugs);
            lastError = "";
        } catch (Exception e) {
            lastError = (hasKeys() ? "API de Kick: " : "Kick sin claves de desarrollador: ") + e.getMessage();
            throw e;
        }
        infoCache.clear();
        infoCache.putAll(out);
        infoAt = System.currentTimeMillis();
        return infoCache;
    }

    private Map<String, JSONObject> official(List<String> slugs) throws Exception {
        StringBuilder q = new StringBuilder();
        for (String s : slugs) {
            if (!CHANNEL.matcher(s).matches()) continue;
            if (q.length() > 0) q.append('&');
            q.append("slug=").append(java.net.URLEncoder.encode(s.toLowerCase(), "UTF-8"));
        }
        Map<String, JSONObject> out = new HashMap<>();
        JSONArray data = api("channels", q.toString()).optJSONArray("data");
        StringBuilder ids = new StringBuilder();
        boolean oldUsers = System.currentTimeMillis() - usersAt > 6 * 3600_000L;
        for (int i = 0; data != null && i < data.length(); i++) {
            JSONObject c = data.getJSONObject(i);
            long uid = c.optLong("broadcaster_user_id");
            if (uid > 0 && (oldUsers || !users.containsKey(uid))) { if (ids.length() > 0) ids.append('&'); ids.append("id=").append(uid); }
        }
        if (ids.length() > 0) {
            try {
                JSONArray u = api("users", ids.toString()).optJSONArray("data");
                for (int i = 0; u != null && i < u.length(); i++) {
                    JSONObject x = u.getJSONObject(i);
                    users.put(x.optLong("user_id"), new String[]{x.optString("name"), x.optString("profile_picture")});
                }
                usersAt = System.currentTimeMillis();
            } catch (Exception e) { Log.w("KICK", "fotos: " + e.getMessage()); }
        }
        for (int i = 0; data != null && i < data.length(); i++) {
            JSONObject c = data.getJSONObject(i);
            String slug = c.optString("slug").toLowerCase();
            JSONObject st = c.optJSONObject("stream");
            String[] u = users.get(c.optLong("broadcaster_user_id"));
            boolean live = st != null && st.optBoolean("is_live");
            JSONObject cat = c.optJSONObject("category");
            JSONObject e = new JSONObject().put("name", u == null || u[0].isEmpty() ? slug : u[0])
                    .put("avatar", u == null ? "" : u[1]).put("live", live);
            if (live) {
                e.put("viewers", st.optInt("viewer_count")).put("started_at", st.optString("start_time"))
                        .put("game", cat == null ? "" : cat.optString("name")).put("title", cut(c.optString("stream_title"), 120));
            }
            out.put(slug, e);
        }
        return out;
    }

    /** Respaldo sin claves: la API de la página, canal por canal (pocas: la lista es corta). */
    private Map<String, JSONObject> web(List<String> slugs) throws Exception {
        Map<String, JSONObject> out = new HashMap<>();
        Exception last = null;
        for (String s : slugs) {
            if (!CHANNEL.matcher(s).matches()) continue;
            Map<String, String> h = new HashMap<>();
            h.put("Accept", "application/json");
            h.put("User-Agent", "Mozilla/5.0 (Linux; Android 14) MochiHija");
            try {
                JSONObject c = Net.json("GET", "https://kick.com/api/v2/channels/" + s.toLowerCase(), h, null, null, 15000);
                JSONObject ls = c.optJSONObject("livestream");
                JSONObject user = c.optJSONObject("user");
                boolean live = ls != null && ls.optBoolean("is_live", true);
                JSONObject e = new JSONObject().put("name", user == null ? s : user.optString("username", s))
                        .put("avatar", user == null ? "" : user.optString("profile_pic")).put("live", live);
                if (live) {
                    JSONArray cats = ls.optJSONArray("categories");
                    e.put("viewers", ls.optInt("viewer_count")).put("started_at", ls.optString("start_time", ls.optString("created_at")))
                            .put("game", cats != null && cats.length() > 0 ? cats.getJSONObject(0).optString("name") : "")
                            .put("title", cut(ls.optString("session_title"), 120));
                }
                out.put(s.toLowerCase(), e);
            } catch (Exception e) { last = e; }
        }
        if (out.isEmpty() && last != null) throw new Exception(last instanceof Net.HttpError ? "HTTP " + ((Net.HttpError) last).code : last.getMessage());
        return out;
    }

    /** Miniatura del directo según la API oficial (respaldo de la captura con Kick). */
    String thumbnailUrl(String slug) throws Exception {
        org.json.JSONArray data = api("channels", "slug=" + java.net.URLEncoder.encode(slug.toLowerCase(), "UTF-8")).optJSONArray("data");
        JSONObject st = data == null || data.length() == 0 ? null : data.getJSONObject(0).optJSONObject("stream");
        String u = st == null ? "" : st.optString("thumbnail");
        return u.startsWith("https://") ? u : null;
    }

    private static String cut(String s, int n) { return s.length() > n ? s.substring(0, n) : s; }
}
