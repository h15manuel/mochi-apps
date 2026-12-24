package com.mochi.guide.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.guide.data.Store
import com.mochi.player.AiriCasa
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
internal fun Globo(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier.clip(Forma.Portada).background(Pal.CardStrong).border(1.dp, Pal.Linea, Forma.Portada).padding(horizontal = 16.dp, vertical = 12.dp), color = Pal.Text, fontSize = Letra.Detalle)
}

/** Lo que se emite hoy, todavía por salir, de lo que estás viendo. */
internal fun deHoy(store: Store, ahora: Long): List<AiriCasa.Hoy> {
    val hoy = LocalDate.now(CHILE)
    return store.productions.mapNotNull { p: Production ->
        val a = p.nextAiringAt ?: return@mapNotNull null
        val ep = p.nextEpisode ?: return@mapNotNull null
        val viendo = p.tracking?.status == Status.WATCHING || p.tracking?.status == Status.REWATCHING
        if (!viendo || a * 1000 < ahora || Instant.ofEpochSecond(a).atZone(CHILE).toLocalDate() != hoy) return@mapNotNull null
        AiriCasa.Hoy("p${p.id}", store.franchise(p.franchiseId)?.title ?: p.title, ep, timeLabel(a))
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
                AiriEventos.cambio++
                frase = if (it == AiriCasa.NORMAL) AiriCasa.DE_NUEVO else AiriCasa.CALLADITA
            }
            Text(
                when (modo) {
                    AiriCasa.NORMAL -> "Te acompaña en toda la app: mira lo que eliges, reacciona y te cuenta qué te toca, de vez en cuando"
                    AiriCasa.CALLADA -> "Está contigo y se mueve, pero solo habla si la tocas o si pasa algo con el video"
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
                        Pill(AiriCasa.nombreLook(l), l == look, onClick = { AiriCasa.ponerLook(context, l); AiriEventos.cambio++; look = l; vez++; frase = AiriCasa.LOOK_NUEVO })
                    }
                }
                Text("«Según la fecha» se viste sola para Fiestas Patrias, Halloween y Navidad", color = Pal.Muted, fontSize = Letra.Detalle)
            }
        }
    }
}
