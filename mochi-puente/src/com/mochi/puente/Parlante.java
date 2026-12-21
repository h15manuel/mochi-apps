package com.mochi.puente;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.7: módulo Parlante. Mochi Puente solo da las órdenes: encuentra el parlante por su nombre (Descubre), saca el
 * audio directo de cada canción (Audio, NewPipe: Opus 251 o AAC 140) y le manda la cola a su Chromecast (Cast, Default
 * Media Receiver). El parlante baja y toca todo solo: los botones (volumen, pausa, siguiente) funcionan sin el celular.
 * Las direcciones duran ~6 h y van atadas a la IP de la casa: por eso solo se carga música con el celular en el Wi-Fi.
 */
final class Parlante {
    static final String NOMBRE = "JBL Charge 5 Wi-Fi";
    private static final int MAX_COLA = 80;          // ~5 h: las direcciones vencen a las ~6 h
    private static final AtomicInteger GENERACION = new AtomicInteger();   // una carga nueva corta la que se estaba agregando
    private static volatile Descubre.Equipo ultimo;
    private static final java.util.concurrent.ExecutorService EXTRAER = java.util.concurrent.Executors.newFixedThreadPool(4);

    private Parlante() {}

    static JSONObject pedir(Context c, JSONObject a) throws Exception {
        String accion = a.optString("accion");
        String nombre = a.optString("nombre", NOMBRE).trim();
        if (nombre.isEmpty()) nombre = NOMBRE;
        if (accion.equals("buscar")) return buscar(c);
        Descubre.Equipo eq = equipo(c, nombre, false);
        try {
            return hacer(c, eq, accion, a);
        } catch (java.io.IOException e) {   // cambió de IP o se cortó: se busca de nuevo una vez
            ultimo = null;
            return hacer(c, equipo(c, nombre, true), accion, a);
        }
    }

    private static Descubre.Equipo equipo(Context c, String nombre, boolean deNuevo) throws Exception {
        Descubre.Equipo u = ultimo;
        if (!deNuevo && u != null && u.nombre.equalsIgnoreCase(nombre)) return u;
        Descubre.Equipo e = Descubre.porNombre(c, nombre);
        if (e == null) throw new IllegalStateException("No encontré «" + nombre + "» en el Wi-Fi. Revisa que esté prendido y que el celular esté en la casa.");
        ultimo = e;
        return e;
    }

    private static JSONObject buscar(Context c) throws Exception {
        JSONArray l = new JSONArray();
        for (Descubre.Equipo e : Descubre.buscar(c, 3000)) l.put(new JSONObject().put("nombre", e.nombre).put("modelo", e.modelo).put("ip", e.ip));
        return new JSONObject().put("equipos", l);
    }

    private static JSONObject hacer(Context c, Descubre.Equipo eq, String accion, JSONObject a) throws Exception {
        switch (accion) {
            case "cargar": return cargar(eq, a);
            case "agregar": return agregar(eq, a);
            case "control": return control(eq, a);
            case "volumen": return volumen(eq, a);
            case "estado": return estado(eq);
            case "apagar":
                GENERACION.incrementAndGet();
                try (Cast k = Cast.abrir(eq.ip, eq.puerto)) { k.cerrarApp(); }
                Registro.anotar("Parlante: apagué la música");
                return new JSONObject().put("ok", true);
        }
        throw new IllegalArgumentException("Acción del parlante desconocida: " + accion);
    }

    // ---------- cargar la cola ----------
    static final class Cancion {
        final String id, titulo, artista, portada;
        Cancion(JSONObject o) { id = o.optString("id"); titulo = o.optString("title"); artista = o.optString("artist"); portada = o.optString("thumb"); }
    }

