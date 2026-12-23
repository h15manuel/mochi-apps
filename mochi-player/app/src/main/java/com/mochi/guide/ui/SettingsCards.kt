package com.mochi.guide.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// Ajustes al estilo de Mochi Music (tarjetas grandes con vista previa a la derecha), pero con el vidrio de Mochi Guide
// sobre el color del anime, como el resto de la app.

internal val CardShape = Forma.Tarjeta
private val InnerShape = Forma.Portada
private val InnerCard = Pal.CardStrong

/** Vidrio de la app: translúcido sobre el fondo teñido, con borde fino. */
internal fun Modifier.glass(shape: Shape = CardShape): Modifier = clip(shape).background(Pal.Card)

@Composable
internal fun Hairline() {
    Box(Modifier.layoutId("separador").fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp).height(1.dp).background(Pal.CardStrong))
}

/** Texto chiquito de ayuda debajo de una tarjeta («tocá para cambiarlo»). */
@Composable
internal fun Hint(text: String) {
    Text(text, color = Pal.Muted, fontSize = Letra.Detalle, lineHeight = 16.sp, modifier = Modifier.padding(start = 8.dp, top = 2.dp))
}

@Composable
internal fun MochiSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    // Con el control remoto se ve un aro alrededor del interruptor elegido.
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Switch(
        checked = checked, onCheckedChange = onChange, interactionSource = source,
        modifier = Modifier.focusRing(source, Forma.Completa),
        colors = SwitchDefaults.colors(
            checkedTrackColor = Pal.Vidrio, checkedThumbColor = Pal.Bg, checkedBorderColor = Color.Transparent,
            uncheckedTrackColor = Pal.Alta, uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Pal.Text,
        ),
    )
}

/**
 * Tarjeta grande: título arriba, valor enorme abajo y una vista previa a la derecha (como «Bordes de portada» o
 * «Estilos de reproductor» en Mochi Music). Con [checked] lleva interruptor arriba a la derecha.
 */
@Composable
internal fun PreviewCard(
    title: String,
    value: String,
    checked: Boolean? = null,
    onCheck: (Boolean) -> Unit = {},
    onClick: (() -> Unit)? = null,
    height: Dp = 200.dp,
    dim: Boolean = false,
    preview: @Composable BoxScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(height).glass().let { if (onClick != null) it.clickFoco(CardShape, onClick = onClick) else it },
    ) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 22.dp, top = 20.dp, bottom = 18.dp, end = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = Letra.Titulo, lineHeight = 22.sp)
            Spacer(Modifier.weight(1f))
            // Se achica sola (38 → 18 sp) en vez de partir una palabra («Activad / o» con la letra al 115 %).
            androidx.compose.foundation.text.BasicText(
                value, maxLines = if (' ' in value.trim()) 2 else 1,
                style = letra(fontWeight = FontWeight.Bold, lineHeight = 42.sp, color = if (dim) Pal.Muted else Pal.Text),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 38.sp),
            )
        }
        Box(Modifier.weight(0.85f).fillMaxHeight()) {
            Box(
                Modifier.fillMaxSize().padding(top = if (checked != null) 64.dp else 18.dp, end = 18.dp, bottom = 18.dp)
                    .clip(InnerShape).background(InnerCard),
                content = preview,
            )
            if (checked != null) Box(Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 14.dp)) { MochiSwitch(checked, onCheck) }
        }
    }
}

/** Deslizador en su propia tarjeta, con etiquetas chicas en los extremos («suave … intenso»). */
@Composable
internal fun SliderCard(
    title: String, valueText: String, value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>,
    startLabel: String, endLabel: String,
) {
    // Tele: aro de foco en la tarjeta cuando el deslizador tiene el foco (antes no se veía dónde estabas).
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(Modifier.fillMaxWidth().focusRing(source, CardShape).glass().padding(horizontal = 22.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, modifier = Modifier.weight(1f))
            Text(valueText, fontWeight = FontWeight.Bold, fontSize = Letra.Texto, color = Pal.Muted)
        }
        Slider(
            value = value, onValueChange = onChange, valueRange = range, interactionSource = source,
            modifier = Modifier.deslizadorConControl(value, range, onChange),
            colors = SliderDefaults.colors(
                thumbColor = Pal.Text, activeTrackColor = Pal.Text, inactiveTrackColor = Pal.Alta,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
            ),
        )
        Row {
            Text(startLabel, color = Pal.Muted, fontSize = Letra.Minimo, modifier = Modifier.weight(1f))
            Text(endLabel, color = Pal.Muted, fontSize = Letra.Minimo)
        }
    }
}

