package com.mochi.twitch

import android.content.ClipboardManager
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** En qué va la hoja: elegir → enviando → listo o el error. */
private sealed interface Paso {
    data object Elegir : Paso
    data class Enviando(val tele: String) : Paso
    data class Listo(val tele: String, val nota: String) : Paso
    data class Mal(val slot: String, val motivo: String) : Paso
}

private enum class Senal { REVISANDO, EN_CASA, MUDA, NO_SE }

/**
 * Abrir un enlace en la tele: qué es, dónde se abre, en cuál tele y el botón. [texto] es lo que compartieron (null =
 * desde la app, para pegar uno). Elegir la tele aquí no cambia la que manejas en la app.
 */
@Composable
fun ColumnScope.EnlaceSheet(texto: String?, cerrar: () -> Unit, vincular: () -> Unit) {
    val c = ctx()
    val t = remember { Transport.get(c) }
    val scope = rememberCoroutineScope()
    var enlace by remember { mutableStateOf(Enlaces.leer(texto)) }
    val teles = remember { t.devices().filter { d -> runCatching { t.on(d.slot) { t.configured() } }.getOrDefault(false) } }
    val activa = remember { t.activeSlot() }
    var elegida by remember { mutableStateOf((teles.firstOrNull { it.slot == activa } ?: teles.firstOrNull())?.slot.orEmpty()) }
    var paso by remember { mutableStateOf<Paso>(Paso.Elegir) }
    val senales = remember { mutableStateMapOf<String, Senal>() }
    val protos = remember { mutableStateMapOf<String, Int>().apply { teles.forEach { put(it.slot, runCatching { t.protoOf(it.slot) }.getOrDefault(0)) } } }
    // Un «state» corto a cada tele, solo por Wi‑Fi: dice si contesta y deja al día qué Mochi Hija tiene.
    LaunchedEffect(Unit) {
        teles.forEach { d ->
            launch {
                val s = withContext(Dispatchers.IO) { senalDe(c, t, d.slot) }
                // primero la versión: si no, alcanzaba a parpadear «necesita Mochi Hija»
                protos[d.slot] = withContext(Dispatchers.IO) { runCatching { t.protoOf(d.slot) }.getOrDefault(0) }
                senales[d.slot] = s
            }
        }
    }

    fun mandar(e: Enlace, slot: String) {
        if (paso is Paso.Enviando) return
        val nombre = t.deviceName(slot)
        paso = Paso.Enviando(nombre)
        scope.launch {
            paso = try {
                Paso.Listo(nombre, withContext(Dispatchers.IO) {
                    val r = runCatching { abrir(c, t, slot, e) }
                    // si cerraste la hoja mientras mandaba, el resultado igual se cuenta
                    if (!isActive) avisar(c, r.fold({ "Listo, va en $nombre" }, { x -> enSimple(x as? Exception ?: Exception(x), nombre) }))
                    r.getOrThrow()
                })
            } catch (x: CancellationException) {
                throw x
            } catch (x: Exception) {
                Paso.Mal(slot, enSimple(x, nombre))
            }
        }
    }

    val e = enlace
    when {
        teles.isEmpty() -> {
            SheetTitle("Todavía no hay una tele")
            Texto("Vincula tu tele con Mochi TV y después comparte el enlace otra vez.")
            Gap(16.dp)
            Boton("Vincular mi tele", Ic.link, onClick = vincular)
        }
        e == null -> Pegar(vacio = texto != null) { enlace = it }
        else -> Cambio(paso) { x ->
            when (x) {
                Paso.Elegir -> Elegir(e, teles, activa, elegida, senales, protos, { elegida = it }) { mandar(e, elegida) }
                is Paso.Enviando -> Resultado(Ic.tv, "Mandando a ${x.tele}…", "Se abre en ${e.app}", gira = true)
                is Paso.Listo -> {
                    Resultado(Ic.check, "Listo, va en ${x.tele}", x.nota, color = LocalPal.current.ok)
                    LaunchedEffect(Unit) { delay(tiempoDeLectura(c)); cerrar() }
                }
                is Paso.Mal -> {
                    Resultado(Ic.close, "No se pudo abrir", x.motivo, color = LocalPal.current.live)
                    Gap(18.dp)
                    Boton("Reintentar", Ic.refresh) { mandar(e, x.slot) }
                    Gap(10.dp)
                    if (teles.size > 1) Boton("Elegir otra tele", Ic.tv, tonal = true) { paso = Paso.Elegir }
                    else Boton("Cerrar", tonal = true, onClick = cerrar)
                }
            }
        }
    }
}

