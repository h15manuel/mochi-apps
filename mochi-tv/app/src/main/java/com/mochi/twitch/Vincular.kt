package com.mochi.twitch

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Base64
import org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant
import org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups
import org.bouncycastle.crypto.agreement.jpake.JPAKERound1Payload
import org.bouncycastle.crypto.agreement.jpake.JPAKERound2Payload
import org.bouncycastle.crypto.agreement.jpake.JPAKERound3Payload
import org.bouncycastle.crypto.digests.SHA256Digest
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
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
 * Vincular con la tele usando el código de 6 dígitos que muestra su pantalla (ver Pairing.java en la Hija).
 * El código es la contraseña de un J-PAKE: con la clave que sale se cifran las claves (AES-256-GCM).
 * Todo por el Wi‑Fi de casa, solo a IPs privadas. Nunca por Telegram ni por internet.
 */
object Vincular {
    const val SERVICE = "_mochihija._tcp."
    private val rnd = SecureRandom()

    /** Tele encontrada en el Wi‑Fi (anunciada solo mientras muestra un código). [name]: nombre del aparato (Hija 2.5+). */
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
     * Solo contesta una tele que está mostrando un código. Tarda unos segundos.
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
        val net = cm.activeNetwork ?: throw Exception("Conectate al Wi‑Fi de casa")
        val caps = cm.getNetworkCapabilities(net)
        if (caps == null || !(caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)))
            throw Exception("Conectate al Wi‑Fi de casa")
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

    /**
     * J-PAKE completo + mensaje final cifrado. [payload] es lo que se manda a la tele;
     * devuelve lo que contesta la tele, ya descifrado.
     */
    fun exchange(addr: String, code: String, payload: JSONObject, progress: (String) -> Unit): JSONObject {
        if (!code.matches(Regex("\\d{6}"))) throw Exception("El código tiene 6 números")
        val sid = ByteArray(16).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val me = JPAKEParticipant("mochi-tv", code.toCharArray(), JPAKEPrimeOrderGroups.NIST_2048, SHA256Digest(), rnd)
        progress("Conectando con la tele…")
        val r1 = post(addr, "r1", JSONObject().put("sid", sid).put("r1", r1To(me.createRound1PayloadToSend())))
        me.validateRound1PayloadReceived(r1From(r1.getJSONObject("r1")))
        progress("Comprobando el código…")
        val r2 = post(addr, "r2", JSONObject().put("sid", sid).put("r2", r2To(me.createRound2PayloadToSend())))
        me.validateRound2PayloadReceived(r2From(r2.getJSONObject("r2")))
        val keying = me.calculateKeyingMaterial()
        val mine = me.createRound3PayloadToSend(keying)
        val r3 = post(addr, "r3", JSONObject().put("sid", sid).put("r3", JSONObject().put("id", mine.participantId).put("mac", mine.macTag.toString(16))))
        val t3 = r3.getJSONObject("r3")
        try { me.validateRound3PayloadReceived(JPAKERound3Payload(t3.getString("id"), BigInteger(t3.getString("mac"), 16)), keying) }
        catch (e: Exception) { throw Exception("La tele no confirmó el código: empieza de nuevo") }
        progress("Pasando las claves…")
        val key = sessionKey(sid, keying)
        val sealed = seal(key, sid, "tv>hija", payload.toString().toByteArray())
        val reply = post(addr, "fin", sealed.put("sid", sid))
        return JSONObject(String(open(key, sid, "hija>tv", reply.getString("iv"), reply.getString("ct"))))
    }

    // ── vincular (lo usan la pantalla y el ADB, el mismo camino) ─────────────
    /** Cómo terminó: [msg] para la pantalla, [name] de la tele y [newSlot] si se agregó OTRA tele. Nunca claves. */
    data class Hecho(val msg: String, val name: String, val newSlot: String? = null)

    /**
     * Vincula con la tele de [address] usando el [code] que muestra su pantalla. Va en un hilo de fondo (red y J-PAKE).
     * give: darle las claves de este celular a una tele nueva («recibir»); si no, traerlas desde la tele («entregar»).
     * add: es OTRA tele (se agrega a la lista con su propio bot y su propia clave del buzón).
     */
    fun pairWith(t: Transport, give: Boolean, address: String, code: String, add: Boolean, addName: String, botToken: String,
                 progress: (String) -> Unit): Hecho {
        val addr = parseAddress(address)
        val hi = hello(addr)
        if (give && hi.optString("mode") != "recibir") throw Exception("Esa tele ya tiene claves. Para pasárselas a este celular usa «Traer las claves desde mi tele».")
        if (!give && hi.optString("mode") != "entregar") throw Exception("En la tele toca «Vincular un celular» para que muestre el código.")
        val device = hi.optString("device").ifEmpty { "la tele" }
        return if (give && add) {
            // OTRA tele: su propio bot y su propia clave del buzón; se agrega a la lista sin tocar las demás
            val bundle = bundleForExtraTv(t, botToken)
            val name = addName.trim().ifEmpty { hi.optString("device").ifEmpty { "Tele " + (t.devices().size + 1) } }
            val r = exchange(addr, code, JSONObject().put("claves", bundle), progress)
            val slot = t.addDevice(name)
            afterGiveExtra(t, slot, bundle, r.optString("address").ifEmpty { addr })
            t.on(slot) { notePaired(t, r.optString("version"), trusted = true) }
            t.renameDevice(slot, name)
            Hecho(if (bundle.optString("telegram_token").isEmpty()) "$name agregada ✦ Funciona por Wi‑Fi. Para usarla fuera de casa le falta su bot."
                  else "$name agregada ✦ Con su propio bot. Agrega ese bot como administrador del canal privado para manejarla fuera de casa.", name, slot)
        } else if (give) {
            val bundle = bundleForNewTv(t)
            if (bundle.optString("mailbox_key").length < 32) throw Exception("Este celular no tiene claves para darle a la tele")
            val r = exchange(addr, code, JSONObject().put("claves", bundle), progress)
            afterGive(t, r.optString("address").ifEmpty { addr })
            notePaired(t, r.optString("version"), trusted = true)
            Hecho(if (bundle.optString("telegram_token").isEmpty()) "Tele vinculada ✦ Funciona por Wi‑Fi. Para que funcione fuera de casa, primero copiá las claves de tu tele actual (le falta el bot de la tele)."
                  else "Tele vinculada ✦ Ya tiene todas sus claves y quedó funcionando.", device)
        } else {
            val r = exchange(addr, code, JSONObject().put("pedir", true), progress)
            afterReceive(t, r.getJSONObject("claves"), r.optString("address").ifEmpty { addr })
            notePaired(t, hi.optString("name"), trusted = false)
            Hecho(if (t.telegramReady()) "Listo ✦ Este celular tiene las claves de la tele."
                  else "Listo ✦ Ya funciona en casa. Para usarlo fuera de casa importa tu copia cifrada (trae el bot de Mochi TV).", device)
        }
    }

    /**
     * 5.1: la vinculación dice qué Mochi Hija es. Desde la 2.26 (protocolo 13) entiende el sobre cifrado: así la primera
     * orden después de vincular ya va cifrada, sin esperar a que un «state» sin cifrar diga el protocolo.
     * trusted: viene del mensaje final cifrado con el código (`version`); el nombre de «hola» no, y solo puede subirlo.
     */
    fun notePaired(t: Transport, version: String, trusted: Boolean) {
        val v = version.removePrefix("Mochi Hija").removePrefix("hija").trim()
        if (v.isNotEmpty() && v[0].isDigit() && Updater.cmp(v, "2.26") >= 0) t.noteProto(Transport.SEAL_PROTO, trusted)
    }

    /**
     * 5.3: vincular por ADB, sin tocar la pantalla del celular (lo llama SetupReceiver, que solo puede mandar el shell).
     * Por ADB entra solo el código de 6 números de la tele: las claves nunca pasan por ahí ni salen en la respuesta.
     * Sin [ip] busca la tele en el Wi‑Fi (mDNS y, si no aparece, recorriendo la red). Devuelve «ok: …» o «error: …».
     */
    fun headless(ctx: Context, code: String, ip: String?, give: Boolean): String {
        // Tope de 50 s en total: el broadcast en segundo plano muere a los 60 s. Antes de cada paso largo revisas lo que queda.
        val deadline = System.currentTimeMillis() + 50_000
        val label = if (give) "dar" else "traer"
        return try {
            if (!code.matches(Regex("\\d{6}"))) throw Exception("El código tiene 6 números")
            homeNetwork(ctx)   // solo con el Wi‑Fi de casa, igual que en la pantalla
            val t = Transport.get(ctx)
            val slot = t.activeSlot()
            val h = t.on(slot) {
                val addr = if (ip.isNullOrBlank()) findTele(ctx, if (give) "recibir" else "entregar", deadline) else parseAddress(ip)
                checkTime(deadline)
                // igual que «Vincular tele nueva»: si ya hay una tele con claves, la nueva se AGREGA (sin bot: solo Wi‑Fi)
                val add = give && t.on(Transport.MAIN) { t.pref("key").length >= 32 }
                pairWith(t, give, addr, code, add, "", "") { }
            }
            try { ctx.startForegroundService(android.content.Intent(ctx, EscuchaService::class.java)) } catch (e: Exception) { }
            Bitacora.i("VINCULAR", "por ADB ($label): vinculada " + h.name)   // solo el resultado, nunca claves
            "ok: vinculada " + h.name
        } catch (e: Exception) {
            // si la respuesta de la tele no es JSON válido, no repites nada de lo que mandó
            val why = if (e is org.json.JSONException) "respuesta inválida de la tele" else (e.message ?: "No se pudo vincular").take(160)
            Bitacora.w("VINCULAR", "por ADB ($label) falló: $why")
            "error: $why"
        }
    }

    /** Si quedan menos de 5 s del tope de [headless], corta con un error claro. */
    private fun checkTime(deadline: Long) {
        if (deadline - System.currentTimeMillis() < 5000) throw Exception("se acabó el tiempo, prueba otra vez con vincular_ip")
    }

    /** Busca UNA tele que muestre código en [mode]. Si hay más de una, no adivina: pide la IP. */
    private fun findTele(ctx: Context, mode: String, deadline: Long): String {
        checkTime(deadline)
        val found = java.util.concurrent.ConcurrentHashMap<String, Tele>()
        val f = Finder(ctx) { tele -> if (tele.mode == mode) found[tele.address] = tele }
        f.start()
        try {
            val until = System.currentTimeMillis() + 8000
            while (found.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(250)
            Thread.sleep(if (found.isEmpty()) 0 else 1000)   // un ratito más, por si hay otra
        } finally { f.stop() }
        if (found.isEmpty()) { checkTime(deadline); sweep(ctx) { tele -> if (tele.mode == mode) found[tele.address] = tele } }
        return when (found.size) {
            0 -> throw Exception(if (mode == "recibir") "no encontré una tele nueva mostrando código (pásame vincular_ip)" else "no encontré la tele mostrando código (en la tele toca «Vincular un celular» o pásame vincular_ip)")
            1 -> found.keys.first()
            else -> throw Exception("hay más de una tele mostrando código: pásame vincular_ip")
        }
    }

    private fun sessionKey(sid: String, keying: BigInteger): ByteArray {
        val d = MessageDigest.getInstance("SHA-256")
        d.update("mochi-vincular-v1|$sid|".toByteArray())
        d.update(keying.toByteArray())
        return d.digest()
    }

    private fun seal(key: ByteArray, sid: String, dir: String, plain: ByteArray): JSONObject {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD("$sid|$dir".toByteArray())
        return JSONObject().put("iv", b64(iv)).put("ct", b64(c.doFinal(plain)))
    }

    private fun open(key: ByteArray, sid: String, dir: String, iv: String, ct: String): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, unb64(iv)))
        c.updateAAD("$sid|$dir".toByteArray())
        return c.doFinal(unb64(ct))
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private fun hx(b: BigInteger) = b.toString(16)
    private fun zkp(p: Array<BigInteger>) = JSONArray().apply { p.forEach { put(hx(it)) } }
    private fun zkp(a: JSONArray): Array<BigInteger> {
        if (a.length() != 2) throw Exception("Respuesta inválida de la tele")
        return arrayOf(BigInteger(a.getString(0), 16), BigInteger(a.getString(1), 16))
    }
    private fun r1To(p: JPAKERound1Payload) = JSONObject().put("id", p.participantId).put("gx1", hx(p.gx1)).put("gx2", hx(p.gx2))
        .put("zkp1", zkp(p.knowledgeProofForX1)).put("zkp2", zkp(p.knowledgeProofForX2))
    private fun r1From(o: JSONObject) = JPAKERound1Payload(o.getString("id"), BigInteger(o.getString("gx1"), 16), BigInteger(o.getString("gx2"), 16),
        zkp(o.getJSONArray("zkp1")), zkp(o.getJSONArray("zkp2")))
    private fun r2To(p: JPAKERound2Payload) = JSONObject().put("id", p.participantId).put("a", hx(p.a)).put("zkp", zkp(p.knowledgeProofForX2s))
    private fun r2From(o: JSONObject) = JPAKERound2Payload(o.getString("id"), BigInteger(o.getString("a"), 16), zkp(o.getJSONArray("zkp")))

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
     * Claves para una tele MÁS (la segunda, la de la pieza…): su propio bot y una clave del buzón NUEVA (así ninguna
     * orden de una tele sirve para la otra). Lo demás (canal, tu chat, Twitch, Kick) se copia de la tele principal.
     */
    fun bundleForExtraTv(t: Transport, botToken: String): JSONObject {
        val main = t.on(Transport.MAIN) { bundleForNewTv(t) }
        val out = JSONObject()
        TELE_NUM.forEach { if (main.optLong(it, 0) != 0L) out.put(it, main.getLong(it)) }
        TELE_TEXT.filter { it != "telegram_token" && it != "mailbox_key" }.forEach { if (main.optString(it).isNotEmpty()) out.put(it, main.getString(it)) }
        out.put("mailbox_key", ByteArray(32).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) })
        val tok = botToken.trim()
        if (tok.isNotEmpty()) {
            if (!tok.matches(Regex("\\d{5,15}:[A-Za-z0-9_-]{30,60}"))) throw Exception("Ese token de bot no parece válido (es como 123456:ABC…)")
            if (tok == main.optString("telegram_token")) throw Exception("Ese es el bot de la otra tele: cada tele necesita su propio bot")
            out.put("telegram_token", tok)
        }
        return out
    }

    /** La tele agregada recibió sus claves: guardarlas en su lugar (slot) del teléfono. */
    fun afterGiveExtra(t: Transport, slot: String, bundle: JSONObject, address: String?) {
        t.on(slot) {
            t.setPref("key", bundle.getString("mailbox_key"))
            t.setChannel(bundle.optLong("mailbox_channel", 0))
            t.setPref("tele_bundle", bundle.toString())
            afterGive(t, address)
        }
    }

    /** Una tele nueva recibió las claves: guardar su dirección. */
    fun afterGive(t: Transport, address: String?) { address?.let { runCatching { t.setLan(parseAddress(it)) } } }

    /** Un celular nuevo recibió las claves de la tele: dejar la app lista en casa y guardar la copia para futuras teles. */
    fun afterReceive(t: Transport, k: JSONObject, address: String?) {
        if (k.optString("mailbox_key").length < 32) throw Exception("La tele no tiene clave del buzón")
        t.setPref("key", k.getString("mailbox_key"))
        t.setChannel(k.optLong("mailbox_channel", 0))
        if (t.pref("twitch_id").isEmpty() && k.optString("twitch_client_id").isNotEmpty()) t.configureTwitch(k.getString("twitch_client_id"), k.optString("twitch_client_secret"))
        t.setPref("tele_bundle", k.toString())
        afterGive(t, address)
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