/** Sub-tarjeta oscura dentro de una tarjeta, con un interruptor («Desenfoque progresivo»). */
@Composable
private fun InnerToggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(InnerShape).background(InnerCard).clickFoco(InnerShape) { onChange(!checked) }
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, lineHeight = 18.sp, modifier = Modifier.weight(1f))
        MochiSwitch(checked, onChange)
    }
}

/** Dos o tres opciones en píldora (la elegida en blanco), como «Bajo / Alto» de Mochi Music. */
@Composable
internal fun PillChoice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(Pal.CardStrong).padding(4.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(CircleShape).background(if (on) elegidoFondo() else Color.Transparent)
                    .clickFoco(CircleShape) { onSelect(i) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text(o, color = if (on) elegidoTexto() else Pal.Text, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto) }
        }
    }
}

// ───────────────────────── Personalización ─────────────────────────

@Composable
internal fun PersonalizacionPage() {
    val prefs = LocalGraph.current.prefs
    val tint = LocalGraph.current.ui.homeTint?.let { Color(it) } ?: Pal.Sakura
    var editingName by remember { mutableStateOf(false) }

    ColumnasAjustes {
        // Saludo
        PreviewCard("¿Cómo te llamo?", prefs.userName.ifBlank { "Sin apodo" }, onClick = { editingName = true }, dim = prefs.userName.isBlank()) {
            Column(Modifier.align(Alignment.CenterStart).padding(14.dp)) {
                val hoy = remember {
                    java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", java.util.Locale.forLanguageTag("es-CL")))
                        .replaceFirstChar { it.uppercase() }
                }
                Text(hoy, color = Pal.Muted, fontSize = Letra.Minimo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "¡Hola, ${prefs.userName.ifBlank { "otaku" }}!", fontWeight = FontWeight.Bold, fontSize = Letra.Texto, lineHeight = 18.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text("¿Un capítulo más?", color = Pal.Muted, fontSize = Letra.Minimo)
            }
        }
        Hint(if (anchoTele()) "Aprieta OK para cambiar tu apodo del saludo de Inicio" else "Toca para cambiar tu apodo del saludo de Inicio")
        Hairline()

        // Explorar: lista o cuadrícula
        val vistas = if (anchoTele()) listOf("Lista", "Grandes", "Pequeñas") else listOf("Lista", "2 × 2", "3 × 3")
        val vista = prefs.explorarVista
        PreviewCard("Explorar", vistas[vista - 1], height = 150.dp) {
            Column(Modifier.align(Alignment.Center).width(if (vista == 1) 92.dp else 78.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(if (vista == 1) 3 else vista) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (vista == 1) {
                            Box(Modifier.size(width = 16.dp, height = 22.dp).clip(RoundedCornerShape(percent = 18)).background(tint.copy(alpha = 0.8f)))
                            Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(Color(0x99FFFFFF)))
                        } else repeat(vista) {
                            Box(Modifier.weight(1f).height(if (vista == 2) 44.dp else 28.dp).clip(RoundedCornerShape(percent = 18)).background(tint.copy(alpha = 0.8f)))
                        }
                    }
                }
            }
        }
        PillChoice(vistas, vista - 1) { prefs.updateExplorarVista(it + 1) }
        Hint("Cómo se ven los resultados y los estrenos en Explorar")
        Hairline()

        // Color del anime
        PreviewCard(
            "Color del anime", if (prefs.tintEnabled) "${(prefs.intensity * 100).toInt()} %" else "Apagado",
            checked = prefs.tintEnabled, onCheck = prefs::updateTint, dim = !prefs.tintEnabled,
        ) {
            val a = if (prefs.tintEnabled) (prefs.intensity * 1.3f).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(alpha = a), Color.Transparent))))
            MiniLines(Modifier.align(Alignment.BottomStart).padding(14.dp))
        }
        if (prefs.tintEnabled) {
            SliderCard(
                "Intensidad del color", "${(prefs.intensity * 100).toInt()} %", prefs.intensity, prefs::updateIntensity, 0.05f..0.7f,
                "suave", "intenso",
            )
            TonoCard()
        }
        Hairline()

        // Desenfoque
        Column(Modifier.fillMaxWidth().glass().padding(start = 22.dp, end = 14.dp, top = 12.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Desenfoque", fontWeight = FontWeight.SemiBold, fontSize = Letra.Titulo, modifier = Modifier.weight(1f))
                MochiSwitch(prefs.blurEnabled, prefs::updateBlur)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    InnerToggle("Desenfoque progresivo", prefs.blurProgressive && prefs.blurEnabled) { if (prefs.blurEnabled) prefs.updateBlurProgressive(it) }
                    Column(
                        Modifier.fillMaxWidth().clip(InnerShape).background(InnerCard).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Calidad", fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, lineHeight = 18.sp)
                        PillChoice(listOf("Bajo", "Alto"), if (prefs.blurHigh) 1 else 0) { prefs.updateBlurHigh(it == 1) }
                    }
                }
                Box(Modifier.weight(1f).height(176.dp).clip(InnerShape).background(InnerCard)) {
                    // Figuras de colores detrás del vidrio: con desenfoque se ven borrosas, sin él, nítidas.
                    val r = if (prefs.blurEnabled) (prefs.blurRadius / 2f).dp else 0.dp
                    Box(Modifier.padding(12.dp).fillMaxWidth().height(96.dp).clip(Forma.Chica).background(Pal.Alta)) {
                        Box(Modifier.fillMaxSize().blur(r)) {
                            Box(Modifier.offset(8.dp, 10.dp).size(44.dp).clip(CircleShape).background(tint))
                            Box(Modifier.align(Alignment.TopEnd).offset((-6).dp, 26.dp).size(38.dp).clip(CircleShape).background(Color(0xFFFFE3B3)))
                            Box(Modifier.align(Alignment.BottomCenter).offset(y = (-6).dp).size(width = 70.dp, height = 20.dp).clip(CircleShape).background(Color(0xFFE6A6D8)))
                        }
                        if (prefs.blurEnabled && prefs.blurProgressive) {
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x66000000)))))
                        }
                    }
                    MiniLines(Modifier.align(Alignment.BottomStart).padding(14.dp))
                }
            }
        }
        if (prefs.blurEnabled) {
            SliderCard(
                "Intensidad del desenfoque", "${prefs.blurRadius.toInt()}px", prefs.blurRadius,
                { prefs.updateBlurRadius(it.toInt().toFloat()) }, 4f..40f, "4px", "40px",
            )
        }
        Hairline()

        // Animaciones
        val anim = !prefs.reduceMotion
        PreviewCard(
            "Animaciones", if (anim) "${"%.1f".format(prefs.animSpeed).replace('.', ',')}×" else "Quietas",
            checked = anim, onCheck = { prefs.updateReduceMotion(!it) }, dim = !anim,
        ) { BouncingDot(anim, prefs.animSpeed) }
        if (anim) {
            SliderCard(
                "Velocidad de animación", "${"%.1f".format(prefs.animSpeed).replace('.', ',')}×", prefs.animSpeed,
                { prefs.updateAnimSpeed((it * 10).toInt() / 10f) }, 0.5f..2f, "más lento", "más rápido",
            )
        }
        Hint("Muelles, carrusel animado y cambios de color")
    }

    if (editingName) {
        var text by remember { mutableStateOf(prefs.userName) }
        Hoja(
            escribe = true, onDismissRequest = { editingName = false },
            title = { Text("¿Cómo te llamo?", fontWeight = FontWeight.Bold) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = text, onValueChange = { text = it.take(24) }, singleLine = true,
                    placeholder = { Text("Por ejemplo: Nacho") }, keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().tecladoConOk(), colors = coloresCampo(), shape = Forma.Portada
                )
            },
            confirmButton = {
                BotonTexto(onClick = { prefs.updateUserName(text.trim()); editingName = false }) { Text("Guardar") }
            },
            dismissButton = { BotonTexto(onClick = { editingName = false }) { Text("Cancelar") } },
        )
    }
}

