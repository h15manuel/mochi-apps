package com.mochi.twitch

import android.app.TimePickerDialog
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.Normalizer

@Composable
fun ColumnScope.SheetContent(app: AppState, s: Sheet, actions: Actions) {
    when (s) {
        is Sheet.Apps -> AppsSheet(app, s, actions)
        is Sheet.AppInfo -> AppInfoSheet(app, s)
        is Sheet.Apk -> ApkSheet(app, s.info)
        Sheet.Alarm -> AlarmSheet(app)
        Sheet.Keyboard -> KeyboardSheet(app)
        Sheet.Shot -> ShotSheet(app)
        Sheet.PlutoPick -> PlutoSheet(app)
        is Sheet.Pair -> PairSheet(app, s)
        is Sheet.Tele -> TeleSheet(app, s)
        Sheet.Devices -> DevicesSheet(app)
        Sheet.AddAdb -> AddAdbSheet(app)
        Sheet.PegarEnlace -> EnlaceSheet(null, cerrar = { app.closeSheet() }, vincular = { app.openPair(give = false) })
        Sheet.Bot -> BotSheet(app)
        is Sheet.Novedades -> NovedadesSheet(app, s.app)
        is Sheet.Backup -> BackupSheet(app, s, actions)
    }
}

@Composable
internal fun SheetTitle(text: String) {
    val p = LocalPal.current
    Text(text, Modifier.padding(start = 6.dp, bottom = 14.dp), color = p.on, fontFamily = Fonts.display, fontSize = 24.sp)
}

@Composable
private fun Scroll(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), content = content)

// ── lista de apps ────────────────────────────────────────────────────────────
@Composable
private fun AppsSheet(app: AppState, s: Sheet.Apps, actions: Actions) {
    val p = LocalPal.current
    SheetTitle(if (s.kind == "music") "Música" else "Apps de la tele")
    if (s.kind != "music") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Instalar APK", Modifier.weight(1f), icon = Ic.upload, tonal = true) { actions.pickApk() }
            BigButton("Liberar caché", Modifier.weight(1f), icon = Ic.sweep, tonal = true) { app.freeCache(s.kind) }
        }
        Gap(10.dp)
    }
    val d = s.data
    if (d == null) { Sub("Cargando apps…", modifier = Modifier.padding(16.dp)); return }
    Sub("Libre en la tele: " + mb(d.dbl("free_mb")), modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
    val apps = d.optJSONArray("apps").objects()
    Scroll {
        if (apps.isEmpty()) Sub("No encontré apps", modifier = Modifier.padding(16.dp))
        apps.forEachIndexed { idx, a ->
            val sub = listOfNotNull(
                a.optString("version").takeIf { it.isNotEmpty() }?.let { "v$it" },
                a.dbl("size_mb")?.let { mb(it) },
                a.dbl("ram_mb")?.let { "RAM " + mb(it) },
            ).joinToString(" · ").ifEmpty { a.optString("package") }
            Row(
                Modifier.fillMaxWidth().enter(idx).clip(RoundedCornerShape(24.dp)).tap(pressed = .98f) { app.appInfo(s.kind, a.optString("package")) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(38.dp).clip(Cookie).background(p.secCont), contentAlignment = Alignment.Center) {
                    Icon(if (s.kind == "music") Ic.music else Ic.apps, null, Modifier.size(18.dp), tint = p.onSecCont)
                }
                Column(Modifier.weight(1f)) {
                    Text(a.optString("name"), color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Sub(sub, maxLines = 1)
                }
                if (a.dbl("ram_mb") != null) Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(p.ok))
            }
        }
    }
}

// ── ficha de una app ─────────────────────────────────────────────────────────
@Composable
private fun AppInfoSheet(app: AppState, s: Sheet.AppInfo) {
    val p = LocalPal.current
    val a = s.app
    SheetTitle(a.optString("name"))
    Scroll {
        val rows = listOf(
            "Versión" to a.optString("version"),
            "Peso total" to mb(a.dbl("size_mb")),
            "App · datos · caché" to mb(a.dbl("app_mb")) + " · " + mb(a.dbl("data_mb")) + " · " + mb(a.dbl("cache_mb")),
            "RAM" to if (a.optBoolean("running")) mb(a.dbl("ram_mb")) + " ahora · máx. " + mb(a.dbl("peak_mb")) else "No está abierta",
            "Último uso" to ago(a.optLong("last_used")),
            "Uso hoy · 7 días" to minutes(a.optInt("today_min")) + " · " + minutes(a.optInt("week_min")),
            "Instalada" to day(a.optLong("installed_at")),
            "Actualizada" to day(a.optLong("updated_at")),
            "Paquete" to a.optString("package"),
        )
        Card(Modifier.fillMaxWidth().enter(0), color = p.surfHigh, pad = 18.dp) {
            rows.forEachIndexed { i, (k, v) ->
                if (i > 0) Gap(10.dp)
                Row(Modifier.enter(i + 1)) {
                    Text(k, Modifier.weight(1f), color = p.onVar, fontFamily = Fonts.medium, fontSize = 15.sp)
                    Text(v, Modifier.weight(1.3f), color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp)
                }
            }
        }
        ControlIA(app, a.optString("package"))
        Gap(14.dp)
        var armed by remember(a.optString("package")) { mutableStateOf(false) }
        LaunchedEffect(armed) { if (armed) { delay(4000); armed = false } }
        Row(Modifier.enter(10), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (a.optBoolean("launchable")) BigButton("Abrir", Modifier.weight(1f), icon = Ic.play) { app.appDo(s.kind, a.optString("package"), "open") }
            if (a.optBoolean("running") && !a.optBoolean("protected")) BigButton("Detener", Modifier.weight(1f), icon = Ic.stop, tonal = true) { app.appDo(s.kind, a.optString("package"), "stop") }
        }
        Gap(10.dp)
        Row(Modifier.enter(11), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (a.optBoolean("can_uninstall")) BigButton(if (armed) "¿Seguro? Toca otra vez" else "Desinstalar", Modifier.weight(1f), danger = true) {
                if (!armed) armed = true else app.appDo(s.kind, a.optString("package"), "uninstall")
            }
            BigButton("‹ Apps", Modifier.weight(1f), tonal = true) { app.openApps(s.kind) }
        }
        if (a.optBoolean("protected")) Sub("Está protegida: no se detiene ni se desinstala desde aquí.", modifier = Modifier.padding(8.dp), maxLines = 3)
    }
}

