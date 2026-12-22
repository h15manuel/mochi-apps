package com.mochi.twitch

import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ── movimiento Material 3 Expressive: muelles con rebote ─────────────────────
fun <T> springFast() = spring<T>(dampingRatio = 0.55f, stiffness = 900f)
fun <T> springSpatial() = spring<T>(dampingRatio = 0.7f, stiffness = 380f)
fun <T> springSoft() = spring<T>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

// ── íconos Material (rellenos, 24×24) ────────────────────────────────────────
private fun icon(vararg d: String): ImageVector {
    val b = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    for (p in d) b.addPath(PathParser().parsePathString(p).toNodes(), fill = SolidColor(Color.Black))
    return b.build()
}

object Ic {
    val home = icon("M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z")
    val tv = icon("M21 3H3c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h5v2h8v-2h5c1.1 0 1.99-.9 1.99-2L23 5c0-1.1-.9-2-2-2zm0 14H3V5h18v12z")
    val remote = icon("M15 9H9c-.55 0-1 .45-1 1v12c0 .55.45 1 1 1h6c.55 0 1-.45 1-1V10c0-.55-.45-1-1-1zm-3 6c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zM7.05 6.05l1.41 1.41C9.37 6.56 10.62 6 12 6s2.63.56 3.54 1.46l1.41-1.41C15.68 4.78 13.93 4 12 4s-3.68.78-4.95 2.05zM12 0C8.96 0 6.21 1.23 4.22 3.22l1.41 1.41C7.26 3.01 9.51 2 12 2s4.74 1.01 6.36 2.64l1.41-1.41C17.79 1.23 15.04 0 12 0z")
    val gear = icon("M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z")
    val eye = icon("M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z")
    val heart = icon("M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z")
    val cam = icon("M9 2L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z", "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 1 0 0 6.4z")
    val check = icon("M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z")
    val add = icon("M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val trend = icon("M16 6l2.29 2.29-4.88 4.88-4-4L2 16.59 3.41 18l6-6 4 4 6.3-6.29L22 12V6z")
    val thermo = icon("M15 13V5c0-1.66-1.34-3-3-3S9 3.34 9 5v8c-1.21.91-2 2.37-2 4 0 2.76 2.24 5 5 5s5-2.24 5-5c0-1.63-.79-3.09-2-4zm-4-8c0-.55.45-1 1-1s1 .45 1 1h-1v1h1v2h-1v1h1v2h-2V5z")
    val alarm = icon("M22 5.72l-4.6-3.86-1.29 1.53 4.6 3.86L22 5.72zM7.88 3.39L6.6 1.86 2 5.71l1.29 1.53 4.59-3.85zM12.5 8H11v6l4.75 2.85.75-1.23-4-2.37V8zM12 4c-4.97 0-9 4.03-9 9s4.02 9 9 9c4.97 0 9-4.03 9-9s-4.03-9-9-9zm0 16c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z")
    val apps = icon("M4 8h4V4H4v4zm6 12h4v-4h-4v4zm-6 0h4v-4H4v4zm0-6h4v-4H4v4zm6 0h4v-4h-4v4zm6-10v4h4V4h-4zm-6 4h4V4h-4v4zm6 6h4v-4h-4v4zm0 6h4v-4h-4v4z")
    val music = icon("M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z")
    val search = icon("M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z")
    val auto = icon("M12 6v3l4-4-4-4v3c-4.42 0-8 3.58-8 8 0 1.57.46 3.03 1.24 4.26L6.7 14.8c-.45-.83-.7-1.79-.7-2.8 0-3.31 2.69-6 6-6zm6.76 1.74L17.3 9.2c.44.84.7 1.79.7 2.8 0 3.31-2.69 6-6 6v-3l-4 4 4 4v-3c4.42 0 8-3.58 8-8 0-1.57-.46-3.03-1.24-4.26z")
    val chip = icon("M15 9H9v6h6V9zm-2 4h-2v-2h2v2zm8-2V9h-2V7c0-1.1-.9-2-2-2h-2V3h-2v2h-2V3H9v2H7c-1.1 0-2 .9-2 2v2H3v2h2v2H3v2h2v2c0 1.1.9 2 2 2h2v2h2v-2h2v2h2v-2h2c1.1 0 2-.9 2-2v-2h2v-2h-2v-2h2zm-4 6H7V7h10v10z")
    val disk = icon("M2 20h20v-4H2v4zm2-3h2v2H4v-2zM2 4v4h20V4H2zm4 3H4V5h2v2zm-4 7h20v-4H2v4zm2-3h2v2H4v-2z")
    val palette = icon("M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9c.83 0 1.5-.67 1.5-1.5 0-.39-.15-.74-.39-1.01-.23-.26-.38-.61-.38-.99 0-.83.67-1.5 1.5-1.5H16c2.76 0 5-2.24 5-5 0-4.42-4.03-8-9-8zm-5.5 9c-.83 0-1.5-.67-1.5-1.5S5.67 9 6.5 9 8 9.67 8 10.5 7.33 12 6.5 12zm3-4C8.67 8 8 7.33 8 6.5S8.67 5 9.5 5s1.5.67 1.5 1.5S10.33 8 9.5 8zm5 0c-.83 0-1.5-.67-1.5-1.5S13.67 5 14.5 5s1.5.67 1.5 1.5S15.33 8 14.5 8zm3 4c-.83 0-1.5-.67-1.5-1.5S16.67 9 17.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z")
    val image = icon("M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z")
    val autoMode = icon("M10.85 12.65h2.3L12 9l-1.15 3.65zM20 8.69V4h-4.69L12 .69 8.69 4H4v4.69L.69 12 4 15.31V20h4.69L12 23.31 15.31 20H20v-4.69L23.31 12 20 8.69zM14.3 16l-.7-2h-3.2l-.7 2H7.8L11 7h2l3.2 9h-1.9z")
    val sun = icon("M12 7c-2.76 0-5 2.24-5 5s2.24 5 5 5 5-2.24 5-5-2.24-5-5-5zM2 13h2c.55 0 1-.45 1-1s-.45-1-1-1H2c-.55 0-1 .45-1 1s.45 1 1 1zm18 0h2c.55 0 1-.45 1-1s-.45-1-1-1h-2c-.55 0-1 .45-1 1s.45 1 1 1zM11 2v2c0 .55.45 1 1 1s1-.45 1-1V2c0-.55-.45-1-1-1s-1 .45-1 1zm0 18v2c0 .55.45 1 1 1s1-.45 1-1v-2c0-.55-.45-1-1-1s-1 .45-1 1zM5.99 4.58c-.39-.39-1.03-.39-1.41 0-.39.39-.39 1.03 0 1.41l1.06 1.06c.39.39 1.03.39 1.41 0s.39-1.03 0-1.41L5.99 4.58zm12.37 12.37c-.39-.39-1.03-.39-1.41 0-.39.39-.39 1.03 0 1.41l1.06 1.06c.39.39 1.03.39 1.41 0 .39-.39.39-1.03 0-1.41l-1.06-1.06zm1.06-10.96c.39-.39.39-1.03 0-1.41-.39-.39-1.03-.39-1.41 0l-1.06 1.06c-.39.39-.39 1.03 0 1.41s1.03.39 1.41 0l1.06-1.06zM7.05 18.36c.39-.39.39-1.03 0-1.41-.39-.39-1.03-.39-1.41 0l-1.06 1.06c-.39.39-.39 1.03 0 1.41s1.03.39 1.41 0l1.06-1.06z")
    val moon = icon("M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9 9-4.03 9-9c0-.46-.04-.92-.1-1.36-.98 1.37-2.58 2.26-4.4 2.26-2.98 0-5.4-2.42-5.4-5.4 0-1.81.89-3.42 2.26-4.4-.44-.06-.9-.1-1.36-.1z")
    val up = icon("M7.41 15.41L12 10.83l4.59 4.58L18 14l-6-6-6 6z")
    val down = icon("M7.41 8.59L12 13.17l4.59-4.58L18 10l-6 6-6-6 1.41-1.41z")
    val left = icon("M15.41 16.59L10.83 12l4.58-4.59L14 6l-6 6 6 6 1.41-1.41z")
    val right = icon("M8.59 16.59L13.17 12 8.59 7.41 10 6l6 6-6 6-1.41-1.41z")
    val back = icon("M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z")
    val playPause = icon("M2 6v12l8-6zM12 6h3v12h-3zM17 6h3v12h-3z")
    val volUp = icon("M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z")
    val volDown = icon("M18.5 12c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM5 9v6h4l5 5V4L9 9H5z")
    val mute = icon("M16.5 12c0-1.77-1.02-3.29-2.5-4.03v2.21l2.45 2.45c.03-.2.05-.41.05-.63zm2.5 0c0 .94-.2 1.82-.54 2.64l1.51 1.51C20.63 14.91 21 13.5 21 12c0-4.28-2.99-7.86-7-8.77v2.06c2.89.86 5 3.54 5 6.71zM4.27 3L3 4.27 7.73 9H3v6h4l5 5v-6.73l4.25 4.25c-.67.52-1.42.93-2.25 1.18v2.06c1.38-.31 2.63-.95 3.69-1.81L19.73 21 21 19.73l-9-9L4.27 3zM12 4L9.91 6.09 12 8.18V4z")
    val keyboard = icon("M20 5H4c-1.1 0-1.99.9-1.99 2L2 17c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm-9 3h2v2h-2V8zm0 3h2v2h-2v-2zM8 8h2v2H8V8zm0 3h2v2H8v-2zm-1 2H5v-2h2v2zm0-3H5V8h2v2zm9 7H8v-2h8v2zm0-4h-2v-2h2v2zm0-3h-2V8h2v2zm3 3h-2v-2h2v2zm0-3h-2V8h2v2z")
    val touch = icon("M9 11.24V7.5C9 6.12 10.12 5 11.5 5S14 6.12 14 7.5v3.74c1.21-.81 2-2.18 2-3.74C16 5.01 13.99 3 11.5 3S7 5.01 7 7.5c0 1.56.79 2.93 2 3.74zm9.84 4.63l-4.54-2.26c-.17-.07-.35-.11-.54-.11H13v-6c0-.83-.67-1.5-1.5-1.5S10 6.67 10 7.5v10.74l-3.43-.72c-.08-.01-.15-.03-.24-.03-.31 0-.59.13-.79.33l-.79.8 4.94 4.94c.27.27.65.44 1.06.44h6.79c.75 0 1.33-.55 1.44-1.28l.75-5.27c.01-.07.02-.14.02-.2 0-.62-.38-1.16-.91-1.38z")
    val close = icon("M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z")
    val upload = icon("M5 20h14v-2H5v2zm0-10h4v6h6v-6h4l-7-7-7 7z")
    val sweep = icon("M15 16h4v2h-4zm0-8h7v2h-7zm0 4h6v2h-6zM3 18c0 1.1.9 2 2 2h6c1.1 0 2-.9 2-2V8H3v10zM14 5h-3l-1-1H6L5 5H2v2h12z")
    val key = icon("M12.65 10C11.83 7.67 9.61 6 7 6c-3.31 0-6 2.69-6 6s2.69 6 6 6c2.61 0 4.83-1.67 5.65-4H17v4h4v-4h2v-4H12.65zM7 14c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2z")
    val info = icon("M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z")
    val person = icon("M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z")
    val bell = icon("M12 22c1.1 0 2-.9 2-2h-4c0 1.1.89 2 2 2zm6-6v-5c0-3.07-1.64-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5s-1.5.67-1.5 1.5v.68C7.63 5.36 6 7.92 6 11v5l-2 2v1h16v-1l-2-2z")
    val edit = icon("M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z")
    val refresh = icon("M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z")
    val play = icon("M8 5v14l11-7z")
    val stop = icon("M6 6h12v12H6z")
    val power = icon("M13 3h-2v10h2V3zm4.83 2.17l-1.42 1.42C17.99 7.86 19 9.81 19 12c0 3.87-3.13 7-7 7s-7-3.13-7-7c0-2.19 1.01-4.14 2.58-5.42L6.17 5.17C4.23 6.82 3 9.26 3 12c0 4.97 4.03 9 9 9s9-4.03 9-9c0-2.74-1.23-5.18-3.17-6.83z")
    val wifi = icon("M1 9l2 2c4.97-4.97 13.03-4.97 18 0l2-2C16.93 2.93 7.08 2.93 1 9zm8 8l3 3 3-3c-1.65-1.66-4.34-1.66-6 0zm-4-4l2 2c2.76-2.76 7.24-2.76 10 0l2-2C15.14 9.14 8.87 9.14 5 13z")
    val send = icon("M2.01 21L23 12 2.01 3 2 10l15 2-15 2z")
    val arrowUp = icon("M4 12l1.41 1.41L11 7.83V20h2V7.83l5.58 5.59L20 12l-8-8-8 8z")
    val arrowDown = icon("M20 12l-1.41-1.41L13 16.17V4h-2v12.17l-5.58-5.59L4 12l8 8 8-8z")
    val link = icon("M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7c-2.76 0-5 2.24-5 5s2.24 5 5 5h4v-1.9H7c-1.71 0-3.1-1.39-3.1-3.1zM8 13h8v-2H8v2zm9-6h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1-3.1 3.1h-4V17h4c2.76 0 5-2.24 5-5s-2.24-5-5-5z")
}

// ── formas expresivas: galleta (como el día elegido en Cajita) y trébol ──────
/** Círculo con [lobes] ondas suaves. amp = profundidad de la onda (0..0.2). */
class WavyShape(private val lobes: Int, private val amp: Float, private val rotation: Float = 0f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = minOf(cx, cy)
        val steps = 144
        for (i in 0..steps) {
            val t = (i / steps.toFloat()) * 2f * PI.toFloat()
            val k = 1f - amp + amp * cos(lobes * (t + rotation))
            val x = cx + cos(t) * r * k
            val y = cy + sin(t) * r * k
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return Outline.Generic(p)
    }
}

val Cookie = WavyShape(9, .07f)
val Clover = WavyShape(4, .11f, (PI / 4).toFloat())
val Flower = WavyShape(6, .09f)

// ── vibración corta ──────────────────────────────────────────────────────────
@Composable
fun rememberHaptic(): (Boolean) -> Unit {
    val view = LocalView.current
    return remember(view) { { strong -> view.performHapticFeedback(if (strong) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY) } }
}

/** Al apretar, se encoge con muelle (Material 3 Expressive). */
@Composable
fun Modifier.pressSpring(source: MutableInteractionSource, pressed: Float = .95f): Modifier {
    val p by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (p) pressed else 1f, springFast(), label = "press")
    return this.graphicsLayer { scaleX = s; scaleY = s }
}

