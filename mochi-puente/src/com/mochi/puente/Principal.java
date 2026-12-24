package com.mochi.puente;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.content.ClipData;
import android.content.ClipboardManager;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.mochi.puente.Diseno.*;

/**
 * Pantalla principal: el conector arriba, después los módulos (una tarjeta con el ícono de cada app y
 * si está en línea; al tocarla se abre su detalle), permisos, actualización y registro.
 * Los colores, tamaños y piezas son los de Mochi Diseño (Diseno.java).
 */
public class Principal extends Activity {
    private TextView estadoConector, registro;
    private View puntoConector;
    private Button encender;
    private EditText direccion, clave;
    private LinearLayout permisos, listaModulos, listaIas;
    private TextView resumenIas, resumenPermisos, resumenRegistro, resumenModulos, resumenMoment;
    private LinearLayout listaMoment;   // 1.8: botón Moment del parlante   // 1.7: lo que se ve con la tarjeta cerrada
    private final java.util.Map<String, LinearLayout> cuerpos = new java.util.HashMap<>();
    private final java.util.Map<String, ImageView> flechas = new java.util.HashMap<>();
    private ScrollView hoja;
    private LinearLayout tarjetaAct, barra;
    private TextView resumenAct, estadoAct, hayNueva;
    private Button botonAct, aprobar;   // aprobar: el de la primera IA que espera
    private String abierto; // id del módulo con el detalle abierto
    private final java.util.Map<String, Modulos.Estado> estados = new java.util.HashMap<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setDecorFitsSystemWindows(false);   // el color de arriba parte desde el borde; los márgenes van abajo
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        getWindow().setNavigationBarContrastEnforced(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(24), dp(20), dp(32));

        col.addView(titulo("Mochi Puente", PANTALLA));
        TextView sub = texto("Tus IA manejan tus apps. Cada app es un módulo.", CUERPO, TENUE, false);
        sub.setPadding(0, dp(4), 0, dp(8));
        col.addView(sub);
        hayNueva = Diseno.enlace(this, "", SAKURA);
        hayNueva.setVisibility(View.GONE);
        hayNueva.setOnClickListener(v -> { mostrar("actualizar", true, false); hoja.post(() -> hoja.smoothScrollTo(0, tarjetaAct.getTop() - dp(12))); });
        col.addView(hayNueva);

