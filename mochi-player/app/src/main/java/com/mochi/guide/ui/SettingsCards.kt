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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// Las páginas de Ajustes: bloques grises con filas parejas, y una vista previa solo donde ayuda a elegir.

internal val CardShape = Forma.Tarjeta
private val InnerShape = Forma.Portada
private val InnerCard = Pal.CardStrong

/** La superficie gris de la app. */
internal fun Modifier.glass(shape: Shape = CardShape): Modifier = clip(shape).background(Pal.Card)

/** Separa secciones: aire en el teléfono; en la tele marca dónde puede empezar otra columna. */
@Composable
internal fun Hairline() {
    Box(Modifier.layoutId("separador").fillMaxWidth().height(2.dp))
}

/** Texto chico de ayuda debajo de un bloque. */
@Composable
internal fun Hint(text: String) {
    Text(text, color = Pal.Muted, fontSize = Letra.Detalle, modifier = Modifier.padding(start = 8.dp, top = 2.dp))
}

@Composable
internal fun MochiSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?) {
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

/** Deslizador con su nombre, su valor y los extremos («suave … intenso»). Va dentro de un bloque. */
@Composable
private fun FilaDeslizador(
    title: String, valueText: String, value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>,
    startLabel: String, endLabel: String,
) {
    // Tele: aro de foco en la fila cuando el deslizador tiene el foco (antes no se veía dónde estabas).
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(Modifier.fillMaxWidth().focusRing(source, Forma.Chica)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, modifier = Modifier.weight(1f))
            Text(valueText, fontSize = Letra.Detalle, color = Pal.Muted)
        }
        Deslizador(value, onChange, range, Modifier.deslizadorConControl(value, range, onChange), source = source)
        Row {
            Text(startLabel, color = Pal.Muted, fontSize = Letra.Minimo, modifier = Modifier.weight(1f))
            Text(endLabel, color = Pal.Muted, fontSize = Letra.Minimo)
        }
    }
}

/** Nombre de una opción que se elige con píldoras o colores justo debajo. */
@Composable
internal fun Opcion(texto: String) { Text(texto, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto) }

/** El recuadro donde se ve cómo queda lo elegido. */
@Composable
private fun Muestra(alto: Dp, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(alto).clip(InnerShape).background(InnerCard), content = content)
}

/** Una línea que se achica sola si no entra (letra o pantalla agrandadas), en vez de cortarse. */
@Composable
internal fun TextoQueCabe(texto: String, color: Color, maximo: androidx.compose.ui.unit.TextUnit = Letra.Texto) =
    androidx.compose.foundation.text.BasicText(
        texto, Modifier.padding(horizontal = 6.dp), maxLines = 1, style = letra(color = color, fontWeight = FontWeight.SemiBold),
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = Letra.Minimo * 0.8f, maxFontSize = maximo),
    )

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
            ) { TextoQueCabe(o, if (on) elegidoTexto() else Pal.Text) }
        }
    }
}

// ───────────────────────── Personalización ─────────────────────────

