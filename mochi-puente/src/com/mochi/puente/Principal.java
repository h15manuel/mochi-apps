package com.mochi.puente;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.res.ColorStateList;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pantalla principal: el conector arriba, después los módulos (una tarjeta con el ícono de cada app y
 * si está en línea; al tocarla se abre su detalle), permisos y registro.
 */
public class Principal extends Activity {
    static final int FONDO = Color.BLACK, TARJETA = 0xFF141416, CAMPO = 0xFF222225, TEXTO2 = 0xFF9A9AA0,
        SAKURA = 0xFFF4A7C3, VERDE = 0xFF4ADE80, AMBAR = 0xFFFBBF24, ROJO = 0xFFF87171;

    private TextView estadoConector, registro;
    private View puntoConector;
    private Button encender;
    private EditText direccion, clave;
    private LinearLayout permisos, listaModulos, listaIas;
    private String abierto; // id del módulo con el detalle abierto
    private final java.util.Map<String, Modulos.Estado> estados = new java.util.HashMap<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(FONDO);
        getWindow().setNavigationBarColor(FONDO);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(28), dp(18), dp(28));

        col.addView(texto("Mochi Puente", 32, Color.WHITE, true));
        TextView sub = texto("Tus IA manejan tus apps. Cada app es un módulo.", 15, TEXTO2, false);
        sub.setPadding(0, dp(6), 0, dp(14));
        col.addView(sub);

        // conector
        LinearLayout con = tarjeta(col);
        LinearLayout cab = new LinearLayout(this);
        cab.setGravity(Gravity.CENTER_VERTICAL);
        puntoConector = punto(TEXTO2);
        cab.addView(puntoConector);
        TextView tc = texto("Conector", 18, Color.WHITE, true);
        tc.setPadding(dp(10), 0, 0, 0);
        cab.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        con.addView(cab);
        estadoConector = ayuda("");
        con.addView(estadoConector);
        encender = boton("Encender el puente", true);
        encender.setOnClickListener(v -> {
            if (Servicio.ajustes(this).getBoolean("encendido", false)) Servicio.apagar(this);
            else { pedirNotificaciones(); Servicio.encender(this); }
            pintar();
        });
        con.addView(encender, margen(12));
        TextView editar = texto("Cambiar dirección o clave", 14, SAKURA, true);
        editar.setPadding(0, dp(12), 0, 0);
        LinearLayout formulario = new LinearLayout(this);
        formulario.setOrientation(LinearLayout.VERTICAL);
        formulario.setVisibility(Servicio.ajustes(this).getString("conector", "").isEmpty() ? View.VISIBLE : View.GONE);
        editar.setOnClickListener(v -> formulario.setVisibility(formulario.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        con.addView(editar);
        formulario.addView(ayuda("Lo normal es que lo cargue el script configurar.sh por ADB. A mano: la dirección del Worker y la clave del celular (queda cifrada aquí)."));
        direccion = campo("https://mochi-puente.tu-cuenta.workers.dev", false);
        direccion.setText(Servicio.ajustes(this).getString("conector", ""));
        formulario.addView(direccion, margen(10));
        clave = campo(Boveda.leer(this, "clave_celular") != null ? "Clave guardada (escribe otra para cambiarla)" : "Clave del celular", true);
        formulario.addView(clave, margen(8));
        Button guardar = boton("Guardar", false);
        guardar.setOnClickListener(v -> {
            Servicio.ajustes(this).edit().putString("conector", direccion.getText().toString().trim()).apply();
            String k = clave.getText().toString().trim();
            if (!k.isEmpty()) { Boveda.guardar(this, "clave_celular", k); clave.setText(""); clave.setHint("Clave guardada (escribe otra para cambiarla)"); }
            Registro.anotar("Conector guardado");
            if (Servicio.ajustes(this).getBoolean("encendido", false)) { Servicio.apagar(this); Servicio.encender(this); }
            formulario.setVisibility(View.GONE);
            pintar();
        });
        formulario.addView(guardar, margen(10));
        con.addView(formulario);

        // 1.6: inteligencias artificiales (cada una con su interruptor; se revisa en el conector)
        LinearLayout ias = tarjeta(col);
        ias.addView(texto("Inteligencias artificiales", 18, Color.WHITE, true));
        listaIas = new LinearLayout(this);
        listaIas.setOrientation(LinearLayout.VERTICAL);
        ias.addView(listaIas);

        // módulos
        TextView tm = texto("Módulos", 20, Color.WHITE, true);
        tm.setPadding(dp(4), dp(22), 0, 0);
        col.addView(tm);
        listaModulos = new LinearLayout(this);
        listaModulos.setOrientation(LinearLayout.VERTICAL);
        col.addView(listaModulos);

        // permisos
        LinearLayout per = tarjeta(col);
        per.addView(texto("Permisos", 18, Color.WHITE, true));
        per.addView(ayuda("Para que tus IA puedan abrir Mochy o Mochi Tube con la pantalla apagada o desde otra app."));
        permisos = new LinearLayout(this);
        permisos.setOrientation(LinearLayout.VERTICAL);
        per.addView(permisos);

        // registro
        LinearLayout reg = tarjeta(col);
        reg.addView(texto("Registro", 18, Color.WHITE, true));
        registro = texto("", 12, TEXTO2, false);
        registro.setTypeface(Typeface.MONOSPACE);
        registro.setPadding(0, dp(8), 0, 0);
        reg.addView(registro);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(FONDO);
        sv.setFillViewport(true);
        sv.addView(col);
        setContentView(sv);
        for (int i = 0; i < col.getChildCount(); i++) aparecer(col.getChildAt(i), i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Registro.escuchar(() -> runOnUiThread(this::pintar));
        pintar();
        revisarModulos();
        if (Ias.estado == null) Ias.pedir();
    }

    @Override
    protected void onPause() { Registro.escuchar(null); super.onPause(); }

    private void revisarModulos() {
        new Thread(() -> {
            for (Modulos.Modulo m : Modulos.TODOS) {
                Modulos.Estado e = Modulos.estado(this, m);
                runOnUiThread(() -> { estados.put(m.id, e); pintarModulos(); });
            }
        }).start();
    }

    private void pintar() {
        boolean on = Servicio.ajustes(this).getBoolean("encendido", false);
        boolean conectado = on && "Conectado".equals(Registro.conector);
        estadoConector.setText(!on ? "Apagado. Enciéndelo para que tus IA puedan usar los módulos." : conectado ? "En línea: tus IA ya pueden usar los módulos." : Registro.conector);
        tinte(puntoConector, conectado ? VERDE : on ? AMBAR : TEXTO2);
        encender.setText(on ? "Apagar el puente" : "Encender el puente");
        registro.setText(Registro.texto().isEmpty() ? "Nada todavía." : Registro.texto());
        pintarIas();
        pintarModulos();
        pintarPermisos();
    }

    // ---------- 1.6: inteligencias artificiales ----------
    private void pintarIas() {
        listaIas.removeAllViews();
        String base = Servicio.ajustes(this).getString("conector", "").trim().replaceAll("/+$", "");
        JSONObject e = Ias.estado;
        if (e == null) {
            listaIas.addView(ayuda("Enciende el puente para ver y manejar las IA. Cada IA (Claude, ChatGPT, Gemini…) se conecta con su propia sesión y tú la apruebas aquí."));
            return;
        }
        JSONArray pend = e.optJSONArray("pendientes");
        for (int i = 0; pend != null && i < pend.length(); i++) {
            JSONObject p = pend.optJSONObject(i);
            if (p != null && Ias.restanteMs(p) > 0) listaIas.addView(solicitud(p), margen(12));
        }
        JSONArray provs = e.optJSONArray("proveedores");
        for (int i = 0; provs != null && i < provs.length(); i++) {
            JSONObject p = provs.optJSONObject(i);
            if (p != null) listaIas.addView(proveedor(p), margen(12));
        }
        if (!base.isEmpty()) {
            listaIas.addView(ayuda("Para conectar una IA: en sus ajustes agrega un conector MCP personalizado con esta dirección (sin claves) y apruébalo aquí:"), margen(10));
            TextView dir = texto(base + "/mcp", 13.5f, SAKURA, false);
            dir.setTypeface(Typeface.MONOSPACE);
            dir.setPadding(0, dp(6), 0, 0);
            dir.setTextIsSelectable(true);
            listaIas.addView(dir);
            Button copiar = boton("Copiar dirección", false);
            copiar.setOnClickListener(v -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Mochi Puente", base + "/mcp"));
                Toast.makeText(this, "Dirección copiada", Toast.LENGTH_SHORT).show();
            });
            listaIas.addView(copiar, margen(8));
        }
    }

    private View solicitud(JSONObject p) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(14), dp(12), dp(14), dp(14));
        GradientDrawable g = fondo(CAMPO, dp(20));
        g.setStroke(dp(2), SAKURA);
        t.setBackground(g);
        t.addView(texto(p.optString("ia") + " quiere conectarse", 16, Color.WHITE, true));
        String cod = p.optString("codigo");
        TextView c = texto(cod.length() == 6 ? cod.substring(0, 3) + " " + cod.substring(3) : cod, 30, SAKURA, true);
        c.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        c.setPadding(0, dp(6), 0, 0);
        t.addView(c);
        String origen = p.optBoolean("local") ? "Desde un computador (" + p.optString("host") + "), se presenta como «" + p.optString("cliente") + "»."
            : "Vuelve a " + p.optString("host") + ".";
        t.addView(ayuda("Apruébala solo si tú la estás conectando y la página muestra este mismo código. " + origen
            + " Vence en " + Math.max(1, Ias.restanteMs(p) / 60_000) + " min."));
        LinearLayout botones = new LinearLayout(this);
        Button no = boton("Rechazar", false), si = boton("Aprobar", true);
        no.setOnClickListener(v -> { if (!Ias.aprobar(p.optString("id"), false)) sinConexion(); });
        si.setOnClickListener(v -> { if (!Ias.aprobar(p.optString("id"), true)) sinConexion(); });
        LinearLayout.LayoutParams mitad = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        botones.addView(no, mitad);
        LinearLayout.LayoutParams mitad2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        mitad2.leftMargin = dp(10);
        botones.addView(si, mitad2);
        t.addView(botones, margen(12));
        return t;
    }

    private View proveedor(JSONObject p) {
        String id = p.optString("id");
        boolean enlace = "enlace".equals(id), activo = p.optBoolean("activo");
        JSONArray con = p.optJSONArray("conexiones");
        int n = con == null ? 0 : con.length();
        long ultimo = 0;
        for (int i = 0; i < n; i++) ultimo = Math.max(ultimo, con.optJSONObject(i).optLong("ultimo"));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        String detalle = enlace
            ? (activo ? "Cualquiera con la dirección larga entra. Apágalo cuando hayas conectado tus IA con la dirección nueva."
                      : "Apagado: la dirección larga ya no sirve.")
            : n == 0 ? "Sin conectar"
            : n + (n == 1 ? " conexión" : " conexiones") + (ultimo > 0 ? " · usada " + hace(ultimo) : "") + (activo ? "" : " · apagada");
        boolean conInterruptor = enlace || n > 0;
        t.addView(filaInterruptor(p.optString("nombre"), detalle, conInterruptor ? activo : null,
            on -> Ias.accion(on ? "activar" : "apagar", id)));
        if (conInterruptor && activo) {
            boolean teles = p.optBoolean("teles", true);
            View f = filaInterruptor("Teles", teles ? "Puede manejar las teles (directo y por el celular)." : "Sin acceso a las teles.", teles,
                on -> Ias.accion(on ? "teles_si" : "teles_no", id));
            f.setPadding(dp(18), dp(6), 0, 0);
            t.addView(f);
        }
        if (!enlace && n > 0) {
            TextView quitar = texto("Quitar sus conexiones", 13.5f, ROJO, true);
            quitar.setPadding(0, dp(8), 0, 0);
            quitar.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("¿Quitar " + p.optString("nombre") + "?")
                .setMessage("Se borran sus sesiones. Para volver a usarla tendrás que conectarla y aprobarla de nuevo.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Quitar", (d, w) -> { if (!Ias.accion("quitar", id)) sinConexion(); })
                .show());
            t.addView(quitar);
        }
        return t;
    }

    private interface AlCambiar { boolean cambio(boolean on); }

    /** Nombre, detalle y un interruptor (o nada si encendido es null). */
    private View filaInterruptor(String nombre, String detalle, Boolean encendido, AlCambiar alCambiar) {
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout textos = new LinearLayout(this);
        textos.setOrientation(LinearLayout.VERTICAL);
        textos.addView(texto(nombre, 16, Color.WHITE, true));
        TextView d = texto(detalle, 13, TEXTO2, false);
        d.setPadding(0, dp(2), dp(8), 0);
        textos.addView(d);
        f.addView(textos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (encendido != null) {
            Switch sw = new Switch(this);
            sw.setChecked(encendido);
            sw.setThumbTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {SAKURA, 0xFF8A8A90}));
            sw.setTrackTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {0x88F4A7C3, 0xFF3A3A3E}));
            sw.setOnCheckedChangeListener((b, on) -> {
                if (!alCambiar.cambio(on)) { b.setOnCheckedChangeListener(null); b.setChecked(!on); sinConexion(); pintar(); }
            });
            f.addView(sw);
        }
        return f;
    }

    private void sinConexion() { Toast.makeText(this, "El puente no está conectado", Toast.LENGTH_SHORT).show(); }

    private static String hace(long ms) {
        long min = Math.max(0, (System.currentTimeMillis() - ms) / 60_000);
        if (min < 1) return "recién";
        if (min < 60) return "hace " + min + " min";
        if (min < 48 * 60) return "hace " + (min / 60) + " h";
        return "hace " + (min / 1440) + " días";
    }

    // ---------- módulos ----------
    private void pintarModulos() {
        listaModulos.removeAllViews();
        for (Modulos.Modulo m : Modulos.TODOS) listaModulos.addView(tarjetaModulo(m), margen(10));
    }

    private View tarjetaModulo(Modulos.Modulo m) {
        Modulos.Estado e = estados.get(m.id);
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        t.setBackground(fondo(TARJETA, dp(26)));

        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout marco = new FrameLayout(this);
        ImageView ic = new ImageView(this);
        Drawable d = Modulos.icono(this, m);
        if (d != null) ic.setImageDrawable(d); else ic.setBackground(fondo(CAMPO, dp(14)));
        marco.addView(ic, new FrameLayout.LayoutParams(dp(48), dp(48)));
        View p = punto(e == null ? TEXTO2 : color(e.nivel));
        p.setLayoutParams(new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.END | Gravity.BOTTOM));
        ((GradientDrawable) p.getBackground()).setStroke(dp(2), TARJETA);
        marco.addView(p);
        fila.addView(marco, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout textos = new LinearLayout(this);
        textos.setOrientation(LinearLayout.VERTICAL);
        textos.setPadding(dp(14), 0, 0, 0);
        textos.addView(texto(m.nombre, 17, Color.WHITE, true));
        TextView est = texto(e == null ? "Revisando…" : e.texto, 13.5f, e == null ? TEXTO2 : color(e.nivel), false);
        est.setPadding(0, dp(3), 0, 0);
        textos.addView(est);
        fila.addView(textos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        fila.addView(texto(m.id.equals(abierto) ? "▴" : "▾", 18, TEXTO2, false));
        t.addView(fila);

        if (m.id.equals(abierto)) t.addView(detalle(m));
        fila.setOnClickListener(v -> { abierto = m.id.equals(abierto) ? null : m.id; pintarModulos(); });
        presionable(fila);
        return t;
    }

    private View detalle(Modulos.Modulo m) {
        LinearLayout d = new LinearLayout(this);
        d.setOrientation(LinearLayout.VERTICAL);
        d.setPadding(0, dp(10), 0, 0);
        d.addView(ayuda(m.descripcion));
        if (!Modulos.instalada(this, m)) {
            d.addView(ayuda("Instala " + m.nombre + " para usar este módulo."));
            return d;
        }
        if (m == Modulos.MOCHY) {
            boolean vin = Mochy.vinculado(this);
            d.addView(ayuda(vin ? "Vinculado con " + Mochy.nombreMochy(this) + "."
                : "En Mochy: Integración de dispositivos › Añadir dispositivo. Escribe aquí el «Código de modo vinculación»."));
            EditText codigo = campo("Código de 6 dígitos", false);
            codigo.setInputType(InputType.TYPE_CLASS_NUMBER);
            d.addView(codigo, margen(10));
            TextView aviso = ayuda("");
            Button vincularBtn = boton(vin ? "Vincular de nuevo" : "Vincular", !vin);
            vincularBtn.setOnClickListener(v -> vincular(codigo, vincularBtn, aviso));
            d.addView(vincularBtn, margen(10));
            d.addView(aviso);
            Button probar = boton("Probar ahora", false);
            probar.setOnClickListener(v -> { estados.remove(m.id); pintarModulos(); revisarModulos(); });
            d.addView(probar, margen(8));
        } else if (m == Modulos.TUBE) {
            d.addView(ayuda(Modulos.abreYoutube(this)
                ? "Android le pasa los enlaces de YouTube a Mochi Tube. Listo."
                : "En los ajustes de Mochi Tube, «Abrir de forma predeterminada», activa los enlaces de YouTube."));
            Button ajustes = boton("Abrir enlaces de Mochi Tube", false);
            ajustes.setOnClickListener(v -> {
                try { startActivity(new Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:" + Modulos.paquete(this, m)))); }
                catch (Exception ex) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + Modulos.paquete(this, m)))); }
            });
            d.addView(ajustes, margen(10));
        }
        return d;
    }

    private void vincular(EditText codigo, Button btn, TextView aviso) {
        final String c = codigo.getText().toString();
        btn.setEnabled(false);
        aviso.setTextColor(TEXTO2);
        aviso.setText("Vinculando…");
        new Thread(() -> {
            String msg; boolean bien;
            try { msg = "Listo: vinculado con " + Mochy.vincular(this, c) + "."; bien = true; Registro.anotar("Vinculado con Mochy"); }
            catch (java.net.ConnectException e) { msg = "No encontré a Mochy. Abre «Añadir dispositivo» en Mochy y vuelve a intentar."; bien = false; }
            catch (Exception e) { msg = e.getMessage() == null ? "No se pudo vincular." : e.getMessage(); bien = false; }
            final String m = msg; final boolean ok = bien;
            runOnUiThread(() -> {
                btn.setEnabled(true);
                aviso.setText(m);
                aviso.setTextColor(ok ? VERDE : ROJO);
                if (ok) { codigo.setText(""); revisarModulos(); }
            });
        }).start();
    }

    // ---------- permisos ----------
    private void pintarPermisos() {
        permisos.removeAllViews();
        boolean notif = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        permiso("Notificaciones", notif, this::pedirNotificaciones);
        permiso("Mostrar sobre otras apps", Settings.canDrawOverlays(this), () ->
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        PowerManager pm = getSystemService(PowerManager.class);
        permiso("Batería sin restricciones", pm.isIgnoringBatteryOptimizations(getPackageName()), () ->
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))));
        if (Build.VERSION.SDK_INT >= 37) {
            String red = "android.permission.ACCESS_LOCAL_NETWORK";
            permiso("Red local", checkSelfPermission(red) == PackageManager.PERMISSION_GRANTED, () -> requestPermissions(new String[] {red}, 2));
        }
    }

    private void permiso(String nombre, boolean listo, Runnable pedir) {
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(0, dp(10), 0, 0);
        f.addView(texto(nombre, 15, Color.WHITE, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (listo) f.addView(texto("Listo", 14, VERDE, true));
        else {
            Button b = boton("Activar", false);
            b.setOnClickListener(v -> pedir.run());
            f.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        }
        permisos.addView(f);
    }

    private void pedirNotificaciones() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    @Override
    public void onRequestPermissionsResult(int r, String[] p, int[] g) { pintar(); }

    // ---------- piezas de la familia Mochi ----------
    private static int color(int nivel) { return nivel == Modulos.EN_LINEA ? VERDE : nivel == Modulos.AVISO ? AMBAR : ROJO; }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private View punto(int color) {
        View v = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        v.setBackground(g);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(10), dp(10)));
        return v;
    }

    private static void tinte(View punto, int color) { ((GradientDrawable) punto.getBackground()).setColor(color); }

    private TextView texto(String s, float sp, int color, boolean negrita) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setTypeface(Typeface.create(negrita ? "sans-serif-medium" : "sans-serif", negrita ? Typeface.BOLD : Typeface.NORMAL));
        t.setLetterSpacing(-0.02f);
        return t;
    }

    private TextView ayuda(String s) {
        TextView t = texto(s, 13.5f, TEXTO2, false);
        t.setPadding(0, dp(6), 0, 0);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    private static GradientDrawable fondo(int color, float radio) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(radio); return g;
    }

    private LinearLayout tarjeta(LinearLayout padre) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(18), dp(16), dp(18), dp(18));
        t.setBackground(fondo(TARJETA, dp(26)));
        padre.addView(t, margen(12));
        return t;
    }

    private EditText campo(String pista, boolean secreto) {
        EditText e = new EditText(this);
        e.setHint(pista); e.setHintTextColor(0xFF5E5E62); e.setTextColor(Color.WHITE); e.setTextSize(15);
        e.setSingleLine(true);
        e.setBackground(fondo(CAMPO, dp(16)));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setInputType(secreto ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        return e;
    }

    private Button boton(String s, boolean principal) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setTextColor(principal ? Color.BLACK : Color.WHITE);
        b.setBackground(fondo(principal ? SAKURA : CAMPO, dp(999)));
        b.setStateListAnimator(null);
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setMinHeight(dp(48));
        presionable(b);
        return b;
    }

    private static void presionable(View b) {
        b.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(110).setInterpolator(new DecelerateInterpolator()).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(2.2f)).start();
            return false;
        });
    }

    private LinearLayout.LayoutParams margen(int arriba) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(arriba);
        return p;
    }

    private static void aparecer(View v, int orden) {
        v.setAlpha(0f); v.setTranslationY(40);
        v.animate().alpha(1f).translationY(0).setStartDelay(45L * orden).setDuration(420).setInterpolator(new DecelerateInterpolator(2f)).start();
    }
}
