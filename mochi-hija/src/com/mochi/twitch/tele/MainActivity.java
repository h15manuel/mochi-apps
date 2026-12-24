package com.mochi.twitch.tele;

import android.provider.Settings;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import rikka.shizuku.Shizuku;

/**
 * La única pantalla de Mochi Hija (3.14, Mochi Diseño: mochi-player/diseno/DISENO.md): cómo está la tele, vincular un
 * celular y el registro. Vistas de Android armadas aquí, sin librerías ni imágenes. Se maneja entera con el control.
 */
public class MainActivity extends Activity {
    private static final int TARJETA = 0xFF141416, BOTON = 0xFF1F1F23, TEXTO = 0xFFF5F5F7, TENUE = 0xFFA6A6AE, DETALLE = 0xFFF7CFE0,
            BIEN = 0xFF8FE3B8, OJO = 0xFFF6C453;
    private static final String[] FILAS = {"Motor de la tele", "Wi‑Fi de casa", "Fuera de casa", "Control por IA", "Twitch automático"};

    private final Handler h = new Handler(Looper.getMainLooper());
    private Typeface negrita, media;
    private TextView titular, bajada, numero, pregunta, tiempo, log, vincular, permiso, verLog, si, no;
    private final TextView[] valores = new TextView[FILAS.length];
    private final View[] puntos = new View[FILAS.length];
    private View estado, pareja, registro, respuestas;
    private String visto = "";      // el número que la persona tiene al frente
    private boolean conRegistro;
    // ── guía de una tele nueva (o que perdió el permiso) ──
    private View guia;
    private TextView paso, pasoTitulo, pasoTexto, pasoNota, accion, saltar;
    private boolean saltada, ofrecida;   // ofrecida: ya se abrió sola la vinculación (una vez por visita)
    private int esta;          // paso a la vista: 1 depuración, 2 permiso, 0 ninguno
    private long revisado, sinLlave;   // sinLlave: desde cuándo se ve sin motor en esta visita

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        HijaService.start(this);
        negrita = letra(700);
        media = letra(550);

        LinearLayout raiz = columna();
        raiz.setBackgroundColor(0xFF000000);
        raiz.setPadding(dp(56), dp(36), dp(56), dp(28));

        LinearLayout arriba = fila();
        arriba.addView(texto("Mochi Hija", 32, TEXTO, negrita));
        TextView version = texto(Core.VERSION, 14, TENUE, media);
        version.setPadding(dp(12), dp(4), dp(12), dp(4));
        version.setBackground(forma(BOTON, 99, 0));
        arriba.addView(version, margen(dp(14), 0));
        raiz.addView(arriba);

        // ── cómo está ──
        LinearLayout est = columna();
        titular = texto("", 20, TEXTO, negrita);
        bajada = texto("", 15, TENUE, media);
        est.addView(titular);
        est.addView(bajada, margen(0, dp(4)));
        LinearLayout tarjeta = columna();
        tarjeta.setBackground(forma(TARJETA, 28, 0));
        tarjeta.setPadding(dp(24), dp(10), dp(24), dp(10));
        for (int i = 0; i < FILAS.length; i++) {
            LinearLayout f = fila();
            f.setPadding(0, dp(9), 0, dp(9));
            puntos[i] = new View(this);
            f.addView(puntos[i], new LinearLayout.LayoutParams(dp(10), dp(10)));
            LinearLayout.LayoutParams lp = margen(dp(14), 0);
            lp.width = dp(190);
            f.addView(texto(FILAS[i], 17, TEXTO, negrita), lp);
            valores[i] = texto("", 15, TENUE, media);
            valores[i].setSingleLine();
            valores[i].setEllipsize(TextUtils.TruncateAt.END);
            f.addView(valores[i], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tarjeta.addView(f);
        }
        est.addView(tarjeta, ancho(dp(16)));
        estado = est;
        raiz.addView(est, ancho(dp(18)));

        // ── guía ──
        LinearLayout gu = columna();
        gu.setBackground(forma(TARJETA, 28, 0));
        gu.setPadding(dp(32), dp(24), dp(32), dp(24));
        paso = texto("", 14, DETALLE, negrita);
        pasoTitulo = texto("", 24, TEXTO, negrita);
        pasoTexto = texto("", 17, TEXTO, media);
        pasoTexto.setLineSpacing(dp(7), 1f);
        pasoNota = texto("", 15, TENUE, media);
        gu.addView(paso);
        gu.addView(pasoTitulo, margen(0, dp(4)));
        gu.addView(pasoTexto, margen(0, dp(14)));
        gu.addView(pasoNota, margen(0, dp(14)));
        guia = gu;
        raiz.addView(gu, ancho(dp(18)));

        // ── vincular ──
        LinearLayout par = columna();
        par.setBackground(forma(TARJETA, 28, 0));
        par.setPadding(dp(32), dp(24), dp(32), dp(24));
        pregunta = texto("", 20, TEXTO, negrita);
        numero = texto("", 76, TEXTO, negrita);
        numero.setLetterSpacing(.06f);
        tiempo = texto("", 15, TENUE, media);
        LinearLayout resp = fila();
        si = boton("Sí, es el mismo", true, v -> contestar(true));
        no = boton("No", false, v -> contestar(false));
        resp.addView(si);
        resp.addView(no, margen(dp(12), 0));
        respuestas = resp;
        par.addView(pregunta);
        par.addView(numero);
        par.addView(tiempo, margen(0, dp(6)));
        par.addView(resp, margen(0, dp(18)));
        pareja = par;
        raiz.addView(par, ancho(dp(18)));

        // ── registro ──
        ScrollView sc = new ScrollView(this);
        sc.setBackground(forma(TARJETA, 28, 0));
        sc.setPadding(dp(24), dp(14), dp(24), dp(14));
        log = texto("", 14, TENUE, media);
        sc.addView(log);
        registro = sc;
        LinearLayout.LayoutParams lr = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lr.topMargin = dp(18);
        raiz.addView(sc, lr);

        // ── botones ──
        LinearLayout bot = fila();
        vincular = boton("Vincular un celular", true, v -> {
            Core c = HijaService.core;
            if (c == null) return;
            if (c.pairing.screen() != null) c.pairing.cerrar(null); else c.pairing.abrir();
            pintar();
        });
        verLog = boton("Ver registro", false, v -> { conRegistro = !conRegistro; pintar(); });
        permiso = boton("Dar permiso", false, v -> { saltada = false; pedirPermiso(); });
        accion = boton("", true, v -> { if (esta == 1) abrirAjustes(); else pedirPermiso(); });
        saltar = boton("Seguir sin esto", false, v -> { saltada = true; pintar(); });
        bot.addView(accion);
        bot.addView(vincular);
        bot.addView(verLog, margen(dp(12), 0));
        bot.addView(permiso, margen(dp(12), 0));
        bot.addView(saltar, margen(dp(12), 0));
        raiz.addView(bot, margen(0, dp(20)));
        setContentView(raiz);
        vincular.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        ofrecida = false;
        tick();
    }

    /** Tele nueva y ya con permiso: queda lista para vincular sin tocar nada. */
    private boolean abrirSiFalta() {
        Core c = HijaService.core;
        if (ofrecida || c == null || !(Shell.ready() || saltada) || Pairing.hasKeys(c.store) || c.pairing.screen() != null) return false;
        ofrecida = true;
        c.pairing.abrir();
        return true;
    }

    /** Qué paso falta para que la tele pueda obedecer: 1 activar la depuración, 2 aceptar el permiso, 0 nada (o todavía no se sabe). */
    private int falta() {
        if (saltada || Shell.ready()) return 0;
        return "sin_permiso".equals(AdbLocal.kind) ? 2 : "cerrado".equals(AdbLocal.kind) || "dinamico".equals(AdbLocal.kind) ? 1 : 0;
    }

    private boolean global(String clave) { return Settings.Global.getInt(getContentResolver(), clave, 0) == 1; }

    /** Con las opciones de desarrollador ya activadas, derecho a ellas; si no, a «Información», donde se activan. */
    private void abrirAjustes() {
        for (String a : global(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
                ? new String[]{Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_SETTINGS}
                : new String[]{Settings.ACTION_DEVICE_INFO_SETTINGS, Settings.ACTION_SETTINGS})
            try { startActivity(new Intent(a)); return; } catch (Exception ignored) { }
    }

    /** ADB fijo: la tele vuelve a preguntar «¿Permitir la depuración?»; con Shizuku pregunta Shizuku. */
    private void pedirPermiso() {
        AdbLocal.preguntar();
        NucleoLauncher.retryNow();
        if (!"sin_permiso".equals(AdbLocal.kind)) try { Shizuku.requestPermission(7); } catch (Throwable ignored) { }
    }

    /**
     * ¿La tele ya se reinició con la depuración activada? Si después de eso el puerto sigue cerrado, reiniciar otra vez no sirve:
     * esta tele no abre la depuración por red sola.
     */
    private boolean yaReiniciada() {
        Core c = HijaService.core;
        if (c == null) return false;
        int ahora = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, 0);
        if (!global(Settings.Global.ADB_ENABLED)) { if (c.store.st.has("adb_desde")) { c.store.st.remove("adb_desde"); c.store.saveState(); } return false; }
        if (!c.store.st.has("adb_desde")) c.store.setState("adb_desde", ahora);
        return c.store.st.optInt("adb_desde") != ahora;
    }

    private void pintarGuia(boolean claves) {
        String de = claves ? "FALTA UN PASO" : "PASO " + esta + " DE 3";
        paso.setText(de);
        boolean dev = global(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED), adb = global(Settings.Global.ADB_ENABLED);
        if (esta == 1 && adb && ("dinamico".equals(AdbLocal.kind) || yaReiniciada())) {
            pasoTitulo.setText("Esta tele necesita otro camino");
            pasoTexto.setText("La depuración está activada, pero la tele no la abre por la red. Reiniciarla otra vez no lo arregla.\n1.  En las opciones de desarrollador busca «Depuración por red» o «ADB por red» y actívala.\n2.  Si no aparece, instala la app Shizuku, iníciala con la depuración inalámbrica y vuelve aquí.");
            pasoNota.setText("Puedes seguir y vincularla igual, pero no va a obedecer hasta completar este paso.");
        } else if (esta == 1) {
            pasoTitulo.setText(adb ? "Reinicia la tele" : "Activa la depuración");
            pasoTexto.setText(adb ? "La depuración ya está activada, pero la tele todavía no la abrió.\nApágala desde el enchufe, vuelve a prenderla y abre Mochi Hija. Con una vez basta."
                    : dev ? "1.  Toca «Abrir ajustes».\n2.  Activa «Depuración USB» (o «Depuración ADB»).\n3.  Vuelve aquí con Atrás."
                    : "1.  Toca «Abrir ajustes» y busca «Compilación» o «Versión».\n2.  Apriétala 7 veces, hasta que diga que ya eres desarrollador.\n3.  Vuelve aquí con Atrás.");
            pasoNota.setText("Mochi Hija la usa para abrir canales, cambiar el volumen e instalar apps en esta tele.");
        } else {
            pasoTitulo.setText("Dale permiso a Mochi Hija");
            pasoTexto.setText("1.  Toca «Pedir permiso». La tele pregunta si permites la depuración.\n2.  Marca «Permitir siempre desde esta computadora».\n3.  Toca «Permitir».");
            pasoNota.setText("La huella del aviso tiene que ser esta:\n" + AdbLocal.fingerprint);
        }
        accion.setText(esta == 1 ? "Abrir ajustes" : "Pedir permiso");
    }

    /** Vincular vale solo con esta pantalla al frente. */
    @Override protected void onPause() {
        super.onPause();
        h.removeCallbacksAndMessages(null);
        Core c = HijaService.core;
        if (c != null) c.pairing.cerrar(null);
    }

    private void tick() { pintar(); h.postDelayed(this::tick, 1000); }

    private void contestar(boolean dice) {
        Core c = HijaService.core;
        if (c != null) c.pairing.contestar(visto, dice);
        pintar();
    }

    private void pintar() {
        Core c = HijaService.core;
        JSONObject p = c == null ? null : c.pairing.screen();
        boolean vinc = p != null;
        int antes = esta;
        esta = c == null || vinc ? 0 : falta();
        boolean conClaves = c != null && Pairing.hasKeys(c.store), conGuia = !conRegistro && (esta == 2 || esta == 1 && !conClaves);
        // recién activada, no hacerla esperar: se prueba seguido. Si ya preguntó y nadie aceptó, solo vuelve a preguntar con el botón
        if (esta == 1 && System.currentTimeMillis() - revisado > 5000) { revisado = System.currentTimeMillis(); AdbLocal.retryNow(); AdbLocal.ready(); }
        if (!vinc && abrirSiFalta()) { pintar(); return; }
        ver(guia, conGuia);
        ver(accion, conGuia);
        ver(saltar, conGuia);
        if (esta == 1) yaReiniciada();   // anota desde cuándo está activada
        if (conGuia) {
            pintarGuia(conClaves);
            if (antes != esta || getCurrentFocus() == null || !getCurrentFocus().isShown()) accion.requestFocus();
        }
        ver(pareja, vinc);
        ver(registro, !vinc && conRegistro);
        ver(estado, !vinc && !conRegistro && !conGuia);
        ver(verLog, !vinc);
        ver(permiso, !vinc && !conGuia && !Shell.ready());
        String n = vinc ? p.optString("numero") : "";
        boolean hay = !n.isEmpty(), esperando = hay && !p.optBoolean("si");
        // después del «Sí» no queda nada que apretar: un OK de más caía en «Cancelar» y botaba la vinculación
        ver(vincular, !hay && !conGuia);
        vincular.setText(vinc ? "Cancelar" : "Vincular un celular");
        verLog.setText(conRegistro ? "Volver" : "Ver registro");
        if (vinc) {
            boolean llego = !n.equals(visto);
            visto = n;
            numero.setText(hay ? n.substring(0, 3) + " " + n.substring(3) : "");
            ver(numero, hay);
            ver(respuestas, esperando);
            pregunta.setText(!hay ? conClaves ? "Lista para vincular" : "Último paso: vincula tu celular" : esperando ? "¿Ves este mismo número en tu celular?" : "Ahora di que sí en el celular");
            tiempo.setText(hay ? "Celular: " + p.optString("celular") + ". Para cancelar, sal con Atrás"
                    : "En el celular abre Mochi TV › Ajustes › Dispositivos › Añadir una tele, y toca «" + c.label() + "». Quedan " + p.optLong("seconds") + " s");
            if (llego && hay) no.requestFocus();   // que un OK apurado no diga que sí
            else if (!esperando && getCurrentFocus() == null) vincular.requestFocus();
            return;
        }
        visto = "";
        if (conGuia) return;
        if (getCurrentFocus() == null) vincular.requestFocus();
        if (conRegistro) {
            String nuevo = Log.tail(80);
            if (!nuevo.contentEquals(log.getText())) {
                log.setText(nuevo);
                registro.post(() -> registro.scrollTo(0, log.getHeight()));   // lo último, a la vista; con ▲ se sube
            }
            return;
        }
        boolean listo = Shell.ready();
        long ahora = android.os.SystemClock.elapsedRealtime();
        if (listo) sinLlave = 0; else if (sinLlave == 0) sinLlave = ahora;
        boolean demora = !listo && ahora > 5 * 60_000 && ahora - sinLlave > 60_000;   // ya no es que recién se encendió
        boolean claves = c != null && Pairing.hasKeys(c.store);
        String res = c == null ? null : c.pairing.resultado();
        titular.setText(c == null ? "Encendiendo…" : res != null ? res : !claves ? "Falta vincular esta tele" : listo ? "Todo bien en " + c.label() : "La tele todavía no obedece");
        bajada.setText(c == null ? "" : !claves ? "Toca «Vincular un celular» y sigue los pasos." : listo ? "Se maneja desde Mochi TV en tu celular."
                : demora && global(Settings.Global.ADB_ENABLED) ? "La tele no abre la depuración por la red. Actívala en las opciones de desarrollador («Depuración por red») o reiníciala una vez. Si no tiene esa opción, necesita la app Shizuku."
                : global(Settings.Global.ADB_ENABLED) ? "Lo intento sola cada poco. Recién encendida puede tardar un par de minutos." : "La depuración está apagada: actívala en Ajustes › Opciones de desarrollador.");
        if (c == null) return;
        JSONObject casa, puente;
        try { casa = c.casa.estado(); puente = c.puente.estado(); } catch (Exception e) { return; }
        String lan = c.lanAddress();
        valor(0, listo ? "Listo · " + Shell.modeText() : "sin_permiso".equals(AdbLocal.kind) ? "Falta «Permitir siempre» en el aviso de depuración" : "No responde", listo ? BIEN : OJO);
        valor(1, lan == null ? "Sin conexión" : lan, lan == null ? OJO : BIEN);
        boolean fuera = casa.optBoolean("conectada");
        valor(2, fuera ? "Conectada" : casa.optString("host").isEmpty() ? "Falta: mira Dispositivos en Mochi TV" : "Conectando…", fuera ? BIEN : OJO);
        valor(3, puente.optBoolean("on") ? "Permitido" : "Apagado", puente.optBoolean("on") ? BIEN : TENUE);
        boolean auto = c.store.cfg.optBoolean("auto_enabled");
        valor(4, auto ? "Activado" : "Desactivado", auto ? BIEN : TENUE);
    }

    private void valor(int i, String s, int color) { valores[i].setText(s); puntos[i].setBackground(forma(color, 99, 0)); }

    // ── piezas del diseño ────────────────────────────────────────────────────
    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }
    private static void ver(View v, boolean se) { int x = se ? View.VISIBLE : View.GONE; if (v.getVisibility() != x) v.setVisibility(x); }

    private Typeface letra(int peso) {
        try { return new Typeface.Builder(getAssets(), "quicksand.ttf").setFontVariationSettings("'wght' " + peso).build(); }
        catch (Exception e) { return peso > 600 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT; }
    }

    private LinearLayout columna() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout fila() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private LinearLayout.LayoutParams margen(int izq, int arriba) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = izq;
        p.topMargin = arriba;
        return p;
    }
    private LinearLayout.LayoutParams ancho(int arriba) { LinearLayout.LayoutParams p = margen(0, arriba); p.width = ViewGroup.LayoutParams.MATCH_PARENT; return p; }

    private TextView texto(String s, int sp, int color, Typeface t) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextColor(color);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTypeface(t);
        return v;
    }

    private GradientDrawable forma(int color, int esquina, int aro) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(esquina));
        if (aro != 0) d.setStroke(dp(3), aro);
        return d;
    }

    /** Principal: blanco, uno por pantalla. El foco siempre se ve: aro blanco, y rosado sobre el botón blanco. */
    private TextView boton(String s, boolean principal, View.OnClickListener al) {
        TextView b = texto(s, 17, principal ? 0xFF000000 : TEXTO, negrita);
        int color = principal ? TEXTO : BOTON;
        StateListDrawable f = new StateListDrawable();
        f.addState(new int[]{android.R.attr.state_pressed}, forma(principal ? DETALLE : 0xFF4A4A52, 99, 0xFFFFFFFF));
        f.addState(new int[]{android.R.attr.state_focused}, forma(principal ? color : 0xFF2C2C31, 99, principal ? 0xFFE88FB4 : 0xFFFFFFFF));
        f.addState(new int[0], forma(color, 99, 0));
        b.setBackground(f);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));
        b.setPadding(dp(24), dp(10), dp(24), dp(10));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(al);
        return b;
    }
}
