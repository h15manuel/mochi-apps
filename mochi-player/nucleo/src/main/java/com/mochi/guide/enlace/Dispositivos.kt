package com.mochi.guide.enlace

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mochi.guide.data.AppGraph
import com.mochi.guide.data.Biblioteca
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Store
import com.mochi.guide.data.Sync
import com.mochi.guide.domain.Sincronia
import com.mochi.guide.domain.intentar
import com.mochi.guide.net.Secrets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** «Seguir viendo» es del reproductor: por aquí se lee y se le entrega lo que llegó de otro aparato. */
interface Recientes {
    fun leer(): List<Sincronia.Reciente>
    /** De lo que llegó, lo que de verdad cambia algo aquí (lo que ya no cabe en el historial no cuenta). */
    fun sirven(cambios: List<Sincronia.Reciente>): List<Sincronia.Reciente>
    fun poner(cambios: List<Sincronia.Reciente>)
    /** Un aparato tuyo pidió buscar esto aquí: se abre Explorar con lo escrito. */
    fun buscar(texto: String)
}

/** Uno de tus aparatos ya vinculados. [ultima]: la última vez que quedaron iguales (0 = nunca). */
data class Vinculado(val id: String, val nombre: String, val tele: Boolean, val host: String?, val puerto: Int, val ultima: Long, val estado: Estado = Estado.LEJOS) {
    enum class Estado(val texto: String) {
        AL_DIA("Al día"), SINCRONIZANDO("Sincronizando…"), TRAYENDO("Trayendo tus series…"), LEJOS("No está a la vista"),
        NO_TE_CONOCE("Ya no te reconoce: vuelve a vincularlo"), RELOJ("La hora de los dos no coincide: revísala en Ajustes de Android"),
        VERSION("Actualiza Mochi Play en los dos"), FALLO("No se pudo terminar: se intentará de nuevo"),
    }
}

/** Vinculando con alguien: los dos muestran [numero] y los dos tienen que decir que es el mismo. */
data class Vinculo(val numero: String, val nombre: String, val tele: Boolean, val yaDijeSi: Boolean = false)

/**
 * Tus aparatos, sincronizados por el Wi-Fi de la casa: sin cuentas, sin servidores y sin que nada salga de tu red.
 * Mientras la app está abierta se anuncia y contesta; con la app cerrada, cada cierto rato busca si hay otro abierto.
 * Qué gana cuando dos cambiaron lo mismo lo decide [Sincronia]; quien escribe es [Biblioteca].
 */
class Dispositivos internal constructor(private val context: Context, private val store: Store, private val biblioteca: Biblioteca, private val sync: Sync, private val claves: Secrets) {
    var nombre by mutableStateOf(""); private set
    var activa by mutableStateOf(true); private set
    var fondo by mutableStateOf(true); private set
    var vinculados by mutableStateOf(emptyList<Vinculado>()); private set
    /** Está abierto «Añadir un dispositivo»: los demás lo ven y pueden pedir vincularse. */
    var anadiendo by mutableStateOf(false); private set
    var cercanos by mutableStateOf(emptyList<Cercano>()); private set
    var vinculo by mutableStateOf<Vinculo?>(null); private set
    /** Lo que hay que contarle a la persona en «Añadir un dispositivo» (null = nada). */
    var aviso by mutableStateOf<String?>(null); private set
    /** Se acaba de vincular con este nombre. */
    var recien by mutableStateOf<String?>(null); private set
    var direccion by mutableStateOf<String?>(null); private set

    @Volatile var recientes: Recientes? = null
    val tele: Boolean = context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val turno = Mutex()          // encender, apagar y cargar: de a uno
    private val aplicando = Mutex()      // lo que llega se une de a uno
    private var yo = ""
    private var cargado = false
    @Volatile private var servidor: ServerSocket? = null
    private var apagado: Job? = null
    private var latido: Job? = null
    @Volatile private var aLaVista = false
    private val abiertas = AtomicInteger()
    private val intentosVincular = AtomicInteger()
    private val enCurso = ConcurrentHashMap.newKeySet<String>()
    private val fallaron = ConcurrentHashMap<String, Long>()   // series que no se pudieron traer y cuándo
    @Volatile private var respuesta: CompletableDeferred<Boolean>? = null
    private val cerca = Cercanos(context, { yo }, ::aparecio) { id -> cercanos = cercanos.filter { it.id != id } }

