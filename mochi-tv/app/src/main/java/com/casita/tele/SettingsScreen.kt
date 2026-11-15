package com.casita.tele

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/**
 * Ajustes: solo lo que no está en otra pantalla. Lo de la tele (automático, despertador, Shizuku, apps) vive en
 * Inicio y en Apps; la temperatura, RAM y disco se abren tocando la temperatura en Inicio.
 */
@Composable
fun SettingsScreen(act: MainActivity, actions: Actions) {
    val p = LocalPal.current
    val app = act.app
    val s = app.state
    val look = act.look

    // ── apariencia (con el fondo de pantalla) ──
    Section(
        Ic.palette, "Apariencia",
        info = listOf(
            "Tema" to when (look.mode) { "light" -> "Claro"; "dark" -> "Oscuro"; else -> "Igual que el sistema" },
            "Color" to if (look.materialYou) "Material You" else "Propio",
            "Fondo" to if (act.wall != null) "Con foto" else "Sin foto",
        ),
        always = {
            val modes = listOf("system", "light", "dark")
            Segmented(listOf("Sistema" to Ic.autoMode, "Claro" to Ic.sun, "Oscuro" to Ic.moon), modes.indexOf(look.mode).coerceAtLeast(0)) {
                act.changeLook(look.copy(mode = modes[it]))
            }
        },
        more = {
            OptionRow("Material You", "Toma los colores de tu fondo de pantalla de Android") {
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
            Gap(18.dp)
            Label("Fondo de pantalla")
            Gap(10.dp)
            Sub("Una foto detrás de la app. El corazón de arriba la muestra completa.", maxLines = 2)
            Gap(12.dp)
            val w = act.wall
            if (w != null) {
                Image(w, null, Modifier.fillMaxWidth().height(130.dp).clip(R28), contentScale = ContentScale.Crop)
                Gap(12.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(if (w == null) "Elegir foto" else "Cambiar", Modifier.weight(1f), tonal = true) { actions.pickWall() }
                BigButton("Quitar", Modifier.weight(1f).border(1.5.dp, p.outline, RoundedCornerShape(50)), tonal = true, enabled = w != null) { act.clearWall() }
            }
            if (w != null) {
                var dim by remember(look.dim) { mutableIntStateOf(look.dim) }
                MSlider("Oscurecer", dim, 0..90, "%", { dim = it }) { act.changeLook(look.copy(dim = dim)) }
                var blur by remember(look.blur) { mutableIntStateOf(look.blur) }
                MSlider("Desenfoque", blur, 0..25, "", { blur = it }) { act.changeLook(look.copy(blur = blur)) }
            }
        },
    )
    Gap(16.dp)

    // ── teles: cuál manejás y agregar otra ──
    Section(
        Ic.tv, "Teles",
        info = app.devices.map { d -> d.name to if (d.slot == app.activeSlot) "La que manejás" else "Tocá para manejarla" },
        open = app.devices.size > 1,
        more = {
            app.devices.forEach { d ->
                OptionRow(d.name, if (d.slot == app.activeSlot) "La que manejás ahora · tocá para cambiarle el nombre" else "Tocá para manejar esta tele",
                    if (d.slot == app.activeSlot) Ic.check else Ic.tv,
                    onClick = { if (d.slot == app.activeSlot) app.sheet = Sheet.Tele(d.slot) else app.switchDevice(d.slot) })
            }
            OptionRow("Agregar otra tele", "Otra Mochi Hija (por ejemplo la TV-Box de la pieza), con su propio bot", Ic.add,
                onClick = { app.openPair(give = true, add = true) })
        },
    )
    Gap(16.dp)

    // ── esta tele: Modo pieza, guardián de memoria (Hija 2.7+) ──
    val pz = s?.optJSONObject("pieza")
    val g = s?.optJSONObject("guard")
    if (pz != null && g != null) {
        Section(
            Ic.home, "Esta tele · " + app.activeName,
            info = listOf(
                "Modo pieza" to if (pz.optBoolean("enabled")) (if (pz.optBoolean("busy")) "Tele prendida" else "Encendido") else "Apagado",
                "Memoria" to if (g.optBoolean("enabled")) "Máximo ${g.optInt("max", 3)} apps" else "Sin límite",
            ),
            more = {
                OptionRow("Modo pieza", "Nunca prende la tele. Si la prenden en esta entrada, sale del directo, cierra las apps y no abre más hasta que la apaguen.") {
                    MSwitch(pz.optBoolean("enabled")) { on -> app.setCfg("pieza_mode", on, if (on) "Modo pieza encendido" else "Modo pieza apagado") }
                }
                if (pz.optBoolean("enabled")) {
                    Gap(4.dp)
                    Label("Cuando apagan la tele")
                    Gap(8.dp)
                    val wait = pz.optString("resume") == "wait"
                    Segmented(listOf("Vuelve solo" to Ic.auto, "Espera mi orden" to Ic.stop), if (wait) 1 else 0) { i ->
                        app.setCfg("pieza_resume", if (i == 1) "wait" else "auto", if (i == 1) "Va a esperar a que reanudes el automático" else "Vuelve solo al automático al minuto")
                    }
                    Gap(6.dp)
                    Sub(pz.optString("text"), maxLines = 3)
                    if (pz.optBoolean("busy")) { Gap(8.dp); BigButton("La tele está apagada", Modifier.fillMaxWidth(), tonal = true) { app.piezaFree() } }
                    Gap(10.dp)
                }
                OptionRow("Guardián de memoria", "Deja pocas apps abiertas en segundo plano y cierra las más viejas. Nunca cierra Mochi Hija, Shizuku, el launcher ni el teclado.") {
                    MSwitch(g.optBoolean("enabled")) { on -> app.setCfg("memory_guard", on, if (on) "Guardián de memoria encendido" else "Guardián de memoria apagado") }
                }
                if (g.optBoolean("enabled")) {
                    var max by remember(g.optInt("max", 3)) { mutableIntStateOf(g.optInt("max", 3)) }
                    MSlider("Apps en segundo plano", max, 1..6, "", { max = it }) { app.setCfg("memory_guard_max", max, "Máximo $max apps en segundo plano") }
                    if (g.optString("text").isNotEmpty()) Sub("Ahora: " + g.optString("text"), maxLines = 3)
                }
            },
        )
        Gap(16.dp)
    }

    // ── vincular ──
    val tr = app.transport
    val bundle = Vincular.teleBundle(tr)
    Section(
        Ic.link, "Vincular",
        info = listOf(
            app.activeName to tr.lanAddress().substringBefore(':').ifEmpty { "sin vincular" },
            "Fuera de casa" to if (tr.telegramReady()) "Funciona" else "Falta el bot",
            "Claves de la tele" to if (bundle.optString("telegram_token").isNotEmpty()) "Guardadas" else "No guardadas",
        ),
        more = {
            OptionRow("Vincular tele nueva", "La tele nueva muestra un código: Mochi TV la encuentra sola en el Wi‑Fi", Ic.tv, onClick = { app.openPair(give = true) })
            OptionRow("Traer las claves desde mi tele", "Para un celular nuevo: en la tele tocá «Vincular un celular» y escribí acá su código", Ic.link, onClick = { app.openPair(give = false) })
        },
    )
    Gap(16.dp)

    // ── claves ──
    Section(
        Ic.key, "Claves",
        info = listOf("Clave del buzón" to if (tr.pref("key").length >= 32) "Configurada" else "Falta"),
        more = {
            OptionRow("Exportar copia cifrada", "Todas las claves de este celular en un archivo con contraseña", Ic.upload, onClick = { app.sheet = Sheet.Backup(export = true) })
            OptionRow("Importar copia cifrada", "Para dejar listo un celular nuevo", Ic.key, onClick = { app.sheet = Sheet.Backup(export = false) })
            var armed by remember { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(4000); armed = false } }
            OptionRow(
                if (armed) "¿Seguro? Tocá otra vez" else "Cambiar clave del buzón",
                "Genera una clave nueva y se la pasa a la tele por el Wi‑Fi de casa", Ic.refresh,
                onClick = { if (!armed) armed = true else { armed = false; app.rotateKey() } },
            )
        },
    )
    Gap(16.dp)

    // ── acerca de y actualizaciones ──
    val tvNew = app.tvUpdate(); val hijaNew = app.hijaUpdate()
    val updButtons: (@Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit)? = if (tvNew != null || hijaNew != null) {
        {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tvNew != null) BigButton(if (app.updBusy == "tv") "Descargando… ${app.updProgress} %" else "Actualizar Mochi TV", Modifier.weight(1f), icon = Ic.heart) { app.updateTv() }
                if (hijaNew != null) BigButton(if (app.updBusy == "hija") "Descargando… ${app.updProgress} %" else "Actualizar la tele", Modifier.weight(1f), icon = Ic.tv) { app.updateHija() }
            }
        }
    } else null
    Section(
        Ic.info, "Acerca de y actualizaciones",
        info = listOf(
            "Mochi TV" to versionName(act) + (if (tvNew != null) " → ${tvNew.version} nueva" else ""),
            "Mochi Hija" to (s?.optString("version", "—")?.removePrefix("hija ") ?: "—") + (if (hijaNew != null) " → ${hijaNew.version} nueva" else ""),
            "Twitch" to if (app.twitchUser) "Cuenta conectada" else "Sin cuenta",
        ),
        open = tvNew != null || hijaNew != null,
        always = updButtons,
        more = {
            if (!app.hasGhToken) {
                Sub("Falta el token de GitHub. Se carga una vez por ADB (ver docs/CLAVES.md) y después Mochi TV busca sola las versiones nuevas.", maxLines = 4)
            } else {
                val tv = app.updates["tv"]; val hija = app.updates["hija"]
                OptionRow("Mochi TV", when { tvNew != null -> "Disponible ${tvNew.version} (b${tvNew.build}) · ${tvNew.sizeMb} MB"; tv != null -> "Al día (${tv.version} b${tv.build}) · protocolo $PROTO"; else -> "Sin datos todavía" }, Ic.heart)
                OptionRow("Mochi Hija", when { hijaNew != null -> "Disponible ${hijaNew.version} · ${hijaNew.sizeMb} MB"; hija != null -> "Al día (${hija.version}) · protocolo " + (s?.optInt("proto", 0) ?: 0); else -> "Sin datos todavía" }, Ic.tv)
                if (app.updError != null) Sub(app.updError!!, color = p.live, maxLines = 3)
                Gap(8.dp)
                BigButton(if (app.updChecking) "Buscando…" else "Buscar actualizaciones", Modifier.fillMaxWidth(), icon = Ic.refresh, tonal = true, enabled = !app.updChecking) { app.checkUpdates(force = true) }
            }
            if (!app.twitchUser) OptionRow("Conectar Twitch", "Para ver tus seguidos en Canales", Ic.person, onClick = { app.tab = 1; app.twitchLogin() })
        },
    )
    Gap(16.dp)

    // ── registro ──
    val kb = remember(app.logBusy) { app.logSizeKb() }
    Section(
        Ic.chip, "Registro",
        info = listOf("Guarda" to "Últimas 48 h, del celular y de la tele", "Ocupa" to (if (kb < 1024) "$kb kB" else "${kb / 1024} MB") + " en el celular"),
        always = {
            Sub("Si algo falla, mandale el registro a Claude: así sabe qué pasó y a qué hora.", maxLines = 3)
            Gap(12.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (app.logBusy) "Armando…" else "Mandar 24 h", Modifier.weight(1f), icon = Ic.upload, enabled = !app.logBusy) { app.shareLog(24) }
                BigButton("Mandar 48 h", Modifier.weight(1f), tonal = true, enabled = !app.logBusy) { app.shareLog(48) }
            }
        },
    )
}

fun versionName(c: android.content.Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }
