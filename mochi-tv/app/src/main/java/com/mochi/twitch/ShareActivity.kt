package com.mochi.twitch

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import java.io.File

/**
 * «Compartir» → Mochi TV: hoja sobre la app de donde viene el enlace, para ver qué es, elegir la tele y mandarlo.
 * Cualquier app puede abrir esta pantalla: del pedido solo se lee el texto, y nada sale a la tele sin tocar el botón.
 */
class ShareActivity : ComponentActivity() {
    private var abierta by mutableStateOf(false)
    private var cerrando by mutableStateOf(false)

    private fun cerrar(): Boolean { abierta = false; cerrando = true; return true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Img.dir = File(cacheDir, "img").apply { mkdirs() }
        val texto = textoDe(intent)
        val look = Look.load(this)
        setContent {
            MochiTheme(look) {
                val claro = !LocalPal.current.dark
                SideEffect {
                    val ic = WindowCompat.getInsetsController(window, window.decorView)
                    ic.isAppearanceLightStatusBars = false   // arriba queda la otra app oscurecida
                    ic.isAppearanceLightNavigationBars = claro
                }
                LaunchedEffect(Unit) { abierta = true }
                // la hoja termina de bajar antes de soltar la pantalla
                LaunchedEffect(cerrando) { if (cerrando) { delay(if (look.mochy) 520 else 260); finish() } }
                BackHandler(!cerrando) { cerrar() }
                BottomSheet(abierta, ::cerrar, maxWidth = 640.dp) {
                    if (TwitchSesion.looksLike(texto)) SesionTwitchSheet(texto!!) { cerrar() }
                    else EnlaceSheet(texto.orEmpty(), cerrar = { cerrar() }, vincular = {
                        startActivity(Intent(this@ShareActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    })
                }
            }
        }
    }

    /** Solo el texto compartido, con tope. Un pedido mal armado por otra app cuenta como «sin texto». */
    private fun textoDe(i: Intent?): String? = try {
        i?.takeIf { it.action == Intent.ACTION_SEND }?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(200_000)
    } catch (e: RuntimeException) { null }
}