    init { biblioteca.alCambiar { cambio(3_000) } }

    // ───────────── Guardar y leer (las claves, cifradas en Secrets; lo demás, en las notas de la base) ─────────────

    private suspend fun cargar() {
        if (cargado) return
        yo = biblioteca.nota("sync_yo")?.takeIf(Saludo::idValido) ?: Saludo.idNuevo().also { biblioteca.ponerNota("sync_yo", it) }
        nombre = biblioteca.nota("sync_nombre") ?: nombreDeFabrica()
        activa = biblioteca.nota("sync_activa") != "no"
        fondo = biblioteca.nota("sync_fondo") != "no"
        vinculados = biblioteca.notas(PAR).mapNotNull { (k, v) ->
            intentar {
                val j = JSONObject(v); val id = k.removePrefix(PAR)
                Vinculado(id, j.getString("nombre"), j.getBoolean("tele"), j.optString("host").ifEmpty { null }, j.optInt("puerto", PUERTO), j.optLong("ultima"))
            }.getOrNull()
        }.sortedBy { it.nombre }
        cargado = true
    }

    private fun nombreDeFabrica(): String =
        (intentar { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "Mi aparato").let(Cercanos::limpio)

    private suspend fun guardar(v: Vinculado) {
        synchronized(this) { vinculados = (vinculados.filter { it.id != v.id } + v).sortedBy { it.nombre } }
        biblioteca.ponerNota(PAR + v.id, JSONObject().put("nombre", v.nombre).put("tele", v.tele).put("host", v.host ?: "").put("puerto", v.puerto).put("ultima", v.ultima).toString())
    }

    private fun estado(id: String, e: Vinculado.Estado) = synchronized(this) { vinculados = vinculados.map { if (it.id == id) it.copy(estado = e) else it } }
    private fun buscarPar(id: String) = vinculados.firstOrNull { it.id == id }
    private fun claveDe(id: String): ByteArray? = if (buscarPar(id) == null) null else claves.get(CLAVE + id)?.let { Base64.decode(it, Base64.NO_WRAP) }?.takeIf { it.size == 32 }

    // ───────────── Encender y apagar ─────────────

    /** La app se ve (o dejó de verse). Se apaga un rato después, para no cortar al pasar de una pantalla a otra. */
    internal fun aLaVista(si: Boolean) {
        aLaVista = si
        alcance.launch {
            turno.withLock {
                apagado?.cancel(); apagado = null
                if (si) { cargar(); revisar() } else apagado = alcance.launch { delay(20_000); turno.withLock { if (!aLaVista) apagar() } }
            }
        }
    }

    /** Deja prendido solo lo que hace falta: sin aparatos vinculados y sin estar vinculando, nada escucha en la red. */
    private suspend fun revisar() {
        if (aLaVista && (anadiendo || activa && vinculados.isNotEmpty())) encender() else apagar()
        programarFondo()
    }

    private fun encender() {
        if (servidor == null) {
            val s = intentar { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PUERTO)) } }.getOrNull() ?: intentar { ServerSocket(0) }.getOrNull() ?: return
            servidor = s
            alcance.launch { atender(s) }
            latido = alcance.launch {
                while (isActive) { if (activa) vinculados.forEach { p -> launch { sincronizar(p.id) } }; delay(5 * 60_000L) }
            }
        }
        cerca.anunciar(servidor!!.localPort, if (anadiendo) nombre else null, tele)
        cerca.buscar()
        direccion = Cercanos.miDireccion()?.let { if (servidor!!.localPort == PUERTO) it else "$it:${servidor!!.localPort}" }
    }

    private fun apagar() {
        latido?.cancel(); latido = null
        servidor?.let { servidor = null; intentar { it.close() } }
        cerca.parar()
        cercanos = emptyList()
    }

    private fun aparecio(c: Cercano) {
        cercanos = cercanos.filter { it.id != c.id } + c
        val p = buscarPar(c.id) ?: return
        if (!activa) return
        alcance.launch { if (p.host != c.host || p.puerto != c.puerto) guardar(p.copy(host = c.host, puerto = c.puerto)); sincronizar(c.id) }
    }

    private var pendiente: Job? = null
    private var pendienteEn = 0L

    /** Cambiaste algo: se manda en un momento. Mientras ves un video cambia a cada rato: eso espera más ([espera]). */
    @Synchronized fun cambio(espera: Long) {
        if (!aLaVista || !activa || vinculados.isEmpty()) return
        val en = System.currentTimeMillis() + espera
        if (pendiente?.isActive == true && pendienteEn <= en && espera > 5_000) return
        pendiente?.cancel(); pendienteEn = en
        pendiente = alcance.launch { delay(espera); vinculados.forEach { p -> launch { sincronizar(p.id) } } }
    }

    // ───────────── Lo que se maneja en Ajustes › Dispositivos ─────────────

    fun ponerActiva(si: Boolean) = cambiar { activa = si; biblioteca.ponerNota("sync_activa", if (si) null else "no"); if (!si) vinculados.forEach { estado(it.id, Vinculado.Estado.LEJOS) } }
    fun ponerFondo(si: Boolean) = cambiar { fondo = si; biblioteca.ponerNota("sync_fondo", if (si) null else "no") }
    fun ponerNombre(n: String) = cambiar { nombre = Cercanos.limpio(n); biblioteca.ponerNota("sync_nombre", nombre) }
    private fun cambiar(que: suspend () -> Unit) { alcance.launch { turno.withLock { cargar(); que(); revisar() } } }

    fun abrirAnadir() { aviso = null; recien = null; intentosVincular.set(0); cambiar { anadiendo = true; cerca.buscarDeNuevo() } }
    fun cerrarAnadir() { responder(false); vinculo = null; aviso = null; cambiar { anadiendo = false } }

    fun renombrar(id: String, n: String) { alcance.launch { buscarPar(id)?.let { guardar(it.copy(nombre = Cercanos.limpio(n))) } } }

    /** Los dos dejan de sincronizarse. Tu biblioteca queda como está en cada uno. */
    fun desvincular(id: String) {
        alcance.launch {
            val p = buscarPar(id) ?: return@launch
            intentar { conversar(p) { canal -> canal.mandar(JSONObject().put("chao", true).toString().toByteArray()) } }
            olvidar(id)
        }
    }

    private suspend fun olvidar(id: String) = turno.withLock {
        claves.put(CLAVE + id, null)
        biblioteca.ponerNota(PAR + id, null)
        synchronized(this) { vinculados = vinculados.filter { it.id != id } }
        revisar()
    }

    fun sincronizarAhora(id: String) { alcance.launch { sincronizar(id); if (buscarPar(id)?.estado == Vinculado.Estado.LEJOS) cerca.buscarDeNuevo() } }

    /** ¿Es el mismo número? Lo contesta la persona, nunca la app ni la IA. */
    fun responder(si: Boolean) { if (si) vinculo = vinculo?.copy(yaDijeSi = true); respuesta?.complete(si) }

    // ───────────── Vincular ─────────────

    fun vincular(host: String, puerto: Int) {
        if (vinculo != null) return
        aviso = "Conectando…"
        alcance.launch {
            intentar {
                conectar(host, puerto).use { s ->
                    val (id, a) = Saludo.vincular(s.getInputStream(), s.getOutputStream(), yo)
                    aviso = null
                    acordar(s, id, a, host, puerto)
                }
            }.onFailure {
                aviso = when {
                    it is Rechazo && it.motivo == Saludo.NO_LISTO -> "Abre también «Añadir un dispositivo» en el otro aparato"
                    it is Rechazo -> "El otro aparato está ocupado: espera un momento"
                    else -> "No pude conectarme. Los dos tienen que estar en el mismo Wi-Fi y con Mochi Play abierto"
                }
            }
        }
    }

    /** Lo escrito a mano: «192.168.0.15». false = no es una dirección de tu casa. */
    fun vincularPorDireccion(texto: String): Boolean {
        val (h, p) = Cercanos.direccion(texto, PUERTO) ?: return false
        vincular(h, p); return true
    }

    private suspend fun acordar(s: Socket, id: String, a: Saludo.Acuerdo, host: String, puerto: Int) {
        val mia = CompletableDeferred<Boolean>()
        synchronized(this) { if (respuesta?.isActive == true) throw Rechazo(Saludo.OCUPADO); respuesta = mia }
        try {
            a.canal.mandar(JSONObject().put("nombre", nombre).put("tele", tele).put("puerto", servidor?.localPort ?: PUERTO).toString().toByteArray())
            val el = JSONObject(String(a.canal.recibir()))
            val suNombre = Cercanos.limpio(el.getString("nombre"))
            vinculo = Vinculo(a.numero, suNombre, el.getBoolean("tele"))
            s.soTimeout = ESPERA_PERSONA.toInt()
            // Se escucha mientras la persona mira el número: si en el otro dijeron que no, se cierra aquí también.
            val suya = alcance.async { intentar { a.canal.recibir()[0].toInt() == 1 }.getOrDefault(false) }
            val vigia = alcance.launch { if (!suya.await()) mia.complete(false) }
            val digoSi = withTimeoutOrNull(ESPERA_PERSONA) { mia.await() } == true
            intentar { a.canal.mandar(byteArrayOf(if (digoSi) 1 else 0)) }
            val listo = digoSi && suya.await()
            vigia.cancel()
            if (!listo) { if (anadiendo) aviso = "No se vinculó: hay que confirmar el número en los dos"; return }
            if (buscarPar(id) == null && vinculados.size >= MAXIMO) { aviso = "Ya tienes $MAXIMO aparatos: quita uno para agregar otro"; return }
            if (!claves.put(CLAVE + id, Base64.encodeToString(a.clave, Base64.NO_WRAP))) { aviso = "Este aparato no pudo guardar la clave: inténtalo de nuevo"; return }
            val suPuerto = if (puerto > 0) puerto else el.optInt("puerto", PUERTO).takeIf { it in 1..65535 } ?: PUERTO
            guardar(Vinculado(id, suNombre, el.getBoolean("tele"), host, suPuerto, 0, Vinculado.Estado.SINCRONIZANDO))
            recien = suNombre
            // El otro termina de guardar la clave al mismo tiempo: un respiro antes de la primera sincronización.
            alcance.launch { turno.withLock { revisar() }; delay(1_500); sincronizar(id) }
        } finally {
            vinculo = null
            synchronized(this) { if (respuesta === mia) respuesta = null }
        }
    }

    // ───────────── Conversar ─────────────

    private fun conectar(host: String, puerto: Int): Socket {
        val a = java.net.InetAddress.getByName(host)
        require(Cercanos.deLaCasa(a)) { "fuera de la casa" }
        return Socket().apply { try { connect(InetSocketAddress(a, puerto), 4_000); soTimeout = 20_000; tcpNoDelay = true } catch (e: Exception) { close(); throw e } }
    }

    private suspend fun <T> conversar(p: Vinculado, que: suspend (Canal) -> T): T {
        val clave = claveDe(p.id) ?: throw NoEsQuienDice()
        return conectar(p.host ?: throw java.net.ConnectException(), p.puerto).use { s -> que(Saludo.llamar(s.getInputStream(), s.getOutputStream(), yo, p.id, clave)) }
    }

    private suspend fun atender(s: ServerSocket) {
        while (true) {
            val c = try { s.accept() } catch (e: java.io.IOException) { return }
            if (!Cercanos.deLaCasa(c.inetAddress) || abiertas.get() >= 6) { intentar { c.close() }; continue }
            abiertas.incrementAndGet()
            alcance.launch { try { intentar { c.use { contestar(it) } } } finally { abiertas.decrementAndGet() } }
        }
    }

    private suspend fun contestar(c: Socket) {
        c.soTimeout = 15_000; c.tcpNoDelay = true
        // Quien se conecta tiene unos segundos para demostrar quién es: después se corta.
        val portero = alcance.launch { delay(15_000); intentar { c.close() } }
        val e = Saludo.contestar(c.getInputStream(), c.getOutputStream(), yo, ::claveDe) {
            if (!anadiendo) Saludo.NO_LISTO
            else if (vinculo != null || respuesta != null) Saludo.OCUPADO
            // Cada intento a medias da una oportunidad de adivinar: con cinco se cierra hasta volver a abrir la pantalla.
            else if (intentosVincular.incrementAndGet() > 5) { aviso = "Demasiados intentos. Cierra esta ventana y ábrela de nuevo"; Saludo.OCUPADO }
            else Saludo.BIEN
        }
        val host = c.inetAddress.hostAddress ?: return
        when (e) {
            is Saludo.Entrada.Nuevo -> { portero.cancel(); acordar(c, e.id, e.acuerdo, host, 0) }
            is Saludo.Entrada.Conocido -> {
                val primero = JSONObject(String(e.canal.recibir()))   // si no tiene la clave, falla aquí
                portero.cancel()
                val p = buscarPar(e.id) ?: return
                if (primero.optBoolean("chao")) { olvidar(e.id); return }
                if (primero.has(BUSCAR)) {
                    val q = textoDeBusqueda(primero.optString(BUSCAR))
                    val si = tele && aLaVista && q != null
                    if (si) recientes?.buscar(q!!)
                    e.canal.mandar(JSONObject().put("ok", si).toString().toByteArray()); return
                }
                if (!activa) return
                if (p.host != host) guardar(p.copy(host = host))
                conEstado(e.id) { intercambiar(e.canal, primero) }
            }
        }
    }

    /** Busca en esa tele lo que se escribió aquí. null = ya está allá; si no, qué decirle a la persona. */
    suspend fun buscarEn(id: String, texto: String): String? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val p = buscarPar(id) ?: return@withContext "Ese aparato ya no está vinculado"
        val q = textoDeBusqueda(texto) ?: return@withContext "Escribe algo para buscar"
        intentar { conversar(p) { c -> c.mandar(JSONObject().put(BUSCAR, q).toString().toByteArray()); JSONObject(String(c.recibir())).optBoolean("ok") } }
            .fold({ if (it) null else "Abre Mochi Play en ${p.nombre} para buscar ahí. Si ya está abierta, actualízala" }, { "${p.nombre} no responde. Abre Mochi Play en la tele (la misma versión en los dos)" })
    }

    /** Llama a ese aparato y quedan iguales. Si no está, no pasa nada: cuando aparezca se hace. */
    private suspend fun sincronizar(id: String): Boolean {
        if (!cargado) turno.withLock { cargar() }
        val p = buscarPar(id) ?: return false
        if (!activa || p.host == null || !enCurso.add(id)) return false
        try { return conEstado(id) { conversar(p) { intercambiar(it, null) } } } finally { enCurso.remove(id) }
    }

    /** Todo menos lo que decide la persona: hace el intercambio, une lo que llegó y cuenta cómo quedó. */
    private suspend fun conEstado(id: String, conversacion: suspend () -> Sincronia.Foto?): Boolean {
        val antes = buscarPar(id)?.estado ?: return false
        if (antes != Vinculado.Estado.TRAYENDO) estado(id, Vinculado.Estado.SINCRONIZANDO)
        val r = intentar { conversacion()?.let { aplicar(id, it) } }
        r.onSuccess { buscarPar(id)?.let { guardar(it.copy(ultima = System.currentTimeMillis(), estado = if (it.estado == Vinculado.Estado.TRAYENDO) it.estado else Vinculado.Estado.AL_DIA)) } }
        r.onFailure { e ->
            estado(id, when {
                e is Rechazo && e.motivo == Saludo.DESCONOCIDO || e is NoEsQuienDice -> Vinculado.Estado.NO_TE_CONOCE
                e is RelojDistinto -> Vinculado.Estado.RELOJ
                e is OtraVersion -> Vinculado.Estado.VERSION
                e is java.net.ConnectException || e is java.net.SocketTimeoutException || e is java.net.NoRouteToHostException || e is java.net.UnknownHostException -> Vinculado.Estado.LEJOS
                else -> Vinculado.Estado.FALLO
            })
            android.util.Log.w("Dispositivos", "sin terminar: ${e.javaClass.simpleName}")
        }
        return r.isSuccess
    }

    private class RelojDistinto : java.io.IOException()
    private class OtraVersion : java.io.IOException()

    private suspend fun fotoLocal(): Sincronia.Foto =
        Sincronia.unir(biblioteca.fotoSync(), Sincronia.Foto(recientes = recientes?.leer().orEmpty().associateBy { it.url }))

    /** [primero]: lo que ya dijo el otro si nos llamó, o null si llamamos nosotros. Devuelve su biblioteca, o null si ya son iguales. */
    private suspend fun intercambiar(canal: Canal, primero: JSONObject?): Sincronia.Foto? {
        val foto = fotoLocal(); val huella = Sincronia.huella(foto)
        fun hola() = canal.mandar(JSONObject().put("formato", FORMATO).put("hora", System.currentTimeMillis()).put("huella", huella).toString().toByteArray())
        val el = if (primero != null) primero.also { hola() } else { hola(); JSONObject(String(canal.recibir())) }
        if (el.optInt("formato") != FORMATO) throw OtraVersion()
        // Gana lo último que cambiaste: con un reloj corrido ganaría el equivocado.
        if (kotlin.math.abs(el.getLong("hora") - System.currentTimeMillis()) > 5 * 60_000L) throw RelojDistinto()
        if (el.getString("huella") == huella) return null
        val suya = if (primero != null) { val x = canal.recibir(Canal.MAX_FOTO); canal.mandar(FotoJson.escribir(foto)); x } else { canal.mandar(FotoJson.escribir(foto)); canal.recibir(Canal.MAX_FOTO) }
        return Sincronia.limpiar(FotoJson.leer(suya), System.currentTimeMillis())
    }

    // ───────────── Unir lo que llegó ─────────────

    private suspend fun aplicar(id: String, suya: Sincronia.Foto) = aplicando.withLock {
        if (!store.loaded) store.refresh()
        val mios = fotoLocal().recientes
        val (cambio, faltan) = biblioteca.aplicarSync(suya)
        val nuevos = Sincronia.unir(Sincronia.Foto(recientes = mios), Sincronia.Foto(recientes = suya.recientes)).recientes.values.filter { it != mios[it.url] }
            .let { recientes?.sirven(it).orEmpty() }
        if (nuevos.isNotEmpty()) recientes?.poner(nuevos)
        val ahora = System.currentTimeMillis()
        val porTraer = faltan.filter { ahora - (fallaron[it.clave] ?: 0L) > 60 * 60_000L }
        if (porTraer.isNotEmpty()) { estado(id, Vinculado.Estado.TRAYENDO); alcance.launch { traer(id, porTraer, suya) } }
        // Lo que llegó de uno les sirve a los demás.
        if (cambio || nuevos.isNotEmpty()) vinculados.filter { it.id != id }.forEach { p -> alcance.launch { sincronizar(p.id) } }
    }

    private val trayendo = Mutex()

    /** Series que el otro tiene y aquí no están en el catálogo: se traen de AniList (o se crean, si eran a mano) y se les pone su seguimiento. */
    private suspend fun traer(id: String, faltan: List<Sincronia.Obra>, suya: Sincronia.Foto) = trayendo.withLock {
        val orden = listOf("WATCHING", "REWATCHING", "PENDING", "PAUSED")
        for (o in faltan.sortedWith(compareBy({ orden.indexOf(it.progreso.estado).let { i -> if (i < 0) 9 else i } }, { -it.progreso.actualizado }))) {
            intentar {
                if (o.anilistId != null) { if (o.anilistId !in store.read { it.anilistIndex() }) sync.importById(o.anilistId) }
                else {
                    val f = store.franchises.firstOrNull { it.title.trim().equals(o.franquicia.trim(), true) }?.id ?: store.write { it.addFranchise(o.franquicia.trim(), "", "") }
                    val ya = store.productions.any { it.franchiseId == f && it.anilistId == null && it.title.trim().equals(o.produccion.trim(), true) }
                    if (!ya) store.write { it.addProduction(f, Kind.parse(o.tipo), o.produccion.trim(), o.total, Relation.ORIGINAL, null) }
                }
                fallaron.remove(o.clave)
            }.onFailure { fallaron[o.clave] = System.currentTimeMillis() }
        }
        aplicando.withLock { biblioteca.aplicarSync(suya.copy(recientes = emptyMap())) }
        estado(id, if (faltan.any { fallaron.containsKey(it.clave) }) Vinculado.Estado.FALLO else Vinculado.Estado.AL_DIA)
    }

    // ───────────── Con la app cerrada ─────────────

    private fun programarFondo() {
        val w = WorkManager.getInstance(context)
        if (activa && fondo && vinculados.isNotEmpty()) w.enqueueUniquePeriodicWork(
            TRABAJO, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SincronizarWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build(),
        ) else w.cancelUniqueWork(TRABAJO)
    }

    internal suspend fun enFondo() {
        turno.withLock { cargar() }
        if (!activa || !fondo || aLaVista) return
        val faltan = vinculados.filter { !sincronizar(it.id) && buscarPar(it.id)?.estado == Vinculado.Estado.LEJOS }
        if (faltan.isEmpty()) return
        // Puede que cambiara de dirección: se busca unos segundos (al aparecer, se sincroniza solo).
        cerca.buscar()
        delay(8_000)
        if (!aLaVista) cerca.parar()
        // Si alcanzó a empezar con alguno, se le da tiempo a terminar.
        withTimeoutOrNull(60_000) { while (enCurso.isNotEmpty() || aplicando.isLocked || trayendo.isLocked) delay(500) }
    }

    companion object {
        const val PUERTO = 47811
        private const val FORMATO = 1
        private const val BUSCAR = "buscar"
        /** Lo escrito en otro aparato: una línea, sin caracteres raros y corta. null = no queda nada que buscar. */
        internal fun textoDeBusqueda(s: String): String? =
            s.map { if (it.isWhitespace()) ' ' else it }.filter { !it.isISOControl() && it.category != CharCategory.FORMAT }.joinToString("").trim().take(100).ifEmpty { null }
        private const val MAXIMO = 10
        private const val PAR = "sync_par|"
        private const val CLAVE = "sync_clave_"
        private const val TRABAJO = "sincronizar_aparatos"
        private const val ESPERA_PERSONA = 120_000L

        /** Desde App (Java): la app se ve o dejó de verse. Fuera del hilo de la pantalla. */
        @JvmStatic fun aLaVista(context: Context, si: Boolean, recientes: Recientes) {
            enOrden.execute { intentar { AppGraph.get(context).dispositivos.also { it.recientes = recientes }.aLaVista(si) } }
        }
        private val enOrden = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "a-la-vista") }

        /** Desde el historial del reproductor: cambió «Seguir viendo». */
        @JvmStatic fun cambioReciente(context: Context) { intentar { AppGraph.get(context).dispositivos.cambio(60_000) } }
    }
}

class SincronizarWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        intentar { AppGraph.get(applicationContext).dispositivos.enFondo() }
        return Result.success()
    }
}
