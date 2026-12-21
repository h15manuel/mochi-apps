package com.mochi.twitch.tele;

import java.security.KeyPair;

/** Ataques a la vinculación (protocolo 24). Se corre con pruebas/vinculo/correr.sh; termina con error si algo falla. */
public class Pruebas {
    static int bien, mal;
    interface P { void run() throws Exception; }
    static void ok(String n, boolean v) { if (v) bien++; else { mal++; System.out.println("FALLA: " + n); } }
    static void falla(String n, P p) { try { p.run(); ok(n, false); } catch (Exception e) { ok(n, true); } }
    static final String IP = "192.168.0.19", INFO = "{\"device\":\"Tele de prueba\"}";

    static class Par { Vinculo.Llama cel; Vinculo.Espera tele = new Vinculo.Espera(); String[] r; Vinculo.Acuerdo a; }
    static Par hastaNumero() throws Exception {
        Par p = new Par();
        p.cel = new Vinculo.Llama("Celular");
        p.tele.abrir(0);
        p.r = p.tele.uno(1, IP, p.cel.sid, p.cel.compromiso, "Celular", INFO);
        p.a = p.cel.acordar(p.r[0], p.r[1], INFO);
        p.tele.dos(2, IP, p.cel.sid, p.cel.nonce(), p.cel.publica());
        return p;
    }

    public static void main(String[] x) throws Exception {
        Par p = hastaNumero();
        ok("mismo número", p.a.numero.equals(p.tele.numero()) && p.a.numero.matches("\\d{6}"));
        String s = p.a.sellar(true, "claves");
        ok("espera el sí de la tele", p.tele.fin(3, IP, p.cel.sid, s) == null);
        ok("un sí para otro número no vale", !p.tele.contestar(p.a.numero.equals("000000") ? "000001" : "000000", true) && p.tele.fin(3, IP, p.cel.sid, s) == null);
        ok("sí", p.tele.contestar(p.a.numero, true) && "claves".equals(p.tele.fin(4, IP, p.cel.sid, s)));
        ok("vuelta", "listo".equals(p.a.abrir(false, p.tele.sellar("listo"))));
        falla("la respuesta no sirve como pedido", () -> p.a.abrir(true, p.tele.sellar("listo")));

        Par no = hastaNumero();
        no.tele.contestar(no.a.numero, false);
        falla("en la tele dijeron que no", () -> no.tele.fin(3, IP, no.cel.sid, no.a.sellar(true, "x")));
        ok("con un no se cierra", !no.tele.abierta(3));

        falla("cerrada", () -> new Vinculo.Espera().uno(1, IP, p.cel.sid, p.cel.compromiso, "C", INFO));
        falla("ventana vencida", () -> { Vinculo.Espera t = new Vinculo.Espera(); t.abrir(0); t.uno(Vinculo.VENTANA_MS + 1, IP, p.cel.sid, p.cel.compromiso, "C", INFO); });
        falla("sesión vencida", () -> { Par q = hastaNumero(); q.tele.contestar(q.a.numero, true); q.tele.fin(Vinculo.SESION_MS + 2, IP, q.cel.sid, q.a.sellar(true, "x")); });
        falla("fin sin mostrar número", () -> { Vinculo.Espera t = new Vinculo.Espera(); t.abrir(0); Vinculo.Llama c = new Vinculo.Llama("C"); t.uno(1, IP, c.sid, c.compromiso, "C", INFO); t.fin(2, IP, c.sid, p.a.sellar(true, "x")); });
        falla("paso dos sin el uno", () -> { Vinculo.Espera t = new Vinculo.Espera(); t.abrir(0); t.dos(1, IP, p.cel.sid, p.cel.nonce(), p.cel.publica()); });
        falla("paso dos repetido", () -> { Par q = hastaNumero(); q.tele.dos(3, IP, q.cel.sid, q.cel.nonce(), q.cel.publica()); });
        falla("otra IP a media vinculación", () -> { Par q = hastaNumero(); q.tele.uno(3, "192.168.0.166", "00112233445566778899aabbccddeeff", q.cel.compromiso, "X", INFO); });
        falla("otra IP manda el fin", () -> { Par q = hastaNumero(); q.tele.contestar(q.a.numero, true); q.tele.fin(3, "192.168.0.166", q.cel.sid, q.a.sellar(true, "x")); });
        falla("cambia de clave después de comprometerse", () -> { Vinculo.Espera t = new Vinculo.Espera(); t.abrir(0); Vinculo.Llama c = new Vinculo.Llama("C"), d = new Vinculo.Llama("C"); t.uno(1, IP, c.sid, c.compromiso, "C", INFO); t.dos(2, IP, c.sid, d.nonce(), d.publica()); });
        falla("mensaje alterado", () -> { Par q = hastaNumero(); q.tele.contestar(q.a.numero, true); byte[] b = Vinculo.deB64(q.a.sellar(true, "claves")); b[20] ^= 1; q.tele.fin(3, IP, q.cel.sid, Vinculo.b64(b)); });
        falla("basura", () -> { Par q = hastaNumero(); q.tele.fin(3, IP, q.cel.sid, "@@"); });
        falla("sexto intento", () -> { Vinculo.Espera t = new Vinculo.Espera(); t.abrir(0); for (int i = 0; i <= Vinculo.INTENTOS; i++) { Vinculo.Llama c = new Vinculo.Llama("C"); t.uno(1, IP, c.sid, c.compromiso, "C", INFO); } });
        falla("punto fuera de la curva", () -> { KeyPair k = Vinculo.claves(); byte[] q = Vinculo.claves().getPublic().getEncoded(); q[q.length - 1] ^= 1; Vinculo.secreto(k, q); });

        // alguien en medio: habla con cada lado con sus propias claves → los números no coinciden
        int iguales = 0;
        for (int i = 0; i < 300; i++) {
            Vinculo.Llama cel = new Vinculo.Llama("Celular"), malo = new Vinculo.Llama("Celular");
            Vinculo.Espera tele = new Vinculo.Espera(), falsa = new Vinculo.Espera();
            tele.abrir(0); falsa.abrir(0);
            String[] rt = tele.uno(1, IP, malo.sid, malo.compromiso, "Celular", INFO);
            String[] rf = falsa.uno(1, IP, cel.sid, cel.compromiso, "Celular", INFO);
            Vinculo.Acuerdo a = cel.acordar(rf[0], rf[1], INFO);
            tele.dos(2, IP, malo.sid, malo.nonce(), malo.publica());
            malo.acordar(rt[0], rt[1], INFO);
            if (a.numero.equals(tele.numero())) iguales++;
        }
        ok("en medio: los números no coinciden", iguales == 0);
        // o solo cambia un dato en el camino (el nombre que se muestra)
        Vinculo.Llama c = new Vinculo.Llama("Celular");
        Vinculo.Espera t = new Vinculo.Espera(); t.abrir(0);
        String[] r = t.uno(1, IP, c.sid, c.compromiso, "Otro nombre", INFO);
        t.dos(2, IP, c.sid, c.nonce(), c.publica());
        ok("dato cambiado en el camino", !c.acordar(r[0], r[1], INFO).numero.equals(t.numero()));

        System.out.println(bien + " bien, " + mal + " mal");
        if (mal > 0) System.exit(1);
    }
}
