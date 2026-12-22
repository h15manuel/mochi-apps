package com.mochi.twitch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** APK elegida o compartida: se copia a la caché y se leen nombre, versión e ícono. */
object ApkTools {
    fun file(c: Context) = File(c.cacheDir, "para-tele.apk")

    /** 5.11: código secreto de este proceso. MainActivity solo acepta la ficha de una APK si trae este código (o sea,
     *  si viene de nuestra InstallActivity): otra app no puede mostrar una ficha falsa de «Mochi Hija». */
    val TOKEN: String = java.util.UUID.randomUUID().toString()

    /** 5.11: huella SHA-256 del archivo: se guarda en la ficha y se vuelve a revisar justo antes de instalar. */
    fun sha256(f: File): String {
        val d = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n <= 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    fun receive(c: Context, uri: Uri): JSONObject {
        val o = JSONObject()
        val f = file(c)
        try {
            var shown = "app.apk"
            try {
                c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                    if (cur.moveToFirst() && cur.getString(0) != null) shown = cur.getString(0)
                }
            } catch (e: Exception) { }
            c.contentResolver.openInputStream(uri)!!.use { input -> FileOutputStream(f).use { input.copyTo(it, 65536) } }
            return inspect(c, f, shown).put("sha256", sha256(f))
        } catch (e: Exception) {
            f.delete()
            o.put("error", "No pude leer el archivo: " + e.message)
        }
        return o
    }

    /** Lee nombre, versión, ícono y firma de una APK ya guardada en [f]. */
    fun inspect(c: Context, f: File, shown: String): JSONObject {
        val o = JSONObject()
        try {
            o.put("file", shown).put("size_mb", Math.round(f.length() / 104857.6) / 10.0).put("bytes", f.length())
            val pm = c.packageManager
            @Suppress("DEPRECATION")
            val pi = pm.getPackageArchiveInfo(f.path, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            if (pi == null || pi.applicationInfo == null) {
                f.delete()
                val low = shown.lowercase(Locale.US)
                return o.put("error", if (low.endsWith(".apks") || low.endsWith(".xapk") || low.endsWith(".apkm"))
                    "Es un paquete dividido ($shown): por ahora solo se instalan .apk sueltas" else "Ese archivo no es una APK")
            }
            val ai = pi.applicationInfo!!
            ai.sourceDir = f.path
            ai.publicSourceDir = f.path
            o.put("package", pi.packageName).put("name", pm.getApplicationLabel(ai).toString())
                .put("version", pi.versionName ?: "").put("version_code", pi.longVersionCode)
                .put("telegram_max_mb", Transport.TELEGRAM_MAX shr 20)
                .put("signer", signer(pi))
            try {
                val d = ai.loadIcon(pm)
                val bmp = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, 144, 144)
                d.draw(Canvas(bmp))
                val png = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.PNG, 100, png)
                o.put("icon", Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP))
            } catch (e: Exception) { }
        } catch (e: Exception) {
            f.delete()
            o.put("error", "No pude leer el archivo: " + e.message)
        }
        return o
    }

    /** SHA‑256 del certificado que firmó la APK (en mayúsculas, sin dos puntos). */
    fun signer(pi: android.content.pm.PackageInfo): String = try {
        val si = pi.signingInfo
        val sig = if (si == null) null else if (si.hasMultipleSigners()) si.apkContentsSigners.firstOrNull() else si.signingCertificateHistory.lastOrNull()
        if (sig == null) "" else java.security.MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
    } catch (e: Exception) { "" }

    /** Firma «mochi» de todas las Mochi Apps com.mochi.* (desde el 17/12/2026; la vieja «casita» quedó expuesta). */
    const val MOCHI = "0FE893724347C5D38DF6572A529EF719AB1BEACF882FC8C38F2889CABEFBE40F"
}