@Composable
internal fun PersonalizacionPage() {
    val prefs = LocalGraph.current.prefs
    // El mismo tono que va a usar el fondo: el de lo que estás viendo, o el que elegiste.
    val viendo = LocalGraph.current.store.coloresViendo()
    val tint = Color(when (prefs.tonoModo) {
        2 -> prefs.tonoFijo
        1 -> tonoDinamico(true, viendo, prefs.tonoCada) ?: TONOS_FIJOS[0].first
        else -> viendo.firstOrNull() ?: TONOS_FIJOS[0].first
    })
    var editingName by remember { mutableStateOf(false) }

    ColumnasAjustes {
        Rotulo("Inicio y Explorar")
        SettingBlock {
            FilaValor("¿Cómo te llamo?", "El apodo del saludo de Inicio", prefs.userName.ifBlank { "Sin apodo" }) { editingName = true }
            Divider()
            val vistas = if (anchoTele()) listOf("Lista", "Grandes", "Pequeñas") else listOf("Lista", "2 × 2", "3 × 3")
            Opcion("Cómo se ve Explorar")
            PillChoice(vistas, prefs.explorarVista - 1) { prefs.updateExplorarVista(it + 1) }
        }
        Hairline()

        Rotulo("Color")
        SettingBlock {
            ToggleRow("Color del anime", "Tiñe la parte de arriba y baja hasta el negro", prefs.tintEnabled, onChange = prefs::updateTint)
            Expand(prefs.tintEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Muestra(84.dp) {
                        val c = Color(tonoLimpio(tint.toArgb(), elegido = prefs.tonoModo == 2))
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.copy(alpha = (prefs.intensity * 1.4f).coerceIn(0f, 1f)), Color.Transparent))))
                        MiniLines(Modifier.align(Alignment.BottomStart).padding(14.dp))
                    }
                    FilaDeslizador(
                        "Intensidad", "${(prefs.intensity * 100).toInt()} %", prefs.intensity, prefs::updateIntensity, 0.05f..0.7f,
                        "suave", "intenso",
                    )
                    Divider()
                    Tono()
                }
            }
        }
        Hairline()

        Rotulo("Desenfoque")
        SettingBlock {
            ToggleRow("Desenfoque", "En la imagen de Inicio y de las fichas", prefs.blurEnabled, onChange = prefs::updateBlur)
            Expand(prefs.blurEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Muestra(84.dp) {
                        // Figuras detrás del vidrio: con más desenfoque se ven más borrosas.
                        val otros = TONOS_FIJOS
                        Box(Modifier.fillMaxSize().blur((prefs.effectiveBlur / 2f).dp)) {
                            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(44.dp).clip(CircleShape).background(tint))
                                Box(Modifier.size(width = 70.dp, height = 24.dp).clip(CircleShape).background(Color(otros[1].first)))
                                Box(Modifier.size(38.dp).clip(CircleShape).background(Color(otros[5].first)))
                            }
                        }
                        if (prefs.blurProgressive) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Pal.SobreImagen))))
                    }
                    FilaDeslizador(
                        "Intensidad", "${prefs.blurRadius.toInt()}", prefs.blurRadius,
                        { prefs.updateBlurRadius(it.toInt().toFloat()) }, 4f..40f, "suave", "intenso",
                    )
                    Divider()
                    ToggleRow("Progresivo", "Aparece de a poco hacia abajo", prefs.blurProgressive, onChange = prefs::updateBlurProgressive)
                    Divider()
                    Opcion("Calidad")
                    PillChoice(listOf("Bajo", "Alto"), if (prefs.blurHigh) 1 else 0) { prefs.updateBlurHigh(it == 1) }
                }
            }
        }
        Hairline()

        Rotulo("Movimiento")
        val anim = !prefs.reduceMotion
        val veces = "${"%.1f".format(prefs.animSpeed).replace('.', ',')}×"
        SettingBlock {
            ToggleRow("Animaciones", "Carrusel, transiciones y cambios de color", anim) { prefs.updateReduceMotion(!it) }
            Expand(anim) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Muestra(84.dp) { BouncingDot(anim, prefs.animSpeed) }
                    FilaDeslizador(
                        "Velocidad", veces, prefs.animSpeed,
                        { prefs.updateAnimSpeed((it * 10).toInt() / 10f) }, 0.5f..2f, "más lento", "más rápido",
                    )
                }
            }
        }
    }

    if (editingName) {
        var text by remember { mutableStateOf(prefs.userName) }
        Hoja(
            escribe = true, onDismissRequest = { editingName = false },
            title = { Text("¿Cómo te llamo?", fontWeight = FontWeight.Bold) },
            text = {
                androidx.compose.material3.TextField(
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
private fun Tono() {
    val g = LocalGraph.current
    val prefs = g.prefs
    val modos = listOf("Del anime", "Dinámico", "Fijo")
    val colores = g.store.coloresViendo()
    val modo = prefs.tonoModo.coerceIn(0, 2)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Tono del fondo", fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, modifier = Modifier.weight(1f))
        // Las bolitas de color que va a usar.
        val muestra = when (modo) {
            1 -> tonosDinamicos(colores.ifEmpty { listOf(TONOS_FIJOS[0].first) })
            2 -> listOf(prefs.tonoFijo)
            else -> colores.take(1)
        }
        muestra.forEach { c -> Box(Modifier.size(16.dp).clip(CircleShape).background(Color(tonoLimpio(c, elegido = modo == 2))).border(1.dp, Pal.Linea, CircleShape)) }
    }
    PillChoice(modos, modo, prefs::updateTonoModo)
    when (modo) {
        1 -> {
            val pasos = listOf(1, 5, 10, 20)
            Opcion("Cambia cada")
            PillChoice(pasos.map { "$it min" }, pasos.indexOf(prefs.tonoCada).coerceAtLeast(0)) { prefs.updateTonoCada(pasos[it]) }
            Ayuda(if (tonosDinamicos(colores).size > 1) "Va pasando por los colores de las portadas de lo que estás viendo" else "Con una sola serie en «Viendo» hay un solo color: cambia cuando sigas otra")
        }
        2 -> {
            // Dos filas de cuatro: cada color se puede tocar sin apuntar.
            TONOS_FIJOS.chunked(4).forEach { fila ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    fila.forEach { (c, nombre) ->
                        val elegido = prefs.tonoFijo == c
                        Box(
                            Modifier.size(48.dp).clickFoco(CircleShape) { prefs.updateTonoFijo(c) }
                                .semantics { contentDescription = nombre; selected = elegido },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (elegido) Box(Modifier.size(42.dp).border(2.dp, Pal.Text, CircleShape))
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c)))
                        }
                    }
                }
            }
            Ayuda(TONOS_FIJOS.firstOrNull { it.first == prefs.tonoFijo }?.second?.let { "Tono $it" } ?: "Elige un tono")
        }
        else -> Ayuda("El color de la portada del anime que estás mirando")
    }
}