/**
 * Estilo Mochy (su press3D): al apretar se achica y se inclina en 3D hacia donde está el dedo; resorte sin rebote
 * (rigidez 420). Mochy usa 7° y 97 % en tarjetas, 4° y 98,5 % en la barra.
 */
@Composable
fun Modifier.press3D(maxTilt: Float = 7f, pressedScale: Float = .97f): Modifier {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val press = remember { androidx.compose.animation.core.Animatable(0f) }
    var at by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var w by remember { mutableStateOf(0f) }
    val spec = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)
    return this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull { it.pressed } ?: continue
                    if (size.width > 0 && size.height > 0) {
                        at = androidx.compose.ui.geometry.Offset(
                            (down.position.x / size.width * 2f - 1f).coerceIn(-1f, 1f), (down.position.y / size.height * 2f - 1f).coerceIn(-1f, 1f))
                        w = size.width.toFloat()
                    }
                    scope.launch { press.animateTo(1f, spec) }
                    while (true) {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (e.changes.none { it.pressed }) break
                    }
                    scope.launch { press.animateTo(0f, spec) }
                }
            }
        }
        .graphicsLayer {
            val t = press.value
            if (t > 0f) {
                val s = 1f - (1f - pressedScale) * t
                scaleX = s; scaleY = s
                rotationX = -at.y * maxTilt * t
                rotationY = at.x * maxTilt * t
                cameraDistance = (if (w > 0f) w else 1000f) * 3f
            }
        }
}

