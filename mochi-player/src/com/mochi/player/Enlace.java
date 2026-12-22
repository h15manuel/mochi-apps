package com.mochi.player;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 5.6: reconoce los enlaces de video de las redes (Facebook, TikTok, Instagram, X, Vimeo, Streamable) y dice cuál
 * es la página del reproductor OFICIAL para insertar de cada una. Esa página se ve en {@link VideoRed}.
 * Sin nada de Android, para probarlo suelto: qa/PruebaEnlace.java.
 * El enlace viene de afuera: el sitio se compara por dominio exacto o subdominio, siempre por https, y del enlace solo se
 * usan el número o código del video (letras, números, - y _), nunca el texto tal cual.
 */
final class Enlace {
    enum Red {
        FACEBOOK("Facebook", "facebook.com", "fb.watch", "fb.com", "fb.me"),
        TIKTOK("TikTok", "tiktok.com"),
        INSTAGRAM("Instagram", "instagram.com", "instagr.am"),
        X("X", "x.com", "twitter.com"),
        VIMEO("Vimeo", "vimeo.com"),
        STREAMABLE("Streamable", "streamable.com");
        final String nombre; final String[] sitios;
        Red(String n, String... s) { nombre = n; sitios = s; }
        boolean es(String host) { return enDominio(host, sitios); }
    }

    final Red red;
    /** Código del video; null si el enlace es corto o de compartir y hay que preguntar adónde lleva ({@link #resolver}). */
    final String id;
    /** El enlace limpio, siempre igual para el mismo video: con este se guarda en el historial. */
    final String pagina;
    /** Página del reproductor oficial; null si todavía no se sabe el video. */
    final String reproductor;

    private Enlace(Red r, String id, String pagina, String reproductor) { red = r; this.id = id; this.pagina = pagina; this.reproductor = reproductor; }

    boolean falta() { return reproductor == null; }
    String titulo() {
        String quien = red == Red.TIKTOK ? grupo("^https://www\\.tiktok\\.com/(@[A-Za-z0-9._-]+)/.*", pagina) : null;   // TikTok no publica el título sin cuenta
        return quien == null ? "Video de " + red.nombre : quien + " · TikTok";
    }
    /** La otra dirección pública del mismo video (Facebook tiene dos: reel y watch). */
    String otraPagina() { return red == Red.FACEBOOK && id != null ? pagina.contains("/reel/") ? "https://www.facebook.com/watch/?v=" + id : "https://www.facebook.com/reel/" + id : pagina; }
    /** Por dónde pasó el último resolver(), sin parámetros: para el registro. */
    static volatile String rastro = "";

    // ---------------------------------------------------------------- limpiar lo pegado

    private static final Pattern HTTP = Pattern.compile("(?i)https?://"), URL_ = Pattern.compile("(?i)(https?|rtsp|ftp)://\\S+");

    /** El primer enlace de un texto, sin lo que venga pegado antes o después; null si no hay. */
    static String primero(String texto) {
        if (texto == null) return null;
        Matcher m = URL_.matcher(texto);
        return m.find() ? cortar(m.group()) : null;
    }

    /** Un enlace que ya llegó como tal: solo se toca si trae otro pegado, si es de una red o si es un texto con un enlace adentro. */
    static String limpiar(String u) {
        if (u == null) return null;
        u = u.trim();
        if (u.indexOf('|') >= 0) return u;   // «url|Cabecera=valor»
        if (!u.matches("(?is)^[a-z][a-z0-9+.-]*:.*") && !u.toLowerCase(Locale.ROOT).startsWith("www.")) { String p = primero(u); return p == null ? u : p; }
        if (!HTTP.matcher(u).lookingAt()) return u;
        if (red(host(u)) != null) return primero(u);
        int k = otroPegado(u);
        return k > 0 ? u.substring(0, k) : u;
    }

    private static String cortar(String u) {
        int k = otroPegado(u);
        if (k > 0) u = u.substring(0, k);
        while (u.length() > 10) {   // comillas y puntuación del mensaje
            char c = u.charAt(u.length() - 1);
            if (".,;:!?\"'»”’>*…".indexOf(c) >= 0 || c == ')' && u.indexOf('(') < 0 || c == ']' && u.indexOf('[') < 0) u = u.substring(0, u.length() - 1);
            else break;
        }
        return u;
    }

    /** Dónde empieza un segundo enlace pegado al primero. Uno que va dentro del primero a propósito (proxy.com/https://…, ?url=https://…) no cuenta. */
    private static int otroPegado(String u) {
        Matcher m = HTTP.matcher(u);
        boolean conocida = red(host(u)) != null;
        while (m.find()) {
            int k = m.start();
            if (k == 0) continue;
            char antes = u.charAt(k - 1);
            if (antes == '=') continue;
            if (antes != '/' || conocida || String.valueOf(host(u)).equals(host(u.substring(k)))) return k;
        }
        return -1;
    }

    // ---------------------------------------------------------------- reconocer

    private static final Pattern PARTES = Pattern.compile("(?i)^https?://([^/?#\\\\]+)([^?#]*)(?:\\?([^#]*))?.*", Pattern.DOTALL);

