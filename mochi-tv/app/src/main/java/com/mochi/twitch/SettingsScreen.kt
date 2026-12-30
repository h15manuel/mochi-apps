package com.mochi.twitch

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ajustes: solo lo que no está en otra pantalla, en este orden: Apariencia · Esta tele · Control por IA · Dispositivos ·
 * Actualizar · Registro.
 */
@Composable
fun SettingsScreen(act: MainActivity, actions: Actions) {
    val app = act.app
    Apariencia(act, actions)
    Gap(16.dp)
    val s = app.state
    if (s?.optJSONObject("pieza") != null && s.optJSONObject("guard") != null) { EstaTele(app, s); Gap(16.dp) }   // Hija 2.7+
    ControlPorIA(app, s?.optJSONObject("puente"))
    Gap(16.dp)
    Dispositivos(app)
    Gap(16.dp)
    AcercaDe(act)
    Gap(16.dp)
    Registro(app)
}

/** Lo que casi nunca se toca: queda guardado hasta que lo abras. */
@Composable
private fun Avanzado(clave: String, content: @Composable () -> Unit) {
    var abierto by rememberSaveable(clave) { mutableStateOf(false) }
    OptionRow("Avanzado", if (abierto) "Toca para esconderlo" else null, onClick = { abierto = !abierto })
    if (abierto) content()
}