/**
 * Tono del fondo: el del anime (como siempre), dinámico (va pasando por los colores de las portadas de lo que estás
 * viendo) o uno fijo elegido de la paleta. En la ficha de una serie manda siempre su color.
 */
@Composable
private fun TonoCard() {
    val g = LocalGraph.current
    val prefs = g.prefs
    val modos = listOf("Del anime", "Dinámico", "Fijo")
    val colores = g.store.coloresViendo()
    PreviewCard("Tono del fondo", modos[prefs.tonoModo.coerceIn(0, 2)], height = 150.dp) {
        // Vista previa: las bolitas de color que va a usar.
        val muestra = when (prefs.tonoModo) {
            1 -> colores.ifEmpty { listOf(0xFFF7CFE0.toInt()) }
            2 -> listOf(prefs.tonoFijo)
            else -> listOfNotNull(g.ui.homeTint ?: colores.firstOrNull())
        }
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            muestra.forEach { c -> Box(Modifier.size(24.dp).clip(CircleShape).background(Color(c)).border(1.dp, Pal.Linea, CircleShape)) }
        }
    }
    PillChoice(modos, prefs.tonoModo.coerceIn(0, 2), prefs::updateTonoModo)
    when (prefs.tonoModo) {
        1 -> {
            val pasos = listOf(1, 5, 10, 20)
            PillChoice(pasos.map { "$it min" }, pasos.indexOf(prefs.tonoCada).coerceAtLeast(0)) { prefs.updateTonoCada(pasos[it]) }
            Hint("Va pasando por los colores de las portadas de lo que estás viendo")
        }
        2 -> {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TONOS_FIJOS.forEach { (c, nombre) ->
                    val elegido = prefs.tonoFijo == c
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                            .border(if (elegido) 3.dp else 1.dp, if (elegido) Color.White else Pal.Linea, CircleShape)
                            .clickFoco(CircleShape) { prefs.updateTonoFijo(c) }
                            .semantics { contentDescription = nombre },
                    )
                }
            }
            Hint(TONOS_FIJOS.firstOrNull { it.first == prefs.tonoFijo }?.second?.let { "Tono $it" } ?: "Elige un tono")
        }
        else -> Hint("El color de la portada del anime que estás mirando, como siempre")
    }
}

