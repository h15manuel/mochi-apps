package com.mochi.twitch

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
fun ChannelsScreen(app: AppState) {
    val p = LocalPal.current
    val s = app.state ?: return
    var q by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { if (app.followed == null) app.loadFollowed() }

    // ── buscador en píldora ──
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(p.card).height(52.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.search, null, Modifier.size(22.dp), tint = p.onVar)
        Box(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) Text("Buscar canal en Twitch", color = p.onVar, fontFamily = Fonts.medium, fontSize = 16.sp)
            BasicTextField(
                q, { q = it; app.search(it) }, Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = p.on, fontFamily = Fonts.medium, fontSize = 16.sp),
                singleLine = true, cursorBrush = SolidColor(p.pri),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
        }
        if (q.isNotEmpty()) Icon(Ic.close, "Borrar", Modifier.size(24.dp).tap { q = ""; app.search("") }, tint = p.onVar)
    }

    // ── estilo Mochy: tarjetas con número grande y fotos asomando (como la Biblioteca de Mochy Music) ──
    if (Fonts.mochy && q.isBlank()) {
        val live = app.followed.orEmpty()
        val mine = s.optJSONArray("channels").objects()
        val streaks = s.optJSONObject("twitch_web")?.optJSONArray("streaks").objects().filter { it.optInt("v") > 0 }
        Gap(16.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigTile("En vivo", live.size, live.take(2).map { it.optString("avatar") }, Modifier.weight(1f))
            BigTile("Tu lista", mine.size, mine.take(2).map { it.optString("avatar") }, Modifier.weight(1f))
        }
        if (streaks.isNotEmpty()) {
            Gap(12.dp)
            val best = streaks.maxByOrNull { it.optInt("v") }
            BigTile("Rachas", streaks.size, emptyList(), Modifier.fillMaxWidth(),
                note = best?.let { "La más larga: 🔥" + it.optInt("v") + " en " + it.optString("ch") })
        }
    }

    val results = app.searchResults
    if (q.isNotBlank() && results != null) {
        Section("Resultados")
        Card(Modifier.fillMaxWidth().animateContentSize(springSoft()), pad = 10.dp) {
            if (results.isEmpty()) Sub("Sin resultados", modifier = Modifier.padding(12.dp))
            results.forEachIndexed { i, c -> androidx.compose.runtime.key(c.optString("login").lowercase()) {
                ChannelRow(c, c.optBoolean("live"), if (c.optBoolean("live")) liveSub(c) else "Desconectado", onClick = { app.openChannel(c.optString("login"), c.optString("name")) }, index = i) {
                    SmallButton("+ Lista") { app.addChannel(c.optString("login"), c.optString("name")) }
                }
            } }
        }
    }

    // ── canales que sigues ──
    Section("Seguidos en vivo", if (app.twitchUser) "Actualizar" else null) { app.loadFollowed() }
    Card(Modifier.fillMaxWidth().animateContentSize(springSoft()), pad = if (app.twitchUser) 10.dp else 22.dp) {
        val code = app.twitchCode
        when {
            code != null -> {
                Sub("1. Se abrió ${code.optString("url")}. 2. Escribe este código y acepta:")
                Gap(12.dp)
                Text(code.optString("code"), Modifier.align(Alignment.CenterHorizontally), color = p.pri, fontFamily = Fonts.display, fontSize = 32.sp)
                Gap(6.dp)
                Sub("Esperando que autorices…")
            }
            !app.twitchUser -> {
                Sub("Conectá tu cuenta de Twitch para ver acá los canales que sigues cuando están en vivo.")
                Gap(14.dp)
                BigButton("Conectar mi Twitch", icon = Ic.person) { app.twitchLogin() }
            }
            app.followedError != null -> Sub("No pude traer tus canales: ${app.followedError}", modifier = Modifier.padding(12.dp))
            app.followed == null -> Sub("Cargando…", modifier = Modifier.padding(12.dp))
            app.followed!!.isEmpty() -> Sub("Ninguno de los canales que sigues está en vivo", modifier = Modifier.padding(12.dp))
            else -> app.followed!!.forEachIndexed { i, c -> androidx.compose.runtime.key(c.optString("login").lowercase()) {
                ChannelRow(c, true, liveSub(c), onClick = { app.openChannel(c.optString("login"), c.optString("name")) }, index = i) {
                    SmallButton("+ Lista") { app.addChannel(c.optString("login"), c.optString("name")) }
                }
            } }
        }
    }

    // ── lista del automático ──
    val chans = s.optJSONArray("channels").objects()
    Section(if (Fonts.mochy) "Tu lista" else "Mi lista del automático", if (editing) "Listo" else "Editar") { editing = !editing }
    Card(Modifier.fillMaxWidth(), pad = 10.dp) {
        if (chans.isEmpty()) Sub(if (Fonts.mochy) "Vacía · busca un canal y toca +" else "La lista está vacía. Busca un canal arriba y toca «+ Lista».", modifier = Modifier.padding(12.dp))
        chans.forEachIndexed { i, c -> androidx.compose.runtime.key(c.optString("login").lowercase()) {
            val sub = if (c.optBoolean("live")) liveSub(c) else app.endedText(c.optString("login"))
            ChannelRow(c, c.optBoolean("live"), sub, onClick = if (editing) null else ({ app.openChannel(c.optString("login"), c.optString("name")) }), index = i) {
                if (editing) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RoundIcon(Ic.arrowUp, enabled = i > 0) { app.moveChannel(i, -1) }
                    RoundIcon(Ic.arrowDown, enabled = i < chans.lastIndex) { app.moveChannel(i, 1) }
                    RoundIcon(Ic.close, tint = p.live) { app.moveChannel(i, 0) }
                } else if (c.optBoolean("live")) Pill("EN VIVO", p.live, Color.White)
                else Text("${i + 1}º", color = p.onVar, fontFamily = Fonts.title, fontSize = 14.sp)
            }
        } }
    }
    if (!Fonts.mochy) Sub(
        "El automático abre el primero de esta lista que esté en vivo. Para agregar, busca arriba y toca «+ Lista».",
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp), maxLines = 3,
    )

    // ── lista de Kick (Mochi Hija 2.7+) ──
    val kick = s.optJSONObject("kick") ?: return
    val kchans = kick.optJSONArray("channels").objects()
    var kEditing by rememberSaveable { mutableStateOf(false) }
    var kq by rememberSaveable { mutableStateOf("") }
    Section(if (Fonts.mochy) "Kick" else "Mi lista de Kick", if (kEditing) "Listo" else "Editar") { kEditing = !kEditing }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(p.card).height(52.dp).padding(start = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (kq.isEmpty()) Text("Canal de Kick (kick.com/…)", color = p.onVar, fontFamily = Fonts.medium, fontSize = 16.sp)
            BasicTextField(
                kq, { kq = it.take(80) }, Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = p.on, fontFamily = Fonts.medium, fontSize = 16.sp),
                singleLine = true, cursorBrush = SolidColor(p.pri),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (kq.isNotBlank()) { app.addKick(kq); kq = "" }; focus.clearFocus() }),
            )
        }
        if (kq.isNotBlank()) SmallButton("+ Lista") { app.addKick(kq); kq = ""; focus.clearFocus() }
    }
    Gap(10.dp)
    Card(Modifier.fillMaxWidth(), pad = 10.dp) {
        if (kchans.isEmpty()) Sub("Sin canales de Kick. Escribe uno arriba.", modifier = Modifier.padding(12.dp))
        kchans.forEachIndexed { i, c -> androidx.compose.runtime.key("k" + c.optString("login").lowercase()) {
            val live = c.optBoolean("live")
            ChannelRow(c, live, if (live) liveSub(c) else "Desconectado", onClick = if (kEditing) null else ({ app.openKick(c.optString("login"), c.optString("name")) }), index = i) {
                if (kEditing) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RoundIcon(Ic.arrowUp, enabled = i > 0) { app.moveKick(i, -1) }
                    RoundIcon(Ic.arrowDown, enabled = i < kchans.lastIndex) { app.moveKick(i, 1) }
                    RoundIcon(Ic.close, tint = p.live) { app.moveKick(i, 0) }
                } else if (live) Pill("EN VIVO", p.live, Color.White)
                else Text("${i + 1}º", color = p.onVar, fontFamily = Fonts.title, fontSize = 14.sp)
            }
        } }
    }
    val warn = when {
        !kick.optBoolean("installed", true) -> "La app de Kick no está instalada en " + app.activeName + "."
        kick.optString("error").isNotEmpty() -> kick.optString("error")
        !kick.optBoolean("keys") -> "Sin claves de desarrollador de Kick la tele usa la página de Kick, que a veces bloquea."
        else -> null
    }
    Sub(
        "Twitch va primero: Kick se abre cuando no hay nadie de tu lista de Twitch en vivo." + (warn?.let { "\n⚠️ $it" } ?: ""),
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp), maxLines = 5,
    )
}

