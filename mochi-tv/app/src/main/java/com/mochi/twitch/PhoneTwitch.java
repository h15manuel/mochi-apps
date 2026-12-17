package com.mochi.twitch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/** Twitch desde el teléfono: buscar canales, foto de perfil y detalles, sin molestar a la tele. */
final class PhoneTwitch {
    private final Transport t;
    private String token;
    private long expires;

    PhoneTwitch(Transport t) { this.t = t; }

    boolean configured() { return t.pref("twitch_id").length() > 5 && t.pref("twitch_secret").length() > 5; }

    private synchronized String token() throws Exception {
        if (token == null || System.currentTimeMillis() > expires - 60_000) {
            String body = "client_id=" + enc(t.pref("twitch_id")) + "&client_secret=" + enc(t.pref("twitch_secret")) + "&grant_type=client_credentials";
            JSONObject j = new JSONObject(new String(http("POST", "https://id.twitch.tv/oauth2/token", body, false), "UTF-8"));
            token = j.getString("access_token");
            expires = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000;
        }
        return token;
    }

    private byte[] http(String method, String url, String body, boolean auth) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestMethod(method);
        if (auth) {
            c.setRequestProperty("Client-ID", t.pref("twitch_id"));
            c.setRequestProperty("Authorization", "Bearer " + token());
        }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
        }
        int code = c.getResponseCode();
        byte[] data = Transport.readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
        c.disconnect();
        if (code == 401 && auth) { synchronized (this) { token = null; } }
        if (code >= 400) throw new Exception("Twitch respondió " + code);
        return data;
    }

    private JSONObject helix(String path) throws Exception {
        return new JSONObject(new String(http("GET", "https://api.twitch.tv/helix/" + path, null, true), "UTF-8"));
    }

    static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

    JSONArray search(String q) throws Exception {
        JSONArray data = helix("search/channels?first=10&query=" + enc(q)).optJSONArray("data");
        JSONArray out = new JSONArray();
        for (int i = 0; data != null && i < data.length(); i++) {
            JSONObject c = data.getJSONObject(i);
            String login = c.optString("broadcaster_login");
            if (!login.matches("[A-Za-z0-9_]{1,25}")) continue;
            out.put(new JSONObject().put("login", login).put("name", c.optString("display_name", login)).put("live", c.optBoolean("is_live"))
                    .put("avatar", c.optString("thumbnail_url")).put("game", c.optString("game_name")).put("title", c.optString("title")));
        }
        return out;
    }

    /** Foto de perfil, nombre y (si está en vivo) juego y espectadores. */
    JSONObject channel(String login) throws Exception {
        JSONObject out = new JSONObject().put("login", login).put("name", login);
        JSONArray u = helix("users?login=" + enc(login.toLowerCase())).optJSONArray("data");
        if (u != null && u.length() > 0) {
            out.put("name", u.getJSONObject(0).optString("display_name", login));
            out.put("avatar", u.getJSONObject(0).optString("profile_image_url"));
            out.put("about", u.getJSONObject(0).optString("description"));
        }
        JSONArray s = helix("streams?user_login=" + enc(login.toLowerCase())).optJSONArray("data");
        if (s != null && s.length() > 0) {
            JSONObject st = s.getJSONObject(0);
            out.put("live", true).put("game", st.optString("game_name")).put("viewers", st.optInt("viewer_count")).put("title", st.optString("title"))
                    .put("preview", st.optString("thumbnail_url").replace("{width}", "640").replace("{height}", "360"));
        } else out.put("live", false);
        return out;
    }

    static byte[] image(String url) {
        if (url == null || !url.startsWith("https://static-cdn.jtvnw.net/")) return null;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            byte[] d = Transport.readAll(c.getInputStream());
            c.disconnect();
            return d;
        } catch (Exception e) {
            return null;
        }
    }

    // ── tu cuenta de Twitch (para «canales que sigo»), con código en twitch.tv/activate ──
    private static final String SCOPES = "user:read:follows";

    JSONObject loginStart() throws Exception {
        String body = "client_id=" + enc(t.pref("twitch_id")) + "&scopes=" + enc(SCOPES);
        JSONObject j = new JSONObject(new String(http("POST", "https://id.twitch.tv/oauth2/device", body, false), "UTF-8"));
        t.setPref("tw_device_code", j.getString("device_code"));
        return new JSONObject().put("code", j.getString("user_code")).put("url", j.getString("verification_uri"));
    }

    /** true cuando ya autorizaste en Twitch. */
    boolean loginPoll() throws Exception {
        String body = "client_id=" + enc(t.pref("twitch_id")) + "&client_secret=" + enc(t.pref("twitch_secret")) + "&scopes=" + enc(SCOPES)
                + "&device_code=" + enc(t.pref("tw_device_code")) + "&grant_type=" + enc("urn:ietf:params:oauth:grant-type:device_code");
        try {
            JSONObject j = new JSONObject(new String(http("POST", "https://id.twitch.tv/oauth2/token", body, false), "UTF-8"));
            t.setPref("tw_user_token", j.getString("access_token"));
            t.setPref("tw_refresh", j.optString("refresh_token"));
            t.setPref("tw_user_expires", String.valueOf(System.currentTimeMillis() / 1000 + j.optLong("expires_in", 3600)));
            JSONObject me = userGet("users");
            t.setPref("tw_user_id", me.getJSONArray("data").getJSONObject(0).getString("id"));
            t.setPref("tw_user_name", me.getJSONArray("data").getJSONObject(0).optString("display_name"));
            return true;
        } catch (Exception e) {
            return false;   // todavía pendiente
        }
    }

    boolean userConnected() { return !t.pref("tw_user_token").isEmpty() && !t.pref("tw_user_id").isEmpty(); }

    private String userToken() throws Exception {
        long exp = 0;
        try { exp = Long.parseLong(t.pref("tw_user_expires")); } catch (Exception ignored) { }
        if (System.currentTimeMillis() / 1000 > exp - 300 && !t.pref("tw_refresh").isEmpty()) {
            String body = "client_id=" + enc(t.pref("twitch_id")) + "&client_secret=" + enc(t.pref("twitch_secret"))
                    + "&grant_type=refresh_token&refresh_token=" + enc(t.pref("tw_refresh"));
            JSONObject j = new JSONObject(new String(http("POST", "https://id.twitch.tv/oauth2/token", body, false), "UTF-8"));
            t.setPref("tw_user_token", j.getString("access_token"));
            t.setPref("tw_refresh", j.optString("refresh_token", t.pref("tw_refresh")));
            t.setPref("tw_user_expires", String.valueOf(System.currentTimeMillis() / 1000 + j.optLong("expires_in", 3600)));
        }
        return t.pref("tw_user_token");
    }

    private JSONObject userGet(String path) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.twitch.tv/helix/" + path).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("Client-ID", t.pref("twitch_id"));
        c.setRequestProperty("Authorization", "Bearer " + userToken());
        int code = c.getResponseCode();
        byte[] d = Transport.readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
        c.disconnect();
        if (code >= 400) throw new Exception("Twitch respondió " + code);
        return new JSONObject(new String(d, "UTF-8"));
    }

    /** Canales que seguís y están en vivo ahora (con foto). */
    JSONArray followedLive() throws Exception {
        JSONArray d = userGet("streams/followed?first=40&user_id=" + enc(t.pref("tw_user_id"))).optJSONArray("data");
        JSONArray out = new JSONArray();
        StringBuilder q = new StringBuilder();
        for (int i = 0; d != null && i < d.length(); i++) {
            JSONObject s = d.getJSONObject(i);
            out.put(new JSONObject().put("login", s.optString("user_login")).put("name", s.optString("user_name")).put("live", true)
                    .put("game", s.optString("game_name")).put("viewers", s.optInt("viewer_count")));
            q.append(q.length() > 0 ? "&" : "").append("login=").append(enc(s.optString("user_login")));
        }
        if (q.length() > 0) {
            JSONArray u = helix("users?" + q).optJSONArray("data");
            for (int i = 0; u != null && i < u.length(); i++)
                for (int k = 0; k < out.length(); k++)
                    if (out.getJSONObject(k).optString("login").equalsIgnoreCase(u.getJSONObject(i).optString("login")))
                        out.getJSONObject(k).put("avatar", u.getJSONObject(i).optString("profile_image_url"));
        }
        return out;
    }

    /** Último directo guardado (VOD): cuándo terminó y cuánto duró. */
    JSONObject lastBroadcast(String login) throws Exception {
        JSONArray u = helix("users?login=" + enc(login.toLowerCase())).optJSONArray("data");
        if (u == null || u.length() == 0) return new JSONObject();
        JSONArray v = helix("videos?type=archive&first=1&user_id=" + u.getJSONObject(0).getString("id")).optJSONArray("data");
        if (v == null || v.length() == 0) return new JSONObject();
        JSONObject x = v.getJSONObject(0);
        long start = java.time.Instant.parse(x.getString("created_at")).getEpochSecond();
        long dur = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?").matcher(x.optString("duration"));
        if (m.matches()) dur = (m.group(1) == null ? 0 : Long.parseLong(m.group(1)) * 3600) + (m.group(2) == null ? 0 : Long.parseLong(m.group(2)) * 60)
                + (m.group(3) == null ? 0 : Long.parseLong(m.group(3)));
        return new JSONObject().put("start", start).put("end", start + dur).put("duration", dur);
    }
}