/** Renglones de mentira, para que la vista previa parezca una pantalla. */
@Composable
private fun MiniLines(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.width(64.dp).height(6.dp).clip(CircleShape).background(Color(0xCCFFFFFF)))
        Box(Modifier.width(40.dp).height(6.dp).clip(CircleShape).background(Color(0x66FFFFFF)))
    }
}

/** Bolita que rebota a la velocidad elegida (quieta si las animaciones están apagadas). */
@Composable
private fun BoxScope.BouncingDot(on: Boolean, speed: Float) {
    val t = rememberInfiniteTransition(label = "bolita")
    // El valor se lee solo al dibujar (graphicsLayer): la bolita se mueve sin rearmar la pantalla en cada cuadro.
    // Antes Ajustes iba a ~13 cuadros por segundo en la TV-Box y el control respondía tarde.
    val p = t.animateFloat(
        0f, 1f, infiniteRepeatable(tween((900 / speed.coerceAtLeast(0.3f)).toInt(), easing = LinearEasing), RepeatMode.Reverse),
        label = "p",
    )
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).width(70.dp).height(4.dp).clip(CircleShape).background(Pal.Alta))
    Box(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp)
            .graphicsLayer {
                val v = p.value
                val y = if (on) (1f - 4f * (v - 0.5f) * (v - 0.5f)) else 0f // parábola: sube y baja
                translationY = -70.dp.toPx() * y
            }
            .size(26.dp).clip(CircleShape).background(Pal.Vidrio),
    )
}

