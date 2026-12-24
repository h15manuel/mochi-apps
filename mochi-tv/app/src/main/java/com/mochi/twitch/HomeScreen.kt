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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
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
 * Qué aparato manejas: un solo botón con el nombre; al tocarlo se abre la lista para elegir (y cambiar nombres,
 * agregar otra tele y, en Control, los aparatos por ADB).
 */
@Composable
fun DeviceSwitcher(app: AppState) {
    val control = app.tab == 2
    val name = if (control) app.adbTarget?.name ?: app.activeName else app.activeName
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
        FilterChip("$name  ▾", true, icon = Ic.tv) { app.sheet = Sheet.Devices }
    }
}

/**
 * Inicio, al estilo Mochy Music (idea visual de Mochy Music, de realidkroo, GPL-3.0; código propio).
 * Pocas palabras, cosas grandes: lo que hay en la tele, cómo manejarlo y tus canales. Toda la lógica es la de siempre
 * (AppState): acá solo cambia cómo se ve.
 */
@Composable
fun HomeScreen(app: AppState, actions: Actions) {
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

    // ── estado en una sola píldora: camino y temperatura (tocar = detalle del sistema) ──
    val hist = s.optJSONObject("temp")?.optJSONArray("history")
    val temp = if (hist != null && hist.length() > 0) hist.optJSONArray(hist.length() - 1)?.optDouble(1) ?: Double.NaN else Double.NaN
    val shz = s.optJSONObject("shizuku")
    val shizOk = shz?.optBoolean("ok") != false
    Row(
        Modifier.enter(0).clip(RoundedCornerShape(50)).background(p.card).tap { app.showSys = !app.showSys }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (app.caida && !app.loading) {
            // 5.6: la tele no contestó: no se muestra lo guardado como si estuviera en línea
            Dot(p.live)
            Text("Sin conexión con la tele", color = p.live, fontFamily = Fonts.semi, fontSize = 14.sp)
        } else {
            Icon(if (app.route == "wifi" || app.route.isEmpty()) Ic.wifi else Ic.send, null, Modifier.size(18.dp), tint = p.on)
            Text(if (app.route == "casa" || app.route == "telegram") "Fuera de casa" else if (app.loading && !app.fresh) "Conectando" else "En casa", color = p.on, fontFamily = Fonts.semi, fontSize = 14.sp)
            if (!temp.isNaN()) { Dot(tempColor(temp)); Text("${Math.round(temp)}°", color = p.on, fontFamily = Fonts.semi, fontSize = 14.sp) }
        }
    }
    AnimatedVisibility(app.showSys, enter = expandVertically(springSoft()) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column { Gap(12.dp); SystemPanel(s) }
    }
    Gap(16.dp)

    // ── avisos que importan (cortos) ──
    // el motor de la tele solo se nombra si falla; tocarlo lo vuelve a intentar
    if (app.fresh && !shizOk) { Notice(Ic.chip, if (shz?.optString("adb_kind") == "sin_permiso") "Falta un permiso en la tele" else "La tele no puede ejecutar órdenes",
        if (shz?.optString("adb_kind") == "sin_permiso") "Pedirlo" else "Reintentar", p.live) { app.reintentarTele() }; Gap(10.dp) }
    app.newTv?.let { tv -> Notice(Ic.tv, tv.name.ifEmpty { "Tele nueva" } + " está lista para vincular", "Vincular") { app.openPair(tv.address) }; Gap(10.dp) }
    val tvUp = app.tvUpdate()
    val hijaUp = if (app.fresh) app.hijaUpdate() else null
    if (tvUp != null) { Notice(Ic.upload, if (app.updBusy == "tv") "Descargando… ${app.updProgress} %" else "Mochi TV ${tvUp.version}", "Actualizar") { app.openNews("tv") }; Gap(10.dp) }
    // un solo aviso de Mochi Hija: el paquete viejo, la versión nueva o, si no hay ninguna publicada, que quedó atrás
    when {
        app.fresh && Updater.hijaVieja(s.optString("version")) -> {
            Notice(Ic.upload, "Mochi Hija con el paquete viejo", "Cómo", p.live) {
                app.snack("Desde la 3.0 la Mochi Hija cambió de paquete: se instala por ADB y se vuelve a vincular (pasos en su LEEME)")
            }
            Gap(10.dp)
        }
        hijaUp != null -> { Notice(Ic.upload, if (app.updBusy == "hija") "Descargando… ${app.updProgress} %" else "Mochi Hija ${hijaUp.version}", "Actualizar") { app.openNews("hija") }; Gap(10.dp) }
        app.fresh && s.optInt("proto", 0) < PROTO -> { Notice(Ic.upload, "Mochi Hija desactualizada", "Buscar", p.live) { app.checkUpdates(force = true) }; Gap(10.dp) }
    }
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
        if (app.canTvOn) RoundBtn(Ic.power, "Encender la tele", 52.dp) { app.tvOn() }
        RoundBtn(Ic.volDown, "Bajar volumen", 52.dp) { app.key("volume_down") }
        RoundBtn(Ic.playPause, "Pausa", 72.dp, filled = true) { app.key("play_pause") }
        RoundBtn(Ic.volUp, "Subir volumen", 52.dp) { app.key("volume_up") }
        if (app.canTvOff) RoundBtn(Ic.stop, "Apagar la tele", 52.dp) { app.tvOff() }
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

    // ── tus rachas de Twitch: primero las que están en peligro ──
    val streaks = rachas(s)
    if (streaks.isNotEmpty()) {
        RowTitle("Tus rachas", null)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            streaks.forEachIndexed { i, x -> RachaCard(x, i) { app.openChannel(x.login, x.name) } }
        }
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
        Shortcut(Ic.link, "Enlace", Modifier.weight(1f)) { app.sheet = Sheet.PegarEnlace }
        Shortcut(Ic.upload, "Instalar", Modifier.weight(1f)) { actions.pickApk() }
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
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.card).padding(horizontal = 18.dp, vertical = 8.dp)) {
            app.history.take(3).forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(app.clean(h.optString("title")), Modifier.weight(1f), color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(clock(h.optLong("t") * 1000), color = p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
internal fun Dot(c: Color) = Box(Modifier.size(8.dp).clip(CircleShape).background(c))

/** Estado grande (Automático / Despertador): título chico, valor enorme, una nota. */
@Composable
private fun BigState(title: String, icon: ImageVector, value: String, note: String?, lit: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(modifier.height(132.dp).clip(RoundedCornerShape(28.dp)).background(if (lit) p.surfHighest else p.card).tap(onClick = onClick).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = p.onVar, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1)
            Icon(icon, null, Modifier.size(20.dp), tint = if (lit) p.on else p.onVar)
        }
        Box(Modifier.weight(1f))
        Text(value, color = if (lit) p.on else p.onVar, fontFamily = Fonts.display, fontSize = 30.sp, lineHeight = 32.sp, maxLines = 1, letterSpacing = (-.02).em)
        if (note != null) Text(note, color = p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Una racha para mostrar en Inicio. */
data class Racha(val login: String, val name: String, val dias: Int, val peligro: Boolean)

/** Rachas que informa la tele: las que están en peligro primero y después de la más larga a la más corta. */
fun rachas(state: JSONObject): List<Racha> {
    val chans = state.optJSONArray("channels").objects()
    return state.optJSONObject("twitch_web")?.optJSONArray("streaks").objects().filter { it.optInt("v") > 0 && it.optString("ch").isNotEmpty() }.map { x ->
        val login = x.optString("ch")
        val name = chans.firstOrNull { it.optString("login").equals(login, true) }?.optString("name").orEmpty().ifEmpty { login }
        Racha(login, name, x.optInt("v"), x.optString("st").let { it.isNotEmpty() && it != "ACTIVE" })
    }.sortedWith(compareByDescending<Racha> { it.peligro }.thenByDescending { it.dias })
}

@Composable
private fun RachaCard(x: Racha, i: Int, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(
        Modifier.width(132.dp).enter(4 + i).clip(RoundedCornerShape(28.dp)).background(p.card)
            .then(if (x.peligro) Modifier.border(2.dp, p.live, RoundedCornerShape(28.dp)) else Modifier).tap(onClick = onClick).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${x.dias}", Modifier.weight(1f), color = p.on, fontFamily = Fonts.display, fontSize = 34.sp, lineHeight = 36.sp, maxLines = 1)
            Icon(Ic.fire, null, Modifier.size(24.dp), tint = if (x.peligro) p.live else p.detalle)
        }
        Gap(4.dp)
        Text(x.name, color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (x.peligro) "En peligro" else "Al día", color = if (x.peligro) p.live else p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp, maxLines = 1)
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
                            Text("EN VIVO", Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(50)).background(p.enVivo)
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

@Composable
fun tempColor(t: Double): Color {
    val p = LocalPal.current
    return when { t >= 80 -> p.live; t >= 65 -> p.amber; else -> p.ok }
}

/**
 * La captura de la tele ocupa toda la tarjeta y se funde a negro abajo (como el reproductor de Mochy Music);
 * encima, el nombre en grande y etiquetas con borde: en vivo, juego, espectadores, racha y puntos de Twitch.
 */
@Composable
internal fun MochyHero(app: AppState, info: JSONObject, channel: String, playing: Boolean, onKick: Boolean, now: JSONObject) {
    val p = LocalPal.current
    val tw = app.state?.optJSONObject("twitch_web")
    val key = channel.lowercase()
    val streak = tw?.optJSONArray("streaks").objects().firstOrNull { it.optString("ch").equals(key, true) }?.optInt("v") ?: 0
    val points = tw?.optJSONObject("points")?.optInt(key, -1) ?: -1
    Box(
        Modifier.fillMaxWidth().enter(0).aspectRatio(4f / 3.4f).clip(R36).background(p.surf).tap(pressed = .985f) {
            app.sheet = Sheet.Shot; if (app.shot == null) app.loadShot()
        },
    ) {
        val shot = app.shot
        if (shot != null) Image(shot, "Captura de la tele", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .15f), .45f to Color.Transparent, .72f to Color.Black.copy(alpha = .75f), 1f to Color.Black,
        )))
        Row(Modifier.align(Alignment.TopStart).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (playing) Pill("EN VIVO", p.enVivo, Color.White)
            if (app.shotAt.isNotEmpty()) Pill("CAPTURA ${app.shotAt}", Color.Black.copy(alpha = .55f), Color.White)
        }
        if (info.optString("avatar").isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(14.dp)) { Avatar(info.optString("avatar"), 44.dp, live = playing) }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
            Text(
                if (onKick) "EN VIVO EN KICK" else if (playing) "EN LA TELE AHORA" else "EN LA TELE",
                color = Color.White.copy(alpha = .7f), fontFamily = Fonts.semi, fontSize = 13.sp, letterSpacing = .08.em,
            )
            Text(
                info.optString("name").ifEmpty { channel.ifEmpty { "Nada abierto" } },
                color = Color.White, fontFamily = Fonts.display, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-.02).em, maxLines = 1,
            )
            Gap(10.dp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    channel.isEmpty() -> OutlineTag("Elige un canal en Canales")
                    !playing -> OutlineTag(if (now.optString("foreground").let { it.isNotEmpty() && !it.contains("twitch") }) "La tele está en otra app" else "Sin video")
                    else -> {
                        info.optString("game").takeIf { it.isNotEmpty() }?.let { OutlineTag(it) }
                        if (info.optInt("viewers") > 0) OutlineTag(fmtViewers(info.optInt("viewers")) + " espectadores")
                    }
                }
                if (streak > 0) OutlineTag("Racha $streak")
                if (points >= 0) OutlineTag(fmtPoints(points) + " pts")
            }
        }
        if (app.shotLoading) {
            val t = rememberInfiniteTransition(label = "load")
            val a by t.animateFloat(.2f, .5f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = a)))
        }
    }
}

/** Etiqueta con borde fino, como «OPUS · 48 kHz» en Mochy. */
@Composable
fun OutlineTag(text: String) {
    Text(
        text, Modifier.border(1.5.dp, Color.White.copy(alpha = .55f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
        color = Color.White.copy(alpha = .9f), fontFamily = Fonts.semi, fontSize = 13.sp, maxLines = 1,
    )
}

fun fmtPoints(n: Int): String = if (n >= 1000) String.format(java.util.Locale.US, "%,d", n).replace(",", ".") else n.toString()
