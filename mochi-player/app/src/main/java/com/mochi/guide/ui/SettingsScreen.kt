package com.mochi.guide.ui

import androidx.compose.foundation.layout.widthIn

import androidx.compose.foundation.layout.wrapContentWidth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.key.key
import androidx.compose.material3.TextField
import androidx.compose.material3.Icon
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SystemUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Un grupo de ajustes: su tarjeta en la portada y su propia página. */
private data class Grupo(
    val id: String,
    val seccion: String,
    val icono: androidx.compose.ui.graphics.vector.ImageVector,
    /** El dibujo de la esquina: una forma de la app con uno de los tonos de la paleta. */
    val forma: androidx.compose.ui.graphics.Shape,
    val tono: Int,
    val titulo: String,
    val resumen: String,
    val claves: String,
    /** Ocupa la fila entera. */
    val ancha: Boolean = false,
)

private val GRUPOS = listOf(
    Grupo("personalizacion", "Tu app", androidx.compose.material.icons.Icons.Rounded.Palette, Formas.Galleta, 0, "Personalización", "Apodo, Explorar en lista o cuadrícula, colores y animaciones",
        "apodo nombre saludo color tono fondo dinamico fijo paleta sakura intensidad desenfoque blur vidrio animaciones velocidad movimiento explorar busqueda lista cuadricula columnas 2x2 3x3"),
    Grupo("botones", "Tu app", androidx.compose.material.icons.Icons.Rounded.SmartDisplay, Formas.Trebol, 7, "Botones de la ficha", "TMPlayer y servicios como Crunchyroll o Netflix",
        "tmplayer netflix crunchyroll disney prime video max hbo paramount apple pluto servicios botones streaming"),
    Grupo("video", "Tu app", androidx.compose.material.icons.Icons.Rounded.Subtitles, Formas.Gema, 3, "Sonido y subtítulos", "Volumen estable y cómo se leen los subtítulos",
        "sonido audio volumen estable parejo fuerte bajo noche subtitulos tamano letra grande chica fondo altura leer"),
    Grupo("avisos", "Tu app", androidx.compose.material.icons.Icons.Rounded.NotificationsActive, Formas.Sol, 6, "Avisos", "Episodios nuevos y estrenos de la semana",
        "avisos notificaciones episodios nuevos estrenos semana probar"),
    Grupo("airi", "Tu app", androidx.compose.material.icons.Icons.Rounded.Face, Formas.Galleta, 0, "Airi", "Cuánto habla y su look",
        "airi asistente habla callada look pelo color navidad halloween sakura consejos apagar"),
    Grupo("dispositivos", "Datos y conexiones", androidx.compose.material.icons.Icons.Rounded.Devices, Formas.Trebol, 2, "Dispositivos", "El celular y la tele con la misma biblioteca, por el Wi-Fi",
        "dispositivos sincronizar sincronizacion wifi vincular celular telefono tele television aparatos conectar"),
    Grupo("actualizar", "Datos y conexiones", androidx.compose.material.icons.Icons.Rounded.SystemUpdate, Formas.Sol, 1, "Actualizar", "Buscar e instalar la versión nueva",
        "actualizar version nueva apk instalar bajar descargar prueba novedades"),
    Grupo("respaldo", "Datos y conexiones", androidx.compose.material.icons.Icons.Rounded.CloudSync, Formas.Rafaga, 5, "Respaldo", "Copia en Drive, exportar, importar y espacio",
        "respaldo copia seguridad nube drive google exportar importar zip json csv planilla restaurar espacio almacenamiento memoria megas liberar cache"),
    Grupo("fuentes", "Datos y conexiones", androidx.compose.material.icons.Icons.Rounded.Key, Formas.Gema, 3, "Fuentes y claves", "Si cada una está respondiendo, y tus claves",
        "apis fuentes claves tmdb anilist kitsu myanimelist mal jikan deezer muvix animeav1 bingeapi datos conexion estado activa funciona paginas web navegador"),
    // 6.0: solo en el celular, que es donde llega Mochi Puente (en la tele mandan Mochi Hija y Mochi TV).
    Grupo("ia", "Datos y conexiones", androidx.compose.material.icons.Icons.Rounded.SmartToy, Formas.Galleta, 4, "IA", "Claude, ChatGPT o Gemini por Mochi Puente",
        "ia inteligencia artificial claude chatgpt gemini mochi puente voz permitir controlar asistente", ancha = true),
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
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = if (tele) 28.dp else 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Tele: volver, título y buscador en una sola línea, para que las tarjetas quepan todas sin bajar.
        item { Encabezado("Ajustes", onBack) { if (tele) Box(Modifier.widthIn(max = 360.dp)) { SearchPill(query) { query = it } } } }
        if (!tele) item { SearchPill(query) { query = it } }
        if (q.isEmpty()) {
            shown.groupBy { it.seccion }.forEach { (seccion, suyos) ->
                item(key = "s-$seccion") { Rotulo(seccion) }
                filas(suyos, if (!tele) 2 else if (suyos.size == 5) 5 else 4).forEach { fila ->
                    item(key = fila.first().id) {
                        Row(Modifier.quedaEnLaFila().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            fila.forEach { g -> GroupCard(g, Modifier.weight(1f).fillMaxHeight()) { onOpen(g.id) } }
                        }
                    }
                }
            }
            item(key = "version") {
                Text(
                    "Mochi Play $version · tu anime, tus canales y tus videos", color = Pal.Muted, fontSize = Letra.Detalle,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
        } else if (shown.isEmpty()) item {
            Text("No encontré ningún ajuste con «$query»", color = Pal.Muted, fontSize = Letra.Texto, modifier = Modifier.padding(6.dp))
        } else item(key = "resultados") {
            // Buscando: una lista con el detalle, para ver por qué apareció cada uno.
            SettingBlock {
                shown.forEachIndexed { i, g ->
                    if (i > 0) Divider()
                    FilaValor(g.titulo, g.resumen, icono = g.icono) { onOpen(g.id) }
                }
            }
        }
    }
}

/** De a dos por fila en el celular y de a cuatro en la tele (cinco, si son justo cinco: una sola no ocupa una fila entera); las anchas van solas. */
private fun filas(grupos: List<Grupo>, porFila: Int): List<List<Grupo>> {
    val r = mutableListOf<MutableList<Grupo>>()
    grupos.forEach { g ->
        val ultima = r.lastOrNull()
        if (g.ancha || ultima == null || ultima.size == porFila || ultima[0].ancha) r.add(mutableListOf(g)) else ultima.add(g)
    }
    return r
}

/** Página de un grupo: volver, título grande y sus ajustes. */
@Composable
private fun Pagina(g: Grupo, onBack: () -> Unit) {
    val prefs = LocalGraph.current.prefs
    val context = LocalContext.current
    LazyColumn(
        // En la tele, centrado y con ancho de lectura (no estirado a 1920 px).
        modifier = Modifier.fillMaxSize().statusBarsPadding().wrapContentWidth().widthIn(max = 900.dp).fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = if (anchoTele()) 28.dp else 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Encabezado(g.titulo, onBack) }
        when (g.id) {
            "personalizacion" -> item { PersonalizacionPage() }
            "botones" -> item { BotonesPage() }
            "video" -> item { VideoPage() }
            "avisos" -> item { AvisosPage() }
            "airi" -> item { AiriPage() }
            "dispositivos" -> item { DispositivosPage() }
            "actualizar" -> item { ActualizarPage() }
            "respaldo" -> {
                item { ColumnasAjustes { Rotulo("Copia automática"); NubeCard(); Hairline(); Rotulo("En un archivo"); BackupBlock(); Hairline(); Rotulo("Espacio"); EspacioCard() } }
            }
            "fuentes" -> {
                item {
                    Text(
                        if (anchoTele()) "Tus datos quedan en este aparato y tus claves van cifradas" else "Tus datos quedan en este teléfono y tus claves van cifradas",
                        color = Pal.Muted, fontSize = Letra.Detalle, modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                item { FuentesPage() }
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
            "Por Mochi Puente, tus IA pueden poner capítulos y canales, pausar, contarte en qué vas, marcar lo que viste, descargar un capítulo y cambiar el volumen estable y los subtítulos. " +
                "Nunca borran, tocan otros ajustes ni ven claves o enlaces.",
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

/** Volver y el título, en la misma línea. */
@Composable
private fun Encabezado(titulo: String, onBack: () -> Unit, alLado: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        RoundIconButton(AppIcons.Back, "Volver", onBack, background = Pal.Alta)
        Text(
            titulo, style = androidx.compose.material3.MaterialTheme.typography.headlineMedium, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() },
        )
        alLado()
    }
}

@Composable
private fun SearchPill(value: String, onChange: (String) -> Unit) = CampoTele(Forma.Tarjeta) { campoMod ->
    // Tele: aro de foco; con las flechas se pasa de largo, OK abre el teclado y «Buscar» lo cierra.
    val teclado = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.foundation.text.BasicTextField(
        value = value, onValueChange = onChange, singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { teclado?.hide() }),
        modifier = campoMod,
        textStyle = letra(color = Pal.Text, fontSize = Letra.Texto),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(Pal.Text),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().glass(Forma.Tarjeta).heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text("Buscar ajustes", color = Pal.Muted, fontSize = Letra.Texto)
                    inner()
                }
                if (value.isNotEmpty()) Icon(AppIcons.Cerrar, contentDescription = "Borrar lo escrito", tint = Pal.Muted, modifier = Modifier.clickFoco(CircleShape) { onChange("") }.padding(12.dp).size(18.dp))
            }
        },
    )
}

/** Tarjeta de un grupo: ícono y nombre abajo; en la esquina, una forma de la app con su tono, apagado. */
@Composable
private fun GroupCard(g: Grupo, modifier: Modifier, onClick: () -> Unit) {
    val tono = Color(tonoLimpio(TONOS_FIJOS[g.tono].first, elegido = true)).copy(alpha = 0.6f)
    Box(modifier.heightIn(min = if (anchoTele()) 124.dp else 92.dp).clickFoco(CardShape, cuanto = Crece.BOTON, onClick = onClick).background(Pal.Card)) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.align(Alignment.TopEnd).offset(x = 26.dp, y = (-22).dp).size(if (anchoTele()) 104.dp else 88.dp).clip(g.forma).background(tono))
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 14.dp, top = if (anchoTele()) 56.dp else 24.dp, bottom = 14.dp)) {
            Icon(g.icono, contentDescription = null, tint = Pal.Text, modifier = Modifier.size(20.dp))
            Text(g.titulo, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Nombre de una sección, en gris y sin línea. */
@Composable
internal fun Rotulo(texto: String) {
    Text(texto, color = Pal.Muted, fontWeight = FontWeight.SemiBold, fontSize = Letra.Detalle,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp).semantics { heading() })
}

/** Fila que abre algo: nombre, detalle, el valor de ahora y una flecha. */
@Composable
internal fun FilaValor(
    title: String, body: String? = null, value: String? = null,
    icono: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().filaFoco(onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icono != null) Icon(icono, contentDescription = null, tint = Pal.Text, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto)
            if (body != null) Text(body, color = Pal.Muted, fontSize = Letra.Detalle)
        }
        if (value != null) Text(
            value, color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp),
        )
        Icon(AppIcons.Chevron, contentDescription = null, tint = Pal.Muted, modifier = Modifier.size(18.dp).rotate(-90f))
    }
}

