package com.mochi.pavlok;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Elegir la pulsera y ver el diagnóstico de la conexión. */
@SuppressLint("MissingPermission")
public class Buscar extends Pantalla {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, String> vistos = new LinkedHashMap<>();
    private LinearLayout lista;
    private TextView registro, servicios, estadoBusqueda;
    private BluetoothLeScanner scanner;
    private boolean buscando = false;
    private final Runnable refrescar = this::refrescarDiag;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        cabecera("Pulsera", null, true);
        Pulsera p = Pulsera.de(this);

        // Emparejadas en el sistema: aparecen al tiro aunque no estén anunciándose.
        try {
            Set<BluetoothDevice> par = getSystemService(BluetoothManager.class).getAdapter().getBondedDevices();
            for (BluetoothDevice d : par) if (d.getName() != null && d.getName().toLowerCase().contains("pavlok")) vistos.put(d.getAddress(), d.getName());
        } catch (Throwable t) { }

        grupo("Elegir pulsera");
        LinearLayout t = tarjeta(Estilo.TARJETA, 28);
        estadoBusqueda = Estilo.texto(this, "", 13, Estilo.TEXTO2, 600);
        t.addView(estadoBusqueda);
        lista = new LinearLayout(this); lista.setOrientation(LinearLayout.VERTICAL);
        t.addView(lista);
        t.addView(boton("Buscar de nuevo", Estilo.SUB, Color.WHITE, v -> buscar()), Estilo.lpMargen(this, 12, 0));
        añadir(t, 10, 16);
        pintarLista();

        grupo("Diagnóstico");
        LinearLayout d = tarjeta(Estilo.TARJETA, 28);
        d.addView(boton("Leer todo", Estilo.SUB, Color.WHITE, v -> p.leerTodo()));
        d.addView(boton("Reconectar", Estilo.SUB, Color.WHITE, v -> { p.cerrar(); p.conectar(); }), Estilo.lpMargen(this, 8, 0));
        servicios = Estilo.texto(this, "", 11, 0xFFB0B0B6, 0);
        servicios.setTextIsSelectable(true);
        servicios.setPadding(0, dp(16), 0, 0);
        d.addView(servicios);
        d.addView(etiqueta("Registro"));
        registro = Estilo.texto(this, "", 11, 0xFFB0B0B6, 0);
        registro.setTextIsSelectable(true);
        d.addView(registro);
        añadir(d, 10, 16);

        if (Datos.mac(this) != null) {
            grupo("Olvidar");
            LinearLayout o = tarjeta(Estilo.TARJETA, 28);
            o.addView(boton("Olvidar esta pulsera", 0xFF3A1A1A, 0xFFF87171, v -> { Datos.pulsera(this, null, "Pavlok"); p.cerrar(); stopService(new android.content.Intent(this, Servicio.class)); finish(); }));
            añadir(o, 10, 16);
        }
        refrescarDiag();
        buscar();
    }

    private EditText campo(String s) {
        EditText e = new EditText(this);
        e.setText(s); e.setTextColor(Color.WHITE); e.setTextSize(13); e.setTypeface(Estilo.letra(0));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setBackground(Estilo.fondo(Estilo.SUB, Estilo.dp(this, 14)));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        return e;
    }

    private void buscar() {
        try {
            scanner = getSystemService(BluetoothManager.class).getAdapter().getBluetoothLeScanner();
            if (scanner == null) { estadoBusqueda.setText("Prende el Bluetooth para buscar"); return; }
            if (buscando) scanner.stopScan(cb);
            scanner.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);
            buscando = true;
            estadoBusqueda.setText("Buscando pulseras cerca…");
            h.removeCallbacksAndMessages(null);
            h.postDelayed(this::parar, 15000);
        } catch (Throwable t) { estadoBusqueda.setText("No se pudo buscar: " + t.getMessage()); }
    }
    private void parar() {
        if (buscando && scanner != null) try { scanner.stopScan(cb); } catch (Throwable t) { }
        buscando = false;
        estadoBusqueda.setText(vistos.isEmpty() ? "No encontré ninguna Pavlok. Revisa que tenga batería." : "Toca tu pulsera para usarla");
    }

    private final ScanCallback cb = new ScanCallback() {
        @Override public void onScanResult(int tipo, ScanResult r) {
            String n = r.getScanRecord() != null ? r.getScanRecord().getDeviceName() : null;
            if (n == null) n = r.getDevice().getName();
            if (n == null || !n.toLowerCase().contains("pavlok")) return;
            if (!vistos.containsKey(r.getDevice().getAddress())) { vistos.put(r.getDevice().getAddress(), n); pintarLista(); }
        }
    };

    private void pintarLista() {
        lista.removeAllViews();
        String actual = Datos.mac(this);
        for (Map.Entry<String, String> e : vistos.entrySet()) {
            boolean es = e.getKey().equals(actual);
            LinearLayout f = fila(e.getValue(), es ? "En uso" : "Toca para usarla", null);
            f.setOnClickListener(v -> {
                Datos.pulsera(this, e.getKey(), e.getValue());
                Pulsera.de(this).cerrar();
                Servicio.iniciar(this);
                Pulsera.de(this).conectar();
                pintarLista();
            });
            lista.addView(f);
        }
    }

    private void refrescarDiag() {
        Pulsera p = Pulsera.de(this);
        StringBuilder s = new StringBuilder();
        s.append("Estado: ").append(p.estado()).append('\n');
        if (!p.modelo.isEmpty()) s.append("Modelo: ").append(p.modelo).append('\n');
        if (!p.firmware.isEmpty()) s.append("Firmware: ").append(p.firmware).append('\n');
        if (p.bateria >= 0) { Bateria b = Bateria.de(this); s.append("Batería: ").append(b.texto()).append(" (pulsera dice ").append(b.crudo).append(" %").append(b.mv > 0 ? ", " + b.mv + " mV" : "").append(")\n"); if (!b.consumo().isEmpty()) s.append("Consumo: ").append(b.consumo()).append("\n"); }
        for (String l : p.servicios) s.append(l).append('\n');
        servicios.setText(s.toString().trim());
        registro.setText(p.registro());
    }

    @Override protected void onResume() { super.onResume(); Pulsera.de(this).oyentes.add(refrescar); refrescarDiag(); }
    @Override protected void onPause() { Pulsera.de(this).oyentes.remove(refrescar); parar(); super.onPause(); }
}
