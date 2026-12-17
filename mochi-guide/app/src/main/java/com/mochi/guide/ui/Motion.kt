package com.mochi.guide.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Movimiento de la app, al estilo de Mochy Music: resortes suaves, cosas que suben al aparecer y tarjetas que
 * se hunden al tocarlas. [speed] lo ajustás en Ajustes; [reduce] lo apaga casi todo.
 */
data class Motion(val speed: Float = 1f, val reduce: Boolean = false) {
    private val stiffness get() = Spring.StiffnessMediumLow * speed * speed

    fun <T> spring(): FiniteAnimationSpec<T> =
        if (reduce) tween(0) else spring(dampingRatio = 0.82f, stiffness = stiffness)

    /** Resorte con un poco de rebote, para lo que se expande o cambia de tamaño. */
    fun <T> bouncy(): FiniteAnimationSpec<T> =
        if (reduce) tween(0) else spring(dampingRatio = 0.72f, stiffness = stiffness)

    fun intOffset(): FiniteAnimationSpec<IntOffset> = spring()

    fun ms(base: Int): Int = if (reduce) 0 else (base / speed).toInt()
}

val LocalMotion = compositionLocalOf { Motion() }

/** Sube y aparece al entrar (escalonado por [index]). */
fun Modifier.appear(index: Int = 0): Modifier = composed {
    val motion = LocalMotion.current
    if (motion.reduce) return@composed Modifier
    val progress = remember { Animatable(0f) }
    val lift = with(LocalDensity.current) { 36.dp.toPx() }
    LaunchedEffect(Unit) {
        delay(motion.ms(40 * index.coerceAtMost(7)).toLong())
        launch { progress.animateTo(1f, motion.spring()) }
    }
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * lift
        val s = 0.96f + 0.04f * p
        scaleX = s
        scaleY = s
    }
}

/** Se hunde un poco mientras lo apretás. */
fun Modifier.pressScale(source: MutableInteractionSource): Modifier = composed {
    val motion = LocalMotion.current
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && !motion.reduce) 0.965f else 1f, motion.bouncy(), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}
