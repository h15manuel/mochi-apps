package com.mochi.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.audiofx.DynamicsProcessing;
import android.os.Build;
import android.util.Log;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.SubtitleView;

/**
 * Dueño de cómo se oye y se lee un video en este aparato: el volumen estable y el aspecto de los subtítulos. Lo cambian Ajustes y el
 * menú del reproductor, siempre por aquí. Los mismos nombres, opciones y medidas que en Mochi Tube. Cada aparato guarda lo suyo:
 * lo que se lee bien en la mano no sirve a tres metros.
 */
public final class GustosVideo {
    private GustosVideo() { }

    public static final String VOLUMEN = "Volumen estable", ESTILO = "Cómo se ven";
    public static final String[] TAMANOS = { "Chicos", "Normales", "Grandes" }, FONDOS = { "Con fondo", "Sin fondo" }, ALTURAS = { "Abajo", "Más arriba" };
    private static final float[] ESCALA = { 0.82f, 1.08f, 1.45f };

    /** El aparato dijo que no puede: la opción deja de mostrarse. */
    private static volatile boolean fallo;

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("p", 0); }

    public static boolean admiteVolumen() { return Build.VERSION.SDK_INT >= 28 && !fallo; }
    public static boolean volumen(Context c) { return p(c).getBoolean("vol_estable", false); }
    public static void ponerVolumen(Context c, boolean si) { p(c).edit().putBoolean("vol_estable", si).apply(); }

    public static int tamano(Context c) { return valido(p(c).getInt("sub_tamano", 1), TAMANOS.length, 1); }
    public static int fondo(Context c) { return valido(p(c).getInt("sub_fondo", 0), FONDOS.length, 0); }
    public static int altura(Context c) { return valido(p(c).getInt("sub_altura", 0), ALTURAS.length, 0); }
    public static void ponerSubtitulos(Context c, int tamano, int fondo, int altura) {
        p(c).edit().putInt("sub_tamano", valido(tamano, TAMANOS.length, 1)).putInt("sub_fondo", valido(fondo, FONDOS.length, 0))
            .putInt("sub_altura", valido(altura, ALTURAS.length, 0)).apply();
    }
    static int valido(int v, int cuantos, int siNo) { return v >= 0 && v < cuantos ? v : siNo; }

    /** Alto de la letra, como parte del alto del video: la muestra de Ajustes usa el mismo número. */
    public static float letra(int tamano) { return SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * ESCALA[valido(tamano, ESCALA.length, 1)]; }
    public static float margen(int altura) { return altura == 1 ? 0.17f : 0.07f; }

    static void vestir(Context c, SubtitleView v) {
        boolean franja = fondo(c) == 0;
        v.setApplyEmbeddedStyles(false);
        v.setStyle(new CaptionStyleCompat(Color.WHITE, franja ? 0xA6101018 : Color.TRANSPARENT, Color.TRANSPARENT,
            franja ? CaptionStyleCompat.EDGE_TYPE_NONE : CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, Typeface.create("sans-serif-medium", Typeface.NORMAL)));
        v.setFractionalTextSize(letra(tamano(c)));
        v.setBottomPaddingFraction(margen(altura(c)));
    }

    /** Sube lo bajo y baja lo fuerte en la sesión de audio de un reproductor; el limitador evita picos. */
    static final class Parejo {
        private DynamicsProcessing efecto;
        private int sesion;

        /** Lo deja como diga el ajuste. Se puede llamar las veces que haga falta: si ya está así, no corta el sonido. */
        void aplicar(Context c, int nueva) {
            boolean quiere = nueva > 0 && admiteVolumen() && volumen(c);
            if (quiere && efecto != null && sesion == nueva) return;
            soltar();
            if (!quiere) return;
            DynamicsProcessing d = null;
            try {
                d = new DynamicsProcessing(0, nueva, new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, false, 0, true, 1, false, 0, true).build());
                d.setMbcBandAllChannelsTo(0, new DynamicsProcessing.MbcBand(true, 20000f, 5f, 120f, 3.5f, -30f, 8f, -90f, 1f, 0f, 9f));
                d.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1.5f, 0f));
                d.setEnabled(true);
                efecto = d; sesion = nueva;
            } catch (RuntimeException e) {
                if (d != null) d.release();
                fallo = true;
                Log.w(PlayerActivity.TAG, "volumen estable no disponible: " + e.getClass().getSimpleName());
            }
        }

        void soltar() {
            if (efecto != null) try { efecto.release(); } catch (RuntimeException ignored) { }
            efecto = null; sesion = 0;
        }
    }
}
