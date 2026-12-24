package com.mochi.guide.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch

/** El aviso corto que está a la vista. Uno a la vez: el nuevo reemplaza al anterior. */
internal object Avisador {
    var texto by mutableStateOf<String?>(null)
    var numero by mutableIntStateOf(0)
    /** «Deshacer» de lo último que hiciste, mientras el aviso está a la vista. */
    var deshacer by mutableStateOf<(() -> Unit)?>(null)
    /** ¿Mochi Play está a la vista para mostrarlo? Si no (encima hay un video u otra app), avisa Android. */
    @Volatile var aLaVista = false

    fun mostrar(t: String, alDeshacer: (() -> Unit)? = null) { texto = t; deshacer = alDeshacer; numero++ }
}

/** Dónde aparecen los avisos: arriba, sin tapar lo que se está tocando. Se cierran solos o al tocarlos. */
@Composable
fun AvisoCorto(modifier: Modifier = Modifier) {
    val ciclo = (LocalContext.current as? androidx.activity.ComponentActivity)?.lifecycle
    DisposableEffect(ciclo) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) Avisador.aLaVista = true
            if (e == Lifecycle.Event.ON_PAUSE) Avisador.aLaVista = false
        }
        ciclo?.addObserver(o)
        onDispose { ciclo?.removeObserver(o); Avisador.aLaVista = false }
    }
    LaunchedEffect(Avisador.numero) {
        val t = Avisador.texto
        if (t != null) { // Con «Deshacer» dura más: hay que alcanzar a leerlo y tocarlo.
            kotlinx.coroutines.delay(if (Avisador.deshacer != null) 6000L else (2200L + t.length * 35L).coerceAtMost(6000L)); Avisador.texto = null; Avisador.deshacer = null }
    }
    AvisoVisible(modifier)
}

/** El aviso dibujado: en la pantalla y también dentro de una hoja abierta, que es otra ventana. */
@Composable
internal fun AvisoVisible(modifier: Modifier = Modifier) {
    val t = Avisador.texto
    var ultimo by remember { mutableStateOf("") }
    if (t != null) ultimo = t
    val m = LocalMotion.current
    AnimatedVisibility(
        visible = t != null, modifier = modifier,
        enter = slideInVertically(m.intOffset()) { -it } + fadeIn(tween(m.ms(180))),
        exit = slideOutVertically(tween(m.ms(200))) { -it } + fadeOut(tween(m.ms(180))),
    ) {
        Box(
            Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp).widthIn(max = 520.dp)
                .clip(Forma.Tarjeta).background(Pal.Alta)
                .then(if (anchoTele()) Modifier else Modifier.clickable { Avisador.texto = null })
                .heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 13.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(ultimo, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false))
                // En la tele el control no llega a un aviso que pasa: ahí se corrige desde la ficha.
                val atras = Avisador.deshacer
                if (atras != null && !anchoTele()) Text(
                    "Deshacer", style = MaterialTheme.typography.labelLarge, color = Pal.Sakura,
                    modifier = Modifier.clickFoco(Forma.Completa) { Avisador.texto = null; Avisador.deshacer = null; atras() }.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** «Deshacer» se puede tocar después de salir de la pantalla: no depende de que siga abierta. */
private val SIN_PANTALLA = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

/** Hace [accion] en tu Biblioteca y lo dice arriba, con «Deshacer» por si fue sin querer. */
fun kotlinx.coroutines.CoroutineScope.conDeshacer(
    b: com.mochi.guide.data.Biblioteca, texto: String, accion: suspend com.mochi.guide.data.Biblioteca.() -> com.mochi.guide.data.Biblioteca.Resultado,
) {
    launch {
        val r = b.accion()
        if (r is com.mochi.guide.data.Biblioteca.Resultado.Hecho) AiriEventos.anotado(r.marca)
        if (r is com.mochi.guide.data.Biblioteca.Resultado.Hecho && Avisador.aLaVista) Avisador.mostrar(texto) {
            SIN_PANTALLA.launch {
                val ok = com.mochi.guide.domain.intentar { b.deshacer(r.marca) }.getOrDefault(false)
                Avisador.mostrar(if (ok) "Listo, quedó como estaba" else "Ya había cambiado: no lo toqué")
            }
        }
    }
}