/** Toque con muelle + vibración, sin ripple gris (como Cajita). En el estilo Mochy, con la inclinación 3D de Mochy. */
@Composable
fun Modifier.tap(strong: Boolean = false, pressed: Float = .95f, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val haptic = rememberHaptic()
    val m = if (Fonts.mochy) this.press3D(pressedScale = if (pressed >= .98f) .985f else .97f, maxTilt = if (pressed >= .98f) 4f else 7f)
            else this.pressSpring(src, pressed)
    return m.clickable(src, null) { haptic(strong); onClick() }
}

// ── tarjetas ─────────────────────────────────────────────────────────────────
val R28 = RoundedCornerShape(28.dp)
val R36 = RoundedCornerShape(36.dp)
val R48 = RoundedCornerShape(48.dp)

@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = R28,
    color: Color = LocalPal.current.card,
    pad: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val m = modifier.then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier).clip(shape).background(color).padding(pad)
    Column(m, content = content)
}

/** Etiqueta en mayúsculas espaciadas («SOBRANTE», «CAJA CHICA»…). */
@Composable
fun Label(text: String, color: Color = LocalPal.current.onVar, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier, color = color, fontFamily = Fonts.semi, fontSize = 12.sp, letterSpacing = .1.em, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** Cifra grande (respeta «Tamaño de las cifras»). */
@Composable
fun Num(text: String, size: Float, color: Color = LocalPal.current.on, modifier: Modifier = Modifier, font: FontFamily = Fonts.number) =
    AnimatedContent(
        text, modifier, label = "num",
        transitionSpec = {
            (slideInVertically(springSpatial()) { it / 2 } + fadeIn(tween(180))) togetherWith
                (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120))) using SizeTransform(clip = false)
        },
    ) { t -> Text(t, color = color, fontFamily = font, fontSize = size.sp, letterSpacing = (-.02).em, maxLines = 1, overflow = TextOverflow.Ellipsis) }

