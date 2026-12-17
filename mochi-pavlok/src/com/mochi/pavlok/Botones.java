package com.mochi.pavlok;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;

/**
 * Botones de la pulsera (lo mismo que «Configurar los botones del dispositivo» de la app oficial).
 * Se escribe en 7001: [02, botón, acción, …]
 *   botón: 01 sup rápida · 02 central rápida · 03 fondo rápida · 04 sup larga · 05 central larga · 06 fondo larga
 *   vibrar 01 / bip 02: [0x40+veces, 0c, intensidad, 16, 16] · zap 03: [0x40+veces, intensidad] · apagado: ff
 * La pulsera no deja leer esta configuración: Mochi recuerda lo último que mandó (al principio, la que venía de fábrica).
 */
public class Botones extends Pantalla {
    static final String[] ACC = {"vibe", "beep", "zap", "tempo", "crono", "off"};
    static final String[] ACC_TXT = {"Vibrar", "Bip", "Zap", "Temporizador", "Cronómetro", "Nada"};
    /** El botón central (2 y 5) no admite temporizador ni cronómetro: su pulsación larga los detiene. */
    static boolean admiteReloj(int b) { return b != 2 && b != 5; }
    static final String[] BOTON = {"Botón superior", "Botón central", "Botón del fondo"};

    /** Configuración guardada de un botón (1–6). Por defecto, la que traía la pulsera. */
    static JSONObject config(android.content.Context c, int b) {
        try { return new JSONObject(Datos.p(c).getString("boton" + b, "")); } catch (Exception e) { }
        JSONObject o = new JSONObject();
        try {
            o.put("accion", b == 1 ? "vibe" : b == 2 ? "zap" : b == 3 ? "beep" : "off");
            o.put("veces", 1); o.put("intensidad", 100);
        } catch (Exception e) { }
        return o;
    }

    static byte[] paquete(int b, JSONObject o) {
        String a = o.optString("accion", "off");
        int n = 0x40 | Math.max(1, Math.min(5, o.optInt("veces", 1)));
        int ii = Math.max(5, Math.min(100, o.optInt("intensidad", 100)));
        switch (a) {
            case "vibe": return new byte[]{2, (byte) b, 1, (byte) n, 0x0c, (byte) ii, 0x16, 0x16};
            case "beep": return new byte[]{2, (byte) b, 2, (byte) n, 0x0c, (byte) ii, 0x16, 0x16};
            case "zap":  return new byte[]{2, (byte) b, 3, (byte) n, (byte) ii};
            case "tempo": return new byte[]{2, (byte) b, 0x11, 0x02, 0x10, 0x02};   // inicia/detiene el temporizador
            case "crono": return new byte[]{2, (byte) b, 0x11, 0x02, 0x10, 0x01};   // inicia/detiene el cronómetro
            default:     return new byte[]{2, (byte) b, (byte) 0xff};
        }
    }

    static String describir(JSONObject o) {
        String a = o.optString("accion", "off");
        if ("off".equals(a)) return "Apagado";
        if ("tempo".equals(a)) return "Inicia / detiene el temporizador";
        if ("crono".equals(a)) return "Inicia / detiene el cronómetro";
        return ACC_TXT[indice(a)] + " " + o.optInt("intensidad", 100) + " %" + (o.optInt("veces", 1) > 1 ? " × " + o.optInt("veces") : "");
    }
    static int indice(String a) { for (int i = 0; i < ACC.length; i++) if (ACC[i].equals(a)) return i; return 5; }