/** Ayuda dentro de un bloque (sin el margen de [Hint], que va por fuera). */
@Composable
private fun Ayuda(texto: String) { Text(texto, color = Pal.Muted, fontSize = Letra.Detalle) }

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
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).width(70.dp).height(4.dp).clip(CircleShape).background(Pal.Alta))
    Box(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
            .graphicsLayer {
                val v = p.value
                val y = if (on) (1f - 4f * (v - 0.5f) * (v - 0.5f)) else 0f // parábola: sube y baja
                translationY = -40.dp.toPx() * y
            }
            .size(22.dp).clip(CircleShape).background(Pal.Vidrio),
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
        Rotulo("Buscar en Telegram")
        SettingBlock {
            ToggleRow(
                "TMPlayer", if (anchoTele()) "Copia el título y abre su buscador para que lo pegues" else "Copia el título y abre su buscador: mantén apretado y toca Pegar",
                prefs.showTmPlayer, onChange = prefs::updateShowTmPlayer,
            )
        }
        Hairline()
        Rotulo("Servicios")
        SettingBlock {
            com.mochi.guide.domain.Servicios.TODOS.forEachIndexed { i, s ->
                if (i > 0) Divider()
                ToggleRow(s.nombre, null, s.id !in prefs.hiddenServices, punto = MARCAS[s.id] ?: Pal.Sakura) { prefs.setServiceShown(s.id, it) }
            }
        }
        Hint("Aparece en la ficha solo si está en ese servicio en Chile")
    }
}

// ───────────────────────── Avisos ─────────────────────────

