package com.mochi.player;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.mochi.guide.data.AppGraph;
import com.mochi.guide.data.Capitulos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

/**
 * 6.0: el panel «Capítulos» del reproductor y el encabezado del video (serie, temporada, número y nombre).
 *
 * Los datos son los de la ficha ({@link Capitulos}): la serie se ubica por su número de MyAnimeList. Si no está en tu
 * catálogo, se muestra lo que publica AnimeAV1, con los nombres de MyAnimeList si los hay. Lo que falta no se inventa:
 * sin nombre va el número, y sin imagen, el número en su lugar. No guarda nada.
 */
final class PanelCapitulos {
    static final String TITULO = "Capítulos";
    /** Filas a la vez: series como One Piece pasan de mil, y cada una lleva imagen. */
    private static final int VENTANA = 60, ANTES = 15;

    private final PlayerActivity a;
    private int vuelta;                       // cambia con cada video: lo que llegue tarde de otro se descarta
    private long mal;                         // MyAnimeList de lo que se ve; 0 = no se sabe
    private Capitulos.Serie serie;            // null = no está en tu catálogo (o todavía no se sabe)
    private long temporada;                   // la que se está mirando en el panel
    private final Map<Long, List<Capitulos.Capitulo>> deTemporada = new HashMap<>();
    private final Map<Integer, Set<Integer>> publicados = new HashMap<>();
    private final Map<Integer, Map<Integer, Motor.Avance>> avances = new HashMap<>();
    private FuenteWeb.Serie sitio, mirada;    // la serie en AnimeAV1 y la temporada que se mira (si no está en tu catálogo)
    private final Map<Integer, Capitulos.Capitulo> sueltos = new HashMap<>();
    private boolean cargando, ubicar, porCentrar;   // porCentrar: se abrió y todavía no se ha ido al capítulo actual; ubicar: cambió la temporada, la lista parte donde corresponde
    private int pintadas, pendientes, bajada;             // solo la última vez que se pinta mueve la lista
    private int inicio = -1;                  // primera fila de la ventana; -1 = donde esté lo que se ve
    private List<Fila> filas = new ArrayList<>();
    private final List<Object[]> imagenes = new ArrayList<>();   // { fila, ImageView, dirección }: se piden al acercarse

    PanelCapitulos(PlayerActivity a) { this.a = a; }

    private static final class Fila {
        double orden; String numero, nombre = "", imagen, motivo; Integer minutos;
        boolean visto, actual; long pos, dur; Runnable abrir, marcar; String textoMarcar;
    }

    private Capitulos datos() { return AppGraph.Companion.get(a).getCapitulos(); }

    // ---------------------------------------------------------------- qué se está viendo

    /** Partió otro video: se olvida lo anterior. */
    void limpiar() {
        vuelta++;
        porCentrar = false; mal = 0; serie = null; temporada = 0; sitio = null; mirada = null; cargando = false; inicio = -1;
        deTemporada.clear(); publicados.clear(); avances.clear(); sueltos.clear(); filas = new ArrayList<>(); imagenes.clear();
    }

    /** Ya se sabe qué capítulo es: busca su temporada y su nombre para el encabezado. En privado no se pregunta nada. */
    void alPartir() {
        limpiar();
        final FuenteWeb.Video v = a.webVideo;
        if (v == null || v.id == null || a.privateNow) return;
        final int yo = vuelta;
        cargando = true;
        new Thread(() -> {
            long m = v.mal;
            if (m <= 0) try { m = AppGraph.Companion.get(a).getBiblioteca().malDeSitio(v.id); } catch (Exception ignored) { }
            final long fm = m;
            double ultimo = 0;
            for (double d : v.capitulos) ultimo = Math.max(ultimo, d);
            datos().serieLuego((int) m, v.numero, (int) ultimo, s -> a.h.post(() -> {
                if (yo != vuelta) return;
                mal = fm;
                Set<Integer> aqui = new HashSet<>();
                for (double d : v.capitulos) if (d == Math.rint(d)) aqui.add((int) d);
                if (mal > 0 && !aqui.isEmpty()) publicados.put((int) mal, aqui);
                serie = s;
                if (s == null) { cargarSitio(v.id, true); return; }
                for (Capitulos.Temporada t : s.getTemporadas()) if (t.getActual()) temporada = t.getProductionId();
                cargarTemporada(temporada);
                a.ponerTitulo();
                new Thread(() -> {   // Airi aprende si sigue en emisión, como con las que no están en tu catálogo
                    try { final FuenteWeb.Serie x = FuenteWeb.serie(v.id); if (x != null) a.h.post(() -> { if (yo == vuelta) a.guia.vioFicha(x); }); }
                    catch (Exception ignored) { }
                }, "emision").start();
            }));
        }, "capitulos").start();
    }

