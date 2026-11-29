package com.casita.player;

import android.content.Context;
import android.net.Uri;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Catálogo de películas y series: el modelo de datos y la capa {@link CatalogProvider}.
 *
 * La pantalla ({@link CatalogScreen}) solo conoce esta interfaz; no sabe de qué servicio vienen los datos.
 * Un proveedor real debe usar una API que Nacho esté autorizado a usar, con su documentación oficial:
 * nada de raspar páginas web ni sacar enlaces de reproductores incrustados («embed»).
 *
 * Reglas para cualquier proveedor:
 * - {@link CatalogProvider#sources} solo devuelve URL DIRECTAS que la API entrega como reproducibles (HLS, DASH o MP4).
 * - La calidad ({@link Source#height}) se informa solo si la API la declara. Nunca se deduce del nombre o número
 *   de un servidor («Servidor 4» no quiere decir 4K).
 * - Las credenciales de la API NO van en el repositorio: se cargan en el aparato (ver mochi-player/CATALOGO.md).
 * - Todos los métodos de red se llaman fuera del hilo principal (la pantalla ya lo hace).
 */
final class Catalog {
    private Catalog() { }

    enum Kind { MOVIE, SERIES }

    /** Formatos que el reproductor actual abre bien. */
    enum Format { HLS, DASH, MP4 }

    /** Un resultado de búsqueda: una película o una serie. */
    static final class Title {
        final String id, name, imageUrl, overview;
        final int year;      // 0 = la API no lo dice
        final Kind kind;
        Title(String id, String name, int year, Kind kind, String imageUrl, String overview) {
            this.id = id; this.name = name; this.year = year; this.kind = kind; this.imageUrl = imageUrl; this.overview = overview;
        }
    }

    static final class Season {
        final String id, name;
        final int number;
        Season(String id, int number, String name) { this.id = id; this.number = number; this.name = name; }
    }

    static final class Episode {
        final String id, name, imageUrl;
        final int season, number;
        final long durationMs;  // 0 = la API no lo dice
        Episode(String id, int season, int number, String name, long durationMs, String imageUrl) {
            this.id = id; this.season = season; this.number = number; this.name = name; this.durationMs = durationMs; this.imageUrl = imageUrl;
        }
    }

    /** Una opción de reproducción que entrega el proveedor autorizado. */
    static final class Source {
        final String label;        // tal como lo nombra la API (idioma, versión…); se muestra sin interpretar
        final String url;          // URL directa al manifiesto o al archivo
        final Format format;       // declarado por la API; null = se deduce SOLO por la extensión de la URL
        final Map<String, String> headers;  // cabeceras que la API exige para reproducir (p. ej. un token de corta vida)
        final int height;          // alto en píxeles SOLO si la API lo declara; 0 = no se sabe
        final String language;     // si la API lo declara; null si no
        Source(String label, String url, Format format, Map<String, String> headers, int height, String language) {
            this.label = label; this.url = url; this.format = format;
            this.headers = headers == null ? Collections.<String, String>emptyMap() : Collections.unmodifiableMap(new LinkedHashMap<>(headers));
            this.height = height; this.language = language;
        }
    }

    /** Error para mostrar en pantalla. notConfigured: falta la API o sus credenciales. */
    static final class CatalogException extends Exception {
        final boolean notConfigured;
        CatalogException(String userMessage, boolean notConfigured) { super(userMessage); this.notConfigured = notConfigured; }
        CatalogException(String userMessage, Throwable cause) { super(userMessage, cause); this.notConfigured = false; }
    }

    /** Fuente de datos del catálogo. La interfaz no depende de ningún servicio en particular. */
    interface CatalogProvider {
        /** Nombre para mostrar («Mi servicio»). */
        String name();
        /** true si tiene todo lo necesario (documentación implementada y credenciales cargadas en el aparato). */
        boolean isConfigured();
        /** Busca por título. Lista vacía = sin resultados. */
        List<Title> search(String query) throws CatalogException;
        /** Temporadas de una serie. */
        List<Season> seasons(Title series) throws CatalogException;
        /** Episodios de una temporada. */
        List<Episode> episodes(Title series, Season season) throws CatalogException;
        /** Opciones de reproducción de una película (episode == null) o de un episodio. */
        List<Source> sources(Title title, Episode episode) throws CatalogException;
    }

    /** El proveedor en uso. Hoy no hay ninguno autorizado configurado: queda la integración pendiente. */
    static CatalogProvider current(Context c) {
        return new Pending();
    }

    /**
     * Integración pendiente: no inventa endpoints ni datos. Hace que la pantalla muestre
     * «Catálogo sin configurar» hasta que se conecte una API autorizada.
     */
    static final class Pending implements CatalogProvider {
        static final String WHY = "Todavía no hay un catálogo conectado.\nFalta la API autorizada y sus credenciales.";
        @Override public String name() { return "Sin configurar"; }
        @Override public boolean isConfigured() { return false; }
        @Override public List<Title> search(String q) throws CatalogException { throw new CatalogException(WHY, true); }
        @Override public List<Season> seasons(Title s) throws CatalogException { throw new CatalogException(WHY, true); }
        @Override public List<Episode> episodes(Title s, Season x) throws CatalogException { throw new CatalogException(WHY, true); }
        @Override public List<Source> sources(Title t, Episode e) throws CatalogException { throw new CatalogException(WHY, true); }
    }

    // ---------------------------------------------------------------- validación antes de reproducir

    /** Formato efectivo: el que declara la API o, si no declara, el de la extensión. null = no compatible. */
    static Format formatOf(Source s) {
        if (s.format != null) return s.format;
        String path = String.valueOf(Uri.parse(s.url).getPath()).toLowerCase(Locale.ROOT);
        if (path.endsWith(".m3u8")) return Format.HLS;
        if (path.endsWith(".mpd")) return Format.DASH;
        if (path.endsWith(".mp4") || path.endsWith(".m4v")) return Format.MP4;
        return null;
    }

    /** null si se puede abrir en el reproductor; si no, el motivo para mostrar. */
    static String whyNotPlayable(Source s) {
        if (s == null || s.url == null || s.url.trim().isEmpty()) return "El catálogo no entregó un enlace.";
        String scheme = String.valueOf(Uri.parse(s.url.trim()).getScheme()).toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) return "El enlace no es directo (http/https).";
        if (formatOf(s) == null) return "Formato no compatible: el reproductor abre HLS, DASH o MP4.";
        return null;
    }

    /** Tipo MIME para el reproductor (lo usa como pista, igual que un enlace abierto desde otra app). */
    static String mimeOf(Format f) {
        switch (f) {
            case HLS: return "application/x-mpegURL";
            case DASH: return "application/dash+xml";
            default: return "video/mp4";
        }
    }

    /** Texto de una opción: la etiqueta de la API y solo los datos que la API declara. */
    static String describe(Source s) {
        StringBuilder b = new StringBuilder(s.label == null || s.label.trim().isEmpty() ? "Opción" : s.label.trim());
        Format f = formatOf(s);
        if (f != null) b.append(" · ").append(f == Format.MP4 ? "MP4" : f.name());
        if (s.height > 0) b.append(" · ").append(s.height).append('p');
        if (s.language != null && !s.language.isEmpty()) b.append(" · ").append(s.language);
        return b.toString();
    }
}
