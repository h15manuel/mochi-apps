package com.mochi.puente;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Una sola pantalla: estado, conector, vincular con Mochy, permisos y registro. */
public class Principal extends Activity {
    static final int FONDO = Color.BLACK, TARJETA = 0xFF141416, CAMPO = 0xFF222225, TEXTO2 = 0xFF9A9AA0,
        SAKURA = 0xFFF4A7C3, VERDE = 0xFF4ADE80, ROJO = 0xFFF87171;

    private TextView estadoConector, estadoMochy, registro, avisoVincular;
    private Button encender, vincularBtn;
    private EditText direccion, clave, codigo;
    private LinearLayout permisos;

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
        TextView sub = texto("Claude maneja tus apps: Mochy Music y Mochi Tube.", 15, TEXTO2, false);
        sub.setPadding(0, dp(6), 0, dp(14));
        col.addView(sub);

        // estado
        LinearLayout est = tarjeta(col);
        estadoConector = fila(est, "Conector");
        estadoMochy = fila(est, "Mochy Music");
        encender = boton("Encender el puente", true);
        encender.setOnClickListener(v -> {
            if (Servicio.ajustes(this).getBoolean("encendido", false)) Servicio.apagar(this);
            else { pedirNotificaciones(); Servicio.encender(this); }
            pintar();
        });
        est.addView(encender, margen(14));

        // conector
        LinearLayout con = tarjeta(col);
        con.addView(titulo("Conector de Claude"));
        con.addView(ayuda("La dirección de tu Worker de Cloudflare y la clave del celular (el secreto MOCHI_PUENTE_PHONE_KEY). La clave queda cifrada en este celular."));
        direccion = campo("https://mochi-puente.tu-cuenta.workers.dev", false);
        direccion.setText(Servicio.ajustes(this).getString("conector", ""));
        con.addView(direccion, margen(10));
        clave = campo(Boveda.leer(this, "clave_celular") != null ? "Clave guardada (escribe otra para cambiarla)" : "Clave del celular", true);
        con.addView(clave, margen(8));
        Button guardar = boton("Guardar", false);
        guardar.setOnClickListener(v -> {
            Servicio.ajustes(this).edit().putString("conector", direccion.getText().toString().trim()).apply();
            String k = clave.getText().toString().trim();
            if (!k.isEmpty()) { Boveda.guardar(this, "clave_celular", k); clave.setText(""); clave.setHint("Clave guardada (escribe otra para cambiarla)"); }
            Registro.anotar("Conector guardado");
            if (Servicio.ajustes(this).getBoolean("encendido", false)) { Servicio.apagar(this); Servicio.encender(this); }
        });
        con.addView(guardar, margen(10));

        // vincular
        LinearLayout vin = tarjeta(col);
        vin.addView(titulo("Vincular con Mochy Music"));
        vin.addView(ayuda("En Mochy: Integración de dispositivos › Añadir dispositivo. Escribe aquí el «Código de modo vinculación» de 6 dígitos. Se hace una sola vez."));
        codigo = campo("123456", false);
        codigo.setInputType(InputType.TYPE_CLASS_NUMBER);
        vin.addView(codigo, margen(10));
        vincularBtn = boton("Vincular", false);
        vincularBtn.setOnClickListener(v -> vincular());
        vin.addView(vincularBtn, margen(10));
        avisoVincular = ayuda("");
        vin.addView(avisoVincular);

        // permisos
        LinearLayout per = tarjeta(col);
        per.addView(titulo("Permisos"));
        per.addView(ayuda("Para que Claude pueda abrir Mochy o Mochi Tube con la pantalla apagada o desde otra app."));
        permisos = new LinearLayout(this);
        permisos.setOrientation(LinearLayout.VERTICAL);
        per.addView(permisos);

        // registro
        LinearLayout reg = tarjeta(col);
        reg.addView(titulo("Registro"));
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
        if (Mochy.vinculado(this) && Registro.mochy.equals("Sin vincular")) Registro.estado(null, "Vinculado con " + Mochy.nombreMochy(this));
        Registro.escuchar(() -> runOnUiThread(this::pintar));
        pintar();
    }

    @Override
    protected void onPause() { Registro.escuchar(null); super.onPause(); }

    private void pintar() {
        boolean on = Servicio.ajustes(this).getBoolean("encendido", false);
        estadoConector.setText(on ? Registro.conector : "Apagado");
        estadoConector.setTextColor("Conectado".equals(Registro.conector) && on ? VERDE : on ? SAKURA : TEXTO2);
        estadoMochy.setText(Mochy.vinculado(this) ? Registro.mochy : "Sin vincular");
        estadoMochy.setTextColor(Mochy.vinculado(this) ? VERDE : TEXTO2);
        encender.setText(on ? "Apagar el puente" : "Encender el puente");
        vincularBtn.setText(Mochy.vinculado(this) ? "Vincular de nuevo" : "Vincular");
        registro.setText(Registro.texto().isEmpty() ? "Nada todavía." : Registro.texto());
        pintarPermisos();
    }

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
        TextView n = texto(nombre, 15, Color.WHITE, false);
        f.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (listo) {
            f.addView(texto("Listo", 14, VERDE, true));
        } else {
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

    private void vincular() {
        final String c = codigo.getText().toString();
        vincularBtn.setEnabled(false);
        avisoVincular.setTextColor(TEXTO2);
        avisoVincular.setText("Vinculando…");
        new Thread(() -> {
            String msg; boolean bien;
            try { msg = "Listo: vinculado con " + Mochy.vincular(this, c) + "."; bien = true; Registro.anotar("Vinculado con Mochy"); }
            catch (java.net.ConnectException e) { msg = "No encontré a Mochy. Abre «Añadir dispositivo» en Mochy y vuelve a intentar."; bien = false; }
            catch (Exception e) { msg = e.getMessage() == null ? "No se pudo vincular." : e.getMessage(); bien = false; }
            final String m = msg; final boolean ok = bien;
            runOnUiThread(() -> {
                vincularBtn.setEnabled(true);
                avisoVincular.setText(m);
                avisoVincular.setTextColor(ok ? VERDE : ROJO);
                if (ok) codigo.setText("");
                pintar();
            });
        }).start();
    }

    // ---------- piezas de la familia Mochi: negro, tarjetas grises, esquinas grandes, rebote ----------
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView texto(String s, float sp, int color, boolean negrita) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setTypeface(Typeface.create(negrita ? "sans-serif-medium" : "sans-serif", negrita ? Typeface.BOLD : Typeface.NORMAL));
        t.setLetterSpacing(-0.02f);
        return t;
    }

    private TextView titulo(String s) { return texto(s, 18, Color.WHITE, true); }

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

    private TextView fila(LinearLayout padre, String nombre) {
        LinearLayout f = new LinearLayout(this);
        f.setPadding(0, dp(6), 0, dp(6));
        f.addView(texto(nombre, 15, TEXTO2, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView v = texto("", 15, Color.WHITE, true);
        v.setGravity(Gravity.END);
        f.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        padre.addView(f);
        return v;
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
        b.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(110).setInterpolator(new DecelerateInterpolator()).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(2.2f)).start();
            return false;
        });
        return b;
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
