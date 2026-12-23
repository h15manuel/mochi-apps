package com.mochi.player;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 4.3: la puerta de la IA (Mochi Puente → Mochi TV → Mochi Hija) para Mochi Player. Solo la usa la Hija por shell
 * (permiso DUMP, que ninguna app normal tiene); la Hija además exige que Mochi Player esté en «Apps que Claude puede
 * abrir» de Mochi TV. Entrega NOMBRES e ids opacos: nunca los enlaces de las listas (traen usuario y clave).
 *   content call --uri content://com.mochi.player.puente --method canales [--arg texto]  → b64(JSON)
 *   content call --uri content://com.mochi.player.puente --method recientes             → b64(JSON)
 * 5.7: lo mismo que ProveedorIA hace en el celular, para la tele. Los datos van en --arg como b64 seguro para URL de un JSON:
 *   --method buscar_anime | ver_anime | anime_nuevo | estado | control --arg <b64(JSON)>  → b64(JSON)
 *   ver_anime no abre nada: deja preparado un id («abrir») y la Hija abre el reproductor con él.
 * Para poner algo: am start -n com.mochi.player/.PlayerActivity --es puente_id <id>  (PlayerActivity lo resuelve aquí).
 */
public class PuenteProvider extends ContentProvider {
    /** Lo que se comparte con el celular. Avisos y cartelera quedan solo allá. */
    private static final Set<String> COMO_EN_EL_CELULAR = new HashSet<>(java.util.Arrays.asList("buscar_anime", "ver_anime", "anime_nuevo", "estado", "control"));
    static final String DUMP = "android.permission.DUMP";

    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String metodo, String arg, Bundle extras) {
        Bundle out = new Bundle();
        try {
            Context c = getContext();
            // Android no aplica android:permission a call(): se exige aquí
            c.enforceCallingPermission(DUMP, "Solo Mochi Hija (shell)");
            JSONObject r;
            if ("canales".equals(metodo)) r = new JSONObject().put("canales", canales(c, arg));
            else if ("recientes".equals(metodo)) r = new JSONObject().put("recientes", recientes(c));
            else if (COMO_EN_EL_CELULAR.contains(metodo)) r = comoEnElCelular(c, metodo, arg);
            else throw new SecurityException("Acción no permitida");
            out.putString("b64", Base64.encodeToString(r.toString().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        } catch (Exception e) {
            // mensaje fijo: el de una excepción podría traer pedazos de los datos (enlaces)
            String m = e instanceof SecurityException ? "Mochi Player no deja eso" : "No pude leer los datos de Mochi Player";
            out.putString("b64", Base64.encodeToString(("{\"error\":" + JSONObject.quote(m) + "}").getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        }
        return out;
    }

    /** Los avisos de ProveedorIA son textos de la app (nunca traen enlaces), así que estos sí se cuentan. */
    private static JSONObject comoEnElCelular(Context c, String metodo, String arg) throws Exception {
        try {
            if (arg != null && arg.length() > 3000) throw new IllegalArgumentException("Pedido demasiado largo");
            String j = arg == null || arg.isEmpty() ? "{}" : new String(Base64.decode(arg, Base64.URL_SAFE), StandardCharsets.UTF_8);
            return ProveedorIA.hacer(c, metodo, new JSONObject(j));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return new JSONObject().put("error", e.getMessage() == null ? "No se pudo" : e.getMessage());
        } catch (java.io.IOException e) {
            return new JSONObject().put("error", "Sin conexión con el sitio de anime");
        }
    }

    static String id(String tipo, String a) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(a.getBytes(StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder(tipo);
            for (int i = 0; i < 8; i++) s.append(String.format("%02x", h[i] & 255));
            return s.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("p", 0); }

    private static Set<String> favoritos(Context c) {
        Set<String> s = new HashSet<>();
        try {
            JSONArray a = new JSONObject(prefs(c).getString("cols", "{}")).optJSONArray(PlayerActivity.FAV);
            if (a != null) for (int i = 0; i < a.length(); i++) { JSONObject e = a.optJSONObject(i); if (e != null) s.add(e.optString("l") + "\n" + e.optString("u")); }
        } catch (Exception ignored) { }
        return s;
    }

    static List<String> listas(Context c) {
        List<String> l = new ArrayList<>();
        JSONArray a = Iptv.saved(prefs(c));
        for (int i = 0; i < a.length(); i++) { JSONObject x = a.optJSONObject(i); if (x != null && !x.optString("u").isEmpty()) l.add(x.optString("u")); }
        return l;
    }

    static String nombreLista(Context c, String u) {
        JSONArray a = Iptv.saved(prefs(c));
        for (int i = 0; i < a.length(); i++) { JSONObject x = a.optJSONObject(i); if (x != null && u.equals(x.optString("u"))) return x.optString("n"); }
        return "";
    }

    /** Sin texto: los favoritos. Con texto: los canales cuyo nombre lo contiene (favoritos primero). Máx. 20. */
    static JSONArray canales(Context c, String buscar) throws Exception {
        String q = buscar == null ? "" : PlayerActivity.norm(buscar.trim());
        if (q.length() > 60) q = q.substring(0, 60);
        Set<String> fav = favoritos(c);
        if (q.isEmpty() && fav.isEmpty()) return new JSONArray();   // 6.0: sin favoritos no hay nada que leer (la TCL tiene poca memoria)
        List<JSONObject> primero = new ArrayList<>(), resto = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        for (String l : listas(c)) {
            String ln = nombreLista(c, l);
            for (Iptv.Ch ch : Iptv.load(c, l)) {
                boolean esFav = fav.contains(l + "\n" + ch.url);
                String nombre = PlayerActivity.cleanName(ch.name);
                if (q.isEmpty() ? !esFav : !PlayerActivity.norm(nombre).contains(q)) continue;
                String id = id("c", l + "\n" + ch.url);
                if (!vistos.add(id)) continue;
                JSONObject o = new JSONObject().put("id", id).put("nombre", recortar(nombre, 60)).put("grupo", recortar(ch.group, 40))
                        .put("lista", recortar(ln, 40)).put("favorito", esFav);
                if (!q.isEmpty() && PlayerActivity.norm(nombre).equals(q)) primero.add(0, o);   // el nombre exacto, antes que los parecidos
                else (esFav ? primero : resto).add(o);
                if (primero.size() >= 20) break;
            }
            if (primero.size() >= 20) break;
        }
        JSONArray out = new JSONArray();
        for (JSONObject o : primero) if (out.length() < 20) out.put(o);
        for (JSONObject o : resto) if (out.length() < 20) out.put(o);
        return out;
    }

    /** «Seguir viendo»: videos con dónde quedaste y los últimos canales. */
    static JSONArray recientes(Context c) throws Exception {
        JSONArray out = new JSONArray();
        for (String k : new String[] { "recents", "chrecents" }) {
            JSONArray a = new JSONArray(prefs(c).getString(k, "[]"));
            Set<String> series = new HashSet<>();   // de cada serie, solo lo último que se vio
            for (int i = 0, n = 0; i < a.length() && n < 10; i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null || x.optString("u").isEmpty() || !series.add(FuenteWeb.serieDe(x.optString("u")))) continue;
                n++;
                JSONObject o = new JSONObject().put("id", id("r", x.optString("u"))).put("titulo", tituloSeguro(x.optString("t", "")))
                        .put("tipo", k.equals("recents") ? "video" : "canal");
                if (x.optLong("p") > 0) o.put("quedaste_min", x.optLong("p") / 60000);
                if (x.optLong("d") > 0) o.put("dura_min", x.optLong("d") / 60000);
                out.put(o);
            }
        }
        return out;
    }

    /**
     * Para PlayerActivity: qué abrir con un id. {url, title, headers?, position_ms?, iptv_list?, iptv_group?} o null.
     * Se llama fuera del hilo de la pantalla (lee las listas).
     */
    static JSONObject resolver(Context c, String id) throws Exception {
        if (id == null || !id.matches("[acr][0-9a-f]{16}")) return null;
        if (id.charAt(0) == 'a') return ProveedorIA.preparado(id);
        if (id.charAt(0) == 'r') {
            for (String k : new String[] { "recents", "chrecents" }) {
                JSONArray a = new JSONArray(prefs(c).getString(k, "[]"));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject x = a.optJSONObject(i);
                    if (x == null || !id.equals(id("r", x.optString("u")))) continue;
                    JSONObject o = new JSONObject().put("url", x.optString("u")).put("title", x.optString("t", ""));
                    if (x.optJSONObject("h") != null) o.put("headers", x.optJSONObject("h"));
                    if (x.optLong("p") > 0) o.put("position_ms", x.optLong("p"));
                    if (!x.optString("l").isEmpty()) o.put("iptv_list", x.optString("l"));
                    return o;
                }
            }
            return null;
        }
        for (String l : listas(c))
            for (Iptv.Ch ch : Iptv.load(c, l))
                if (id.equals(id("c", l + "\n" + ch.url)))
                    return new JSONObject().put("url", ch.url).put("title", PlayerActivity.cleanName(ch.name)).put("iptv_list", l).put("iptv_group", ch.group);
        return null;
    }

    /** Títulos sacados del enlace pueden traer tokens o claves: esos no se muestran. */
    static String tituloSeguro(String t) {
        t = recortar(t, 80);
        if (t.isEmpty() || t.matches("(?s).*(://|@|[?&=]|www\\.).*") || t.matches(".*[A-Za-z0-9_-]{20,}.*")) return "Sin título";
        return t;
    }

    private static String recortar(String s, int n) {
        if (s == null) return "";
        s = s.replaceAll("\\p{Cntrl}", " ").trim();
        return s.length() > n ? s.substring(0, n) : s;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
