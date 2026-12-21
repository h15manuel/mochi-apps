package com.mochi.guide

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.mochi.guide.data.EXTRA_ABRIR
import com.mochi.guide.data.Importar
import com.mochi.guide.domain.TmPlayer
import com.mochi.guide.domain.intentar
import com.mochi.guide.ui.toastEnOtraApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Recibe el archivo de TMPlayer que compartes desde Telegram. No muestra nada ni cambia tu biblioteca: comprueba que sea ese
 * archivo, lo guarda y abre la app, que pregunta antes de sumarlo ([com.mochi.guide.ui.HojaCompartido]).
 */
class RecibirActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = if (intent.action == Intent.ACTION_SEND) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) else intent.data
        lifecycleScope.launch {
            // Otra app puede mandar cualquier cosa: solo se guarda si es un archivo de TMPlayer entero y de tamaño normal.
            val sirve = withContext(Dispatchers.IO) {
                intentar {
                    val bytes = uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }?.let(::leer)
                    val ok = bytes != null && TmPlayer.leer(bytes, System.currentTimeMillis()) != null
                    if (ok) Importar.guardarCompartido(applicationContext, bytes!!)
                    ok
                }.getOrNull() == true
            }
            if (sirve) packageManager.getLaunchIntentForPackage(packageName)?.let {
                startActivity(it.putExtra(EXTRA_ABRIR, PEDIDO).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            } else toastEnOtraApp(this@RecibirActivity, "Ese archivo no es el de TMPlayer (tmplayer-sync.json.gz)")
            finish()
        }
    }

    private fun leer(uri: Uri): ByteArray? = contentResolver.openInputStream(uri)?.use { e ->
        val b = ByteArrayOutputStream(); val parte = ByteArray(32 * 1024)
        while (true) {
            val n = e.read(parte); if (n < 0) break
            if (b.size() + n > TmPlayer.MAX_ARCHIVO) return null
            b.write(parte, 0, n)
        }
        b.toByteArray()
    }

    companion object { const val PEDIDO = "compartido" }
}
