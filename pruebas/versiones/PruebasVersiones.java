package com.mochi.twitch.tele;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class PruebasVersiones {
    static int bien, mal;
    static void ok(String que, boolean v) { if (v) bien++; else { mal++; System.out.println("FALLA: " + que); } }

    static final String H = "sha256:" + String.join("", Collections.nCopies(64, "a"));
    static Versiones.Publicada p(String tag, String notas, String url, String h, long peso) { return new Versiones.Publicada(tag, notas, url, h, peso); }
    static Versiones.Publicada buena(String v, int b, String notas) {
        String t = "mochi-hija-" + v + "-b" + b;
        return p(t, notas, Versiones.DESDE + t + "/MochiHija.apk", H, 280_000);
    }
    static String elige(String tengo, Versiones.Publicada... l) { Versiones.Publicada v = Versiones.elegir(Arrays.asList(l), tengo); return v == null ? null : v.nombre(); }

    public static void main(String[] a) {
        ok("3.10 es más nueva que 3.9", "3.10.0".equals(elige("3.9.0", buena("3.9.5", 9, ""), buena("3.10.0", 10, ""))));
        ok("la misma no se ofrece", elige("3.18.0", buena("3.18.0", 200, "")) == null);
        ok("una más vieja no se ofrece", elige("3.18.0", buena("3.17.2", 900, "")) == null);
        ok("lista vacía", elige("3.18.0") == null);
        String t = "mochi-hija-9.0.0-b1", u = Versiones.DESDE + t + "/x.apk";
        ok("otra app", elige("3.0", p("mochi-tv-9.0-b1", "", Versiones.DESDE + "mochi-tv-9.0-b1/x.apk", H, 5)) == null);
        ok("de prueba", elige("3.0", p("prueba-mochi-hija-9.0.0-b1", "", Versiones.DESDE + "prueba-mochi-hija-9.0.0-b1/x.apk", H, 5)) == null);
        ok("otro sitio", elige("3.0", p(t, "", "https://github.com.malo.cl/x.apk", H, 5)) == null);
        ok("sin https", elige("3.0", p(t, "", u.replace("https", "http"), H, 5)) == null);
        ok("dirección de otra versión", elige("3.0", p(t, "", Versiones.DESDE + "mochi-hija-1.0-b1/x.apk", H, 5)) == null);
        ok("sin huella", elige("3.0", p(t, "", u, "", 5)) == null);
        ok("huella corta", elige("3.0", p(t, "", u, "sha256:abc", 5)) == null);
        ok("sin peso", elige("3.0", p(t, "", u, H, 0)) == null);
        ok("gigante", elige("3.0", p(t, "", u, H, Versiones.PESO_MAXIMO + 1)) == null);
        ok("número gigante no rompe", elige("3.0", p("mochi-hija-99999999999.0-b1", "", u, H, 5)) == null);
        ok("con todo bien sí", "9.0.0".equals(elige("3.0", p(t, "", u, H, 5))));

        List<Versiones.Publicada> l = Arrays.asList(buena("3.18.0", 5, "- b"), buena("3.19.0", 7, "3.19.0\n- **c**\n\nCommit x"), buena("3.15.0", 1, "- vieja"), buena("3.19.0", 6, "- repetida"), p("mochi-hija-3.18.1-b6", "- solo notas", "", "", 0));
        List<Versiones.Notas> n = Versiones.pendientes(l, "3.15.0", Versiones.elegir(l, "3.15.0"));
        ok("junta las saltadas, de nueva a vieja", n.size() == 3 && n.get(0).version.equals("3.19.0") && n.get(1).version.equals("3.18.1") && n.get(2).version.equals("3.18.0"));
        ok("solo las líneas con guion y sin adornos", n.get(0).cambios.equals(Collections.singletonList("c")));
        ok("tope de largo", Versiones.cambios("- " + String.join("", Collections.nCopies(500, "x"))).get(0).length() == 180);
        ok("tope de cantidad", Versiones.cambios(String.join("", Collections.nCopies(50, "- y\n"))).size() == 12);
        ok("sin caracteres raros", Versiones.cambios("- a\u0007b").get(0).equals("ab"));
        System.out.println(bien + " bien, " + mal + " mal");
        if (mal > 0) System.exit(1);
    }
}
