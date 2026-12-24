package com.mochi.twitch;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONObject;

/**
 * 5.17: cómo se entera Mochi TV de un aviso sin quedarse encendida. Cloudflare le pide a Google (Firebase) que la despierte;
 * ella se conecta a Casa, recoge el aviso cifrado y se va. A Google solo le llega «hay algo».
 *
 * No se confía a ciegas: la conexión fija (EscuchaService) se apaga recién cuando una prueba dio la vuelta completa
 * (celular → Cloudflare → Google → celular). La prueba se repite cada 3 h; si dos seguidas no vuelven, regresa la conexión fija.
 * Android puede no dejarla partir con la app cerrada: entonces se le avisa a Nacho que la abra, y mientras se recoge cada 3 h.
 */
final class Empuje {
    private static final long PRUEBA_CADA = 150 * 60_000L;   // toca en cada vuelta de RecogerJob
    static final long PRUEBA_VENCE = 10 * 60_000L;
    private static final int FALLAS = 2;

    private Empuje() { }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("empuje", Context.MODE_PRIVATE); }

    /** ¿Ya se comprobó que Google despierta a esta app con el token de ahora? */
    static boolean listo(Context c) { return p(c).getBoolean("ok", false) && !p(c).getString("tok", "").isEmpty(); }

    /** Deja a la app escuchando avisos de la forma que corresponda, y pide el token de Google. Se puede llamar cuantas veces sea. */
    static void preparar(Context ctx) {
        Context c = ctx.getApplicationContext();
        escuchar(c, false);
        try {
            if (FirebaseApp.getApps(c).isEmpty()) return;   // compilada sin Firebase: sigue la conexión fija
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(r -> {
                if (r.isSuccessful() && r.getResult() != null) token(c, r.getResult());
                else Bitacora.w("EMPUJE", "Google no dio un token: " + (r.getException() == null ? "?" : r.getException().getClass().getSimpleName()));
            });
        } catch (Exception e) { Bitacora.w("EMPUJE", "sin Firebase: " + e.getClass().getSimpleName()); }
    }

    /** Con Firebase comprobado no hace falta estar en segundo plano; si no, la conexión fija de siempre. */
    private static void escuchar(Context c, boolean avisar) {
        RecogerJob.cadaTanto(c);
        if (listo(c)) {
            if (EscuchaService.vivo) c.stopService(new Intent(c, EscuchaService.class));
            Avisos.abrela(c, false);
        } else try {
            c.startForegroundService(new Intent(c, EscuchaService.class));
            Avisos.abrela(c, false);
        } catch (Exception e) {   // con la app cerrada Android puede no dejar: será al abrirla
            Bitacora.w("EMPUJE", "sin conexión fija: " + e.getClass().getSimpleName());
            if (avisar) Avisos.abrela(c, true);
        }
    }

    static void token(Context c, String tok) {
        if (!tok.equals(p(c).getString("tok", ""))) {
            p(c).edit().putString("tok", tok).putBoolean("ok", false).remove("prueba").remove("fallas").apply();
            escuchar(c, false);
        }
        Transport.get(c).casa.mandarEmpuje();
    }

    /** Lo que se le dice al conector al conectar: el token y, si toca, una prueba. null si no hay token. */
    static synchronized JSONObject saludo(Context c) throws Exception {
        String tok = p(c).getString("tok", "");
        if (tok.isEmpty()) return null;
        JSONObject m = new JSONObject().put("t", "push").put("tok", tok);
        long ahora = System.currentTimeMillis(), mandada = p(c).getLong("prueba_at", 0);
        boolean vencida = !p(c).getString("prueba", "").isEmpty();
        if (vencida && Math.abs(ahora - mandada) < PRUEBA_VENCE) return m;
        int fallas = p(c).getInt("fallas", 0) + (vencida ? 1 : 0);
        if (vencida) p(c).edit().putInt("fallas", fallas).remove("prueba").apply();
        if (fallas >= FALLAS && listo(c)) {
            Bitacora.w("EMPUJE", "Google no me despertó en " + fallas + " pruebas: vuelvo a la conexión fija");
            p(c).edit().putBoolean("ok", false).apply();
        }
        if (!listo(c) && !EscuchaService.vivo) escuchar(c, fallas >= FALLAS);   // se insiste en cada conexión
        if (vencida || !listo(c) || Math.abs(ahora - p(c).getLong("ok_at", 0)) > PRUEBA_CADA) {
            String n = Long.toHexString(new java.security.SecureRandom().nextLong() | 1L << 62);
            p(c).edit().putString("prueba", n).putLong("prueba_at", ahora).apply();
            m.put("p", n);
            if (fallas < FALLAS) RecogerJob.revisar(c, fallas);
        }
        return m;
    }

    /** La prueba no alcanzó a salir: no es culpa de Google. */
    static synchronized void noSalio(Context c, String n) {
        if (!n.isEmpty() && n.equals(p(c).getString("prueba", ""))) p(c).edit().remove("prueba").apply();
    }

    /** Volvió una prueba. */
    static void volvio(Context c, String n) {
        synchronized (Empuje.class) {
            if (n.isEmpty() || !n.equals(p(c).getString("prueba", ""))) return;
            boolean nuevo = !listo(c);
            p(c).edit().remove("prueba").remove("fallas").putBoolean("ok", true).putLong("ok_at", System.currentTimeMillis()).apply();
            if (nuevo) Bitacora.i("EMPUJE", "Google me despierta bien: ya no necesito estar en segundo plano");
        }
        RecogerJob.revisada(c);
        escuchar(c, false);
    }
}
