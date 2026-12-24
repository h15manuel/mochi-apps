package com.mochi.twitch

import android.util.Log

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors

/** Hojas que suben desde abajo. */
sealed class Sheet {
    data class Apps(val kind: String?, val data: JSONObject?) : Sheet()
    data class AppInfo(val kind: String?, val app: JSONObject) : Sheet()
    data class Apk(val info: JSONObject) : Sheet()
    object Alarm : Sheet()
    object Keyboard : Sheet()
    object Shot : Sheet()
    object PlutoPick : Sheet()
    /** give = darle claves a una tele nueva · take = recibirlas de la tele (celular nuevo) */
    data class Pair(val address: String? = null) : Sheet()
    /** Renombrar o quitar una tele de la lista. */
    data class Tele(val slot: String) : Sheet()
    /** Lista de aparatos para elegir cuál manejar. */
    data object Devices : Sheet()
    data class Backup(val export: Boolean) : Sheet()
    object AddAdb : Sheet()
    /** 5.13: pegar un enlace y abrirlo en la tele que elijas (la misma hoja que «Compartir»). */
    object PegarEnlace : Sheet()
    /** 5.4: poner o cambiar el bot de Mochi TV (para manejar las teles fuera de casa). */
    object Bot : Sheet()
    /** Qué trae una actualización: «tv», «hija» o «hecha» (lo que trajo la que se acaba de instalar). */
    data class Novedades(val app: String) : Sheet()
}

/** Otro aparato manejado directo por ADB (por ejemplo la TCL), guardado en el celular. */
data class AdbDev(val host: String, val port: Int, val name: String) { val id get() = "$host:$port" }

/** Lo que se está editando en el despertador (sobrevive a ir y volver de la lista de canales). */
data class AlarmDraft(val time: String, val url: String, val on: Boolean, val days: Set<Int> = ALL_DAYS, val volume: Int = -1)

/** Días como los cuenta la tele (Calendar): 1 = domingo … 7 = sábado. */
val ALL_DAYS = setOf(1, 2, 3, 4, 5, 6, 7)

/** «Todos los días», «Lunes a viernes», «Fines de semana» o «lun, mié, vie». */
fun daysText(days: Set<Int>): String = when (days) {
    ALL_DAYS -> "todos los días"
    setOf(2, 3, 4, 5, 6) -> "lunes a viernes"
    setOf(1, 7) -> "fines de semana"
    else -> listOf(2, 3, 4, 5, 6, 7, 1).filter { it in days }.joinToString(", ") { arrayOf("", "dom", "lun", "mar", "mié", "jue", "vie", "sáb")[it] }
}

fun org.json.JSONObject.alarmDays(): Set<Int> {
    val a = optJSONArray("days") ?: return ALL_DAYS
    return (0 until a.length()).map { a.optInt(it) }.filter { it in 1..7 }.toSet().ifEmpty { ALL_DAYS }
}

/**
 * 5.1: runCatching también atrapa la cancelación de la corrutina (al cambiar de tele o cerrar la pantalla) y el trabajo
 * seguía. Con esto la cancelación se vuelve a lanzar y lo demás queda como antes.
 */
fun <T> Result<T>.keepCancel(): Result<T> = onFailure { if (it is CancellationException) throw it }

/** Todo lo que la pantalla muestra y las órdenes que manda a la tele. */
/** Versión del protocolo que entiende esta Mochi TV (ver protocolo/PROTOCOLO.md). */
const val PROTO = 24

class AppState(private val act: MainActivity, private val scope: CoroutineScope) {
    private val t = Transport.get(act)
    private val tw = PhoneTwitch(t)
    private val touchClient = TouchClient(t)
    private val touchPool = Executors.newSingleThreadExecutor()

    var state by mutableStateOf<JSONObject?>(null)
    var fresh by mutableStateOf(false)            // el estado vino de la tele en esta sesión (no de la caché)
    var caida by mutableStateOf(false)            // 5.6: la última consulta falló (lo que se ve es lo guardado)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var route by mutableStateOf("")
    var tab by mutableIntStateOf(0)
    var shot by mutableStateOf<ImageBitmap?>(null)
    var shotAt by mutableStateOf("")
    var shotLoading by mutableStateOf(false)
    var history by mutableStateOf<List<JSONObject>>(emptyList())
    var followed by mutableStateOf<List<JSONObject>?>(null)
    var followedError by mutableStateOf<String?>(null)
    var twitchUser by mutableStateOf(tw.userConnected())
    var twitchCode by mutableStateOf<JSONObject?>(null)
    var searchResults by mutableStateOf<List<JSONObject>?>(null)
    var sheet by mutableStateOf<Sheet?>(null)
    var apkProgress by mutableIntStateOf(-1)
    var apkResult by mutableStateOf<String?>(null)
    var showWall by mutableStateOf(false)
    /** Panel de temperatura, RAM y disco abierto en Inicio. */
    var showSys by mutableStateOf(false)
    val hasWall get() = act.wall != null
    private val lastStreams = mutableStateMapOf<String, JSONObject>()

    // ── actualizaciones desde GitHub ──
    var updates by mutableStateOf<Map<String, Updater.Rel>>(emptyMap())
    var updError by mutableStateOf<String?>(null)
    var updChecking by mutableStateOf(false)
    var updBusy by mutableStateOf<String?>(null)      // "tv" o "hija" mientras se descarga
    var updProgress by mutableIntStateOf(0)
    val hasGhToken get() = Updater.hasToken(act)
    val snacks = SnackbarHostState()
    private var snackJob: Job? = null
    val configured get() = t.configured()

    fun snack(msg: String) {
        Bitacora.i("PANTALLA", msg)
        snackJob?.cancel()
        snacks.currentSnackbarData?.dismiss()
        snackJob = scope.launch { snacks.showSnackbar(msg) }
    }

    fun clean(m: String) = m.replace(Regex("^[^\\p{L}\\p{N}]+"), "")

    // ── precarga: lo último que se vio aparece al instante ───────────────────
    // cada tele con su caché (la primera conserva los archivos de siempre)
    private val stateFile get() = File(act.filesDir, if (activeSlot == Transport.MAIN) "cache_state.json" else "cache_state_$activeSlot.json")
    private val shotFile get() = File(act.filesDir, if (activeSlot == Transport.MAIN) "cache_shot.jpg" else "cache_shot_$activeSlot.jpg")

    // ── varias teles (Mochi TV 4.5) ──────────────────────────────────────────
    var devices by mutableStateOf(t.devices())
    var activeSlot by mutableStateOf(t.activeSlot())
    val activeName get() = devices.firstOrNull { it.slot == activeSlot }?.name ?: "Tele"

    /** Pasa a manejar otra tele: Inicio, Canales, Control y Ajustes muestran esa. */
    fun switchDevice(slot: String) {
        if (slot == activeSlot) { launch { refresh() }; return }
        t.setActive(slot)
        activeSlot = t.activeSlot()
        state = null; fresh = false; caida = false; error = null; shot = null; shotAt = ""; shotLoading = false
        // «Seguidos en vivo», la búsqueda y los últimos directos son de tu cuenta de Twitch: sirven para las dos teles
        loadCache()
        snack("Ahora manejas " + activeName)
        // si cambias varias veces seguidas, solo se le pide estado y captura a la última que elegiste
        switchJob?.cancel()
        switchJob = launch { delay(450); refresh(); loadShot(quiet = true) }
    }

    private var switchJob: Job? = null

    /** Pedidos en curso: el mismo ajuste no se manda dos veces si se toca rápido (doble toque o pantalla lenta). */
    private val inflight = mutableSetOf<String>()

    private fun once(key: String, block: suspend CoroutineScope.() -> Unit) {
        if (!inflight.add(key)) return
        scope.launch { try { block() } finally { inflight.remove(key) } }
    }