    /** Dominio en minúsculas; null si no es un http(s) normal (con usuario, puerto raro o caracteres extraños no se acepta). */
    static String host(String u) {
        Matcher m = PARTES.matcher(u == null ? "" : u);
        if (!m.matches()) return null;
        String h = m.group(1).toLowerCase(Locale.ROOT);
        if (h.endsWith(":443")) h = h.substring(0, h.length() - 4);
        return h.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+") ? h : null;
    }
    static boolean enDominio(String h, String... sitios) {
        if (h != null) for (String d : sitios) if (h.equals(d) || h.endsWith("." + d)) return true;
        return false;
    }
    static Red red(String host) { for (Red r : Red.values()) if (r.es(host)) return r; return null; }

    /** Las salidas de Facebook e Instagram (l.facebook.com, lm., /l.php) llevan a cualquier parte: no son un video y no se siguen. */
    static boolean salida(String u) {
        String h = host(u);
        if (!enDominio(h, "facebook.com", "instagram.com", "fb.com")) return false;
        Matcher m = PARTES.matcher(u); m.matches();
        return h.matches("lm?\\..*") || m.group(2).toLowerCase(Locale.ROOT).matches("/l\\.php/?");
    }

    private static final String[] NO_STREAMABLE = { "login", "signup", "pricing", "about", "terms", "privacy", "upload", "support" };

    /** null si no es un video de una red conocida (una portada, un perfil…): eso se abre como cualquier página. */
    static Enlace de(String u) {
        String h = host(u);
        Red r = red(h);
        if (r == null || salida(u)) return null;
        Matcher m = PARTES.matcher(u); m.matches();
        String p = m.group(2), q = m.group(3) == null ? "" : m.group(3), x;
        switch (r) {
            case FACEBOOK:
                if (enDominio(h, "fb.watch", "fb.me", "fb.com") && !p.matches("/(reel|watch|share)/.*")) {
                    x = grupo("^/([A-Za-z0-9_-]{4,40})/?$", p);
                    return x == null ? null : new Enlace(r, null, "https://" + h + "/" + x + "/", null);
                }
                if ((x = grupo("^/share/((?:[vrp]/)?[A-Za-z0-9_-]{5,40})/?$", p)) != null) return new Enlace(r, null, "https://www.facebook.com/share/" + x + "/", null);
                if ((x = grupo("^/reels?/(\\d{5,25})(?:/.*)?$", p)) != null) return facebook(x, "https://www.facebook.com/reel/" + x);
                if ((x = grupo("^/[A-Za-z0-9.%_-]+/videos/(?:[^/]+/)?(\\d{5,25})/?$", p)) != null) return facebook(x, "https://www.facebook.com/watch/?v=" + x);
                if (p.matches("/(watch(/live)?|video\\.php|video/embed)/?") && (x = numero(q, "v", "video_id")) != null) return facebook(x, "https://www.facebook.com/watch/?v=" + x);
                if (p.equals("/plugins/video.php")) { String d = dato(q, "href"); Enlace e = d == null || d.contains("/plugins/") ? null : de(d); return e != null && e.red == r ? e : null; }
                return null;
            case TIKTOK:
                if ((x = grupo("^/(?:@[^/]*/video|v|embed(?:/v\\d)?|player/v1|share/video)/(\\d{8,25})(?:\\.html)?/?$", p)) != null) {
                    String quien = grupo("^/(@[A-Za-z0-9._-]{1,40})/.*", p);
                    return new Enlace(r, x, "https://www.tiktok.com/" + (quien == null ? "@" : quien) + "/video/" + x,
                            "https://www.tiktok.com/player/v1/" + x + "?autoplay=1&controls=0&progress_bar=0&play_button=0&volume_control=0&fullscreen_button=0&timestamp=0&music_info=0&description=0&rel=0");
                }
                if (enDominio(h, "vm.tiktok.com", "vt.tiktok.com")) x = grupo("^/([A-Za-z0-9]{5,20})/?$", p); else { x = grupo("^/(t/[A-Za-z0-9]{5,20})/?$", p); h = "www.tiktok.com"; }
                return x == null ? null : new Enlace(r, null, "https://" + h + "/" + x + "/", null);
            case INSTAGRAM:
                if ((x = grupo("^/share/((?:(?:reel|p|tv)/)?[A-Za-z0-9_-]{5,40})/?$", p)) != null) return new Enlace(r, null, "https://www.instagram.com/share/" + x + "/", null);
                if ((x = grupo("^/(?:[A-Za-z0-9._]+/)?(?:reels?|p|tv)/([A-Za-z0-9_-]{5,40})(?:/.*)?$", p)) != null) {
                    String tipo = p.matches("^/(?:[A-Za-z0-9._]+/)?p/.*") ? "p" : "reel", pag = "https://www.instagram.com/" + tipo + "/" + x + "/";
                    return new Enlace(r, x, pag, pag + "embed/");
                }
                return null;
            case X:
                x = grupo("^/(?:[A-Za-z0-9_]{1,20}|i(?:/web)?)/status(?:es)?/(\\d{5,25})(?:/.*)?$", p);
                return x == null ? null : new Enlace(r, x, "https://x.com/i/status/" + x, "https://platform.twitter.com/embed/Tweet.html?theme=dark&dnt=true&id=" + x);
            case VIMEO: {
                x = grupo("^/(?:video/|channels/[^/]+/|groups/[^/]+/videos/)?(\\d{5,15})(?:/.*)?$", p);
                if (x == null) return null;
                String clave = grupo("^/\\d+/([0-9a-f]{6,20})/?$", p); if (clave == null) { clave = dato(q, "h"); if (clave != null && !clave.matches("[0-9a-f]{6,20}")) clave = null; }   // videos «solo con el enlace»
                return new Enlace(r, x, "https://vimeo.com/" + x + (clave == null ? "" : "/" + clave), "https://player.vimeo.com/video/" + x + "?autoplay=1&dnt=1" + (clave == null ? "" : "&h=" + clave));
            }
            default:
                x = grupo("^/(?:[eos]/)?([a-z0-9]{3,10})/?$", p);
                if (x != null) for (String n : NO_STREAMABLE) if (n.equals(x)) return null;
                return x == null ? null : new Enlace(r, x, "https://streamable.com/" + x, "https://streamable.com/e/" + x + "?autoplay=1");
        }
    }