/** Sesión de Twitch exportada (Cookie-Editor): misma hoja, con su confirmación. Va a la tele que manejas. */
@Composable
fun ColumnScope.SesionTwitchSheet(texto: String, cerrar: () -> Unit) {
    val c = ctx()
    val t = remember { Transport.get(c) }
    val slot = remember { t.activeSlot() }
    val tele = remember { t.deviceName(slot) }
    val scope = rememberCoroutineScope()
    var paso by remember { mutableStateOf<Paso>(Paso.Elegir) }
    Cambio(paso) { x ->
        when (x) {
            Paso.Elegir -> {
                SheetTitle("¿Usar esta sesión de Twitch?")
                Texto("Se guarda cifrada en este celular y pasa a $tele por el Wi‑Fi de casa. Hazlo solo si la exportaste tú desde Keta.")
                Gap(18.dp)
                Boton("Usar en $tele", Ic.key) {
                    if (paso != Paso.Elegir) return@Boton   // un segundo toque mientras la hoja cambia no la manda dos veces
                    paso = Paso.Enviando(tele)
                    scope.launch {
                        paso = Paso.Listo(tele, withContext(Dispatchers.IO) {
                            val r = t.on(slot) { TwitchSesion.importAndSend(c.applicationContext, texto) }
                            if (!isActive) avisar(c, r)
                            r
                        })
                    }
                }
                Gap(10.dp)
                Boton("Cancelar", tonal = true, onClick = cerrar)
            }
            is Paso.Enviando -> Resultado(Ic.key, "Guardando la sesión…", "", gira = true)
            else -> {
                // el texto dice si quedó en la tele o solo en el celular: se cierra a mano para alcanzar a leerlo
                Resultado(Ic.info, "Sesión de Twitch", (x as? Paso.Listo)?.nota.orEmpty())
                Gap(18.dp)
                Boton("Entendido", tonal = true, onClick = cerrar)
            }
        }
    }
}

// ── partes ───────────────────────────────────────────────────────────────────
@Composable
private fun ColumnScope.Elegir(
    e: Enlace, teles: List<Transport.Dev>, activa: String, elegida: String,
    senales: Map<String, Senal>, protos: Map<String, Int>, elegir: (String) -> Unit, mandar: () -> Unit,
) {
    val p = LocalPal.current
    val c = ctx()
    val ficha by produceState<Ficha?>(null, e.url) { value = withContext(Dispatchers.IO) { fichaDe(c, e) } }
    val nombre = teles.firstOrNull { it.slot == elegida }?.name ?: "la tele"
    val senal = senales[elegida] ?: Senal.REVISANDO
    val vieja = e.enPlayer && (protos[elegida] ?: 0) in 1 until PROTO_PLAYER
    // el botón queda siempre a la vista; lo de arriba se desplaza si no cabe (letra grande, celular acostado)
    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Insignia(e.familia)
            Column(Modifier.weight(1f)) {
                Text(e.que, Modifier.semantics { heading() }, color = p.on, fontFamily = Fonts.display, fontSize = 24.sp, lineHeight = 28.sp)
                Gap(2.dp)
                Text("Se abre en ${e.app}", color = p.onVar, fontFamily = Fonts.medium, fontSize = 15.sp, lineHeight = 20.sp)
            }
        }
        Gap(14.dp)
        AnimatedVisibility(ficha != null, enter = expandVertically(springSoft()) + fadeIn(), exit = fadeOut()) {
            ficha?.let { f ->
                Column {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = p.surfHigh, pad = 10.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (f.foto != null) NetImage(f.foto, Modifier.size(112.dp, 63.dp).clip(RoundedCornerShape(16.dp)), maxSide = 360)
                            Column(Modifier.weight(1f).padding(start = if (f.foto == null) 8.dp else 0.dp)) {
                                Text(f.titulo, color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                if (f.autor.isNotEmpty()) { Gap(2.dp); Sub(f.autor, maxLines = 1) }
                            }
                        }
                    }
                    Gap(8.dp)
                }
            }
        }
        Sitio(e)
        Gap(if (teles.size > 1) 16.dp else 10.dp)
        if (teles.size > 1) {
            Label("¿En qué tele?", modifier = Modifier.padding(start = 6.dp))
            Gap(8.dp)
            Column(Modifier.selectableGroup()) {
                teles.forEach { d ->
                    val sel = d.slot == elegida
                    val nota = listOfNotNull("La que manejas".takeIf { d.slot == activa }, textoSenal(senales[d.slot] ?: Senal.REVISANDO)).joinToString(" · ")
                    Card(
                        Modifier.fillMaxWidth().semantics { role = Role.RadioButton; selected = sel },
                        color = if (sel) p.priCont else p.surfHigh, pad = 16.dp, onClick = { elegir(d.slot) },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Icon(Ic.tv, null, Modifier.size(24.dp), tint = if (sel) p.onPriCont else p.onVar)
                            Column(Modifier.weight(1f)) {
                                Text(d.name, color = if (sel) p.onPriCont else p.on, fontFamily = Fonts.title, fontSize = 18.sp)
                                if (nota.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    colorSenal(senales[d.slot])?.let { Dot(it) }
                                    Sub(nota, color = if (sel) p.onPriCont else p.onVar)
                                }
                            }
                            if (sel) Icon(Ic.check, null, Modifier.size(22.dp), tint = p.onPriCont)
                        }
                    }
                    Gap(8.dp)
                }
            }
        } else if (senal == Senal.MUDA) {
            Row(Modifier.padding(start = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Dot(p.live); Sub("$nombre: ${textoSenal(senal)}")
            }
        }
        // con la tele recién consultada es seguro; mientras se revisa no se avisa, por si ya la actualizaste
        if (vieja && senal != Senal.REVISANDO) {
            Card(Modifier.fillMaxWidth(), color = p.live.copy(alpha = .22f), pad = 16.dp) {
                Text("Esa tele necesita Mochi Hija $HIJA_PLAYER", color = p.on, fontFamily = Fonts.semi, fontSize = 16.sp, lineHeight = 21.sp)
                Gap(4.dp)
                Text("Así puede ver enlaces en Mochi Player. Se actualiza desde Inicio, en Mochi TV.", color = p.on, fontFamily = Fonts.medium, fontSize = 14.sp, lineHeight = 19.sp)
            }
            Gap(8.dp)
        }
    }
    Gap(6.dp) // también separa el botón de lo que quede cortado al desplazar
    Boton("Ver en $nombre", Ic.play, enabled = !vieja || senal == Senal.MUDA || senal == Senal.NO_SE, onClick = mandar)
}

