package com.mochi.twitch.tele;

import android.util.JsonReader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 3.6: busca canales de Pluto TV por nombre («pon South Park») y devuelve su id de 24, que es lo único que entiende
 * la app de Pluto (por nombre muestra la pantalla de crear cuenta). La lista depende del país de la IP, por eso la pide
 * la tele y no Cloudflare (docs/PUENTE-APPS.md).
 *
 * Liviano a propósito: la lista pesa varios MB, así que se lee de a poco con JsonReader y solo se guardan los que
 * coinciden (nada de cargar el JSON entero ni de guardar caché). Solo se llama a pedido.
 */
final class PlutoFind {
    private static final String URL_CANALES = "https://api.pluto.tv/v2/channels.json";

    private PlutoFind() { }

    private static final class Hit {
        final String id, name, category;
        final int number, score;
        Hit(String id, String name, int number, String category, int score) {
            this.id = id; this.name = name; this.number = number; this.category = category; this.score = score;
        }
    }

    static String plain(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Puntaje: 100 igual, 80 empieza igual, 60 lo contiene, 40 tiene todas las palabras; 0 = no sirve. */
    static int score(String name, String q) {
        String n = plain(name);
        if (n.isEmpty() || q.isEmpty()) return 0;
        if (n.equals(q)) return 100;
        if (n.startsWith(q)) return 80;
        if (n.contains(q)) return 60;
        for (String w : q.split(" ")) if (!n.contains(w)) return 0;
        return 40;
    }

    static JSONArray find(String query, int limit) throws Exception {
        String q = plain(query);
        if (q.isEmpty()) return new JSONArray();
        HttpURLConnection c = (HttpURLConnection) new URL(URL_CANALES).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(15_000);
        c.setRequestProperty("Accept", "application/json");
        List<Hit> hits = new ArrayList<>();
        try {
            if (c.getResponseCode() != 200) throw new IllegalStateException("Pluto TV respondió " + c.getResponseCode());
            // 3.6.1: tope de 8 MB y 25 s en total (la lista viene de afuera: no puede trabar la orden)
            final long fin = System.currentTimeMillis() + 25_000;
            java.io.InputStream topado = new java.io.FilterInputStream(c.getInputStream()) {
                long leidos;
                private void revisar(long n) throws java.io.IOException {
                    leidos += Math.max(0, n);
                    if (leidos > 8L * 1024 * 1024) throw new java.io.IOException("lista de Pluto demasiado grande");
                    if (System.currentTimeMillis() > fin) throw new java.io.IOException("Pluto tardó demasiado");
                }
                @Override public int read() throws java.io.IOException { int b = super.read(); revisar(b < 0 ? 0 : 1); return b; }
                @Override public int read(byte[] b, int o, int l) throws java.io.IOException { int n = super.read(b, o, l); revisar(n); return n; }
            };
            try (JsonReader r = new JsonReader(new InputStreamReader(topado, "UTF-8"))) {
                r.beginArray();
                while (r.hasNext()) {
                    String id = "", name = "", cat = "";
                    int num = 0;
                    r.beginObject();
                    while (r.hasNext()) {
                        String k = r.nextName();
                        if ((k.equals("_id") || k.equals("id")) && r.peek() == android.util.JsonToken.STRING) {
                            String v = r.nextString();
                            if (id.isEmpty()) id = v;
                        } else if (k.equals("name") && r.peek() == android.util.JsonToken.STRING) name = r.nextString();
                        else if (k.equals("category") && r.peek() == android.util.JsonToken.STRING) cat = r.nextString();
                        else if (k.equals("number") && r.peek() == android.util.JsonToken.NUMBER) num = r.nextInt();
                        else r.skipValue();
                    }
                    r.endObject();
                    if (!id.matches("[0-9a-fA-F]{24}")) continue;
                    int s = score(name, q);
                    if (s > 0) {
                        hits.add(new Hit(id.toLowerCase(Locale.ROOT), name.length() > 80 ? name.substring(0, 80) : name, num,
                                cat.length() > 40 ? cat.substring(0, 40) : cat, s));
                        if (hits.size() > 200) {   // tope de memoria sin perder las mejores (sigue leyendo)
                            hits.sort((x, y) -> Integer.compare(y.score, x.score));
                            hits.subList(100, hits.size()).clear();
                        }
                    }
                }
            }
        } finally {
            c.disconnect();
        }
        Collections.sort(hits, (a, b) -> a.score != b.score ? b.score - a.score : a.number - b.number);
        JSONArray out = new JSONArray();
        for (int i = 0; i < hits.size() && i < limit; i++) {
            Hit h = hits.get(i);
            out.put(new JSONObject().put("id", h.id).put("name", h.name).put("number", h.number).put("category", h.category));
        }
        return out;
    }
}
