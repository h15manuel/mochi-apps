package com.mochi.twitch

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/**
 * Inicio rediseñado de cero al estilo Mochy Music (idea visual de Mochy Music, de realidkroo, GPL-3.0; código propio).
 * Pocas palabras, cosas grandes: lo que hay en la tele, cómo manejarlo y tus canales. Toda la lógica es la de siempre
 * (AppState): acá solo cambia cómo se ve.
 */
@Composable
fun MochyHome(app: AppState, actions: Actions) {
    val p = LocalPal.current
    val s = app.state ?: return
    val now = s.optJSONObject("now") ?: JSONObject()
    val info = now.optJSONObject("kick") ?: now.optJSONObject("info") ?: JSONObject()
    val kn = now.optJSONObject("kick")
    val kickNow = kn?.optString("channel").orEmpty().ifEmpty { s.optJSONObject("kick")?.optString("watching").orEmpty() }
    val onKick = kickNow.isNotEmpty() && now.optString("channel").let { it.isEmpty() || it == "null" || kn != null }
    val playing = now.optBoolean("playing") || (onKick && (kn?.optBoolean("playing") ?: true))
    val channel = if (onKick) kn?.optString("name").orEmpty().ifEmpty { kickNow } else now.optString("channel").takeUnless { it == "null" }.orEmpty()
    LaunchedEffect(Unit) { if (app.followed == null && app.twitchUser) app.loadFollowed() }

    // ── estado en una sola píldora: camino, temperatura, Shizuku (tocar = detalle del sistema) ──
    val hist = s.optJSONObject("temp")?.optJSONArray("history")
    val temp = if (hist != null && hist.length() > 0) hist.optJSONArray(hist.length() - 1)?.optDouble(1) ?: Double.NaN else Double.NaN
    val shz = s.optJSONObject("shizuku")
    val shizOk = shz?.optBoolean("ok") != false
    // Hija 3.2: la llave puede ser ADB de puerto fijo (TCL) en vez de Shizuku
    val adbFijo = shz?.optString("mode") == "adb" || (shz?.optString("mode").isNullOrEmpty() && shz?.optString("adb_kind") == "fijo")
    val llave = if (shz?.optString("mode") == "nucleo" || shz?.optBoolean("nucleo") == true) "Núcleo" else if (adbFijo) "ADB fijo" else "Shizuku"   // Hija 3.3
    Row(
        Modifier.enter(0).clip(RoundedCornerShape(50)).background(p.surf).tap { app.showSys = !app.showSys }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (app.caida && !app.loading) {
            // 5.6: la tele no contestó: no se muestra lo guardado como si estuviera en línea
            Dot(p.live)
            Text("Sin conexión con la tele", color = p.live, fontFamily = Fonts.semi, fontSize = 14.sp)
        } else {
            Icon(if (app.route == "telegram") Ic.send else Ic.wifi, null, Modifier.size(18.dp), tint = p.on)
            Text(if (app.route == "telegram") "Fuera de casa" else if (app.loading && !app.fresh) "Conectando" else "En casa", color = p.on, fontFamily = Fonts.semi, fontSize = 14.sp)
            if (!temp.isNaN()) { Dot(tempColor(temp)); Text("${Math.round(temp)}°", color = p.on, fontFamily = Fonts.semi, fontSize = 14.sp) }
            Dot(if (shizOk) p.ok else p.live)
            Text(if (shizOk) llave else "Sin $llave", color = if (shizOk) p.onVar else p.live, fontFamily = Fonts.semi, fontSize = 14.sp)
        }
    }
    AnimatedVisibility(app.showSys, enter = expandVertically(springSoft()) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column { Gap(12.dp); SystemPanel(s) }
    }
    if (!temp.isNaN() || true) Gap(16.dp)

    // ── avisos que importan (cortos) ──
    val hp = s.optInt("proto", 0)
    if (app.fresh && Updater.hijaVieja(s.optString("version"))) {
        // Desde la 3.0 la Hija cambió de paquete: no se le puede mandar encima, se cambia por ADB.
        Notice(Ic.upload, "Mochi Hija con el paquete viejo", "Cómo", p.live) {
            app.snack("Desde la 3.0 la Mochi Hija cambió de paquete: se instala por ADB y se vuelve a vincular (pasos en su LEEME)")
        }
        Gap(10.dp)
    } else if (app.fresh && hp < PROTO) { Notice(Ic.upload, "Mochi Hija desactualizada", "Instalar", p.live) { app.openApps(null) }; Gap(10.dp) }
    app.newTv?.let { tv -> Notice(Ic.tv, tv.name.ifEmpty { "Tele nueva" } + " espera sus claves", "Vincular") { app.openPair(give = true, address = tv.address) }; Gap(10.dp) }
    val tvUp = app.tvUpdate()
    val hijaUp = if (app.fresh) app.hijaUpdate() else null
    if (tvUp != null) { Notice(Ic.upload, if (app.updBusy == "tv") "Descargando… ${app.updProgress} %" else "Mochi TV ${tvUp.version}", "Actualizar") { app.updateTv() }; Gap(10.dp) }
    if (hijaUp != null) { Notice(Ic.upload, if (app.updBusy == "hija") "Descargando… ${app.updProgress} %" else "Mochi Hija ${hijaUp.version}", "A la tele") { app.updateHija() }; Gap(10.dp) }
    val pz = s.optJSONObject("pieza")
    if (pz?.optBoolean("enabled") == true && pz.optBoolean("busy")) { Notice(Ic.tv, "Tele en uso · automático en pausa", "Liberar") { app.piezaFree() }; Gap(10.dp) }

    // ── portada: la tele, con su brillo de ambiente detrás ──
    Box(Modifier.fillMaxWidth().enter(1)) {
        // el brillo de Mochy: un resplandor del color dominante de lo que se está viendo, redondo y sin bordes,
        // que «respira» despacio detrás de la portada
        val glow = androidx.compose.runtime.remember(app.shot) { app.shot?.let { dominant(it) } }
        val col by androidx.compose.animation.animateColorAsState(glow ?: Color.Transparent, tween(900), label = "glow")
        val t = rememberInfiniteTransition(label = "glow")
        val breathe by t.animateFloat(.75f, 1f, infiniteRepeatable(tween(4200), RepeatMode.Reverse), label = "b")
        Box(Modifier.matchParentSize().drawBehind {
            val r = size.maxDimension * .95f * breathe
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = .55f * col.alpha), col.copy(alpha = .18f * col.alpha), Color.Transparent), center = center, radius = r), r, center)
        })
        MochyHero(app, info, channel, playing, onKick, now)
    }
    Gap(16.dp)

    // ── manejar la tele: botones redondos grandes, como los controles del reproductor de Mochy ──
    Row(Modifier.fillMaxWidth().enter(2), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        RoundBtn(Ic.power, 52.dp) { app.tvOn() }
        RoundBtn(Ic.volDown, 52.dp) { app.key("volume_down") }
        RoundBtn(Ic.playPause, 72.dp, filled = true) { app.key("play_pause") }
        RoundBtn(Ic.volUp, 52.dp) { app.key("volume_up") }
        RoundBtn(Ic.stop, 52.dp) { app.tvOff() }
    }
    Gap(22.dp)

    // ── automático y despertador: número/estado grande, casi sin texto ──
    val a = s.optJSONObject("auto") ?: JSONObject()
    val autoOn = app.cfg("auto_enabled", a.optBoolean("enabled"))
    val until = a.optLong("until")
    val al = s.optJSONObject("alarm") ?: JSONObject()
    Row(Modifier.enter(3), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BigState(
            "Automático", Ic.auto,
            when { !autoOn -> "Apagado"; a.optBoolean("paused") || until > System.currentTimeMillis() / 1000 -> "En pausa"; else -> "Activo" },
            if (until > System.currentTimeMillis() / 1000) "hasta " + clock(until * 1000) else null,
            lit = autoOn && !a.optBoolean("paused"), modifier = Modifier.weight(1f),
        ) { app.autoTile() }
        BigState(
            "Despertador", Ic.alarm,
            if (al.optBoolean("enabled")) al.optString("time", "—") else "Apagado",
            if (al.optBoolean("enabled")) al.optString("content", "Pluto TV") else null,
            lit = al.optBoolean("enabled"), modifier = Modifier.weight(1f),
        ) { app.sheet = Sheet.Alarm }
    }

    // ── tus canales y los que sigues en vivo: carruseles de tarjetas grandes ──
    val chans = s.optJSONArray("channels").objects().sortedByDescending { it.optBoolean("live") }
    RowTitle("Tu lista") { app.tab = 1 }
    if (chans.isEmpty()) Text("Agrega canales desde Canales", color = p.onVar, fontFamily = Fonts.medium, fontSize = 15.sp, modifier = Modifier.padding(start = 6.dp))
    else Carousel(chans, channel) { c -> app.openChannel(c.optString("login"), c.optString("name")) }
    val follows = app.followed.orEmpty().filter { f -> chans.none { it.optString("login").equals(f.optString("login"), true) } }
    if (follows.isNotEmpty()) {
        RowTitle("En vivo ahora") { app.tab = 1 }
        Carousel(follows.map { JSONObject(it.toString()).put("live", true) }, channel) { c -> app.openChannel(c.optString("login"), c.optString("name")) }
    }

    // ── atajos redondos ──
    Gap(26.dp)
    Row(Modifier.fillMaxWidth().enter(5)) {
        Shortcut(Ic.apps, "Apps", Modifier.weight(1f)) { app.openApps(null) }
        Shortcut(Ic.music, "Música", Modifier.weight(1f)) { app.openApps("music") }
        Shortcut(Ic.link, "Enlace", Modifier.weight(1f)) { app.sheet = Sheet.PegarEnlace }
        Shortcut(Ic.upload, "Instalar", Modifier.weight(1f)) { actions.pickApk() }
        Shortcut(Ic.eye, "Captura", Modifier.weight(1f)) { app.sheet = Sheet.Shot; app.loadShot() }
    }

    // ── otras teles: una línea cada una ──
    s.optJSONObject("peers")?.let { peers ->
        val shown = peers.optJSONArray("others").objects()
        app.devices.filter { it.slot != app.activeSlot }.forEach { d ->
            val o = shown.firstOrNull { it.optString("id") == d.hid }
            Gap(12.dp)
            Notice(Ic.tv, d.name + " · " + (o?.optString("ch")?.ifEmpty { null } ?: "sin directo"), "Manejar", null) { app.switchDevice(d.slot) }
        }
    }

    // ── recientes: tres líneas ──
    if (app.history.isNotEmpty()) {
        RowTitle("Recientes", null)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.surf).padding(horizontal = 18.dp, vertical = 8.dp)) {
            app.history.take(3).forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(h.optString("title"), Modifier.weight(1f), color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(clock(h.optLong("t") * 1000), color = p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
internal fun Dot(c: Color) = Box(Modifier.size(8.dp).clip(CircleShape).background(c))

/** Aviso de una línea con un botón (en vez de párrafos). */
@Composable
private fun Notice(icon: ImageVector, text: String, action: String, tint: Color? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.surf).padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(p.surfHighest), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = tint ?: p.on)
        }
        Text(text, Modifier.weight(1f).padding(horizontal = 12.dp), color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(action, Modifier.clip(RoundedCornerShape(50)).background(p.pri).tap(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
            color = p.onPri, fontFamily = Fonts.title, fontSize = 14.sp)
    }
}

/** Botón redondo de control (el central, lleno y más grande, como el play de Mochy). */
@Composable
private fun RoundBtn(icon: ImageVector, size: androidx.compose.ui.unit.Dp, filled: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(
        Modifier.size(size).clip(CircleShape).background(if (filled) p.pri else p.surfHigh).tap(strong = filled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(size * .44f), tint = if (filled) p.onPri else p.on) }
}

/** Estado grande (Automático / Despertador): título chico, valor enorme, una nota. */
@Composable
private fun BigState(title: String, icon: ImageVector, value: String, note: String?, lit: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(modifier.height(132.dp).clip(RoundedCornerShape(28.dp)).background(if (lit) p.surfHighest else p.surf).tap(onClick = onClick).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = p.onVar, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1)
            Icon(icon, null, Modifier.size(20.dp), tint = if (lit) p.on else p.onVar)
        }
        Box(Modifier.weight(1f))
        Text(value, color = if (lit) p.on else p.onVar, fontFamily = Fonts.display, fontSize = 30.sp, lineHeight = 32.sp, maxLines = 1, letterSpacing = (-.02).em)
        if (note != null) Text(note, color = p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RowTitle(text: String, onClick: (() -> Unit)?) {
    val p = LocalPal.current
    Gap(26.dp)
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 12.dp).then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = p.on, fontFamily = Fonts.title, fontSize = 24.sp, letterSpacing = (-.02).em)
        if (onClick != null) Icon(Ic.right, null, Modifier.padding(start = 4.dp).size(22.dp), tint = p.onVar)
    }
}

