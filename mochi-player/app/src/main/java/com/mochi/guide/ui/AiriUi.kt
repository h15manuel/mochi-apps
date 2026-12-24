package com.mochi.guide.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.guide.data.Store
import com.mochi.player.AiriCasa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

/** La figura de Airi. Cada [vez] distinta empieza el gesto de nuevo (o muestra el look recién elegido). */
@Composable
internal fun FiguraAiri(gesto: Int, vez: Int, ancho: Dp, alto: Dp, modifier: Modifier = Modifier, vueltas: Int = 3) {
    val fija = LocalMotion.current.reduce
    key(gesto, vez, fija) {
        AndroidView({ AiriCasa.figura(it, gesto, vueltas, fija) }, modifier.width(ancho).height(alto).clearAndSetSemantics { })
    }
}

/** Su globo: del mismo gris que las tarjetas. */
@Composable
private fun Globo(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier.clip(Forma.Portada).background(Pal.Card).padding(horizontal = 16.dp, vertical = 12.dp), color = Pal.Text, fontSize = Letra.Detalle)
}

/** Lo que se emite hoy, todavía por salir, de lo que estás viendo. */
private fun deHoy(store: Store, ahora: Long): List<AiriCasa.Hoy> {
    val hoy = LocalDate.now(CHILE)
    return store.productions.mapNotNull { p: Production ->
        val a = p.nextAiringAt ?: return@mapNotNull null
        val ep = p.nextEpisode ?: return@mapNotNull null
        val viendo = p.tracking?.status == Status.WATCHING || p.tracking?.status == Status.REWATCHING
        if (!viendo || a * 1000 < ahora || Instant.ofEpochSecond(a).atZone(CHILE).toLocalDate() != hoy) return@mapNotNull null
        AiriCasa.Hoy("p${p.id}", store.franchise(p.franchiseId)?.title ?: p.title, ep, timeLabel(a))
    }
}

/** Lo último que dijo: al volver de una ficha la fila ya está y la pantalla queda donde estaba. */
internal object UltimaAiri { var dicho: AiriCasa.Dicho? = null; var cuando = 0L }

/**
 * Airi en Inicio: te cuenta lo más útil y, si la tocas, otra cosa. Callada, solo acompaña y responde al tocarla. No flota
 * ni tapa nada: es una fila más. «Sin Airi» no la muestra (lo decide quien la llama).
 */
@Composable
internal fun AiriEnInicio(vuelta: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = LocalGraph.current.store
    val tele = anchoTele()
    val scope = rememberCoroutineScope()
    var dicho by remember { mutableStateOf(UltimaAiri.dicho) }
    var vez by remember { mutableIntStateOf(0) }
    var pensando by remember { mutableStateOf(false) }
    suspend fun preguntar(otra: Boolean) {
        val hoy = deHoy(store, System.currentTimeMillis())
        val d = withContext(Dispatchers.IO) { AiriCasa.enInicio(context, tele, hoy, otra) }
        // Callada: al volver a Inicio no borra lo que recién respondió, pero a los 10 minutos ya no viene al caso.
        if (d.texto != null || dicho == null || System.currentTimeMillis() - UltimaAiri.cuando > 600_000) { dicho = d; UltimaAiri.dicho = d; UltimaAiri.cuando = System.currentTimeMillis() }
        if (otra || d.gesto == AiriCasa.SALTA) vez++
    }
    LaunchedEffect(vuelta, store.loaded) { if (store.loaded) preguntar(false) }
    val tocar: () -> Unit = {
        if (!pensando) { pensando = true; scope.launch { try { preguntar(true) } finally { pensando = false } } }
    }
    Row(
        modifier.clickFoco(Forma.Tarjeta, onClick = tocar).semantics(mergeDescendants = true) {
            contentDescription = listOfNotNull("Airi", dicho?.texto).joinToString(": "); onClick("Que cuente otra cosa") { tocar(); true }
        }.padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FiguraAiri(dicho?.gesto ?: AiriCasa.SALUDA, vez, 54.dp, 82.dp)
        dicho?.texto?.let { Globo(it, Modifier.weight(1f, fill = false)) }
    }
}

/** Un consejo de Airi en la ficha de cine, al final de los horarios. */
@Composable
internal fun AiriEnCine(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Se guarda: si la fila sale de la pantalla y vuelve, sigue diciendo lo mismo.
    var texto by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var preguntado by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!preguntado) { preguntado = true; texto = withContext(Dispatchers.IO) { AiriCasa.enCine(context) } } }
    texto?.let {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FiguraAiri(AiriCasa.SALUDA, 0, 46.dp, 70.dp)
            Globo(it)
        }
    }
}

/** Ajustes › Airi: cuánto habla y su look, para toda la app y el reproductor. */
@Composable
internal fun AiriPage() {
    val context: Context = LocalContext.current
    var modo by remember { mutableIntStateOf(AiriCasa.modo(context)) }
    var look by remember { mutableIntStateOf(AiriCasa.look(context)) }
    var vez by remember { mutableIntStateOf(0) }
    var frase by remember { mutableStateOf(AiriCasa.HOLA) }
    ColumnasAjustes {
        SettingBlock {
            if (modo == AiriCasa.SIN) Text("Airi descansa. En el video se sigue avisando si algo pasa, sin ella.", color = Pal.Muted, fontSize = Letra.Detalle)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FiguraAiri(if (vez == 0) AiriCasa.SALUDA else AiriCasa.SALTA, vez, 96.dp, 146.dp)
                Box(Modifier.weight(1f, fill = false).clip(Forma.Portada).background(Pal.CardStrong).padding(horizontal = 16.dp, vertical = 12.dp)) { Text(frase, fontSize = Letra.Texto) }
            }
        }
        Hairline()

        Rotulo("Cuánto habla")
        SettingBlock {
            PillChoice(listOf("Normal", "Callada", "Sin Airi"), modo) {
                AiriCasa.ponerModo(context, it); modo = it; vez++
                UltimaAiri.dicho = null
                frase = if (it == AiriCasa.NORMAL) AiriCasa.DE_NUEVO else AiriCasa.CALLADITA
            }
            Text(
                when (modo) {
                    AiriCasa.NORMAL -> "Te cuenta en Inicio qué salió y qué te toca, y te acompaña en el video"
                    AiriCasa.CALLADA -> "Está contigo, pero solo habla si la tocas o si pasa algo con el video"
                    else -> "No aparece en ninguna parte"
                },
                color = Pal.Muted, fontSize = Letra.Detalle,
            )
        }
        Hairline()

        if (modo != AiriCasa.SIN) {
            Rotulo("Su look")
            SettingBlock {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiriCasa.looks().forEach { l ->
                        Pill(AiriCasa.nombreLook(l), l == look, onClick = { AiriCasa.ponerLook(context, l); look = l; vez++; frase = AiriCasa.LOOK_NUEVO })
                    }
                }
                Text("«Según la fecha» se viste sola para Fiestas Patrias, Halloween y Navidad", color = Pal.Muted, fontSize = Letra.Detalle)
            }
        }
    }
}
