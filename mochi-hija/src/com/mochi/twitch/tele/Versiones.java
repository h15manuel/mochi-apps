package com.mochi.twitch.tele;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Elegir la versión nueva de Mochi Hija entre las publicadas y juntar qué trae (Java puro: pruebas en pruebas/versiones).
 * Lo que llega viene de internet: solo se aceptan etiquetas, direcciones y huellas con la forma exacta, y texto con tope.
 */
final class Versiones {
    static final String DESDE = "https://github.com/h15manuel/mochi-apps/releases/download/";
    static final long PESO_MAXIMO = 60L << 20;
    private static final Pattern ETIQUETA = Pattern.compile("mochi-hija-(\\d{1,4}(?:\\.\\d{1,4}){1,3})-b(\\d{1,6})");

    /** Una versión publicada, como viene en la ficha. */
    static final class Publicada {
        final String etiqueta, notas, url, huella;
        final long peso;
        Publicada(String etiqueta, String notas, String url, String huella, long peso) {
            this.etiqueta = etiqueta; this.notas = notas == null ? "" : notas; this.url = url == null ? "" : url;
            this.huella = huella == null ? "" : huella; this.peso = peso;
        }
        String nombre() { Matcher m = ETIQUETA.matcher(etiqueta); return m.matches() ? m.group(1) : ""; }
        private int numero() { Matcher m = ETIQUETA.matcher(etiqueta); return m.matches() ? Integer.parseInt(m.group(2)) : 0; }
        String sha256() { return huella.startsWith("sha256:") ? huella.substring(7).toLowerCase(java.util.Locale.US) : ""; }
        private boolean seBaja() {
            return url.startsWith(DESDE + etiqueta + "/") && url.endsWith(".apk") && peso > 0 && peso <= PESO_MAXIMO && sha256().matches("[0-9a-f]{64}");
        }
    }

    /** Qué trae una versión. */
    static final class Notas {
        final String version;
        final List<String> cambios;
        Notas(String version, List<String> cambios) { this.version = version; this.cambios = cambios; }
    }

    /** La más nueva que se puede instalar encima de [tengo], o null. */
    static Publicada elegir(List<Publicada> todas, String tengo) {
        Publicada mejor = null;
        for (Publicada p : todas)
            if (!p.nombre().isEmpty() && p.seBaja() && comparar(p.nombre(), tengo) > 0 && (mejor == null || masNueva(p, mejor))) mejor = p;
        return mejor;
    }

    /** Lo que cambia desde [tengo] hasta [hasta]: una entrada por versión, de la más nueva a la más vieja. */
    static List<Notas> pendientes(List<Publicada> todas, String tengo, Publicada hasta) {
        List<Publicada> l = new ArrayList<>();
        for (Publicada p : todas) if (!p.nombre().isEmpty() && comparar(p.nombre(), tengo) > 0 && !masNueva(p, hasta)) l.add(p);
        l.sort((a, b) -> masNueva(a, b) ? -1 : masNueva(b, a) ? 1 : 0);
        List<Notas> r = new ArrayList<>();
        for (Publicada p : l) {
            if (r.size() == 8) break;
            if (r.isEmpty() || !r.get(r.size() - 1).version.equals(p.nombre())) r.add(new Notas(p.nombre(), cambios(p.notas)));
        }
        return r;
    }

    /** Solo las líneas «- …», como texto simple. */
    static List<String> cambios(String texto) {
        List<String> r = new ArrayList<>();
        for (String l : texto.split("\n")) {
            l = l.trim();
            if (!l.startsWith("- ")) continue;
            l = l.substring(2).replaceAll("\\p{Cntrl}", "").replace("**", "").replace("`", "").trim();
            if (l.isEmpty()) continue;
            r.add(l.length() > 180 ? l.substring(0, 179).trim() + "…" : l);
            if (r.size() == 12) break;
        }
        return r;
    }

    private static boolean masNueva(Publicada a, Publicada b) {
        int c = comparar(a.nombre(), b.nombre());
        return c > 0 || c == 0 && a.numero() > b.numero();
    }

    /** «3.9» es más vieja que «3.10»: número por número. */
    static int comparar(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = parte(x, i) - parte(y, i);
            if (d != 0) return d;
        }
        return 0;
    }
    private static int parte(String[] v, int i) { try { return i < v.length ? Integer.parseInt(v[i]) : 0; } catch (NumberFormatException e) { return 0; } }
}
