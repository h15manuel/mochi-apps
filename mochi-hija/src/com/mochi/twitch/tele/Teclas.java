package com.mochi.twitch.tele;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Teclas del control REAL de este aparato (solo con «Tele compartida»; desde 2.18).
 *
 * Escucha `getevent` por Shizuku: ve lo que entra por el control (infrarrojo o Bluetooth), y nada más. No ve
 * `input keyevent` (las teclas que manda la propia Hija), ni Google Home, ni Cast: justo lo que hace falta para saber
 * que una persona apretó ENCENDIDO o INICIO en el control.
 *
 * Sirve para dos cosas: prender la tele con INICIO cuando el aparato ya está despierto (ahí Android no «despierta»
 * nada, así que no hay motivo de despertar que leer), y confirmar el botón de ENCENDIDO aunque esta versión de
 * Android anote el motivo de otra manera.
 *
 * Liviano: un solo proceso `getevent` dormido hasta que se aprieta algo. No guarda ni registra qué teclas se usan,
 * salvo ENCENDIDO e INICIO.
 */
final class Teclas {
    // «/dev/input/event3: EV_KEY       KEY_HOMEPAGE         DOWN» (o el código en hexadecimal si getevent no lo conoce)
    private static final Pattern KEY = Pattern.compile("EV_KEY\\s+(\\S+)\\s+DOWN");

    private final Core core;
    /** Cuándo se apretó por última vez (SystemClock.elapsedRealtime), 0 = nunca. */
    volatile long powerAt, homeAt;

    Teclas(Core core) { this.core = core; }

    boolean powerWithin(long ms) { return powerAt > 0 && android.os.SystemClock.elapsedRealtime() - powerAt < ms; }
    boolean homeWithin(long ms) { return homeAt > 0 && android.os.SystemClock.elapsedRealtime() - homeAt < ms; }

    void loop() {
        boolean told = false;
        while (core.isRunning()) {
            try {
                if (!core.pieza.enabled() || !Shell.ready()) { Core.sleep(15_000); continue; }
                if (!told) { told = true; Log.i("TECLAS", "Escucho ENCENDIDO e INICIO del control de este aparato"); }
                Shell.stream("getevent -lq 2>/dev/null", line -> {
                    Matcher m = KEY.matcher(line);
                    if (m.find()) {
                        String k = m.group(1);
                        if (k.equals("KEY_POWER") || k.equals("0074")) {
                            powerAt = android.os.SystemClock.elapsedRealtime();
                            core.pool.execute(core.pieza::powerKey);
                        } else if (k.equals("KEY_HOMEPAGE") || k.equals("KEY_HOME") || k.equals("00ac") || k.equals("0066")) {
                            homeAt = android.os.SystemClock.elapsedRealtime();
                            core.pool.execute(core.pieza::homeKey);
                        }
                    }
                    return core.isRunning() && core.pieza.enabled();
                });
            } catch (Throwable t) {
                Log.w("TECLAS", "getevent: " + t);
            }
            Core.sleep(10_000);   // getevent terminó (Shizuku se reinició, o se desactivó el ajuste): se vuelve a intentar
        }
    }
}
