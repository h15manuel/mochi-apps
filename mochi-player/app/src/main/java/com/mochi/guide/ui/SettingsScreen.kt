package com.mochi.guide.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn

import androidx.compose.foundation.layout.wrapContentWidth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.SmartToy
import com.mochi.guide.net.ProviderInfo
import com.mochi.guide.net.Providers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Tarjeta grande y oscura de Ajustes (estilo Mochy). */

/** Un grupo de ajustes (como en Mochi Music): tarjeta en la portada y su propia página. */
private data class Grupo(
    val id: String,
    val icono: androidx.compose.ui.graphics.vector.ImageVector,
    /** Forma expresiva del contenedor del ícono (Material 3 Expressive). */
    val forma: androidx.compose.ui.graphics.Shape,
    val titulo: String,
    val resumen: String,
    val claves: String,
)

private val GRUPOS = listOf(
    Grupo("personalizacion", androidx.compose.material.icons.Icons.Rounded.Palette, Formas.Galleta, "Personalización", "Apodo, color y tono del fondo, desenfoque y animaciones",
        "apodo nombre saludo color tono fondo dinamico fijo paleta sakura intensidad desenfoque blur vidrio animaciones velocidad movimiento"),
    Grupo("botones", androidx.compose.material.icons.Icons.Rounded.SmartDisplay, Formas.Trebol, "Botones de la ficha", "TMPlayer y servicios como Crunchyroll o Netflix",
        "tmplayer netflix crunchyroll disney prime video max hbo paramount apple pluto servicios botones streaming"),
    Grupo("avisos", androidx.compose.material.icons.Icons.Rounded.NotificationsActive, Formas.Sol, "Avisos", "Episodios nuevos y estrenos de la semana",
        "avisos notificaciones episodios nuevos estrenos semana probar"),
    Grupo("respaldo", androidx.compose.material.icons.Icons.Rounded.CloudSync, Formas.Rafaga, "Respaldo", "Copia en Drive, exportar, importar y espacio",
        "respaldo copia seguridad nube drive google exportar importar zip json csv planilla restaurar espacio almacenamiento memoria megas liberar cache"),
    Grupo("fuentes", androidx.compose.material.icons.Icons.Rounded.Key, Formas.Gema, "Fuentes y claves", "AniList, TMDB, Kitsu y MyAnimeList",
        "apis fuentes claves tmdb anilist kitsu myanimelist mal jikan datos"),
    // 6.0: solo en el celular, que es donde llega Mochi Puente (en la tele mandan Mochi Hija y Mochi TV).
    Grupo("ia", androidx.compose.material.icons.Icons.Rounded.SmartToy, Formas.Galleta, "IA", "Claude, ChatGPT o Gemini por Mochi Puente",
        "ia inteligencia artificial claude chatgpt gemini mochi puente voz permitir controlar asistente"),
)

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    val ui = LocalGraph.current.ui
    val page = ui.settingsPage

    androidx.compose.animation.AnimatedContent(
        targetState = page,
        transitionSpec = {
            val adentro = targetState != null
            (fadeIn() + androidx.compose.animation.slideInHorizontally { if (adentro) it / 4 else -it / 4 }) togetherWith
                (fadeOut() + androidx.compose.animation.slideOutHorizontally { if (adentro) -it / 4 else it / 4 })
        },
        label = "ajustes",
    ) { current ->
        val grupo = GRUPOS.firstOrNull { it.id == current }
        if (grupo == null) Portada(version, onBack) { ui.settingsPage = it } else Pagina(grupo, onBack = { ui.settingsPage = null })
    }
}

/** Portada de Ajustes: buscador, un grupo por tarjeta y la versión. */
@Composable
private fun Portada(version: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val q = normalize(query.trim())
    val tele = anchoTele()
    val context = LocalContext.current
    val grupos = remember { if (com.mochi.guide.notif.Avisos.esTele(context)) GRUPOS.filter { it.id != "ia" } else GRUPOS }
    val shown = if (q.isEmpty()) grupos else grupos.filter { g ->
        q.split(' ').filter { it.isNotBlank() }.all { w -> normalize(g.titulo + " " + g.resumen + " " + g.claves).contains(w) }
    }
    LazyColumn(
        // En la tele, centrado y con ancho de lectura (no estirado a 1920 px).
        modifier = Modifier.fillMaxSize().statusBarsPadding().wrapContentWidth().widthIn(max = 900.dp).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (anchoTele()) 28.dp else 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { RoundIconButton(AppIcons.Back, "Volver", onBack, background = Color(0x24FFFFFF)) }
        item { BigTitle("Ajustes") }
        item { SearchPill(query) { query = it } }
        // Tele: los grupos en tres columnas (en el teléfono, uno debajo del otro).
        if (tele) item { ColumnasAjustes(columnas = 2, porSecciones = false) { shown.forEach { g -> GroupCard(g) { onOpen(g.id) } } } }
        else items(shown.size, key = { shown[it].id }) { i ->
            val g = shown[i]
            GroupCard(g) { onOpen(g.id) }
        }
        if (shown.isEmpty()) item {
            Text("No encontré ningún ajuste con «$query» 🥺", color = Pal.Muted, fontSize = 14.sp, modifier = Modifier.padding(6.dp))
        }
        if (q.isEmpty()) {
            item { Hairline() }
            item { VersionCard(version) }
        }
    }
}

