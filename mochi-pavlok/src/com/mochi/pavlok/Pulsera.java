package com.mochi.pavlok;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Conexión directa por Bluetooth LE con la Pavlok 3 (sin la nube ni la app oficial).
 * Protocolo «Pavlok-S»: vibrar 0x1001, pitido 0x1002, zap 0x1003.
 *   vibrar/pitido: [0x80+veces, 0x0c, intensidad, tiempoEncendido, tiempoApagado]
 *   zap:           [0x80+veces, intensidad]
 */
@SuppressLint("MissingPermission")
public class Pulsera {
    static final String TAG = "pavlok";
    enum Estado { SIN_PULSERA, APAGADO_BT, BUSCANDO, CONECTANDO, LISTA }

    private static Pulsera yo;
    static synchronized Pulsera de(Context c) { if (yo == null) yo = new Pulsera(c.getApplicationContext()); return yo; }

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private BluetoothGatt gatt;
    private Estado estado = Estado.SIN_PULSERA;
    private final Map<String, BluetoothGattCharacteristic> carac = new HashMap<>();
    private final ArrayDeque<Object[]> cola = new ArrayDeque<>();   // {característica, bytes, etiqueta}
    private final ArrayDeque<Object[]> pendientes = new ArrayDeque<>(); // {tiempo, tipo, intensidad, veces}
    private boolean ocupado = false;
    int bateria = -1;
    String modelo = "", firmware = "";
    final List<String> servicios = new ArrayList<>();
    final List<Runnable> oyentes = new ArrayList<>();
    private final ArrayDeque<String> registro = new ArrayDeque<>();
    private int fallos = 0;

    private Pulsera(Context c) { ctx = c; }

    Estado estado() { return estado; }
    boolean lista() { return estado == Estado.LISTA; }

    void log(String s) {
        Log.i(TAG, s);
        synchronized (registro) { registro.addFirst(new java.text.SimpleDateFormat("HH:mm:ss").format(new java.util.Date()) + "  " + s); while (registro.size() > 60) registro.removeLast(); }
        avisar();
    }
    String registro() { synchronized (registro) { return String.join("\n", registro); } }

    private void avisar() { h.post(() -> { for (Runnable r : new ArrayList<>(oyentes)) r.run(); }); }
    private void cambiar(Estado e) { estado = e; avisar(); }

    // ------------------------------------------------------------------ conexión
    synchronized void conectar() {
        String mac = Datos.mac(ctx);
        if (mac == null) { cambiar(Estado.SIN_PULSERA); return; }
        BluetoothAdapter ad = ((BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE)).getAdapter();
        if (ad == null || !ad.isEnabled()) { cambiar(Estado.APAGADO_BT); reintentar(15000); return; }
        if (gatt != null) {
            if (!gatt.getDevice().getAddress().equals(mac)) { cerrar(); }
            else { if (estado != Estado.LISTA) gatt.connect(); return; }
        }
        BluetoothDevice d = ad.getRemoteDevice(mac);
        log("Conectando con " + mac);
        cambiar(Estado.CONECTANDO);
        // autoConnect = true: Android vuelve a conectarse solo cuando la pulsera aparece.
        gatt = d.connectGatt(ctx, true, cb, BluetoothDevice.TRANSPORT_LE);
    }

    synchronized void cerrar() {
        if (gatt != null) { try { gatt.disconnect(); gatt.close(); } catch (Throwable t) { } }
        gatt = null; carac.clear(); cola.clear(); ocupado = false; pendientes.clear();
        cambiar(Datos.mac(ctx) == null ? Estado.SIN_PULSERA : Estado.BUSCANDO);
    }

    private void reintentar(long ms) {
        h.removeCallbacks(reconectar);
        h.postDelayed(reconectar, ms);
    }
    private final Runnable reconectar = this::conectar;