    private void cargarTemporada(final long id) {
        final int yo = vuelta;
        cargando = !deTemporada.containsKey(id);
        datos().deLuego(id, l -> {
            final Set<Integer> series = new LinkedHashSet<>();
            for (Capitulos.Capitulo c : l) if (c.getMal() > 0) series.add(c.getMal());
            final Map<Integer, Map<Integer, Motor.Avance>> av = new HashMap<>();
            for (int m : series) av.put(m, Motor.avances(a, m));
            a.h.post(() -> {
                if (yo != vuelta) return;
                cargando = false;
                deTemporada.put(id, l); avances.putAll(av);
                a.ponerTitulo(); alDia();
            });
            // Qué tiene AnimeAV1 de cada parte: puede tardar, y no hace esperar los nombres
            for (final int m : series) new Thread(() -> {
                final Motor.EnSitio e = Motor.publicados(m);
                if (e != null) a.h.post(() -> { if (yo == vuelta) { publicados.put(m, e.capitulos); alDia(); } });
            }, "publicados").start();
        });
    }

    /** Series que no están en tu catálogo: sus capítulos y otras temporadas, según AnimeAV1. */
    private void cargarSitio(final String clave, final boolean esLaDelVideo) {
        final int yo = vuelta;
        cargando = true;
        new Thread(() -> {
            FuenteWeb.Serie x = null;
            try { x = FuenteWeb.serie(clave); } catch (Exception ignored) { }   // sin red: queda lo que ya traía el video
            final FuenteWeb.Serie fx = x;
            a.h.post(() -> {
                if (yo != vuelta) return;
                cargando = false;
                if (fx != null) { mirada = fx; if (esLaDelVideo) { sitio = fx; a.guia.vioFicha(fx); } }
                else if (!esLaDelVideo) { a.toast("No pude leer esa temporada"); alDia(); return; }   // sigue la que estaba, con sus nombres
                sueltos.clear();
                alDia();
                final long m = fx != null && fx.mal > 0 ? fx.mal : esLaDelVideo ? mal : 0;
                if (m > 0) datos().sueltosLuego((int) m, l -> a.h.post(() -> {
                    if (yo != vuelta || mirada != fx) return;
                    for (Capitulos.Capitulo c : l) sueltos.put(c.getNumero(), c);
                    a.ponerTitulo(); alDia();
                }));
            });
        }, "serie").start();
    }

    /** { título, detalle } para los controles: «Serie» y «Temporada · Capítulo 5 · Nombre». */
    String[] cabecera() {
        String tx = a.title == null ? "" : a.title;
        FuenteWeb.Video v = a.webVideo;
        if (v == null || v.numero < 0) {
            int p = tx.indexOf(" · ");
            String d = p > 0 ? tx.substring(p + 3) : "";
            return new String[] { p > 0 ? tx.substring(0, p) : tx, d.matches("\\d+(\\.\\d+)?") ? "Capítulo " + d : d };
        }
        if (serie != null) {
            String t = "", n = "";
            for (Capitulos.Temporada x : serie.getTemporadas()) if (x.getActual()) {
                t = datos().temporadaCorta(serie.getTitulo(), x.getTitulo());
                List<Capitulos.Capitulo> l = deTemporada.get(x.getProductionId());
                if (l != null) for (Capitulos.Capitulo c : l) if (c.getEpisodio() == serie.getEpisodio()) n = c.getTitulo();
            }
            return new String[] { serie.getTitulo(), unir(t, "Capítulo " + serie.getEpisodio(), n) };
        }
        Capitulos.Capitulo c = mirada == sitio && v.numero == Math.rint(v.numero) ? sueltos.get((int) v.numero) : null;
        int p = tx.lastIndexOf(" · ");
        return new String[] { v.serie != null ? v.serie : p > 0 ? tx.substring(0, p) : tx, unir("Capítulo " + FuenteWeb.numero(v.numero), c == null ? "" : c.getTitulo()) };
    }
    static String unir(String... l) {
        StringBuilder s = new StringBuilder();
        for (String x : l) if (x != null && !x.trim().isEmpty()) s.append(s.length() == 0 ? "" : " · ").append(x.trim());
        return s.toString();
    }