    private static Enlace facebook(String id, String pagina) {
        return new Enlace(Red.FACEBOOK, id, pagina, "https://www.facebook.com/plugins/video.php?href=" + codificar(pagina) + "&show_text=false&autoplay=true&mute=0");
    }

    private static String grupo(String re, String s) { Matcher m = Pattern.compile(re).matcher(s); return m.matches() ? m.group(1) : null; }
    private static String dato(String q, String... claves) {
        for (String par : q.split("&")) for (String c : claves) if (par.startsWith(c + "=")) try { return URLDecoder.decode(par.substring(c.length() + 1), "UTF-8"); } catch (Exception e) { return null; }
        return null;
    }
    private static String numero(String q, String... claves) { String v = dato(q, claves); return v != null && v.matches("\\d{5,25}") ? v : null; }
    static String codificar(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return ""; } }

    // ---------------------------------------------------------------- enlaces cortos

    static final int SALTOS = 4;

    /**
     * Sigue a mano un enlace corto o de compartir hasta dar con el video: hasta 4 saltos, sin salir de los sitios de esa red, solo https
     * y sin bajar la página (basta la dirección a la que manda). null si no lleva a un video. Usa la red: fuera del hilo principal.
     */
    static Enlace resolver(Enlace e) throws IOException {
        rastro = "";
        long fin = System.nanoTime() + 15_000_000_000L;
        for (int i = 0; e != null && e.falta(); i++) {
            if (i >= SALTOS || System.nanoTime() > fin) return null;
            String a = destino(e.pagina);
            if (a == null) return null;
            Enlace n = seguir(e.red, a);
            if (n == null || n.falta() && n.pagina.equals(e.pagina)) return null;
            e = n;
        }
        return e;
    }
    /** Adónde manda un salto: tiene que ser de la misma red. Si manda a iniciar sesión, igual dice qué video era (el reproductor oficial dirá si es público). */
    static Enlace seguir(Red r, String a) {
        if (!r.es(host(a))) return null;
        Enlace n = de(a);
        if (n == null) {
            Matcher m = PARTES.matcher(a);
            String d = m.matches() && m.group(2).matches("/(login|accounts/login)(\\.php)?/?") && m.group(3) != null ? dato(m.group(3), "next") : null;
            if (d != null && d.startsWith("/")) d = "https://" + host(a) + d;
            if (d != null && r.es(host(d))) n = de(d);
        }
        return n;
    }
    private static String destino(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(6000); c.setReadTimeout(6000);
            int k = c.getResponseCode();
            String l = c.getHeaderField("Location");
            rastro += (rastro.isEmpty() ? "" : " · ") + k + (l == null ? "" : " → " + l.replaceAll("[?#].*", ""));
            return k >= 300 && k < 400 && l != null ? new URL(new URL(u), l).toString() : null;
        } finally { c.disconnect(); }
    }

    /** Dónde preguntar el título sin cuenta ni clave; null si la red no lo ofrece (Facebook e Instagram piden cuenta de desarrollador). */
    String oembed() {
        String u = codificar(pagina);
        switch (red) {
            case TIKTOK: return "https://www.tiktok.com/oembed?url=" + u;
            case VIMEO: return "https://vimeo.com/api/oembed.json?url=" + u;
            case STREAMABLE: return "https://api.streamable.com/oembed.json?url=" + u;
            default: return null;
        }
    }

    /** Baja la respuesta de oembed() (texto corto, con tope). Usa la red. */
    static String bajar(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        try {
            c.setConnectTimeout(5000); c.setReadTimeout(5000);
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = c.getInputStream()) {
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0 && o.size() < 256 * 1024;) o.write(b, 0, n);
            }
            return o.toString("UTF-8");
        } finally { c.disconnect(); }
    }
}
