package com.mochi.guide.ui

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/** Buscar hablando, con el dictado del aparato: la app no oye nada ni pide el micrófono. null = aquí no hay dictado, y el botón no se muestra. */
@Composable
internal fun rememberDictado(onTexto: (String) -> Unit): (() -> Unit)? {
    val ctx = LocalContext.current
    val llego by rememberUpdatedState(onTexto)
    val pedido = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "¿Qué quieres ver?")
    }
    val voz = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()?.take(100)?.takeIf { it.isNotEmpty() }?.let { llego(it) }
    }
    val hay = remember { pedido.resolveActivity(ctx.packageManager) != null }
    if (!hay) return null
    return { runCatching { voz.launch(pedido) }.onFailure { toast(ctx, "El dictado no se pudo abrir") } }
}