    fun renameDevice(slot: String, name: String) {
        val n = name.trim().take(40)
        if (n.isEmpty()) return
        t.renameDevice(slot, n)
        devices = t.devices()
        // también en la tele (Hija 2.7+), para sus avisos y su bot
        if (state?.has("device") == true) launch { withContext(Dispatchers.IO) { runCatching { t.callOn(slot, "set", JSONObject().put("device_name", n)) } } }
    }

    fun removeDevice(slot: String) {
        if (slot == Transport.MAIN) return
        val name = devices.firstOrNull { it.slot == slot }?.name ?: "la tele"
        t.removeDevice(slot)
        devices = t.devices()
        if (activeSlot == slot) switchDevice(Transport.MAIN)
        File(act.filesDir, "cache_state_$slot.json").delete(); File(act.filesDir, "cache_shot_$slot.jpg").delete()
        sheet = null
        snack("Quité $name de Mochi TV (en la tele siguen sus claves)")
    }

    // ── consistencia del estado ──────────────────────────────────────────────
    // La verdad la tiene la tele: cada «set» devuelve su estado completo y la pantalla muestra eso.
    // Mientras la tele confirma, el interruptor queda en la posición que tocaste (pendingCfg); si la tele lo
    // rechaza, vuelve a lo que diga la tele. Los «set» salen de a uno y en orden, siempre a la tele que estaba elegida.
    private val setMutex = kotlinx.coroutines.sync.Mutex()
    private val pendingCfg = mutableStateMapOf<String, Any>()

    /** Valor a mostrar de un ajuste de la tele: el que tocaste (si la tele todavía no contestó) o el de la tele. */
    fun cfg(key: String, actual: Boolean): Boolean = pendingCfg["$activeSlot|$key"] as? Boolean ?: actual
    fun cfg(key: String, actual: String): String = pendingCfg["$activeSlot|$key"] as? String ?: actual

    /** Ajuste suelto de la tele (Kick, tele compartida, guardián…), mandando el valor que se ve. */
    fun setCfg(key: String, value: Any, msg: String? = null) {
        val slot = activeSlot
        val pk = "$slot|$key"
        if (pendingCfg[pk] == value) return            // ya se está mandando ese mismo valor
        pendingCfg[pk] = value
        scope.launch {
            setMutex.lock()
            try {
                val r = callOn(slot, "set", JSONObject().put(key, value))
                val latest = pendingCfg[pk] == value
                if (latest) pendingCfg.remove(pk)       // si tocaste otra vez, manda el valor nuevo (que viene atrás)
                if (r != null) { applyState(r); if (msg != null && latest && slot == activeSlot) snack(msg) }
                if (r != null && latest && (key == "channels" || key == "kick_channels")) shareLists(slot, r)
            } finally { setMutex.unlock() }
        }
    }

    /**
     * Lista compartida (pedido de Nacho): la lista que quedó en esta tele pasa a las demás (directo, si responden) y queda
     * fijada en el canal del buzón, firmada para cada tele, para las que estén apagadas. Gana siempre la más nueva.
     */
    private var shareJob: Job? = null

    private fun shareLists(from: String, st: JSONObject) {
        // 4.12: si mueves la lista varias veces seguidas, se reparte una sola vez, 4 s después del último cambio
        // (antes cada toque mandaba 2 órdenes a cada tele + 3 a Telegram y Telegram pedía esperar).
        shareJob?.cancel()
        shareJob = scope.launch {
            delay(4000)
            val chans = JSONArray(st.optJSONArray("channels").objects().map { it.optString("login") })
            val kick = JSONArray(st.optJSONObject("kick")?.optJSONArray("channels").objects().map { it.optString("login") })
            val at = st.optLong("lista_at").takeIf { it > 0 } ?: System.currentTimeMillis()
            val payload = JSONObject().put("channels", chans).put("kick_channels", kick).put("at", at).toString()
            for (d in devices.filter { it.slot != from }) {
                // 4.12: una sola orden (todas las Hijas ya entienden «lista_at»); si una vieja la rechaza, en dos pasos
                val all = JSONObject().put("channels", chans).put("kick_channels", kick).put("lista_at", at)
                val ok = runCatching { withContext(Dispatchers.IO) { t.callOn(d.slot, "set", all) } }.keepCancel()
                if (ok.exceptionOrNull()?.message?.contains("lista_at") == true) {
                    runCatching { callOn(d.slot, "set", JSONObject().put("channels", chans).put("kick_channels", kick)) }.keepCancel()
                }
            }
            withContext(Dispatchers.IO) { runCatching { t.pinLists(payload) }.onFailure { Log.w(Transport.TAG, "lista compartida: ${it.message}") } }
        }
    }

    /** Como [call], pero fijo a una tele aunque mientras tanto elijas otra en la pantalla. */
    private suspend fun callOn(slot: String, cmd: String, args: JSONObject): JSONObject? = try {
        val r = withContext(Dispatchers.IO) { val x = t.callOn(slot, cmd, args); (x.json ?: JSONObject()).put("_route", x.route).put("_slot", slot) }
        if (slot == activeSlot) noteRoute(r.optString("_route"))
        r
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (slot == activeSlot) snack(e.message ?: "No se pudo")
        null
    }

    fun loadCache() {
        try { if (stateFile.exists()) state = JSONObject(stateFile.readText()) } catch (e: Exception) { }
        try {
            if (shotFile.exists()) {
                shot = BitmapFactory.decodeFile(shotFile.path)?.asImageBitmap()
                shotAt = clock(shotFile.lastModified())
            }
        } catch (e: Exception) { }
        route = t.pref("last_route")
        devices = t.devices()
        history = readHistory()
        checkKeys()
    }

    /** 5.1: si una clave guardada no se pudo descifrar (Vault), se avisa una vez en vez de fallar en silencio. */
    private fun checkKeys() {
        if (t.takeKeyProblem()) snack("No pude leer tus claves guardadas: importa tu copia cifrada")
    }

    private fun readHistory() = try { JSONArray(Avisos.history(act)).objects() } catch (e: Exception) { emptyList() }

    // ── pedidos ──────────────────────────────────────────────────────────────
    /** Twitch lo consulta el teléfono; lo demás, la tele (Wi‑Fi, Casa o Telegram). */
    private fun raw(cmd: String, args: JSONObject): JSONObject = when {
        cmd == "search" && tw.configured() -> JSONObject().put("results", tw.search(args.optString("q"))).put("_route", "phone")
        cmd == "followed" -> JSONObject().put("live", tw.followedLive())
        cmd == "last_stream" -> tw.lastBroadcast(args.optString("login"))
        cmd == "tw_login_start" -> tw.loginStart()
        cmd == "tw_login_poll" -> JSONObject().put("ok", tw.loginPoll())
        // cada respuesta lleva de qué tele es: si mientras tanto elegiste otra, no se mezcla
        else -> { val slot = t.activeSlot(); val r = t.callOn(slot, cmd, args); (r.json ?: JSONObject()).put("_route", r.route).put("_slot", slot) }
    }

    private fun noteRoute(r: String) {
        if ((r == "wifi" || r == "casa" || r == "telegram") && r != route) { route = r; t.setPref("last_route", r) }
    }

    suspend fun call(cmd: String, args: JSONObject = JSONObject(), quiet: Boolean = false): JSONObject? = try {
        val r = withContext(Dispatchers.IO) { raw(cmd, args) }
        noteRoute(r.optString("_route"))
        r
    } catch (e: CancellationException) {
        throw e   // 5.1: cancelar la corrutina no es un error de la tele
    } catch (e: Exception) {
        if (!quiet) snack(e.message ?: "No se pudo")
        null
    }

    fun launch(block: suspend CoroutineScope.() -> Unit) = scope.launch(block = block)

