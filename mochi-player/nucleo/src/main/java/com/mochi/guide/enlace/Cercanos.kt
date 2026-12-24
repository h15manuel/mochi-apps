package com.mochi.guide.enlace

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import com.mochi.guide.domain.intentar
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** Otro aparato con Mochi Play abierto en tu misma red. [nombre] solo viene mientras tiene abierto «Añadir un dispositivo». */
data class Cercano(val id: String, val host: String, val puerto: Int, val nombre: String?, val tele: Boolean)

/**
 * Anunciarse y encontrar a los demás por el Wi-Fi (el mismo sistema que usan las impresoras). Se anuncia un número al azar;
 * el nombre del aparato, solo mientras lo estás vinculando. Todo corre en el hilo principal, que es donde avisa Android.
 */
internal class Cercanos(context: Context, private val yo: () -> String, private val visto: (Cercano) -> Unit, private val seFue: (String) -> Unit) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val hilo = Handler(Looper.getMainLooper())
    private var anuncio: NsdManager.RegistrationListener? = null
    private var busqueda: NsdManager.DiscoveryListener? = null
    private val porMirar = ArrayDeque<NsdServiceInfo>()
    private var mirando = false

    fun anunciar(puerto: Int, nombre: String?, tele: Boolean) = hilo.post {
        dejarDeAnunciar()
        val info = NsdServiceInfo().apply {
            serviceName = "mochi-${yo()}"; serviceType = TIPO; port = puerto
            setAttribute("id", yo()); setAttribute("t", if (tele) "1" else "0")
            if (nombre != null) setAttribute("n", recortar(nombre))
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) { if (anuncio === this) anuncio = null }
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
        }
        anuncio = l
        intentar { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { anuncio = null }
    }

    /** Un dato del anuncio no puede pasar de 255 bytes. */
    private fun recortar(s: String): String { var r = s.take(40); while (r.toByteArray().size > 120) r = r.dropLast(1); return r }

    private fun dejarDeAnunciar() { anuncio?.let { l -> anuncio = null; intentar { nsd.unregisterService(l) } } }

    fun buscar() = hilo.post {
        if (busqueda != null) return@post
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { if (busqueda === this) busqueda = null }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onServiceFound(i: NsdServiceInfo) { hilo.post { if (busqueda != null) { porMirar.addLast(i); mirar() } } }
            override fun onServiceLost(i: NsdServiceInfo) { idDe(i)?.let(seFue) }
        }
        busqueda = l
        intentar { nsd.discoverServices(TIPO, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { busqueda = null }
    }

    private fun idDe(i: NsdServiceInfo): String? = i.serviceName?.removePrefix("mochi-")?.take(16)?.takeIf(Saludo::idValido)

    /** Android pide la dirección de a uno: si se piden dos a la vez, falla. */
    @Suppress("DEPRECATION")
    private fun mirar() {
        if (mirando) return
        val i = porMirar.removeFirstOrNull() ?: return
        if (idDe(i) == yo()) { mirar(); return }
        mirando = true
        fun listo() { hilo.post { mirando = false; mirar() } }
        intentar {
            nsd.resolveService(i, object : NsdManager.ResolveListener {
                override fun onResolveFailed(x: NsdServiceInfo, e: Int) = listo()
                override fun onServiceResolved(x: NsdServiceInfo) {
                    val host = (x.host as? Inet4Address)?.takeIf(::deLaCasa)?.hostAddress
                    val dato = { k: String -> x.attributes[k]?.let { String(it) } }
                    val id = dato("id")?.takeIf(Saludo::idValido) ?: idDe(x)
                    if (host != null && id != null && id != yo() && x.port in 1..65535) visto(Cercano(id, host, x.port, dato("n")?.let(::limpio), dato("t") == "1"))
                    listo()
                }
            })
        }.onFailure { listo() }
    }

    fun parar() = hilo.post {
        dejarDeAnunciar()
        busqueda?.let { l -> busqueda = null; intentar { nsd.stopServiceDiscovery(l) } }
        porMirar.clear()
    }

    /** Vuelve a buscar desde cero (alguien que ya estaba no avisa de nuevo). */
    fun buscarDeNuevo() { hilo.post { busqueda?.let { l -> busqueda = null; intentar { nsd.stopServiceDiscovery(l) } } }; hilo.postDelayed({ buscar() }, 300) }

    companion object {
        private const val TIPO = "_mochiplay._tcp."

        /** Un nombre que llega de la red: sin saltos ni caracteres raros. */
        fun limpio(s: String): String = s.filter { !it.isISOControl() && it.category != CharCategory.FORMAT }.trim().take(40).ifEmpty { "Otro aparato" }

        /** Solo direcciones de una red de casa: nunca se conversa con internet. */
        fun deLaCasa(a: InetAddress): Boolean = a is Inet4Address && (a.isSiteLocalAddress || a.isLinkLocalAddress)

        /** La dirección de este aparato en el Wi-Fi, para escribirla en el otro. null = sin red. */
        fun miDireccion(): String? = intentar {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .sortedBy { val n = it.name; if (n.startsWith("wlan")) 0 else if (n.startsWith("eth")) 1 else if (n.startsWith("rmnet") || n.startsWith("ccmni")) 9 else 2 }
                .filterNot { it.name.startsWith("rmnet") || it.name.startsWith("ccmni") }
                .firstNotNullOfOrNull { i -> i.inetAddresses.toList().firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress }
        }.getOrNull()

        /** «192.168.0.15» o «192.168.0.15:47811». null si no es una dirección de la casa. */
        fun direccion(texto: String, puerto: Int): Pair<String, Int>? {
            val m = Regex("""\s*(\d{1,3})[.,](\d{1,3})[.,](\d{1,3})[.,](\d{1,3})(?::(\d{1,5}))?\s*""").matchEntire(texto) ?: return null
            val n = m.groupValues.drop(1).take(4).map { it.toInt() }
            if (n.any { it > 255 }) return null
            val a = InetAddress.getByAddress(ByteArray(4) { n[it].toByte() })
            val p = m.groupValues[5].let { if (it.isEmpty()) puerto else it.toInt() }
            return if (deLaCasa(a) && p in 1..65535) n.joinToString(".") to p else null
        }
    }
}
