package com.casita.tele

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Busca APK nuevas en las Releases del repo privado (con un token de GitHub de solo lectura, cifrado en Vault).
 * Mochi TV se actualiza a sí misma; Mochi Hija se descarga acá y se manda a la tele como siempre.
 * Antes de instalar se comprueba que la APK esté firmada con la llave «casita».
 */
object Updater {
    private const val REPO = "h15manuel/mochi-apps"
    private val TAG = Regex("^mochi-(tv|hija)-([0-9.]+)-b([0-9]+)$")

    /** Una versión publicada. */
    data class Rel(val app: String, val version: String, val build: Int, val assetId: Long, val name: String, val sizeMb: Double)

    fun hasToken(c: Context) = Transport.get(c).pref("gh_token").isNotEmpty()

    private fun open(c: Context, url: String, accept: String): HttpURLConnection {
        val h = URL(url).openConnection() as HttpURLConnection
        h.connectTimeout = 10_000; h.readTimeout = 20_000
        h.instanceFollowRedirects = false   // la descarga redirige a otro servidor: ahí NO se manda el token
        h.setRequestProperty("Authorization", "Bearer " + Transport.get(c).pref("gh_token"))
        h.setRequestProperty("Accept", accept)
        h.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        return h
    }

    /** Última versión publicada de cada app (tv y hija). */
    fun latest(c: Context): Map<String, Rel> {
        if (!hasToken(c)) throw Exception("Falta el token de GitHub (ver docs/CLAVES.md)")
        val h = open(c, "https://api.github.com/repos/$REPO/releases?per_page=40", "application/vnd.github+json")
        val code = h.responseCode
        if (code == 401 || code == 403) throw Exception("GitHub rechazó el token ($code): revisalo o generá otro")
        if (code != 200) throw Exception("GitHub respondió $code")
        val arr = JSONArray(h.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        val best = HashMap<String, Rel>()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
            val m = TAG.matchEntire(r.optString("tag_name")) ?: continue
            val asset = (0 until (r.optJSONArray("assets")?.length() ?: 0)).map { r.getJSONArray("assets").getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") } ?: continue
            val rel = Rel(m.groupValues[1], m.groupValues[2], m.groupValues[3].toInt(), asset.getLong("id"), asset.optString("name"),
                Math.round(asset.optLong("size") / 104857.6) / 10.0)
            val cur = best[rel.app]
            if (cur == null || newer(rel.version, rel.build, cur.version, cur.build)) best[rel.app] = rel
        }
        return best
    }

    private fun newer(v: String, b: Int, v2: String, b2: Int): Boolean { val c = cmp(v, v2); return c > 0 || (c == 0 && b > b2) }

    /** Compara «1.7» con «1.10» número por número. */
    fun cmp(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val d = (x.getOrElse(i) { 0 }) - (y.getOrElse(i) { 0 }); if (d != 0) return d }
        return 0
    }

    /** Mochi TV: cada compilación tiene versionCode = 100 + número de compilación. */
    fun tvIsNewer(c: Context, r: Rel): Boolean {
        val mine = try { c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode } catch (e: Exception) { 0L }
        return 100L + r.build > mine
    }

    /** Mochi Hija: se compara la versión que informa la tele («hija 1.7»). */
    fun hijaIsNewer(stateVersion: String, r: Rel): Boolean {
        val v = stateVersion.removePrefix("hija").trim()
        return v.isEmpty() || cmp(r.version, v) > 0
    }

    /** Descarga la APK a [dest] y comprueba paquete y firma. Devuelve la ficha de ApkTools. */
    fun download(c: Context, r: Rel, dest: File, progress: (Int) -> Unit): JSONObject {
        var h = open(c, "https://api.github.com/repos/$REPO/releases/assets/${r.assetId}", "application/octet-stream")
        var hops = 0
        while (h.responseCode in 300..399 && hops++ < 4) {
            val to = h.getHeaderField("Location") ?: break
            h.disconnect()
            h = URL(to).openConnection() as HttpURLConnection   // sin token
            h.connectTimeout = 10_000; h.readTimeout = 30_000
        }
        if (h.responseCode != 200) throw Exception("No pude descargar (${h.responseCode})")
        val total = h.contentLengthLong
        h.inputStream.use { input ->
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(65536)
                var done = 0L
                var last = -1
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (total > 0) { val p = (done * 100 / total).toInt(); if (p != last) { last = p; progress(p) } }
                }
            }
        }
        val info = ApkTools.inspect(c, dest, r.name)
        if (info.has("error")) throw Exception(info.optString("error"))
        val pkg = if (r.app == "tv") "com.casita.tele" else "com.casita.hija"
        if (info.optString("package") != pkg) { dest.delete(); throw Exception("La APK no es de $pkg: no la instalo") }
        if (info.optString("signer") != ApkTools.CASITA) { dest.delete(); throw Exception("La APK no tiene la firma casita: no la instalo") }
        return info
    }

    /** Instala Mochi TV encima de sí misma. Android pide un toque para confirmar. */
    fun installSelf(c: Context, apk: File) {
        val pi = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(c.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("MochiTV.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out, 65536) }; s.fsync(out) }
            val intent = Intent(c, UpdateResult::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(c, 7, intent, flags).intentSender)
        }
    }
}

/** Respuesta del instalador de Android: si pide confirmación, se la mostramos. */
class UpdateResult : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                try { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
            }
            PackageInstaller.STATUS_SUCCESS -> Toast.makeText(ctx, "Mochi TV actualizada ✦", Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(ctx, "No se actualizó: " + (i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "cancelado"), Toast.LENGTH_LONG).show()
        }
    }
}
