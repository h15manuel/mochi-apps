package com.mochi.diseno

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Una pantalla de ejemplo con todas las piezas. Es el punto de partida de una app nueva: se copia, se cambian los datos y
 * se borra lo que sobre. En la actividad: `setContent { Muestra() }`, con `enableEdgeToEdge()`.
 * En la tele, además: `override fun dispatchKeyEvent(e) { if (e.action == ACTION_DOWN) TeclaTele.registrar(e.keyCode); … }`.
 */
@Composable
fun Muestra() = MochiTema {
    val context = LocalContext.current
    val tele = anchoTele()
    val margen = if (tele) 40.dp else 20.dp
    var seccion by remember { mutableIntStateOf(0) }
    var filtro by remember { mutableIntStateOf(0) }
    var avisos by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var borrar by remember { mutableStateOf(false) }
    val tarjetas = remember { listOf("Uno", "Dos", "Tres", "Cuatro", "Cinco", "Seis") }
    // El color sale de la imagen principal de la pantalla, siempre limpio.
    AnimeBackground(tint = Color(tonoLimpio(0xFFB0305A.toInt())), intensity = 0.7f, reduceMotion = LocalMotion.current.reduce) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(top = 16.dp, bottom = 130.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item {
                Row(Modifier.padding(horizontal = margen), verticalAlignment = Alignment.CenterVertically) {
                    Text("Mi app", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    RoundIconButton(AppIcons.Settings, "Ajustes", onClick = {}, background = Pal.CardStrong)
                }
            }
            item {
                PillRow(padding = PaddingValues(horizontal = margen)) {
                    listOf("Todo", "Nuevos", "Favoritos").forEachIndexed { i, t -> Pill(t, filtro == i, onClick = { filtro = i }) }
                }
            }
            item { SectionTitle("Una fila de tarjetas", Modifier.padding(horizontal = margen), action = "Ver todo ›", onAction = {}) }
            item {
                val memoria = rememberMemoriaFila()
                LazyRow(
                    Modifier.entraDondeEstaba(memoria, tarjetas.first()).quedaEnLaFila(),
                    contentPadding = PaddingValues(horizontal = margen, vertical = if (tele) 10.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(tarjetas, key = { it }) { t -> Box(Modifier.enFila(memoria, t).appear(tarjetas.indexOf(t))) { Tarjeta(t) { menu = true } } }
                }
            }
            item {
                GlassCard(Modifier.padding(horizontal = margen).fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Una tarjeta", style = MaterialTheme.typography.titleMedium)
                        Text("Dice qué pasa en una frase corta.", color = Pal.Muted, fontSize = Letra.Detalle)
                        ProgressLine(0.4f)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton("Seguir", AppIcons.Play, onClick = { toast(context, "Listo") })
                            GhostButton("Más", null, onClick = { menu = true })
                        }
                    }
                }
            }
            item {
                GlassCard(Modifier.padding(horizontal = margen).fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) { ToggleRow("Avisarme", "Solo cuando haya algo nuevo", avisos) { avisos = it } }
                }
            }
            item { Siluetas("Cargando", Modifier.padding(horizontal = margen), filas = 2) }
            item { EmptyNote("Todavía no hay nada", "Aquí va a aparecer lo que guardes.", Modifier.padding(horizontal = margen)) }
        }
        if (!tele) BarraAbajo(
            listOf(Seccion("Inicio", AppIcons.Home), Seccion("Buscar", AppIcons.Search), Seccion("Biblioteca", AppIcons.Library)),
            seccion, { seccion = it }, Modifier.align(Alignment.BottomCenter),
        )
        AvisoCorto(Modifier.align(Alignment.TopCenter))
    }
    if (menu) HojaMenu(
        "Uno",
        listOf(
            Accion("Abrir", AppIcons.Play) { menu = false },
            Accion("Favorito", AppIcons.Estrella) { menu = false; toast(context, "En favoritos") },
            Accion("Borrar", AppIcons.Borrar, peligro = true) { menu = false; borrar = true },
        ),
        onCerrar = { menu = false },
    )
    if (borrar) HojaConfirmar("¿Borrar «Uno»?", "No se puede recuperar.", "Borrar", onCerrar = { borrar = false }) { borrar = false }
}

/** Una tarjeta con imagen: aquí un bloque gris; en una app, la imagen recortada con la misma forma. */
@Composable
private fun Tarjeta(nombre: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(Modifier.width(126.dp).tarjetaClic(source, Forma.Portada, onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(172.dp).anilloPortada(source, Forma.Portada).clip(Forma.Portada).background(Pal.CardStrong))
        Text(nombre, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("Detalle", color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1)
    }
}
