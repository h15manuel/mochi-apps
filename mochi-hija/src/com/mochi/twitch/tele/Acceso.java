package com.mochi.twitch.tele;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

/**
 * 3.4: servicio de accesibilidad vacío. No lee la pantalla, no recibe eventos y no hace nada (ver res/xml/acceso.xml).
 *
 * Existe solo porque hay teles que tratan distinto a las apps con accesibilidad activada. En la TCL, `TclAppBoot`
 * bloquea el servicio en primer plano de una app que arrancó sola (`default_forbid`) y después `FreezeManager` la
 * congela; las dos cosas se saltan si el paquete figura en `enabled_accessibility_services` (verificado en el código
 * de la TCL y en la tele el 20/12/2026). Además Android abre la Hija al encender para conectar este servicio.
 *
 * Tiene que ser un servicio real: Android borra del ajuste los componentes que no existen.
 * Solo el sistema lo puede conectar (permiso BIND_ACCESSIBILITY_SERVICE en el manifiesto).
 * Seguridad: cualquier cambio a res/xml/acceso.xml que le dé capacidades (eventos, leer ventanas, gestos, teclas)
 * pasa por revisión de seguridad (protocolo/CLAUDE.md). Si el dueño lo apaga en Ajustes, vuelve en el próximo arranque.
 */
public final class Acceso extends AccessibilityService {
    private static final String KEY = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }

    /**
     * Se agrega a la lista de servicios de accesibilidad activados, sin tocar los de otras apps.
     * Usa la API de ajustes (necesita WRITE_SECURE_SETTINGS, que el núcleo o el ADB le dan); nunca pasa el valor del
     * ajuste por una orden de shell, porque lo escriben otras apps. Devuelve true si quedó activado.
     */
    static synchronized boolean activar(Context ctx) {
        ContentResolver r = ctx.getContentResolver();
        String me = new ComponentName(ctx, Acceso.class).flattenToShortString();
        try {
            String cur = Settings.Secure.getString(r, KEY);
            if (cur == null || cur.equals("null")) cur = "";   // hay firmwares que guardan el texto «null»
            if (listed(ctx, cur)) return true;
            // Relee justo antes de escribir: si otra app cambió la lista entre medio, no se pisa su cambio.
            String again = Settings.Secure.getString(r, KEY);
            if (again == null || again.equals("null")) again = "";
            if (!again.equals(cur)) { cur = again; if (listed(ctx, cur)) return true; }
            Settings.Secure.putString(r, KEY, cur.isEmpty() ? me : cur + ":" + me);
            // El interruptor general solo se prende al agregarse; si el dueño lo apagó después, se respeta.
            if (Settings.Secure.getInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1)
                Settings.Secure.putInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            Log.i("ACCESO", "Accesibilidad de Mochi Hija activada (la tele deja que vuelva sola)");
            return true;
        } catch (SecurityException e) {
            return false;   // todavía sin WRITE_SECURE_SETTINGS: se reintenta cuando el núcleo se lo dé
        } catch (Exception e) {
            Log.w("ACCESO", "No pude activar la accesibilidad: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private static boolean listed(Context ctx, String list) {
        for (String s : list.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(s);
            if (cn != null && cn.getPackageName().equals(ctx.getPackageName()) && cn.getClassName().equals(Acceso.class.getName())) return true;
        }
        return false;
    }
}