/** Aparece subiendo y aclarándose; [index] escalona las filas de una lista. */
@Composable
fun Modifier.enter(index: Int = 0): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(minOf(index, 12) * 32L)
        a.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 320f))
    }
    return this.graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        translationY = (1f - a.value) * 36.dp.toPx()
        val s = 0.96f + 0.04f * a.value
        scaleX = s; scaleY = s
    }
}

@Composable
fun Sub(text: String, color: Color = LocalPal.current.onVar, maxLines: Int = 2, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, fontFamily = Fonts.medium, fontSize = 13.sp, lineHeight = 18.sp,
        maxLines = if (Fonts.mochy) maxLines.coerceAtMost(2) else maxLines, overflow = TextOverflow.Ellipsis)

/** Mosaico de dato: etiqueta, cifra, nota (como TOTAL DINERO / AVANCES). */
@Composable
fun StatTile(label: String, value: String, note: String? = null, modifier: Modifier = Modifier, valueColor: Color = LocalPal.current.on, size: Float = 30f, trailing: ImageVector? = null, onClick: (() -> Unit)? = null) {
    val p = LocalPal.current
    Card(modifier, shape = R28, pad = 18.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(label, modifier = Modifier.weight(1f))
            if (trailing != null) Icon(trailing, null, Modifier.size(18.dp), tint = p.violet)
        }
        Box(Modifier.height(6.dp))
        Num(value, size, valueColor)
        if (note != null) { Box(Modifier.height(4.dp)); Sub(note) }
    }
}

