package com.mochi.twitch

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
            "Estilo" to if (look.mochy) "Mochy (negro)" else "Cajita",
            "Tema" to if (look.mochy) "Oscuro" else when (look.mode) { "light" -> "Claro"; "dark" -> "Oscuro"; else -> "Igual que el sistema" },
            "Color" to if (look.materialYou) "Material You" else "Propio",
            "Fondo" to if (act.wall != null) "Con foto" else "Sin foto",
        ),
        always = {
            Segmented(listOf("Mochy" to Ic.moon, "Cajita" to Ic.palette), if (look.mochy) 0 else 1) {
                act.changeLook(look.copy(style = if (it == 0) "mochy" else "cajita"))
            }
            if (!look.mochy) {
                Gap(8.dp)
                val modes = listOf("system", "light", "dark")
                Segmented(listOf("Sistema" to Ic.autoMode, "Claro" to Ic.sun, "Oscuro" to Ic.moon), modes.indexOf(look.mode).coerceAtLeast(0)) {
                    act.changeLook(look.copy(mode = modes[it]))
                }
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

    // ── esta tele: tele compartida, reparto entre teles, guardián de memoria (Hija 2.7+) ──
    val pz = s?.optJSONObject("pieza")
    val g = s?.optJSONObject("guard")
    val peers = s?.optJSONObject("peers")   // Hija 2.11+
    val sec = s?.optJSONObject("security")   // Hija 3.3+: trae «nucleo» y «nucleo_on»
    val tw = s?.optJSONObject("twitch_web")   // Hija 2.24+
    if (pz != null && g != null) {
        Section(
            Ic.home, "Esta tele · " + app.activeName,
            info = listOfNotNull(
                "Tele compartida" to if (pz.optBoolean("enabled")) (if (pz.optBoolean("busy")) "En uso" else "Activada") else "Desactivada",
                peers?.let { "Reparto entre teles" to if (it.optBoolean("enabled")) "Activado" else "Desactivado" },
                "Memoria" to if (g.optBoolean("enabled")) "Máximo ${g.optInt("max", 3)} apps" else "Sin límite",
                tw?.let { "Twitch" to if (it.optBoolean("enabled")) "Navegador de Mochi" else "App de Twitch" },
            ),
            more = {
                if (tw != null) {
                    val webOn = app.cfg("twitch_web", tw.optBoolean("enabled"))
                    OptionRow("Twitch en el navegador de Mochi", "Abre los directos en un navegador dentro de Mochi Hija, como en una computadora, en vez de la app de Twitch.") {
                        MSwitch(webOn) { on -> app.setCfg("twitch_web", on, if (on) "Twitch se abre en el navegador de Mochi" else "Twitch se abre en la app de Twitch") }
                    }
                    if (webOn) {
                        Gap(4.dp)
                        Label("Cómo se ve Twitch en la tele")
                        Gap(8.dp)
                        val desk = app.cfg("twitch_web_mode", tw.optString("mode", "mobile")) == "desktop"
                        Segmented(listOf("Celular" to Ic.touch, "Escritorio" to Ic.tv), if (desk) 1 else 0) { i ->
                            app.setCfg("twitch_web_mode", if (i == 1) "desktop" else "mobile", if (i == 1) "Twitch en modo escritorio" else "Twitch en modo celular")
                        }
                        Gap(6.dp)
                        OptionRow("Mostrar el chat", "Al costado del video. Sin chat el video ocupa toda la pantalla y se ve más fluido.") {
                            MSwitch(app.cfg("twitch_web_chat", tw.optBoolean("chat"))) { on -> app.setCfg("twitch_web_chat", on, if (on) "Twitch con el chat al costado" else "Twitch a pantalla completa, sin chat") }
                        }
                        Sub(
                            if (tw.optBoolean("logged")) "Sesión de Twitch: " + tw.optString("login").ifEmpty { "iniciada" } +
                                ". Te avisamos la racha, si está en peligro y cuando hay cofre; el cofre lo reclamás vos: Mochi no toca nada de Twitch."
                            else "Sin sesión de Twitch en la tele: el directo se ve, pero no te cuenta la racha ni los puntos.",
                            maxLines = 6, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp),
                        )
                        Label("Sesión de Twitch")
                        Gap(6.dp)
                        Sub("Twitch no deja iniciar sesión adentro de la tele. En Keta: Cookie-Editor → Exportar → JSON, y después " +
                            "compartilo con Mochi TV o tocá «Pegar sesión». Queda cifrada en el teléfono y viaja cifrada, solo por el Wi‑Fi de casa.",
                            maxLines = 6, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp))
                        BigButton("Pegar sesión del portapapeles", Modifier.fillMaxWidth(), tonal = true) { app.twitchSessionFromClipboard() }
                        if (app.twitchSessionSaved) {
                            Gap(8.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                BigButton("Volver a mandar", Modifier.weight(1f), tonal = true) { app.twitchSessionResend() }
                                BigButton("Cerrar en la tele", Modifier.weight(1f), tonal = true) { app.twitchSessionClear() }
                            }
                        }
                        Gap(10.dp)
                        val streaks = tw.optJSONArray("streaks")
                        if (streaks != null && streaks.length() > 0) {
                            val list = (0 until streaks.length()).mapNotNull { streaks.optJSONObject(it) }
                                .sortedByDescending { it.optInt("v") }
                                .joinToString(" · ") { "🔥" + it.optInt("v") + " " + it.optString("ch") + if (it.optString("st") != "ACTIVE") " (en peligro)" else "" }
                            Label("Tus rachas")
                            Gap(4.dp)
                            Sub(list, maxLines = 6, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp))
                        }
                    }
                }
                val sec = s?.optJSONObject("security")   // Hija 2.26+
                if (sec != null) {
                    Gap(4.dp)
                    Label("Seguridad")
                    Gap(6.dp)
                    val until = sec.optLong("adb_open_until") * 1000
                    val open = until > System.currentTimeMillis()
                    Sub(
                        "Las órdenes, respuestas, capturas y avisos viajan cifrados (por Wi‑Fi y por Telegram). " +
                            "La depuración inalámbrica queda cerrada mientras Shizuku funciona; ábrela un rato solo si hay que conectar un computador " +
                            "o a Claude.\nAhora: " + if (open) "abierta hasta las " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(until)) else "cerrada",
                        maxLines = 8, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BigButton("Abrir 1 hora", Modifier.weight(1f), tonal = true) { app.adbOpen(60) }
                        BigButton("Cerrar ya", Modifier.weight(1f), tonal = true) { app.adbOpen(0) }
                    }
                    Gap(10.dp)
                }
                OptionRow("Tele compartida", "Para una tele que también usa otra persona.") {
                    MSwitch(app.cfg("pieza_mode", pz.optBoolean("enabled"))) { on -> app.setCfg("pieza_mode", on, if (on) "Tele compartida activada" else "Tele compartida desactivada") }
                }
                Sub(
                    "• Con la tele apagada, este aparato sigue abriendo tus directos (Twitch y Kick) sin prender la pantalla.\n" +
                        "• Cuando alguien usa la tele en esta entrada: sale del directo, cierra las apps abiertas y pone el automático en pausa.\n" +
                        "• Nunca prende la tele: el despertador deja el contenido abierto sin prenderla.",
                    maxLines = 8, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
                )
                if (app.cfg("pieza_mode", pz.optBoolean("enabled"))) {
                    Gap(4.dp)
                    Label("Cuando la tele queda libre, el automático…")
                    Gap(8.dp)
                    val wait = app.cfg("pieza_resume", pz.optString("resume", "auto")) == "wait"
                    Segmented(listOf("Se reanuda solo" to Ic.auto, "Espera a que lo reanudes" to Ic.stop), if (wait) 1 else 0) { i ->
                        app.setCfg("pieza_resume", if (i == 1) "wait" else "auto",
                            if (i == 1) "El automático queda en pausa hasta que lo reanudes" else "El automático se reanuda en un minuto")
                    }
                    Gap(6.dp)
                    Sub(
                        if (wait) "Queda en pausa hasta que toques «Automático» en Inicio."
                        else "Un minuto después de que la tele queda libre, vuelve a abrir tus directos.",
                        maxLines = 3, modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    if (pz.optBoolean("busy")) { Gap(8.dp); BigButton("Marcar la tele como libre", Modifier.fillMaxWidth(), tonal = true) { app.piezaFree() } }
                    Gap(10.dp)
                }
                if (peers != null) {
                    OptionRow("Reparto entre teles", "Si otra tele ya muestra un directo de tu lista, esta abre el siguiente en vivo. Nunca las dos el mismo.") {
                        MSwitch(app.cfg("share_streams", peers.optBoolean("enabled", true))) { on -> app.setCfg("share_streams", on, if (on) "Reparto entre teles activado" else "Reparto entre teles desactivado") }
                    }
                    peersText(peers)?.let { Sub(it, maxLines = 3, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp)) }
                }
                OptionRow("Guardián de memoria", "Deja pocas apps abiertas en segundo plano y cierra las más viejas. Nunca cierra Mochi Hija, Shizuku, el launcher ni el teclado.") {
                    MSwitch(app.cfg("memory_guard", g.optBoolean("enabled"))) { on -> app.setCfg("memory_guard", on, if (on) "Guardián de memoria activado" else "Guardián de memoria desactivado") }
                }
                if (app.cfg("memory_guard", g.optBoolean("enabled"))) {
                    var max by remember(g.optInt("max", 3)) { mutableIntStateOf(g.optInt("max", 3)) }
                    MSlider("Apps en segundo plano", max, 1..6, "", { max = it }) { app.setCfg("memory_guard_max", max, "Máximo $max apps en segundo plano") }
                    if (g.optString("text").isNotEmpty()) Sub("Ahora: " + g.optString("text"), maxLines = 3)
                }
                run {   // 5.3: Claude maneja las teles por Mochi Puente (lista cerrada de acciones)
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    var claude by remember { mutableStateOf(PuenteProvider.enabled(ctx)) }
                    OptionRow("Claude (Mochi Puente)", "Claude puede manejar tus teles con Mochi Puente: abrir apps, canales y videos, teclas, volumen, prender, apagar y capturas. Nunca claves, instalar ni ajustes.") {
                        MSwitch(claude) { on -> claude = on; PuenteProvider.setEnabled(ctx, on); app.snack(if (on) "Claude puede manejar tus teles" else "Claude ya no puede manejar tus teles") }
                    }
                }
                val pd = s?.optJSONObject("puente")
                if (pd != null) run {   // 5.5: Puente directo (Mochi Hija 3.5+): Mochi TV da y quita el permiso tele por tele
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    val slot = app.activeSlot
                    var on by remember(slot) { mutableStateOf(PuenteMama.claude(ctx, slot)) }
                    var defecto by remember(slot) { mutableStateOf(PuenteMama.esDefecto(ctx, slot)) }
                    var host by remember { mutableStateOf(PuenteMama.conector(ctx)) }
                    var apps by remember(slot) { mutableStateOf(PuenteMama.apps(ctx, slot)) }
                    Gap(14.dp)
                    Label("Claude directo (Mochi Puente)")
                    Gap(6.dp)
                    Sub("La tele se conecta sola a Mochi Puente y Claude le manda comandos aunque estés fuera de casa. Solo comandos: abrir canales, enlaces y las apps que marques, volumen, brillo, prender y apagar. Nada de teclas, capturas, claves ni ajustes. " +
                        "Ahora: " + (if (pd.optBoolean("conectada")) "conectada directo" else if (pd.optBoolean("on")) "con permiso, sin conexión" else "sin permiso") + ".",
                        maxLines = 6, modifier = Modifier.padding(horizontal = 6.dp))
                    Gap(8.dp)
                    Label("Dirección del conector", modifier = Modifier.padding(start = 6.dp))
                    Gap(6.dp)
                    Field(host, "mochi-puente.tu-cuenta.workers.dev", androidx.compose.ui.text.input.KeyboardType.Uri) { v ->
                        host = v.trim()
                        try { PuenteMama.setConector(ctx, host) } catch (_: Exception) { }
                    }
                    OptionRow("Claude puede manejar esta tele", "Si lo apagas, Claude no manda nada aquí, ni directo ni por el celular.") {
                        MSwitch(on) { v ->
                            on = v
                            app.launch {
                                val msg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    try { if (v) PuenteMama.encender(ctx, slot) else PuenteMama.apagar(ctx, slot) } catch (e: Exception) { on = PuenteMama.claude(ctx, slot); "No se pudo: " + e.message }
                                }
                                defecto = PuenteMama.esDefecto(ctx, slot)
                                app.snack(msg)
                            }
                        }
                    }
                    OptionRow("Tele por defecto", "La que usa Claude cuando no dices cuál, y la de «Enviar a la tele».") {
                        MSwitch(defecto) { v -> if (v) { defecto = true; PuenteMama.setDefecto(ctx, slot); PuenteMama.refirmarTodas(ctx); app.snack("Tele por defecto") } }
                    }
                    Sub("Apps que Claude puede abrir:", maxLines = 1, modifier = Modifier.padding(start = 6.dp, top = 6.dp))
                    PuenteMama.APPS_OPCION.forEachIndexed { i, pkg ->
                        OptionRow(PuenteMama.APPS_NOMBRE[i], pkg) {
                            MSwitch(pkg in apps) { v ->
                                apps = if (v) apps + pkg else apps - pkg
                                PuenteMama.setApps(ctx, slot, apps)
                                if (on) PuenteMama.refirmarTodas(ctx)
                            }
                        }
                    }
                    OptionRow("Llave de Mochi TV para el conector", "Se carga una vez en Mochi Puente (secreto MOCHI_PUENTE_MAMA_PUB). No es secreta. Toca para copiarla.", onClick = {
                        app.launch {
                            val pub = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { try { PuenteMama.mamaPub() } catch (e: Exception) { null } }
                            if (pub != null) {
                                (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                                    .setPrimaryClip(android.content.ClipData.newPlainText("MAMA_PUB", pub))
                                app.snack("Llave copiada")
                            } else app.snack("No pude crear la llave")
                        }
                    })
                }
                if (sec != null && sec.has("nucleo")) {   // Mochi Hija 3.3+
                    OptionRow("Núcleo propio", "La tele se maneja con el motor propio de Mochi Hija, sin Shizuku. " +
                        (if (sec.optBoolean("nucleo_on")) "Funcionando." else "Todavía no arranca.")) {
                        MSwitch(app.cfg("nucleo", sec.optBoolean("nucleo", true))) { on -> app.setCfg("nucleo", on, if (on) "Núcleo propio activado" else "Núcleo propio desactivado: vuelve Shizuku") }
                    }
                    OptionRow("Órdenes escritas en el bot", "Si está apagado, el bot de Telegram de esta tele solo manda avisos: todo se maneja desde aquí (y con Claude por Mochi Puente).") {
                        MSwitch(app.cfg("bot_orders", sec.optBoolean("bot_orders", false))) { on -> app.setCfg("bot_orders", on, if (on) "El bot acepta órdenes escritas" else "El bot solo manda avisos") }
                    }
                }
                if (app.canBackup) {
                    Gap(14.dp)
                    Label("Copia de ajustes")
                    Gap(6.dp)
                    Sub("Guarda en el teléfono las listas y los ajustes de esta tele, para recuperarlos o pasarlos a otra. No incluye claves.",
                        maxLines = 3, modifier = Modifier.padding(horizontal = 6.dp))
                    Gap(10.dp)
                    BigButton("Guardar copia de " + app.activeName, Modifier.fillMaxWidth(), tonal = true) { app.saveBackup() }
                    app.backups().forEach { b ->
                        Gap(8.dp)
                        val date = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale("es")).format(java.util.Date(b.at))
                        BigButton(
                            if (b.slot == app.activeSlot) "Restaurar la copia del $date" else "Traer listas y despertador de ${b.name}",
                            Modifier.fillMaxWidth(), tonal = true,
                        ) { app.restoreBackup(b.slot) }
                    }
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
            OptionRow(if (tr.telegramReady()) "Cambiar el bot de Mochi TV" else "Poner el bot de Mochi TV", "Para manejar las teles fuera de casa (el bot del celular, no el de la tele)", Ic.key, onClick = { app.sheet = Sheet.Bot })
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
            // 5.1: el repo de las APK es público: se busca aunque no haya token de GitHub
            run {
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

/** «Chromecast muestra xodalive (Kick)» con lo que dicen las otras teles; null si ninguna muestra nada. */
fun peersText(peers: org.json.JSONObject): String? {
    val list = peers.optJSONArray("others").objects()
    if (list.isEmpty()) return null
    return list.joinToString(" · ") { o ->
        o.optString("name").ifEmpty { "Otra tele" } + " muestra " + o.optString("ch") + if (o.optString("pf") == "kick") " (Kick)" else ""
    }
}
