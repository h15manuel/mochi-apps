package com.casita.tele

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
fun SettingsScreen(act: MainActivity, actions: Actions) {
    val p = LocalPal.current
    val app = act.app
    val s = app.state ?: return
    val look = act.look
    val a = s.optJSONObject("auto") ?: JSONObject()
    val al = s.optJSONObject("alarm") ?: JSONObject()
    val shiz = s.optJSONObject("shizuku") ?: JSONObject()

    // ── la tele ──
    Section(Ic.tv, "La tele", (if (a.optBoolean("enabled")) "Automático encendido" else "Automático apagado") + " · " + (if (al.optBoolean("enabled")) "despertador " + al.optString("time") else "sin despertador")) {
        val until = a.optLong("until")
        SettingRow(
            "Twitch automático",
            if (a.optBoolean("enabled") && a.optBoolean("paused")) "Esperando" + (if (until > 0) " hasta las ${clock(until * 1000)}" else "") + " porque abriste algo a mano"
            else "Abre tus canales cuando empiezan",
            Ic.auto,
        ) { MSwitch(a.optBoolean("enabled")) { app.setFlag("auto_enabled", it, if (it) "Twitch automático encendido" else "Twitch automático apagado") } }
        SettingRow("Captura al abrir un canal", "Guarda una foto de la tele al abrir", Ic.cam) {
            MSwitch(s.optBoolean("captures")) { app.setFlag("screenshot_enabled", it) }
        }
        SettingRow(
            "Despertador",
            if (al.optBoolean("enabled")) al.optString("time") + " · " + daysText(al.alarmDays()) + " · " + al.optString("content") else "Apagado · tocá para configurarlo",
            Ic.alarm, onClick = { app.sheet = Sheet.Alarm },
        ) { MSwitch(al.optBoolean("enabled")) { app.setFlag("pluto_alarm_enabled", it) } }
        SettingRow(
            "Shizuku",
            if (shiz.optBoolean("ok")) "Conectado · ${shiz.opt("ms") ?: "?"} ms por orden" else "No responde · tocá para reparar",
            Ic.key, onClick = { app.checkShizuku() },
        ) { Box(Modifier.size(12.dp).clip(CircleShape).background(if (shiz.optBoolean("ok")) p.ok else p.live)) }
        SettingRow("Apps de la tele", "Abrir, ver peso y RAM, instalar APK", Ic.apps, onClick = { app.openApps(null) })
    }
    Gap(16.dp)

    // ── sistema ──
    val hist0 = s.optJSONObject("temp")?.optJSONArray("history")
    val lastTemp = hist0?.optJSONArray(hist0.length() - 1)?.optDouble(1)
    Section(Ic.chip, "Sistema", if (lastTemp != null && !lastTemp.isNaN()) "${Math.round(lastTemp)} °C ahora" else "Temperatura, RAM y almacenamiento") {
        val hist = s.optJSONObject("temp")?.optJSONArray("history")
        val pts = (0 until (hist?.length() ?: 0)).mapNotNull { i -> hist!!.optJSONArray(i)?.let { it.optDouble(0) to it.optDouble(1) } }
        if (pts.isNotEmpty()) {
            val last = pts.last().second
            val peak = pts.maxOf { it.second }
            Row(verticalAlignment = Alignment.Bottom) {
                Num("${Math.round(last)} °C", 32f, tempColor(last))
                Fill()
                Sub("máx. ${Math.round(peak)} °C\núltima hora", maxLines = 2)
            }
            Gap(8.dp)
            Spark(pts)
            Gap(6.dp)
            Bar(((last - 40) / 48).toFloat(), tempColor(last))
            Gap(4.dp)
            Row { Sub("40 °C"); Fill(); Sub("se frena a los 88 °C") }
        } else Sub("Todavía no hay temperatura")
        val sys = s.optJSONObject("sys")
        if (sys != null && sys.optDouble("ram_total_mb") > 0) {
            Gap(18.dp)
            UsageRow("Memoria RAM", sys.optDouble("ram_used_mb"), sys.optDouble("ram_total_mb"), p.blue)
            Gap(14.dp)
            UsageRow("Almacenamiento", sys.optDouble("disk_used_mb"), sys.optDouble("disk_total_mb"), p.violet)
        }
    }
    Gap(16.dp)

    // ── apariencia (igual que Cajita) ──
    Section(Ic.palette, "Apariencia", "Tema, color y tamaño") {
        Label("Tema")
        Gap(10.dp)
        val modes = listOf("system", "light", "dark")
        Segmented(listOf("Sistema" to Ic.autoMode, "Claro" to Ic.sun, "Oscuro" to Ic.moon), modes.indexOf(look.mode).coerceAtLeast(0)) {
            act.changeLook(look.copy(mode = modes[it]))
        }
        Gap(14.dp)
        SettingRow("Material You", "Toma los colores de tu fondo de pantalla de Android") {
            MSwitch(look.materialYou) { act.changeLook(look.copy(materialYou = it)) }
        }
        Gap(6.dp)
        Label("Color")
        Gap(12.dp)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            COLORS.toList().chunked(5).forEachIndexed { row, hues ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (j in 0 until 5) {
                        val i = row * 5 + j
                        if (j >= hues.size) { Box(Modifier.weight(1f)); continue }
                        val h = hues[j]
                        val sel = i == look.color && !look.materialYou
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).tap(strong = true) { act.changeLook(look.copy(color = i, materialYou = false)) }
                                .then(if (sel) Modifier.border(3.dp, p.on, CircleShape) else Modifier)
                                .padding(if (sel) 5.dp else 0.dp).clip(CircleShape).background(hsl(h, 62, 58)),
                            contentAlignment = Alignment.Center,
                        ) { if (sel) Icon(Ic.check, null, Modifier.size(22.dp), tint = Color.White) }
                    }
                }
            }
        }
        Gap(8.dp)
        var ui by remember(look.ui) { mutableIntStateOf(look.ui) }
        MSlider("Tamaño de la interfaz", ui, 70..120, "%", { ui = it }) { act.changeLook(look.copy(ui = ui)) }
        Sub("Achica o agranda todo: letras, íconos y tarjetas.")
    }
    Gap(16.dp)

    // ── fondo de pantalla ──
    Section(Ic.image, "Fondo de pantalla", if (act.wall != null) "Con foto" else "Sin foto") {
        Text("Poné una foto detrás de la app. El corazón de arriba la muestra completa.", color = p.on, fontFamily = Fonts.body, fontSize = 15.sp, lineHeight = 21.sp)
        Gap(14.dp)
        val w = act.wall
        if (w != null) {
            Image(w, null, Modifier.fillMaxWidth().height(130.dp).clip(R28), contentScale = ContentScale.Crop)
            Gap(14.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("Cambiar", Modifier.weight(1f), tonal = true) { actions.pickWall() }
            BigButton("Quitar", Modifier.weight(1f).border(1.5.dp, p.outline, androidx.compose.foundation.shape.RoundedCornerShape(50)), tonal = true, enabled = w != null) { act.clearWall() }
        }
        if (w != null) {
            var dim by remember(look.dim) { mutableIntStateOf(look.dim) }
            MSlider("Oscurecer", dim, 0..90, "%", { dim = it }) { act.changeLook(look.copy(dim = dim)) }
            var blur by remember(look.blur) { mutableIntStateOf(look.blur) }
            MSlider("Desenfoque", blur, 0..25, "", { blur = it }) { act.changeLook(look.copy(blur = blur)) }
        }
    }
    Gap(16.dp)

    // ── cuenta y versión ──
    Section(Ic.info, "Acerca de", "Mochi TV " + versionName(act) + " · Hija " + s.optString("version", "—").removePrefix("hija ")) {
        SettingRow("Twitch", if (app.twitchUser) "Cuenta conectada · ves tus seguidos en Canales" else "Sin cuenta · tocá para conectar", Ic.person,
            onClick = if (app.twitchUser) null else ({ app.tab = 1; app.twitchLogin() }))
        SettingRow("Mochi TV", "Versión " + versionName(act) + " · protocolo $PROTO", Ic.heart)
        SettingRow("Mochi Hija", "Versión " + s.optString("version", "—") + " · protocolo " + s.optInt("proto", 0) + " · " + (if (app.route == "wifi") "por Wi‑Fi" else "por Telegram"), Ic.tv)
    }
    Gap(16.dp)

    // ── vincular y claves ──
    val tr = app.transport
    Section(Ic.link, "Vincular", "Teles nuevas y celulares nuevos") {
        val bundle = Vincular.teleBundle(tr)
        Sub(
            "Tele: " + tr.lanAddress().ifEmpty { "sin dirección" } +
                " · Fuera de casa: " + (if (tr.telegramReady()) "sí" else "no (falta el bot de Mochi TV)") +
                " · Claves de la tele guardadas: " + (if (bundle.optString("telegram_token").isNotEmpty()) "sí" else "no"),
            maxLines = 4,
        )
        Gap(6.dp)
        SettingRow("Vincular tele nueva", "La tele nueva muestra un código: Mochi TV la encuentra sola en el Wi‑Fi", Ic.tv, onClick = { app.openPair(give = true) })
        SettingRow("Traer las claves desde mi tele", "Para un celular nuevo: en la tele tocá «Vincular un celular» y escribí acá su código", Ic.link, onClick = { app.openPair(give = false) })
    }
    Gap(16.dp)

    Section(Ic.key, "Claves", "Copia cifrada y clave del buzón") {
        SettingRow("Exportar copia cifrada", "Todas las claves de este celular en un archivo con contraseña", Ic.upload, onClick = { app.sheet = Sheet.Backup(export = true) })
        SettingRow("Importar copia cifrada", "Para dejar listo un celular nuevo", Ic.key, onClick = { app.sheet = Sheet.Backup(export = false) })
        var armed by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(4000); armed = false } }
        SettingRow(
            if (armed) "¿Seguro? Tocá otra vez" else "Cambiar clave del buzón",
            "Genera una clave nueva y se la pasa a la tele por el Wi‑Fi de casa", Ic.refresh,
            onClick = { if (!armed) armed = true else { armed = false; app.rotateKey() } },
        )
    }
    Gap(16.dp)

    // ── actualizaciones ──
    val anyUpdate = app.tvUpdate() != null || app.hijaUpdate() != null
    Section(Ic.upload, "Actualizaciones", if (anyUpdate) "Hay una versión nueva" else "Al día", open = anyUpdate) {
        if (!app.hasGhToken) {
            Sub("Falta el token de GitHub. Se carga una vez por ADB (ver docs/CLAVES.md) y después Mochi TV busca sola las versiones nuevas.", maxLines = 4)
        } else {
            val tv = app.updates["tv"]; val hija = app.updates["hija"]
            val tvNew = app.tvUpdate(); val hijaNew = app.hijaUpdate()
            SettingRow(
                "Mochi TV",
                when { app.updBusy == "tv" -> "Descargando… ${app.updProgress} %"; tvNew != null -> "Disponible ${tvNew.version} (b${tvNew.build}) · ${tvNew.sizeMb} MB"; tv != null -> "Al día (${tv.version} b${tv.build})"; else -> "Sin datos todavía" },
                Ic.heart,
            ) { if (tvNew != null) SmallButton("Actualizar") { app.updateTv() } }
            SettingRow(
                "Mochi Hija",
                when { app.updBusy == "hija" -> "Descargando… ${app.updProgress} %"; hijaNew != null -> "Disponible ${hijaNew.version} · ${hijaNew.sizeMb} MB"; hija != null -> "Al día (${hija.version})"; else -> "Sin datos todavía" },
                Ic.tv,
            ) { if (hijaNew != null) SmallButton("A la tele") { app.updateHija() } }
            if (app.updError != null) Sub(app.updError!!, color = p.live, maxLines = 3)
            Gap(8.dp)
            BigButton(if (app.updChecking) "Buscando…" else "Buscar actualizaciones", Modifier.fillMaxWidth(), icon = Ic.refresh, tonal = true, enabled = !app.updChecking) { app.checkUpdates(force = true) }
        }
    }
}