/** Píldora grande con ícono en burbuja (como «Depósito» / «Crédito»). */
@Composable
fun ActionPill(icon: ImageVector, label: String, bubble: Color, modifier: Modifier = Modifier, shape: Shape = Clover, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        modifier.tap(onClick = onClick).clip(RoundedCornerShape(50)).background(p.card).padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(44.dp).clip(shape).background(bubble), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Color.White)
        }
        Text(label, color = p.on, fontFamily = Fonts.title, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Botón circular de la cabecera (ojo, corazón, burbuja llena). */
@Composable
fun HeadButton(icon: ImageVector, tint: Color, filled: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(
        Modifier.size(if (Fonts.mochy) 46.dp else 44.dp).tap(onClick = onClick).clip(CircleShape)
            .background(if (filled) p.secCont else if (Fonts.mochy) p.surfHigh else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(24.dp), tint = tint) }
}

/**
 * Ajustes al estilo Mochy: una fila con el ícono en un círculo, el título y un resumen corto (los dos primeros datos).
 * Tocarla despliega todo (datos, controles y opciones). Así la pantalla queda limpia y sin párrafos.
 */
@Composable
private fun MochySection(
    icon: ImageVector, title: String, info: List<Pair<String, String>>, open: Boolean,
    always: (@Composable ColumnScope.() -> Unit)?, more: (@Composable ColumnScope.() -> Unit)?,
) {
    val p = LocalPal.current
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf(open) }
    val turn by animateFloatAsState(if (expanded) 90f else 0f, springSoft(), label = "chevron")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(p.card)) {
        Row(
            Modifier.fillMaxWidth().tap(pressed = .985f) { expanded = !expanded }.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(50.dp).clip(CircleShape).background(p.surfHighest), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(24.dp), tint = p.on)
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = p.on, fontFamily = Fonts.title, fontSize = 20.sp, letterSpacing = (-.01).em, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sum = info.take(2).joinToString(" · ") { it.second }
                if (sum.isNotEmpty()) Text(sum, color = p.onVar, fontFamily = Fonts.medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Ic.right, null, Modifier.size(22.dp).graphicsLayer { rotationZ = turn }, tint = p.onVar)
        }
        androidx.compose.animation.AnimatedVisibility(
            expanded,
            enter = androidx.compose.animation.expandVertically(spring(dampingRatio = .88f, stiffness = 300f)) + fadeIn(tween(200)),
            exit = androidx.compose.animation.shrinkVertically(tween(260)) + fadeOut(tween(150)),
        ) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                if (info.size > 2) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { info.drop(2).forEach { (k, v) -> InfoLine(k, v) } }
                    Box(Modifier.height(14.dp))
                }
                if (always != null) { always(); Box(Modifier.height(8.dp)) }
                if (more != null) more()
            }
        }
    }
}