    // ---------------------------------------------------------------- el panel

    void abrir() {
        inicio = -1;
        final long suya = actual();
        if (serie != null) { temporada = suya; cargarTemporada(suya); }   // lo visto y el avance, al día
        else if (mirada != sitio) { sueltos.clear(); mirada = sitio; cargarSitio(a.webVideo.id, true); }
        else if (sitio == null && !cargando && a.webVideo != null && a.webVideo.id != null && !a.privateNow) cargarSitio(a.webVideo.id, true);   // al partir no hubo red
        pintar(true);
    }
    private long actual() {
        if (serie != null) for (Capitulos.Temporada t : serie.getTemporadas()) if (t.getActual()) return t.getProductionId();
        return 0;
    }
    private boolean aLaVista() { return a.panel.getVisibility() == View.VISIBLE && TITULO.contentEquals(a.panelTitle.getText()); }
    private void alDia() { if (aLaVista()) pintar(false); }

    private List<Fila> armar() {
        List<Fila> out = new ArrayList<>();
        final FuenteWeb.Video v = a.webVideo;
        if (v == null) return out;
        final Map<String, JSONObject> recientes = a.recientes();   // una sola lectura: hay series de más de mil capítulos
        if (serie != null) {
            final Set<String> vistos = a.vistos(v.id);
            List<Capitulos.Capitulo> l = deTemporada.get(temporada);
            if (l == null) l = new ArrayList<>();
            boolean esta = temporada == actual();
            Map<Integer, String> motivos = datos().motivos(temporada, l, publicados);
            Set<Double> puestos = new HashSet<>(), enSitio = new HashSet<>();
            for (final Capitulos.Capitulo c : l) {
                Fila f = new Fila();
                f.orden = c.getEpisodio(); f.numero = String.valueOf(c.getEpisodio()); f.nombre = c.getTitulo(); f.minutos = c.getMinutos();
                f.imagen = c.getImagen() != null ? c.getImagen() : c.getMal() == mal ? captura(v, c.getNumero()) : null;
                f.visto = c.getVisto(); f.actual = esta && c.getEpisodio() == serie.getEpisodio();
                f.motivo = f.actual ? null : motivos.get(c.getEpisodio());
                Map<Integer, Motor.Avance> av = avances.get(c.getMal());
                Motor.Avance x = av == null ? null : av.get(c.getNumero());
                if (x != null && !x.terminado) { f.pos = x.posMs; f.dur = x.durMs; }
                f.abrir = () -> { if (c.getMal() == mal && v.capitulos.contains((double) c.getNumero())) a.irACapitulo(c.getNumero()); else a.abrirDeSerie(c.getMal(), c.getNumero()); };
                if (!c.getVisto() && f.motivo == null) {
                    final long temp = temporada;
                    f.textoMarcar = "Marcar vistos hasta aquí";
                    f.marcar = () -> a.biblioteca().marcarLuego(temp, c.getEpisodio(), m -> a.h.post(() -> {
                        a.toast(m == null ? "No cambió nada" : "Marcaste hasta el " + c.getEpisodio());
                        if (temp == temporada) cargarTemporada(temp);
                    }));
                }
                puestos.add(f.orden); if (c.getMal() == mal) enSitio.add((double) c.getNumero());
                out.add(f);
            }
            // Lo que AnimeAV1 tiene y tu catálogo no numera (especiales como el 6.5): también se puede ver
            if (esta) for (final double n : v.capitulos) {
                double orden = serie.getEpisodio() + n - v.numero;
                if (n < serie.getDesde() && serie.getDesde() > 1 || serie.getHasta() > 0 && n >= serie.getHasta()) continue;   // es de otra temporada: sale en la suya
                if (enSitio.contains(n) || !puestos.add(orden)) continue;
                Fila f = delSitio(v.id, n, captura(v, n), vistos, recientes); f.orden = orden; f.numero = FuenteWeb.numero(orden); f.actual = n == v.numero;
                marcable(f, v.id, n);
                f.abrir = () -> a.irACapitulo(n);
                out.add(f);
            }
        } else {
            final FuenteWeb.Serie s = mirada;
            boolean esta = s == null || s.id.equals(v.id);
            final String clave = esta ? v.id : s.id;
            final Set<String> vistos = a.vistos(clave);
            for (final double n : esta && !v.capitulos.isEmpty() ? v.capitulos : s == null ? new ArrayList<Double>() : s.capitulos) {
                Fila f = delSitio(clave, n, esta ? captura(v, n) : FuenteWeb.deClave(clave).imagenDe(s, n), vistos, recientes);
                Capitulos.Capitulo c = n == Math.rint(n) ? sueltos.get((int) n) : null;
                if (c != null) { f.nombre = c.getTitulo(); if (c.getImagen() != null) f.imagen = c.getImagen(); }
                f.actual = esta && n == v.numero;
                marcable(f, clave, n);
                f.abrir = () -> { if (clave.equals(v.id)) a.irACapitulo(n); else a.abrirPagina(FuenteWeb.enlace(clave, n), null); };
                out.add(f);
            }
        }
        Collections.sort(out, (x, y) -> Double.compare(x.orden, y.orden));
        return out;
    }