@Composable
private fun Apariencia(act: MainActivity, actions: Actions) {
    val look = act.look
    val w = act.wall
    Section(
        Ic.palette, "Apariencia",
        info = listOf("Fondo" to if (w != null) "Con foto de fondo" else "Sin foto de fondo"),
        more = {
            if (w != null) {
                Image(w, null, Modifier.fillMaxWidth().height(130.dp).clip(R28), contentScale = ContentScale.Crop)
                Gap(12.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(if (w == null) "Elegir foto" else "Cambiar foto", Modifier.weight(1f), tonal = true) { actions.pickWall() }
                if (w != null) BigButton("Quitar", Modifier.weight(1f), tonal = true) { act.clearWall() }
            }
            if (w != null) {
                var negro by remember(look.negro) { mutableIntStateOf(look.negro) }
                MSlider("Negro", negro, 0..100, " %", { negro = it }) { act.changeLook(look.copy(negro = negro)) }
                Sub("Hasta dónde sube el negro desde abajo. En 0 se ve la foto completa.")
                var dim by remember(look.dim) { mutableIntStateOf(look.dim) }
                MSlider("Oscurecer", dim, 0..90, " %", { dim = it }) { act.changeLook(look.copy(dim = dim)) }
                var blur by remember(look.blur) { mutableIntStateOf(look.blur) }
                MSlider("Desenfoque", blur, 0..25, "", { blur = it }) { act.changeLook(look.copy(blur = blur)) }
            }
            var ui by remember(look.ui) { mutableIntStateOf(look.ui) }
            MSlider("Tamaño de la interfaz", ui, 70..120, " %", { ui = it }) { act.changeLook(look.copy(ui = ui)) }
        },
    )
}

@Composable
private fun EstaTele(app: AppState, s: JSONObject) {
    val pz = s.optJSONObject("pieza") ?: return
    val g = s.optJSONObject("guard") ?: return
    val peers = s.optJSONObject("peers").takeIf { app.devices.size > 1 }   // Hija 2.11+
    val sec = s.optJSONObject("security")   // Hija 2.26+
    val tw = s.optJSONObject("twitch_web")   // Hija 2.24+
    Section(
        Ic.home, "Esta tele · " + app.activeName,
        info = listOfNotNull(
            tw?.let { "Twitch" to if (app.twitchSession) "Twitch con sesión" else "Twitch sin sesión" },
            if (pz.optBoolean("enabled")) "Tele compartida" to (if (pz.optBoolean("busy")) "En uso" else "Compartida") else null,
        ),
        more = {
            if (tw != null) {
                OptionRow("Sesión iniciada: " + if (app.twitchSession) "sí" else "no", if (app.twitchSession) tw.optString("login").ifEmpty { null } else "Para que cuenten la racha y los puntos") {
                    SmallButton(if (app.twitchSession) "Cerrar sesión" else "Iniciar sesión") { if (app.twitchSession) app.twitchSessionEnd() else app.twitchSessionStart() }
                }
                val webOn = app.cfg("twitch_web", tw.optBoolean("enabled"))
                OptionRow("Twitch en el navegador de Mochi", "En vez de la app de Twitch") {
                    MSwitch(webOn) { on -> app.setCfg("twitch_web", on, if (on) "Twitch se abre en el navegador de Mochi" else "Twitch se abre en la app de Twitch") }
                }
                if (webOn) {
                    val desk = app.cfg("twitch_web_mode", tw.optString("mode", "mobile")) == "desktop"
                    Segmented(listOf("Celular" to Ic.touch, "Escritorio" to Ic.tv), if (desk) 1 else 0) { i ->
                        app.setCfg("twitch_web_mode", if (i == 1) "desktop" else "mobile", if (i == 1) "Twitch en modo escritorio" else "Twitch en modo celular")
                    }
                    OptionRow("Mostrar el chat", "Al costado del video") {
                        MSwitch(app.cfg("twitch_web_chat", tw.optBoolean("chat"))) { on -> app.setCfg("twitch_web_chat", on, if (on) "Twitch con el chat al costado" else "Twitch a pantalla completa, sin chat") }
                    }
                }
            }
            val shared = app.cfg("pieza_mode", pz.optBoolean("enabled"))
            OptionRow("Tele compartida", "Si alguien la usa, sale del directo y pausa el automático. Nunca la prende sola") {
                MSwitch(shared) { on -> app.setCfg("pieza_mode", on, if (on) "Tele compartida activada" else "Tele compartida desactivada") }
            }
            if (shared) {
                Label("Cuando queda libre, el automático")
                Gap(8.dp)
                val wait = app.cfg("pieza_resume", pz.optString("resume", "auto")) == "wait"
                Segmented(listOf("Sigue solo" to Ic.auto, "Me espera" to Ic.stop), if (wait) 1 else 0) { i ->
                    app.setCfg("pieza_resume", if (i == 1) "wait" else "auto",
                        if (i == 1) "El automático queda en pausa hasta que lo reanudes" else "El automático se reanuda en un minuto")
                }
                Gap(8.dp)
            }
            if (peers != null) OptionRow("Reparto entre teles", peersText(peers, app.devices) ?: "Nunca muestran las dos el mismo directo") {
                MSwitch(app.cfg("share_streams", peers.optBoolean("enabled", true))) { on -> app.setCfg("share_streams", on, if (on) "Reparto entre teles activado" else "Reparto entre teles desactivado") }
            }
            val guard = app.cfg("memory_guard", g.optBoolean("enabled"))
            OptionRow("Guardián de memoria", "Cierra las apps más viejas en segundo plano") {
                MSwitch(guard) { on -> app.setCfg("memory_guard", on, if (on) "Guardián de memoria activado" else "Guardián de memoria desactivado") }
            }
            if (guard) {
                var max by remember(g.optInt("max", 3)) { mutableIntStateOf(g.optInt("max", 3)) }
                MSlider("Apps en segundo plano", max, 1..6, "", { max = it }) { app.setCfg("memory_guard_max", max, if (max == 1) "Máximo 1 app en segundo plano" else "Máximo $max apps en segundo plano") }
            }
            if (sec != null) {
                val until = sec.optLong("adb_open_until") * 1000
                val open = until > System.currentTimeMillis()
                OptionRow("Depuración: " + if (open) "abierta hasta las " + SimpleDateFormat("HH:mm", Locale.US).format(Date(until)) else "cerrada", "Solo para conectar un computador o a Claude") {
                    SmallButton(if (open) "Cerrar" else "Abrir 1 h") { app.adbOpen(if (open) 0 else 60) }
                }
            }
            if (app.canBackup) {
                Gap(12.dp)
                Label("Listas de esta tele")
                Gap(6.dp)
                Sub("Canales, despertador y ajustes. No incluye claves.")
                Gap(10.dp)
                BigButton("Guardar", Modifier.fillMaxWidth(), tonal = true) { app.saveBackup() }
                app.backups().forEach { b ->
                    Gap(8.dp)
                    val date = SimpleDateFormat("d MMM, HH:mm", Locale("es")).format(Date(b.at))
                    BigButton(if (b.slot == app.activeSlot) "Restaurar la del $date" else "Traer las de ${b.name}", Modifier.fillMaxWidth(), tonal = true) { app.restoreBackup(b.slot) }
                }
            }
        },
    )
}

/**
 * Dos permisos distintos que no se mezclan: el de esta tele (PuenteMama, camino directo) y el general del celular
 * (PuenteProvider). Las apps que puede abrir se eligen en la ficha de cada app.
 */
@Composable
private fun ControlPorIA(app: AppState, pd: JSONObject?) {
    val c = ctx()
    val slot = app.activeSlot
    var on by remember(slot) { mutableStateOf(PuenteMama.claude(c, slot)) }
    var defecto by remember(slot) { mutableStateOf(PuenteMama.esDefecto(c, slot)) }
    var general by remember { mutableStateOf(PuenteProvider.enabled(c)) }
    Section(
        Ic.auto, "Control por IA",
        info = listOfNotNull(
            if (pd != null) app.activeName to if (!on) "Desactivado" else if (pd.optBoolean("conectada")) "Conectada" else "Activado, sin conexión" else null,
            if (!general) "Celular" to "Desactivado" else null,
        ),
        more = {
            if (pd != null) {
                OptionRow("Claude puede manejar esta tele", "Las apps que abre se eligen en la ficha de cada app") {
                    MSwitch(on) { v ->
                        on = v
                        app.launch {
                            val msg = withContext(Dispatchers.IO) {
                                try { if (v) PuenteMama.encender(c, slot) else PuenteMama.apagar(c, slot) } catch (e: Exception) { on = PuenteMama.claude(c, slot); "No se pudo: " + e.message }
                            }
                            defecto = PuenteMama.esDefecto(c, slot)
                            app.snack(msg)
                        }
                    }
                }
                OptionRow("Tele por defecto", "La que se usa cuando no dices cuál") {
                    MSwitch(defecto) { v -> if (v) { defecto = true; PuenteMama.setDefecto(c, slot); PuenteMama.refirmarTodas(c); app.snack("Tele por defecto") } }
                }
            } else Sub("Esta tele necesita una Mochi Hija más nueva.")
            Avanzado("ia") {
                OptionRow("Permiso general del celular", "Claude puede manejar las teles a través de este celular") {
                    MSwitch(general) { v -> general = v; PuenteProvider.setEnabled(c, v); app.snack(if (v) "Permiso general activado" else "Permiso general desactivado") }
                }
                var host by remember { mutableStateOf(PuenteMama.conector(c)) }
                Label("Dirección del conector")
                Gap(6.dp)
                Field(host, "mochi-puente.tu-cuenta.workers.dev", KeyboardType.Uri) { v ->
                    host = v.trim()
                    try { PuenteMama.setConector(c, host) } catch (_: Exception) { }
                }
                OptionRow("Copiar la llave de Mochi TV", "La pide el conector una sola vez. No es secreta", onClick = {
                    app.launch {
                        val pub = withContext(Dispatchers.IO) { try { PuenteMama.mamaPub() } catch (e: Exception) { null } }
                        if (pub != null) c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MAMA_PUB", pub))
                        app.snack(if (pub != null) "Llave copiada" else "No pude crear la llave")
                    }
                })
            }
        },
    )
}

@Composable
private fun Dispositivos(app: AppState) {
    val tr = app.transport
    Section(
        Ic.link, "Dispositivos",
        info = listOf("Teles" to if (app.devices.size == 1) "1 tele" else "${app.devices.size} teles", "Fuera de casa" to fueraDeCasa(app)),
        more = {
            app.devices.forEach { d -> OptionRow(d.name, "Cambiar el nombre o quitarla", Ic.tv, onClick = { app.sheet = Sheet.Tele(d.slot) }) }
            OptionRow("Añadir una tele", "En la tele abre Mochi Hija y toca «Vincular un celular»", Ic.link, onClick = { app.openPair() })
            Gap(12.dp)
            Label("Cambiar de celular")
            OptionRow("Guardar una copia", "Un archivo cifrado con contraseña, para el celular nuevo", Ic.upload, onClick = { app.sheet = Sheet.Backup(export = true) })
            OptionRow("Traer una copia", "En el celular nuevo, con la misma contraseña", Ic.key, onClick = { app.sheet = Sheet.Backup(export = false) })
            OptionRow("Traer desde la tele", "Sin copia: vincúlala y te pasa sus claves", Ic.tv, onClick = { app.openPair() })
            Avanzado("dispositivos") {
                var armed by remember { mutableStateOf(false) }
                LaunchedEffect(armed) { if (armed) { delay(4000); armed = false } }
                OptionRow(if (armed) "¿Seguro? Toca otra vez" else "Renovar la clave de la tele", "Solo con la tele encendida y en el Wi‑Fi de casa", Ic.refresh,
                    onClick = { if (!armed) armed = true else { armed = false; app.rotateKey() } })
            }
        },
    )
}

@Composable
private fun AcercaDe(act: MainActivity) {
    val p = LocalPal.current
    val app = act.app
    val tvNew = app.tvUpdate(); val hijaNew = app.hijaUpdate()
    Section(
        Ic.refresh, "Actualizar",
        info = listOf(
            "Mochi TV" to "Mochi TV " + versionName(act) + (if (tvNew != null) " → ${tvNew.version}" else ""),
            "Mochi Hija" to "Hija " + (app.state?.optString("version", "—")?.removePrefix("hija ") ?: "—") + (if (hijaNew != null) " → ${hijaNew.version}" else ""),
        ),
        open = tvNew != null || hijaNew != null,
        always = { if (tvNew == null && hijaNew == null) {
            BigButton(if (app.updChecking) "Buscando…" else "Buscar versión nueva", Modifier.fillMaxWidth(), icon = Ic.refresh, tonal = true, enabled = !app.updChecking) { app.checkUpdates(force = true) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tvNew != null) BigButton(if (app.updBusy == "tv") "Descargando… ${app.updProgress} %" else "Actualizar Mochi TV", Modifier.weight(1f)) { app.openNews("tv") }
                if (hijaNew != null) BigButton(if (app.updBusy == "hija") "Descargando… ${app.updProgress} %" else "Actualizar la tele", Modifier.weight(1f)) { app.openNews("hija") }
            }
        } },
        more = {
            OptionRow("Qué trae esta versión", null, Ic.info, onClick = { app.sheet = Sheet.Novedades("hecha") })
            if (app.updError != null) Sub(app.updError!!, color = p.live, maxLines = 3)
            if (tvNew != null || hijaNew != null) BigButton(if (app.updChecking) "Buscando…" else "Buscar otra vez", Modifier.fillMaxWidth(), icon = Ic.refresh, tonal = true, enabled = !app.updChecking) { app.checkUpdates(force = true) }
        },
    )
}

