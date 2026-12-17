package com.mochi.twitch.tele;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** API Helix de Twitch con token de aplicación (client credentials). */
final class Twitch {
    static final Pattern CHANNEL = Pattern.compile("[A-Za-z0-9_]{1,25}");
    private final Store store;
    private String token;
    private long tokenExpires;
    private final Map<String, JSONObject> infoCache = new HashMap<>();
    private long infoAt;

    Twitch(Store store) { this.store = store; }

    private synchronized String token() throws Exception {
        if (token == null || System.currentTimeMillis() > tokenExpires - 60_000) {
            JSONObject j = Net.json("POST", "https://id.twitch.tv/oauth2/token", null,
                    Net.form("client_id", store.secret("twitch_client_id"), "client_secret", store.secret("twitch_client_secret"),
                            "grant_type", "client_credentials").getBytes("UTF-8"), "application/x-www-form-urlencoded", 20000);
            token = j.getString("access_token");
            tokenExpires = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000;
        }
        return token;
    }

    JSONObject helix(String path, String query) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            Map<String, String> h = new HashMap<>();
            h.put("Client-ID", store.secret("twitch_client_id"));
            h.put("Authorization", "Bearer " + token());
            try {
                return Net.json("GET", "https://api.twitch.tv/helix/" + path + "?" + query, h, null, null, 20000);
            } catch (Net.HttpError e) {
                if (e.code != 401 || attempt == 1) throw e;
                synchronized (this) { token = null; }
            }
        }
        throw new Exception("Twitch no respondió");
    }

    private static String logins(String key, List<String> names) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (String n : names) {
            if (!CHANNEL.matcher(n).matches()) continue;
            if (sb.length() > 0) sb.append('&');
            sb.append(key).append('=').append(java.net.URLEncoder.encode(n.toLowerCase(), "UTF-8"));
        }
        return sb.toString();
    }

    /** login → {name, avatar, live, game, viewers, title}. Caché de 3 minutos. */
    synchronized Map<String, JSONObject> info(List<String> names, boolean fresh) throws Exception {
        boolean missing = false;
        for (String n : names) if (!infoCache.containsKey(n.toLowerCase())) missing = true;
        if (!fresh && !missing && System.currentTimeMillis() - infoAt < 180_000) return infoCache;
        if (names.isEmpty()) return infoCache;
        Map<String, JSONObject> out = new HashMap<>();
        JSONArray users = helix("users", logins("login", names)).optJSONArray("data");
        for (int i = 0; users != null && i < users.length(); i++) {
            JSONObject u = users.getJSONObject(i);
            JSONObject e = new JSONObject();
            e.put("name", u.optString("display_name", u.optString("login")));
            e.put("avatar", u.optString("profile_image_url"));
            e.put("live", false);
            out.put(u.getString("login").toLowerCase(), e);
        }
        JSONArray streams = helix("streams", logins("user_login", names)).optJSONArray("data");
        for (int i = 0; streams != null && i < streams.length(); i++) {
            JSONObject s = streams.getJSONObject(i);
            String login = s.getString("user_login").toLowerCase();
            JSONObject e = out.containsKey(login) ? out.get(login) : new JSONObject().put("name", s.optString("user_name", login)).put("avatar", "");
            e.put("live", true);
            e.put("game", s.optString("game_name"));
            e.put("viewers", s.optInt("viewer_count"));
            e.put("started_at", s.optString("started_at"));
            e.put("title", s.optString("title").length() > 120 ? s.optString("title").substring(0, 120) : s.optString("title"));
            out.put(login, e);
        }
        infoCache.clear();
        infoCache.putAll(out);
        infoAt = System.currentTimeMillis();
        return infoCache;
    }

    JSONArray search(String q) throws Exception {
        JSONArray data = helix("search/channels", Net.form("query", q, "first", "8")).optJSONArray("data");
        JSONArray out = new JSONArray();
        for (int i = 0; data != null && i < data.length(); i++) {
            JSONObject c = data.getJSONObject(i);
            String login = c.optString("broadcaster_login");
            if (!CHANNEL.matcher(login).matches()) continue;
            out.put(new JSONObject().put("login", login).put("name", c.optString("display_name", login)).put("live", c.optBoolean("is_live")));
        }
        return out;
    }

    static List<String> list(String... names) {
        List<String> l = new ArrayList<>();
        for (String n : names) if (n != null && !n.isEmpty()) l.add(n);
        return l;
    }
}
