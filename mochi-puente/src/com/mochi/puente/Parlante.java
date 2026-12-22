package com.mochi.puente;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.7: módulo Parlante. Mochi Puente solo da las órdenes: encuentra el parlante por su nombre (Descubre), saca el
 * audio directo de cada canción (Audio, NewPipe: Opus 251 o AAC 140) y le manda la cola a su Chromecast (Cast, Default
 * Media Receiver). El parlante baja y toca todo solo: los botones (volumen, pausa, siguiente) funcionan sin el celular.
 * Las direcciones duran ~6 h y van atadas a la IP de la casa: por eso solo se carga música con el celular en el Wi-Fi.
 *
 * 1.7.1 (revisión): solo se reintenta si falla la conexión (nunca se repite una orden ya enviada); plazo total < 25 s;
 * las cargas no se mezclan (candado + misma sesión del parlante); las direcciones encoladas tienen que durar 5 h.
 */
final class Parlante {
    static final String NOMBRE = "JBL Charge 5 Wi-Fi";
    private static final int MAX_COLA = 80;                       // ~5 h: las direcciones vencen a las ~6 h
    private static final long VIGENCIA = 5 * 3600_000L;           // lo mínimo que tiene que durar una dirección encolada
    private static final Object COLA = new Object();              // una carga a la vez (y el fondo respeta la última)
    private static final ExecutorService EXTRAER = Executors.newFixedThreadPool(4);
    private static volatile int generacion;
    private static volatile String sesion;                         // sessionId del parlante de la última carga
    private static volatile Descubre.Equipo ultimo;

    private Parlante() {}

    /** 1.8: el último parlante encontrado (lo usa el botón Moment para no volver a buscarlo). */
    static Descubre.Equipo ultimoEquipo() { return ultimo; }

    static JSONObject pedir(Context c, JSONObject a) throws Exception {
        String accion = a.optString("accion");
        String nombre = a.optString("nombre", NOMBRE).trim();
        if (nombre.isEmpty() || nombre.length() > 60) nombre = NOMBRE;
        Context app = c.getApplicationContext();
        switch (accion) {
            case "buscar": return buscar(app);
            case "cargar": return cargar(app, nombre, a);
            case "agregar": return agregar(app, nombre, a);
            case "control": return control(app, nombre, a);
            case "volumen": return volumen(app, nombre, a);
            case "estado": return estado(app, nombre);
            case "apagar":
                synchronized (COLA) { generacion++; }
                try (Cast k = abrir(app, nombre)) { k.cerrarApp(); }
                Registro.anotar("Parlante: apagué la música");
                return new JSONObject().put("ok", true);
        }
        throw new IllegalArgumentException("Acción del parlante desconocida: " + accion);
    }

    /** Abre la conexión con el parlante. Si falla con la IP guardada (cambió al apagarse), lo busca de nuevo UNA vez.
     *  Es lo único que se reintenta: las órdenes nunca se repiten. */
    private static Cast abrir(Context c, String nombre) throws Exception {
        Descubre.Equipo u = ultimo;
        if (u != null && u.nombre.equalsIgnoreCase(nombre)) {
            try { return Cast.abrir(u.ip, u.puerto); } catch (java.io.IOException e) { ultimo = null; }
        }
        Descubre.Equipo e = Descubre.porNombre(c, nombre);
        if (e == null) throw new IllegalStateException("No encontré «" + nombre + "» en el Wi-Fi. Revisa que esté prendido y que el celular esté en la casa.");
        // 1.7.4 (revisión de seguridad): solo parlantes. Una tele es Chromecast también, pero se maneja con su propio
        // permiso (interruptor de Teles de cada IA); por aquí no se puede tocar.
        if (e.video) throw new IllegalStateException("«" + e.nombre + "» es una tele, no un parlante: las teles se manejan con las herramientas de teles.");
        ultimo = e;
        return Cast.abrir(e.ip, e.puerto);
    }

    private static JSONObject buscar(Context c) throws Exception {
        JSONArray l = new JSONArray();
        for (Descubre.Equipo e : Descubre.buscar(c, 3000, null))
            if (!e.video) l.put(new JSONObject().put("nombre", e.nombre).put("modelo", e.modelo).put("ip", e.ip));   // solo parlantes
        return new JSONObject().put("equipos", l);
    }

    // ---------- canciones ----------
    static final class Cancion {
        final String id, titulo, artista, portada;
        Cancion(JSONObject o) { id = o.optString("id"); titulo = o.optString("title"); artista = o.optString("artist"); portada = o.optString("thumb"); }
    }

