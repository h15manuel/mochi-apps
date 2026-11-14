package com.casita.tele

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun ControlScreen(app: AppState) {
    val p = LocalPal.current
    var pad by rememberSaveable { mutableStateOf(false) }
    val haptic = rememberHaptic()

    // ── a qué aparato le habla el control ──
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilterChip("Chromecast", app.ctrlTarget.isEmpty() || app.adbTarget == null, icon = Ic.tv) { app.selectTarget("") }
        app.adbDevices.forEach { d ->
            var armed by remember(d.id) { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(armed) { if (armed) { delay(3000); armed = false } }
            val sel = app.ctrlTarget == d.id
            FilterChip(if (armed) "¿Quitar? Tocá otra vez" else d.name, sel, icon = Ic.tv) {
                when {
                    armed -> { armed = false; app.removeAdb(d) }
                    sel -> armed = true          // tocar el que ya está elegido ofrece quitarlo
                    else -> app.selectTarget(d.id)
                }
            }
        }
        FilterChip("Agregar", false, icon = Ic.add) { app.sheet = Sheet.AddAdb }
    }
    Gap(16.dp)

    if (app.adbTarget == null && app.route == "telegram") {
        Card(Modifier.fillMaxWidth()) {
            CardHeader(Ic.wifi, "Fuera de casa")
            Gap(12.dp)
            Sub("El control y el touchpad funcionan con el Wi‑Fi de casa. Por Telegram igual podés abrir canales, apps y el despertador.", maxLines = 4)
        }
        return
    }

    Segmented(listOf("Botones" to Ic.remote, "Touchpad" to Ic.touch), if (pad) 1 else 0) { i ->
        pad = i == 1
        if (pad) app.touch("p") else app.touchClose()
    }
    DisposableEffect(Unit) { onDispose { app.touchClose() } }
    // el touchpad abierto sigue al aparato elegido
    androidx.compose.runtime.LaunchedEffect(app.ctrlTarget) { if (pad) app.touch("p") }
    Gap(18.dp)

    if (!pad) {
        // ── cruceta ──
        Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(horizontal = 36.dp).clip(CircleShape).background(p.card)) {
            val k = { key: String -> haptic(false); app.key(key) }
            DirKey(Ic.up, Modifier.align(Alignment.TopCenter)) { k("up") }
            DirKey(Ic.down, Modifier.align(Alignment.BottomCenter)) { k("down") }
            DirKey(Ic.left, Modifier.align(Alignment.CenterStart)) { k("left") }
            DirKey(Ic.right, Modifier.align(Alignment.CenterEnd)) { k("right") }
            Box(
                Modifier.align(Alignment.Center).fillMaxSize(.4f).tap(strong = true) { app.key("select") }.clip(Cookie).background(p.pri),
                contentAlignment = Alignment.Center,
            ) { Text("OK", color = p.onPri, fontFamily = Fonts.display, fontSize = 24.sp) }
        }
        Gap(18.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyButton(Ic.back, "Atrás", Modifier.weight(1f)) { app.key("back") }
            KeyButton(Ic.home, "Inicio", Modifier.weight(1f)) { app.key("home") }
            KeyButton(Ic.playPause, "Pausa", Modifier.weight(1f)) { app.key("play_pause") }
        }
        Gap(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyButton(Ic.volDown, "Bajar", Modifier.weight(1f)) { app.key("volume_down") }
            KeyButton(Ic.mute, "Silencio", Modifier.weight(1f)) { app.key("mute") }
            KeyButton(Ic.volUp, "Subir", Modifier.weight(1f)) { app.key("volume_up") }
        }
    } else {
        TouchPad(app)
        Gap(14.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyButton(Ic.back, "Atrás", Modifier.weight(1f)) { app.touch("k back") }
            KeyButton(Ic.home, "Inicio", Modifier.weight(1f)) { app.touch("k home") }
            KeyButton(Ic.keyboard, "Teclado", Modifier.weight(1f)) { app.sheet = Sheet.Keyboard }
            KeyButton(Ic.playPause, "Pausa", Modifier.weight(1f)) { app.touch("k play_pause") }
        }
    }
}

@Composable
private fun DirKey(icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(modifier.padding(6.dp).size(68.dp).tap(pressed = .85f, onClick = onClick).clip(CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(40.dp), tint = p.on)
    }
}

@Composable
private fun KeyButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Card(modifier, shape = RoundedCornerShape(24.dp), pad = 12.dp, onClick = onClick) {
        Icon(icon, label, Modifier.size(22.dp).align(Alignment.CenterHorizontally), tint = p.on)
        Gap(6.dp)
        Text(label, Modifier.align(Alignment.CenterHorizontally), color = p.onVar, fontFamily = Fonts.semi, fontSize = 12.sp, maxLines = 1)
    }
}

/** Touchpad: deslizar mueve, tocar hace clic, mantener arrastra, dos dedos desplazan (tocar con dos = atrás). */
@Composable
private fun TouchPad(app: AppState) {
    val p = LocalPal.current
    val haptic = rememberHaptic()
    var dot by remember { mutableStateOf<Offset?>(null) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier.fillMaxWidth().height(340.dp).clip(R36).background(p.card)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    val start = System.currentTimeMillis()
                    var last = first.position
                    var moved = 0f
                    var twoFingers = false
                    var dragging = false
                    var accX = 0f
                    var accY = 0f
                    var scroll = 0f
                    dot = first.position
                    var longJob: Job? = scope.launch {
                        delay(450)
                        if (moved < 8f) { dragging = true; app.touch("b 1 1"); haptic(true) }
                    }
                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) { twoFingers = true; longJob?.cancel() }
                        val c = pressed.first()
                        val dx = (c.position.x - last.x) / density   // en dp, como la versión web
                        val dy = (c.position.y - last.y) / density
                        last = c.position
                        dot = c.position
                        moved += abs(dx) + abs(dy)
                        if (moved > 8f) longJob?.cancel()
                        if (pressed.size >= 2) {
                            scroll += dy
                            val w = (scroll / 18f).toInt()
                            if (w != 0) { app.touch("w ${-w}"); scroll -= w * 18f }
                        } else {
                            val sp = hypot(dx, dy)
                            val gain = 1.6f + min(3.2f, sp * 0.12f)   // lento = preciso, rápido = lejos
                            accX += dx * gain
                            accY += dy * gain
                            val ix = accX.roundToInt()
                            val iy = accY.roundToInt()
                            if (ix != 0 || iy != 0) { app.touch("m $ix $iy"); accX -= ix; accY -= iy }
                        }
                        ev.changes.forEach { it.consume() }
                    }
                    longJob?.cancel()
                    longJob = null
                    dot = null
                    when {
                        dragging -> app.touch("b 1 0")
                        System.currentTimeMillis() - start < 260 && moved < 12f -> { haptic(false); app.touch(if (twoFingers) "k back" else "c 1") }
                    }
                }
            },
    ) {
        val d = dot
        if (d != null) Box(Modifier.offset { IntOffset(d.x.roundToInt() - 36, d.y.roundToInt() - 36) }.size(26.dp).clip(Cookie).background(p.pri.copy(alpha = .5f)))
        else Sub(
            "Deslizá para mover · tocá para hacer clic · mantené para arrastrar · dos dedos para desplazar",
            modifier = Modifier.align(Alignment.Center).padding(36.dp), maxLines = 4,
        )
    }
}