/** «Control por IA» de una app: solo si el conector la maneja y la tele tiene Puente directo (Mochi Hija 3.5+). */
@Composable
private fun ControlIA(app: AppState, pkg: String) {
    if (pkg !in PuenteMama.APPS_IA || app.state?.optJSONObject("puente") == null) return
    val p = LocalPal.current
    val c = ctx()
    val slot = app.activeSlot
    var apps by remember(slot, pkg) { mutableStateOf(PuenteMama.apps(c, slot)) }
    Gap(14.dp)
    Card(Modifier.fillMaxWidth(), color = p.surfHigh, pad = 12.dp) {
        SettingRow("Control por IA", if (PuenteMama.claude(c, slot)) "Claude puede abrirla en esta tele" else "Falta activarlo en Ajustes › Control por IA") {
            MSwitch(pkg in apps) { on ->
                apps = if (on) apps + pkg else apps - pkg
                PuenteMama.setApps(c, slot, apps)
                PuenteMama.refirmarTodas(c)
            }
        }
    }
}

// ── qué trae una actualización ───────────────────────────────────────────────
@Composable
private fun NovedadesSheet(app: AppState, which: String) {
    val p = LocalPal.current
    val c = ctx()
    val hecha = which == "hecha"
    val rel = if (hecha) null else remember(which) { if (which == "tv") app.tvUpdate() else app.hijaUpdate() }
    if (!hecha && rel == null) { SheetTitle("Todo al día"); BigButton("Cerrar", Modifier.fillMaxWidth(), tonal = true) { app.closeSheet() }; return }
    val lista = remember(which) { if (rel == null) listOf(versionName(c) to Updater.propias(c)) else Updater.novedades(c, rel, app.state?.optString("version")) }
    SheetTitle(if (hecha) "Mochi TV se actualizó" else if (which == "tv") "Mochi TV ${rel!!.version}" else "Mochi Hija ${rel!!.version}")
    if (rel != null) Sub((if (which == "tv") "Para este celular" else "Para " + app.activeName) + " · " + rel.sizeMb.toString().replace('.', ',') + " MB", maxLines = 1, modifier = Modifier.padding(start = 6.dp, bottom = 12.dp))
    Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
        lista.ifEmpty { listOf((rel?.version ?: "") to emptyList()) }.forEach { (version, cambios) ->
            Card(Modifier.fillMaxWidth(), color = p.surfHigh, pad = 18.dp) {
                if (hecha || lista.size > 1) { Text("Versión $version", color = p.detalle, fontFamily = Fonts.title, fontSize = 15.sp); Gap(8.dp) }
                if (cambios.isEmpty()) Sub("Sin detalles")
                cambios.forEachIndexed { i, x ->
                    if (i > 0) Gap(8.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.padding(top = 7.dp)) { Dot(p.detalle) }
                        Text(x, Modifier.weight(1f), color = p.on, fontFamily = Fonts.medium, fontSize = 15.sp, lineHeight = 20.sp)
                    }
                }
            }
            Gap(10.dp)
        }
    }
    Gap(6.dp)
    if (hecha) BigButton("Listo", Modifier.fillMaxWidth()) { app.closeSheet() }
    else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("Ahora no", Modifier.weight(1f), tonal = true) { app.closeSheet() }
        BigButton("Actualizar", Modifier.weight(1.4f), icon = Ic.upload) { app.closeSheet(); if (which == "tv") app.updateTv() else app.updateHija() }
    }
}

