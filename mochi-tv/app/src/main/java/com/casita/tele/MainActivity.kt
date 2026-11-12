package com.casita.tele

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Mochi TV 3.0 — toda la app es nativa (Jetpack Compose, Material 3 Expressive), con el diseño de Cajita.
 * Ya no hay WebView: Inicio, Canales, Control y Ajustes se dibujan directo.
 */
class MainActivity : ComponentActivity() {
    lateinit var app: AppState
    var look by mutableStateOf(Look())
    var resumed by mutableStateOf(false)
    var wall by mutableStateOf<ImageBitmap?>(null)
    private var wallStamp = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applySetup(intent)
        Img.dir = File(cacheDir, "img").apply { mkdirs() }
        val t = Transport.get(this)
        if (t.events == null) t.events = Avisos(this, t)
        look = Look.load(this)
        app = AppState(this, lifecycleScope)
        app.loadCache()
        loadWall()
        ensureListening()
        handleApk(intent)
        setContent { MochiRoot(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applySetup(intent)
        handleApk(intent)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        app.twitchUser = PhoneTwitch(Transport.get(this)).userConnected()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
    }

    fun changeLook(l: Look) { look = l; Look.save(this, l) }

    private fun handleApk(i: Intent?) {
        val info = i?.getStringExtra("apk_info") ?: return
        i.removeExtra("apk_info")
        app.showApk(info)
    }

    // ── fondo de pantalla (files/wall.jpg, el mismo de antes) ────────────────
    fun wallFile() = File(filesDir, "wall.jpg")

    fun loadWall() {
        val f = wallFile()
        val stamp = if (f.exists()) f.lastModified() else 0L
        if (stamp == wallStamp) return
        wallStamp = stamp
        if (stamp == 0L) { wall = null; return }
        lifecycleScope.launch {
            wall = withContext(Dispatchers.IO) {
                try {
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.path, o)
                    val target = resources.displayMetrics.heightPixels
                    var s = 1
                    while (o.outHeight / (s * 2) >= target) s *= 2
                    BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
                } catch (e: Exception) { null }
            }
        }
    }

    fun saveWall(uri: Uri) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val bmp = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                        val w = info.size.width; val h = info.size.height
                        val k = minOf(1f, 2400f / maxOf(1, maxOf(w, h)))
                        if (k < 1f) d.setTargetSize(maxOf(1, Math.round(w * k)), maxOf(1, Math.round(h * k)))
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    } else contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }
                    val out = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    wallFile().writeBytes(out.toByteArray())
                    true
                } catch (e: Exception) { false }
            }
            if (ok) { loadWall(); app.snack("Fondo listo ✦") } else app.snack("No pude abrir esa imagen")
        }
    }

    fun clearWall() { wallFile().delete(); loadWall() }

    /** Configuración inicial por adb: am start -n com.casita.tele/.MainActivity --es cfg_token … */
    private fun applySetup(i: Intent?) {
        if (i == null || !i.hasExtra("cfg_key")) return
        val t = Transport.get(this)
        t.configure(i.getStringExtra("cfg_token"), i.getStringExtra("cfg_key"), i.getLongExtra("cfg_channel", 0), i.getStringExtra("cfg_lan"))
        t.configureTwitch(i.getStringExtra("cfg_twitch_id"), i.getStringExtra("cfg_twitch_secret"))
        i.removeExtra("cfg_twitch_secret"); i.removeExtra("cfg_token"); i.removeExtra("cfg_key")
    }

    /** Notificaciones + servicio que escucha a la tele + batería sin restricciones (pedido una sola vez). */
    private fun ensureListening() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 3)
        try { startForegroundService(Intent(this, EscuchaService::class.java)) } catch (e: Exception) { }
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        val p = getSharedPreferences("tele", MODE_PRIVATE)
        if (!pm.isIgnoringBatteryOptimizations(packageName) && !p.getBoolean("asked_battery", false)) {
            p.edit().putBoolean("asked_battery", true).apply()
            try { startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) } catch (e: Exception) { }
        }
    }

    fun openExternal(url: String) {
        if (url.startsWith("https://")) try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { }
    }
}
