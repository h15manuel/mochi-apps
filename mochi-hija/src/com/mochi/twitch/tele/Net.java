package com.mochi.twitch.tele;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Map;

/** HTTP mínimo con JSON. */
final class Net {
    static final class HttpError extends Exception {
        final int code;
        final String body;
        HttpError(int code, String body) { super("HTTP " + code + ": " + body); this.code = code; this.body = body; }
    }

    static JSONObject json(String method, String url, Map<String, String> headers, byte[] body, String contentType, int timeoutMs) throws Exception {
        byte[] data = raw(method, url, headers, body, contentType, timeoutMs);
        return data.length == 0 ? new JSONObject() : new JSONObject(new String(data, "UTF-8"));
    }

    static byte[] raw(String method, String url, Map<String, String> headers, byte[] body, String contentType, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(Math.min(timeoutMs, 15000));
        c.setReadTimeout(timeoutMs);
        c.setRequestMethod(method);
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        if (body != null) {
            c.setDoOutput(true);
            if (contentType != null) c.setRequestProperty("Content-Type", contentType);
            try (OutputStream o = c.getOutputStream()) { o.write(body); }
        }
        int code = c.getResponseCode();
        InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
        byte[] data = readAll(in);
        c.disconnect();
        if (code >= 400) throw new HttpError(code, new String(data, "UTF-8"));
        return data;
    }

    static byte[] readAll(InputStream in) throws Exception {
        if (in == null) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    static String form(String... kv) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (sb.length() > 0) sb.append('&');
            sb.append(URLEncoder.encode(kv[i], "UTF-8")).append('=').append(URLEncoder.encode(kv[i + 1], "UTF-8"));
        }
        return sb.toString();
    }
}