/** Página de un grupo: volver, título grande y sus ajustes. */
@Composable
private fun Pagina(g: Grupo, onBack: () -> Unit) {
    val prefs = LocalGraph.current.prefs
    val context = LocalContext.current
    LazyColumn(
        // En la tele, centrado y con ancho de lectura (no estirado a 1920 px).
        modifier = Modifier.fillMaxSize().statusBarsPadding().wrapContentWidth().widthIn(max = 900.dp).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (anchoTele()) 28.dp else 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { RoundIconButton(AppIcons.Back, "Volver", onBack, background = Color(0x24FFFFFF)) }
        item { BigTitle(g.titulo) }
        when (g.id) {
            "personalizacion" -> item { PersonalizacionPage() }
            "botones" -> item { BotonesPage() }
            "avisos" -> item { AvisosPage() }
            "respaldo" -> {
                item { ColumnasAjustes { NubeCard(); Hairline(); BackupBlock(); Hairline(); EspacioCard() } }
            }
            "fuentes" -> {
                item {
                    Text(
                        if (anchoTele()) "Tus datos quedan en este aparato y tus claves van cifradas 🔒" else "Tus datos quedan en este teléfono y tus claves van cifradas 🔒",
                        color = Pal.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
                item { ApiCards() }
            }
            "ia" -> item { IaPage() }
        }
    }
}

/** El permiso de la IA: un solo interruptor en toda la app. Muestra lo guardado de verdad, no lo que se tocó. */
@Composable
private fun IaPage() {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var on by remember { mutableStateOf<Boolean?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        on = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.iaPermitida(context) }
    }
    SettingBlock {
        ToggleRow(
            "Permitir que la IA controle esta app",
            "Por Mochi Puente, tus IA pueden poner capítulos y canales, pausar, contarte en qué vas y marcar lo que viste. " +
                "Nunca borran, cambian ajustes ni ven claves o enlaces.",
            on == true,
        ) { quiero ->
            scope.launch {
                val quedo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.player.Motor.ponerIa(context, quiero) }
                on = quedo
                toast(context, if (quedo) "Listo: tus IA pueden manejar Mochi Play" else "La IA ya no puede manejar Mochi Play")
            }
        }
    }
}

@Composable
private fun BigTitle(text: String) {
    Text(
        text, fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
    )
}

@Composable
private fun SearchPill(value: String, onChange: (String) -> Unit) = CampoTele(RoundedCornerShape(32.dp)) { campoMod ->
    // Tele: aro de foco; con las flechas se pasa de largo, OK abre el teclado y «Buscar» lo cierra.
    val teclado = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.foundation.text.BasicTextField(
        value = value, onValueChange = onChange, singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { teclado?.hide() }),
        modifier = campoMod,
        textStyle = androidx.compose.ui.text.TextStyle(color = Pal.Text, fontSize = 17.sp),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(Pal.Text),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(32.dp)).padding(horizontal = 22.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text("Buscar ajustes", color = Pal.Muted, fontSize = 17.sp)
                    inner()
                }
                if (value.isNotEmpty()) Text("✕", color = Pal.Muted, fontSize = 16.sp, modifier = Modifier.clickFoco(CircleShape) { onChange("") }.padding(start = 12.dp))
            }
        },
    )
}

