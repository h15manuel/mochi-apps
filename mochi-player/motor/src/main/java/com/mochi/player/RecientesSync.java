package com.mochi.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.mochi.guide.domain.Sincronia;
import com.mochi.guide.enlace.Recientes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/**
 * «Seguir viendo» entre tus aparatos. Solo viajan los capítulos de los sitios que la app conoce: nunca enlaces sueltos,
 * canales de tus listas ni cabeceras (podrían llevar claves). Lo que llega se revisa igual, campo por campo.
 */
final class RecientesSync implements Recientes {
    private static final int MAX = 80;
    private final Context c;
    RecientesSync(Context c) { this.c = c; }

    /** Pedido por un aparato vinculado, con la app a la vista: si hay un video, se cierra y queda en «Seguir viendo». */
    @Override public void buscar(String texto) { new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> Motor.buscarEnExplorar(c, texto)); }

    static boolean viaja(String u) { return u != null && u.length() <= 500 && FuenteWeb.de(u) != null && FuenteWeb.claveValida(FuenteWeb.serieDe(u)); }

    /** Siempre los mismos campos y en el mismo orden: así dos aparatos con lo mismo dan el mismo texto. */
    static String datos(JSONObject o) {
        StringBuilder s = new StringBuilder("{\"t\":").append(JSONObject.quote(corto(o.optString("t"), 200)))
                .append(",\"p\":").append(Math.max(0, o.optLong("p"))).append(",\"d\":").append(Math.max(0, o.optLong("d")));
        if (o.optBoolean("fin")) s.append(",\"fin\":true");
        if (o.optBoolean("sig")) s.append(",\"sig\":true");
        String im = o.optString("im"), vt = o.optString("vt");
        if (im.startsWith("https://") && im.length() <= 1000) s.append(",\"im\":").append(JSONObject.quote(im));
        if (vt.matches("[0-9,.;:|\\- ]{1,4000}")) s.append(",\"vt\":").append(JSONObject.quote(vt));
        return s.append('}').toString();
    }
    private static String corto(String s, int n) { return s.length() > n ? s.substring(0, n) : s; }

    /** Lo que llegó de otro aparato, ya revisado. null = no se entiende o no es de un sitio conocido. */
    static JSONObject entrada(Sincronia.Reciente r) {
        if (!viaja(r.getUrl())) return null;
        try {
            JSONObject o = new JSONObject(datos(new JSONObject(r.getDatos())));
            if (o.optLong("d") == 0) o.remove("d");
            return o.put("u", r.getUrl()).put("w", r.getAt());
        } catch (Exception e) { return null; }
    }

    @Override public List<Sincronia.Reciente> leer() {
        Map<String, Sincronia.Reciente> out = new java.util.LinkedHashMap<>();
        for (JSONObject o : Historial.leer(PuenteProvider.prefs(c), "recents")) {
            String u = o.optString("u");
            if (viaja(u) && !out.containsKey(u)) out.put(u, new Sincronia.Reciente(u, datos(o), Math.max(0, o.optLong("w"))));
        }
        return new ArrayList<>(out.values());
    }

    /** Lo de aquí queda en su orden; lo que llega entra según cuándo se vio. */
    static List<JSONObject> juntar(List<JSONObject> aqui, List<Sincronia.Reciente> cambios) {
        Map<String, Sincronia.Reciente> por = new HashMap<>();
        for (Sincronia.Reciente r : cambios) por.put(r.getUrl(), r);
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject o : aqui) {
            Sincronia.Reciente r = por.get(o.optString("u"));
            if (r == null || r.getAt() < o.optLong("w")) { out.add(o); por.remove(o.optString("u")); }   // mientras tanto lo viste aquí
        }
        List<JSONObject> llegan = new ArrayList<>();
        for (Sincronia.Reciente r : por.values()) { JSONObject o = r.getQuitado() ? null : entrada(r); if (o != null) llegan.add(o); }
        // Lo más nuevo primero; con la misma hora, el capítulo que toca va antes que el que terminaste.
        llegan.sort((a, b) -> { int k = Long.compare(b.optLong("w"), a.optLong("w")); return k != 0 ? k : Boolean.compare(b.optBoolean("sig"), a.optBoolean("sig")); });
        for (JSONObject o : llegan) {
            int i = 0;
            while (i < out.size() && (out.get(i).optLong("w") > o.optLong("w") || out.get(i).optLong("w") == o.optLong("w") && !o.optBoolean("sig"))) i++;
            out.add(i, o);
        }
        return out.size() > MAX ? new ArrayList<>(out.subList(0, MAX)) : out;
    }

    @Override public List<Sincronia.Reciente> sirven(List<Sincronia.Reciente> cambios) { return sirven(Historial.leer(PuenteProvider.prefs(c), "recents"), cambios); }

    static List<Sincronia.Reciente> sirven(List<JSONObject> aqui, List<Sincronia.Reciente> cambios) {
        Map<String, String> antes = porEnlace(aqui), despues = porEnlace(juntar(aqui, cambios));
        List<Sincronia.Reciente> out = new ArrayList<>();
        for (Sincronia.Reciente r : cambios) if (!java.util.Objects.equals(antes.get(r.getUrl()), despues.get(r.getUrl()))) out.add(r);
        return out;
    }
    private static Map<String, String> porEnlace(List<JSONObject> l) {
        Map<String, String> m = new HashMap<>();
        for (JSONObject o : l) m.putIfAbsent(o.optString("u"), datos(o) + o.optLong("w"));
        return m;
    }

    /** En el hilo de la pantalla, como el reproductor: así ninguno pisa lo que guardó el otro. */
    @Override public void poner(List<Sincronia.Reciente> cambios) {
        new Handler(Looper.getMainLooper()).post(() -> {
            android.content.SharedPreferences p = PuenteProvider.prefs(c);
            Historial.guardar(p, "recents", juntar(Historial.leer(p, "recents"), cambios));
        });
    }
}