    private int abierto = 0;   // botón que se está editando (0 = ninguno)

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        construir();
    }

    private void construir() {
        int y = scroll.getScrollY();
        raiz.removeAllViews();
        cabecera("Botones", "Qué hace cada botón de la pulsera al apretarlo", true);
        for (int i = 0; i < 3; i++) {
            LinearLayout t = tarjeta(Estilo.TARJETA, 28);
            t.addView(pastillaMorada(BOTON[i].toUpperCase()));
            int rapida = i + 1, larga = i + 4;
            t.addView(fila(rapida, "Presión rápida"));
            if (abierto == rapida) t.addView(editor(rapida));
            t.addView(divisor());
            t.addView(fila(larga, "Pulsación larga"));
            if (abierto == larga) t.addView(editor(larga));
            añadir(t, i == 0 ? 18 : 12, 16);
        }
        TextView nota = Estilo.texto(this, "La pulsera no deja leer esta configuración, así que Mochi recuerda lo último que le mandaste. Al guardar, la pulsera vibra 2 veces para confirmar (igual que la app oficial).", 13, Estilo.TEXTO2, 600);
        nota.setLineSpacing(0, 1.15f);
        añadir(nota, 16, 26);
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private View fila(int b, String nombre) {
        JSONObject o = config(this, b);
        LinearLayout f = fila(nombre, describir(o), null);
        f.setOnClickListener(v -> { abierto = abierto == b ? 0 : b; construir(); });
        return f;
    }

    private View editor(int b) {
        JSONObject o = config(this, b);
        LinearLayout e = new LinearLayout(this);
        e.setOrientation(LinearLayout.VERTICAL);
        e.setPadding(0, dp(4), 0, dp(10));
        LinearLayout opciones = new LinearLayout(this); opciones.setOrientation(LinearLayout.VERTICAL);
        Runnable[] pintar = new Runnable[1];
        LinearLayout filas = new LinearLayout(this); filas.setOrientation(LinearLayout.VERTICAL);
        e.addView(filas);
        e.addView(opciones);
        pintar[0] = () -> {
            // Dos filas de opciones: estímulos arriba; reloj y «Nada» abajo (el central solo tiene «Nada»).
            filas.removeAllViews();
            int sel = indice(o.optString("accion"));
            filas.addView(chips(new String[]{"Vibrar", "Bip", "Zap"}, sel <= 2 ? sel : -1, i -> { poner(o, "accion", ACC[i]); pintar[0].run(); }));
            String[] abajo = admiteReloj(b) ? new String[]{"Temporizador", "Cronómetro", "Nada"} : new String[]{"Nada"};
            int selAbajo = sel == 5 ? abajo.length - 1 : (sel >= 3 && admiteReloj(b) ? sel - 3 : -1);
            filas.addView(chips(abajo, selAbajo, i -> { poner(o, "accion", admiteReloj(b) ? ACC[3 + i] : "off"); pintar[0].run(); }), Estilo.lpMargen(this, 8, 0));
            opciones.removeAllViews();
            String acc = o.optString("accion");
            if ("tempo".equals(acc) || "crono".equals(acc)) {
                TextView t = Estilo.texto(this, "Una pulsación lo inicia. Se configura en «Temporizador y cronómetro». Para detenerlo: mantén apretado el botón central.", 13, Estilo.TEXTO2, 600);
                t.setPadding(0, dp(14), 0, 0); t.setLineSpacing(0, 1.15f);
                opciones.addView(t);
                return;
            }
            if ("off".equals(acc)) return;
            opciones.addView(etiqueta("Intensidad"));
            opciones.addView(deslizador(5, 100, o.optInt("intensidad", 100), " %", v -> poner(o, "intensidad", v)));
            opciones.addView(etiqueta("Repeticiones"));
            int[] op = {1, 2, 3, 4, 5};
            opciones.addView(chips(new String[]{"1", "2", "3", "4", "5"}, Math.max(0, o.optInt("veces", 1) - 1), i -> poner(o, "veces", op[i])));
        };
        pintar[0].run();
        e.addView(botonPrincipal("Guardar en la pulsera", v -> guardar(b, o)), Estilo.lpMargen(this, 16, 0));
        return e;
    }

    private void guardar(int b, JSONObject o) {
        Pulsera p = Pulsera.de(this);
        if (!p.lista()) { Toast.makeText(this, "La pulsera no está conectada", Toast.LENGTH_SHORT).show(); return; }
        p.enviar7001(paquete(b, o), true, ok -> {
            if (ok) {
                Datos.p(this).edit().putString("boton" + b, o.toString()).apply();
                Datos.anotar(this, (b <= 3 ? BOTON[b - 1] : BOTON[b - 4]) + (b <= 3 ? " (rápida)" : " (larga)") + ": " + describir(o));
                abierto = 0; construir();
                Toast.makeText(this, "Guardado en la pulsera", Toast.LENGTH_SHORT).show();
            } else Toast.makeText(this, "La pulsera no lo aceptó", Toast.LENGTH_LONG).show();
        });
    }

    private static void poner(JSONObject o, String k, Object v) { try { o.put(k, v); } catch (Exception e) { } }
}
