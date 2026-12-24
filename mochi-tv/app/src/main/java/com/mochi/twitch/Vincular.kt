package com.mochi.twitch

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Vincular una tele (5.15, protocolo 24): el mismo número en la tele y en el celular, y «Sí» en los dos. La parte delicada
 * está en Vinculo; aquí están buscar la tele en el Wi‑Fi y las claves que se pasan al final.
 * Todo por el Wi‑Fi de casa, solo a IPs privadas, y siempre con una persona mirando las dos pantallas.
 */
object Vincular {
    const val SERVICE = "_mochihija._tcp."
    private val rnd = SecureRandom()

    /** Tele encontrada en el Wi‑Fi (anunciada solo mientras espera a un celular). [name]: nombre del aparato (Hija 2.5+). */
    data class Tele(val address: String, val mode: String, val name: String = "")

    // ── buscar en el Wi‑Fi (NSD / mDNS) ──────────────────────────────────────
    class Finder(private val ctx: Context, private val onFound: (Tele) -> Unit) {
        private val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
        private var lock: WifiManager.MulticastLock? = null
        private var listener: NsdManager.DiscoveryListener? = null

        fun start() {
            if (listener != null) return
            try {
                lock = (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("mochi-vincular").apply { setReferenceCounted(false); acquire() }
            } catch (e: Exception) { }
            val l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(t: String) {}
                override fun onDiscoveryStopped(t: String) {}
                override fun onStartDiscoveryFailed(t: String, e: Int) {}
                override fun onStopDiscoveryFailed(t: String, e: Int) {}
                override fun onServiceLost(s: NsdServiceInfo) {}
                override fun onServiceFound(s: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    try {
                        nsd.resolveService(s, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(s: NsdServiceInfo, e: Int) {}
                            override fun onServiceResolved(r: NsdServiceInfo) {
                                val host = r.host ?: return
                                if (host !is Inet4Address || !privateIp(host)) return
                                val mode = r.attributes["modo"]?.toString(Charsets.UTF_8) ?: "recibir"
                                val name = r.attributes["nombre"]?.toString(Charsets.UTF_8) ?: ""
                                onFound(Tele(host.hostAddress + ":" + r.port, mode, name))
                            }
                        })
                    } catch (e: Exception) { }
                }
            }
            listener = l
            try { nsd.discoverServices(SERVICE, NsdManager.PROTOCOL_DNS_SD, l) } catch (e: Exception) { listener = null }
        }

