package com.mochi.player;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Los capítulos nuevos de las fuentes de anime, con la hora en que salieron. Único dueño: lo leen Inicio, «Capítulos nuevos»,
 * los avisos y la portada anterior. El sitio solo publica los últimos 20; aquí se juntan con los ya leídos, hasta dos semanas atrás.
 */
final class Novedades {
    private Novedades() { }
    static final long VIGENTE = 20 * 60_000L, GUARDA = 14 * 86400L;
    static final int MAXIMO = 120;
    private static volatile List<FuenteWeb.Serie> lista;
    private static volatile long leido;

    /** Lo último leído, al instante. */
    static List<FuenteWeb.Serie> guardadas(Context c) {
        List<FuenteWeb.Serie> l = lista;
        if (l != null) return l;
        l = new ArrayList<>();
        try {
            File f = file(c);
            if (f.exists()) l = deJson(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
        } catch (Exception ignored) { }   // guardado dañado: se vuelve a leer del sitio
        return l;
    }

    /** Al día (o ya, con [forzar]). Red. */
    static synchronized List<FuenteWeb.Serie> leer(Context c, boolean forzar) throws IOException {
        List<FuenteWeb.Serie> antes = guardadas(c);
        if (!forzar && !antes.isEmpty() && System.currentTimeMillis() - leido < VIGENTE) return antes;
        List<FuenteWeb.Serie> nuevas = FuenteWeb.nuevos();
        if (nuevas.isEmpty()) throw new IOException("AnimeAV1 respondió sin capítulos");
        List<FuenteWeb.Serie> l = unir(nuevas, antes, System.currentTimeMillis() / 1000);
        lista = l; leido = System.currentTimeMillis();
        try {
            File tmp = new File(c.getFilesDir(), "av1_nuevos.tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(aJson(l).getBytes("UTF-8")); }
            tmp.renameTo(file(c));
        } catch (Exception ignored) { }   // sin espacio: queda en memoria
        return l;
    }

    /** Lo recién leído manda; de lo anterior solo queda lo que tiene hora y es de las últimas dos semanas. */
    static List<FuenteWeb.Serie> unir(List<FuenteWeb.Serie> nuevas, List<FuenteWeb.Serie> antes, long ahora) {
        Map<String, FuenteWeb.Serie> m = new LinkedHashMap<>();
        for (FuenteWeb.Serie s : nuevas) m.putIfAbsent(s.id + "/" + s.numero, s);
        for (FuenteWeb.Serie s : antes) if (s.salio > ahora - GUARDA) m.putIfAbsent(s.id + "/" + s.numero, s);
        List<FuenteWeb.Serie> l = new ArrayList<>(m.values());
        // Sin hora quedan primero, en el orden del sitio.
        l.sort((a, b) -> Long.compare(b.salio == 0 ? Long.MAX_VALUE : b.salio, a.salio == 0 ? Long.MAX_VALUE : a.salio));
        return l.size() > MAXIMO ? new ArrayList<>(l.subList(0, MAXIMO)) : l;
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "av1_nuevos.json"); }

    private static String aJson(List<FuenteWeb.Serie> l) throws org.json.JSONException {
        JSONArray a = new JSONArray();
        for (FuenteWeb.Serie s : l) a.put(new JSONObject().put("id", s.id).put("t", s.titulo).put("n", s.numero).put("i", s.imagen).put("h", s.salio));
        return a.toString();
    }
    private static List<FuenteWeb.Serie> deJson(String t) throws org.json.JSONException {
        List<FuenteWeb.Serie> l = new ArrayList<>();
        JSONArray a = new JSONArray(t);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            FuenteWeb.Serie s = new FuenteWeb.Serie();
            s.id = o.getString("id"); s.titulo = o.getString("t"); s.numero = o.getDouble("n"); s.imagen = o.optString("i"); s.salio = o.optLong("h");
            if (FuenteWeb.claveValida(s.id)) l.add(s);
        }
        return l;
    }
}