// ───────────────────────── Botones de la ficha ─────────────────────────

private val MARCAS = mapOf(
    "crunchyroll" to Color(0xFFF47521), "netflix" to Color(0xFFE50914), "disney" to Color(0xFF113CCF),
    "prime" to Color(0xFF00A8E1), "max" to Color(0xFF2F5BFF), "paramount" to Color(0xFF0064FF),
    "apple" to Color(0xFFB8BEC4), "pluto" to Color(0xFFFFE400),
)

@Composable
internal fun BotonesPage() {
    val prefs = LocalGraph.current.prefs
    ColumnasAjustes {
        PreviewCard(
            "TMPlayer", if (prefs.showTmPlayer) "Visible" else "Escondido",
            checked = prefs.showTmPlayer, onCheck = prefs::updateShowTmPlayer, dim = !prefs.showTmPlayer, height = 180.dp,
        ) {
            Row(
                Modifier.align(Alignment.Center).clip(CircleShape).background(if (prefs.showTmPlayer) Pal.Text else Pal.Alta)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("TMPlayer", color = if (prefs.showTmPlayer) Pal.Bg else Pal.Muted, fontWeight = FontWeight.Bold, fontSize = Letra.Detalle)
            }
        }
        Hint(if (anchoTele()) "Copia el título y abre TMPlayer en su buscador para que lo pegues" else "Copia el título y abre TMPlayer en su buscador: mantén apretado y toca Pegar")
        Hairline()
        Text("Servicios", fontWeight = FontWeight.Bold, fontSize = Letra.Seccion, modifier = Modifier.padding(start = 6.dp))
        com.mochi.guide.domain.Servicios.TODOS.chunked(2).forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                fila.forEach { s ->
                    val on = s.id !in prefs.hiddenServices
                    val color = MARCAS[s.id] ?: Pal.Sakura
                    Column(
                        Modifier.weight(1f).height(132.dp).glass().clickFoco(CardShape) { prefs.setServiceShown(s.id, !on) }
                            .background(Brush.verticalGradient(listOf(color.copy(alpha = if (on) 0.28f else 0.06f), Color.Transparent)))
                            .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(if (on) color else Color(0x55FFFFFF)))
                            Spacer(Modifier.weight(1f))
                            MochiSwitch(on) { prefs.setServiceShown(s.id, it) }
                        }
                        Spacer(Modifier.weight(1f))
                        androidx.compose.foundation.text.BasicText(
                            s.nombre, maxLines = 1,
                            style = letra(color = if (on) Pal.Text else Pal.Muted, fontWeight = FontWeight.Bold),
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp),
                        )
                    }
                }
                if (fila.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Hint("Aparece en la ficha solo si el anime está en ese servicio en Chile")
    }
}

// ───────────────────────── Avisos ─────────────────────────