@Composable
private fun GroupCard(g: Grupo, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass().clickFoco(CardShape, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            // Ícono en vidrio con un brillo rosado suave (no el lila relleno).
            Modifier.size(56.dp).clip(g.forma)
                .background(Brush.linearGradient(listOf(Color(0x47FFD9EA), Color(0x1FFFFFFF))))
                .border(1.dp, Color(0x52FFFFFF), g.forma),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(g.icono, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(g.titulo, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
            Text(g.resumen, color = Pal.Muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        androidx.compose.material3.Icon(AppIcons.Chevron, contentDescription = null, tint = Pal.Muted, modifier = Modifier.size(20.dp).rotate(-90f))
    }
}

@Composable
private fun VersionCard(version: String) {
    Row(
        Modifier.fillMaxWidth().glass().padding(horizontal = 22.dp, vertical = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Versión y acerca de la app", color = Pal.Muted, fontSize = 14.sp)
            Text(version, fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold)
            Text("Mochi Play ✦ tu anime, tus canales y tus videos", color = Pal.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SettingBlock(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass().padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

@Composable
private fun Expand(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { content() }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x12FFFFFF)))
}

@Composable
private fun ToggleRow(title: String, body: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickFoco(RoundedCornerShape(12.dp)) { onChange(!checked) }) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            if (body != null) Text(body, color = Pal.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Pal.Vidrio, checkedThumbColor = Pal.Bg,
                uncheckedTrackColor = Color(0x33FFFFFF), uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Pal.Muted,
            ),
        )
    }
}

@Composable
private fun LabeledSlider(
    title: String, value: String, v: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>,
    startLabel: String? = null, endLabel: String? = null,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text(value, color = Pal.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        Slider(
            value = v, onValueChange = onChange, valueRange = range,
            modifier = Modifier.deslizadorConControl(v, range, onChange),
            colors = SliderDefaults.colors(thumbColor = Pal.Vidrio, activeTrackColor = Pal.Vidrio, inactiveTrackColor = Color(0x33FFFFFF)),
        )
        if (startLabel != null && endLabel != null) {
            Row {
                Text(startLabel, color = Pal.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(endLabel, color = Pal.Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0x22000000)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val bg by animateColorAsState(if (i == selected) elegidoFondo() else Color.Transparent, label = "seg")
            val fg by animateColorAsState(if (i == selected) elegidoTexto() else Pal.Text, label = "segText")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).background(bg).clickFoco(RoundedCornerShape(50)) { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
        }
    }
}

@Composable
private fun StatusDot(on: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) Pal.Ok else Color(0xFF6B6878)))
        Text(text, color = if (on) Pal.Ok else Pal.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ProviderHeader(p: ProviderInfo, active: Boolean, state: String, nota: String = p.note) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // El nombre no se parte en dos renglones («MyAnimeLis / t»): se achica si no entra.
            Text(p.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            StatusDot(active, state)
        }
        // Corto: para qué sirve y si necesita clave (sin la lista técnica de lo que trae).
        Text(nota, color = Pal.Muted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun ApiCards() {
    val g = LocalGraph.current
    val sync = g.sync
    val prefs = g.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hasKey by remember { mutableStateOf(sync.hasTmdb()) }
    var keyText by remember { mutableStateOf("") }
    var hasMal by remember { mutableStateOf(sync.hasMal()) }
    var malText by remember { mutableStateOf("") }

    ColumnasAjustes(porSecciones = false) {
        SettingBlock { ProviderHeader(Providers.ANILIST, true, "Activa") }
        SettingBlock { ProviderHeader(Providers.KITSU, true, "Activa") }

        SettingBlock {
            ProviderHeader(
                Providers.TMDB, hasKey, if (!hasKey) "Falta tu clave" else if (sync.tmdbPropia()) "Activa" else "Incluida ✨",
                nota = if (hasKey && !sync.tmdbPropia()) "Para ver todo en español y saber dónde mirarlo en Chile. Ya viene con la app: no tienes que cargar nada." else Providers.TMDB.note,
            )
            if (hasKey) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Buscar logos", AppIcons.Image, onClick = {
                        scope.launch {
                            try {
                                val n = sync.fillLogos()
                                toast(context, if (n == 0) "No encontré logos nuevos" else if (n == 1) "Agregué 1 logo" else "Agregué $n logos")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast(context, e.message ?: "No se pudo")
                            }
                        }
                    })
                    if (sync.tmdbPropia()) GhostButton("Borrar clave", null, onClick = { sync.saveTmdbKey(null); hasKey = sync.hasTmdb() })
                }
            } else {
                KeyField(keyText, { keyText = it }, "Clave de API de TMDB")
                PrimaryButton("Guardar clave", null, onClick = {
                    if (sync.saveTmdbKey(keyText)) {
                        hasKey = true; keyText = ""; toast(context, "Clave guardada")
                    } else toast(context, "No se pudo guardar la clave")
                })
            }
        }

        SettingBlock {
            ProviderHeader(
                Providers.MAL, hasMal, if (!hasMal) "Falta tu client ID" else if (sync.malPropio()) "Activa" else "Incluida ✨",
                nota = if (hasMal && !sync.malPropio()) "Nota, ranking y estudio de cada temporada. Ya viene con la app: no tienes que cargar nada." else Providers.MAL.note,
            )
            if (hasMal) {
                if (sync.malPropio()) GhostButton("Borrar client ID", null, onClick = { sync.saveMalClientId(null); hasMal = sync.hasMal() })
            } else {
                KeyField(malText, { malText = it }, "Client ID de MyAnimeList")
                PrimaryButton("Guardar client ID", null, onClick = {
                    if (malText.length >= 16 && sync.saveMalClientId(malText)) {
                        hasMal = true; malText = ""; toast(context, "Client ID guardado")
                    } else toast(context, "Revisa el client ID")
                })
            }
        }

        SettingBlock {
            ProviderHeader(Providers.JIKAN, prefs.jikanEnabled, if (prefs.jikanEnabled) "Activa" else "Desactivada")
            Divider()
            ToggleRow(
                "Completar episodios", "Usa MyAnimeList cuando falta algún título o imagen.",
                prefs.jikanEnabled, prefs::updateJikan,
            )
        }

        sync.lastError?.let {
            Text("Último error de una fuente: $it", color = Color(0xFFFFB4B4), fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun KeyField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value, onValueChange = { onChange(it.trim()) }, label = { Text(label) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().tecladoConOk(),
    )
}


/** Exportar (ZIP completo, JSON o CSV) e importar combinando, con el selector de archivos de Android (sin permisos). */
@Composable
private fun BackupBlock() {
    val g = LocalGraph.current
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val io = remember { com.mochi.guide.data.RespaldoIo(g) }
    var covers by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<String?>(null) }
    val today = java.time.LocalDate.now().toString()

    fun write(uri: android.net.Uri?, what: String, block: suspend (java.io.OutputStream) -> Unit) {
        if (uri == null) return
        scope.launch {
            busy = "Guardando $what…"
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)!!.use { out -> block(out) }
                }
                toast(context, "¡Respaldo guardado! 💾")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                toast(context, "No se pudo guardar: ${e.message ?: "error"}")
            } finally { busy = null }
        }
    }
    val zipOut = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> write(uri, "el ZIP") { io.writeZip(it, covers) } }
    val jsonOut = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> write(uri, "el JSON") { it.write(io.toJson().toByteArray()) } }
    val csvOut = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> write(uri, "el CSV") { it.write(("\uFEFF" + io.toCsv()).toByteArray()) } }
    val importIn = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = "Leyendo el respaldo…"
            try {
                val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                }
                // En segundo plano: no se corta al salir de Ajustes ni de la app.
                report = com.mochi.guide.data.Importar.mensajeInicio(com.mochi.guide.data.Importar.empezar(context, bytes))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                report = "No pude leer ese archivo 😵 Tiene que ser un respaldo de Mochi Play o Mochi Guide (ZIP o JSON) o una planilla CSV."
            } finally { busy = null }
        }
    }

    SettingBlock {
        Text("Tu biblioteca en un archivo: seguimiento, notas, favoritos e historial. Nunca incluye tus claves.",
            color = Pal.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        ToggleRow("Incluir portadas en el ZIP", "Más pesado, pero queda todo igual al restaurar.", covers) { covers = it }
        PrimaryButton("Exportar ZIP completo", null, onClick = { abrirSelector(context) { zipOut.launch("mochi-guide-$today.zip") } }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("JSON", null, onClick = { abrirSelector(context) { jsonOut.launch("mochi-guide-$today.json") } }, modifier = Modifier.weight(1f))
            GhostButton("CSV (planilla)", null, onClick = { abrirSelector(context) { csvOut.launch("mochi-guide-$today.csv") } }, modifier = Modifier.weight(1f))
        }
        Divider()
        GhostButton("📥 Importar (ZIP, JSON o CSV)", null, onClick = { abrirSelector(context) { importIn.launch(arrayOf("*/*")) } }, modifier = Modifier.fillMaxWidth())
        Text("Importar combina con lo que ya tienes: agrega lo que falta y, si algo tiene otro progreso aquí, te avisa y deja el tuyo.",
            color = Pal.Muted, fontSize = 11.sp, lineHeight = 15.sp)
        busy?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Text(it, fontSize = 12.sp, color = Pal.Muted)
        } }
        AvanceImportacion()
    }
    report?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { report = null },
            title = { Text(if (r.startsWith("Empecé")) "Importando en segundo plano 🌸" else "Importación 📥", fontWeight = FontWeight.Bold) },
            text = { Text(r, fontSize = 14.sp, lineHeight = 20.sp) },
            confirmButton = { BotonTexto(onClick = { report = null }) { Text("¡Genial!") } },
        )
    }
}