/** Chip de filtro: seleccionado con ✓ y relleno tonal; si no, solo borde. */
@Composable
fun FilterChip(text: String, selected: Boolean, icon: ImageVector? = null, dot: Color? = null, onClick: () -> Unit = {}) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.tap(onClick = onClick).clip(shape)
            .background(if (selected) p.secCont.copy(alpha = if (p.wall) .92f else 1f) else Color.Transparent)
            .then(if (selected) Modifier else Modifier.border(1.5.dp, p.outline.copy(alpha = .7f), shape))
            .heightIn(min = 36.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            selected -> Box(Modifier.size(18.dp).clip(CircleShape).background(p.onSecCont), contentAlignment = Alignment.Center) {
                Icon(icon ?: Ic.check, null, Modifier.size(12.dp), tint = p.secCont)
            }
            dot != null -> Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            icon != null -> Icon(icon, null, Modifier.size(16.dp), tint = p.onVar)
        }
        Text(text, color = if (selected) p.onSecCont else p.onVar, fontFamily = Fonts.semi, fontSize = 14.sp, maxLines = 1)
    }
}

/** Grupo segmentado (Sistema · Claro · Oscuro). */
@Composable
fun Segmented(options: List<Pair<String, ImageVector?>>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val p = LocalPal.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, (label, ic) ->
            val sel = i == selected
            val outer = 26.dp
            val inner = 8.dp
            val shape = when {
                sel -> RoundedCornerShape(50)
                i == 0 -> RoundedCornerShape(outer, inner, inner, outer)
                i == options.lastIndex -> RoundedCornerShape(inner, outer, outer, inner)
                else -> RoundedCornerShape(inner)
            }
            Row(
                Modifier.weight(1f).tap { onSelect(i) }.clip(shape).background(if (sel) (if (p.dark) p.onPriCont else p.pri) else p.surfHigh)
                    .height(44.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                val fg = if (sel) (if (Fonts.mochy) p.onPri else if (p.dark) p.vivid else p.onPri) else p.on
                if (ic != null) { Icon(ic, null, Modifier.size(16.dp), tint = fg); Box(Modifier.width(6.dp)) }
                Text(label, color = fg, fontFamily = Fonts.semi, fontSize = 14.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Encabezado de sección dentro de una tarjeta (ícono en círculo vivo + título), como «Apariencia». */
@Composable
fun CardHeader(icon: ImageVector, title: String) {
    val p = LocalPal.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(if (Fonts.mochy) p.surfHighest else p.vivid), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Color.White)
        }
        Text(title, color = p.on, fontFamily = Fonts.medium, fontSize = 22.sp, letterSpacing = (-.01).em)
    }
}

/**
 * Tarjeta de Ajustes: encabezado limpio (ícono suelto, sin burbuja), unas líneas de información siempre a la vista
 * y, si hay más, «Ver más» despliega el resto. Recuerda si estaba abierta mientras la app sigue viva.
 */
@Composable
fun Section(
    icon: ImageVector,
    title: String,
    info: List<Pair<String, String>> = emptyList(),
    open: Boolean = false,
    always: (@Composable ColumnScope.() -> Unit)? = null,
    more: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (Fonts.mochy) { MochySection(icon, title, info, open, always, more); return }
    val p = LocalPal.current
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf(open) }
    val turn by animateFloatAsState(if (expanded) 180f else 0f, springSoft(), label = "chevron")
    Card(Modifier.fillMaxWidth(), pad = 22.dp) {
        Row(
            Modifier.fillMaxWidth().then(if (more != null) Modifier.tap(pressed = .98f) { expanded = !expanded } else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (Fonts.mochy) {
                // estilo Mochy: ícono dentro de un círculo gris y título más firme
                Box(Modifier.size(50.dp).clip(CircleShape).background(p.surfHighest), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(24.dp), tint = p.on)
                }
                Text(title, Modifier.weight(1f), color = p.on, fontFamily = Fonts.title, fontSize = 23.sp, letterSpacing = (-.01).em, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Icon(icon, null, Modifier.size(26.dp), tint = p.pri)
                Text(title, Modifier.weight(1f), color = p.on, fontFamily = Fonts.medium, fontSize = 21.sp, letterSpacing = (-.01).em, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (info.isNotEmpty()) {
            Box(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { info.forEach { (k, v) -> InfoLine(k, v) } }
        }
        if (always != null) { Box(Modifier.height(14.dp)); always() }
        if (more != null) {
            androidx.compose.animation.AnimatedVisibility(
                expanded,
                enter = androidx.compose.animation.expandVertically(springSoft()) + fadeIn(tween(180)),
                exit = androidx.compose.animation.shrinkVertically(tween(200)) + fadeOut(tween(120)),
            ) {
                Column {
                    Box(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.outline.copy(alpha = .25f)))
                    Box(Modifier.height(6.dp))
                    more()
                }
            }
            Box(Modifier.height(8.dp))
            Row(
                Modifier.align(Alignment.CenterHorizontally).tap { expanded = !expanded }.clip(RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(if (expanded) "Ver menos" else "Ver más", color = p.pri, fontFamily = Fonts.semi, fontSize = 14.sp)
                Icon(Ic.down, null, Modifier.size(20.dp).graphicsLayer { rotationZ = turn }, tint = p.pri)
            }
        }
    }
}

/** Dato suelto dentro de una tarjeta: etiqueta a la izquierda, valor a la derecha. */
@Composable
fun InfoLine(label: String, value: String) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), color = p.onVar, fontFamily = Fonts.medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Fila de opción de Ajustes, con aire y sin burbuja: ícono suelto, título y detalle. */
@Composable
fun OptionRow(title: String, sub: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.tap(pressed = .98f, onClick = onClick) else Modifier).heightIn(min = 60.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = p.onVar)
        Column(Modifier.weight(1f)) {
            Text(title, color = p.on, fontFamily = Fonts.semi, fontSize = 16.sp)
            if (sub != null) { Box(Modifier.height(2.dp)); Text(sub, color = p.onVar, fontFamily = Fonts.medium, fontSize = 14.sp, lineHeight = 19.sp) }
        }
        trailing?.invoke()
    }
}

/** Fila con título, detalle y algo a la derecha (interruptor, flecha…). */
@Composable
fun SettingRow(title: String, sub: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.tap(pressed = .98f, onClick = onClick) else Modifier).heightIn(min = 54.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) Box(Modifier.size(36.dp).clip(Cookie).background(p.secCont), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = p.onSecCont)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp)
            if (sub != null) Sub(sub)
        }
        trailing?.invoke()
    }
}

