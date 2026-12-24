package com.mochi.puente;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Mochi Diseño (la base de todas las Mochi Apps) en Java: los mismos colores, letra, esquinas y piezas que Tema.kt y
 * Piezas.kt. Todo color y tamaño sale de aquí: build.sh falla si una pantalla inventa el suyo.
 */
final class Diseno {
    private Diseno() {}

    // Color (Pal)
    static final int FONDO = 0xFF000000, TARJETA = 0xFF141416, CAMPO = 0xFF1F1F23, ALTA = 0xFF2C2C31, HOJA = 0xFF111113,
        TEXTO = 0xFFF5F5F7, TENUE = 0xFFA6A6AE, SAKURA = 0xFFF7CFE0, OK = 0xFF9FE3B8, PELIGRO = 0xFFFF8A80, PELIGRO_FONDO = 0x33FF453A,
        PISTA = 0x33FFFFFF;
    /** El color que baja desde arriba hasta el negro: el rosado del ícono, oscuro y sin saturar. */
    private static final int TONO = 0xFF5C2A3E;

    // Letra: solo seis tamaños
    static final float PANTALLA = 32, SECCION = 20, TITULO = 17, CUERPO = 15, DETALLE = 13, MINIMO = 12;

    // Forma
    static final int CHICA = 12, GRANDE = 28, COMPLETA = 999;

    private static Typeface normal, negrita;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    /** Quicksand (OFL, assets/fuentes). Si el aparato no la abre, la del sistema. */
    private static Typeface letra(Context c, boolean fuerte) {
        if (normal == null) { normal = abrir(c, 500, Typeface.DEFAULT); negrita = abrir(c, 700, Typeface.DEFAULT_BOLD); }
        return fuerte ? negrita : normal;
    }

    private static Typeface abrir(Context c, int peso, Typeface si) {
        try {
            Typeface t = new Typeface.Builder(c.getAssets(), "fuentes/Quicksand.ttf").setFontVariationSettings("'wght' " + peso).setWeight(peso).build();
            return t == null ? si : t;
        } catch (RuntimeException e) { return si; }
    }

    static GradientDrawable caja(Context c, int color, float radio) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(c, radio)); return g;
    }

    static TextView texto(Context c, String s, float sp, int color, boolean fuerte) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setTypeface(letra(c, fuerte));
        if (sp >= SECCION) t.setLetterSpacing(sp >= PANTALLA ? -0.03f : -0.015f);
        return t;
    }

    static TextView ayuda(Context c, String s) {
        TextView t = texto(c, s, DETALLE, TENUE, false);
        t.setPadding(0, dp(c, 4), 0, 0);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    /** Texto que se toca (enlace rosado, o rojo si borra): 48 de alto, como todo lo que se toca. */
    static TextView enlace(Context c, String s, int color) {
        TextView t = texto(c, s, CUERPO, color, true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(c, 48));
        presionable(t);
        return t;
    }

    static ImageView icono(Context c, int res, int color) {
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setImageTintList(ColorStateList.valueOf(color));
        return i;
    }

    /** Principal = blanco, uno solo por pantalla. El resto, gris liso. */
    static Button boton(Context c, String s, boolean principal) {
        Button b = new Button(c);
        b.setText(s); b.setAllCaps(false); b.setTextSize(CUERPO); b.setLetterSpacing(0);
        b.setTypeface(letra(c, true));
        b.setStateListAnimator(null);
        b.setPadding(dp(c, 20), dp(c, 8), dp(c, 20), dp(c, 8));
        b.setMinHeight(dp(c, 48)); b.setMinimumHeight(dp(c, 48));
        principal(b, principal);
        presionable(b);
        return b;
    }

    static void principal(Button b, boolean si) {
        b.setTextColor(si ? FONDO : TEXTO);
        b.setBackground(caja(b.getContext(), si ? TEXTO : ALTA, COMPLETA));
    }

    static EditText campo(Context c, String pista) {
        EditText e = new EditText(c);
        e.setHint(pista); e.setHintTextColor(TENUE); e.setTextColor(TEXTO); e.setTextSize(CUERPO);
        e.setTypeface(letra(c, false));
        e.setSingleLine(true);
        e.setBackground(caja(c, CAMPO, CHICA));
        e.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        e.setMinHeight(dp(c, 48));
        return e;
    }

    static Switch interruptor(Context c, boolean on) {
        Switch s = new Switch(c);
        s.setChecked(on);
        // Dibujo propio: con el del sistema, Samsung le baja el color y encendido parece apagado.
        s.setThumbTintList(null); s.setTrackTintList(null);
        s.setTrackDrawable(dibujo(caja(c, TEXTO, COMPLETA), caja(c, ALTA, COMPLETA), dp(c, 52), dp(c, 32)));
        int m = dp(c, 4);
        s.setThumbDrawable(new InsetDrawable(dibujo(caja(c, FONDO, COMPLETA), caja(c, TEXTO, COMPLETA), dp(c, 24), dp(c, 24)), m));
        s.setSwitchMinWidth(dp(c, 52)); s.setThumbTextPadding(0); s.setSplitTrack(false); s.setShowText(false);
        s.setBackground(null);
        s.setMinHeight(dp(c, 48));
        return s;
    }

    private static StateListDrawable dibujo(GradientDrawable on, GradientDrawable off, int ancho, int alto) {
        StateListDrawable d = new StateListDrawable();
        on.setSize(ancho, alto); off.setSize(ancho, alto);
        d.addState(new int[] {android.R.attr.state_checked}, on);
        d.addState(new int[0], off);
        return d;
    }

    static View fondoConColor(Context c) {
        View v = new View(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {TONO, mezcla(0.62f), mezcla(0.28f), mezcla(0.07f), FONDO});
        g.setDither(true);
        v.setBackground(g);
        return v;
    }

    private static int mezcla(float k) {
        return 0xFF000000 | Math.round(((TONO >> 16) & 255) * k) << 16 | Math.round(((TONO >> 8) & 255) * k) << 8 | Math.round((TONO & 255) * k);
    }

    static void presionable(View b) {
        b.setOnTouchListener((v, e) -> {
            if (!ValueAnimator.areAnimatorsEnabled()) return false;
            if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(110).setInterpolator(new DecelerateInterpolator()).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(2f)).start();
            return false;
        });
    }

    /** Pregunta antes de borrar: una hoja que sube desde abajo, nunca la ventana del sistema. */
    static void confirmar(Activity a, String titulo, String detalle, String si, Runnable alSi) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout h = new LinearLayout(a);
        h.setOrientation(LinearLayout.VERTICAL);
        int m = dp(a, 24);
        h.setPadding(m, m, m, m);
        GradientDrawable g = new GradientDrawable();
        float r = dp(a, GRANDE);
        g.setColor(HOJA); g.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        h.setBackground(g);
        h.addView(texto(a, titulo, SECCION, TEXTO, true));
        TextView t = texto(a, detalle, CUERPO, TENUE, false);
        t.setPadding(0, dp(a, 8), 0, dp(a, 20));
        h.addView(t);
        Button no = boton(a, "No, dejarlo", false), borrar = boton(a, si, false);
        borrar.setTextColor(PELIGRO); borrar.setBackground(caja(a, PELIGRO_FONDO, COMPLETA));
        no.setOnClickListener(v -> d.dismiss());
        borrar.setOnClickListener(v -> { d.dismiss(); alSi.run(); });
        h.addView(no, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(a, 8);
        h.addView(borrar, p);
        d.setContentView(h);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(0.7f);
        w.setNavigationBarColor(HOJA);
        d.show();
        no.requestFocus();
        h.setTranslationY(dp(a, 320));
        h.animate().translationY(0).setDuration(320).setInterpolator(new DecelerateInterpolator(2f)).start();
    }

    /** Aviso corto propio, arriba de la pantalla. */
    static void aviso(Activity a, String s) {
        FrameLayout raiz = a.findViewById(android.R.id.content);
        View antes = raiz.findViewWithTag("aviso");
        if (antes != null) raiz.removeView(antes);
        TextView t = texto(a, s, CUERPO, TEXTO, true);
        t.setTag("aviso");
        t.setPadding(dp(a, 20), dp(a, 12), dp(a, 20), dp(a, 12));
        t.setBackground(caja(a, ALTA, COMPLETA));
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        android.view.WindowInsets w = raiz.getRootWindowInsets();
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        p.setMargins(dp(a, 20), dp(a, 16) + (w == null ? 0 : w.getInsets(android.view.WindowInsets.Type.systemBars()).top), dp(a, 20), 0);
        raiz.addView(t, p);
        t.setAlpha(0f); t.setTranslationY(-dp(a, 24));
        t.animate().alpha(1f).translationY(0).setDuration(260).start();
        t.postDelayed(() -> t.animate().alpha(0f).setDuration(260).withEndAction(() -> raiz.removeView(t)).start(), 2600);
    }
}
