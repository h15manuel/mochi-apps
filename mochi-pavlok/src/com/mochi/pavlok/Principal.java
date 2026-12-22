package com.mochi.pavlok;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

public class Principal extends Pantalla {
    private TextView estadoGrande, estadoSub;
    private View punto;
    private long vistoAlarmas = 0;
    /** Estado de la pulsera y, si se leyeron alarmas nuevas de la pulsera, la lista completa. */
    private final Runnable refrescar = () -> {
        long t = Datos.p(this).getLong("cambioAlarmas", 0);
        if (t != vistoAlarmas) { vistoAlarmas = t; construir(); } else estado();
    };
    private String tipoPrueba = "vibe";
    private int intensidadPrueba = 40;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Servicio.canales(this);
        String[] faltan = {android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT, android.Manifest.permission.POST_NOTIFICATIONS};
        boolean pedir = false;
        for (String p : faltan) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) pedir = true;
        if (pedir) requestPermissions(faltan, 1);
    }

    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { Servicio.iniciar(this); construir(); }

    @Override protected void onResume() {
        super.onResume();
        Pulsera.de(this).oyentes.add(refrescar);
        Servicio.iniciar(this);
        Alarmas.programar(this);
        construir();
    }
    @Override protected void onPause() { Pulsera.de(this).oyentes.remove(refrescar); super.onPause(); }

    private void construir() {
        vistoAlarmas = Datos.p(this).getLong("cambioAlarmas", 0);
        int y = scroll.getScrollY();
        raiz.removeAllViews();
        cabecera("Mochi Pavlok", "Tu pulsera, directo por Bluetooth", false);

        // --- Estado de la pulsera ---
        LinearLayout hub = tarjeta(Estilo.HUB, 28);
        LinearLayout f = new LinearLayout(this); f.setGravity(Gravity.CENTER_VERTICAL);
        punto = new View(this);
        f.addView(punto, new LinearLayout.LayoutParams(dp(12), dp(12)));
        estadoGrande = Estilo.texto(this, "", 28, Color.WHITE, 750);
        estadoGrande.setPadding(dp(12), 0, 0, 0);
        f.addView(estadoGrande);
        hub.addView(f);
        estadoSub = Estilo.texto(this, "", 14, Estilo.TEXTO2, 600);
        estadoSub.setPadding(0, dp(10), 0, 0); estadoSub.setLineSpacing(0, 1.2f);
        hub.addView(estadoSub);
        hub.setOnClickListener(v -> startActivity(new Intent(this, Buscar.class)));
        Estilo.presionable(hub);
        añadir(hub, 22, 16);
        estado();

        // --- Prueba rápida ---
        if (Datos.mac(this) != null) {
            LinearLayout pr = tarjeta(Estilo.TARJETA, 28);
            pr.addView(Estilo.texto(this, "Probar", 17, Color.WHITE, 700));
            TextView ch = etiqueta("Tipo"); pr.addView(ch);
            pr.addView(chips(TIPOS_TXT, indiceTipo(tipoPrueba), i -> tipoPrueba = TIPOS[i]));
            pr.addView(etiqueta("Intensidad"));
            pr.addView(deslizador(5, 100, intensidadPrueba, " %", v -> intensidadPrueba = v));
            TextView enviar = boton("Enviar a la pulsera", Color.WHITE, Color.BLACK,
                v -> Pulsera.de(this).estimulo(tipoPrueba, intensidadPrueba, 1, "prueba"));
            LinearLayout.LayoutParams ep = Estilo.lpMargen(this, 16, 0);
            pr.addView(enviar, ep);
            añadir(pr, 12, 16);
        }

        // --- Permisos que faltan ---
        boolean acceso = getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(this, Oyente.class));
        boolean bateria = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        if (!acceso || !bateria) {
            grupo("Falta un permiso");
            LinearLayout pe = tarjeta(0xFF2A2410, 28);
            if (!acceso) {
                View fl = fila("Leer notificaciones", "Necesario para los avisos por notificación. Toca y activa Mochi Pavlok.", flecha());
                fl.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(this, Oyente.class).flattenToString())));
                pe.addView(fl);
            }
            if (!bateria) {
                if (!acceso) pe.addView(divisor());
                View fl = fila("Que Android no la cierre", "Sin esto, el teléfono puede cortar la conexión de noche y fallar el despertador.", flecha());
                fl.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))));
                pe.addView(fl);
            }
            añadir(pe, 10, 16);
        }

        // --- Botones de la pulsera ---
        if (Datos.mac(this) != null) {
            LinearLayout bt = tarjeta(Estilo.TARJETA, 28);
            StringBuilder r = new StringBuilder();
            for (int i = 1; i <= 3; i++) r.append(i > 1 ? " · " : "").append(Botones.describir(Botones.config(this, i)).split(" ")[0]);
            View fb = fila("Botones de la pulsera", "Presión rápida: " + r, flecha());
            fb.setOnClickListener(v -> startActivity(new Intent(this, Botones.class)));
            bt.addView(fb);
            bt.addView(divisor());
            View ft = fila("Temporizador y cronómetro", "Corren en la pulsera, sin teléfono", flecha());
            ft.setOnClickListener(v -> startActivity(new Intent(this, Temporizador.class)));
            bt.addView(ft);
            añadir(bt, 12, 16);
        }

        // --- Despertador ---
        grupo("Despertador");
        LinearLayout al = tarjeta(Estilo.TARJETA, 28);
        List<JSONObject> alarmas = Datos.alarmas(this);
        for (int i = 0; i < alarmas.size(); i++) {
            JSONObject a = alarmas.get(i);
            if (i > 0) al.addView(divisor());
            al.addView(filaAlarma(a));
        }
        if (!alarmas.isEmpty()) al.addView(divisor());
        al.addView(filaAgregar("Nueva alarma", v -> startActivity(new Intent(this, AlarmaEditor.class))));
        añadir(al, 10, 16);
        long prox = Datos.p(this).getLong("proximaT", 0);
        if (prox > System.currentTimeMillis())
            añadir(Estilo.texto(this, "Próxima: " + new SimpleDateFormat("EEEE HH:mm", new Locale("es")).format(new Date(prox)) + " (" + Alarmas.falta(prox) + ")", 13, Estilo.TEXTO2, 600), 10, 30);

        // --- Avisos por notificación ---
        grupo("Avisos por notificación");
        LinearLayout rg = tarjeta(Estilo.TARJETA, 28);
        List<JSONObject> reglas = Datos.reglas(this);
        for (int i = 0; i < reglas.size(); i++) {
            if (i > 0) rg.addView(divisor());
            rg.addView(filaRegla(reglas.get(i)));
        }
        if (!reglas.isEmpty()) rg.addView(divisor());
        rg.addView(filaAgregar("Nueva regla", v -> startActivity(new Intent(this, ReglaEditor.class))));
        añadir(rg, 10, 16);

        // --- Ajustes ---
        grupo("Ajustes");
        LinearLayout aj = tarjeta(Estilo.TARJETA, 28);
        Estilo.Interruptor pausa = new Estilo.Interruptor(this, Datos.pausa(this));
        View fp = fila("Pausar avisos", "Las notificaciones no mandan nada a la pulsera (el despertador sigue funcionando)", pausa);
        fp.setOnClickListener(v -> { boolean n = !Datos.pausa(this); Datos.poner(this, "pausa", n); pausa.poner(n, true); if (n) Pulsera.de(this).limpiarPendientes(); });
        aj.addView(fp);
        aj.addView(divisor());
        Estilo.Interruptor ia = new Estilo.Interruptor(this, ProveedorIA.permitida(this));
        View fi = fila("Permitir que la IA controle esta app", "Por Mochi Puente: ver estado, alarmas y reglas, vibrar o pitar, detener la alarma y pausar avisos. Nunca zap", ia);
        fi.setOnClickListener(v -> { boolean n = !ProveedorIA.permitida(this); ProveedorIA.permitir(this, n); ia.poner(n, true); });
        aj.addView(fi);
        aj.addView(divisor());
        aj.addView(etiqueta("Espera mínima entre avisos de la misma regla (si llegan varios seguidos, avisa una sola vez)"));
        aj.addView(deslizador(0, 120, Datos.espera(this), " s", v -> Datos.poner(this, "espera", v)));
        añadir(aj, 10, 16);

        // --- Historial ---
        List<JSONObject> hist = Datos.lista(this, "historial");
        if (!hist.isEmpty()) {
            grupo("Últimos avisos");
            LinearLayout hi = tarjeta(Estilo.TARJETA, 28);
            for (JSONObject o : hist) {
                TextView t = Estilo.texto(this, o.optString("t") + "   " + o.optString("s"), 13, Estilo.TEXTO2, 600);
                t.setPadding(0, dp(5), 0, dp(5));
                hi.addView(t);
            }
            añadir(hi, 10, 16);
        }
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void estado() {
        if (estadoGrande == null) return;
        Pulsera p = Pulsera.de(this);
        String g, s; int color;
        switch (p.estado()) {
            case LISTA:
                g = "Conectada"; color = Estilo.VERDE;
                s = Datos.nombre(this) + (Bateria.de(this).texto().isEmpty() ? "" : " · " + Bateria.de(this).texto()) + (p.firmware.isEmpty() ? "" : " · firmware " + p.firmware);
                break;
            case APAGADO_BT: g = "Bluetooth apagado"; color = 0xFFF87171; s = "Prende el Bluetooth del teléfono"; break;
            case SIN_PULSERA: g = "Sin pulsera"; color = 0xFF6B6B70; s = "Toca aquí para elegir tu Pavlok"; break;
            case CONECTANDO: g = "Conectando…"; color = 0xFFFFD54F; s = Datos.nombre(this); break;
            default: g = "Buscando…"; color = 0xFFFFD54F; s = Datos.nombre(this) + " · acércala o revisa que tenga batería"; break;
        }
        estadoGrande.setText(g);
        estadoSub.setText(s + "\nToca para ver detalles");
        punto.setBackground(Estilo.fondo(color, Estilo.dp(this, 6)));
    }

    private View filaAlarma(JSONObject a) {
        Alarmas.migrar(a);
        String hora = String.format(Locale.ROOT, "%02d:%02d", a.optInt("hora"), a.optInt("minuto"));
        StringBuilder e = new StringBuilder();
        if (a.optInt("vib") > 0) e.append("Vibración ").append(a.optInt("vib")).append(" %");
        if (a.optInt("pit") > 0) e.append(e.length() > 0 ? " · " : "").append("Pitido ").append(a.optInt("pit")).append(" %");
        if (a.optInt("zap") > 0) e.append(e.length() > 0 ? " · " : "").append("Zap ").append(a.optInt("zap")).append(" %");
        String sub = (a.optString("nombre").isEmpty() ? "" : a.optString("nombre") + " · ") + Datos.textoDias(a.optInt("dias")) + "\n" + e;
        Estilo.Interruptor sw = new Estilo.Interruptor(this, a.optBoolean("activa", true));
        LinearLayout f = fila(hora, sub, sw);
        ((TextView) ((LinearLayout) f.getChildAt(0)).getChildAt(0)).setTextSize(30);
        sw.setOnClickListener(v -> {
            boolean n = !a.optBoolean("activa", true);
            try { a.put("activa", n); } catch (Exception ex) { }
            Datos.guardar(this, "alarmas", a); sw.poner(n, true); Alarmas.programar(this);
            Alarmas.sincronizarPulsera(this, a, ok -> android.widget.Toast.makeText(this,
                ok ? (n ? "Alarma prendida en la pulsera" : "Alarma apagada en la pulsera") : "Pendiente: se manda a la pulsera al conectar", android.widget.Toast.LENGTH_SHORT).show());
            scroll.postDelayed(this::construir, 300);
        });
        f.setOnClickListener(v -> startActivity(new Intent(this, AlarmaEditor.class).putExtra("id", a.optLong("id"))));
        return f;
    }

    private View filaRegla(JSONObject r) {
        String palabras = r.optString("palabras", "").trim();
        String deQ = r.optString("de", "").trim();
        String sub = (deQ.isEmpty() ? "" : "De: " + deQ + "\n") + (palabras.isEmpty() ? (deQ.isEmpty() ? "Cualquier notificación" : "Cualquier mensaje") : "Si dice: " + palabras) + "\n"
            + Datos.describir(r.optString("tipo", "vibe"), r.optInt("intensidad", 50), r.optInt("veces", 1));
        Estilo.Interruptor sw = new Estilo.Interruptor(this, r.optBoolean("activa", true));
        LinearLayout f = fila(r.optString("appNombre", "Cualquier app"), sub, sw);
        sw.setOnClickListener(v -> {
            boolean n = !r.optBoolean("activa", true);
            try { r.put("activa", n); } catch (Exception e) { }
            Datos.guardar(this, "reglas", r); sw.poner(n, true);
        });
        f.setOnClickListener(v -> startActivity(new Intent(this, ReglaEditor.class).putExtra("id", r.optLong("id"))));
        return f;
    }

    private View filaAgregar(String s, View.OnClickListener l) {
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(0, dp(12), 0, dp(8));
        android.widget.ImageView i = new android.widget.ImageView(this);
        i.setImageResource(R.drawable.ic_mas); i.setColorFilter(Color.WHITE);
        i.setBackground(Estilo.fondo(MORADO, Estilo.dp(this, 18))); i.setPadding(dp(7), dp(7), dp(7), dp(7));
        f.addView(i, new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView t = Estilo.texto(this, s, 17, Color.WHITE, 600);
        t.setPadding(dp(14), 0, 0, 0);
        f.addView(t);
        f.setOnClickListener(l);
        return f;
    }

    private View flecha() {
        android.widget.ImageView i = new android.widget.ImageView(this);
        i.setImageResource(R.drawable.ic_atras); i.setColorFilter(Estilo.TEXTO2); i.setRotation(180);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(20), dp(20)));
        return i;
    }
}