    /** Un capítulo que solo conoce el sitio: se marca o desmarca de a uno. */
    private void marcable(final Fila f, final String clave, final double n) {
        final boolean si = !f.visto;
        f.textoMarcar = si ? "Marcar como visto" : "Quitar la marca de visto";
        f.marcar = () -> { a.marcarVisto(clave, n, si); alDia(); };
    }

    /** Mantener apretado un capítulo (u OK en la tele): sus opciones. */
    private boolean opciones(final Fila f) {
        List<PlayerActivity.Item> l = new ArrayList<>();
        if (f.motivo == null && !f.actual) l.add(new PlayerActivity.Item(f.pos > 0 ? "Seguir viendo" : "Ver", false, () -> tocar(f)).con(Ui.Icon.PLAY, null));
        if (f.marcar != null) l.add(new PlayerActivity.Item(f.textoMarcar, false, f.marcar).con(f.visto ? Ui.Icon.CLOSE : Ui.Icon.CHECK, null));
        if (l.isEmpty()) return false;
        a.bump(); a.sheet(unir("Capítulo " + f.numero, f.nombre), l);
        return true;
    }

    private static Fila delSitio(String clave, double n, String imagen, Set<String> vistos, Map<String, JSONObject> recientes) {
        Fila f = new Fila();
        f.orden = n; f.numero = FuenteWeb.numero(n); f.imagen = imagen;
        JSONObject r = recientes.get(FuenteWeb.enlace(clave, n));
        f.visto = vistos.contains(FuenteWeb.numero(n)) || r != null && r.optBoolean("fin");
        if (r != null && !r.optBoolean("fin")) { f.pos = r.optLong("p"); f.dur = r.optLong("d"); }
        return f;
    }

    /** La captura de otro capítulo de la misma serie: AnimeAV1 las nombra por número. */
    static String captura(FuenteWeb.Video v, double n) {
        return v.captura == null ? null : v.captura.replaceFirst("/[^/]+\\.jpg$", "/" + FuenteWeb.numero(n) + ".jpg");
    }