@Composable
internal fun AvisosPage() {
    val prefs = LocalGraph.current.prefs
    val context = LocalContext.current
    ColumnasAjustes {
        SettingBlock {
            ToggleRow("Episodios nuevos", "Cuando sale un capítulo de algo que tienes en «Viendo»", prefs.notifyEpisodes, onChange = prefs::updateNotifyEpisodes)
            Divider()
            ToggleRow("Estrenos de la semana", "Una vez por semana, los animes nuevos que empiezan esos días", prefs.notifyPremieres, onChange = prefs::updateNotifyPremieres)
        }
        Hairline()
        // Lo que sigues: cada una se puede silenciar sin sacarla de tu biblioteca.
        val g = LocalGraph.current
        val scope = rememberCoroutineScope()
        val seguidas = g.avisador.lista()
        Rotulo("Lo que estás viendo")
        SettingBlock {
            if (seguidas.isEmpty()) Text("Aquí aparecen las series que tengas en «Viendo»", color = Pal.Muted, fontSize = Letra.Detalle)
            seguidas.forEachIndexed { i, s ->
                if (i > 0) Divider()
                ToggleRow(s.titulo, if (s.silenciada) "Silenciada" else null, !s.silenciada) { si -> scope.launch { g.avisador.silenciar(s.id, !si) } }
            }
        }
        Hairline()
        // Marcadas con el «Avisarme» de antes que no se pudieron pasar a «Viendo» con certeza.
        val series = remember { com.mochi.player.Motor.avisosAv1(context) }
        if (series.isNotEmpty()) {
            Rotulo("Series de AnimeAV1")
            SettingBlock {
                series.forEachIndexed { i, s ->
                    var si by remember(s.clave) { mutableStateOf(true) }
                    if (i > 0) Divider()
                    ToggleRow(s.titulo, if (si) "No pude ponerla en «Viendo»: te aviso igual" else "Ya no te aviso de esta serie", si) { com.mochi.player.Motor.ponerAviso(context, s, it); si = it }
                }
            }
            Hairline()
        }
        // Se vuelve a mirar al regresar de los ajustes de Android.
        val vuelta = vueltas()
        val canNotify = remember(vuelta) { com.mochi.guide.notif.Avisos.canNotify(context) }
        if (!canNotify) Text(
            "Los avisos están bloqueados para Mochi Play: actívalos en Ajustes de Android → Apps → Mochi Play → Notificaciones.",
            color = Pal.Peligro, fontSize = Letra.Detalle, modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (!canNotify) NubeBoton("Activarlos en Android", AppIcons.Settings, Modifier.fillMaxWidth()) {
            runCatching {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
            }.onFailure { toast(context, "Ábrelos en Ajustes de Android, Apps, Mochi Play") }
        }
        NubeBoton("Probar aviso", AppIcons.Campana, Modifier.fillMaxWidth()) {
            val g = com.mochi.guide.data.AppGraph.get(context)
            val p = g.store.continueWatching()
            val f = p?.let { g.store.franchise(it.franchiseId) }
            com.mochi.guide.notif.Avisos.episode(
                context, f?.id ?: 0, p?.id ?: 0, f?.title ?: "tu anime", p?.title ?: "Así se ve un aviso",
                (p?.tracking?.episode ?: 0) + 1,
            )
            if (!canNotify) toast(context, "Activa los avisos en Android primero")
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
    SettingBlock {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ocupa en este aparato", fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, modifier = Modifier.weight(1f))
            Text(total?.let { mb(it) } ?: "Midiendo…", fontWeight = FontWeight.Bold, fontSize = Letra.Seccion)
        }
        usado?.let { (img, cache) ->
            listOf("Portadas y logos" to mb(img), "Caché de imágenes" to mb(cache), "Videos guardados" to (videos?.let(mb) ?: "…")).forEach { (n, v) ->
                Row {
                    Text(n, color = Pal.Muted, fontSize = Letra.Detalle, modifier = Modifier.weight(1f))
                    Text(v, color = Pal.Muted, fontSize = Letra.Detalle)
                }
            }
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
    SettingBlock {
        ToggleRow("Copia en Google Drive", estado, on) {
            if (it) abrirSelector(context) { crear.launch("MochiPlay-copia.json") } else com.mochi.guide.data.CopiaNube.quitar(context)
        }
    }
    prefs.cloudError?.let {
        Text(it, color = Pal.Peligro, fontSize = Letra.Detalle, modifier = Modifier.padding(horizontal = 8.dp))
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
        modifier.heightIn(min = 56.dp).clickFoco(Forma.Tarjeta, onClick = onClick).background(Pal.Card).padding(horizontal = 16.dp, vertical = 14.dp),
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
    // La columna de cada sección se decide una vez: al abrir o cerrar un bloque nada salta de lado.
    val fijas = remember { mutableListOf<Int>() }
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
            secciones.filter { it.isNotEmpty() }.forEachIndexed { n, s ->
                val k = fijas.getOrNull(n) ?: altos.indices.minByOrNull { altos[it] }!!.also { fijas.add(it) }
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