@Composable
fun MSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = rememberHaptic()
    Switch(checked = checked, onCheckedChange = { haptic(false); onChange(it) })
}

@Composable
fun MSlider(label: String, value: Int, range: IntRange, suffix: String, onChange: (Int) -> Unit, onDone: () -> Unit = {}) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = p.on, fontFamily = Fonts.semi, fontSize = 15.sp)
            Text("$value$suffix", color = p.onVar, fontFamily = Fonts.medium, fontSize = 15.sp)
        }
        Slider(
            value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChangeFinished = onDone,
        )
    }
}

/** Botón de texto grande (lleno o tonal). */
@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, tonal: Boolean = false, danger: Boolean = false, enabled: Boolean = true, lines: Int = 1, onClick: () -> Unit) {
    val p = LocalPal.current
    val bg = when { danger -> p.live.copy(alpha = .18f); tonal -> p.secCont; else -> p.pri }
    val fg = when { danger -> p.live; tonal -> p.onSecCont; else -> p.onPri }
    Row(
        modifier.then(if (enabled) Modifier.tap(onClick = onClick) else Modifier.graphicsLayer { alpha = .45f })
            .semantics { role = Role.Button; if (!enabled) disabled() }
            .clip(RoundedCornerShape(50)).background(bg).heightIn(min = 46.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = fg); Box(Modifier.width(6.dp)) }
        Text(text, color = fg, fontFamily = Fonts.semi, fontSize = 15.sp, maxLines = lines, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun Bar(fraction: Float, color: Color = LocalPal.current.pri, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), springSoft(), label = "bar")
    Box(modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(p.surfHighest)) {
        Box(Modifier.fillMaxWidth(f).height(10.dp).clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
fun Section(text: String, action: String? = null, onAction: () -> Unit = {}) {
    val p = LocalPal.current
    if (Fonts.mochy) {
        // Mochy: títulos de fila grandes («Escuchado recientemente»), la acción en gris a la derecha
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp, top = 26.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = p.on, fontFamily = Fonts.title, fontSize = 24.sp, letterSpacing = (-.02).em, maxLines = 1)
            if (action != null) Text(action, Modifier.tap(onClick = onAction).padding(horizontal = 8.dp, vertical = 4.dp), color = p.onVar, fontFamily = Fonts.semi, fontSize = 15.sp)
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(text, modifier = Modifier.weight(1f))
        if (action != null) Text(action, Modifier.tap(onClick = onAction).padding(horizontal = 8.dp, vertical = 4.dp), color = p.pri, fontFamily = Fonts.semi, fontSize = 13.sp)
    }
}

@Composable
fun Pill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) =
    Text(text, modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp), color = fg, fontFamily = Fonts.title, fontSize = 11.sp, letterSpacing = .08.em, maxLines = 1)

