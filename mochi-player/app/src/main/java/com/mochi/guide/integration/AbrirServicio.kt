package com.mochi.guide.integration

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.mochi.guide.domain.Servicios

/**
 * Abre un servicio de streaming con el título. Siempre hace algo útil:
 * 1. App instalada que acepta su enlace de búsqueda → la búsqueda en la app.
 * 2. App instalada que no lo acepta (Crunchyroll solo abre series y episodios) → abre la app con el título copiado.
 * 3. Sin la app → la búsqueda en la web del servicio.
 * Devuelve el mensaje para mostrar, o null si no hace falta.
 */
object AbrirServicio {
    private fun instalada(context: Context, pkg: String) = try {
        context.packageManager.getPackageInfo(pkg, 0); true
    } catch (_: PackageManager.NameNotFoundException) { false }

    fun abrir(context: Context, s: Servicios.Servicio, titulo: String): String? {
        val url = Uri.parse(s.urlBusqueda(titulo))
        val pkg = s.paquetes.firstOrNull { instalada(context, it) }
        return try {
            if (pkg != null) {
                val enApp = Intent(Intent.ACTION_VIEW, url).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (enApp.resolveActivity(context.packageManager) != null) {
                    context.startActivity(enApp); null
                } else {
                    val lanzar = context.packageManager.getLaunchIntentForPackage(pkg) ?: error("sin lanzador")
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(titulo, titulo))
                    context.startActivity(lanzar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Copié «$titulo»: búscalo en ${s.nombre} y pégalo 🔎"
                }
            } else {
                val web = Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                // En la tele muchas veces no hay navegador: mejor decirlo que no hacer nada.
                if (web.resolveActivity(context.packageManager) == null) return "No tienes ${s.nombre} en este aparato 😿"
                context.startActivity(web); null
            }
        } catch (e: Exception) {
            "No pude abrir ${s.nombre} 😿"
        }
    }
}