@Composable
internal fun AvisosPage() {
    val prefs = LocalGraph.current.prefs
    val context = LocalContext.current
    ColumnasAjustes {
        PreviewCard(
            "Episodios nuevos", if (prefs.notifyEpisodes) "Activado" else "Apagado",
            checked = prefs.notifyEpisodes, onCheck = prefs::updateNotifyEpisodes, dim = !prefs.notifyEpisodes,
        ) { MiniAviso("¡Salió el ep. 10!", "La Boticaria", prefs.notifyEpisodes) }
        Hint("Cuando sale un capítulo de algo que tienes en «Viendo»")
        PreviewCard(
            "Estrenos de la semana", if (prefs.notifyPremieres) "Activado" else "Apagado",
            checked = prefs.notifyPremieres, onCheck = prefs::updateNotifyPremieres, dim = !prefs.notifyPremieres,
        ) { MiniAviso("Estrenos", "5 animes nuevos", prefs.notifyPremieres) }
        Hint("Una vez por semana, los animes nuevos que empiezan esos días")
        Hairline()
        val canNotify = com.mochi.guide.notif.Avisos.canNotify(context)
        if (!canNotify) Text(
            "Los avisos están bloqueados para Mochi Play: actívalos en Ajustes de Android → Apps → Mochi Play → Notificaciones.",
            color = Pal.Peligro, fontSize = Letra.Detalle, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 8.dp),
        )
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).glass().clickFoco(CardShape) {
                val g = com.mochi.guide.data.AppGraph.get(context)
                val p = g.store.continueWatching()
                val f = p?.let { g.store.franchise(it.franchiseId) }
                com.mochi.guide.notif.Avisos.episode(
                    context, f?.id ?: 0, p?.id ?: 0, f?.title ?: "tu anime", p?.title ?: "Así se ve un aviso",
                    (p?.tracking?.episode ?: 0) + 1,
                )
                if (!canNotify) toast(context, "Activa los avisos en Android primero")
            }.padding(horizontal = 22.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Probar aviso", fontWeight = FontWeight.SemiBold, fontSize = Letra.Titulo, modifier = Modifier.weight(1f))
            androidx.compose.material3.Icon(AppIcons.Campana, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun BoxScope.MiniAviso(title: String, body: String, on: Boolean) {
    Row(
        Modifier.align(Alignment.Center).padding(10.dp).fillMaxWidth().clip(Forma.Portada)
            .background(if (on) Pal.Alta else Pal.CardStrong).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Puntito chico y texto en hasta dos renglones: con letra grande ya no queda «¡Ep. …» / «La».
        Box(Modifier.size(14.dp).clip(CircleShape).background(if (on) Pal.Sakura else Pal.Alta))
        Column {
            Text(title, fontSize = Letra.Minimo, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 13.sp, color = if (on) Pal.Text else Pal.Muted)
            Text(body, fontSize = Letra.Minimo, color = Pal.Muted, maxLines = 2, lineHeight = 12.sp)
        }
    }
}

// ───────────────────────── Espacio ─────────────────────────

/**
 * Cuánto ocupa Mochi Guide en este aparato (portadas y logos guardados + cachés) y «Liberar espacio»: borra las cachés
 * (miniaturas de episodios y panorámicas, que se vuelven a bajar si hacen falta) y achica las imágenes viejas.
 * Nunca toca tu seguimiento ni tus portadas elegidas a mano.
 */
@Composable
internal fun EspacioCard() {
    val g = LocalGraph.current
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var usado by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    // 6.0: también la caché de videos del reproductor; este es el único botón que la borra a mano.
    var videos by remember { mutableStateOf<Long?>(null) }
    val leerVideos: suspend () -> Long = {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.mochi.player.Motor.cacheVideos(context) }.getOrDefault(0L) }
    }
    LaunchedEffect(Unit) { usado = g.covers.espacio(); videos = leerVideos() }
    val mb = { b: Long -> if (b < 1024 * 1024) "${b / 1024} KB" else "${b / (1024 * 1024)} MB" }
    val total = usado?.let { it.first + it.second + (videos ?: 0L) }
    PreviewCard("Espacio", total?.let { mb(it) } ?: "…", height = 150.dp) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.material3.Icon(AppIcons.Guardado, contentDescription = null, modifier = Modifier.size(34.dp))
            usado?.let { (img, cache) -> Text("Imágenes ${mb(img)} · caché ${mb(cache)} · videos ${videos?.let(mb) ?: "…"}", color = Pal.Muted, fontSize = Letra.Minimo) }
        }
    }
    NubeBoton("Liberar espacio", AppIcons.Limpiar, Modifier.fillMaxWidth()) {
        scope.launch {
            val antes = total ?: 0L
            g.covers.liberar()
            runCatching { g.sync.recortarPortadas() }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.mochi.player.Motor.borrarCacheVideos(context) } }
            kotlinx.coroutines.delay(700) // la caché de videos se borra aparte; un momento para leer lo que quedó
            usado = g.covers.espacio()
            videos = leerVideos()
            val ahora = (usado?.let { it.first + it.second } ?: 0L) + (videos ?: 0L)
            toast(context, if (antes > ahora) "¡Listo! Liberé ${mb(antes - ahora)}" else "Ya estaba todo ordenadito")
        }
    }
    Hint("Portadas y logos se guardan livianos. Las cachés y los videos guardados se vuelven a bajar solos si hacen falta.")
}

