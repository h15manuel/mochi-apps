package com.mochi.player;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Entrega las listas IPTV guardadas al Panel Casita (solo lectura).
 * content://com.mochi.player.lists/lists            -> name, url, count
 * content://com.mochi.player.lists/groups?u=URL     -> name, count
 * content://com.mochi.player.lists/channels?u=URL&g=GRUPO -> name, grp, url
 *
 * Protegido con el permiso de firma com.mochi.player.permission.LISTS (manifiesto): solo lo leen las apps firmadas
 * con la llave «mochi» (Mochi Home). Los enlaces van completos, con usuario y clave si los traen, porque Mochi Home
 * abre el canal con ese mismo enlace y la lista se identifica por su URL.
 */
public class ListsProvider extends ContentProvider {
    static String cachedUrl;
    static long cachedStamp;
    static List<Iptv.Ch> cached;

    synchronized List<Iptv.Ch> channels(String u) {
        long stamp = Iptv.file(getContext(), u).lastModified();
        if (cached == null || !u.equals(cachedUrl) || stamp != cachedStamp) {
            cached = Iptv.load(getContext(), u);
            cachedUrl = u; cachedStamp = stamp;
        }
        return cached;
    }

    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
        String path = String.valueOf(uri.getPath());
        String u = uri.getQueryParameter("u");
        if (path.equals("/lists")) {
            MatrixCursor c = new MatrixCursor(new String[] { "name", "url", "count" });
            JSONArray arr = Iptv.saved(getContext().getSharedPreferences("p", 0));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                if (x != null) c.addRow(new Object[] { x.optString("n"), x.optString("u"), x.optInt("c") });
            }
            return c;
        }
        if (u == null || !isSaved(u)) return null; // solo listas guardadas
        if (path.equals("/groups")) {
            Map<String, Integer> g = new LinkedHashMap<>();
            for (Iptv.Ch ch : channels(u)) { Integer n = g.get(ch.group); g.put(ch.group, n == null ? 1 : n + 1); }
            MatrixCursor c = new MatrixCursor(new String[] { "name", "count" });
            for (Map.Entry<String, Integer> e : g.entrySet()) c.addRow(new Object[] { e.getKey(), e.getValue() });
            return c;
        }
        if (path.equals("/channels")) {
            String g = uri.getQueryParameter("g");
            MatrixCursor c = new MatrixCursor(new String[] { "name", "grp", "url" });
            Checker.Result r = Checker.load(getContext(), u); // los canales sin señal no se muestran
            for (Iptv.Ch ch : channels(u)) if ((g == null || g.equals(ch.group)) && !r.dead(ch.url)) c.addRow(new Object[] { PlayerActivity.cleanName(ch.name), ch.group, ch.url });
            return c;
        }
        return null;
    }

    boolean isSaved(String u) {
        JSONArray arr = Iptv.saved(getContext().getSharedPreferences("p", 0));
        for (int i = 0; i < arr.length(); i++) {
            JSONObject x = arr.optJSONObject(i);
            if (x != null && u.equals(x.optString("u"))) return true;
        }
        return false;
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
