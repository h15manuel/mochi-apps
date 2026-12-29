package com.mochi.twitch;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Módulo «Mochi TV» de Mochi Puente (5.3): por aquí Claude maneja las teles, a través de Mochi Puente.
 *
 * - Solo lo puede llamar una app firmada con la misma llave que Mochi TV (permiso com.mochi.twitch.permission.PUENTE,
 *   nivel «signature»): Mochi Puente. Ninguna otra app del celular.
 * - Lista cerrada de acciones de uso diario (igual que Core.PUENTE_OK en la Hija, que la vuelve a revisar). Nunca
 *   vincular, claves, instalar APK, ajustes, la llave ni el núcleo. Nada de órdenes libres.
 * - Se corta con el interruptor «Claude (Mochi Puente)» de Ajustes, sin tocar nada más.
 * - Cada orden va a la Hija marcada «_via: puente» y queda anotada en el registro de Mochi TV y en el de la tele.
 */
public class PuenteProvider extends ContentProvider {
    static final String PREFS = "puente";
    static final String ENABLED = "enabled";
    static final Set<String> OK = new HashSet<>(Arrays.asList(
            "state", "open", "open_kick", "open_url", "open_app", "apps", "search", "pluto_find", "key", "tv_on", "tv_off", "tv_volume",
            "media_volume", "brightness", "toggle", "resume_auto", "shot", "tmplayer", "vol_pasos", "player"));