        // conector
        LinearLayout con = tarjeta(col);
        LinearLayout cab = new LinearLayout(this);
        cab.setGravity(Gravity.CENTER_VERTICAL);
        puntoConector = punto(TENUE);
        cab.addView(puntoConector);
        TextView tc = titulo("Conector", TITULO);
        tc.setPadding(dp(8), 0, 0, 0);
        cab.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout cabCon = new LinearLayout(this);
        cabCon.setOrientation(LinearLayout.VERTICAL);
        cabCon.addView(cab);
        estadoConector = ayuda("");
        cabCon.addView(estadoConector);
        LinearLayout cuerpoCon = plegable(con, R.drawable.i_antena, cabCon, "conector", Servicio.ajustes(this).getString("conector", "").isEmpty());
        encender = boton("Encender el puente");
        encender.setOnClickListener(v -> {
            if (Servicio.ajustes(this).getBoolean("encendido", false)) Servicio.apagar(this);
            else { pedirNotificaciones(); Servicio.encender(this); }
            pintar();
        });
        cuerpoCon.addView(encender, margen(12));
        TextView editar = Diseno.enlace(this, "Cambiar dirección o clave", SAKURA);
        LinearLayout formulario = new LinearLayout(this);
        formulario.setOrientation(LinearLayout.VERTICAL);
        formulario.setVisibility(Servicio.ajustes(this).getString("conector", "").isEmpty() ? View.VISIBLE : View.GONE);
        editar.setOnClickListener(v -> formulario.setVisibility(formulario.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        cuerpoCon.addView(editar);
        formulario.addView(ayuda("Lo normal es que lo cargue el script configurar.sh por ADB. A mano: la dirección del Worker y la clave del celular (queda cifrada aquí)."));
        direccion = campo("https://mochi-puente.tu-cuenta.workers.dev", false);
        direccion.setText(Servicio.ajustes(this).getString("conector", ""));
        formulario.addView(direccion, margen(10));
        clave = campo(Boveda.leer(this, "clave_celular") != null ? "Clave guardada (escribe otra para cambiarla)" : "Clave del celular", true);
        formulario.addView(clave, margen(8));
        Button guardar = boton("Guardar");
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
        cuerpoCon.addView(formulario);

        // 1.6: inteligencias artificiales (cada una con su interruptor; se revisa en el conector)
        LinearLayout ias = tarjeta(col);
        resumenIas = ayuda("");
        LinearLayout cuerpoIas = plegable(ias, R.drawable.i_ias, cabecera("Inteligencias artificiales", TITULO, resumenIas), "ias", true);
        listaIas = new LinearLayout(this);
        listaIas.setOrientation(LinearLayout.VERTICAL);
        cuerpoIas.addView(listaIas);

        // módulos
        resumenModulos = ayuda("");
        LinearLayout cabMod = cabecera("Módulos", SECCION, resumenModulos);
        LinearLayout seccion = new LinearLayout(this);
        seccion.setOrientation(LinearLayout.VERTICAL);
        col.addView(seccion, margen(20));
        LinearLayout cuerpoMod = plegable(seccion, 0, cabMod, "modulos", true);
        listaModulos = new LinearLayout(this);
        listaModulos.setOrientation(LinearLayout.VERTICAL);
        cuerpoMod.addView(listaModulos);

        // 1.8: botón Moment (corazón) del parlante
        LinearLayout mom = tarjeta(col);
        resumenMoment = ayuda("");
        LinearLayout cuerpoMom = plegable(mom, R.drawable.i_moment, cabecera("Botón Moment del parlante", TITULO, resumenMoment), "moment", false);
        listaMoment = new LinearLayout(this);
        listaMoment.setOrientation(LinearLayout.VERTICAL);
        cuerpoMom.addView(listaMoment);

        // permisos
        LinearLayout per = tarjeta(col);
        resumenPermisos = ayuda("");
        LinearLayout cuerpoPer = plegable(per, R.drawable.i_permisos, cabecera("Permisos", TITULO, resumenPermisos), "permisos", false);
        cuerpoPer.addView(ayuda("Para que tus IA puedan abrir Mochy o Mochi Tube con la pantalla apagada o desde otra app."));
        permisos = new LinearLayout(this);
        permisos.setOrientation(LinearLayout.VERTICAL);
        cuerpoPer.addView(permisos);

        // 1.13: versión nueva, con un botón
        tarjetaAct = tarjeta(col);
        resumenAct = ayuda("");
        LinearLayout cuerpoAct = plegable(tarjetaAct, R.drawable.i_bajar, cabecera("Actualizar", TITULO, resumenAct), "actualizar", false);
        estadoAct = ayuda("");
        cuerpoAct.addView(estadoAct);
        barra = new LinearLayout(this);
        barra.setBackground(caja(PISTA, COMPLETA));
        View lleno = new View(this); lleno.setBackground(caja(SAKURA, COMPLETA));
        barra.addView(lleno, new LinearLayout.LayoutParams(0, dp(4), 0));
        barra.addView(new View(this), new LinearLayout.LayoutParams(0, dp(4), 100));
        cuerpoAct.addView(barra, margen(12));
        botonAct = boton("");
        botonAct.setOnClickListener(v -> tocarActualizar());
        cuerpoAct.addView(botonAct, margen(12));
        cuerpoAct.addView(filaInterruptor("Versiones de prueba", "Llegan antes, pero pueden traer fallas.", Actualizador.conPruebas(this),
            on -> { Actualizador.ponerPruebas(this, on); return true; }), margen(8));
        cuerpoAct.addView(ayuda("Antes de instalar se comprueba que el archivo llegó entero y que lleva la firma de Mochi Puente. Tus conexiones no cambian."));

        // registro
        LinearLayout reg = tarjeta(col);
        resumenRegistro = ayuda("");
        resumenRegistro.setMaxLines(1);
        resumenRegistro.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout cuerpoReg = plegable(reg, R.drawable.i_nota, cabecera("Registro", TITULO, resumenRegistro), "registro", false);
        registro = texto("", MINIMO, TENUE, false);
        registro.setPadding(0, dp(8), 0, 0);
        cuerpoReg.addView(registro);

        FrameLayout raiz = new FrameLayout(this);
        raiz.setBackgroundColor(FONDO);
        View color = Diseno.fondoConColor(this);
        raiz.addView(color, new FrameLayout.LayoutParams(-1, Math.round(getResources().getDisplayMetrics().heightPixels * 0.45f)));
        hoja = new ScrollView(this);
        hoja.setFillViewport(true);
        hoja.setVerticalScrollBarEnabled(false);
        hoja.addView(col);
        hoja.setOnScrollChangeListener((v, x, y, ax, ay) -> color.setAlpha(Math.max(0f, 1f - y / (float) dp(280))));
        raiz.addView(hoja);
        raiz.setOnApplyWindowInsetsListener((v, w) -> {
            android.graphics.Insets i = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            hoja.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(raiz);
        for (int i = 0; i < col.getChildCount(); i++) aparecer(col.getChildAt(i), i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Registro.escuchar(() -> runOnUiThread(this::pintar));
        // tras actualizarse, Android a veces no avisa a Arranque y el servicio quedaba muerto con el interruptor encendido
        if (Servicio.ajustes(this).getBoolean("encendido", false)) Servicio.encender(this);
        Actualizador.escuchar(this::pintarActualizar);
        Actualizador.alAbrir(this);
        pintar();
        revisarModulos();
        if (Ias.estado == null) Ias.pedir();
    }

    @Override
    protected void onPause() { Registro.escuchar(null); Actualizador.escuchar(null); super.onPause(); }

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
        tinte(puntoConector, conectado ? OK : on ? SAKURA : TENUE);
        encender.setText(on ? "Apagar el puente" : "Encender el puente");
        registro.setText(Registro.texto().isEmpty() ? "Nada todavía." : Registro.texto());
        String ultimaLinea = Registro.texto().isEmpty() ? "Nada todavía." : Registro.texto().split("\n", 2)[0];
        resumenRegistro.setText(ultimaLinea);
        pintarIas();
        pintarMoment();
        if (!(listaModulos.findFocus() instanceof EditText)) pintarModulos();   // no borra el código que se está escribiendo
        pintarPermisos();
        pintarActualizar();
    }

    // ---------- 1.13: actualizar ----------
    private void pintarActualizar() {
        Actualizador.Version v = Actualizador.version;
        boolean hay = v != null, bajando = Actualizador.paso == Actualizador.Paso.BAJANDO;
        String tengo = "Tienes la " + Actualizador.nombre(this) + " (compilación " + Actualizador.codigo(this) + ").";
        String nueva = hay ? "Hay una versión nueva: la " + v.nombre + " (compilación " + v.codigo + ")" : "";
        String dice, toca;
        switch (Actualizador.paso) {
            case BUSCANDO: dice = "Buscando una versión nueva…"; toca = "Buscando…"; break;
            case HAY: dice = nueva + "."; toca = "Actualizar"; break;
            case FALTA_PERMISO: dice = "Android necesita tu permiso, una sola vez, para que Mochi Puente instale sus versiones nuevas. Actívalo en la pantalla que se abre y vuelve aquí."; toca = "Dar permiso"; break;
            case BAJANDO: dice = "Bajando… " + Actualizador.avance + " %"; toca = "Bajando…"; break;
            case CONFIRMANDO: dice = "Confírmalo en la pregunta de Android. La app se cierra al instalarse y el puente vuelve solo."; toca = "Esperando a Android"; break;
            case FALLO: dice = Actualizador.fallo; toca = hay ? "Intentar de nuevo" : "Buscar versión nueva"; break;
            case AL_DIA: dice = "Es la última versión."; toca = "Buscar versión nueva"; break;
            default: dice = ""; toca = "Buscar versión nueva";
        }
        resumenAct.setText(hay ? "Hay una versión nueva" : "Versión " + Actualizador.nombre(this));
        resumenAct.setTextColor(hay ? SAKURA : TENUE);
        estadoAct.setText(dice.isEmpty() ? tengo : tengo + "\n" + dice);
        estadoAct.setTextColor(Actualizador.paso == Actualizador.Paso.FALLO ? PELIGRO : TENUE);
        barra.setVisibility(bajando ? View.VISIBLE : View.GONE);
        ((LinearLayout.LayoutParams) barra.getChildAt(0).getLayoutParams()).weight = Actualizador.avance;
        ((LinearLayout.LayoutParams) barra.getChildAt(1).getLayoutParams()).weight = 100 - Actualizador.avance;
        barra.requestLayout();
        botonAct.setText(toca);
        botonAct.setEnabled(!Actualizador.ocupado());
        botonAct.setAlpha(Actualizador.ocupado() ? 0.5f : 1f);
        hayNueva.setText(nueva);
        hayNueva.setVisibility(hay ? View.VISIBLE : View.GONE);
        unSoloBlanco();
    }

    private void tocarActualizar() {
        if (Actualizador.paso == Actualizador.Paso.FALTA_PERMISO && !Actualizador.puedeInstalar(this)) {
            if (!Actualizador.pedirPermiso(this)) Diseno.aviso(this, "Este celular no tiene esa pantalla: instala el archivo a mano");
        } else if (Actualizador.version != null) {
            if (Actualizador.paso == Actualizador.Paso.FALTA_PERMISO) Actualizador.paso = Actualizador.Paso.HAY;
            Actualizador.actualizar(this);
        } else Actualizador.buscar(this);
    }

    /** Un solo botón blanco por pantalla: lo que más falta hace ahora. */
    private void unSoloBlanco() {
        boolean on = Servicio.ajustes(this).getBoolean("encendido", false);
        Button b = aprobar != null ? aprobar : !on ? encender : Actualizador.version != null ? botonAct : null;
        Diseno.principal(encender, b == encender);
        Diseno.principal(botonAct, b == botonAct);
    }

    // ---------- 1.8: botón Moment del parlante ----------
    private void pintarMoment() {
        boolean on = Moment.activo(this);
        resumenMoment.setText(on ? Moment.estadoTexto() : "Apagado");
        if (listaMoment == null) return;
        listaMoment.removeAllViews();
        listaMoment.addView(ayuda("Aprieta el corazón del JBL y suena una mezcla con tus gustos de Mochy (la cola queda en el parlante). "
            + "En la app JBL One deja el Moment con una radio que nunca escuches: Mochi Puente la reconoce y la cambia por tu música."));
        View f = filaInterruptor("Usar el botón Moment", on ? Moment.estadoTexto() : "Apagado: el corazón hace lo de siempre", on, nuevo -> { Moment.activar(this, nuevo); pintar(); return true; });
        f.setPadding(0, dp(10), 0, 0);
        listaMoment.addView(f);
        if (!on) return;
        String firma = Moment.firmaTexto(this);
        listaMoment.addView(ayuda(Moment.aprendido(this) ? "Botón aprendido: " + firma : "Falta enseñarle el botón: toca «Aprender» y aprieta el corazón."));
        Button aprender = boton(Moment.aprendido(this) ? "Aprender de nuevo" : "Aprender botón Moment");
        aprender.setOnClickListener(v -> { Moment.aprender(this); pintar(); });
        listaMoment.addView(aprender, margen(10));
        Button probar = boton("Probar (sin apretar el botón)");
        probar.setOnClickListener(v -> { Moment.probar(this); Diseno.aviso(this, "Poniendo tu mezcla en el parlante…"); });
        listaMoment.addView(probar, margen(8));
    }

    // ---------- 1.7: tarjetas plegables ----------
    /** Título de una tarjeta con su resumen (lo que se ve cuando está cerrada). */
    private LinearLayout cabecera(String titulo, float sp, TextView resumen) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(titulo(titulo, sp));
        c.addView(resumen);
        return c;
    }

    /** Pone la cabecera tocable en `padre` y devuelve el cuerpo que se abre y se cierra. Se recuerda en ajustes. */
    private LinearLayout plegable(LinearLayout padre, int icono, View cabecera, String clave, boolean abiertaPorDefecto) {
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setMinimumHeight(dp(48));
        if (icono != 0) {
            ImageView ic = Diseno.icono(this, icono, TEXTO);
            ic.setBackground(caja(ALTA, COMPLETA));
            ic.setPadding(dp(10), dp(10), dp(10), dp(10));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(40), dp(40));
            p.rightMargin = dp(12);
            fila.addView(ic, p);
        }
        fila.addView(cabecera, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView flecha = flecha();
        fila.addView(flecha);
        padre.addView(fila);
        LinearLayout cuerpo = new LinearLayout(this);
        cuerpo.setOrientation(LinearLayout.VERTICAL);
        padre.addView(cuerpo);
        cuerpos.put(clave, cuerpo);
        flechas.put(clave, flecha);
        mostrar(clave, Servicio.ajustes(this).getBoolean("abierta_" + clave, abiertaPorDefecto), false);
        fila.setOnClickListener(v -> {
            boolean abrir = cuerpo.getVisibility() != View.VISIBLE;
            Servicio.ajustes(this).edit().putBoolean("abierta_" + clave, abrir).apply();
            mostrar(clave, abrir, true);
        });
        presionable(fila);
        return cuerpo;
    }

    private void mostrar(String clave, boolean abierta, boolean animar) {
        LinearLayout cuerpo = cuerpos.get(clave);
        if (cuerpo == null) return;
        boolean antes = cuerpo.getVisibility() == View.VISIBLE;
        cuerpo.setVisibility(abierta ? View.VISIBLE : View.GONE);
        ImageView f = flechas.get(clave);
        if (f != null) {
            if (animar) f.animate().rotation(abierta ? 180 : 0).setDuration(260).start(); else f.setRotation(abierta ? 180 : 0);
            ((View) f.getParent()).setStateDescription(abierta ? "Abierta" : "Cerrada");
        }
        if (animar && abierta && !antes) {
            cuerpo.setAlpha(0f); cuerpo.setTranslationY(-dp(8));
            cuerpo.animate().alpha(1f).translationY(0).setDuration(260).setInterpolator(new DecelerateInterpolator(2f)).start();
        }
    }

    /** Abre una tarjeta porque algo necesita atención (sin cambiar lo que Nacho eligió). */
    private void atencion(String clave) { mostrar(clave, true, false); }

    // ---------- 1.6: inteligencias artificiales ----------
    private void pintarIas() {
        listaIas.removeAllViews();
        aprobar = null;
        String base = Servicio.ajustes(this).getString("conector", "").trim().replaceAll("/+$", "");
        JSONObject e = Ias.estado;
        if (e == null) {
            resumenIas.setText("Sin conexión con el conector");
            listaIas.addView(ayuda("Enciende el puente para ver y manejar las IA. Cada IA (Claude, ChatGPT, Gemini…) se conecta con su propia sesión y tú la apruebas aquí."));
            return;
        }
        JSONArray pend = e.optJSONArray("pendientes");
        // 1.7: resumen para la tarjeta cerrada (y se abre sola si hay una IA esperando aprobación)
        java.util.List<String> activas = new java.util.ArrayList<>();
        JSONArray pv = e.optJSONArray("proveedores");
        for (int i = 0; pv != null && i < pv.length(); i++) {
            JSONObject x = pv.optJSONObject(i);
            if (x != null && x.optBoolean("activo") && x.optJSONArray("conexiones") != null && x.optJSONArray("conexiones").length() > 0) activas.add(x.optString("nombre"));
        }
        int esperando = 0;
        for (int i = 0; pend != null && i < pend.length(); i++) if (pend.optJSONObject(i) != null && Ias.restanteMs(pend.optJSONObject(i)) > 0) esperando++;
        resumenIas.setText((activas.isEmpty() ? "Ninguna activa" : String.join(", ", activas) + (activas.size() == 1 ? " activa" : " activas"))
            + (esperando > 0 ? " · " + esperando + (esperando == 1 ? " esperando aprobación" : " esperando aprobación") : ""));
        resumenIas.setTextColor(esperando > 0 ? SAKURA : TENUE);
        if (esperando > 0) atencion("ias");
        for (int i = 0; pend != null && i < pend.length(); i++) {
            JSONObject p = pend.optJSONObject(i);
            if (p != null && Ias.restanteMs(p) > 0) listaIas.addView(solicitud(p), margen(12));
        }
        JSONArray provs = e.optJSONArray("proveedores");
        for (int i = 0; provs != null && i < provs.length(); i++) {
            JSONObject p = provs.optJSONObject(i);
            if (p != null) listaIas.addView(proveedor(p), margen(12));
        }
        // 1.7.4: ventana para conectar IA nuevas (fuera de ella el conector las rechaza)
        long ventana = e.optLong("ventana", 0), quedaMs = ventana - e.optLong("ahora", 0);
        Button conectar = boton(quedaMs > 0 ? "Cerrar la ventana (" + Math.max(1, quedaMs / 60_000) + " min)" : "Conectar una IA");
        conectar.setOnClickListener(v -> { if (!Ias.ventana(quedaMs > 0 ? 0 : 10)) sinConexion(); });
        listaIas.addView(conectar, margen(12));
        listaIas.addView(ayuda(quedaMs > 0
            ? "Abierta: ahora agrega el conector en la IA y aprueba aquí la solicitud. Se cierra sola al aprobar o en 10 minutos."
            : "Por seguridad, solo se aceptan IA nuevas durante 10 minutos después de tocar «Conectar una IA»."));
        if (!base.isEmpty()) {
            listaIas.addView(ayuda("Para conectar una IA: en sus ajustes agrega un conector MCP personalizado con esta dirección (sin claves) y apruébalo aquí:"), margen(10));
            TextView dir = texto(base + "/mcp", DETALLE, SAKURA, false);
            dir.setPadding(0, dp(6), 0, 0);
            dir.setTextIsSelectable(true);
            listaIas.addView(dir);
            Button copiar = boton("Copiar dirección");
            copiar.setOnClickListener(v -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Mochi Puente", base + "/mcp"));
                Diseno.aviso(this, "Dirección copiada");
            });
            listaIas.addView(copiar, margen(8));
        }
    }

    private View solicitud(JSONObject p) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(16), dp(16), dp(16), dp(16));
        t.setBackground(caja(ALTA, 20));
        t.addView(titulo(p.optString("ia") + " quiere conectarse", TITULO));
        String cod = p.optString("codigo");
        TextView c = texto(cod.length() == 6 ? cod.substring(0, 3) + " " + cod.substring(3) : cod, PANTALLA, SAKURA, true);
        c.setLetterSpacing(0.04f);
        c.setPadding(0, dp(6), 0, 0);
        t.addView(c);
        String origen = p.optBoolean("local") ? "Desde un computador (" + p.optString("host") + "), se presenta como «" + p.optString("cliente") + "»."
            : "Vuelve a " + p.optString("host") + ".";
        t.addView(ayuda("Apruébala solo si tú la estás conectando y la página muestra este mismo código. " + origen
            + " Vence en " + Math.max(1, Ias.restanteMs(p) / 60_000) + " min."));
        LinearLayout botones = new LinearLayout(this);
        Button no = boton("Rechazar"), si = boton("Aprobar");
        no.setBackground(caja(TARJETA, COMPLETA)); si.setBackground(caja(TARJETA, COMPLETA));
        if (aprobar == null) { aprobar = si; Diseno.principal(si, true); }
        no.setFilterTouchesWhenObscured(true);   // 1.7.4: no se aprueba a través de una ventana encima
        si.setFilterTouchesWhenObscured(true);
        no.setOnClickListener(v -> { if (!Ias.aprobar(p.optString("id"), false)) sinConexion(); });
        si.setOnClickListener(v -> { if (!Ias.aprobar(p.optString("id"), true)) sinConexion(); });
        LinearLayout.LayoutParams mitad = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        botones.addView(no, mitad);
        LinearLayout.LayoutParams mitad2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        mitad2.leftMargin = dp(8);
        botones.addView(si, mitad2);
        t.addView(botones, margen(12));
        return t;
    }

    private View proveedor(JSONObject p) {
        String id = p.optString("id");
        boolean activo = p.optBoolean("activo");
        JSONArray con = p.optJSONArray("conexiones");
        int n = con == null ? 0 : con.length();
        long ultimo = 0;
        for (int i = 0; i < n; i++) ultimo = Math.max(ultimo, con.optJSONObject(i).optLong("ultimo"));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        String detalle = n == 0 ? "Sin conectar"
            : n + (n == 1 ? " conexión" : " conexiones") + (ultimo > 0 ? " · usada " + hace(ultimo) : "") + (activo ? "" : " · apagada");
        boolean conInterruptor = n > 0;
        t.addView(filaInterruptor(p.optString("nombre"), detalle, conInterruptor ? activo : null,
            on -> Ias.accion(on ? "activar" : "apagar", id)));
        if (conInterruptor && activo) {
            boolean teles = p.optBoolean("teles", true);
            View f = filaInterruptor("Teles", teles ? "Puede manejar las teles (directo y por el celular)." : "Sin acceso a las teles.", teles,
                on -> Ias.accion(on ? "teles_si" : "teles_no", id));
            f.setPadding(dp(18), dp(6), 0, 0);
            t.addView(f);
        }
        if (n > 0) {
            TextView quitar = Diseno.enlace(this, "Quitar sus conexiones", PELIGRO);
            quitar.setOnClickListener(v -> Diseno.confirmar(this, "¿Quitar " + p.optString("nombre") + "?",
                "Se borran sus sesiones. Para volver a usarla tendrás que conectarla y aprobarla de nuevo.", "Quitar",
                () -> { if (!Ias.accion("quitar", id)) sinConexion(); }));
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
        textos.addView(texto(nombre, CUERPO, TEXTO, true));
        TextView d = texto(detalle, DETALLE, TENUE, false);
        d.setPadding(0, dp(2), dp(8), 0);
        textos.addView(d);
        f.addView(textos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (encendido != null) {
            Switch sw = Diseno.interruptor(this, encendido);
            sw.setContentDescription(nombre);
            sw.setOnCheckedChangeListener((b, on) -> {
                if (!alCambiar.cambio(on)) { b.setOnCheckedChangeListener(null); b.setChecked(!on); sinConexion(); pintar(); }
            });
            f.addView(sw);
        }
        return f;
    }

    private void sinConexion() { Diseno.aviso(this, "El puente no está conectado"); }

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
        int enLinea = 0, revisados = 0;
        for (Modulos.Modulo m : Modulos.TODOS) { Modulos.Estado e = estados.get(m.id); if (e != null) { revisados++; if (e.nivel == Modulos.EN_LINEA) enLinea++; } }
        resumenModulos.setText(revisados < Modulos.TODOS.length ? "Revisando…" : enLinea + " de " + Modulos.TODOS.length + " en línea");
    }

    private View tarjetaModulo(Modulos.Modulo m) {
        Modulos.Estado e = estados.get(m.id);
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(16), dp(16), dp(16), dp(16));
        t.setBackground(caja(TARJETA, GRANDE));

        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout marco = new FrameLayout(this);
        ImageView ic = new ImageView(this);
        Drawable d = Modulos.icono(this, m);
        if (d != null) ic.setImageDrawable(d); else ic.setBackground(caja(CAMPO, CHICA));
        marco.addView(ic, new FrameLayout.LayoutParams(dp(48), dp(48)));
        View p = punto(e == null ? TENUE : color(e.nivel));
        p.setLayoutParams(new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.END | Gravity.BOTTOM));
        ((GradientDrawable) p.getBackground()).setStroke(dp(2), TARJETA);
        marco.addView(p);
        fila.addView(marco, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout textos = new LinearLayout(this);
        textos.setOrientation(LinearLayout.VERTICAL);
        textos.setPadding(dp(12), 0, 0, 0);
        textos.addView(texto(m.nombre, TITULO, TEXTO, true));
        TextView est = texto(e == null ? "Revisando…" : e.texto, DETALLE, e == null ? TENUE : color(e.nivel), false);
        est.setPadding(0, dp(3), 0, 0);
        textos.addView(est);
        fila.addView(textos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView flecha = flecha();
        flecha.setRotation(m.id.equals(abierto) ? 180 : 0);
        fila.addView(flecha);
        fila.setStateDescription(m.id.equals(abierto) ? "Abierta" : "Cerrada");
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
            Button vincularBtn = boton(vin ? "Vincular de nuevo" : "Vincular");
            vincularBtn.setOnClickListener(v -> vincular(codigo, vincularBtn, aviso));
            d.addView(vincularBtn, margen(10));
            d.addView(aviso);
            Button probar = boton("Probar ahora");
            probar.setOnClickListener(v -> { estados.remove(m.id); pintarModulos(); revisarModulos(); });
            d.addView(probar, margen(8));
        } else if (m == Modulos.TUBE) {
            d.addView(ayuda(Modulos.abreYoutube(this)
                ? "Android le pasa los enlaces de YouTube a Mochi Tube. Listo."
                : "En los ajustes de Mochi Tube, «Abrir de forma predeterminada», activa los enlaces de YouTube."));
            Button ajustes = boton("Abrir enlaces de Mochi Tube");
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
        aviso.setTextColor(TENUE);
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
                aviso.setTextColor(ok ? OK : PELIGRO);
                if (ok) { codigo.setText(""); codigo.clearFocus(); revisarModulos(); }
            });
        }).start();
    }

    // ---------- permisos ----------
    private int faltan;   // permisos sin dar (para el resumen)

    private void pintarPermisos() {
        permisos.removeAllViews();
        faltan = 0;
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
        resumenPermisos.setText(faltan == 0 ? "Todo listo" : faltan == 1 ? "Falta 1 permiso" : "Faltan " + faltan + " permisos");
        resumenPermisos.setTextColor(faltan == 0 ? TENUE : SAKURA);
        if (faltan > 0) atencion("permisos");
    }

    private void permiso(String nombre, boolean listo, Runnable pedir) {
        if (!listo) faltan++;
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(0, dp(10), 0, 0);
        f.addView(texto(nombre, CUERPO, TEXTO, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (listo) f.addView(texto("Listo", DETALLE, OK, true));
        else {
            Button b = boton("Activar");
            b.setOnClickListener(v -> pedir.run());
            f.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
    private static int color(int nivel) { return nivel == Modulos.EN_LINEA ? OK : nivel == Modulos.AVISO ? SAKURA : PELIGRO; }

    private int dp(float v) { return Diseno.dp(this, v); }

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

    private TextView texto(String s, float sp, int color, boolean negrita) { return Diseno.texto(this, s, sp, color, negrita); }

    private TextView titulo(String s, float sp) {
        TextView t = texto(s, sp, TEXTO, true);
        t.setAccessibilityHeading(true);
        return t;
    }

    private TextView ayuda(String s) { return Diseno.ayuda(this, s); }

    private GradientDrawable caja(int color, float radio) { return Diseno.caja(this, color, radio); }

    private ImageView flecha() {
        ImageView f = Diseno.icono(this, R.drawable.i_chevron, TENUE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(24), dp(24));
        p.leftMargin = dp(8);
        f.setLayoutParams(p);
        return f;
    }

    private LinearLayout tarjeta(LinearLayout padre) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(16), dp(16), dp(16), dp(16));
        t.setBackground(caja(TARJETA, GRANDE));
        padre.addView(t, margen(12));
        return t;
    }

    private EditText campo(String pista, boolean secreto) {
        EditText e = Diseno.campo(this, pista);
        e.setInputType(secreto ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        return e;
    }

    private Button boton(String s) { return Diseno.boton(this, s, false); }

    private static void presionable(View v) { Diseno.presionable(v); }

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