// ── instalar APK en la tele ──────────────────────────────────────────────────
@Composable
private fun ApkSheet(app: AppState, a: JSONObject) {
    val p = LocalPal.current
    SheetTitle("Instalar en la tele")
    Card(Modifier.fillMaxWidth(), color = p.surfHigh, pad = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val icon = remember(a.optString("icon")) { decodeB64(a.optString("icon")) }
            if (icon != null) Image(icon, null, Modifier.size(56.dp).clip(Cookie), contentScale = ContentScale.Crop)
            else Box(Modifier.size(56.dp).clip(Cookie).background(p.secCont))
            Column(Modifier.weight(1f)) {
                Text(a.optString("name") + " " + a.optString("version"), color = p.on, fontFamily = Fonts.semi, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Sub(a.optString("package") + " · " + mb(a.dbl("size_mb")), maxLines = 1)
            }
        }
    }
    Gap(12.dp)
    val tv = a.optJSONObject("tv")
    val note = when {
        tv == null -> "Revisando qué tiene la tele…"
        tv.optBoolean("unknown") -> "No pude ver qué tiene la tele."
        !tv.optBoolean("installed") -> "No está en la tele: se instala nueva."
        tv.optLong("version_code") > a.optLong("version_code") -> "La tele tiene la ${tv.optString("version")}, más nueva: Android no deja volver atrás."
        tv.optLong("version_code") == a.optLong("version_code") -> "La tele ya tiene esta versión: se reinstala."
        else -> "La tele tiene la ${tv.optString("version")} → se actualiza a la ${a.optString("version")}."
    } + if (a.optString("package") == Updater.HIJA_PKG) " Mochi Hija se reinicia sola y te aviso cuando vuelva." else ""
    Sub(note, maxLines = 4, modifier = Modifier.padding(horizontal = 6.dp))
    if (a.optDouble("size_mb") > a.optDouble("telegram_max_mb", 20.0)) Sub("Pesa más de ${a.optInt("telegram_max_mb", 20)} MB: solo se puede mandar con el Wi‑Fi de casa.", modifier = Modifier.padding(6.dp), maxLines = 3)
    Gap(14.dp)
    val prog = app.apkProgress
    when {
        prog in 0..99 -> {
            Bar(prog / 100f)
            Gap(8.dp)
            Sub(if (prog < 99) "Enviando a la tele… $prog %" else "Instalando en la tele…")
        }
        prog == 100 || prog == -2 -> {
            Sub(app.apkResult ?: "", maxLines = 3, color = if (prog == -2) p.live else p.on)
            Gap(12.dp)
            BigButton(if (prog == 100) "Listo" else "Cerrar", Modifier.fillMaxWidth(), tonal = prog == -2) { app.closeSheet() }
        }
        else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Instalar en la tele", Modifier.weight(1.4f), icon = Ic.upload) { app.installApk() }
            BigButton("Cancelar", Modifier.weight(1f), tonal = true) { app.closeSheet() }
        }
    }
}

// ── despertador ──────────────────────────────────────────────────────────────
@Composable
private fun AlarmSheet(app: AppState) = Scroll { AlarmBody(app) }