    private void pintar(boolean nuevo) {
        final Object foco = nuevo ? null : marca(a.panelList.getFocusedChild() != null ? a.panelList.getFocusedChild() : a.panelCabeza.findFocus());
        final ScrollView sv = (ScrollView) a.panelList.getParent();
        if (!porCentrar && pendientes == 0) bajada = sv.getScrollY();   // si aún no se movió, sigue valiendo lo de antes
        if (nuevo) porCentrar = true;
        final int y = bajada, esta = ++pintadas; pendientes++;
        filas = armar(); imagenes.clear();
        a.vaciarPanel(TITULO);
        View temp = temporadas(foco);

        int yo = -1;
        for (int i = 0; i < filas.size(); i++) if (filas.get(i).actual) yo = i;
        boolean todas = filas.size() <= VENTANA;
        int de = todas ? 0 : Math.max(0, Math.min(inicio >= 0 ? inicio : Math.max(0, yo - ANTES), filas.size() - VENTANA)), hasta = Math.min(filas.size(), de + VENTANA);
        View elegida = null, primera = null, enfocada = temp;
        if (filas.isEmpty()) nota(cargando ? "Cargando los capítulos…" : "No encontré los capítulos de esta temporada.");
        if (!todas) { View v = accion("Ir al capítulo…", "ir", this::ir); if ("ir".equals(foco)) enfocada = v; }
        if (de > 0) { final int d = de; View v = accion("Ver los anteriores", "antes", () -> mover(d - VENTANA + 5)); if ("antes".equals(foco)) enfocada = v; }
        for (int i = de; i < hasta; i++) {
            View v = fila(filas.get(i));
            if (primera == null) primera = v;
            if (filas.get(i).actual) elegida = v;
            if (v.getTag().equals(foco)) enfocada = v;
        }
        if (hasta < filas.size()) { final int h = hasta; View v = accion("Ver los que siguen", "despues", () -> mover(h - 5)); if ("despues".equals(foco)) enfocada = v; }

        final View va = enfocada != null ? enfocada : elegida != null ? elegida : primera;
        final boolean parte = ubicar && !filas.isEmpty(), centrar = porCentrar || parte || foco == null && !a.movil;
        if (parte) { ubicar = false; porCentrar = true; }
        final View aqui = porCentrar ? elegida != null ? elegida : primera : va;
        a.verPanel(va);
        sv.setOnScrollChangeListener((v, x, ny, ox, oy) -> pedirImagenes());
        sv.post(() -> {
            pendientes--;
            if (esta != pintadas || !aLaVista()) return;
            if (centrar && aqui != null && aqui.getParent() == a.panelList) { porCentrar = false; sv.scrollTo(0, Math.max(0, aqui.getTop() - a.dp(90))); }
            else if (!centrar) sv.scrollTo(0, y);
            pedirImagenes();
        });
    }

    private void mover(int de) {
        inicio = Math.max(0, de);
        pintar(true);
        View v = a.panelList.getChildAt(Math.min(2, a.panelList.getChildCount() - 1));
        if (v != null && !a.movil) v.requestFocus();
        ((ScrollView) a.panelList.getParent()).post(() -> ((ScrollView) a.panelList.getParent()).scrollTo(0, 0));
    }
    private static Object marca(View v) { return v == null ? null : v.getTag(); }

    /** Solo las imágenes que se ven o están por verse: no se bajan sesenta de una vez. */
    private void pedirImagenes() {
        if (!aLaVista()) return;
        ScrollView sv = (ScrollView) a.panelList.getParent();
        int alto = sv.getHeight(), y = sv.getScrollY();
        if (alto <= 0) return;
        for (int i = imagenes.size() - 1; i >= 0; i--) {
            Object[] x = imagenes.get(i); View r = (View) x[0];
            if (r.getBottom() < y - alto / 2 || r.getTop() > y + alto * 3 / 2) continue;
            Images.into((ImageView) x[1], (String) x[2], Images.POSTER);
            imagenes.remove(i);
        }
    }