    private static List<Cancion> canciones(JSONObject a) {
        List<Cancion> l = new ArrayList<>();
        JSONArray arr = a.optJSONArray("canciones");
        for (int i = 0; arr != null && i < arr.length() && l.size() < MAX_COLA; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optString("id").matches("[A-Za-z0-9_-]{11}")) l.add(new Cancion(o));
        }
        return l;
    }

    private static JSONObject item(Cancion s, Audio.Pista p) throws Exception {
        JSONObject meta = new JSONObject().put("metadataType", 3).put("title", s.titulo.isEmpty() ? s.id : s.titulo);
        if (!s.artista.isEmpty()) meta.put("artist", s.artista);
        if (s.portada.startsWith("https://")) meta.put("images", new JSONArray().put(new JSONObject().put("url", s.portada)));
        JSONObject media = new JSONObject().put("contentId", p.url).put("contentType", p.mime).put("streamType", "BUFFERED")
            .put("metadata", meta).put("customData", new JSONObject().put("id", s.id).put("itag", p.itag));
        if (p.duracion > 0) media.put("duration", p.duracion);
        return new JSONObject().put("media", media).put("autoplay", true).put("preloadTime", 20);
    }

    private static JSONObject cargar(Descubre.Equipo eq, JSONObject a) throws Exception {
        List<Cancion> l = canciones(a);
        if (l.isEmpty()) throw new IllegalArgumentException("Faltan canciones (ids de YouTube Music)");
        int desde = Math.max(0, Math.min(l.size() - 1, a.optInt("empezar", 0)));
        // la primera que tenga audio (si una falla, la siguiente): suena al tiro
        int primera = -1; Audio.Pista p = null; String motivo = null;
        for (int i = desde; i < l.size() && i < desde + 3; i++) {
            try { p = Audio.resolver(l.get(i).id); primera = i; break; } catch (Exception e) { motivo = e.getMessage(); }
        }
        if (p == null) throw new IllegalStateException("No pude sacar el audio de esas canciones" + (motivo == null ? "" : ": " + motivo));
        int gen = GENERACION.incrementAndGet();
        try (Cast k = Cast.abrir(eq.ip, eq.puerto)) {
            k.asegurarApp(Cast.APP_MEDIA);
            k.media(new JSONObject().put("type", "QUEUE_LOAD").put("items", new JSONArray().put(item(l.get(primera), p)))
                .put("startIndex", 0).put("repeatMode", "REPEAT_OFF"));
        }
        List<Cancion> resto = new ArrayList<>(l.subList(primera + 1, l.size()));
        if (!resto.isEmpty()) agregarEnFondo(eq, resto, gen);
        Registro.anotar("Parlante: cola de " + l.size() + " canciones");
        return new JSONObject().put("sonando", l.get(primera).titulo).put("artista", l.get(primera).artista)
            .put("formato", p.itag == 251 ? "Opus 160 kbps" : p.itag == 140 ? "AAC 128 kbps" : "itag " + p.itag)
            .put("en_cola", l.size() - primera).put("parlante", eq.nombre);
    }

    /** Agrega el resto de la cola de a 4, mientras suena la primera. Se corta si llega otra carga. */
    private static void agregarEnFondo(Descubre.Equipo eq, List<Cancion> resto, int gen) {
        Thread t = new Thread(() -> {
            int malas = 0;
            for (int i = 0; i < resto.size() && GENERACION.get() == gen; i += 4) {
                // de a 4 a la vez (~1,4 s cada una): una radio de 50 queda cargada en ~20 s
                List<Cancion> grupo = resto.subList(i, Math.min(resto.size(), i + 4));
                List<java.util.concurrent.Future<Audio.Pista>> f = new ArrayList<>();
                for (Cancion s : grupo) f.add(EXTRAER.submit(() -> Audio.resolver(s.id)));
                JSONArray lote = new JSONArray();
                for (int j = 0; j < grupo.size(); j++) {
                    try { lote.put(item(grupo.get(j), f.get(j).get(30, java.util.concurrent.TimeUnit.SECONDS))); } catch (Exception e) { malas++; }
                }
                if (lote.length() == 0 || GENERACION.get() != gen) continue;
                try (Cast k = Cast.abrir(eq.ip, eq.puerto)) {
                    if (!k.conectarAppActual()) return;   // apagaron el parlante o la app
                    JSONObject st = k.estadoMedia();
                    if (st == null) return;
                    k.media(new JSONObject().put("type", "QUEUE_INSERT").put("mediaSessionId", st.optInt("mediaSessionId")).put("items", lote));
                } catch (Exception e) {
                    Registro.anotar("Parlante: no pude agregar canciones (" + e.getMessage() + ")");
                    return;
                }
            }
            if (malas > 0) Registro.anotar("Parlante: " + malas + " canciones sin audio, las salté");
        }, "parlante-cola");
        t.setDaemon(true);
        t.start();
    }

    private static JSONObject agregar(Descubre.Equipo eq, JSONObject a) throws Exception {
        List<Cancion> l = canciones(a);
        if (l.isEmpty()) throw new IllegalArgumentException("Faltan canciones");
        if (l.size() > 15) l = l.subList(0, 15);
        boolean siguiente = a.optBoolean("siguiente");
        JSONArray lote = new JSONArray();
        for (Cancion s : l) try { lote.put(item(s, Audio.resolver(s.id))); } catch (Exception ignorada) { }
        if (lote.length() == 0) throw new IllegalStateException("No pude sacar el audio de esas canciones");
        try (Cast k = Cast.abrir(eq.ip, eq.puerto)) {
            JSONObject st = k.conectarAppActual() ? k.estadoMedia() : null;
            if (st == null) {   // no hay nada sonando: se carga como cola nueva
                k.asegurarApp(Cast.APP_MEDIA);
                k.media(new JSONObject().put("type", "QUEUE_LOAD").put("items", lote).put("startIndex", 0));
                return new JSONObject().put("agregadas", lote.length()).put("nueva", true);
            }
            JSONObject m = new JSONObject().put("type", "QUEUE_INSERT").put("mediaSessionId", st.optInt("mediaSessionId")).put("items", lote);
            if (siguiente) {
                int despues = siguienteId(k, st);
                if (despues > 0) m.put("insertBefore", despues);
            }
            k.media(m);
        }
        return new JSONObject().put("agregadas", lote.length()).put("siguiente", siguiente);
    }

    private static JSONArray idsCola(Cast k, JSONObject st) throws Exception {
        JSONArray ids = k.media(new JSONObject().put("type", "QUEUE_GET_ITEM_IDS").put("mediaSessionId", st.optInt("mediaSessionId"))).optJSONArray("itemIds");
        return ids == null ? new JSONArray() : ids;
    }

    /** El itemId que viene después del actual (0 si es el último). */
    private static int siguienteId(Cast k, JSONObject st) throws Exception {
        JSONArray ids = idsCola(k, st);
        int actual = st.optInt("currentItemId");
        for (int i = 0; i < ids.length() - 1; i++) if (ids.optInt(i) == actual) return ids.optInt(i + 1);
        return 0;
    }

    // ---------- controles ----------
    private static JSONObject control(Descubre.Equipo eq, JSONObject a) throws Exception {
        String que = a.optString("que");
        try (Cast k = Cast.abrir(eq.ip, eq.puerto)) {
            if (!k.conectarAppActual()) throw new IllegalStateException("El parlante no está tocando nada");
            JSONObject st = k.estadoMedia();
            if (st == null) throw new IllegalStateException("El parlante no está tocando nada");
            int sid = st.optInt("mediaSessionId");
            JSONObject m = new JSONObject().put("mediaSessionId", sid);
            switch (que) {
                case "pausa": m.put("type", "PAUSE"); break;
                case "play": m.put("type", "PLAY"); break;
                case "detener": m.put("type", "STOP"); GENERACION.incrementAndGet(); break;
                case "siguiente": m.put("type", "QUEUE_UPDATE").put("jump", 1); break;
                case "anterior": m.put("type", "QUEUE_UPDATE").put("jump", -1); break;
                case "adelantar": case "retroceder": {
                    double s = Math.max(1, Math.min(600, a.optDouble("segundos", 15)));
                    double t = st.optDouble("currentTime", 0) + (que.equals("adelantar") ? s : -s);
                    m.put("type", "SEEK").put("currentTime", Math.max(0, t));
                    break;
                }
                case "repetir_una": m.put("type", "QUEUE_UPDATE").put("repeatMode", "REPEAT_SINGLE"); break;
                case "repetir_todo": m.put("type", "QUEUE_UPDATE").put("repeatMode", "REPEAT_ALL"); break;
                case "repetir_no": m.put("type", "QUEUE_UPDATE").put("repeatMode", "REPEAT_OFF"); break;
                case "aleatorio": m.put("type", "QUEUE_UPDATE").put("shuffle", true); break;
                default: throw new IllegalArgumentException("Control desconocido: " + que);
            }
            k.media(m);
        }
        return new JSONObject().put("ok", true).put("hecho", que);
    }

    private static JSONObject volumen(Descubre.Equipo eq, JSONObject a) throws Exception {
        try (Cast k = Cast.abrir(eq.ip, eq.puerto)) {
            JSONObject vol = k.estadoReceptor().optJSONObject("volume");
            double ahora = vol == null ? 0.3 : vol.optDouble("level", 0.3);
            JSONObject v = new JSONObject();
            if (a.has("silencio")) v.put("muted", a.optBoolean("silencio"));
            else {
                double nuevo = a.has("nivel") ? a.optDouble("nivel") / 100.0 : ahora + a.optDouble("cambio", 0) / 100.0;
                nuevo = Math.max(0, Math.min(1, nuevo));
                v.put("level", nuevo);
                ahora = nuevo;
            }
            k.receptor(new JSONObject().put("type", "SET_VOLUME").put("volume", v));
            return new JSONObject().put("volumen", Math.round(ahora * 100)).put("silencio", a.optBoolean("silencio"));
        }
    }

    // ---------- estado ----------
    private static JSONObject estado(Descubre.Equipo eq) throws Exception {
        JSONObject r = new JSONObject().put("parlante", eq.nombre).put("ip", eq.ip);
        try (Cast k = Cast.abrir(eq.ip, eq.puerto)) {
            JSONObject rec = k.estadoReceptor();
            JSONObject vol = rec == null ? null : rec.optJSONObject("volume");
            if (vol != null) r.put("volumen", Math.round(vol.optDouble("level") * 100)).put("silencio", vol.optBoolean("muted"));
            JSONObject app = Cast.app(rec);
            r.put("app", app == null ? JSONObject.NULL : app.optString("displayName", app.optString("appId")));
            if (app == null || !k.conectarAppActual() || !Cast.APP_MEDIA.equals(app.optString("appId"))) return r;
            JSONObject st = k.estadoMedia();
            if (st == null) return r.put("estado", "sin música");
            r.put("estado", st.optString("playerState")).put("posicion", Math.round(st.optDouble("currentTime")))
                .put("repetir", st.optString("repeatMode", "REPEAT_OFF"));
            JSONObject media = st.optJSONObject("media");
            JSONObject meta = media == null ? null : media.optJSONObject("metadata");
            if (meta != null) r.put("titulo", meta.optString("title")).put("artista", meta.optString("artist"));
            if (media != null && media.has("duration")) r.put("duracion", Math.round(media.optDouble("duration")));
            // lo que viene: los próximos 5 de la cola
            JSONArray ids = idsCola(k, st);
            int actual = st.optInt("currentItemId"), pos = -1;
            for (int i = 0; i < ids.length(); i++) if (ids.optInt(i) == actual) pos = i;
            JSONArray prox = new JSONArray();
            for (int i = pos + 1; i < ids.length() && prox.length() < 5; i++) prox.put(ids.optInt(i));
            r.put("quedan", Math.max(0, ids.length() - pos - 1));
            if (prox.length() > 0) {
                JSONArray items = k.media(new JSONObject().put("type", "QUEUE_GET_ITEMS").put("mediaSessionId", st.optInt("mediaSessionId")).put("itemIds", prox)).optJSONArray("items");
                JSONArray sig = new JSONArray();
                for (int i = 0; items != null && i < items.length(); i++) {
                    JSONObject mm = items.optJSONObject(i).optJSONObject("media");
                    JSONObject md = mm == null ? null : mm.optJSONObject("metadata");
                    if (md != null) sig.put(md.optString("title") + (md.has("artist") ? " — " + md.optString("artist") : ""));
                }
                r.put("siguientes", sig);
            }
        }
        return r;
    }
}
