package com.mochi.player;

import android.os.SystemClock;
import java.util.Locale;

/** 4.6: cuenta los cortes (el video se detiene a cargar cuando debía seguir). Partir y adelantar no cuentan. */
final class Cortes {
    private int n;
    private long total, desde, perdon = SystemClock.uptimeMillis() + 4000;

    void reiniciar() { n = 0; total = 0; desde = 0; salto(); }
    /** Se abrió o se movió a otro punto: cargar ahora es normal. */
    void salto() { sigue(); perdon = SystemClock.uptimeMillis() + 4000; }
    void corta() {
        long t = SystemClock.uptimeMillis();
        if (desde != 0 || t < perdon) return;
        desde = t; n++;
    }
    void sigue() { if (desde != 0) { total += SystemClock.uptimeMillis() - desde; desde = 0; } }
    String texto() { return texto(n, (total + (desde == 0 ? 0 : SystemClock.uptimeMillis() - desde)) / 1000.0); }
    static String texto(int n, double seg) {
        return n == 0 ? "Cortes: ninguno" : String.format(Locale.US, "Cortes: %d (%.1f s en total)", n, seg);
    }
}