/** Carrusel de tarjetas grandes (foto cuadrada redondeada, nombre debajo), como «Escuchado recientemente». */
@Composable
private fun Carousel(items: List<JSONObject>, current: String, onOpen: (JSONObject) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items.forEachIndexed { i, c ->
            androidx.compose.runtime.key(c.optString("login").lowercase()) {
                val on = current.isNotEmpty() && c.optString("login").equals(current, true)
                Column(Modifier.width(132.dp).enter(4 + i).tap { onOpen(c) }) {
                    Box(Modifier.size(132.dp).clip(RoundedCornerShape(34.dp)).background(p.surf)
                        .then(if (on) Modifier.border(3.dp, Color.White, RoundedCornerShape(34.dp)) else Modifier)) {
                        Avatar(c.optString("avatar"), 132.dp, shape = RoundedCornerShape(34.dp))
                        if (c.optBoolean("live")) {
                            Text("EN VIVO", Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(50)).background(p.live)
                                .padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White, fontFamily = Fonts.title, fontSize = 11.sp)
                        }
                    }
                    Gap(8.dp)
                    Text(c.optString("name").ifEmpty { c.optString("login") }, Modifier.padding(start = 4.dp), color = p.on, fontFamily = Fonts.semi,
                        fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = c.optString("game").ifEmpty { if (c.optBoolean("live")) "" else "Desconectado" }
                    if (sub.isNotEmpty()) Text(sub, Modifier.padding(start = 4.dp), color = p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Atajo: círculo con ícono y una palabra debajo. */
@Composable
private fun Shortcut(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(modifier.tap(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(62.dp).clip(CircleShape).background(p.surfHigh), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(26.dp), tint = p.on)
        }
        Gap(8.dp)
        Text(label, color = p.onVar, fontFamily = Fonts.semi, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

/** Color dominante de la captura (promedio de una versión chiquita), un poco más vivo para el resplandor. */
private fun dominant(img: androidx.compose.ui.graphics.ImageBitmap): Color? = try {
    val b = android.graphics.Bitmap.createScaledBitmap(img.asAndroidBitmapCompat(), 8, 8, true)
    var r = 0f; var g = 0f; var bl = 0f
    for (x in 0 until 8) for (y in 0 until 8) { val c = b.getPixel(x, y); r += (c shr 16 and 255); g += (c shr 8 and 255); bl += (c and 255) }
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((r / 64).toInt(), (g / 64).toInt(), (bl / 64).toInt(), hsv)
    hsv[1] = (hsv[1] * 1.4f).coerceAtMost(.85f); hsv[2] = hsv[2].coerceIn(.55f, .9f)
    Color(android.graphics.Color.HSVToColor(hsv))
} catch (e: Exception) { null }

private fun androidx.compose.ui.graphics.ImageBitmap.asAndroidBitmapCompat(): android.graphics.Bitmap =
    this.asAndroidBitmap().let { if (it.config == android.graphics.Bitmap.Config.HARDWARE) it.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else it }