fun liveSub(c: JSONObject): String = c.optString("game").ifEmpty { "En vivo" } +
    if (c.optInt("viewers") > 0) " · " + fmtViewers(c.optInt("viewers")) else ""

@Composable
fun ChannelRow(c: JSONObject, live: Boolean, sub: String, onClick: (() -> Unit)?, index: Int = 0, trailing: @Composable () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().enter(index).clip(RoundedCornerShape(26.dp)).then(if (onClick != null) Modifier.tap(pressed = .98f, onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(c.optString("avatar"), 42.dp, live = live)
        Column(Modifier.weight(1f)) {
            Text(c.optString("name").ifEmpty { c.optString("login") }, color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Sub(sub, maxLines = 1)
        }
        trailing()
    }
}

@Composable
fun SmallButton(text: String, onClick: () -> Unit) {
    val p = LocalPal.current
    if (Fonts.mochy && text == "+ Lista") {
        Box(Modifier.size(42.dp).clip(androidx.compose.foundation.shape.CircleShape).background(p.surfHighest).tap(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(Ic.add, "Agregar a la lista", Modifier.size(22.dp), tint = p.on)
        }
        return
    }
    Text(
        text, Modifier.tap(onClick = onClick).clip(RoundedCornerShape(50)).background(p.secCont).padding(horizontal = 12.dp, vertical = 7.dp),
        color = p.onSecCont, fontFamily = Fonts.semi, fontSize = 13.sp,
    )
}

@Composable
fun RoundIcon(icon: ImageVector, enabled: Boolean = true, tint: Color = LocalPal.current.on, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(
        Modifier.size(34.dp).then(if (enabled) Modifier.tap(onClick = onClick) else Modifier).clip(CircleShape).background(p.surfHigh),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(17.dp), tint = if (enabled) tint else tint.copy(alpha = .3f)) }
}

/** Tarjeta de la Biblioteca de Mochy: título, número enorme y hasta dos fotos asomando abajo a la derecha. */
@Composable
fun BigTile(title: String, count: Int, avatars: List<String>, modifier: Modifier = Modifier, note: String? = null) {
    val p = LocalPal.current
    Box(modifier.height(if (note != null) 132.dp else 118.dp).clip(RoundedCornerShape(26.dp)).background(p.card)) {
        Column(Modifier.padding(start = 18.dp, top = 16.dp, end = 18.dp)) {
            Text(title, color = p.on, fontFamily = Fonts.title, fontSize = 19.sp, maxLines = 1)
            Text(count.toString(), color = p.on, fontFamily = Fonts.display, fontSize = 46.sp, lineHeight = 50.sp)
            if (note != null) Text(note, color = p.onVar, fontFamily = Fonts.medium, fontSize = 13.sp, maxLines = 1)
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 0.dp, bottom = 0.dp), horizontalArrangement = Arrangement.spacedBy((-18).dp)) {
            avatars.filter { it.isNotEmpty() }.forEachIndexed { i, a ->
                Box(Modifier.graphicsLayer { rotationZ = if (i == 0) -10f else 6f; translationY = 14f * (1 - i) }) { Avatar(a, 54.dp, shape = RoundedCornerShape(14.dp)) }
            }
        }
    }
}