@Composable
private fun Registro(app: AppState) {
    val kb = remember(app.logBusy) { app.logSizeKb() }
    Section(
        Ic.chip, "Registro",
        info = listOf("Guarda" to "Última semana", "Ocupa" to if (kb < 1024) "$kb kB" else "${kb / 1024} MB"),
        more = {
            Sub(if (app.logBusy) "Armando el registro…" else "Para mandárselo a Claude si algo falla.")
            Gap(12.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(24, 48, 168).forEach { h -> BigButton(horas(h), Modifier.weight(1f), tonal = true, enabled = !app.logBusy) { app.shareLog(h) } }
            }
        },
    )
}

fun versionName(c: android.content.Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }

/** Cómo está el camino de Cloudflare para la tele elegida, en pocas palabras. */
fun fueraDeCasa(app: AppState): String {
    val tr = app.transport
    val c = app.state?.optJSONObject("casa")
    return when {
        !tr.casa.hayConector() -> "Falta la dirección del conector"
        !tr.casaReady() -> if (c == null && app.fresh) "Actualiza Mochi Hija" else "Se activa sola en casa"
        !tr.casa.conectada() -> tr.casa.error().ifEmpty { "Conectando…" }
        app.fresh && c != null && !c.optBoolean("conectada") -> "La tele se está conectando"
        else -> "Conectada"
    }
}

/** «Chromecast muestra xodalive (Kick)» con lo que dicen las otras teles; null si ninguna muestra nada. */
fun peersText(peers: org.json.JSONObject, teles: List<Transport.Dev>): String? {
    val list = peers.optJSONArray("others").objects()
    if (list.isEmpty()) return null
    return list.joinToString(" · ") { o ->
        (teles.firstOrNull { it.hid.isNotEmpty() && it.hid == o.optString("id") }?.name ?: o.optString("name").ifEmpty { "Otra tele" }) + " muestra " + o.optString("ch") + if (o.optString("pf") == "kick") " (Kick)" else ""
    }
}
