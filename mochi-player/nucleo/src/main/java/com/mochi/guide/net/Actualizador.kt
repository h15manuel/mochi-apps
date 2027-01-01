package com.mochi.guide.net

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.mochi.guide.data.Biblioteca
import com.mochi.guide.domain.Versiones
import com.mochi.guide.domain.intentar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Actualizar Mochi Play desde la misma app. Mira las versiones publicadas, baja la nueva y comprueba tres cosas antes de
 * ofrecerla a Android: que llegó entera, que es Mochi Play y que lleva la misma firma que la instalada. La confirmación
 * final siempre la pide Android; nada se instala solo.
 */
class Actualizador internal constructor(private val context: Context, private val biblioteca: Biblioteca) {
    sealed interface Paso {
        data object Nada : Paso
        data object Buscando : Paso
        data object AlDia : Paso
        data class Hay(val v: Versiones.Version) : Paso
        /** [parte]: de 0 a 1. */
        data class Bajando(val v: Versiones.Version, val parte: Float) : Paso
        /** Android todavía no deja que Mochi Play instale: hay que darle permiso una vez. */
        data class FaltaPermiso(val v: Versiones.Version, /** Ya fue a esa pantalla y volvió, y Android sigue diciendo que no. */ val insiste: Boolean = false) : Paso
        /** Android está mostrando su pregunta. */
        data class Confirmando(val v: Versiones.Version) : Paso
        data class Fallo(val porque: String) : Paso
    }

    var paso by mutableStateOf<Paso>(Paso.Nada); private set
    var conPruebas by mutableStateOf(false); private set

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val turno = Mutex()
    private val carpeta = File(context.cacheDir, "actualizar")

    /** El número de compilación instalado. */
    val instalada: Int = numero(context.packageManager.getPackageInfo(context.packageName, 0))

    @Suppress("DEPRECATION")
    private fun numero(p: PackageInfo): Int = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode.toInt() else p.versionCode

    private suspend fun leerCanal() { conPruebas = biblioteca.nota(CANAL)?.let { it == "si" } ?: com.mochi.nucleo.BuildConfig.PRUEBA }

    fun ponerPruebas(si: Boolean) { conPruebas = si; alcance.launch { biblioteca.ponerNota(CANAL, if (si) "si" else "no"); buscar() } }

    /** Al abrir la app, como mucho cada medio día. Devuelve la versión solo la primera vez que aparece, para avisar una vez. */
    suspend fun alAbrir(): Versiones.Version? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val ahora = System.currentTimeMillis()
        if (ahora - (biblioteca.nota(REVISADO)?.toLongOrNull() ?: 0L) in 0..12 * 60 * 60_000L) return@withContext null
        limpiar()
        mirar(callado = true)
        val v = (paso as? Paso.Hay)?.v ?: return@withContext null
        if (biblioteca.nota(AVISADA) == "${v.numero}") return@withContext null
        biblioteca.ponerNota(AVISADA, "${v.numero}")
        v
    }

    fun buscar() { alcance.launch { mirar(callado = false) } }

    private suspend fun mirar(callado: Boolean) {
        if (paso is Paso.Bajando || paso is Paso.Confirmando || !turno.tryLock()) return
        try {
            leerCanal()
            if (!callado) paso = Paso.Buscando
            intentar { pedirLista().mapNotNull { Versiones.elegir(it, instalada, conPruebas) }.maxByOrNull { it.numero } }
                .onSuccess { v -> biblioteca.ponerNota(REVISADO, "${System.currentTimeMillis()}"); paso = if (v != null) Paso.Hay(v) else if (callado) Paso.Nada else Paso.AlDia }
                .onFailure { if (!callado) paso = Paso.Fallo("No pude revisar si hay una versión nueva. ¿Hay internet?") }
        } finally { turno.unlock() }
    }

    /**
     * Las versiones publicadas. Primero la ficha fija que deja cada compilación: la consulta general de GitHub se agota a las
     * 60 por hora para toda una casa (o para todos los clientes de un proveedor), y entonces nadie podría actualizar.
     */
    private fun pedirLista(): List<String> {
        val fichas = (listOf("estable") + if (conPruebas) listOf("prueba") else emptyList()).mapNotNull { pedir("$FICHAS$it.json", 64 * 1024) }
        return fichas.ifEmpty { listOf(pedir(LISTA, 6 * 1024 * 1024) ?: throw IOException("sin lista")) }
    }

    /** null si no existe. Lanza si no hay conexión o el sitio no responde bien. */
    private fun pedir(url: String, max: Int): String? {
        val c = abrir(url, 15_000)
        try {
            if (c.responseCode == 404) return null
            if (c.responseCode != 200 || c.url.protocol != "https") throw IOException("respuesta ${c.responseCode}")
            return c.inputStream.use { leer(it, max) }.toString(Charsets.UTF_8)
        } finally { c.disconnect() }
    }

    private fun abrir(url: String, espera: Int) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = espera; setRequestProperty("User-Agent", "MochiPlay")
    }

    private fun leer(e: java.io.InputStream, max: Int): ByteArray {
        val b = java.io.ByteArrayOutputStream(); val parte = ByteArray(32 * 1024)
        while (true) { val n = e.read(parte); if (n < 0) return b.toByteArray(); if (b.size() + n > max) throw IOException("demasiado grande"); b.write(parte, 0, n) }
    }

    /** ¿Android deja que Mochi Play instale? */
    fun puedeInstalar(): Boolean = context.packageManager.canRequestPackageInstalls()

    /**
     * Al volver de la pantalla del permiso: sigue si ya está. Si no, la app explica el truco: algunas teles (TCL) muestran
     * «Permitida» sin que nadie lo haya activado, y Android solo lo anota al apagarlo y prenderlo (lo mostró Nacho, 1/1/2027).
     */
    fun volvioDelPermiso() {
        val p = paso as? Paso.FaltaPermiso ?: return
        if (puedeInstalar()) actualizar(p.v) else if (pidio) paso = p.copy(insiste = true)
    }
    private var pidio = false

    /** La pantalla de Android donde se da ese permiso. false = este aparato no la tiene. */
    fun pedirPermiso(desde: Context): Boolean {
        pidio = true
        for (i in listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES), Intent(Settings.ACTION_SECURITY_SETTINGS),
        )) if (intentar { desde.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
        return false
    }

    fun actualizar(v: Versiones.Version) {
        if (!puedeInstalar()) { paso = Paso.FaltaPermiso(v); return }
        if (paso is Paso.Bajando) return
        paso = Paso.Bajando(v, 0f)
        alcance.launch {
            intentar {
                val f = bajar(v)
                comprobar(f, v)
                instalar(f, v)
            }.onFailure {
                limpiar()
                android.util.Log.w("Actualizador", "${it.javaClass.simpleName}")
                paso = Paso.Fallo(if (it is NoSirve) it.message!! else "No se pudo bajar la versión nueva. Inténtalo de nuevo")
            }
        }
    }

    private class NoSirve(porque: String) : Exception(porque)

    private fun bajar(v: Versiones.Version): File {
        val f = File(carpeta.apply { mkdirs() }, "b${v.numero}.apk")
        val c = abrir(v.url, 30_000)
        try {
            if (c.responseCode != 200 || c.url.protocol != "https") throw IOException("respuesta ${c.responseCode}")
            val md = MessageDigest.getInstance("SHA-256"); var van = 0L; var marcado = 0
            c.inputStream.use { e -> f.outputStream().use { s ->
                val parte = ByteArray(128 * 1024)
                while (true) {
                    val n = e.read(parte); if (n < 0) break
                    van += n; if (van > v.peso) throw NoSirve("El archivo no coincide con el publicado: no se instaló")
                    s.write(parte, 0, n); md.update(parte, 0, n)
                    val ahora = (van * 100 / v.peso).toInt(); if (ahora != marcado) { marcado = ahora; paso = Paso.Bajando(v, ahora / 100f) }
                }
            } }
            if (van != v.peso) throw IOException("se cortó")
            if (md.digest().joinToString("") { "%02x".format(it) } != v.sha256) throw NoSirve("El archivo no coincide con el publicado: no se instaló")
        } finally { c.disconnect() }
        return f
    }

    @Suppress("DEPRECATION")
    private fun comprobar(f: File, v: Versiones.Version) {
        val pm = context.packageManager
        // Antes de Android 11 el dato nuevo puede venir vacío en un archivo sin instalar.
        val moderno = Build.VERSION.SDK_INT >= 30
        val como = if (moderno) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val nueva = pm.getPackageArchiveInfo(f.path, como) ?: throw NoSirve("El archivo está dañado: no se instaló")
        fun firmas(p: PackageInfo): Set<String> {
            val s = if (moderno) p.signingInfo?.apkContentsSigners else p.signatures
            return s.orEmpty().filterNotNull().map { it.toCharsString() }.toSet()
        }
        val mia = firmas(pm.getPackageInfo(context.packageName, como))
        if (nueva.packageName != context.packageName || mia.isEmpty() || firmas(nueva) != mia) throw NoSirve("No lleva la firma de Mochi Play: no se instaló")
        if (numero(nueva) <= instalada || numero(nueva) != v.numero) throw NoSirve("No es más nueva que la que tienes")
    }

    private fun instalar(f: File, v: Versiones.Version) {
        val pi = context.packageManager.packageInstaller
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(context.packageName); setSize(f.length()) }
        val id = pi.createSession(p)
        try {
            pi.openSession(id).use { s ->
                s.openWrite("base.apk", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o) }; s.fsync(o) }
                val aviso = "${context.packageName}.INSTALADOR"
                val r = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                                @Suppress("DEPRECATION") val pregunta = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                                paso = Paso.Confirmando(v)
                                intentar { context.startActivity(pregunta!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { paso = Paso.Fallo("Android no mostró la pregunta para instalar") }
                                return
                            }
                            PackageInstaller.STATUS_SUCCESS -> paso = Paso.Nada
                            PackageInstaller.STATUS_FAILURE_ABORTED -> paso = Paso.Hay(v)   // dijo que no: se queda ofrecida
                            PackageInstaller.STATUS_FAILURE_STORAGE -> paso = Paso.Fallo("No hay espacio para instalarla")
                            else -> paso = Paso.Fallo("Android no la pudo instalar")
                        }
                        intentar { context.unregisterReceiver(this) }
                        limpiar()
                    }
                }
                ContextCompat.registerReceiver(context, r, IntentFilter(aviso), ContextCompat.RECEIVER_NOT_EXPORTED)
                // Android completa este aviso con el resultado: tiene que poder cambiarse, y por eso va dirigido solo a esta app.
                val cambiable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                s.commit(PendingIntent.getBroadcast(context, id, Intent(aviso).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or cambiable).intentSender)
            }
        } catch (e: Exception) { intentar { pi.abandonSession(id) }; throw e }
    }

    private fun limpiar() { carpeta.listFiles()?.forEach { it.delete() } }

    private companion object {
        /** «estable.json» y «prueba.json»: la última versión de cada una, con la misma forma que la lista de GitHub. */
        const val FICHAS = "https://github.com/h15manuel/mochi-apps/releases/download/mochi-play-versiones/"
        const val LISTA = "https://api.github.com/repos/h15manuel/mochi-apps/releases?per_page=100"
        const val CANAL = "act_pruebas"
        const val REVISADO = "act_revisado"
        const val AVISADA = "act_avisada"
    }
}