    /** Selector de temporada, arriba de la lista. Devuelve la que tenía el foco. */
    private View temporadas(Object foco) {
        List<Object[]> l = new ArrayList<>();   // { marca, nombre, elegida, acción }
        if (serie != null) for (final Capitulos.Temporada t : serie.getTemporadas()) {
            String c = datos().temporadaCorta(serie.getTitulo(), t.getTitulo());
            l.add(new Object[] { "t" + t.getProductionId(), c.isEmpty() ? t.getTitulo() : c, t.getProductionId() == temporada, (Runnable) () -> {
                if (temporada == t.getProductionId()) return;
                temporada = t.getProductionId(); inicio = -1; ubicar = true; cargarTemporada(temporada); pintar(false);
            } });
        } else if (sitio != null && !sitio.otras.isEmpty()) {
            l.add(new Object[] { "t" + sitio.id, sitio.titulo, mirada == sitio, (Runnable) () -> otra(sitio.id) });
            for (final String[] o : sitio.otras) l.add(new Object[] { "t" + o[0], o[1] + (o[2].isEmpty() ? "" : " · " + o[2]), mirada != null && o[0].equals(mirada.id), (Runnable) () -> otra(o[0]) });
        }
        if (l.size() < 2) return null;
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false); hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.setHorizontalFadingEdgeEnabled(true); hs.setFadingEdgeLength(a.dp(20));
        LinearLayout f = new LinearLayout(a); f.setPadding(a.dp(5), a.dp(4), a.dp(5), a.dp(4)); f.setClipChildren(false); f.setClipToPadding(false);
        hs.addView(f);
        View con = null, on = null;
        for (final Object[] x : l) {
            boolean si = (Boolean) x[2]; int color = PlayerActivity.TEXT, fondo = si ? Ui.ELEGIDO : Ui.FILA;
            TextView t = a.label((String) x[1], Ui.LABEL, color);
            t.setTypeface(a.monoB); t.setIncludeFontPadding(false); t.setGravity(Gravity.CENTER_VERTICAL);
            t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); t.setMaxWidth(a.dp(230));
            t.setPadding(a.dp(14), a.dp(9), a.dp(14), a.dp(9)); t.setMinHeight(a.dp(a.movil ? Ui.TOQUE : 40));
            GradientDrawable bg = Ui.box(fondo, Ui.R_FULL); t.setBackground(bg);
            Ui.focus(t, bg, fondo, Ui.R_FULL, Ui.R_FULL, Ui.SCALE_ROW, new TextView[] { t }, new int[] { color });
            t.setTag(x[0]); t.setSelected(si);
            t.setContentDescription("Temporada: " + x[1] + (si ? ", elegida" : ""));
            t.setOnClickListener(v -> { a.bump(); ((Runnable) x[3]).run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = a.dp(6);
            f.addView(t, lp);
            if (si) on = t;
            if (x[0].equals(foco)) con = t;
        }
        a.panelCabeza.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        a.panelCabeza.setVisibility(View.VISIBLE);
        final View ver = con != null ? con : on;
        if (ver != null) hs.post(() -> hs.scrollTo(Math.max(0, ver.getLeft() - a.dp(40)), 0));
        return con;
    }
    private void otra(String clave) {
        if (mirada != null && mirada.id.equals(clave)) return;
        inicio = -1; ubicar = true;
        cargarSitio(clave, clave.equals(sitio.id));
    }

    private void nota(String s) {
        TextView t = a.label(s, Ui.BODY, PlayerActivity.SUB); t.setPadding(a.dp(12), a.dp(14), a.dp(12), a.dp(14));
        a.panelList.addView(t);
    }

