package com.mochi.guide.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mochi.guide.data.Importar
import com.mochi.guide.domain.TmPlayer
import com.mochi.guide.domain.intentar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Pregunta antes de sumar a tu biblioteca el archivo de TMPlayer que compartiste. */
@Composable
fun HojaCompartido(onCerrar: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var archivo by remember { mutableStateOf<Pair<ByteArray, TmPlayer.Archivo>?>(null) }
    LaunchedEffect(Unit) {
        val leido = withContext(Dispatchers.IO) {
            intentar { Importar.leerCompartido(context)?.let { b -> TmPlayer.leer(b, System.currentTimeMillis())?.let { b to it } } }.getOrNull()
        }
        if (leido == null) onCerrar() else archivo = leido
    }
    val (bytes, a) = archivo ?: return
    fun cerrar() { Importar.olvidarCompartido(context); onCerrar() }
    val hasta = remember(a) { Instant.ofEpochMilli(a.ultima).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d/M/yyyy, HH:mm")) }
    Hoja(
        onDismissRequest = ::cerrar,
        title = { Text("¿Sumar lo que viste en TMPlayer?") },
        text = {
            Text(
                if (a.vistas == 0) "Ese archivo no trae capítulos vistos."
                else "Trae ${a.vistas} videos vistos; el último, el $hasta. Cada capítulo queda con el día y la hora en que lo viste.\n\n" +
                    "Tu avance solo sube, y lo que no reconozca te lo digo. Los nombres que no tengas se buscan en AniList.",
                color = Pal.Muted,
            )
        },
        confirmButton = {
            if (a.vistas > 0) BotonTexto(onClick = {
                scope.launch {
                    val ok = Importar.empezar(context.applicationContext, bytes)
                    toast(context, if (ok) "Sumando lo que viste… Te aviso cuando termine" else Importar.mensajeInicio(false))
                    cerrar()
                }
            }) { Text("Sí, sumar") }
        },
        dismissButton = { BotonTexto(onClick = ::cerrar) { Text(if (a.vistas > 0) "Ahora no" else "Cerrar") } },
    )
}