        fun stop() {
            listener?.let { try { nsd.stopServiceDiscovery(it) } catch (e: Exception) { } }
            listener = null
            try { lock?.release() } catch (e: Exception) { }
            lock = null
        }
    }

    // ── buscar recorriendo la red (por si el router no deja pasar el mDNS) ──────
    /**
     * Pregunta «hola» al puerto de Mochi Hija en cada dirección del Wi‑Fi (la /24 del celular).
     * Solo contesta una tele que está esperando a un celular. Tarda unos segundos.
     */
    fun sweep(ctx: Context, port: Int = 8767, onFound: (Tele) -> Unit) {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = homeNetwork(ctx)
        val mine = cm.getLinkProperties(net)?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address && privateIp(it) }
            ?: throw Exception("No encuentro la dirección del celular en el Wi‑Fi")
        val b = mine.address
        val pool = java.util.concurrent.Executors.newFixedThreadPool(48)
        try {
            for (last in 1..254) {
                if (last == (b[3].toInt() and 0xff)) continue
                val ip = "${b[0].toInt() and 0xff}.${b[1].toInt() and 0xff}.${b[2].toInt() and 0xff}.$last"
                pool.execute {
                    try {
                        val c = net.openConnection(URL("http://$ip:$port/pair/hola")) as HttpURLConnection
                        c.connectTimeout = 400; c.readTimeout = 2500
                        c.requestMethod = "POST"; c.doOutput = true
                        c.setRequestProperty("Content-Type", "application/json")
                        c.outputStream.use { it.write("{}".toByteArray()) }
                        if (c.responseCode == 200) {
                            val j = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
                            val mode = j.optString("mode")
                            if (mode == "recibir" || mode == "entregar") onFound(Tele("$ip:$port", mode, j.optString("device")))
                        }
                        c.disconnect()
                    } catch (e: Exception) { }
                }
            }
        } finally {
            pool.shutdown()
            pool.awaitTermination(12, java.util.concurrent.TimeUnit.SECONDS)
        }
    }

    /** La red activa, solo si es el Wi‑Fi (o cable) de casa; si no, error. */
    fun homeNetwork(ctx: Context): android.net.Network {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = cm.activeNetwork ?: throw Exception("Conéctate al Wi‑Fi de casa")
        val caps = cm.getNetworkCapabilities(net)
        if (caps == null || !(caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)))
            throw Exception("Conéctate al Wi‑Fi de casa")
        return net
    }

    /** Solo 10/8, 172.16/12, 192.168/16 o de enlace local. */
    fun privateIp(a: InetAddress) = (a.isSiteLocalAddress || a.isLinkLocalAddress) && !a.isLoopbackAddress

    /** «192.168.1.9» o «192.168.1.9:8767» → dirección validada (solo IPs privadas). */
    fun parseAddress(s: String): String {
        val m = Regex("^(\\d{1,3}(?:\\.\\d{1,3}){3})(?::(\\d{2,5}))?$").matchEntire(s.trim()) ?: throw Exception("Escribe la IP que muestra la tele (por ejemplo 192.168.1.9)")
        val ip = InetAddress.getByName(m.groupValues[1])
        if (!privateIp(ip)) throw Exception("Solo se puede vincular con una tele de la red de casa")
        return m.groupValues[1] + ":" + (m.groupValues[2].ifEmpty { "8767" })
    }

    // ── HTTP con la tele ─────────────────────────────────────────────────────
    private fun post(addr: String, step: String, body: JSONObject): JSONObject {
        parseAddress(addr)   // nunca mandar nada fuera de la red de casa
        val c = URL("http://$addr/pair/$step").openConnection() as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 30_000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        c.disconnect()
        val j = try { JSONObject(text) } catch (e: Exception) { JSONObject() }
        if (code >= 400) throw Exception(j.optString("error", "La tele respondió $code"))
        return j
    }

    fun hello(addr: String): JSONObject = post(addr, "hola", JSONObject())

    /** Una vinculación a medias: el número ya está en las dos pantallas y falta que digan que sí. */
    class Pareo internal constructor(val address: String, val name: String, internal val id: String, internal val mode: String,
                                     internal val version: String, internal val llama: Vinculo.Llama, internal val acuerdo: Vinculo.Acuerdo) {
        val numero: String get() = acuerdo.numero
        /** La tele ya tenía claves: se las pasa a este celular. */
        val trae: Boolean get() = mode == "entregar"
    }

    /** Hasta mostrar el número. Todavía no se manda ninguna clave. */
    fun empezar(ctx: Context, address: String): Pareo {
        homeNetwork(ctx)
        val addr = parseAddress(address)
        if (hello(addr).optInt("v") != 2) throw Exception("Esa tele tiene una Mochi Hija antigua. Actualízala y prueba de nuevo")
        val yo = (android.provider.Settings.Global.getString(ctx.contentResolver, "device_name") ?: "").ifBlank { android.os.Build.MODEL }
            .replace(Regex("\\p{Cntrl}"), "").trim().take(40)
        val ll = Vinculo.Llama(yo)
        val r = post(addr, "uno", JSONObject().put("sid", ll.sid).put("c", ll.compromiso).put("nombre", ll.nombre))
        val info = r.getString("info")
        val ac = ll.acordar(r.getString("pub"), r.getString("n"), info)
        post(addr, "dos", JSONObject().put("sid", ll.sid).put("n", ll.nonce()).put("pub", ll.publica()))
        val j = JSONObject(info)   // va dentro del número: si alguien lo cambia, los números no coinciden
        val mode = j.getString("mode")
        if (mode != "recibir" && mode != "entregar") throw Exception("Respuesta inválida de la tele")
        return Pareo(addr, j.optString("device").replace(Regex("\\p{Cntrl}"), "").trim().take(40).ifEmpty { "Tele" }, j.optString("id"), mode, j.optString("version"), ll, ac)
    }

    /** Cómo terminó: [name] de la tele y su lugar en la lista. */
    data class Hecho(val name: String, val slot: String)

    /**
     * La persona dijo «Sí» aquí. Espera el «Sí» de la tele y recién entonces pasan las claves, cifradas con lo acordado.
     * Una tele sin claves recibe las suyas (nuevas, distintas de las de otras teles); una que ya tenía se las pasa a este celular.
     */
    fun terminar(t: Transport, q: Pareo, espera: () -> Unit): Hecho {
        val conocida = t.devices().firstOrNull { q.id.isNotEmpty() && it.hid == q.id }?.slot
        val vacia = t.on(Transport.MAIN) { t.pref("key").length < 32 }
        val claves = when {
            q.trae -> null
            conocida != null && t.on(conocida) { t.pref("key").length >= 32 } -> t.on(conocida) { bundleForNewTv(t) }   // la misma tele, reinstalada
            else -> bundleForExtraTv(t)
        }
        val msg = q.acuerdo.sellar(true, (if (claves == null) JSONObject().put("pedir", true) else JSONObject().put("claves", claves)).toString())
        val hasta = System.currentTimeMillis() + 85_000
        var r: JSONObject? = null
        while (r == null) {
            if (System.currentTimeMillis() > hasta) throw Exception("Se acabó el tiempo. Falta decir que sí en la tele")
            val x = try { post(q.address, "fin", JSONObject().put("sid", q.llama.sid).put("m", msg)) }
                catch (e: java.io.IOException) { null }   // un corte del Wi‑Fi: la tele repite la misma respuesta
            if (x != null && x.has("m")) r = JSONObject(q.acuerdo.abrir(false, x.getString("m")))
            else { if (x != null) espera(); Thread.sleep(1000) }
        }
        val fin: JSONObject = r
        val suyas = claves ?: fin.getJSONObject("claves")
        val clave = suyas.optString("mailbox_key")
        if (clave.length < 32) throw Exception("La tele no tiene clave")
        val slot = conocida
            ?: t.devices().firstOrNull { d -> t.on(d.slot) { t.pref("key") == clave } }?.slot
            ?: if (vacia) Transport.MAIN else t.addDevice(q.name)
        t.on(slot) {
            if (!t.setPref("key", clave)) throw Exception("No pude guardar la clave cifrada en este celular")
            t.setChannel(suyas.optLong("mailbox_channel", 0))
            t.setPref("tele_bundle", suyas.toString())
            if (t.pref("twitch_id").isEmpty() && suyas.optString("twitch_client_id").isNotEmpty()) t.configureTwitch(suyas.getString("twitch_client_id"), suyas.optString("twitch_client_secret"))
            runCatching { t.setLan(parseAddress(fin.optString("address").ifEmpty { q.address })) }.onFailure { t.setLan(q.address) }
            t.noteProto(fin.optInt("proto"), true)
        }
        t.noteDevice(slot, q.id, q.name)
        return Hecho(t.deviceName(slot), slot)
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    // ── claves de la tele guardadas en el teléfono ───────────────────────────
    private val TELE_TEXT = arrayOf("telegram_token", "mailbox_key", "twitch_client_id", "twitch_client_secret", "eventsub_refresh_token",
        "kick_client_id", "kick_client_secret")
    private val TELE_NUM = arrayOf("mailbox_channel", "owner_chat")

    fun teleBundle(t: Transport): JSONObject = try { JSONObject(t.pref("tele_bundle").ifEmpty { "{}" }) } catch (e: Exception) { JSONObject() }

    /** Lo que se le manda a una tele nueva: la copia guardada, completada con lo que tiene el teléfono. */
    fun bundleForNewTv(t: Transport): JSONObject {
        val b = teleBundle(t)
        val out = JSONObject()
        TELE_TEXT.forEach { if (b.optString(it).isNotEmpty()) out.put(it, b.getString(it)) }
        TELE_NUM.forEach { if (b.optLong(it, 0) != 0L) out.put(it, b.getLong(it)) }
        if (t.pref("key").length >= 32) out.put("mailbox_key", t.pref("key"))     // la clave vigente es la del teléfono
        if (!out.has("mailbox_channel") && t.channel() != 0L) out.put("mailbox_channel", t.channel())
        if (!out.has("twitch_client_id") && t.pref("twitch_id").isNotEmpty()) out.put("twitch_client_id", t.pref("twitch_id")).put("twitch_client_secret", t.pref("twitch_secret"))
        return out
    }

    /**
     * Claves para una tele nueva: una clave del buzón propia (así ninguna orden de una tele sirve para la otra). Lo demás
     * (canal, tu chat, Twitch, Kick) se copia de la tele principal, si hay.
     */
    fun bundleForExtraTv(t: Transport): JSONObject {
        val main = t.on(Transport.MAIN) { bundleForNewTv(t) }
        val out = JSONObject()
        TELE_NUM.forEach { if (main.optLong(it, 0) != 0L) out.put(it, main.getLong(it)) }
        TELE_TEXT.filter { it != "telegram_token" && it != "mailbox_key" }.forEach { if (main.optString(it).isNotEmpty()) out.put(it, main.getString(it)) }
        out.put("mailbox_key", ByteArray(32).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) })
        return out
    }

    // ── copia cifrada con contraseña (PBKDF2-SHA256 + AES-256-GCM) ───────────
    // 5.1: 600 000 vueltas para las copias nuevas (antes 310 000). Cada copia guarda las suyas («iter»), así que las
    // viejas se siguen abriendo. Al importar se acepta como mucho ITER_MAX: un archivo con un número enorme dejaría
    // el teléfono calculando sin fin.
    private const val ITER = 600_000
    private const val ITER_MIN = 100_000
    private const val ITER_MAX = 2_000_000
    /** 5.1: largo mínimo de la contraseña para copias nuevas (antes 10). */
    const val MIN_PASS = 12
    private val MY_KEYS = arrayOf("token", "key", "twitch_id", "twitch_secret", "tw_user_token", "tw_refresh", "gh_token", "tele_bundle", "adb_key", "adb_devices")

    private fun pbkdf2(pass: CharArray, salt: ByteArray, iter: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pass, salt, iter, 256)).encoded

    fun exportBackup(t: Transport, pass: CharArray): ByteArray {
        if (pass.size < MIN_PASS) throw Exception("La contraseña debe tener al menos $MIN_PASS caracteres")
        val data = JSONObject()
        MY_KEYS.forEach { val v = t.pref(it); if (v.isNotEmpty()) data.put(it, v) }
        if (t.channel() != 0L) data.put("channel", t.channel())
        if (t.lanAddress().isNotEmpty()) data.put("lan", t.lanAddress())
        // las otras teles (Mochi TV 4.5): cada una con su clave, dirección, canal y copia de claves
        val extra = JSONArray()
        t.devices().forEach { d ->
            val o = t.on(d.slot) {
                JSONObject().put("slot", d.slot).put("name", d.name).put("key", t.pref("key")).put("lan", t.lanAddress())
                    .put("channel", t.channel()).put("tele_bundle", t.pref("tele_bundle"))
            }
            if (d.slot != Transport.MAIN) extra.put(o) else data.put("main_name", d.name)
        }
        if (extra.length() > 0) data.put("devices", extra)
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(pbkdf2(pass, salt, ITER), "AES"), GCMParameterSpec(128, iv))
        c.updateAAD("mochi-copia-v1".toByteArray())
        val file = JSONObject().put("app", "mochi-tv").put("v", 1).put("kdf", "PBKDF2-SHA256").put("iter", ITER)
            .put("salt", b64(salt)).put("iv", b64(iv)).put("ct", b64(c.doFinal(data.toString().toByteArray())))
        return file.toString(1).toByteArray()
    }

    fun importBackup(t: Transport, bytes: ByteArray, pass: CharArray): Int {
        val f = try { JSONObject(String(bytes)) } catch (e: Exception) { throw Exception("Ese archivo no es una copia de Mochi TV") }
        if (f.optString("app") != "mochi-tv" || f.optInt("v") != 1) throw Exception("Ese archivo no es una copia de Mochi TV")
        // sin «iter» = copia de antes de guardarlo: 310 000 (lo que se usaba entonces)
        val iter = f.optInt("iter", 310_000)
        if (iter < ITER_MIN || iter > ITER_MAX) throw Exception("Esa copia tiene un formato que no reconozco")
        val data = try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(pbkdf2(pass, unb64(f.getString("salt")), iter), "AES"), GCMParameterSpec(128, unb64(f.getString("iv"))))
            c.updateAAD("mochi-copia-v1".toByteArray())
            JSONObject(String(c.doFinal(unb64(f.getString("ct")))))
        } catch (e: Exception) { throw Exception("Contraseña incorrecta o copia dañada") }
        var n = 0
        MY_KEYS.forEach { if (data.optString(it).isNotEmpty()) { t.setPref(it, data.getString(it)); n++ } }
        t.setChannel(data.optLong("channel", 0))
        data.optString("lan").takeIf { it.isNotEmpty() }?.let { runCatching { t.setLan(parseAddress(it)) } }
        data.optString("main_name").takeIf { it.isNotEmpty() }?.let { t.renameDevice(Transport.MAIN, it) }
        data.optJSONArray("devices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("key").length < 32) continue
                val slot = t.devices().firstOrNull { it.name == o.optString("name") && it.slot != Transport.MAIN }?.slot ?: t.addDevice(o.optString("name"))
                t.on(slot) {
                    t.setPref("key", o.getString("key"))
                    t.setChannel(o.optLong("channel", 0))
                    if (o.optString("tele_bundle").isNotEmpty()) t.setPref("tele_bundle", o.getString("tele_bundle"))
                    o.optString("lan").takeIf { it.isNotEmpty() }?.let { runCatching { t.setLan(parseAddress(it)) } }
                }
                n++
            }
        }
        return n
    }

    // ── nueva clave del buzón ────────────────────────────────────────────────
    /** Genera una clave nueva, se la pasa a la tele cifrada con la actual (solo Wi‑Fi) y la guarda. */
    fun rotateKey(t: Transport) {
        val old = t.pref("key")
        if (old.length < 32) throw Exception("No hay clave para cambiar")
        val nk = ByteArray(32).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val k = MessageDigest.getInstance("SHA-256").digest("mochi-rotar-v1|$old".toByteArray())
        // La Hija descifra con el id del pedido como dato asociado; lanOnly firma con un id nuevo, así que lo
        // fijamos acá y usamos rotateCall para mandar exactamente ese id.
        val id = ByteArray(8).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD("rotar|$id".toByteArray())
        val body = JSONObject().put("iv", b64(iv)).put("ct", b64(c.doFinal(JSONObject().put("new_key", nk).toString().toByteArray())))
        t.lanOnlyWithId("rotate_key", body, id)
        t.setPref("key", nk)
        val b = teleBundle(t)
        if (b.length() > 0) t.setPref("tele_bundle", b.put("mailbox_key", nk).toString())
    }
}