@Composable
private fun AlarmBody(app: AppState) {
    val p = LocalPal.current
    val c = ctx()
    val al = app.state?.optJSONObject("alarm") ?: JSONObject()
    val d = app.alarmDraft
    var time by remember { mutableStateOf(d?.time ?: al.optString("time", "07:00")) }
    var url by remember { mutableStateOf(d?.url ?: al.optString("url")) }
    var on by remember { mutableStateOf(d?.on ?: al.optBoolean("enabled")) }
    var days by remember { mutableStateOf(d?.days ?: al.alarmDays()) }
    var volume by remember { mutableIntStateOf(d?.volume ?: al.optInt("volume", -1)) }
    val draft = { AlarmDraft(time, url, on, days, volume) }
    val plutoName by produceState<String?>(null, url) { value = if (Pluto.isPluto(url)) withContext(Dispatchers.IO) { Pluto.nameFor(c, url) } else null }
    SheetTitle("Despertador")
    val quiet = app.state?.optJSONObject("pieza")?.optBoolean("enabled") == true
    if (quiet) {
        Sub("Esta tele es compartida: a la hora elegida el contenido queda abierto, pero no se prende la tele ni se toca el volumen. Si alguien la está usando, no cambia nada.",
            maxLines = 5, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp))
    }
    SettingRow(if (quiet) "Abrir a esta hora" else "Prender la tele", (if (app.alarmExtras) daysText(days).replaceFirstChar { it.uppercase() } else "Todos los días") + " a esta hora", Ic.alarm) { MSwitch(on) { on = it } }
    Gap(6.dp)
    Card(Modifier.fillMaxWidth(), color = p.surfHigh, pad = 18.dp, onClick = {
        val parts = time.split(":")
        TimePickerDialog(c, { _, h, m -> time = String.format(java.util.Locale.US, "%02d:%02d", h, m) },
            parts.getOrNull(0)?.toIntOrNull() ?: 7, parts.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
    }) {
        Label("Hora")
        Num(time, 40f, p.on)
        Sub("Toca para cambiarla")
    }
    Gap(12.dp)
    if (app.alarmExtras) {
        // ── días ──
        Label("Días · " + daysText(days), modifier = Modifier.padding(start = 6.dp))
        Gap(8.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2 to "L", 3 to "M", 4 to "M", 5 to "J", 6 to "V", 7 to "S", 1 to "D").forEach { (dow, letter) ->
                val sel = dow in days
                Box(
                    Modifier.weight(1f).aspectRatio(1f).tap { days = if (sel) days - dow else days + dow }
                        .clip(if (sel) Cookie else RoundedCornerShape(50)).background(if (sel) p.pri else p.surfHigh),
                    contentAlignment = Alignment.Center,
                ) { Text(letter, color = if (sel) p.onPri else p.onVar, fontFamily = Fonts.title, fontSize = 15.sp) }
            }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("Todos") { days = ALL_DAYS }
            SmallButton("Lun a vie") { days = setOf(2, 3, 4, 5, 6) }
            SmallButton("Fin de semana") { days = setOf(1, 7) }
        }
        Gap(10.dp)
        // ── volumen de la TV ──
        SettingRow("Ajustar volumen de la TV", if (volume < 0) "No lo toca: queda como estaba" else "La TCL queda en $volume (por HDMI‑CEC)", Ic.volUp) {
            MSwitch(volume >= 0) { volume = if (it) 20 else -1 }
        }
        if (volume >= 0) {
            var v by remember { mutableIntStateOf(volume) }
            MSlider("Volumen", v, 0..100, "", { v = it }) { volume = v }
            if (app.canTestVolume) Text(
                "Probar este volumen ahora en la TV", Modifier.fillMaxWidth().tap { app.testVolume(v) }.padding(8.dp),
                color = p.pri, fontFamily = Fonts.semi, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        Gap(12.dp)
    }
    Label("Qué abrir", modifier = Modifier.padding(start = 6.dp))
    Gap(8.dp)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.surfHigh).heightIn(min = 58.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (url.isEmpty()) Text("Enlace de YouTube, YouTube Music o Pluto TV", color = p.onVar, fontFamily = Fonts.medium, fontSize = 16.sp)
            BasicTextField(
                url, { url = it }, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = TextStyle(color = p.on, fontFamily = Fonts.medium, fontSize = 16.sp), cursorBrush = SolidColor(p.pri),
            )
        }
    }
    Sub("Se va a abrir: " + kindOf(url.trim()) + (plutoName?.let { " · $it" } ?: ""), modifier = Modifier.padding(start = 6.dp, top = 6.dp))
    Gap(10.dp)
    BigButton("Elegir canal de Pluto TV", Modifier.fillMaxWidth(), icon = Ic.tv, tonal = true) {
        app.alarmDraft = draft(); app.loadPluto(); app.sheet = Sheet.PlutoPick
    }
    Gap(16.dp)
    BigButton("Guardar", Modifier.fillMaxWidth().height(58.dp), icon = Ic.check) { app.saveAlarm(time, url.trim(), on, days, volume) }
    Gap(10.dp)
    BigButton("Probar canal", Modifier.fillMaxWidth().height(54.dp), icon = Ic.play, tonal = true) { app.testAlarmLink(url.trim()) }
    Gap(4.dp)
    Text(
        "Probar el despertador completo (prende la TCL)", Modifier.fillMaxWidth().tap { app.alarmTest() }.padding(10.dp),
        color = p.pri, fontFamily = Fonts.semi, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

private fun kindOf(u: String): String {
    val l = u.lowercase()
    return when {
        l.isEmpty() -> "Pluto TV (inicio)"
        "music.youtube.com" in l -> "YouTube Music"
        "youtube.com" in l || "youtu.be" in l -> "YouTube"
        "pluto.tv" in l -> "Pluto TV"
        else -> "Enlace no reconocido"
    }
}

// ── vincular con código ──────────────────────────────────────────────────────
@Composable
private fun PairSheet(app: AppState, s: Sheet.Pair) = Scroll {
    val p = LocalPal.current
    var addr by remember { mutableStateOf(s.address ?: "") }
    var code by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(s.add) }
    var newName by remember { mutableStateOf("") }
    var botToken by remember { mutableStateOf("") }
    // Al abrir: buscar la tele en el Wi‑Fi (mDNS + recorrer la red). No hace falta escribir la IP.
    androidx.compose.runtime.LaunchedEffect(Unit) { app.scanTeles() }
    SheetTitle(if (!s.give) "Traer las claves desde mi tele" else if (add) "Agregar otra tele" else "Vincular tele nueva")
    Sub(
        if (s.give) "En la tele nueva, Mochi Hija muestra un código de 6 números. Mochi TV la busca sola en tu Wi‑Fi."
        else "En tu tele, abre Mochi Hija y toca «Vincular un celular». Mochi TV la busca sola en tu Wi‑Fi.",
        maxLines = 4, modifier = Modifier.padding(horizontal = 6.dp),
    )
    Gap(12.dp)
    if (s.give) {
        Segmented(listOf("Es otra tele" to Ic.add, "Reemplaza a " + app.devices.first().name to Ic.refresh), if (add) 0 else 1) { add = it == 0 }
        Gap(8.dp)
        Sub(
            if (add) "Se suma a tu lista con su propio bot y su propia clave: las dos teles no se pisan. Después eliges cuál manejar arriba, en Inicio."
            else "La tele nueva recibe las mismas claves que " + app.devices.first().name + " (para cuando cambias un aparato por otro).",
            maxLines = 4, modifier = Modifier.padding(horizontal = 6.dp),
        )
        Gap(12.dp)
        if (add) {
            Label("Nombre", modifier = Modifier.padding(start = 6.dp))
            Gap(6.dp)
            Field(newName, "TV-Box", androidx.compose.ui.text.input.KeyboardType.Text) { newName = it.take(40) }
            Gap(10.dp)
            Label("Token del bot de esta tele", modifier = Modifier.padding(start = 6.dp))
            Gap(6.dp)
            Field(botToken, "123456789:ABC… (de @BotFather)", androidx.compose.ui.text.input.KeyboardType.Password, password = true) { botToken = it.trim() }
            Gap(6.dp)
            Sub("Queda solo en este celular y en la tele, cifrado. Agrega ese bot como administrador del canal privado. Sin token funciona solo por Wi‑Fi.", maxLines = 4, modifier = Modifier.padding(horizontal = 6.dp))
            Gap(12.dp)
        }
    }
    // teles encontradas en el Wi‑Fi que esperan este tipo de vinculación
    val want = if (s.give) "recibir" else "entregar"
    val found = app.teles.values.filter { it.mode == want }.sortedBy { it.address }
    // una sola tele encontrada: queda elegida sola
    androidx.compose.runtime.LaunchedEffect(found.map { it.address }) {
        if (addr.isEmpty() && found.size == 1) addr = found[0].address
    }
    val chosen = found.firstOrNull { it.address == addr }
    if (found.isNotEmpty()) {
        Label(if (found.size == 1) "Tele encontrada" else "Elige la tele", modifier = Modifier.padding(start = 6.dp))
        Gap(6.dp)
        found.forEach { t ->
            val sel = addr == t.address
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (sel) p.secCont else p.surfHigh).tap { addr = t.address }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Ic.tv, null, Modifier.size(24.dp), tint = if (sel) p.onSecCont else p.on)
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(t.name.ifEmpty { "Mochi Hija" }, color = if (sel) p.onSecCont else p.on, fontFamily = Fonts.semi, fontSize = 16.sp, maxLines = 1)
                    Sub(t.address.substringBefore(':'), color = if (sel) p.onSecCont else p.onVar, maxLines = 1)
                }
                if (sel) Icon(Ic.check, null, Modifier.size(20.dp), tint = p.onSecCont)
            }
            Gap(6.dp)
        }
        Gap(6.dp)
    } else {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.surfHigh).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(if (app.scanning) Ic.search else Ic.tv, null, Modifier.size(22.dp), tint = p.on)
            Sub(
                if (app.scanning) "Buscando la tele en el Wi‑Fi…"
                else "No encontré ninguna tele mostrando un código. Revisa que esté en el mismo Wi‑Fi y con el código en pantalla.",
                color = p.on, maxLines = 3, modifier = Modifier.weight(1f),
            )
        }
        Gap(8.dp)
        if (!app.scanning) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Buscar de nuevo", Modifier.weight(1f), icon = Ic.refresh, tonal = true) { app.scanTeles() }
                BigButton(if (manual) "Ocultar IP" else "Escribir la IP", Modifier.weight(1f), tonal = true) { manual = !manual }
            }
            Gap(10.dp)
        }
    }
    if (manual && found.isEmpty()) {
        Label("IP de la tele (la muestra en pantalla)", modifier = Modifier.padding(start = 6.dp))
        Gap(6.dp)
        Field(addr, "192.168.1.x", androidx.compose.ui.text.input.KeyboardType.Uri) { addr = it.trim() }
        Gap(12.dp)
    }
    Label(if (chosen != null && chosen.name.isNotEmpty()) "Código de " + chosen.name else "Código de la tele", modifier = Modifier.padding(start = 6.dp))
    Gap(6.dp)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.surfHigh).height(72.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (code.isEmpty()) Text("000 000", color = p.onVar.copy(alpha = .5f), fontFamily = Fonts.number, fontSize = 34.sp)
            BasicTextField(
                code, { v -> code = v.filter { it.isDigit() }.take(6) }, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = TextStyle(color = p.on, fontFamily = Fonts.number, fontSize = 34.sp, letterSpacing = 6.sp),
                cursorBrush = SolidColor(p.pri),
                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            )
        }
    }
    Gap(14.dp)
    app.pairMsg?.let { Sub(it, color = if (app.pairDone) p.ok else p.on, maxLines = 5, modifier = Modifier.padding(horizontal = 6.dp)); Gap(10.dp) }
    if (app.pairDone) BigButton("Listo", Modifier.fillMaxWidth().height(56.dp), icon = Ic.check) { app.sheet = null }
    else BigButton(if (app.pairBusy) "Vinculando…" else if (addr.isBlank()) "Esperando la tele…" else "Vincular", Modifier.fillMaxWidth().height(56.dp), icon = Ic.link,
        enabled = !app.pairBusy && code.length == 6 && addr.isNotBlank()) { app.pair(s.give, addr, code, s.give && add, newName, botToken) }
    Gap(8.dp)
    Sub("Las claves viajan cifradas solo por el Wi‑Fi de casa. El código vence a los 5 minutos y cambia después de 3 intentos fallidos.", maxLines = 4, modifier = Modifier.padding(horizontal = 6.dp))
}

// ── elegir qué aparato manejar ───────────────────────────────────────────────
@Composable
private fun DevicesSheet(app: AppState) = Scroll {
    val p = LocalPal.current
    val control = app.tab == 2
    SheetTitle("¿Qué tele manejas?")
    app.devices.forEach { d ->
        val sel = d.slot == app.activeSlot && (!control || app.adbTarget == null)
        Card(Modifier.fillMaxWidth(), color = if (sel) p.sel else p.surfHigh, pad = 16.dp, onClick = {
            app.sheet = null
            if (control) app.selectTarget("")
            app.switchDevice(d.slot)
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.tv, null, tint = if (sel) p.onSel else p.onVar, modifier = Modifier.size(24.dp))
                Box(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.name, color = if (sel) p.onSel else p.on, fontFamily = Fonts.title, fontSize = 18.sp)
                    Sub(if (sel) "La que manejas ahora" else "Mochi Hija", color = if (sel) p.onSel else p.onVar, maxLines = 1)
                }
                SmallButton("Nombre") { app.sheet = Sheet.Tele(d.slot) }
            }
        }
        Gap(8.dp)
    }
    if (control && app.adbDevices.isNotEmpty()) {
        Gap(8.dp)
        Label("Otros aparatos (solo control remoto por ADB)", modifier = Modifier.padding(start = 6.dp))
        Gap(8.dp)
        app.adbDevices.forEach { d ->
            var armed by remember(d.id) { mutableStateOf(false) }
            val sel = app.ctrlTarget == d.id
            Card(Modifier.fillMaxWidth(), color = if (sel) p.sel else p.surfHigh, pad = 16.dp, onClick = { app.selectTarget(d.id); app.sheet = null }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.remote, null, tint = if (sel) p.onSel else p.onVar, modifier = Modifier.size(24.dp))
                    Box(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, color = if (sel) p.onSel else p.on, fontFamily = Fonts.title, fontSize = 18.sp)
                        Sub(d.id, color = if (sel) p.onSel else p.onVar, maxLines = 1)
                    }
                    SmallButton(if (armed) "¿Seguro?" else "Quitar") { if (armed) app.removeAdb(d) else armed = true }
                }
            }
            Gap(8.dp)
        }
    }
    if (control) {
        Gap(8.dp)
        BigButton("Agregar un aparato por ADB", Modifier.fillMaxWidth(), icon = Ic.remote, tonal = true) { app.sheet = Sheet.AddAdb }
    }
}

// ── una tele de la lista: nombre y quitar ────────────────────────────────────
@Composable
private fun TeleSheet(app: AppState, s: Sheet.Tele) = Scroll {
    val p = LocalPal.current
    val d = app.devices.firstOrNull { it.slot == s.slot }
    if (d == null) { SheetTitle("Tele"); return@Scroll }
    var name by remember { mutableStateOf(d.name) }
    var armed by remember { mutableStateOf(false) }
    SheetTitle(d.name)
    Label("Nombre", modifier = Modifier.padding(start = 6.dp))
    Gap(6.dp)
    Field(name, "Nombre de la tele", androidx.compose.ui.text.input.KeyboardType.Text) { name = it.take(40) }
    Gap(12.dp)
    BigButton("Guardar nombre", Modifier.fillMaxWidth().height(56.dp), icon = Ic.check, enabled = name.isNotBlank() && name != d.name) {
        app.renameDevice(d.slot, name); app.sheet = null; app.snack("Nombre guardado ✦")
    }
    Gap(10.dp)
    if (d.slot != Transport.MAIN) {
        BigButton(if (armed) "¿Seguro? Toca otra vez" else "Quitar de Mochi TV", Modifier.fillMaxWidth(), danger = true, tonal = true) {
            if (!armed) armed = true else app.removeDevice(d.slot)
        }
        Gap(6.dp)
        Sub("Mochi TV olvida sus claves. La tele sigue funcionando sola (automático, tele compartida, su bot).", color = p.onVar, maxLines = 3, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

// ── agregar otro aparato por ADB ─────────────────────────────────────────────
@Composable
private fun AddAdbSheet(app: AppState) = Scroll {
    val p = LocalPal.current
    var ip by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("5555") }
    androidx.compose.runtime.LaunchedEffect(Unit) { app.adbMsg = null }
    SheetTitle("Agregar otro aparato")
    Sub(
        "Para manejar otra tele (por ejemplo la TCL) con el control y el touchpad. En esa tele: Opciones de desarrollador → activa la depuración por red (ADB). Su IP está en Ajustes → Red.",
        maxLines = 6, modifier = Modifier.padding(horizontal = 6.dp),
    )
    Gap(12.dp)
    Label("IP de la tele", modifier = Modifier.padding(start = 6.dp))
    Gap(6.dp)
    Field(ip, "192.168.1.x", androidx.compose.ui.text.input.KeyboardType.Uri) { ip = it.trim() }
    Gap(10.dp)
    Label("Puerto", modifier = Modifier.padding(start = 6.dp))
    Gap(6.dp)
    Field(port, "5555", androidx.compose.ui.text.input.KeyboardType.Number) { v -> port = v.filter { it.isDigit() }.take(5) }
    Gap(14.dp)
    app.adbMsg?.let { Sub(it, color = p.on, maxLines = 5, modifier = Modifier.padding(horizontal = 6.dp)); Gap(10.dp) }
    BigButton(if (app.adbBusy) "Conectando…" else "Conectar y guardar", Modifier.fillMaxWidth().height(56.dp), icon = Ic.link,
        enabled = !app.adbBusy && ip.isNotBlank()) { app.addAdb(ip, port) }
    Gap(8.dp)
    val fp = remember { app.adbFingerprint }
    Sub(
        "Solo funciona en el Wi‑Fi de casa. La tele va a mostrar la huella de la llave de este celular" + (if (fp.isNotEmpty()) ":\n$fp" else "") +
            "\nLa llave queda guardada cifrada en este celular y viaja en tu copia cifrada.",
        maxLines = 6, modifier = Modifier.padding(horizontal = 6.dp),
    )
}

// ── 5.4: bot de Mochi TV ─────────────────────────────────────────────────────
@Composable
private fun BotSheet(app: AppState) = Scroll {
    val p = LocalPal.current
    var token by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf(app.transport.anyChannel().let { if (it == 0L) "" else it.toString() }) }
    androidx.compose.runtime.LaunchedEffect(Unit) { app.botMsg = null }
    SheetTitle("Bot de Mochi TV")
    Sub(
        (if (app.transport.telegramReady()) "Ya hay un bot guardado. Si pones otro, reemplaza al actual. " else "") +
            "Es el bot del celular (no el de la tele): deja las órdenes en el canal privado y lee las respuestas y avisos. Sin él, Mochi TV funciona solo en el Wi‑Fi de casa.",
        maxLines = 6, modifier = Modifier.padding(horizontal = 6.dp),
    )
    Gap(12.dp)
    Label("Token del bot", modifier = Modifier.padding(start = 6.dp))
    Gap(6.dp)
    Field(token, "123456789:ABC… (de @BotFather)", androidx.compose.ui.text.input.KeyboardType.Password, password = true) { token = it.trim() }
    Gap(10.dp)
    Label("Canal privado", modifier = Modifier.padding(start = 6.dp))
    Gap(6.dp)
    Field(channel, "-100…", androidx.compose.ui.text.input.KeyboardType.Text) { v -> channel = v.filter { it.isDigit() || it == '-' }.take(20) }
    Gap(14.dp)
    app.botMsg?.let { Sub(it, color = p.on, maxLines = 5, modifier = Modifier.padding(horizontal = 6.dp)); Gap(10.dp) }
    BigButton(if (app.botBusy) "Probando…" else "Probar y guardar", Modifier.fillMaxWidth().height(56.dp), icon = Ic.key,
        enabled = !app.botBusy && token.isNotBlank() && channel.isNotBlank()) { app.saveBot(token, channel) }
    Gap(8.dp)
    Sub(
        "Antes de guardarlo se revisa con Telegram que el token valga y que el bot sea administrador del canal. Queda cifrado en este celular y viaja en tu copia cifrada.",
        maxLines = 5, modifier = Modifier.padding(horizontal = 6.dp),
    )
}

@Composable
internal fun Field(value: String, hint: String, type: androidx.compose.ui.text.input.KeyboardType, password: Boolean = false, onChange: (String) -> Unit) {
    val p = LocalPal.current
    // el fondo va dentro del campo: así toda la píldora se puede tocar y TalkBack lee la pista cuando está vacío
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true,
        textStyle = TextStyle(color = p.on, fontFamily = Fonts.medium, fontSize = 16.sp), cursorBrush = SolidColor(p.pri),
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        decorationBox = { campo ->
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.surfHigh).heightIn(min = 56.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, color = p.onVar, fontFamily = Fonts.medium, fontSize = 16.sp)
                campo()
            }
        },
    )
}

// ── copia cifrada con contraseña ─────────────────────────────────────────────
@Composable
private fun BackupSheet(app: AppState, s: Sheet.Backup, actions: Actions) = Scroll {
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    SheetTitle(if (s.export) "Exportar copia cifrada" else "Importar copia cifrada")
    Sub(
        if (s.export) "Guarda en un archivo todas las claves de este celular (bot de Mochi TV, Twitch, GitHub y las claves de la tele), cifradas con una contraseña tuya. Sirve para dejar listo un celular nuevo."
        else "Elige el archivo de la copia y escribe su contraseña. Se cargan todas las claves en este celular.",
        maxLines = 6, modifier = Modifier.padding(horizontal = 6.dp),
    )
    Gap(12.dp)
    // 5.1: las copias nuevas piden 12 caracteres; para importar alcanza con 10 (las copias viejas se hicieron así)
    val minPass = if (s.export) Vincular.MIN_PASS else 10
    Field(pass, if (s.export) "Contraseña (mínimo $minPass caracteres)" else "Contraseña de la copia", androidx.compose.ui.text.input.KeyboardType.Password, password = true) { pass = it }
    if (s.export) { Gap(8.dp); Field(again, "Repite la contraseña", androidx.compose.ui.text.input.KeyboardType.Password, password = true) { again = it } }
    Gap(14.dp)
    val ok = pass.length >= minPass && (!s.export || pass == again)
    BigButton(if (s.export) "Elegir dónde guardar" else "Elegir el archivo", Modifier.fillMaxWidth().height(56.dp), icon = if (s.export) Ic.upload else Ic.key, enabled = ok) {
        app.backupPass = pass.toCharArray()
        if (s.export) actions.saveBackup() else actions.openBackup()
    }
    if (s.export) { Gap(8.dp); Sub("Sin la contraseña la copia no se puede abrir: no hay forma de recuperarla.", maxLines = 3, modifier = Modifier.padding(horizontal = 6.dp)) }
}

// ── elegir canal de Pluto TV ─────────────────────────────────────────────────
@Composable
private fun PlutoSheet(app: AppState) {
    val p = LocalPal.current
    var q by remember { mutableStateOf("") }
    SheetTitle("Canales de Pluto TV")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(p.surfHigh).height(50.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.search, null, Modifier.size(20.dp), tint = p.onVar)
        Box(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) Text("Buscar canal", color = p.onVar, fontFamily = Fonts.medium, fontSize = 15.sp)
            BasicTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = TextStyle(color = p.on, fontFamily = Fonts.medium, fontSize = 15.sp), cursorBrush = SolidColor(p.pri))
        }
    }
    Gap(10.dp)
    val list = app.plutoList
    when {
        app.plutoError != null -> Sub(app.plutoError!!, color = p.live, modifier = Modifier.padding(8.dp), maxLines = 3)
        list == null -> Sub("Cargando canales…", modifier = Modifier.padding(8.dp))
        else -> {
            val key = Pluto.slugify(q)
            val shown = if (key.isEmpty()) list else list.filter { Pluto.slugify(it.name).contains(key) || Pluto.slugify(it.category).contains(key) }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                items(shown, key = { it.id }) { ch ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).tap(pressed = .98f) {
                            val d = app.alarmDraft
                            app.alarmDraft = (d ?: AlarmDraft("07:00", "", true)).copy(url = Pluto.urlFor(ch.id))
                            app.sheet = Sheet.Alarm
                        }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(52.dp, 36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF15131A)), contentAlignment = Alignment.Center) {
                            if (ch.logo.isNotEmpty()) NetImage(ch.logo, Modifier.size(46.dp, 30.dp), maxSide = 120)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(ch.name, color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Sub((if (ch.number > 0) "${ch.number} · " else "") + ch.category, maxLines = 1)
                        }
                    }
                }
            }
            if (shown.isEmpty()) Sub("Sin resultados", modifier = Modifier.padding(8.dp))
        }
    }
    Gap(8.dp)
    BigButton("‹ Despertador", Modifier.fillMaxWidth(), tonal = true) { app.sheet = Sheet.Alarm }
}

// ── escribir en la tele ──────────────────────────────────────────────────────
@Composable
private fun KeyboardSheet(app: AppState) {
    val p = LocalPal.current
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(200); try { focus.requestFocus() } catch (e: Exception) { } }
    val send = {
        if (text.isNotEmpty()) {
            val plain = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            app.touch("t $plain")
            app.snack("Escrito en la tele")
        }
        app.sheet = null
    }
    SheetTitle("Escribir en la tele")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(p.surfHigh).height(60.dp).padding(start = 22.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text("Texto (sin tildes)", color = p.onVar, fontFamily = Fonts.medium, fontSize = 17.sp)
            BasicTextField(
                text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                textStyle = TextStyle(color = p.on, fontFamily = Fonts.medium, fontSize = 17.sp), cursorBrush = SolidColor(p.pri),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
            )
        }
        Box(Modifier.size(46.dp).tap { send() }.clip(RoundedCornerShape(50)).background(p.pri), contentAlignment = Alignment.Center) {
            Icon(Ic.send, "Enviar", Modifier.size(22.dp), tint = p.onPri)
        }
    }
    Gap(8.dp)
}

// ── la tele en grande ────────────────────────────────────────────────────────
@Composable
private fun ShotSheet(app: AppState) {
    val p = LocalPal.current
    SheetTitle("La tele ahora")
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(R28).background(Color.Black)) {
        val shot = app.shot
        if (shot != null) Image(shot, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else CenterBox(Modifier.fillMaxSize()) { Sub("Sin captura todavía", color = Color.White) }
        if (app.shotLoading) CenterBox(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .4f))) { Pill("CAPTURANDO…", p.pri, p.onPri) }
    }
    Gap(10.dp)
    Sub(if (app.shotAt.isNotEmpty()) "Captura de las ${app.shotAt}" else "", modifier = Modifier.padding(start = 6.dp))
    Gap(12.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("Nueva captura", Modifier.weight(1f), icon = Ic.cam, enabled = !app.shotLoading) { app.loadShot() }
        BigButton("Cerrar", Modifier.width(130.dp), tonal = true) { app.sheet = null }
    }
}
