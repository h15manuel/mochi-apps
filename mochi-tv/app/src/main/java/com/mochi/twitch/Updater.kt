package com.mochi.twitch

import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Busca APK nuevas en las Releases del repo (público desde 5.1: sin token se consulta anónimo; si hay un token de GitHub
 * de solo lectura, cifrado en Vault, se sigue usando, así no se topa con el límite de consultas anónimas).
 * Mochi TV se actualiza a sí misma; Mochi Hija se descarga acá y se manda a la tele como siempre.
 * Antes de instalar se comprueba que la APK esté firmada con la llave «mochi».
 */
object Updater {
    private const val REPO = "h15manuel/mochi-apps"
    private val TAG = Regex("^mochi-(tv|hija)-([0-9.]+)-b([0-9]+)$")

    /** Una versión publicada. */
    data class Rel(val app: String, val version: String, val build: Int, val assetId: Long, val name: String, val sizeMb: Double, val notas: List<Nota> = emptyList())

    /** Notas publicadas con una versión, tal como vienen de GitHub. */
    data class Nota(val version: String, val build: Int, val texto: String)

    /**
     * Las novedades de unas notas: solo las líneas «- …», como texto simple y con tope de largo y de cantidad (vienen de
     * internet). Vacío si esa versión no las trae.
     */
    fun cambios(texto: String): List<String> = texto.lineSequence().map { it.trim() }.filter { it.startsWith("- ") }
        .map { l -> l.drop(2).filter { !it.isISOControl() }.replace("**", "").replace("`", "").trim() }.filter { it.isNotEmpty() }
        .map { if (it.length > 180) it.take(179).trimEnd() + "…" else it }.take(12).toList()

    /** Lo que falta para llegar a [r] desde lo instalado: una entrada por versión saltada, de la más nueva a la más vieja. */
    fun pendientes(r: Rel, instalada: (Nota) -> Boolean): List<Pair<String, List<String>>> =
        r.notas.filter { !instalada(it) && !newer(it.version, it.build, r.version, r.build) }
            .sortedWith { a, b -> if (newer(a.version, a.build, b.version, b.build)) -1 else if (a == b) 0 else 1 }
            .distinctBy { it.version }.take(8).map { it.version to cambios(it.texto) }

    /** Qué trae la versión instalada (el NOVEDADES.md con que se compiló). */
    fun propias(c: Context): List<String> = try { cambios(c.assets.open("novedades.md").bufferedReader().use { it.readText() }) } catch (e: Exception) { emptyList() }

    fun hasToken(c: Context) = Transport.get(c).pref("gh_token").isNotEmpty()

    private fun open(c: Context, url: String, accept: String): HttpURLConnection {
        val h = URL(url).openConnection() as HttpURLConnection
        h.connectTimeout = 10_000; h.readTimeout = 20_000
        h.instanceFollowRedirects = false   // la descarga redirige a otro servidor: ahí NO se manda el token
        val token = Transport.get(c).pref("gh_token")
        if (token.isNotEmpty()) h.setRequestProperty("Authorization", "Bearer $token")
        h.setRequestProperty("Accept", accept)
        h.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        return h
    }

    /** Última versión publicada de cada app (tv y hija). */
    fun latest(c: Context): Map<String, Rel> {
        val h = open(c, "https://api.github.com/repos/$REPO/releases?per_page=40", "application/vnd.github+json")
        val code = h.responseCode
        if (code == 401 || (code == 403 && hasToken(c))) throw Exception("GitHub rechazó el token ($code): revísalo o genera otro")
        if (code == 403 || code == 429) throw Exception("GitHub pide esperar (límite de consultas sin token): prueba más tarde")
        if (code != 200) throw Exception("GitHub respondió $code")
        val arr = JSONArray(h.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        val best = HashMap<String, Rel>()
        val notas = HashMap<String, MutableList<Nota>>()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
            val m = TAG.matchEntire(r.optString("tag_name")) ?: continue
            val asset = (0 until (r.optJSONArray("assets")?.length() ?: 0)).map { r.getJSONArray("assets").getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") } ?: continue
            val rel = Rel(m.groupValues[1], m.groupValues[2], m.groupValues[3].toInt(), asset.getLong("id"), asset.optString("name"),
                Math.round(asset.optLong("size") / 104857.6) / 10.0)
            notas.getOrPut(rel.app) { mutableListOf() }.add(Nota(rel.version, rel.build, if (r.isNull("body")) "" else r.optString("body").take(8000)))
            val cur = best[rel.app]
            if (cur == null || newer(rel.version, rel.build, cur.version, cur.build)) best[rel.app] = rel
        }
        return best.mapValues { (app, r) -> r.copy(notas = notas[app].orEmpty()) }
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
    fun tvIsNewer(c: Context, r: Rel): Boolean = 100L + r.build > tvCode(c)

    private fun tvCode(c: Context): Long {
        return try { c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode } catch (e: Exception) { 0L }
    }

    /** Paquete de Mochi Hija desde la 3.0. Hasta la 2.26 era [HIJA_VIEJA]. */
    const val HIJA_PKG = "com.mochi.twitch.tele"
    const val HIJA_VIEJA = "com.casita.hija"

    /**
     * ¿La tele tiene una Mochi Hija anterior a la 3.0 (paquete viejo)? A esa no se le manda la Hija nueva: Android la
     * instalaría como otra app y quedarían dos Hijas manejando la misma tele. Se cambia a mano por ADB.
     */
    fun hijaVieja(stateVersion: String?): Boolean {
        val v = stateVersion.orEmpty().removePrefix("hija").trim()
        return v.isNotEmpty() && cmp(v, "3.0") < 0
    }

    /** Mochi Hija: se compara la versión que informa la tele («hija 1.7»). */
    fun hijaIsNewer(stateVersion: String, r: Rel): Boolean {
        val v = stateVersion.removePrefix("hija").trim()
        return v.isEmpty() || cmp(r.version, v) > 0
    }

    /** Versiones que se van a instalar de una vez, con lo que trae cada una. */
    fun novedades(c: Context, r: Rel, stateVersion: String?): List<Pair<String, List<String>>> =
        if (r.app == "tv") { val mia = tvCode(c); pendientes(r) { 100L + it.build <= mia } }
        else { val v = stateVersion.orEmpty().removePrefix("hija").trim(); pendientes(r) { v.isNotEmpty() && cmp(it.version, v) <= 0 } }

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
        val pkg = if (r.app == "tv") "com.mochi.twitch" else HIJA_PKG
        if (info.optString("package") != pkg) { dest.delete(); throw Exception("La APK no es de $pkg: no la instalo") }
        if (info.optString("signer") != ApkTools.MOCHI) { dest.delete(); throw Exception("La APK no tiene la firma de Mochi: no la instalo") }
        return info
    }

    /**
     * Instala Mochi TV encima de sí misma con el instalador normal de Android (muestra «¿Actualizar?»).
     * La primera vez Android pide permitir «instalar apps de esta fuente».
     * Devuelve false si primero hay que dar ese permiso.
     */
    fun installSelf(act: android.app.Activity, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !act.packageManager.canRequestPackageInstalls()) {
            act.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + act.packageName)))
            return false
        }
        val uri = androidx.core.content.FileProvider.getUriForFile(act, "com.mochi.twitch.archivos", apk)
        act.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        return true
    }
}