    private static List<Cancion> canciones(JSONObject a, int max) {
        List<Cancion> l = new ArrayList<>();
        JSONArray arr = a.optJSONArray("canciones");
        for (int i = 0; arr != null && i < arr.length() && l.size() < max; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optString("id").matches("[A-Za-z0-9_-]{11}")) l.add(new Cancion(o));
        }
        return l;
    }

    private static JSONObject item(Cancion s, Audio.Pista p) throws Exception {
        String titulo = s.titulo.isEmpty() ? s.id : s.titulo.substring(0, Math.min(200, s.titulo.length()));
        JSONObject meta = new JSONObject().put("metadataType", 3).put("title", titulo);
        if (!s.artista.isEmpty()) meta.put("artist", s.artista.substring(0, Math.min(200, s.artista.length())));
        if (s.portada.startsWith("https://") && s.portada.length() < 600) meta.put("images", new JSONArray().put(new JSONObject().put("url", s.portada)));
        JSONObject media = new JSONObject().put("contentId", p.url).put("contentType", p.mime).put("streamType", "BUFFERED")
            .put("metadata", meta).put("customData", new JSONObject().put("id", s.id).put("itag", p.itag));
        if (p.duracion > 0) media.put("duration", p.duracion);
        return new JSONObject().put("media", media).put("autoplay", true).put("preloadTime", 20);
    }

    /** Saca el audio de varias canciones a la vez (4 hilos), con un plazo. Las que fallan o no alcanzan quedan fuera. */
    private static List<JSONObject> items(List<Cancion> l, long plazoMs) throws Exception {
        List<Callable<JSONObject>> tareas = new ArrayList<>();
        for (Cancion s : l) tareas.add(() -> item(s, Audio.resolver(s.id, VIGENCIA)));
        List<JSONObject> out = new ArrayList<>();
        for (Future<JSONObject> f : EXTRAER.invokeAll(tareas, plazoMs, TimeUnit.MILLISECONDS)) {
            if (f.isCancelled()) continue;
            try { out.add(f.get()); } catch (Exception ignorada) { }
        }
        return out;
    }

    // ---------- cargar la cola ----------
    private static JSONObject cargar(Context c, String nombre, JSONObject a) throws Exception {
        List<Cancion> l = canciones(a, MAX_COLA);
        if (l.isEmpty()) throw new IllegalArgumentException("Faltan canciones (ids de YouTube Music)");
        int desde = Math.max(0, Math.min(l.size() - 1, a.optInt("empezar", 0)));
        // el audio de las primeras 3 se saca MIENTRAS se busca el parlante y se abre su reproductor
        List<Cancion> primeras = new ArrayList<>(l.subList(desde, Math.min(l.size(), desde + 3)));
        List<Future<Audio.Pista>> fut = new ArrayList<>();
        for (Cancion s : primeras) fut.add(EXTRAER.submit(() -> Audio.resolver(s.id, VIGENCIA)));
        long fin = System.currentTimeMillis() + 19_000, limite = fin + 3_500;   // el conector espera 25 s
        synchronized (COLA) {
            int gen = ++generacion;
            try (Cast k = abrir(c, nombre)) {
                // 1.8 (botón Moment): el parlante cambió a su radio; se cierra el reproductor viejo y se abre de nuevo,
                // para que el parlante vuelva de verdad a Cast
                if (a.optBoolean("relanzar") && k.conectarReproductor() != null) { k.cerrarApp(); Thread.sleep(800); }
                k.asegurarApp(Cast.APP_MEDIA);
                int primera = -1; JSONObject it = null; String motivo = null;
                for (int i = 0; i < primeras.size() && it == null; i++) {
                    try {
                        Audio.Pista p = fut.get(i).get(Math.max(1000, fin - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                        it = item(primeras.get(i), p); primera = desde + i;
                    } catch (Exception e) { motivo = e.getMessage(); }
                }
                if (it == null) throw new IllegalStateException("No pude sacar el audio de esas canciones" + (motivo == null ? "" : ": " + motivo));
                String estado;
                try {
                    JSONObject r = k.media(new JSONObject().put("type", "QUEUE_LOAD").put("items", new JSONArray().put(it))
                        .put("startIndex", 0).put("repeatMode", "REPEAT_OFF"));
                    sesion = k.conectarReproductor();
                    estado = confirmar(k, r, Math.min(System.currentTimeMillis() + 8_000, limite));   // ¿de verdad arrancó? (un archivo que no puede tocar aparece como IDLE con error)
                } catch (IllegalStateException e) {
                    // 1.7.3: si no pudo con ese formato, la misma canción en el otro (AAC ↔ Opus)
                    Cancion s0 = l.get(primera);
                    Audio.olvidar(s0.id);
                    boolean eraOpus = it.getJSONObject("media").getJSONObject("customData").optInt("itag") == 251;
                    it = item(s0, Audio.resolver(s0.id, VIGENCIA, !eraOpus));
                    JSONObject r = k.media(new JSONObject().put("type", "QUEUE_LOAD").put("items", new JSONArray().put(it))
                        .put("startIndex", 0).put("repeatMode", "REPEAT_OFF"));
                    sesion = k.conectarReproductor();
                    estado = confirmar(k, r, limite);
                }
                Cancion s = l.get(primera);
                List<Cancion> resto = new ArrayList<>(l.subList(primera + 1, l.size()));
                if (!resto.isEmpty()) agregarEnFondo(c, nombre, resto, gen);
                Registro.anotar("Parlante: cola de " + (l.size() - primera) + " canciones");
                // 1.7.2: si el parlante está en 0 % o en silencio, la IA lo avisa (si no, «suena» pero no se oye)
                JSONObject vol = k.estadoReceptor().optJSONObject("volume");
                return new JSONObject().put("volumen", vol == null ? -1 : Math.round(vol.optDouble("level") * 100))
                    .put("silencio", vol != null && vol.optBoolean("muted")).put("sonando", s.titulo).put("artista", s.artista).put("estado", estado)
                    .put("formato", it.getJSONObject("media").getJSONObject("customData").optInt("itag") == 251 ? "Opus 160 kbps" : "AAC 128 kbps")
                    .put("en_cola", l.size() - primera).put("parlante", ultimo == null ? nombre : ultimo.nombre);
            }
        }
    }

    /** Espera a que el parlante esté sonando de verdad. 1.11.1: un audio que no puede bajar lo descarta a los ~5,4 s (IDLE
     *  con error, y enseguida queda sin nada cargado): las dos cosas son una falla, no «cargando». */
    private static String confirmar(Cast k, JSONObject respuesta, long fin) throws Exception {
        JSONObject st = primero(respuesta);
        while (true) {
            String e = st == null ? "" : st.optString("playerState");
            if (e.equals("PLAYING")) return e;
            if (st == null || (e.equals("IDLE") && !st.optString("idleReason").isEmpty()))
                throw new IllegalStateException("El parlante no pudo bajar la canción");
            if (System.currentTimeMillis() > fin) return e;   // sigue cargando: la IA lo dice así
            Thread.sleep(500);
            st = k.estadoMedia();
        }
    }

    private static JSONObject primero(JSONObject r) {
        JSONArray st = r == null ? null : r.optJSONArray("status");
        return st == null || st.length() == 0 ? null : st.optJSONObject(0);
    }

    /** Agrega el resto de la cola de a 8 (4 en paralelo), mientras suena la primera. Para si llega otra carga, si el
     *  parlante cambió de sesión (otra app o alguien más transmitió) o si se apagó. Un corte se reintenta una vez. */
    private static void agregarEnFondo(Context c, String nombre, List<Cancion> resto, int gen) {
        Thread t = new Thread(() -> {
            int malas = 0;
            for (int i = 0; i < resto.size() && generacion == gen; i += 8) {
                List<Cancion> grupo = resto.subList(i, Math.min(resto.size(), i + 8));
                List<JSONObject> lote;
                try { lote = items(grupo, 40_000); } catch (Exception e) { return; }
                malas += grupo.size() - lote.size();
                if (lote.isEmpty()) continue;
                boolean listo = false;
                for (int intento = 0; intento < 2 && !listo; intento++) {
                    synchronized (COLA) {
                        if (generacion != gen) return;
                        try (Cast k = abrir(c, nombre)) {
                            String s = k.conectarReproductor();
                            if (s == null || !s.equals(sesion)) return;   // apagaron, otra app o una carga ajena
                            JSONObject st = k.estadoMedia();
                            if (st == null) return;
                            k.media(new JSONObject().put("type", "QUEUE_INSERT").put("mediaSessionId", st.optInt("mediaSessionId")).put("items", new JSONArray(lote)));
                            listo = true;
                        } catch (java.io.IOException e) {
                            ultimo = null;   // se cortó: se busca de nuevo y se reintenta una vez
                        } catch (Exception e) {
                            Registro.anotar("Parlante: no pude agregar canciones (" + e.getMessage() + ")");
                            return;
                        }
                    }
                }
                if (!listo) { Registro.anotar("Parlante: se cortó la conexión al agregar la cola"); return; }
            }
            if (malas > 0) Registro.anotar("Parlante: " + malas + " canciones sin audio, las salté");
        }, "parlante-cola");
        t.setDaemon(true);
        t.start();
    }

    private static JSONObject agregar(Context c, String nombre, JSONObject a) throws Exception {
        List<Cancion> l = canciones(a, 12);
        if (l.isEmpty()) throw new IllegalArgumentException("Faltan canciones");
        boolean siguiente = a.optBoolean("siguiente");
        List<JSONObject> lote = items(l, 12_000);
        if (lote.isEmpty()) throw new IllegalStateException("No pude sacar el audio de esas canciones");
        synchronized (COLA) {
            try (Cast k = abrir(c, nombre)) {
                String s = k.conectarReproductor();
                JSONObject st = s == null ? null : k.estadoMedia();
                if (st == null) {   // no hay nada nuestro sonando: se carga como cola nueva
                    generacion++;
                    k.asegurarApp(Cast.APP_MEDIA);
                    k.media(new JSONObject().put("type", "QUEUE_LOAD").put("items", new JSONArray(lote)).put("startIndex", 0));
                    sesion = k.conectarReproductor();
                    return new JSONObject().put("agregadas", lote.size()).put("nueva", true);
                }
                JSONObject m = new JSONObject().put("type", "QUEUE_INSERT").put("mediaSessionId", st.optInt("mediaSessionId")).put("items", new JSONArray(lote));
                if (siguiente) {
                    int despues = siguienteId(k, st);
                    if (despues > 0) m.put("insertBefore", despues);
                }
                k.media(m);
            }
        }
        return new JSONObject().put("agregadas", lote.size()).put("siguiente", siguiente);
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
    private static JSONObject control(Context c, String nombre, JSONObject a) throws Exception {
        String que = a.optString("que");
        try (Cast k = abrir(c, nombre)) {
            JSONObject st = k.conectarReproductor() == null ? null : k.estadoMedia();
            if (st == null) throw new IllegalStateException("El parlante no está tocando nada de Mochi Puente");
            JSONObject m = new JSONObject().put("mediaSessionId", st.optInt("mediaSessionId"));
            switch (que) {
                case "pausa": m.put("type", "PAUSE"); break;
                case "play": m.put("type", "PLAY"); break;
                case "detener": m.put("type", "STOP"); synchronized (COLA) { generacion++; } break;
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

    private static JSONObject volumen(Context c, String nombre, JSONObject a) throws Exception {
        try (Cast k = abrir(c, nombre)) {
            JSONObject vol = k.estadoReceptor().optJSONObject("volume");
            double ahora = vol == null ? 0.3 : vol.optDouble("level", 0.3);
            JSONObject v = new JSONObject();
            if (a.has("silencio")) v.put("muted", a.optBoolean("silencio"));
            else {
                double nuevo = a.has("nivel") ? a.optDouble("nivel") / 100.0 : ahora + a.optDouble("cambio", 0) / 100.0;
                v.put("level", Math.max(0, Math.min(1, nuevo)));
            }
            JSONObject r = k.receptor(new JSONObject().put("type", "SET_VOLUME").put("volume", v));
            JSONObject fin = r.optJSONObject("status") == null ? null : r.optJSONObject("status").optJSONObject("volume");
            if (fin == null) fin = k.estadoReceptor().optJSONObject("volume");
            return new JSONObject().put("volumen", fin == null ? -1 : Math.round(fin.optDouble("level") * 100)).put("silencio", fin != null && fin.optBoolean("muted"));
        }
    }

    // ---------- estado ----------
    private static JSONObject estado(Context c, String nombre) throws Exception {
        try (Cast k = abrir(c, nombre)) {
            Descubre.Equipo eq = ultimo;
            JSONObject r = new JSONObject().put("parlante", eq == null ? nombre : eq.nombre).put("ip", eq == null ? "?" : eq.ip);
            JSONObject rec = k.estadoReceptor();
            JSONObject vol = rec == null ? null : rec.optJSONObject("volume");
            if (vol != null) r.put("volumen", Math.round(vol.optDouble("level") * 100)).put("silencio", vol.optBoolean("muted"));
            JSONObject app = Cast.app(rec);
            boolean reposo = app != null && app.optBoolean("isIdleScreen");
            r.put("app", app == null || reposo ? JSONObject.NULL : app.optString("displayName", app.optString("appId")));
            if (k.conectarReproductor() == null) return r;
            JSONObject st = k.estadoMedia();
            if (st == null) return r.put("estado", "sin música");
            r.put("estado", st.optString("playerState")).put("posicion", Math.round(st.optDouble("currentTime")))
                .put("repetir", st.optString("repeatMode", "REPEAT_OFF"));
            JSONObject media = st.optJSONObject("media");
            JSONObject meta = media == null ? null : media.optJSONObject("metadata");
            if (meta != null) r.put("titulo", meta.optString("title")).put("artista", meta.optString("artist"));
            if (media != null && media.has("duration")) r.put("duracion", Math.round(media.optDouble("duration")));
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
            return r;
        }
    }
}