    static boolean enabled(Context ctx) { return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED, true); }
    static void setEnabled(Context ctx, boolean on) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ENABLED, on).apply(); }

    // 5.11 (revisión de seguridad): «Apps que Claude puede abrir» vale también por el camino del celular, con las mismas
    // reglas que la Hija aplica al camino directo (Core.actionDirecto). Antes solo se revisaba TMPlayer.
    static final String TWITCH = "tv.twitch.android.app", KICK = "com.kick.mobile";
    static void permitir(Context ctx, String slot, String cmd, JSONObject a, String tele) throws Exception {
        java.util.List<String> apps = PuenteMama.apps(ctx, slot);
        String pkg = null;
        switch (cmd) {
            case "toggle":
                if (!"auto".equals(a.optString("what"))) throw new SecurityException("Claude solo puede cambiar el automático");
                return;
            case "open_app": pkg = a.optString("package"); break;
            case "open": case "resume_auto": pkg = TWITCH; break;
            case "open_kick": pkg = KICK; break;
            case "open_url": {
                String u = a.optString("url").trim();
                java.net.URI uri;
                try { uri = new java.net.URI(u).normalize(); } catch (Exception e) { throw new IllegalArgumentException("Enlace inválido"); }
                if (u.length() > 2048 || !"https".equals(uri.getScheme()) || uri.getRawUserInfo() != null || uri.getHost() == null)
                    throw new IllegalArgumentException("Solo enlaces https normales");
                pkg = appDeEnlace(uri.getHost().toLowerCase(java.util.Locale.ROOT));
                if (pkg == null) throw new SecurityException("Claude no puede abrir enlaces de " + uri.getHost() + " en la tele");
                // 5.18: la música la suena Mochi Tube; Mochy Music sirve si es la permitida. Sin ninguna, no se manda.
                if (pkg.equals("*mochy")) pkg = !apps.contains("com.mochi.tube") && apps.contains("com.mochy.mochymusic") ? "com.mochy.mochymusic" : "com.mochi.tube";
                a.put("apps_ok", new org.json.JSONArray(apps));   // la Hija elige solo entre estas; pisa lo que haya venido de afuera
                break;
            }
            default: return;
        }
        if (!apps.contains(pkg)) throw new SecurityException(pkg + " no está permitida para Claude en " + tele + " (se cambia en Mochi TV)");
    }

    /** Las mismas redes que Device.REDES de Mochi Hija 3.11. Un enlace de otro sitio la IA no lo puede mandar. */
    private static final String[] REDES = {"facebook.com", "fb.watch", "tiktok.com", "instagram.com", "instagr.am",
            "x.com", "twitter.com", "vimeo.com", "dailymotion.com", "dai.ly", "streamable.com"};
    /** Qué app de la tele abre un enlace (las que Claude usa). null = ninguna conocida: no se abre. */
    static String appDeEnlace(String h) {
        if (h.equals("twitch.tv") || h.endsWith(".twitch.tv")) return TWITCH;
        if (h.equals("kick.com") || h.endsWith(".kick.com")) return KICK;
        if (h.equals("music.youtube.com")) return "*mochy";
        if (h.equals("youtube.com") || h.endsWith(".youtube.com") || h.equals("youtu.be")) return "org.smarttube.stable";
        if (h.equals("pluto.tv") || h.endsWith(".pluto.tv")) return "tv.pluto.android";
        if (h.equals("t.me") || h.equals("telegram.me")) return "com.tmplayer";
        if (h.startsWith("l.") || h.startsWith("lm.")) return null;   // «salidas» de Facebook e Instagram: llevan a otro sitio
        for (String d : REDES) if (h.equals(d) || h.endsWith("." + d)) return "com.mochi.player";   // 5.13: videos de redes
        return null;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        try {
            Context ctx = getContext();
            // La permission de firma deja pasar a cualquier app con la llave mochi: aquí solo Mochi Puente.
            if (!"com.mochi.puente".equals(getCallingPackage())) throw new SecurityException("Solo Mochi Puente");
            // 5.11 (revisión de seguridad): Android no aplica android:permission a call(); se exige aquí el permiso de firma
            ctx.enforceCallingPermission("com.mochi.twitch.permission.PUENTE", "Solo apps con la llave mochi");
            if (!enabled(ctx)) throw new SecurityException("Claude está desactivado en Mochi TV (Ajustes › Control por IA)");
            Transport t = Transport.get(ctx);
            if ("teles".equals(method)) {
                JSONArray a = new JSONArray();
                // 5.10: solo las teles que Nacho dejó a la IA (las demás ni aparecen)
                for (Transport.Dev d : t.devices())
                    if (!PuenteMama.vetada(ctx, d.slot)) a.put(new JSONObject().put("slot", d.slot).put("name", d.name));
                out.putString("json", new JSONObject().put("teles", a).toString());
                return out;
            }
            if (!"orden".equals(method) || extras == null) throw new IllegalArgumentException("pedido desconocido");
            String cmd = extras.getString("cmd", "");
            if (!OK.contains(cmd)) throw new SecurityException("Mochi Puente no puede pedir «" + cmd + "»");
            String slot = extras.getString("slot", "");
            if (slot.isEmpty()) slot = t.activeSlot();
            boolean known = false;
            for (Transport.Dev d : t.devices()) if (d.slot.equals(slot)) known = true;
            if (!known) throw new IllegalArgumentException("No conozco esa tele");
            // 5.5: el veto por tele vale también para este camino (docs/PUENTE-DIRECTO.md, 3.4)
            if (PuenteMama.vetada(ctx, slot)) throw new SecurityException("Mochi TV no deja que Claude maneje " + t.deviceName(slot));
            // 5.7: TMPlayer solo si está en «Apps que Claude puede abrir» de esa tele (igual que el camino directo)
            if (cmd.equals("tmplayer") && !PuenteMama.apps(ctx, slot).contains("com.tmplayer"))
                throw new SecurityException("TMPlayer no está permitida para Claude en " + t.deviceName(slot) + " (se cambia en Mochi TV)");
            // 5.12: Mochi Player (por la Hija 3.10) igual: solo si está permitida en esa tele
            if (cmd.equals("player") && !PuenteMama.apps(ctx, slot).contains("com.mochi.player"))
                throw new SecurityException("Mochi Play no está permitida para Claude en " + t.deviceName(slot) + " (se cambia en Mochi TV)");
            String raw = extras.getString("args", "{}");
            if (raw.length() > 4000) throw new IllegalArgumentException("pedido demasiado largo");
            JSONObject args = new JSONObject(raw);
            permitir(ctx, slot, cmd, args, t.deviceName(slot));
            args.remove("_via");
            args.put("_via", "puente");
            if (!cmd.equals("state")) Bitacora.i("PUENTE", "Claude pidió " + cmd + " en " + t.deviceName(slot));
            if (cmd.equals("pluto_find")) {   // 5.6: lo contesta el celular (está en Chile, igual que la tele) con su lista de Pluto
                out.putString("json", plutoFind(ctx, args.optString("q"), args.optInt("limit", 8)).put("route", "celular").toString());
                return out;
            }
            long t0 = android.os.SystemClock.elapsedRealtime();
            Transport.Result r = t.callOn(slot, cmd, args);
            JSONObject j = r.json != null ? r.json : new JSONObject();
            j.put("route", r.route);
            j.put("_ms_mama", android.os.SystemClock.elapsedRealtime() - t0);   // 5.9: Mamá → tele → Mamá (Wi‑Fi o Casa)
            if (r.bytes != null) out.putString("jpg_b64", Base64.encodeToString(r.bytes, Base64.NO_WRAP));
            out.putString("json", j.toString());
        } catch (Exception e) {
            out.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        return out;
    }

    /** Canales de Pluto TV por nombre (misma respuesta que `pluto_find` de la Hija 3.6). */
    static JSONObject plutoFind(Context ctx, String q, int limit) throws Exception {
        String want = plain(q);
        if (want.isEmpty() || want.length() > 60) throw new IllegalArgumentException("Dime qué canal buscar (hasta 60 letras)");
        limit = Math.max(1, Math.min(10, limit));
        java.util.List<Object[]> hits = new java.util.ArrayList<>();
        for (Pluto.Ch c : Pluto.INSTANCE.channels(ctx)) {
            String n = plain(c.getName());
            int s = n.equals(want) ? 100 : n.startsWith(want) ? 80 : n.contains(want) ? 60 : 0;
            if (s == 0) {
                s = 40;
                for (String w : want.split(" ")) if (!n.contains(w)) { s = 0; break; }
            }
            if (s > 0) hits.add(new Object[]{s, c});
        }
        java.util.Collections.sort(hits, (a, b) -> {
            int byScore = Integer.compare((Integer) b[0], (Integer) a[0]);
            return byScore != 0 ? byScore : Integer.compare(((Pluto.Ch) a[1]).getNumber(), ((Pluto.Ch) b[1]).getNumber());
        });
        JSONArray out = new JSONArray();
        for (int i = 0; i < hits.size() && i < limit; i++) {
            Pluto.Ch c = (Pluto.Ch) hits.get(i)[1];
            out.put(new JSONObject().put("id", c.getId()).put("name", c.getName()).put("number", c.getNumber()).put("category", c.getCategory()));
        }
        return new JSONObject().put("results", out);
    }

    private static String plain(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