@Composable
internal fun SettingBlock(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
internal fun Expand(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { content() }
}

@Composable
internal fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Pal.CardStrong))
}

/** Fila con interruptor: se toca entera y con el control es un solo lugar (antes la fila y el interruptor eran dos). */
@Composable
internal fun ToggleRow(title: String, body: String?, checked: Boolean, punto: Color? = null, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().filaFoco { onChange(!checked) }.heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                role = androidx.compose.ui.semantics.Role.Switch
                toggleableState = androidx.compose.ui.state.ToggleableState(checked)
            },
    ) {
        if (punto != null) Box(Modifier.padding(end = 12.dp).size(10.dp).clip(CircleShape).background(if (checked) punto else Pal.Alta))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto)
            if (body != null) Text(body, color = Pal.Muted, fontSize = Letra.Detalle)
        }
        MochiSwitch(checked, null)
    }
}

@Composable
internal fun KeyField(value: String, onChange: (String) -> Unit, label: String) {
    TextField(
        value = value, onValueChange = { onChange(it.trim()) }, label = { Text(label) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().tecladoConOk(), colors = coloresCampo(), shape = Forma.Portada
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
                toast(context, "¡Respaldo guardado!")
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
    fun importar(leer: () -> ByteArray) {
        scope.launch {
            busy = "Leyendo el respaldo…"
            try {
                val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { leer() }
                // En segundo plano: no se corta al salir de Ajustes ni de la app.
                report = com.mochi.guide.data.Importar.mensajeInicio(com.mochi.guide.data.Importar.empezar(context, bytes))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                report = "No pude leer ese archivo. Tiene que ser un respaldo de Mochi Play o Mochi Guide (ZIP o JSON) o una planilla CSV."
            } finally { busy = null }
        }
    }
    val importIn = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) importar { context.contentResolver.openInputStream(uri)!!.use { it.readBytes() } } }

    SettingBlock {
        Text("Tu biblioteca en un archivo: seguimiento, notas, favoritos e historial. Nunca incluye tus claves.",
            color = Pal.Muted, fontSize = Letra.Detalle)
        ToggleRow("Incluir portadas y logos en el ZIP", "Más pesado. Al importarlo vuelven también las que elegiste a mano.", covers) { covers = it }
        PrimaryButton("Exportar ZIP completo", null, onClick = { abrirSelector(context) { zipOut.launch("mochi-play-$today.zip") } }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("JSON", null, onClick = { abrirSelector(context) { jsonOut.launch("mochi-play-$today.json") } }, modifier = Modifier.weight(1f))
            GhostButton("CSV (planilla)", null, onClick = { abrirSelector(context) { csvOut.launch("mochi-play-$today.csv") } }, modifier = Modifier.weight(1f))
        }
        Divider()
        // La tele no trae selector de archivos: un respaldo copiado en la carpeta de la app se ofrece aquí. Nunca se importa solo.
        val enCarpeta by androidx.compose.runtime.produceState<java.io.File?>(null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mochi.guide.data.Importar.enCarpeta(context) }
        }
        enCarpeta?.let { f -> GhostButton("Importar ${f.name}", AppIcons.Bajar, onClick = { importar { f.readBytes() } }, modifier = Modifier.fillMaxWidth()) }
        GhostButton("Importar (ZIP, JSON, CSV o TMPlayer)", AppIcons.Bajar, onClick = { abrirSelector(context) { importIn.launch(arrayOf("*/*")) } }, modifier = Modifier.fillMaxWidth())
        Text("Importar combina con lo que ya tienes: agrega lo que falta y, si algo tiene otro progreso aquí, te avisa y deja el tuyo. El archivo de TMPlayer también se puede compartir directo desde Telegram.",
            color = Pal.Muted, fontSize = Letra.Minimo)
        busy?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Text(it, fontSize = Letra.Detalle, color = Pal.Muted)
        } }
        AvanceImportacion()
    }
    report?.let { r ->
        Hoja(
            onDismissRequest = { report = null },
            title = { Text(if (r.startsWith("Empecé")) "Importando en segundo plano" else "Importación", fontWeight = FontWeight.Bold) },
            text = { Text(r, fontSize = Letra.Texto, lineHeight = 20.sp) },
            confirmButton = { BotonTexto(onClick = { report = null }) { Text("¡Genial!") } },
        )
    }
}