/** El sitio de verdad en chico; al tocarlo se ve el enlace completo. */
@Composable
private fun Sitio(e: Enlace) {
    val p = LocalPal.current
    var ver by remember(e.url) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (ver) 180f else 0f, springSoft(), label = "chevron")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.surfHigh)) {
        Row(
            Modifier.fillMaxWidth().tap(pressed = .985f) { ver = !ver }.semantics { role = Role.Button }.heightIn(min = toque()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Ic.link, "Sitio", Modifier.size(20.dp), tint = p.onVar)
            Text(e.sitio, Modifier.weight(1f), color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, lineHeight = 19.sp)   // sin recortar: el final es lo que dice de quién es
            Icon(Ic.down, if (ver) "Ocultar el enlace" else "Ver el enlace completo", Modifier.size(22.dp).graphicsLayer { rotationZ = turn }, tint = p.onVar)
        }
        AnimatedVisibility(ver, enter = expandVertically(springSoft()) + fadeIn(tween(180)), exit = shrinkVertically(tween(200)) + fadeOut(tween(120))) {
            Text(e.url, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), color = p.onVar, fontFamily = Fonts.medium, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}

/** Pegar un enlace copiado. El portapapeles se lee solo al tocar el botón. */
@Composable
private fun ColumnScope.Pegar(vacio: Boolean, listo: (Enlace) -> Unit) {
    val p = LocalPal.current
    val c = ctx()
    var texto by remember { mutableStateOf("") }
    var aviso by remember { mutableStateOf(if (vacio) "Lo que compartiste no trae un enlace que la tele pueda abrir." else null) }
    val e = Enlaces.leer(texto)
    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
        SheetTitle("Abrir un enlace en la tele")
        Texto("Pega el de un video: YouTube, Facebook, TikTok, Instagram, Pluto TV, .m3u8…")
        Gap(12.dp)
        Field(texto, "https://…", KeyboardType.Uri) { texto = it; aviso = null }
        aviso?.let { Gap(8.dp); Text(it, Modifier.padding(horizontal = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = p.live, fontFamily = Fonts.medium, fontSize = 14.sp, lineHeight = 19.sp) }
        Gap(14.dp)
    }
    if (texto.isBlank()) Boton("Pegar lo que copié", Ic.link) {
        val clip = c.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        val x = Enlaces.leer(clip)
        if (x != null) listo(x) else aviso = "Lo que copiaste no trae un enlace que la tele pueda abrir."
    } else Boton("Seguir", Ic.right, enabled = e != null) { if (e != null) listo(e) }
}

@Composable
private fun Insignia(f: Familia) {
    val p = LocalPal.current
    val (icono, fondo) = when (f) {
        Familia.YOUTUBE -> Ic.play to Color(0xFFE62117)
        Familia.YT_MUSIC -> Ic.music to Color(0xFFE62117)
        Familia.TWITCH -> Ic.tv to Color(0xFF9146FF)
        Familia.KICK -> Ic.tv to Color(0xFF178A00)
        Familia.PLUTO -> Ic.tv to Color(0xFF5B3FD6)
        Familia.TELEGRAM -> Ic.send to Color(0xFF1C86C7)
        Familia.FACEBOOK -> Ic.play to Color(0xFF1877F2)
        Familia.TIKTOK -> Ic.music to Color(0xFFE0214F)
        Familia.INSTAGRAM -> Ic.cam to Color(0xFFD62976)
        Familia.X -> Ic.play to Color(0xFF4A5560)
        Familia.VIMEO -> Ic.play to Color(0xFF1383B0)
        Familia.DAILYMOTION -> Ic.play to Color(0xFF0066DC)
        Familia.DIRECTO -> Ic.play to p.secCont
        Familia.WEB -> Ic.link to p.secCont
    }
    Box(Modifier.size(56.dp).clip(Cookie).background(fondo), contentAlignment = Alignment.Center) {
        Icon(icono, null, Modifier.size(28.dp), tint = if (fondo == p.secCont) p.onSecCont else Color.White)
    }
}

/** Enviando, listo o error: galleta grande con ícono, qué pasó y el detalle. TalkBack lo lee solo. */
@Composable
private fun Resultado(icono: ImageVector, titulo: String, detalle: String, color: Color? = null, gira: Boolean = false) {
    val p = LocalPal.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
            if (gira) {
                val rot by rememberInfiniteTransition(label = "gira").animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = androidx.compose.animation.core.LinearEasing), RepeatMode.Restart), label = "r")
                Box(Modifier.size(76.dp).graphicsLayer { rotationZ = rot }.clip(Cookie).background(p.secCont))
            } else Box(Modifier.size(76.dp).clip(Cookie).background(color?.copy(alpha = .22f) ?: p.secCont))
            Icon(icono, null, Modifier.size(32.dp), tint = color ?: p.onSecCont)
        }
        Gap(14.dp)
        Text(titulo, color = p.on, fontFamily = Fonts.display, fontSize = 22.sp, lineHeight = 27.sp, textAlign = TextAlign.Center)
        if (detalle.isNotEmpty()) { Gap(6.dp); Text(detalle, color = p.onVar, fontFamily = Fonts.medium, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center) }
    }
}

/** Paso de una vista a otra dentro de la hoja, con el mismo movimiento que entre hojas. */
@Composable
private fun Cambio(paso: Paso, vista: @Composable ColumnScope.(Paso) -> Unit) = AnimatedContent(
    paso, label = "paso",
    transitionSpec = { (fadeIn(tween(260, delayMillis = 60)) + scaleIn(springSpatial(), initialScale = .97f)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false) },
) { x -> Column(Modifier.fillMaxWidth()) { vista(x) } }

@Composable
private fun Texto(t: String) =
    Text(t, Modifier.padding(horizontal = 6.dp), color = LocalPal.current.onVar, fontFamily = Fonts.medium, fontSize = 15.sp, lineHeight = 20.sp)

@Composable
private fun Boton(texto: String, icono: ImageVector? = null, tonal: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) =
    BigButton(texto, Modifier.fillMaxWidth().heightIn(min = toque()), icono, tonal, enabled = enabled, lines = 2, onClick = onClick)

/** Alto mínimo para tocar: 56 dp de la app, y nunca menos de 48 dp reales aunque la interfaz esté achicada en Ajustes. */
@Composable
private fun toque(): Dp = maxOf(56.dp, (48f * LocalConfiguration.current.densityDpi / 160f / LocalDensity.current.density).dp)

@Composable
private fun colorSenal(s: Senal?): Color? = when (s) { Senal.EN_CASA -> LocalPal.current.ok; Senal.MUDA -> LocalPal.current.live; else -> null }