    // ---- ahorro de batería: conexión lenta salvo cuando hay que pasar archivos
    int estimulos = 0;
    private int prioridad = -1;
    private synchronized void prioridad(int p) {
        if (gatt == null || p == prioridad) return;
        try { if (gatt.requestConnectionPriority(p)) { prioridad = p; Log.i(TAG, "prioridad de conexión " + (p == BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER ? "AHORRO" : "normal")); } } catch (Throwable t) { }
    }
    private final Runnable aAhorro = () -> prioridad(BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER);
    /** Conexión rápida un rato (para pasar archivos) y después vuelve sola a ahorro. */
    void rapido() {
        prioridad(BluetoothGatt.CONNECTION_PRIORITY_BALANCED);
        h.removeCallbacks(aAhorro); h.postDelayed(aAhorro, 15000);
    }
    /** Por si los avisos de batería no llegan: se relee cada 10 min. */
    private final Runnable releerBateria = new Runnable() { @Override public void run() {
        if (lista()) { leer("bateria"); leer("bateriaDet"); }
        h.postDelayed(this, 10 * 60000);
    } };

    private final BluetoothGattCallback cb = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int nuevo) {
            if (nuevo == BluetoothProfile.STATE_CONNECTED) {
                fallos = 0;
                log("Conectada (status " + status + "), buscando servicios");
                cambiar(Estado.CONECTANDO);
                h.postDelayed(() -> { try { g.discoverServices(); } catch (Throwable t) { } }, 300);
            } else if (nuevo == BluetoothProfile.STATE_DISCONNECTED) {
                log("Desconectada (status " + status + ")");
                synchronized (Pulsera.this) { carac.clear(); cola.clear(); ocupado = false; }
                cambiar(Estado.BUSCANDO);
                fallos++;
                if (status == 133 || status == 257 || fallos > 3) {
                    // El objeto quedó malo: se cierra y se vuelve a crear, esperando cada vez más (3 s, 6 s… hasta 60 s).
                    synchronized (Pulsera.this) { try { g.close(); } catch (Throwable t) { } if (gatt == g) gatt = null; }
                    reintentar(Math.min(60000, 3000L * Math.max(1, fallos)));
                } else {
                    try { g.connect(); } catch (Throwable t) { }
                }
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                log("No pude leer los servicios de la pulsera (status " + status + "): reconecto");
                cerrar(); reintentar(5000);
                return;
            }
            synchronized (Pulsera.this) {
                carac.clear(); servicios.clear();
                for (BluetoothGattService s : g.getServices()) {
                    servicios.add("◆ " + s.getUuid());
                    for (BluetoothGattCharacteristic ch : s.getCharacteristics()) {
                        String u = ch.getUuid().toString().toLowerCase();
                        servicios.add("    " + String.format("%04x ", ch.getInstanceId()) + u.substring(0, 8) + "  " + props(ch.getProperties()));
                        String corto = u.substring(4, 8);
                        if (s.getUuid().toString().toLowerCase().startsWith("156e0000") && u.startsWith("00000001-")) carac.put("bateriaDet", ch);
                        boolean pavlok = u.endsWith("-0000-1000-8000-00805f9b34fb") || u.endsWith("-a300-4fea-897b-86f698d74461");
                        if (pavlok && u.startsWith("0000")) {
                            if (corto.equals("1001")) carac.put("vibe", ch);
                            else if (corto.equals("1002")) carac.put("beep", ch);
                            else if (corto.equals("1003")) carac.put("zap", ch);
                            else if (corto.equals("1004")) carac.put("led", ch);
                            else if (corto.equals("2a19")) carac.put("bateria", ch);
                            else if (corto.equals("2a24")) carac.put("modelo", ch);
                            else if (corto.equals("2a26")) carac.put("firmware", ch);
                            else if (corto.equals("1005")) carac.put("reloj", ch);
                            else if (corto.equals("5001")) carac.put("archivoCmd", ch);
                            else if (corto.equals("5002")) carac.put("archivoDatos", ch);
                            else if (corto.equals("2002")) carac.put("eventos", ch);
                            else if (corto.equals("5003")) carac.put("alarmaEstado", ch);
                            else if (corto.equals("7001")) carac.put("botones", ch);
                            else if (corto.equals("2001")) carac.put("eventos2", ch);
                        }
                    }
                }
            }
            log("Servicios: " + g.getServices().size() + " · vibrar " + carac.containsKey("vibe") + " · pitido " + carac.containsKey("beep") + " · zap " + carac.containsKey("zap"));
            for (String s : servicios) Log.i(TAG, s);
            synchronized (Pulsera.this) { prioridad = -1; }
            rapido();   // la puesta al día del principio va rápido; después, ahorro
            if (!carac.containsKey("vibe")) { log("La pulsera no mostró sus servicios: reconecto"); cerrar(); reintentar(5000); return; }
            cambiar(Estado.LISTA);
            leer("modelo"); leer("firmware"); leer("bateria"); leer("bateriaDet");
            notificar("archivoCmd"); notificar("archivoDatos");
            notificar("bateria"); notificar("bateriaDet");   // batería al día (antes solo se leía al conectar)
            h.removeCallbacks(releerBateria); h.postDelayed(releerBateria, 10 * 60000);
            notificar("alarmaEstado"); notificar("eventos");   // alarma sonando + botón de la pulsera
            h.postDelayed(Pulsera.this::vaciarPendientes, 200);
            if (carac.containsKey("archivoCmd")) h.postDelayed(() -> Alarmas.alConectar(ctx), 1500);
        }

        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic ch, byte[] v, int status) {
            String u = ch.getUuid().toString().substring(4, 8);
            if (status == BluetoothGatt.GATT_SUCCESS && v != null && leyendoTodo) log("leído " + u + " (" + v.length + " B): " + hex(v));
            else if (status != BluetoothGatt.GATT_SUCCESS) log("lectura " + u + " falló: " + status);
            if (status == BluetoothGatt.GATT_SUCCESS && v != null) {
                if (u.equals("2a19") || u.equals("0001")) { Log.i(TAG, "leído " + u + " [" + hex(v) + "]"); llego(ch, v); }
                else if (u.equals("2a24")) modelo = new String(v).trim();
                else if (u.equals("2a26")) firmware = new String(v).trim();
                avisar();
            }
            siguiente();
        }
        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic ch, int status) {
            if (Build.VERSION.SDK_INT < 33) onCharacteristicRead(g, ch, ch.getValue(), status);
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch, byte[] v) { llego(ch, v); }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch) {
            if (Build.VERSION.SDK_INT < 33) llego(ch, ch.getValue());
        }
        @Override public void onDescriptorWrite(BluetoothGatt g, android.bluetooth.BluetoothGattDescriptor d, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS) log("Activar avisos de " + d.getCharacteristic().getUuid().toString().substring(4, 8) + " falló: " + status);
            siguiente();
        }

        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic ch, int status) {
            ultimaEscrituraOk = status == BluetoothGatt.GATT_SUCCESS;
            if (status != BluetoothGatt.GATT_SUCCESS) log("Escritura en " + ch.getUuid().toString().substring(4, 8) + " falló: " + status);
            siguiente();
        }
    };

    static String props(int p) {
        StringBuilder s = new StringBuilder();
        if ((p & BluetoothGattCharacteristic.PROPERTY_READ) != 0) s.append("leer ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) s.append("escribir ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) s.append("escribir-sin-resp ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) s.append("notificar ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) s.append("indicar ");
        return s.toString().trim();
    }

    // ------------------------------------------------------------------ cola de operaciones (una a la vez)
    private synchronized void leer(String k) {
        BluetoothGattCharacteristic ch = carac.get(k);
        if (ch == null) return;
        cola.add(new Object[]{ch, null, k});
        if (!ocupado) siguiente0();
    }

    private void siguiente() { h.removeCallbacks(vigia); synchronized (this) { ocupado = false; } h.post(() -> { synchronized (Pulsera.this) { siguiente0(); } }); }

    private void siguiente0() {
        if (ocupado || gatt == null) return;
        Object[] op = cola.poll();
        if (op == null) return;
        if (op[0] instanceof Runnable) { ((Runnable) op[0]).run(); siguiente0(); return; }
        if ("esperar".equals(op[0])) {   // esperar la respuesta de la pulsera (aviso en 5002)
            if (respuestaLlego) { siguiente0(); return; }
            ocupado = true; esperando = true;
            h.removeCallbacks(vigia); h.postDelayed(vigia, 5000);
            return;
        }
        if (op[0] instanceof android.bluetooth.BluetoothGattDescriptor) {
            android.bluetooth.BluetoothGattDescriptor d = (android.bluetooth.BluetoothGattDescriptor) op[0];
            ocupado = true;
            boolean ok2;
            try {
                if (Build.VERSION.SDK_INT >= 33) ok2 = gatt.writeDescriptor(d, (byte[]) op[1]) == BluetoothGatt.GATT_SUCCESS;
                else { d.setValue((byte[]) op[1]); ok2 = gatt.writeDescriptor(d); }
            } catch (Throwable t) { ok2 = false; }
            if (!ok2) { ocupado = false; h.postDelayed(() -> { synchronized (Pulsera.this) { siguiente0(); } }, 100); return; }
            h.removeCallbacks(vigia); h.postDelayed(vigia, 3000);
            return;
        }
        BluetoothGattCharacteristic ch = (BluetoothGattCharacteristic) op[0];
        byte[] v = (byte[]) op[1];
        ocupado = true;
        boolean ok;
        try {
            if (v == null) ok = gatt.readCharacteristic(ch);
            else {
                int tipo = (ch.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                    ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
                if (Build.VERSION.SDK_INT >= 33) ok = gatt.writeCharacteristic(ch, v, tipo) == BluetoothGatt.GATT_SUCCESS;
                else { ch.setWriteType(tipo); ch.setValue(v); ok = gatt.writeCharacteristic(ch); }
                if (ok && tipo == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) { ocupado = false; h.postDelayed(() -> { synchronized (Pulsera.this) { siguiente0(); } }, 30); return; }
            }
        } catch (Throwable t) { ok = false; log("Error: " + t.getMessage()); }
        if (!ok) { ocupado = false; log("No se pudo enviar " + op[2]); h.postDelayed(() -> { synchronized (Pulsera.this) { siguiente0(); } }, 100); return; }
        // Por si la respuesta nunca llega, la cola no se queda pegada.
        h.removeCallbacks(vigia);
        h.postDelayed(vigia, 3000);
    }
    private final Runnable vigia = () -> { synchronized (Pulsera.this) {
        if (Pulsera.this.esperando) { Pulsera.this.esperando = false; log("La pulsera no respondió a tiempo"); if (Pulsera.this.alTerminarEscritura != null) { java.util.function.Consumer<Boolean> f = Pulsera.this.alTerminarEscritura; Pulsera.this.alTerminarEscritura = null; cola.clear(); h.post(() -> f.accept(false)); } }
        if (ocupado) { ocupado = false; siguiente0(); } } };

    // ------------------------------------------------------------------ archivos de la pulsera (alarma interna)
    private boolean esperando = false;
    private java.io.ByteArrayOutputStream recibido;
    private java.util.function.Consumer<byte[]> alRecibir;
    private java.util.function.Consumer<Boolean> alTerminarEscritura;
    private boolean respuestaOk = false, respuestaLlego = false;

    private synchronized void notificar(String k) {
        BluetoothGattCharacteristic ch = carac.get(k);
        if (ch == null || gatt == null) return;
        try { gatt.setCharacteristicNotification(ch, true); } catch (Throwable t) { }
        android.bluetooth.BluetoothGattDescriptor d = ch.getDescriptor(java.util.UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"));
        if (d == null) return;
        cola.add(new Object[]{d, android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE, "avisos " + k});
        if (!ocupado) siguiente0();
    }

    private void llego(BluetoothGattCharacteristic ch, byte[] v) {
        if (v == null) return;
        String u = ch.getUuid().toString().substring(4, 8);
        if (u.equals("2a19") && v.length > 0) { bateria = v[0] & 255; Bateria.de(ctx).nivel(bateria); avisar(); return; }
        if (u.equals("0001") && v.length >= 4 && ch.getService().getUuid().toString().toLowerCase().startsWith("156e0000")) {
            bateria = v[2] & 255;
            Bateria.de(ctx).detalle((v[0] & 255) | ((v[1] & 255) << 8), bateria, v[3] & 255);
            avisar(); return;
        }
        if (u.equals("5001") && recibido != null) {
            synchronized (this) {
                recibido.write(v, 0, v.length);
                byte[] f = recibido.toByteArray();
                int total = Archivo.largoTotal(f);
                if (total > 0 && f.length >= total) {
                    java.util.function.Consumer<byte[]> cb = alRecibir; recibido = null; alRecibir = null;
                    h.removeCallbacks(finLectura);
                    byte[] r = java.util.Arrays.copyOf(f, total);
                    h.post(() -> cb.accept(r));
                }
            }
        } else if (u.equals("5003") && v.length >= 1) {
            // 56 00 00 00 = en reposo · 54 00 01 00 = alarma sonando (llega en cada disparo) · 56 00 01 00 = detenida
            boolean ahora = (v[0] & 0x02) == 0;
            if (ahora && !sonando) { log("La alarma de la pulsera está sonando"); h.post(() -> Detener.mostrar(ctx)); }
            if (!ahora && sonando) { log("La alarma de la pulsera se detuvo"); h.post(() -> Detener.quitar(ctx)); }
            sonando = ahora;
        } else if (u.equals("2002") && v.length >= 1) {
            int t = v[0] & 255;
            if (t == 0x0a) {   // botón de la pulsera
                long ya = System.currentTimeMillis();
                if (ya - ultimoAvisoBoton > 1500) { ultimoAvisoBoton = ya; log("Botón de la pulsera apretado [" + hex(v) + "]"); }
                if (sonando && ya - ultimoBoton > 3000) { ultimoBoton = ya; log("Botón de la pulsera: detengo la alarma"); detenerAlarma("botón de la pulsera"); }
            } else if (t == 0x0d && v.length >= 5) {
                // 0d <cuál 01 crono / 02 temporizador> <estado: 80 corriendo, 40 pausado> <segundos LE>
                int cual = v[1] & 255, f = v[2] & 255, seg = (v[3] & 255) | ((v[4] & 255) << 8);
                long[] antes = reloj[cual & 3];
                reloj[cual & 3] = new long[]{f, seg, System.currentTimeMillis()};
                int fa = antes == null ? -1 : (int) antes[0] & 0xc0;
                if ((f & 0xc0) != fa) log((cual == 2 ? "Temporizador" : "Cronómetro") + ": " + ((f & 0x40) != 0 ? "en pausa" : (f & 0x80) != 0 ? "corriendo" : "detenido") + " (" + seg + " s)");
                avisar();
            } else if (t != 0x02 && t != 0x11) log("aviso 2002: " + hex(v));
        } else if (!u.equals("5001") && !u.equals("5002")) {
            log("aviso " + u + ": " + hex(v));
        } else if (u.equals("5002")) {
            log("respuesta de la pulsera: " + hex(v));
            synchronized (this) {
                respuestaLlego = true;
                respuestaOk = v.length >= 1 && v[0] == 0 && (v.length < 4 || (v[1] == 0 && v[2] == 0 && v[3] == 0));
                if (esperando) { esperando = false; h.removeCallbacks(vigia); ocupado = false; h.post(() -> { synchronized (Pulsera.this) { siguiente0(); } }); }
            }
        }
    }
    private final Runnable finLectura = () -> { synchronized (Pulsera.this) {
        if (alRecibir != null) { java.util.function.Consumer<byte[]> cb = alRecibir; alRecibir = null; recibido = null; log("No llegó el archivo completo"); cb.accept(null); } } };

    static byte[] comando(int cmd, String nombre) {
        byte[] n = nombre.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] r = new byte[2 + n.length]; r[0] = (byte) cmd; r[1] = 0;
        System.arraycopy(n, 0, r, 2, n.length);
        return r;
    }

    /** Lee un archivo de la pulsera (comando 06). Devuelve null si falla. */
    synchronized void leerArchivo(String nombre, java.util.function.Consumer<byte[]> cb) {
        BluetoothGattCharacteristic c = carac.get("archivoCmd");
        if (estado != Estado.LISTA || c == null) { log("No se puede leer: la pulsera no está lista"); h.post(() -> cb.accept(null)); return; }
        rapido();
        log("Leyendo archivo «" + nombre + "»");
        recibido = new java.io.ByteArrayOutputStream(); alRecibir = cb;
        cola.add(new Object[]{c, comando(6, nombre), "leer archivo"});
        if (!ocupado) siguiente0();
        h.postDelayed(finLectura, 6000);
    }

    /** Escribe un archivo en la pulsera: abrir (01), datos en trozos de 20 B, esperar OK, cerrar (00). También pone el reloj en hora. */
    synchronized void escribirArchivo(String nombre, byte[] datos, java.util.function.Consumer<Boolean> cb) {
        BluetoothGattCharacteristic c = carac.get("archivoCmd"), d = carac.get("archivoDatos"), r = carac.get("reloj");
        if (estado != Estado.LISTA || c == null || d == null) { log("No se puede escribir: la pulsera no está lista"); h.post(() -> cb.accept(false)); return; }
        rapido();
        log("Escribiendo archivo «" + nombre + "» (" + datos.length + " B)");
        respuestaOk = false; respuestaLlego = false; alTerminarEscritura = cb;
        if (r != null) cola.add(new Object[]{r, Archivo.reloj(), "reloj"});
        cola.add(new Object[]{c, comando(1, nombre), "abrir"});
        for (int i = 0; i < datos.length; i += 20) cola.add(new Object[]{d, java.util.Arrays.copyOfRange(datos, i, Math.min(datos.length, i + 20)), "datos"});
        cola.add(new Object[]{"esperar", null, "esperar"});
        cola.add(new Object[]{c, comando(0, nombre), "cerrar"});
        cola.add(new Object[]{(Runnable) () -> {
            java.util.function.Consumer<Boolean> f = alTerminarEscritura; alTerminarEscritura = null;
            boolean ok = respuestaOk;
            log(ok ? "Archivo guardado en la pulsera" : "La pulsera rechazó el archivo");
            if (f != null) h.post(() -> f.accept(ok));
        }, null, "fin"});
        if (!ocupado) siguiente0();
    }

    volatile boolean sonando = false;
    /** Último estado informado por la pulsera: [1] cronómetro, [2] temporizador → {banderas, segundos, cuándo}. */
    final long[][] reloj = new long[4][];

    /** Escribe en 7001 (botones, temporizador, cronómetro). Si confirmar, vibra 2 veces como la app oficial. */
    synchronized void enviar7001(byte[] v, boolean confirmar, java.util.function.Consumer<Boolean> cb) {
        BluetoothGattCharacteristic c = carac.get("botones"), vib = carac.get("vibe");
        if (estado != Estado.LISTA || c == null) { log("La pulsera no está lista"); if (cb != null) h.post(() -> cb.accept(false)); return; }
        log("→ 7001 [" + hex(v) + "]");
        ultimaEscrituraOk = false;
        cola.add(new Object[]{c, v, "7001"});
        cola.add(new Object[]{(Runnable) () -> {
            boolean ok = ultimaEscrituraOk;
            if (ok && confirmar && vib != null) cola.addFirst(new Object[]{vib, new byte[]{(byte) 0x82, 0x0c, 0x64, 0x16, 0x16}, "confirmación"});
            if (cb != null) h.post(() -> cb.accept(ok));
        }, null, "fin 7001"});
        if (!ocupado) siguiente0();
    }
    private volatile boolean ultimaEscrituraOk = false;

    /** Configura un botón de la pulsera (7001) y, si lo acepta, vibra 2 veces para confirmar (como la app oficial). */
    synchronized void configurarBoton(byte[] v, java.util.function.Consumer<Boolean> cb) {
        BluetoothGattCharacteristic c = carac.get("botones"), vib = carac.get("vibe");
        if (estado != Estado.LISTA || c == null) { log("No puedo configurar el botón: la pulsera no está lista"); h.post(() -> cb.accept(false)); return; }
        log("→ botón [" + hex(v) + "]");
        ultimaEscrituraOk = false;
        cola.add(new Object[]{c, v, "botón"});
        cola.add(new Object[]{(Runnable) () -> {
            boolean ok = ultimaEscrituraOk;
            if (ok && vib != null) cola.addFirst(new Object[]{vib, new byte[]{(byte) 0x82, 0x0c, 0x64, 0x16, 0x16}, "confirmación"});
            h.post(() -> cb.accept(ok));
        }, null, "fin botón"});
        if (!ok0()) siguiente0();
    }
    private boolean ok0() { return ocupado; }
    private long ultimoBoton = 0, ultimoAvisoBoton = 0;

    /** Detiene la alarma que está sonando en la pulsera (lo mismo que hace la app oficial: 5001 ← 02 00). */
    synchronized boolean detenerAlarma(String por) {
        limpiarPendientes();   // lo que estaba en espera (zaps incluidos) ya no se manda
        BluetoothGattCharacteristic c = carac.get("archivoCmd");
        if (c == null || gatt == null) { log("No puedo detener: la pulsera no está conectada"); conectar(); return false; }
        // Primero en la cola: no espera detrás de otras escrituras (por ejemplo, pasar las alarmas al conectar).
        cola.addFirst(new Object[]{c, new byte[]{2, 0}, "detener"});
        if (!ocupado) siguiente0();
        Datos.anotar(ctx, "Alarma detenida (" + por + ")");
        // Si a los 3 s la pulsera sigue avisando que suena, se insiste (hasta 30 s).
        final long desde = System.currentTimeMillis();
        h.postDelayed(new Runnable() { @Override public void run() {
            if (!sonando || System.currentTimeMillis() - desde > 30000) return;
            BluetoothGattCharacteristic c2 = carac.get("archivoCmd");
            if (c2 != null && gatt != null) synchronized (Pulsera.this) { cola.addFirst(new Object[]{c2, new byte[]{2, 0}, "detener (otra vez)"}); if (!ocupado) siguiente0(); }
            h.postDelayed(this, 3000);
        } }, 3000);
        return true;
    }

    /** Descarta todo lo que estaba esperando a que la pulsera se conectara. */
    synchronized void limpiarPendientes() {
        if (!pendientes.isEmpty()) log("Descarto " + pendientes.size() + " aviso(s) en espera");
        pendientes.clear();
    }

    /** Pone el reloj de la pulsera en la hora del teléfono. */
    synchronized void ponerReloj() {
        BluetoothGattCharacteristic r = carac.get("reloj");
        if (r == null) return;
        cola.add(new Object[]{r, Archivo.reloj(), "reloj"});
        if (!ocupado) siguiente0();
    }

    // ------------------------------------------------------------------ estímulos
    /** Código de tiempo del firmware 5.4.73+ (el valor por defecto de la app es 640 → 0x18). */
    static int codigoTiempo(int t) {
        if (t > 10000) return 62;
        if (t >= 3000) return ((t - 3000) / 500) | 48;
        if (t >= 1000) return ((t - 1000) / 100) | 32;
        if (t >= 200) return ((t - 200) / 50) | 16;
        return (t / 10);
    }

    static byte[] paquete(String tipo, int intensidad, int veces) {
        int rr = 0x80 + Math.max(1, Math.min(127, veces));
        int ii = Math.max(5, Math.min(100, intensidad));   // la app oficial va de 5 a 100
        if ("zap".equals(tipo)) return new byte[]{(byte) rr, (byte) ii};
        int t = codigoTiempo(500);   // 0x16, igual que la app oficial
        return new byte[]{(byte) rr, 0x0c, (byte) ii, (byte) t, (byte) t};
    }

    /** Envía un estímulo. Si la pulsera no está lista, lo guarda hasta 2 minutos y lo manda al conectarse. */
    synchronized void estimulo(String tipo, int intensidad, int veces, String motivo) {
        estimulos++;
        BluetoothGattCharacteristic ch = carac.get(tipo);
        if (estado != Estado.LISTA || ch == null || gatt == null) {
            // Nunca se guarda un zap para después: llegaría tarde (por ejemplo, con la alarma ya apagada).
            if ("zap".equals(tipo)) { log("Zap descartado: la pulsera no está lista (" + (motivo != null ? motivo : "") + ")"); conectar(); return; }
            pendientes.clear();   // solo el último aviso; no una ráfaga al reconectar
            pendientes.add(new Object[]{System.currentTimeMillis(), tipo, intensidad, veces, motivo});
            log("En espera (" + Datos.describir(tipo, intensidad, veces) + "): la pulsera no está lista");
            conectar();
            return;
        }
        byte[] v = paquete(tipo, intensidad, veces);
        log("→ " + Datos.describir(tipo, intensidad, veces) + (motivo != null ? " · " + motivo : "") + "  [" + hex(v) + "]");
        cola.add(new Object[]{ch, v, tipo});
        if (!ocupado) siguiente0();
    }

    private synchronized void vaciarPendientes() {
        long ahora = System.currentTimeMillis();
        Object[] p;
        while ((p = pendientes.poll()) != null)
            if (ahora - (long) p[0] < 10000) estimulo((String) p[1], (int) p[2], (int) p[3], (String) p[4]);
    }

    boolean leyendoTodo = false;
    /** Diagnóstico: lee todas las características legibles y deja el valor en el registro. */
    synchronized void leerTodo() {
        if (gatt == null) return;
        leyendoTodo = true;
        for (BluetoothGattService s : gatt.getServices())
            for (BluetoothGattCharacteristic ch : s.getCharacteristics())
                if ((ch.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0) cola.add(new Object[]{ch, null, "leer"});
        if (!ocupado) siguiente0();
    }

    /** Diagnóstico: escribe bytes crudos en cualquier característica (uuid completo). */
    synchronized boolean escribirCrudo(String uuid, byte[] v) {
        if (gatt == null) return false;
        for (BluetoothGattService s : gatt.getServices())
            for (BluetoothGattCharacteristic ch : s.getCharacteristics())
                if (ch.getUuid().toString().equalsIgnoreCase(uuid)) {
                    log("→ crudo " + uuid.substring(4, 8) + " [" + hex(v) + "]");
                    cola.add(new Object[]{ch, v, "crudo"});
                    if (!ocupado) siguiente0();
                    return true;
                }
        return false;
    }

    static String hex(byte[] v) { StringBuilder s = new StringBuilder(); for (byte b : v) s.append(String.format("%02x ", b)); return s.toString().trim(); }
    static byte[] deHex(String s) {
        s = s.replaceAll("[^0-9a-fA-F]", "");
        if (s.length() % 2 == 1) s = "0" + s;
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }
}