@Composable
private fun UsageRow(label: String, used: Double, total: Double, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(label, modifier = Modifier.weight(1f))
        Text(mb(used) + " / " + mb(total), color = LocalPal.current.on, fontFamily = Fonts.semi, fontSize = 13.sp)
    }
    Gap(8.dp)
    Bar((used / total).toFloat(), color)
}

/** Línea de temperatura de la última hora. */
@Composable
private fun Spark(pts: List<Pair<Double, Double>>) {
    val p = LocalPal.current
    Canvas(Modifier.fillMaxWidth().height(56.dp)) {
        if (pts.size < 2) return@Canvas
        val t0 = pts.first().first
        val t1 = maxOf(pts.last().first, t0 + 1)
        fun x(t: Double) = ((t - t0) / (t1 - t0) * size.width).toFloat()
        fun y(v: Double) = (size.height - ((v - 40) / 48).coerceIn(0.0, 1.0) * size.height).toFloat()
        val line = Path()
        pts.forEachIndexed { i, (t, v) -> if (i == 0) line.moveTo(x(t), y(v)) else line.lineTo(x(t), y(v)) }
        val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(area, p.pri.copy(alpha = .18f))
        drawPath(line, p.pri, style = Stroke(width = 3.dp.toPx()))
        val (lt, lv) = pts.last()
        drawCircle(p.pri, 5.dp.toPx(), Offset(x(lt), y(lv)))
    }
}

fun versionName(c: android.content.Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }
