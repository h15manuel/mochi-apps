package com.mochi.guide.integration

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * TMPlayer (reproductor de videos de Telegram, github.com/dracu-lah/TMPlayer). No acepta búsquedas desde otras apps;
 * lo único que se usa es el pedido de su acceso directo «Buscar» del lanzador (extra com.tmplayer.extra.OPEN = "search",
 * ver LauncherShortcuts.kt de TMPlayer), que la abre con el buscador listo. El texto no viaja: Mochi Guide copia el
 * título y lo pegás vos. Sin accesibilidad y sin tocar nada privado.
 */
object TmPlayer {
    const val PACKAGE = "com.tmplayer"
    private const val EXTRA_OPEN = "com.tmplayer.extra.OPEN"
    private const val OPEN_SEARCH = "search"

    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0); true
    } catch (_: PackageManager.NameNotFoundException) { false }

    /**
     * Abre TMPlayer directo en su buscador (enfocado y con el teclado arriba). Su actividad es singleTask: si ya estaba
     * abierta le llega igual. Si una versión vieja no lo entiende, simplemente se abre en el inicio.
     */
    fun openSearch(context: Context): Boolean {
        val i = context.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return false
        return try {
            context.startActivity(i.putExtra(EXTRA_OPEN, OPEN_SEARCH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        } catch (_: ActivityNotFoundException) { false }
    }
}