@Composable
fun CenterBox(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) = Box(modifier, contentAlignment = Alignment.Center, content = content)

@Composable
fun Gap(h: Dp) = Box(Modifier.height(h).width(1.dp))

@Composable
fun RowScope.Fill() = Box(Modifier.weight(1f))

// ── imágenes de internet con caché en memoria y en disco ─────────────────────
object Img {
    private val mem = object : LruCache<String, ImageBitmap>(80) {}
    var dir: File? = null

    fun cached(url: String): ImageBitmap? = mem.get(url)

    suspend fun load(url: String, maxSide: Int = 200): ImageBitmap? {
        mem.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val f = dir?.let { File(it, "f" + sha256(url)) }   // nombre único por dirección: dos fotos nunca se mezclan
                val bytes = if (f != null && f.exists()) f.readBytes() else {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 8000; c.readTimeout = 10000
                    val b = c.inputStream.use { it.readBytes() }
                    c.disconnect()
                    try { f?.writeBytes(b) } catch (e: Exception) { }
                    b
                }
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var s = 1
                while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()?.also { mem.put(url, it) }
            } catch (e: Exception) { null }
        }
    }

    private fun sha256(s: String) = java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

/**
 * Foto de internet. El estado va amarrado a la dirección: si la misma tarjeta pasa a mostrar a otro streamer,
 * se descarta la foto anterior y se carga la nueva (antes quedaba la vieja puesta).
 */
@Composable
fun NetImage(url: String?, modifier: Modifier = Modifier, maxSide: Int = 200) {
    val state = remember(url) { mutableStateOf(url?.let { Img.cached(it) }) }
    LaunchedEffect(url) { if (!url.isNullOrEmpty() && state.value == null) state.value = Img.load(url, maxSide) }
    val b = state.value
    if (b != null) Image(b, null, modifier, contentScale = ContentScale.Crop) else Box(modifier.background(LocalPal.current.surfHighest))
}

/** Foto del canal; en vivo lleva un anillo de color. */
@Composable
fun Avatar(url: String?, size: Dp, live: Boolean = false, shape: Shape = CircleShape) {
    val p = LocalPal.current
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (live) Box(Modifier.size(size).clip(shape).background(p.live))
        NetImage(url, Modifier.size(if (live) size - 6.dp else size).clip(shape))
    }
}

fun Offset.Companion.of(x: Float, y: Float) = Offset(x, y)

@Composable
fun isAppDark(mode: String): Boolean = when (mode) {
    "dark" -> true
    "light" -> false
    else -> androidx.compose.foundation.isSystemInDarkTheme()
}

@Composable
fun ctx() = LocalContext.current