// ───────────────────────── Respaldo: copia en Google Drive ─────────────────────────

/**
 * Copia automática en Google Drive: elegís una vez dónde guardarla (en el selector, tocá ☰ y elegí Drive) y se
 * actualiza sola. Para un teléfono nuevo: «Usar una copia que ya está en Drive» la importa (combinando) y sigue con ella.
 */
@Composable
internal fun NubeCard() {
    val g = LocalGraph.current
    val prefs = g.prefs
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<String?>(null) }

    fun trabajar(msg: String, block: suspend () -> Unit) {
        scope.launch {
            busy = msg
            try { block() } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                toast(context, prefs.cloudError ?: "No pude: ${e.message ?: "error"}")
            } finally { busy = null }
        }
    }
    val crear = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) trabajar("Guardando la primera copia…") {
            com.mochi.guide.data.CopiaNube.elegir(context, uri)
            com.mochi.guide.data.CopiaNube.subir(context, forzar = true)
            toast(context, "¡Listo! Tu copia queda en Drive y se actualiza sola")
        }
    }
    val existente = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) trabajar("Leyendo la copia de Drive…") {
            // Primero se importa (combina sin pisar) y recién después se elige como destino, para no taparla.
            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            }
            // Se importa en segundo plano; mientras dure, la copia automática no sube nada (no tapa la de Drive).
            report = com.mochi.guide.data.Importar.mensajeInicio(com.mochi.guide.data.Importar.empezar(context, bytes))
            com.mochi.guide.data.CopiaNube.elegir(context, uri)
        }
    }

    val on = prefs.cloudUri != null
    val estado = when {
        !on -> "Apagada"
        prefs.cloudError != null -> "Con error"
        prefs.cloudAt == 0L -> "Pendiente"
        else -> ago(prefs.cloudAt).replaceFirstChar { it.uppercase() }
    }
    PreviewCard(
        "Copia en Google Drive", estado, checked = on,
        onCheck = { if (it) abrirSelector(context) { crear.launch("MochiGuide-copia.json") } else com.mochi.guide.data.CopiaNube.quitar(context) },
        dim = !on, height = 190.dp,
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.material3.Icon(AppIcons.Nube, contentDescription = null, tint = if (on) Pal.Text else Pal.Muted, modifier = Modifier.size(40.dp))
            Text(
                if (!on) "sin copia" else if (prefs.cloudError != null) "revisa abajo" else "al día",
                color = Pal.Muted, fontSize = Letra.Minimo,
            )
        }
    }
    prefs.cloudError?.let {
        Text(it, color = Pal.Peligro, fontSize = Letra.Detalle, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 8.dp))
    }
    Hint(
        if (on) "Se actualiza sola una vez al día y un minuto después de que sales de la app (solo si cambió algo). Nunca lleva tus claves."
        else if (anchoTele()) "Actívala y elige dónde guardarla en Drive. Si este aparato no tiene selector de archivos, actívala desde el teléfono. Nunca lleva tus claves."
        else "Actívala y elige dónde guardarla: en el selector abre el menú (las tres rayas), elige Drive y una carpeta. Nunca lleva tus claves.",
    )
    if (on) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NubeBoton("Copiar ahora", AppIcons.Nube, Modifier.weight(1f)) {
                trabajar("Copiando…") { com.mochi.guide.data.CopiaNube.subir(context, forzar = true); toast(context, "Copia actualizada") }
            }
            NubeBoton("Restaurar", AppIcons.Bajar, Modifier.weight(1f)) {
                trabajar("Leyendo la copia de Drive…") {
                    val bytes = com.mochi.guide.data.CopiaNube.leer(context) ?: error("no encontré el archivo")
                    report = com.mochi.guide.data.Importar.mensajeInicio(com.mochi.guide.data.Importar.empezar(context, bytes))
                }
            }
        }
    } else {
        NubeBoton("Usar una copia que ya está en Drive", AppIcons.Carpeta, Modifier.fillMaxWidth()) { abrirSelector(context) { existente.launch(arrayOf("application/json", "*/*")) } }
    }
    busy?.let {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 8.dp)) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(it, fontSize = Letra.Detalle, color = Pal.Muted)
        }
    }
    // Acá solo el avance mientras restaura (el resumen de la última importación ya está abajo, en Respaldo).
    AvanceImportacion(soloEnCurso = true)
    report?.let { r ->
        Hoja(
            onDismissRequest = { report = null },
            title = { Text(if (r.startsWith("Empecé")) "Restaurando en segundo plano" else "Restaurar", fontWeight = FontWeight.Bold) },
            text = { Text(r, fontSize = Letra.Texto, lineHeight = 20.sp) },
            confirmButton = { BotonTexto(onClick = { report = null }) { Text("¡Genial!") } },
        )
    }
}