    suspend fun refresh() {
        loading = true
        val slot = activeSlot
        try {
            val r = withContext(Dispatchers.IO) { raw("state", JSONObject()) }
            noteRoute(r.optString("_route"))
            applyState(r)
            history = readHistory()
            if (slot == activeSlot) { error = null; caida = false; fetchLastStreams(r) }   // si elegiste otra tele mientras tanto, no se mezcla
        } catch (e: CancellationException) {
            loading = false
            throw e
        } catch (e: Exception) {
            if (slot == activeSlot) { error = e.message ?: "No pude hablar con la tele"; caida = true; fresh = false }
        }
        loading = false
        checkKeys()
    }

    private var capturesFixed = false

    private fun applyState(s: JSONObject) {
        val from = s.optString("_slot")
        if (from.isNotEmpty() && from != activeSlot) return   // respuesta de la tele que dejaste de mirar
        state = s
        fresh = true
        s.optJSONObject("device")?.let { d ->
            t.noteDevice(activeSlot, d.optString("id"), d.optString("name"))
            devices = t.devices()
        }
        // «Captura al abrir un canal» queda siempre encendida (ya no hay interruptor)
        if (s.has("captures") && !s.optBoolean("captures") && !capturesFixed) {
            capturesFixed = true
            scope.launch { call("set", JSONObject().put("screenshot_enabled", true), quiet = true) }
        }
        s.optJSONObject("twitch_web")?.optJSONArray("streaks")?.let { Avisos.rachas(act, activeSlot, it) }   // para la tarjeta de «en vivo»
        val file = stateFile   // la caché de ESTA tele, aunque elijas otra antes de que se termine de guardar
        scope.launch(Dispatchers.IO) { try { file.writeText(s.toString()) } catch (e: Exception) { } }
    }

