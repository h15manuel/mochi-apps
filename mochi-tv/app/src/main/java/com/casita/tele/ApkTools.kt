package com.casita.tele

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
            o.put("file", shown).put("size_mb", Math.round(f.length() / 104857.6) / 10.0).put("bytes", f.length())
            val pm = c.packageManager
            val pi = pm.getPackageArchiveInfo(f.path, 0)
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
}