@Composable
private fun NubeBoton(text: String, icono: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 56.dp).glass(Forma.Tarjeta).clickFoco(Forma.Tarjeta, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Con letra grande se achica sola en vez de partirse en dos renglones.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.Icon(icono, contentDescription = null, modifier = Modifier.size(18.dp))
            androidx.compose.foundation.text.BasicText(
            text, maxLines = 1,
            style = letra(color = Pal.Text, fontWeight = FontWeight.SemiBold),
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp),
        )
        }
    }
}

/**
 * Ajustes en columnas en la tele (en el teléfono, una columna como siempre). Con [porSecciones] las tarjetas se juntan
 * en secciones separadas por [Hairline] y cada sección va entera a la columna más corta; si no, cada tarjeta es una
 * celda y las filas quedan parejas.
 */
@Composable
internal fun ColumnasAjustes(columnas: Int = 2, porSecciones: Boolean = true, content: @Composable () -> Unit) {
    if (!anchoTele()) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }; return }
    androidx.compose.ui.layout.Layout(content) { medibles, restr ->
        val gap = 16.dp.roundToPx()
        val ancho = restr.maxWidth
        val col = (ancho - gap * (columnas - 1)) / columnas
        val c = androidx.compose.ui.unit.Constraints(minWidth = col, maxWidth = col)
        // Sin separadores en la tele: las columnas ya separan.
        val piezas: List<Pair<Boolean, androidx.compose.ui.layout.Measurable>> = medibles.map { m -> Pair(m.layoutId == "separador", m) }
        val placeables: List<androidx.compose.ui.layout.Placeable?> = piezas.map { pieza -> if (pieza.first) null else pieza.second.measure(c) }
        val entre = 12.dp.roundToPx()
        val posiciones = arrayOfNulls<androidx.compose.ui.unit.IntOffset>(placeables.size)
        var alto: Int
        if (porSecciones) {
            val secciones = mutableListOf(mutableListOf<Int>())
            piezas.forEachIndexed { i, pieza ->
                if (pieza.first) {
                    if (secciones.last().isNotEmpty()) secciones.add(mutableListOf())
                } else {
                    secciones.last().add(i)
                }
            }
            val altos = IntArray(columnas)
            secciones.filter { it.isNotEmpty() }.forEach { s ->
                val k = altos.indices.minByOrNull { altos[it] }!!
                var y = if (altos[k] == 0) 0 else altos[k] + gap
                s.forEach { i ->
                    posiciones[i] = androidx.compose.ui.unit.IntOffset(k * (col + gap), y)
                    y += placeables[i]!!.height + entre
                }
                altos[k] = y - entre
            }
            alto = altos.maxOrNull() ?: 0
        } else {
            val celdas = placeables.indices.filter { placeables[it] != null }
            var y = 0
            celdas.chunked(columnas).forEach { fila ->
                fila.forEachIndexed { j, i -> posiciones[i] = androidx.compose.ui.unit.IntOffset(j * (col + gap), y) }
                y += (fila.map { i -> placeables[i]!!.height }.maxOrNull() ?: 0) + entre
            }
            alto = (y - entre).coerceAtLeast(0)
        }
        layout(ancho, alto) {
            placeables.forEachIndexed { i, p -> if (p != null) posiciones[i]?.let { p.place(it) } }
        }
    }
}