    /** quiet: al abrir la app no se avisa si falla (ya lo dice el estado). */
    fun loadShot(quiet: Boolean = false) {
        if (shotLoading) return
        shotLoading = true
        val slot = activeSlot
        val file = shotFile    // la captura se guarda en la caché de SU tele
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    val r = t.callOn(slot, "shot", JSONObject())
                    val b = r.bytes
                    // La Hija 2.4+ manda un JPEG de 1280 px listo; la vieja, un PNG de 1920 px que se achica a la mitad.
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(b, 0, b.size, bounds)
                    val sample = if (bounds.outWidth > 1600) 2 else 1
                    val bmp = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    if (bmp != null) try {
                        val isJpeg = b.size > 2 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()
                        if (isJpeg && sample == 1) file.writeBytes(b)
                        else {
                            val out = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                            file.writeBytes(out.toByteArray())
                        }
                    } catch (e: Exception) { }
                    bmp?.asImageBitmap() to r.route
                }
                if (slot == activeSlot) {
                    if (res.first == null) { if (!quiet) snack("La captura llegó ilegible") } else { shot = res.first; shotAt = clock() }
                    noteRoute(res.second)
                }
            } catch (e: Exception) { if (!quiet && slot == activeSlot) snack(e.message ?: "No pude capturar") }
            shotLoading = false
        }
    }

    /** ¿El estado dice que la tele está mostrando un directo que suena (Twitch o Kick)? */
    private fun livePlaying(s: JSONObject?): Boolean {
        val now = s?.optJSONObject("now") ?: return false
        if (now.optBoolean("playing")) return true
        val kn = now.optJSONObject("kick") ?: return false
        return kn.optBoolean("playing", true)
    }

    /**
     * 4.12 (pedido de Nacho): después de abrir un canal se espera a que la tele confirme que el directo suena y recién
     * ahí se saca la captura (el navegador tarda ~30-60 s en cargar). Si no llega a sonar, no se saca ninguna.
     */
    private suspend fun shotWhenLive() {
        val slot = activeSlot
        val until = System.currentTimeMillis() + 100_000
        delay(6000)
        while (System.currentTimeMillis() < until && slot == activeSlot) {
            refresh()
            if (slot != activeSlot) return
            if (livePlaying(state)) { loadShot(quiet = true); return }
            delay(when (route) { "telegram" -> 12_000L; "casa" -> 8_000L; else -> 5_000L })
        }
    }

    private fun shotFileFor(slot: String) = File(act.filesDir, if (slot == Transport.MAIN) "cache_shot.jpg" else "cache_shot_$slot.jpg")
    private val lastAutoShot = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * 4.12: al abrir la app, captura de TODAS las teles, pero solo de las que están en un directo (si no, para qué).
     * La tele elegida la muestra al tiro; las otras quedan guardadas para cuando las elijas. Como mucho una por minuto.
     */
    fun shotsOnOpen() = scope.launch {
        refresh()
        val active = activeSlot
        if (livePlaying(state) && System.currentTimeMillis() - (lastAutoShot[active] ?: 0) > 60_000) {
            lastAutoShot[active] = System.currentTimeMillis(); loadShot(quiet = true)
        }
        for (d in devices.filter { it.slot != active }) {
            if (System.currentTimeMillis() - (lastAutoShot[d.slot] ?: 0) <= 60_000) continue
            launch(Dispatchers.IO) {
                runCatching {
                    val st = t.callOn(d.slot, "state", JSONObject()).json ?: return@runCatching
                    if (!livePlaying(st)) return@runCatching
                    lastAutoShot[d.slot] = System.currentTimeMillis()
                    val b = t.callOn(d.slot, "shot", JSONObject()).bytes ?: return@runCatching
                    if (b.size > 2 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) shotFileFor(d.slot).writeBytes(b)
                    Bitacora.i("CAPTURA", "${d.name} está en vivo: guardé su captura")
                }
            }
        }
    }

    // ── automático, despertador, interruptores ───────────────────────────────
    private var autoOffArmed = 0L

    fun autoTile() {
        val a = state?.optJSONObject("auto") ?: return
        val reason = a.optString("reason")
        if (reason == "pieza_busy") { snack("La tele está en uso: el automático se reanuda cuando quede libre"); return }
        val on = cfg("auto_enabled", a.optBoolean("enabled"))   // lo mismo que muestra la tarjeta
        once("auto") {
            when {
                on && a.optBoolean("paused") -> call("resume_auto")?.let { applyState(it); snack("Automático reanudado") }
                // activar y desactivar pasan por setCfg: la tarjeta cambia al tocar y vuelve atrás si la tele lo rechaza
                !on -> setCfg("auto_enabled", true, "Automático activado")
                // ya no hay interruptor en Ajustes: se apaga acá, con un segundo toque para no hacerlo sin querer
                System.currentTimeMillis() - autoOffArmed > 4000 -> { autoOffArmed = System.currentTimeMillis(); snack("Toca otra vez para desactivar el automático") }
                else -> { autoOffArmed = 0; setCfg("auto_enabled", false, "Automático desactivado") }
            }
        }
    }

    var alarmDraft by mutableStateOf<AlarmDraft?>(null)
    var plutoList by mutableStateOf<List<Pluto.Ch>?>(null)
    var plutoError by mutableStateOf<String?>(null)

    /** Los enlaces de Pluto se pasan al formato que entiende la tele (con el id del canal). */
    private suspend fun plutoReady(url: String): String? = if (!Pluto.isPluto(url)) url else try {
        withContext(Dispatchers.IO) { Pluto.normalize(act, url).first }
    } catch (e: Exception) { snack(e.message ?: "No pude leer ese enlace de Pluto TV"); null }

    /** ¿La Hija entiende días y volumen del despertador? (protocolo 2) */
    val alarmExtras get() = state?.optJSONObject("alarm")?.has("days") == true

    fun saveAlarm(time: String, url: String, enabled: Boolean, days: Set<Int>, volume: Int) {
        if (alarmExtras && days.isEmpty()) { snack("Elige al menos un día"); return }
        scope.launch {
            val u = plutoReady(url) ?: return@launch
            val args = JSONObject().put("pluto_alarm_time", time).put("alarm_url", u).put("pluto_alarm_enabled", enabled)
            if (alarmExtras) args.put("alarm_days", JSONArray(days.sorted())).put("alarm_volume", volume)
            call("set", args)?.let {
                applyState(it); snack("Despertador guardado ✦"); alarmDraft = null; sheet = null
            }
        }
    }

    /** Abre en la tele lo que está elegido, sin esperar al despertador. */
    fun testAlarmLink(url: String) {
        if (url.isBlank()) { snack("Sin enlace: el despertador abre el inicio de Pluto TV"); return }
        scope.launch {
            val u = plutoReady(url) ?: return@launch
            snack("Abriendo en la tele… (Pluto tarda unos 15 s)")
            call("open_url", JSONObject().put("url", u))
        }
    }

    /** ¿La Hija entiende «tv_volume»? (protocolo 3) */
    val canTestVolume get() = (state?.optInt("proto", 0) ?: 0) >= 3

    fun testVolume(level: Int) = scope.launch {
        call("tv_volume", JSONObject().put("level", level))?.let { snack(clean(it.optString("message", "Listo"))) }
    }

    fun loadPluto() {
        if (plutoList != null) return
        plutoError = null
        scope.launch {
            try { plutoList = withContext(Dispatchers.IO) { Pluto.channels(act) } }
            catch (e: Exception) { plutoError = e.message ?: "No pude traer los canales de Pluto TV" }
        }
    }

    fun alarmTest() = scope.launch { call("alarm_test")?.let { snack("Probando en la tele… mira la pantalla") } }

    /** 4.13: abre la depuración inalámbrica de la tele unos minutos (0 = cerrarla). */
    fun adbOpen(minutes: Int) = scope.launch {
        call("adb_open", JSONObject().put("minutes", minutes))?.let { snack(clean(it.optString("message", "Listo"))); refresh() }
    }

    fun reintentarTele() {
        snack("Reintentando…")
        scope.launch { call("shizuku")?.let { snack(clean(it.optString("message", "Listo"))); refresh() } }
    }

    // ── canales ──────────────────────────────────────────────────────────────
    fun openChannel(login: String, name: String) {
        tab = 0
        snack("Abriendo ${name.ifEmpty { login }} en la tele…")
        scope.launch {
            call("open", JSONObject().put("channel", login)) ?: return@launch   // el aviso «Abriendo…» ya se mostró
            shotWhenLive()   // 4.12: la captura sale cuando el directo ya suena (antes salía negra al cargar)
        }
    }

    /** Lista a editar: la que se está mandando (si hay) o la de la tele; así dos cambios seguidos no se pisan. */
    private fun pendingList(key: String): MutableList<String>? = (pendingCfg["$activeSlot|$key"] as? JSONArray)?.let { a -> (0 until a.length()).map { a.optString(it) }.toMutableList() }

    private fun logins() = pendingList("channels") ?: state?.optJSONArray("channels").objects().map { it.optString("login") }.toMutableList()

    private fun saveChannels(list: List<String>, msg: String) = setCfg("channels", JSONArray(list), msg)

    fun addChannel(login: String, name: String) {
        val l = logins()
        if (l.any { it.equals(login, true) }) { snack("$name ya está en la lista"); return }
        if (l.size >= 10) { snack("La lista admite hasta 10 canales"); return }
        l.add(login)
        saveChannels(l, "Agregué $name a la lista ✦")
    }

    /** dir: -1 sube, 1 baja, 0 quita. */
    fun moveChannel(i: Int, dir: Int) {
        val l = logins()
        if (i !in l.indices) return
        if (dir == 0) { val n = l.removeAt(i); saveChannels(l, "Quité $n de la lista"); return }
        val j = i + dir
        if (j !in l.indices) return
        val x = l[i]; l[i] = l[j]; l[j] = x
        saveChannels(l, "Orden guardado")
    }

    // ── Kick (Hija 2.7+) ─────────────────────────────────────────────────────
    private fun kickLogins() = pendingList("kick_channels") ?: state?.optJSONObject("kick")?.optJSONArray("channels").objects().map { it.optString("login") }.toMutableList()

    private fun saveKick(list: List<String>, msg: String) = setCfg("kick_channels", JSONArray(list), msg)

    fun addKick(raw: String) {
        val c = raw.trim().removePrefix("@").replace(Regex("(?i)^https?://(www\\.)?kick\\.com/"), "").substringBefore('/').substringBefore('?').lowercase()
        if (!c.matches(Regex("[a-z0-9_-]{2,40}"))) { snack("Escribe el nombre del canal de Kick (como sale en kick.com/…)"); return }
        val l = kickLogins()
        if (l.any { it.equals(c, true) }) { snack("$c ya está en la lista de Kick"); return }
        if (l.size >= 10) { snack("La lista de Kick admite hasta 10 canales"); return }
        l.add(c)
        saveKick(l, "Agregué $c a la lista de Kick ✦")
    }

    /** dir: -1 sube, 1 baja, 0 quita. */
    fun moveKick(i: Int, dir: Int) {
        val l = kickLogins()
        if (i !in l.indices) return
        if (dir == 0) { val n = l.removeAt(i); saveKick(l, "Quité $n de la lista de Kick"); return }
        val j = i + dir
        if (j !in l.indices) return
        val x = l[i]; l[i] = l[j]; l[j] = x
        saveKick(l, "Orden guardado")
    }

    fun openKick(slug: String, name: String) {
        tab = 0
        snack("Abriendo ${name.ifEmpty { slug }} en Kick…")
        scope.launch {
            call("open_kick", JSONObject().put("channel", slug)) ?: return@launch   // el aviso «Abriendo…» ya se mostró
            shotWhenLive()   // 4.12: la captura sale cuando el directo ya suena (antes salía negra al cargar)
        }
    }


    // ── sesión de Twitch para el navegador de la tele (cifrada, solo Wi‑Fi) ──
    /** ¿La tele elegida tiene la sesión puesta (o recibida, lista para usarse al abrir Twitch)? */
    val twitchSession get() = TwitchSesion.enTele(state)

    /**
     * «Iniciar sesión»: usa la exportación de Cookie-Editor que esté en el portapapeles; si no hay, la que ya está guardada
     * en el celular. Si la tele ya tiene una sesión, no se reemplaza: primero hay que cerrarla.
     */
    fun twitchSessionStart() = once("tw_session") {
        val cm = act.getSystemService(android.content.ClipboardManager::class.java)
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(act)?.toString()
        val slot = activeSlot
        when {
            TwitchSesion.looksLike(text) -> {
                val x = withContext(Dispatchers.IO) { TwitchSesion.iniciar(act, slot, text!!) }
                if (x.guardada) runCatching { cm.clearPrimaryClip() }
                snack(x.mensaje)
            }
            TwitchSesion.has(act) -> snack(withContext(Dispatchers.IO) { TwitchSesion.iniciar(act, slot, null) }.mensaje)
            else -> snack("En Keta: Cookie-Editor → Exportar → JSON. Después compártela con Mochi TV o toca aquí otra vez")
        }
        if (slot == activeSlot) refresh()
    }

    /** «Cerrar sesión»: la borra en la tele (con sus rachas) y en el celular. Si la tele no contesta, no se da por cerrada. */
    fun twitchSessionEnd() = once("tw_session") {
        val slot = activeSlot
        snack(withContext(Dispatchers.IO) { TwitchSesion.cerrar(act, slot) })
        if (slot == activeSlot) refresh()
    }

    fun piezaFree() = scope.launch { call("pieza_free")?.let { applyState(it); snack("Marqué la tele como libre") } }

    private var searchJob: Job? = null
    fun search(q: String) {
        searchJob?.cancel()
        if (q.isBlank()) { searchResults = null; return }
        searchJob = scope.launch {
            delay(400)
            call("search", JSONObject().put("q", q.trim()))?.let { searchResults = it.optJSONArray("results").objects() }
        }
    }

    fun loadFollowed() {
        if (!twitchUser) return
        followedError = null
        scope.launch {
            try {
                followed = withContext(Dispatchers.IO) { tw.followedLive() }.objects()
            } catch (e: Exception) { followedError = e.message ?: "No pude traer tus canales" }
        }
    }

    fun twitchLogin() {
        scope.launch {
            val r = call("tw_login_start") ?: return@launch
            twitchCode = r
            act.openExternal(r.optString("url") + "?device-code=" + java.net.URLEncoder.encode(r.optString("code"), "UTF-8"))
            repeat(60) {
                delay(5000)
                if (twitchCode == null) return@launch
                if (call("tw_login_poll", quiet = true)?.optBoolean("ok") == true) {
                    twitchCode = null; twitchUser = true; snack("Twitch conectado ✦"); loadFollowed(); return@launch
                }
            }
            twitchCode = null
            snack("Se venció el código de Twitch. Prueba de nuevo.")
        }
    }

    private fun fetchLastStreams(s: JSONObject) {
        val times = s.optJSONObject("chan_times") ?: JSONObject()
        for (c in s.optJSONArray("channels").objects()) {
            val k = c.optString("login").lowercase()
            if (c.optBoolean("live") || times.has(k) || lastStreams.containsKey(k)) continue
            lastStreams[k] = JSONObject()
            scope.launch { call("last_stream", JSONObject().put("login", c.optString("login")), quiet = true)?.let { lastStreams[k] = it } }
        }
    }

    fun endedText(login: String): String {
        val k = login.lowercase()
        val ti = state?.optJSONObject("chan_times")?.optJSONObject(k) ?: lastStreams[k]
        if (ti == null || !ti.has("end")) return "Desconectado"
        val end = ti.optLong("end") * 1000
        val d = Calendar.getInstance().apply { timeInMillis = end }
        val now = Calendar.getInstance()
        val today = now.get(Calendar.YEAR) == d.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)
        val day = if (today) "" else arrayOf("dom", "lun", "mar", "mié", "jue", "vie", "sáb")[d.get(Calendar.DAY_OF_WEEK) - 1] + " "
        val dur = ti.optLong("duration")
        return "Terminó $day${clock(end)}" + if (dur > 0) " · duró " + minutes(Math.round(dur / 60.0).toInt()) else ""
    }

    // ── control remoto ───────────────────────────────────────────────────────
    /** ¿La Hija entiende «tv_on»? (protocolo 10) */
    val canTvOn get() = (state?.optInt("proto", 0) ?: 0) >= 10

    /** Prende la tele en la entrada de este aparato (también con «Tele compartida»: es una orden explícita). */
    fun tvOn() = once("tv_on") {
        val slot = activeSlot
        val r = callOn(slot, "tv_on", JSONObject()) ?: return@once
        if (slot == activeSlot) snack(clean(r.optString("message", "Encendiendo la tele…")))
        delay(8000)
        if (slot == activeSlot) { refresh(); loadShot(quiet = true) }   // el estado muestra «Tele en uso» si es compartida
    }

    /** ¿La Hija entiende «tv_off» y la copia de ajustes? (protocolo 11) */
    val canTvOff get() = (state?.optInt("proto", 0) ?: 0) >= 11
    val canBackup get() = canTvOff

    private var tvOffArmed = 0L

    /** Apaga la tele (segundo toque para confirmar, como al desactivar el automático). */
    fun tvOff() {
        if (System.currentTimeMillis() - tvOffArmed > 4000) { tvOffArmed = System.currentTimeMillis(); snack("Toca otra vez para apagar la tele"); return }
        tvOffArmed = 0
        once("tv_off") {
            val slot = activeSlot
            val r = callOn(slot, "tv_off", JSONObject()) ?: return@once
            if (slot == activeSlot) snack(clean(r.optString("message", "Apagando la tele…")))
            delay(9000)
            if (slot == activeSlot) refresh()
        }
    }

    // ── copia de ajustes de cada tele (se guarda en el teléfono; nunca lleva claves) ──
    class Backup(val slot: String, val name: String, val at: Long)

    private fun backupFile(slot: String) = File(act.filesDir, "copia_ajustes_$slot.json")
    private var backupsTick by mutableStateOf(0)

    fun backups(): List<Backup> {
        backupsTick   // se vuelve a leer al guardar una copia
        return devices.mapNotNull { d -> runCatching { Backup(d.slot, d.name, JSONObject(backupFile(d.slot).readText()).optLong("at")) }.getOrNull() }
    }

    fun saveBackup() = once("cfg_export") {
        val slot = activeSlot
        val r = callOn(slot, "cfg_export", JSONObject()) ?: return@once
        val cfg = r.optJSONObject("cfg")
        if (cfg == null) { snack("La tele no mandó sus ajustes"); return@once }
        withContext(Dispatchers.IO) { backupFile(slot).writeText(JSONObject().put("at", System.currentTimeMillis()).put("cfg", cfg).toString()) }
        backupsTick++
        snack("Copia de ajustes guardada")
    }

    // ajustes propios de cada aparato: no se pasan de una tele a otra
    private val ownKeys = listOf("device_name", "pieza_mode", "pieza_resume", "memory_guard", "memory_guard_max", "guard_keep", "kick_package", "twitch_web", "twitch_web_mode", "twitch_web_chat", "nucleo", "bot_orders")
    private var restoreArmed = ""
    private var restoreArmedAt = 0L

    /** Restaura en la tele elegida la copia guardada de [from] (la suya, o las listas y el despertador de otra). */
    fun restoreBackup(from: String) {
        val key = "$from>$activeSlot"
        if (restoreArmed != key || System.currentTimeMillis() - restoreArmedAt > 5000) { restoreArmed = key; restoreArmedAt = System.currentTimeMillis(); snack("Toca otra vez para reemplazar los ajustes de $activeName"); return }
        restoreArmed = ""
        once("cfg_import") {
            val slot = activeSlot
            val cfg = withContext(Dispatchers.IO) { runCatching { JSONObject(backupFile(from).readText()).optJSONObject("cfg") }.getOrNull() }
            if (cfg == null) { snack("No encontré esa copia"); return@once }
            if (from != slot) ownKeys.forEach { cfg.remove(it) }
            val r = callOn(slot, "cfg_import", JSONObject().put("cfg", cfg)) ?: return@once
            applyState(r)
            if (slot == activeSlot) snack(clean(r.optString("message", "Copia restaurada")))
        }
    }

    /** Botón de Inicio o del mini reproductor: siempre a la tele elegida arriba. */
    fun key(k: String) { scope.launch { call("key", JSONObject().put("key", k)) } }

    /** Botón de la pantalla Control: al aparato por ADB si hay uno elegido ahí; si no, a la tele. */
    fun controlKey(k: String) { if (adbTarget != null) touch("k $k") else key(k) }

    fun touch(line: String) {
        val dev = adbTarget
        touchPool.execute {
            try {
                if (dev != null) adbTv(dev).send(line) else touchClient.send(line)
            } catch (e: Exception) {
                scope.launch { snack((if (dev != null) dev.name + ": " else "Touchpad: ") + (e.message ?: "sin conexión")) }
            }
        }
    }

    fun touchClose() = touchPool.execute { touchClient.close(); adbConns.values.forEach { it.close() } }

    // ── registro (para mandárselo a Claude si algo falla) ────────────────────
    var logBusy by mutableStateOf(false)

    fun logSizeKb(): Long = (java.io.File(act.filesDir, "registro").listFiles()?.sumOf { it.length() } ?: 0L) / 1024

    /** Junta el registro del celular y el de la tele de las últimas [hours] horas y abre «Compartir». */
    fun shareLog(hours: Int) {
        if (logBusy) return
        logBusy = true
        Bitacora.i("REGISTRO", "Compartir ${horas(hours)}")
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val now = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
                    val dir = java.io.File(act.cacheDir, "registro").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    val out = java.io.File(dir, "mochi-registro-" + now.replace(' ', '_').replace(":", "") + ".txt")
                    // directo al archivo: una semana entera no cabe cómoda en memoria
                    out.bufferedWriter().use { sb ->
                    sb.append("Registro de Mochi TV y Mochi Hija · ${horas(hours)} · $now\n")
                    sb.append("Mochi TV ${versionName(act)} · protocolo $PROTO · ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE} · camino: ${route.ifEmpty { "—" }}\n")
                    state?.let { sb.append("Mochi Hija ${it.optString("version").removePrefix("hija ")} · protocolo ${it.optInt("proto")}\n") }
                    sb.append("\n===== MOCHI TV (celular) =====\n"); Bitacora.lastHours(hours, sb)
                    sb.append("\n===== MOCHI HIJA (tele) =====\n")
                    try {
                        if ((state?.optInt("proto", 0) ?: 0) >= 7) {
                            // antes de la 3.13 la Hija guardaba solo 48 h
                            val r = t.call("log", JSONObject().put("hours", if ((state?.optInt("proto", 0) ?: 0) >= 23) hours else minOf(hours, 48)))
                            java.util.zip.GZIPInputStream(r.bytes.inputStream()).bufferedReader().use { it.copyTo(sb) }
                        } else {
                            val r = t.call("log", JSONObject())
                            sb.append("(Mochi Hija vieja: solo sus últimas líneas)\n").append(r.json?.optString("log") ?: "")
                        }
                    } catch (e: Exception) { sb.append("No pude traer el registro de la tele: ${e.message}\n") }
                    }
                    out
                }
                val uri = androidx.core.content.FileProvider.getUriForFile(act, "com.mochi.twitch.archivos", file)
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "Registro de Mochi TV (${horas(hours)})")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                act.startActivity(android.content.Intent.createChooser(send, "Mandar el registro"))
            } catch (e: Exception) {
                snack("No pude armar el registro: " + (e.message ?: "error"))
            }
            logBusy = false
        }
    }

    // ── otros aparatos por ADB ───────────────────────────────────────────────
    var adbDevices by mutableStateOf(loadAdb())
    /** "" = el Chromecast con Mochi Hija (siempre el predeterminado). */
    var ctrlTarget by mutableStateOf(t.pref("ctrl_target"))
    val adbTarget get() = adbDevices.firstOrNull { it.id == ctrlTarget }
    private val adbConns = java.util.concurrent.ConcurrentHashMap<String, AdbTv>()
    var adbMsg by mutableStateOf<String?>(null)
    var adbBusy by mutableStateOf(false)

    private fun loadAdb(): List<AdbDev> = try {
        JSONArray(t.pref("adb_devices").ifEmpty { "[]" }).objects().map { AdbDev(it.getString("host"), it.optInt("port", 5555), it.optString("name")) }
    } catch (e: Exception) { emptyList() }

    private fun saveAdb(list: List<AdbDev>) {
        adbDevices = list
        t.setPref("adb_devices", JSONArray(list.map { JSONObject().put("host", it.host).put("port", it.port).put("name", it.name) }).toString())
    }

    /** La llave de este celular para ADB: se crea una vez y queda cifrada (va en la copia cifrada). */
    private fun adbKeys(): java.security.KeyPair {
        var k = t.pref("adb_key")
        if (k.isEmpty()) { k = Adb.newKey(); t.setPref("adb_key", k) }
        return Adb.keyPair(k)
    }

    val adbFingerprint get() = try { Adb.fingerprint(adbKeys().public as java.security.interfaces.RSAPublicKey) } catch (e: Exception) { "" }

    private fun adbTv(d: AdbDev) = adbConns.getOrPut(d.id) { AdbTv(d.host, d.port, adbKeys()) }

    fun selectTarget(id: String) {
        if (id == ctrlTarget) return
        touchClose()
        ctrlTarget = id
        t.setPref("ctrl_target", id)
    }

    /** Conecta con un aparato nuevo; la primera vez la tele pregunta si permite la depuración. */
    // ── 5.4: bot de Mochi TV ──
    var botMsg by mutableStateOf<String?>(null)
    var botBusy by mutableStateOf(false)

    /** Prueba el bot con Telegram (token válido y administrador del canal) y recién ahí lo guarda cifrado. */
    fun saveBot(tokenText: String, channelText: String) {
        if (botBusy) return
        val token = tokenText.trim()
        val channel = channelText.trim().toLongOrNull()
        if (channel == null) { botMsg = "El canal es un número, como -100…"; return }
        val teleBot = Vincular.teleBundle(transport).optString("telegram_token")
        if (token.isNotEmpty() && token == teleBot) { botMsg = "Ese es el bot de la tele: Mochi TV necesita su propio bot"; return }
        botBusy = true
        botMsg = "Probando con Telegram…"
        scope.launch {
            try {
                val who = withContext(Dispatchers.IO) {
                    val w = transport.checkBot(token, channel)
                    if (!transport.configure(token, null, channel, null)) throw Exception("No pude guardar el token cifrado en este celular")
                    w
                }
                Bitacora.i("BOT", "Bot de Mochi TV guardado: $who")
                botMsg = null
                sheet = null
                snack("Bot listo ✦ $who")
            } catch (e: Exception) {
                Bitacora.w("BOT", "No se guardó el bot: " + e.javaClass.simpleName)
                botMsg = e.message ?: "No pude probar el bot"
            } finally { botBusy = false }
        }
    }

    fun addAdb(ip: String, portText: String) {
        if (adbBusy) return
        val port = portText.trim().ifEmpty { "5555" }.toIntOrNull()
        if (port == null || port !in 1..65535) { adbMsg = "El puerto es un número (normalmente 5555)"; return }
        adbBusy = true
        adbMsg = "Conectando…"
        scope.launch {
            try {
                val dev = withContext(Dispatchers.IO) {
                    val host = Vincular.parseAddress(ip).substringBefore(':')   // solo IPs de la red de casa
                    val tv = AdbTv(host, port, adbKeys())
                    try {
                        tv.conn(90) { scope.launch { adbMsg = "Mira la tele: acepta «¿Permitir la depuración?» y marca «Permitir siempre desde esta computadora»." } }
                        AdbDev(host, port, tv.model().ifEmpty { "Tele $host" })
                    } finally { tv.close() }
                }
                saveAdb(adbDevices.filter { it.id != dev.id } + dev)
                adbConns.remove(dev.id)?.close()
                selectTarget(dev.id)
                adbMsg = null
                sheet = null
                snack("${dev.name} quedó guardada ✦")
            } catch (e: Exception) {
                Bitacora.w("ADB", "$ip:$port: " + e); adbMsg = when (e) {
                    is java.net.ConnectException, is java.net.SocketTimeoutException -> "No contesta en $ip:$port. En esa tele activa la depuración por red (Opciones de desarrollador) y revisa el puerto."
                    else -> e.message ?: "No pude conectar"
                }
            }
            adbBusy = false
        }
    }

    fun removeAdb(d: AdbDev) {
        adbConns.remove(d.id)?.let { c -> touchPool.execute { c.close() } }
        saveAdb(adbDevices.filter { it.id != d.id })
        if (ctrlTarget == d.id) selectTarget("")
        snack("Quité ${d.name}")
    }

    // ── apps de la tele ──────────────────────────────────────────────────────
    fun openApps(kind: String?) {
        sheet = Sheet.Apps(kind, null)
        scope.launch {
            val r = call("apps", if (kind != null) JSONObject().put("kind", kind) else JSONObject())
            if (r == null) { if (sheet is Sheet.Apps) sheet = null } else if ((sheet as? Sheet.Apps)?.kind == kind) sheet = Sheet.Apps(kind, r)
        }
    }

    fun appInfo(kind: String?, pkg: String) {
        scope.launch {
            val r = call("app_info", JSONObject().put("package", pkg)) ?: return@launch
            val a = r.optJSONObject("app") ?: return@launch
            if (!a.optBoolean("installed")) { snack("Esa app ya no está en la tele"); openApps(kind); return@launch }
            sheet = Sheet.AppInfo(kind, a)
        }
    }

    fun appDo(kind: String?, pkg: String, what: String) {
        scope.launch {
            val args = JSONObject().put("package", pkg).put("what", what)
            if (what == "uninstall") args.put("confirm", true)
            val r = call("app_do", args) ?: return@launch
            snack(clean(r.optString("message", "Listo")))
            when (what) {
                "open" -> sheet = null
                "uninstall" -> openApps(kind)
                else -> r.optJSONObject("app")?.let { sheet = Sheet.AppInfo(kind, it) }
            }
        }
    }

    fun freeCache(kind: String?) {
        snack("Liberando caché…")
        scope.launch { call("free_cache")?.let { snack(clean(it.optString("message", "Listo"))); openApps(kind) } }
    }

    // ── actualizaciones ──────────────────────────────────────────────────────
    /** Revisa GitHub (como mucho cada 6 h, salvo que se pida a mano). */
    fun checkUpdates(force: Boolean = false) {
        if (updChecking) return   // 5.1: el repo de las APK es público; sin token se consulta igual (anónimo)
        val p = act.getSharedPreferences("tele", android.content.Context.MODE_PRIVATE)
        if (!force && System.currentTimeMillis() - p.getLong("upd_checked", 0) < 6 * 3600_000L) return
        updChecking = true
        scope.launch {
            try {
                updates = withContext(Dispatchers.IO) { Updater.latest(act) }
                updError = null
                p.edit().putLong("upd_checked", System.currentTimeMillis()).apply()
                if (force) snack(if (tvUpdate() == null && hijaUpdate() == null) "Todo al día ✦" else "Hay actualizaciones")
            } catch (e: Exception) {
                updError = e.message; Bitacora.w("ACTUALIZAR", "buscar: " + e.message)
                if (force) snack(e.message ?: "No pude revisar GitHub")
            }
            updChecking = false
        }
    }

    fun tvUpdate(): Updater.Rel? = updates["tv"]?.takeIf { Updater.tvIsNewer(act, it) }
    /** Teles a las que ya se les mandó la actualización de Mochi Hija (slot → cuándo): no se ofrece otra vez enseguida. */
    private val hijaSent = mutableStateMapOf<String, Long>()

    fun hijaUpdate(): Updater.Rel? {
        if (System.currentTimeMillis() - (hijaSent[activeSlot] ?: 0L) < 5 * 60_000L) return null
        val v = state?.optString("version") ?: return null
        if (Updater.hijaVieja(v)) return null   // paquete viejo: se cambia por ADB (aviso en Inicio)
        return updates["hija"]?.takeIf { Updater.hijaIsNewer(v, it) }
    }

    /** «Actualizar»: primero se ve qué trae. Si ya se está bajando, no se abre de nuevo. */
    fun openNews(which: String) { if (updBusy == null) sheet = Sheet.Novedades(which) }

    fun updateTv() {
        val r = tvUpdate() ?: return
        if (updBusy != null) return
        updBusy = "tv"; updProgress = 0
        scope.launch {
            try {
                val f = File(act.cacheDir, "MochiTV-nueva.apk")
                withContext(Dispatchers.IO) { Updater.download(act, r, f) { pct -> Avisos.descarga(act, r.version, pct); scope.launch { updProgress = pct } } }
                if (Updater.installSelf(act, f)) snack("Toca «Actualizar» en la ventana de Android")
                else snack("Activa «Permitir de esta fuente», vuelve y toca Actualizar otra vez")
            } catch (e: Exception) { snack(e.message ?: "No pude actualizar") }
            finally { Avisos.descargaFin(act) }
            updBusy = null
        }
    }

    fun updateHija() {
        val r = hijaUpdate() ?: updates["hija"] ?: return
        if (updBusy != null) return
        updBusy = "hija"; updProgress = 0
        scope.launch {
            try {
                val info = withContext(Dispatchers.IO) { Updater.download(act, r, ApkTools.file(act)) { pct -> Avisos.descarga(act, r.version, pct); scope.launch { updProgress = pct } } }
                showApk(info.toString())
            } catch (e: Exception) { snack(e.message ?: "No pude descargar Mochi Hija") }
            finally { Avisos.descargaFin(act) }
            updBusy = null
        }
    }

    // ── instalar APK ─────────────────────────────────────────────────────────
    fun showApk(json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { JSONObject().put("error", "No pude leer la APK") }
        if (o.has("error")) { snack(o.optString("error")); return }
        apkProgress = -1; apkResult = null
        sheet = Sheet.Apk(o)
        scope.launch {
            val r = call("app_info", JSONObject().put("package", o.optString("package")), quiet = true)?.optJSONObject("app")
            val cur = sheet
            if (cur is Sheet.Apk && cur.info === o) sheet = Sheet.Apk(JSONObject(o.toString()).put("tv", r ?: JSONObject().put("unknown", true)))
        }
    }

    fun receiveApk(uri: android.net.Uri) {
        scope.launch {
            val info = withContext(Dispatchers.IO) { ApkTools.receive(act, uri) }
            showApk(info.toString())
        }
    }

    fun installApk() {
        val f = ApkTools.file(act)
        if (!f.exists()) { snack("Vuelve a elegir la APK"); return }
        // 5.11: el archivo tiene que ser exactamente el de la ficha que se ve (nadie lo cambió entremedio)
        val ficha = (sheet as? Sheet.Apk)?.info?.optString("sha256").orEmpty()
        if (ficha.isEmpty() || runCatching { ApkTools.sha256(f) }.getOrNull() != ficha) { snack("La APK cambió desde que la elegiste: vuelve a elegirla"); return }
        if (apkProgress >= 0) return
        val apkPkg = runCatching { act.packageManager.getPackageArchiveInfo(f.path, 0)?.packageName }.getOrNull()
        if (apkPkg == Updater.HIJA_VIEJA) { snack("Esa es la Mochi Hija vieja (com.casita.hija): usa la 3.0 o más nueva"); return }
        if (apkPkg == Updater.HIJA_PKG && Updater.hijaVieja(state?.optString("version"))) {
            snack("Esta tele tiene la Mochi Hija vieja. La 3.0 cambia de paquete y se instala por ADB (pasos en el LEEME de Mochi Hija)")
            return
        }
        apkProgress = 0
        scope.launch {
            try {
                val slot = activeSlot
                val r = withContext(Dispatchers.IO) { t.install(f) { pct -> scope.launch { apkProgress = minOf(pct, 99) } } }
                apkResult = clean(r.json.optString("message", "Listo"))
                snack(apkResult!!)
                apkProgress = 100
                if (r.json.optBoolean("self")) {
                    // Mochi Hija se reinicia: no ofrecerla de nuevo mientras vuelve, y pedir el estado cuando ya debería estar
                    hijaSent[slot] = System.currentTimeMillis()
                    launch { delay(40_000); if (slot == activeSlot) refresh() }
                }
            } catch (e: Exception) {
                apkResult = "No se instaló: " + (e.message ?: "error")
                apkProgress = -2
            } finally { f.delete() }
        }
    }

    // ── vincular ─────────────────────────────────────────────────────────────
    var teles by mutableStateOf<Map<String, Vincular.Tele>>(emptyMap())
    /** La vinculación a medias (su número está en pantalla); null = todavía eligiendo la tele. */
    var pareo by mutableStateOf<Vincular.Pareo?>(null)
    var pairBusy by mutableStateOf(false)
    /** Dijiste que sí aquí y falta en la tele. */
    var pairEspera by mutableStateOf(false)
    var pairMsg by mutableStateOf<String?>(null)
    var pairDone by mutableStateOf(false)
    private var pairJob: Job? = null
    private var finder: Vincular.Finder? = null
    val transport get() = t

    /** Busca teles que muestran un código (solo mientras la app está a la vista). */
    fun startFinder() {
        if (finder != null) return
        finder = Vincular.Finder(act) { tele -> scope.launch { teles = teles + (tele.address to mergeName(tele)) } }.also { it.start() }
    }

    fun stopFinder() { finder?.stop(); finder = null }

    var scanning by mutableStateOf(false)

    /** Busca la tele recorriendo el Wi‑Fi (además del mDNS), para no tener que escribir su IP. */
    fun scanTeles() {
        if (scanning) return
        scanning = true
        startFinder()
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Vincular.sweep(act) { tele -> scope.launch { teles = teles + (tele.address to mergeName(tele)) } }
                }
            } catch (e: Exception) { snack(e.message ?: "No pude buscar en el Wi‑Fi") }
            scanning = false
        }
    }

    /** Si el mDNS ya la había encontrado sin nombre (o al revés), quedarse con el nombre. */
    private fun mergeName(t: Vincular.Tele) = if (t.name.isEmpty()) teles[t.address]?.let { t.copy(name = it.name) } ?: t else t

    /** Tele nueva esperando claves (anunciada en el Wi‑Fi). */
    val newTv get() = teles.values.firstOrNull { tv -> tv.mode == "recibir" && devices.none { d -> runCatching { t.on(d.slot) { t.lanAddress() } }.getOrDefault("") == tv.address } }

    fun openPair(address: String? = null) {
        pairReset()
        sheet = Sheet.Pair(address)
    }

    fun pairReset() { pairJob?.cancel(); pareo = null; pairMsg = null; pairDone = false; pairBusy = false; pairEspera = false }

    /** Tocaste una tele: las dos pantallas muestran el número. */
    fun pairStart(address: String) {
        if (pairBusy) return
        pairReset()
        pairBusy = true
        pairJob = scope.launch {
            try { pareo = withContext(Dispatchers.IO) { Vincular.empezar(act, address) } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { pairMsg = pairError(e) }
            pairBusy = false
        }
    }

    /** «Sí, es el mismo» en el celular. */
    fun pairYes() {
        val q = pareo ?: return
        if (pairBusy) return
        pairBusy = true; pairEspera = true; pairMsg = null
        pairJob = scope.launch {
            try {
                // si cierras la hoja mientras pasan las claves, igual termina: la tele y el celular tienen que quedar con la misma
                val h = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { Vincular.terminar(t, q) { } }
                Bitacora.i("VINCULAR", "Vinculada " + h.name)
                pairDone = true; pairMsg = h.name + " quedó vinculada"
                teles = emptyMap()
                devices = t.devices()
                if (activeSlot != h.slot) { t.setActive(h.slot); activeSlot = h.slot; state = null; shot = null; loadCache() }
                fresh = false
                try { act.startForegroundService(android.content.Intent(act, EscuchaService::class.java)) } catch (e: Exception) { }
                launch { refresh() }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { pareo = null; pairMsg = pairError(e) }
            pairBusy = false; pairEspera = false
        }
    }

    /** «No»: los números no eran iguales. No se mandó nada. */
    fun pairNo() { pairReset(); pairMsg = "No se vinculó. Si los números no eran iguales, empieza de nuevo en la tele." }

    private fun pairError(e: Exception): String {
        Bitacora.w("VINCULAR", "falló: " + e.javaClass.simpleName)
        return when (e) {
            is java.io.IOException -> "La tele no responde. Revisa que siga en «Vincular un celular»"
            is java.security.GeneralSecurityException, is org.json.JSONException -> "La vinculación se cortó. Empieza de nuevo"
            else -> e.message ?: "No se pudo vincular"
        }
    }

    // ── copia cifrada ────────────────────────────────────────────────────────
    var backupPass: CharArray? = null

    fun writeBackup(uri: android.net.Uri) {
        val pass = backupPass ?: return
        scope.launch {
            try {
                withContext(Dispatchers.IO) { act.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Vincular.exportBackup(t, pass)) } }
                snack("Copia cifrada guardada ✦ Guárdala bien y no olvides la contraseña"); sheet = null
            } catch (e: Exception) { snack(e.message ?: "No pude guardar la copia") }
            pass.fill(' '); backupPass = null
        }
    }

    fun readBackup(uri: android.net.Uri) {
        val pass = backupPass ?: return
        scope.launch {
            try {
                val n = withContext(Dispatchers.IO) { Vincular.importBackup(t, act.contentResolver.openInputStream(uri)!!.use { it.readBytes() }, pass) }
                snack("Copia importada ✦ ($n claves)"); sheet = null
                try { act.startForegroundService(android.content.Intent(act, EscuchaService::class.java)) } catch (e: Exception) { }
                refresh()
            } catch (e: Exception) { snack(e.message ?: "No pude leer la copia") }
            pass.fill(' '); backupPass = null
        }
    }

    // ── nueva clave del buzón ────────────────────────────────────────────────
    fun rotateKey() {
        snack("Cambiando la clave del buzón…")
        scope.launch {
            try {
                withContext(Dispatchers.IO) { Vincular.rotateKey(t) }
                snack("Clave del buzón cambiada en la tele y en este celular ✦")
            } catch (e: Exception) {
                snack((e.message ?: "No se pudo") + ". Si la tele dejó de responder, vincúlala de nuevo.")
            }
        }
    }

    fun cancelApk() { if (apkProgress < 0 || apkProgress == 100) ApkTools.file(act).delete() }

    fun closeSheet() {
        if (sheet is Sheet.Apk && apkProgress in 0..99) { snack("Espera a que termine la instalación"); return }
        if (sheet is Sheet.Apk) cancelApk()
        sheet = null
    }
}

/** «24 h», «48 h» o «1 semana». */
fun horas(h: Int) = if (h >= 168) "1 semana" else "$h h"

// ── utilidades ───────────────────────────────────────────────────────────────
fun fmtViewers(n: Int): String = if (n >= 1000) String.format(Locale.US, "%.1f", n / 1000.0).replace(".", ",") + " mil" else n.toString()

fun clock(ms: Long = System.currentTimeMillis()): String {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

fun minutes(m: Int): String = if (m < 60) "$m min" else "${m / 60} h" + if (m % 60 > 0) " ${m % 60} min" else ""

fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

fun mb(v: Double?): String = when {
    v == null || v.isNaN() -> "—"
    v >= 1024 -> String.format(Locale.US, "%.1f", v / 1024).replace(".", ",") + " GB"
    v < 10 -> String.format(Locale.US, "%.1f", v).replace(".", ",").removeSuffix(",0") + " MB"
    else -> Math.round(v).toString() + " MB"
}

fun JSONObject.dbl(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k) else null

fun ago(sec: Long): String {
    if (sec <= 0) return "—"
    val d = System.currentTimeMillis() / 1000 - sec
    return when {
        d < 90 -> "recién"
        d < 3600 -> "hace ${d / 60} min"
        d < 86400 -> "hace ${d / 3600} h"
        else -> "hace ${d / 86400}" + if (d < 172800) " día" else " días"
    }
}

fun day(sec: Long): String {
    if (sec <= 0) return "—"
    val c = Calendar.getInstance().apply { timeInMillis = sec * 1000 }
    return String.format(Locale.US, "%02d/%02d/%d", c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR))
}

fun decodeB64(s: String?): ImageBitmap? = try {
    if (s.isNullOrEmpty()) null else { val b = Base64.decode(s, Base64.DEFAULT); BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }
} catch (e: Exception) { null }