    private View accion(String s, String marca, final Runnable r) {
        TextView t = a.label(s, Ui.BODY, PlayerActivity.TEXT);
        t.setTypeface(a.monoB); t.setIncludeFontPadding(false); t.setGravity(Gravity.CENTER);
        t.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12)); t.setMinHeight(a.dp(a.movil ? Ui.TOQUE : 40));
        GradientDrawable bg = Ui.box(Ui.FILA, Ui.R_L); t.setBackground(bg);
        Ui.focus(t, bg, Ui.FILA, Ui.R_L, Ui.R_L, Ui.SCALE_ROW, new TextView[] { t }, new int[] { PlayerActivity.TEXT });
        t.setTag(marca); t.setOnClickListener(v -> { a.bump(); r.run(); });
        poner(t);
        return t;
    }
    private void poner(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, a.dp(3), 0, a.dp(3));
        a.panelList.addView(v, lp);
    }

    private void ir() {
        final List<Fila> l = filas;
        if (l.isEmpty()) return;
        a.closePanel();
        a.ask("Ir al capítulo", "Del " + l.get(0).numero + " al " + l.get(l.size() - 1).numero, "Número", false, s -> {
            String n = s.trim().replace(',', '.');
            for (Fila f : l) if (f.numero.equals(n)) { tocar(f); return; }
            a.toast(n.matches("\\d+(\\.\\d+)?") ? "No tengo el capítulo " + n : "Escribe solo el número");
        });
    }

    private void tocar(Fila f) {
        if (f.motivo != null) { a.toast(f.motivo); return; }
        a.closePanel();
        if (!f.actual) f.abrir.run();
    }

    /** Imagen con ▶, número, duración, nombre y avance: la misma fila de la ficha. */
    private View fila(final Fila f) {
        boolean medias = f.pos > 0 && f.dur > 0, sePuede = f.motivo == null;
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(a.dp(7), a.dp(7), a.dp(10), a.dp(7));
        final int fondo = f.actual ? Ui.ELEGIDO : Ui.FILA;
        GradientDrawable bg = Ui.box(fondo, Ui.R_L); r.setBackground(bg);

        FrameLayout pic = new FrameLayout(a); pic.setBackground(Ui.box(PlayerActivity.SURFACE, Ui.R_M)); pic.setClipToOutline(true);
        TextView num = a.label(f.numero, Ui.TITLE_L, PlayerActivity.SUB); num.setTypeface(a.monoB); num.setGravity(Gravity.CENTER);
        ImageView iv = new ImageView(a); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (!sePuede || f.actual) pic.addView(num, new FrameLayout.LayoutParams(-1, -1));   // con ▶ encima no se leería: el número va al lado
        pic.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        if (f.visto && !f.actual) { View s = new View(a); s.setBackgroundColor(0x66000000); pic.addView(s, new FrameLayout.LayoutParams(-1, -1)); }
        if (sePuede && !f.actual) {
            View p = Ui.icon(a, Ui.Icon.PLAY, PlayerActivity.TEXT, 16); p.setBackground(Ui.box(Ui.SOBRE_IMAGEN, Ui.R_FULL));
            pic.addView(p, new FrameLayout.LayoutParams(a.dp(34), a.dp(34), Gravity.CENTER));
        }
        if (medias) {
            final float k = Math.min(1f, f.pos / (float) f.dur);
            View riel = new View(a); riel.setBackgroundColor(0x66FFFFFF); pic.addView(riel, new FrameLayout.LayoutParams(-1, a.dp(4), Gravity.BOTTOM));
            View av = new View(a); av.setBackgroundColor(PlayerActivity.ACCENT); av.setPivotX(0); av.setScaleX(k); pic.addView(av, new FrameLayout.LayoutParams(-1, a.dp(4), Gravity.BOTTOM));
        }
        r.addView(pic, new LinearLayout.LayoutParams(a.dp(120), a.dp(68)));

        LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(a.dp(12), 0, 0, 0);
        boolean sinNombre = f.nombre == null || f.nombre.trim().isEmpty();
        String cap = "Capítulo " + f.numero, estado = f.actual ? "viendo ahora" : medias ? "vas en " + PlayerActivity.time(f.pos) : f.visto ? "visto" : "";
        String arriba = unir(sinNombre ? "" : cap, f.actual || f.minutos == null ? "" : f.minutos + " min", estado);
        int c1 = f.actual || medias || f.visto ? PlayerActivity.ACCENT : PlayerActivity.SUB, c2 = sePuede ? PlayerActivity.TEXT : PlayerActivity.SUB;
        TextView t1 = a.label(arriba, Ui.CAPTION, c1); t1.setTypeface(a.monoB); t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
        TextView t2 = a.label(sinNombre ? cap : f.nombre.trim(), Ui.BODY, c2); t2.setTypeface(a.monoB); t2.setMaxLines(2); t2.setEllipsize(TextUtils.TruncateAt.END);
        if (!arriba.isEmpty()) col.addView(t1);
        col.addView(t2);
        TextView t3 = a.label(sePuede ? "" : f.motivo, Ui.CAPTION, PlayerActivity.SUB);
        if (!sePuede) col.addView(t3);
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

        Ui.focus(r, bg, fondo, Ui.R_L, Ui.R_L, Ui.SCALE_ROW, new TextView[] { t1, t2, t3 }, new int[] { c1, c2, PlayerActivity.SUB });
        r.setTag("c" + f.orden);
        r.setContentDescription(unir(cap, sinNombre ? "" : f.nombre, estado, f.motivo));
        r.setOnClickListener(v -> { a.bump(); tocar(f); });
        r.setOnLongClickListener(v -> opciones(f));
        poner(r);
        if (f.imagen != null) imagenes.add(new Object[] { r, iv, f.imagen });
        return r;
    }
}