private fun textoSenal(s: Senal): String? = when (s) {
    Senal.REVISANDO -> "Revisando…"
    Senal.EN_CASA -> "Conectada"
    Senal.MUDA -> "No responde por Wi‑Fi"
    Senal.NO_SE -> null
}

// ── hablar con la tele y con los sitios (siempre fuera del hilo de la pantalla) ──
/** ¿Contesta por Wi‑Fi? Fuera de casa no se le pregunta (sería un mensaje de Telegram por cada enlace): vale el último aviso. */
private fun senalDe(c: Context, t: Transport, slot: String): Senal = try {
    t.on(slot) { t.lanOnly("state", JSONObject()) }
    Senal.EN_CASA
} catch (e: IOException) {
    Senal.MUDA
} catch (e: Exception) {
    if (c.getSharedPreferences("señales", Context.MODE_PRIVATE).getBoolean("muda@$slot", false)) Senal.MUDA else Senal.NO_SE
}

private fun avisar(c: Context, texto: String) {
    android.os.Handler(android.os.Looper.getMainLooper()).post {
        android.widget.Toast.makeText(c.applicationContext, texto, android.widget.Toast.LENGTH_LONG).show()
    }
}

private fun abrir(c: Context, t: Transport, slot: String, e: Enlace): String {
    if (e.que == TWITCH_SIN_CANAL) throw Exception("De Twitch la tele solo abre canales, todavía no clips ni videos guardados.")
    // Pluto en la tele solo entiende el id del canal, no el nombre que trae el enlace compartido
    val url = if (e.familia != Familia.PLUTO) e.url else try { Pluto.normalize(c, e.url).first }
        catch (x: IOException) { throw Exception("No pude leer la lista de canales de Pluto TV. Revisa tu internet.") }
    val r = t.callOn(slot, "open_url", JSONObject().put("url", url)).json
    return r?.optString("message").orEmpty().replace(Regex("^[^\\p{L}]+"), "").take(160).ifEmpty { "Abriendo en ${e.app}…" }
}

/** El error en palabras de todos los días. Lo que ya explica la tele (falta una app, canal que no existe) pasa tal cual. */
private fun enSimple(x: Exception, tele: String): String {
    val m = x.message.orEmpty()
    return when {
        "no es de YouTube" in m || "acción desconocida" in m -> "Esa tele necesita Mochi Hija $HIJA_PLAYER para ver este enlace. Se actualiza desde Inicio, en Mochi TV."
        "Falta configurar" in m -> "$tele todavía no está vinculada con este celular."
        x is IOException || "no responde" in m || "no respondió" in m -> "$tele no responde. Mira que esté enchufada y con internet."
        m.isBlank() -> "Algo falló al hablar con $tele."
        else -> m.take(220)
    }
}

/** Título, autor y foto del video, si el sitio los da sin cuenta. */
private class Ficha(val titulo: String, val autor: String, val foto: String?)

private fun fichaDe(c: Context, e: Enlace): Ficha? = try {
    val api = when (e.familia) {
        Familia.YOUTUBE, Familia.YT_MUSIC -> "https://www.youtube.com/oembed?format=json&url="
        else -> null
    }
    when {
        api != null -> {
            val h = URL(api + URLEncoder.encode(e.url, "UTF-8")).openConnection() as HttpURLConnection
            h.connectTimeout = 3000; h.readTimeout = 3000; h.instanceFollowRedirects = false
            try {
                val o = if (h.responseCode == 200) JSONObject(h.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }) else JSONObject()
                val titulo = o.optString("title").replace(Regex("\\s+"), " ").trim().take(160)
                if (titulo.isEmpty()) null else Ficha(titulo, o.optString("author_name").take(60), o.optString("thumbnail_url").takeIf { it.startsWith("https://") })
            } finally { h.disconnect() }
        }
        // el nombre del canal, solo si la lista de Pluto ya está bajada (pesa varios MB)
        e.familia == Familia.PLUTO && System.currentTimeMillis() - File(c.cacheDir, "pluto.json").lastModified() < 23 * 3600_000L -> Pluto.normalize(c, e.url).second?.let { Ficha(it, "", null) }
        else -> null
    }
} catch (x: Exception) { null }

/** Cuánto se queda «Listo» antes de cerrarse; más si Android tiene pedido más tiempo para leer. */
private fun tiempoDeLectura(c: Context): Long {
    val ms = 1700
    if (android.os.Build.VERSION.SDK_INT < 29) return ms.toLong()
    return c.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(ms, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_ICONS).toLong()
}
