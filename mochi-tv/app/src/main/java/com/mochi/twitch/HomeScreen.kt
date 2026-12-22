package com.mochi.twitch

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.unit.em
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

@Composable
fun HomeScreen(app: AppState, actions: Actions) {
    if (Fonts.mochy) { MochyHome(app, actions); return }   // Inicio rediseñado de cero (estilo Mochy)
    val p = LocalPal.current
    val s = app.state ?: return
    val now = s.optJSONObject("now") ?: JSONObject()
    val info = now.optJSONObject("kick") ?: now.optJSONObject("info") ?: JSONObject()
    // Kick en pantalla (Hija 2.10 lo informa aunque lo hayan abierto a mano)
    val kn = now.optJSONObject("kick")
    val kickNow = kn?.optString("channel").orEmpty().ifEmpty { s.optJSONObject("kick")?.optString("watching").orEmpty() }
    val onKick = kickNow.isNotEmpty() && now.optString("channel").let { it.isEmpty() || it == "null" || kn != null }
    val playing = now.optBoolean("playing") || (onKick && (kn?.optBoolean("playing") ?: true))
    val channel = if (onKick) kn?.optString("name").orEmpty().ifEmpty { kickNow } else now.optString("channel").takeUnless { it == "null" }.orEmpty()

    // ── chips: camino, temperatura, llave (Shizuku o ADB fijo) ──
    val hist = s.optJSONObject("temp")?.optJSONArray("history")
    val temp = if (hist != null && hist.length() > 0) hist.optJSONArray(hist.length() - 1)?.optDouble(1) ?: Double.NaN else Double.NaN
    val shz = s.optJSONObject("shizuku")
    val shizOk = shz?.optBoolean("ok") != false
    // Hija 3.2: la llave puede ser ADB de puerto fijo (TCL) en vez de Shizuku
    val adbFijo = shz?.optString("mode") == "adb" || (shz?.optString("mode").isNullOrEmpty() && shz?.optString("adb_kind") == "fijo")
    val llave = if (shz?.optString("mode") == "nucleo" || shz?.optBoolean("nucleo") == true) "Núcleo" else if (adbFijo) "ADB fijo" else "Shizuku"   // Hija 3.3
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (app.caida && !app.loading) {
            // 5.6: la tele no contestó: no se muestran temperatura ni llave en verde con datos viejos
            FilterChip("Sin conexión", false, dot = p.live) { app.launch { app.refresh() } }
        } else {
            FilterChip(
                when { app.loading && !app.fresh -> "Conectando…"; app.route == "wifi" -> "Wi‑Fi"; app.route == "telegram" -> "Telegram"; else -> "Tele" },
                selected = true, icon = if (app.route == "telegram") Ic.send else Ic.wifi,
            ) { app.launch { app.refresh() } }
            if (!temp.isNaN()) FilterChip("${Math.round(temp)} °C", app.showSys, dot = if (app.showSys) null else tempColor(temp)) { app.showSys = !app.showSys }
            FilterChip(if (shizOk) llave else "$llave caído", false, dot = if (shizOk) p.ok else p.live) { app.checkShizuku() }
        }
        if (!app.fresh) FilterChip("Guardado", false, icon = Ic.refresh) { app.launch { app.refresh() } }
    }
    Gap(14.dp)

    // ── aviso si la hija habla un protocolo más viejo ──
    val hp = s.optInt("proto", 0)
    if (app.fresh && Updater.hijaVieja(s.optString("version"))) {
        Card(Modifier.fillMaxWidth().enter(0), color = p.live.copy(alpha = .22f)) {
            Label("Mochi Hija con el paquete viejo", color = p.live)
            Gap(4.dp)
            Sub("Esta tele tiene la Mochi Hija ${s.optString("version").removePrefix("hija ")}. Desde la 3.0 la app cambió de paquete: se instala por ADB y se vuelve a vincular (pasos en el LEEME de Mochi Hija).", color = p.on, maxLines = 4)
        }
        Gap(14.dp)
    } else if (app.fresh && hp < PROTO) {
        Card(Modifier.fillMaxWidth().enter(0), color = p.live.copy(alpha = .22f), onClick = { app.openApps(null) }) {
            Label("Mochi Hija desactualizada", color = p.live)
            Gap(4.dp)
            Sub("La tele tiene protocolo $hp y esta app usa el $PROTO. Instálale la Mochi Hija nueva (Apps → Instalar APK).", color = p.on, maxLines = 3)
        }
        Gap(14.dp)
    }

    // ── tele nueva esperando claves en el Wi‑Fi ──
    app.newTv?.let { tv ->
        Card(Modifier.fillMaxWidth().enter(0), color = p.secCont.copy(alpha = if (p.wall) .92f else 1f), onClick = { app.openPair(give = true, address = tv.address) }) {
            Label("Tele nueva encontrada", color = p.onSecCont)
            Gap(6.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sub((tv.name.ifEmpty { "Mochi Hija en " + tv.address.substringBefore(':') }) + " está esperando sus claves.", color = p.onSecCont, maxLines = 2, modifier = Modifier.weight(1f))
                SmallButton("Vincular") { app.openPair(give = true, address = tv.address) }
            }
        }
        Gap(14.dp)
    }

    // ── actualizaciones disponibles ──
    val tvUp = app.tvUpdate()
    val hijaUp = if (app.fresh) app.hijaUpdate() else null
    if (tvUp != null || hijaUp != null) {
        Card(Modifier.fillMaxWidth().enter(0), color = p.secCont.copy(alpha = if (p.wall) .9f else 1f)) {
            Label("Hay actualizaciones", color = p.onSecCont)
            Gap(10.dp)
            if (tvUp != null) UpdateRow(app, "Mochi TV ${tvUp.version} (b${tvUp.build})", "Este teléfono", "tv") { app.updateTv() }
            if (tvUp != null && hijaUp != null) Gap(8.dp)
            if (hijaUp != null) UpdateRow(app, "Mochi Hija ${hijaUp.version}", "La tele tiene la " + s.optString("version").removePrefix("hija").trim(), "hija") { app.updateHija() }
        }
        Gap(14.dp)
    }

    if (Fonts.mochy) {
        MochyHero(app, info, channel, playing, onKick, now)
        Gap(18.dp)
    } else {
        // ── tarjeta principal: qué hay en la tele ──
        Card(Modifier.fillMaxWidth().enter(0), shape = R36, color = p.hero, pad = 0.dp, onClick = { app.tab = 1 }) {
            Row(Modifier.padding(start = 18.dp, end = 20.dp, top = 18.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                val spin = rememberInfiniteTransition(label = "spin")
                val rot by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(18000), RepeatMode.Restart), label = "r")
                Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(76.dp).graphicsLayer { rotationZ = if (playing) rot else 0f }.clip(Cookie).background(p.onPriCont.copy(alpha = .16f)))
                    if (info.optString("avatar").isNotEmpty()) Avatar(info.optString("avatar"), 52.dp, live = playing)
                    else Icon(Ic.trend, null, Modifier.size(30.dp), tint = p.onPriCont)
                }
                Box(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Label(if (onKick) "En vivo en Kick" else if (playing) "En vivo ahora" else "En la tele", color = p.onPriCont.copy(alpha = .85f))
                    Num(info.optString("name").ifEmpty { channel.ifEmpty { "Nada abierto" } }, 26f, p.onPriCont)
                    Sub(
                        when {
                            channel.isEmpty() -> "Elige un canal abajo"
                            playing -> info.optString("game", "En vivo") + (if (info.optInt("viewers") > 0) " · " + fmtViewers(info.optInt("viewers")) + " espectadores" else "")
                            now.optString("foreground").let { it.isNotEmpty() && !it.contains("twitch") } -> "La tele está en otra app"
                            else -> "Sin video reproduciéndose"
                        },
                        color = p.onPriCont.copy(alpha = .8f),
                    )
                }
            }
        }
        Gap(14.dp)

        // ── captura de la tele ──
        Box(Modifier.fillMaxWidth().enter(1).aspectRatio(16f / 9f).clip(R28).background(p.card).tap(pressed = .98f) { app.sheet = Sheet.Shot }) {
            val shot = app.shot
            if (shot != null) Image(shot, "Captura de la tele", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else CenterBox(Modifier.fillMaxSize()) { Sub("Toca acá para capturar la tele", modifier = Modifier.padding(24.dp)) }
            Row(Modifier.align(Alignment.TopStart).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (playing) Pill("EN VIVO", p.live, Color.White)
                if (app.shotAt.isNotEmpty()) Pill("CAPTURA ${app.shotAt}", Color.Black.copy(alpha = .55f), Color.White)
            }
            if (app.shotLoading) {
                val t = rememberInfiniteTransition(label = "load")
                val a by t.animateFloat(.25f, .6f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = a)))
                CenterBox(Modifier.fillMaxSize()) { Pill("CAPTURANDO…", p.pri, p.onPri) }
            }
        }
        Gap(14.dp)
    }

    // ── Las otras teles (Hija 2.11+): qué muestra cada una; toca para pasar a manejarla ──
    s.optJSONObject("peers")?.let { peers ->
        val shown = peers.optJSONArray("others").objects()
        app.devices.filter { it.slot != app.activeSlot }.forEach { d ->
            val o = shown.firstOrNull { it.optString("id") == d.hid }
            Card(Modifier.fillMaxWidth().enter(2), onClick = { app.switchDevice(d.slot) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label("📺 " + d.name)
                        Gap(4.dp)
                        Sub(
                            if (o != null) "Muestra " + o.optString("ch") + (if (o.optString("pf") == "kick") " en Kick" else " en Twitch") else "Sin directo",
                            color = if (o != null) p.on else p.onVar, maxLines = 1,
                        )
                    }
                    Sub("Manejar ›", maxLines = 1)
                }
            }
            Gap(14.dp)
        }
    }

    // ── Tele compartida (Hija 2.7+): la tele está en uso o libre ──
    val pz = s.optJSONObject("pieza")
    if (pz != null && pz.optBoolean("enabled")) {
        Card(Modifier.fillMaxWidth().enter(2), color = if (pz.optBoolean("busy")) p.secCont.copy(alpha = if (p.wall) .92f else 1f) else p.card) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(if (pz.optBoolean("busy")) "📺 Tele en uso" else "📺 Tele compartida", color = if (pz.optBoolean("busy")) p.onSecCont else p.onVar)
                    Gap(4.dp)
                    Sub(
                        if (pz.optBoolean("busy")) "Alguien está usando la tele: el automático queda en pausa hasta que la apaguen."
                        else "Tele libre: el automático abre tus directos sin prender la pantalla.",
                        color = if (pz.optBoolean("busy")) p.onSecCont else p.on, maxLines = 3,
                    )
                    s.optJSONObject("guard")?.takeIf { it.optBoolean("enabled") }?.let { g ->
                        Gap(4.dp)
                        Sub("Memoria: máximo ${g.optInt("max", 3)} apps abiertas", color = if (pz.optBoolean("busy")) p.onSecCont else p.onVar, maxLines = 1)
                    }
                }
                if (pz.optBoolean("busy")) SmallButton("Está libre") { app.piezaFree() }
            }
        }
        Gap(14.dp)
    }

    // ── automático y despertador ──
    val a = s.optJSONObject("auto") ?: JSONObject()
    val autoOn = app.cfg("auto_enabled", a.optBoolean("enabled"))   // lo que tocaste, hasta que la tele confirme
    val al = s.optJSONObject("alarm") ?: JSONObject()
    val until = a.optLong("until")
    Row(Modifier.enter(2), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        StatTile(
            "Automático",
            when {
                !autoOn -> "Desactivado"
                a.optBoolean("paused") -> "En pausa"
                else -> "Activado"
            },
            when (if (!autoOn) "off" else a.optString("reason").ifEmpty { if (a.optBoolean("paused")) "manual" else "" }) {
                "off" -> "Toca para activarlo"
                "pieza_busy" -> "Tele en uso · se reanuda cuando quede libre"
                "pieza_wait" -> "Tele libre · toca para reanudar"
                "pieza_resume" -> "Tele libre · se reanuda en un minuto"
                "manual" -> "Uso manual" + (if (until > 0) " · se reanuda a las ${clock(until * 1000)}" else "") + " · toca para reanudar"
                else -> s.optJSONObject("peers")?.let { peersText(it) } ?: "Abre tus canales"
            },
            Modifier.weight(1f), size = 21f, trailing = Ic.auto,
            valueColor = if (autoOn && !a.optBoolean("paused")) p.on else p.onVar,
        ) { app.autoTile() }
        StatTile(
            "Despertador",
            if (al.optBoolean("enabled")) al.optString("time", "—") else "Desactivado",
            if (al.optBoolean("enabled")) al.optString("content", "Pluto TV") + (if (al.has("days") && al.alarmDays() != ALL_DAYS) " · " + daysText(al.alarmDays()) else "")
                + (if (pz?.optBoolean("enabled") == true) " · sin prender la tele" else "") else "Toca para configurar",
            Modifier.weight(1f), size = 21f, trailing = Ic.alarm,
            valueColor = if (al.optBoolean("enabled")) p.on else p.onVar,
        ) { app.sheet = Sheet.Alarm }
    }
    Gap(14.dp)

    // ── temperatura, RAM, disco (como Propinas / Créditos / Cupones) ──
    val sys = s.optJSONObject("sys")
    Row(Modifier.enter(3), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MiniTile("Temp.", if (temp.isNaN()) "—" else "${Math.round(temp)}°", if (temp.isNaN()) "sin dato" else "del chip", p.amber, Modifier.weight(1f)) { app.showSys = !app.showSys }
        val ramU = sys?.dbl("ram_used_mb"); val ramT = sys?.dbl("ram_total_mb")
        MiniTile("RAM", if (ramU != null && ramT != null && ramT > 0) "${Math.round(ramU / ramT * 100)}%" else "—", if (ramT != null) "de " + mb(ramT) else "sin dato", p.blue, Modifier.weight(1f)) { app.showSys = !app.showSys }
        val dU = sys?.dbl("disk_used_mb"); val dT = sys?.dbl("disk_total_mb")
        MiniTile("Disco", if (dU != null && dT != null && dT > 0) "${Math.round(dU / dT * 100)}%" else "—", if (dT != null && dU != null) mb(dT - dU) + " libre" else "sin dato", p.violet, Modifier.weight(1f)) { app.showSys = !app.showSys }
    }
    // tocar cualquiera de los tres despliega el detalle acá mismo (ya no está en Ajustes)
    androidx.compose.animation.AnimatedVisibility(
        app.showSys,
        enter = androidx.compose.animation.expandVertically(springSoft()) + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
    ) { Column { Gap(12.dp); SystemPanel(s) } }
    Gap(14.dp)

    // ── atajos ──
    Row(Modifier.enter(4), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ActionPill(Ic.apps, "Apps", p.vivid, Modifier.weight(1f)) { app.openApps(null) }
        ActionPill(Ic.music, "Música", Color(0xFF1F4E9A), Modifier.weight(1f), shape = Flower) { app.openApps("music") }
    }
    Gap(12.dp)
    Row(Modifier.enter(5), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ActionPill(Ic.upload, "Instalar", Color(0xFF8A3FA0), Modifier.weight(1f), shape = Cookie) { actions.pickApk() }
        ActionPill(Ic.remote, "Control", Color(0xFF0F6B5C), Modifier.weight(1f), shape = Clover) { app.tab = 2 }
    }
    Gap(12.dp)
    ActionPill(Ic.link, "Abrir un enlace", p.vivid, Modifier.fillMaxWidth().enter(5), shape = Flower) { app.sheet = Sheet.PegarEnlace }

    // ── mis canales ──
    val chans = s.optJSONArray("channels").objects().sortedByDescending { it.optBoolean("live") }
    Section("Mis canales", "Ver todos") { app.tab = 1 }
    if (chans.isEmpty()) Card(Modifier.fillMaxWidth()) { Sub("La lista está vacía. En Canales busca uno y toca «+ Lista».") }
    else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (c in chans) androidx.compose.runtime.key(c.optString("login").lowercase()) {
            val sel = channel.isNotEmpty() && c.optString("login").equals(channel, true)
            Column(
                Modifier.width(78.dp).enter(6).clip(RoundedCornerShape(24.dp)).background(if (sel) p.secCont else p.card)
                    .tap { app.openChannel(c.optString("login"), c.optString("name")) }.padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Avatar(c.optString("avatar"), 48.dp, live = c.optBoolean("live"), shape = if (sel) Cookie else androidx.compose.foundation.shape.CircleShape)
                Gap(8.dp)
                Text(c.optString("name"), color = if (sel) p.onSecCont else p.on, fontFamily = Fonts.semi, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }

    // ── últimos avisos ──
    Section("Últimos avisos")
    Card(Modifier.fillMaxWidth(), pad = 16.dp) {
        if (app.history.isEmpty()) Sub("Todavía no hay avisos. Acá vas a ver directos, reinicios y el despertador.")
        app.history.take(5).forEachIndexed { i, h ->
            if (i > 0) Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).size(1.dp).background(p.outlineVar.copy(alpha = .6f)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(h.optString("title"), color = p.on, fontFamily = Fonts.semi, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Sub(h.optString("text"), maxLines = 2)
                }
                Box(Modifier.width(10.dp))
                Text(clock(h.optLong("t") * 1000), color = p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun UpdateRow(app: AppState, title: String, sub: String, which: String, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.onSecCont, fontFamily = Fonts.semi, fontSize = 15.sp)
            Sub(if (app.updBusy == which) "Descargando… ${app.updProgress} %" else sub, color = p.onSecCont.copy(alpha = .8f), maxLines = 1)
        }
        SmallButton(if (which == "tv") "Actualizar" else "A la tele", onClick)
    }
}

@Composable
fun MiniTile(label: String, value: String, note: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(modifier, shape = R28, pad = 14.dp, onClick = onClick) {
        Label(label)
        Gap(6.dp)
        Num(value, 21f, color)
        Gap(2.dp)
        Sub(note, maxLines = 1)
    }
}

@Composable
fun tempColor(t: Double): Color {
    val p = LocalPal.current
    return when { t >= 80 -> p.live; t >= 65 -> p.amber; else -> p.ok }
}

/**
 * Estilo Mochy: la captura de la tele ocupa toda la tarjeta y se funde a negro abajo (como el reproductor de Mochy Music);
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
            if (playing) Pill("EN VIVO", p.live, Color.White)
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
                if (streak > 0) OutlineTag("🔥 $streak")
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
