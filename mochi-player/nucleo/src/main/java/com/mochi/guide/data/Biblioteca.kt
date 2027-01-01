package com.mochi.guide.data

import android.content.Context
import com.mochi.guide.domain.Marcar
import com.mochi.guide.domain.Recap
import com.mochi.guide.domain.intentar
import kotlinx.coroutines.launch

/**
 * Dueño de tu seguimiento: progreso, estado, nota, favorito, notas e historial (Recap). Es el ÚNICO que escribe en las
 * tablas `tracking` y `history` (Db.saveTracking es `internal` y una prueba lo vigila). Pantallas, reproductor, IA,
 * respaldo y sincronización piden aquí. Cada acción lee el dato actual dentro de la misma transacción, así dos toques
 * seguidos no se pisan.
 */
class Biblioteca internal constructor(private val context: Context, private val store: Store) {
    /** Lo que cambió una acción, para poder deshacerla exacto. */
    data class Marca(val productionId: Long, val antes: Tracking?, val despues: Tracking?, val historialId: Long?)

    sealed interface Resultado {
        data class Hecho(val marca: Marca) : Resultado
        data object SinCambio : Resultado
        data object NoEnBiblioteca : Resultado
        data class NoSalio(val cuando: Long?) : Resultado
        data object SinDato : Resultado
        /** La producción ya no existe (se borró mientras tanto). */
        data object NoExiste : Resultado
    }

    /** [cuando]: la fecha en que se vio, si no fue ahora (para que Tu Recap y el orden no digan que fue hoy). */
    suspend fun marcar(productionId: Long, episodio: Int, origen: Marcar.Origen = Marcar.Origen.USUARIO, agregar: Boolean = false, cuando: Long? = null) =
        aplicar(productionId, cuando) { p, ahora -> Marcar.subir(p, episodio, origen, agregar, ahora) }

    suspend fun corregir(productionId: Long, episodio: Int) = aplicar(productionId) { p, ahora -> Marcar.corregir(p, episodio, ahora) }
    suspend fun paso(productionId: Long, delta: Int) = aplicar(productionId) { p, ahora -> Marcar.paso(p, delta, ahora) }
    suspend fun cambiarEstado(productionId: Long, s: Status) = aplicar(productionId) { p, ahora -> Marcar.estado(p, s, ahora) }
    suspend fun verViendo(productionId: Long) = aplicar(productionId) { p, ahora -> Marcar.verViendo(p, ahora) }
    suspend fun agregar(productionId: Long) = aplicar(productionId) { p, ahora -> Marcar.agregar(p, ahora) }
    suspend fun quitar(productionId: Long) = aplicar(productionId) { p, _ -> Marcar.quitar(p) }
    suspend fun silenciar(productionId: Long, si: Boolean) = store.write { it.ponerSilencio(productionId, si) }
    suspend fun opinar(productionId: Long, nota: Int?, favorito: Boolean, notas: String) =
        aplicar(productionId) { p, _ -> Marcar.opinar(p, nota, favorito, notas) }

    /** Edita los datos de una producción; si el total nuevo queda bajo tu progreso, el progreso baja al total. */
    suspend fun editarProduccion(id: Long, kind: Kind, title: String, total: Int?, relation: Relation, relatedTo: Long?) {
        store.transaccion { db ->
            db.updateProduction(id, kind, title, total, relation, relatedTo)
            val t = db.tracking(id)
            if (t != null && total != null && total > 0 && t.episode > total) {
                db.saveTracking(id, com.mochi.guide.domain.Progress.setEpisode(t, total, total, System.currentTimeMillis()))
            }
        }
    }

    /** Vuelve atrás lo que hizo [m], solo si nada lo cambió después. Borra también su línea del historial. */
    suspend fun deshacer(m: Marca): Boolean {
        val ok = store.transaccion { db ->
            if (db.tracking(m.productionId) != m.despues) return@transaccion false
            db.ponerSeguimiento(m.productionId, m.antes)
            m.historialId?.let { db.borrarHistorial(it) }
            true
        }
        if (ok) efectos()
        return ok
    }

    /** Respaldo: pone el seguimiento tal como venía. Con [soloSiVacio] no toca lo que ya tengas. */
    internal suspend fun restaurar(productionId: Long, t: Tracking, soloSiVacio: Boolean): Boolean = store.transaccion { db ->
        if (soloSiVacio && db.tracking(productionId) != null) return@transaccion false
        db.saveTracking(productionId, t, deRespaldo = true)
        true
    }

    /** Respaldo: suma el historial sin repetir líneas que ya estén. */
    internal suspend fun restaurarHistorial(filas: List<Recap.Row>) {
        if (filas.isEmpty()) return
        store.transaccion { db -> filas.forEach { db.insertHistoryUnica(it.productionId, it.status, it.episode, it.at) } }
    }

    /** Qué cambió al sumar lo visto en otra app. [hasta]: el capítulo en que quedó, o null si no subió. */
    internal data class Sumado(val hasta: Int?, val nueva: Boolean, val saltos: Boolean)

    /**
     * Suma lo que viste en otra app, cada capítulo con su fecha ([com.mochi.guide.domain.TmPlayer.sumar]). Solo sube, y lo
     * que quitaste de tu biblioteca después de verlo no vuelve.
     */
    internal suspend fun sumarVistas(productionId: Long, vistas: List<com.mochi.guide.domain.TmPlayer.Vista>): Sumado {
        val r = store.transaccion { db ->
            val p = store.production(productionId)?.copy(tracking = db.tracking(productionId)) ?: return@transaccion Sumado(null, false, false)
            val quitada = if (p.tracking == null) db.quitadaEn(productionId) ?: 0L else 0L
            val s = com.mochi.guide.domain.TmPlayer.sumar(p, vistas.filter { it.en > quitada })
            // Sin la línea que deja saveTracking: aquí cada capítulo trae la suya, con su propia fecha.
            s.seguimiento?.let { db.ponerSeguimiento(productionId, it) }
            s.lineas.forEach { db.insertHistoryUnica(it.productionId, it.status, it.episode, it.at) }
            Sumado(s.seguimiento?.episode, p.tracking == null && s.seguimiento != null, s.saltos)
        }
        if (r.hasta != null) efectos()
        return r
    }

    private suspend fun aplicar(productionId: Long, cuando: Long? = null, decidir: (Production, Long) -> Marcar.Decision): Resultado {
        val r = store.transaccion { db ->
            val p = store.production(productionId)?.copy(tracking = db.tracking(productionId))
                ?: return@transaccion Resultado.NoExiste
            when (val d = decidir(p, cuando?.coerceAtLeast(p.tracking?.updatedAt ?: 0L) ?: System.currentTimeMillis())) {
                is Marcar.Decision.Guardar -> Resultado.Hecho(Marca(productionId, p.tracking, d.nuevo, db.saveTracking(productionId, d.nuevo)))
                Marcar.Decision.SinCambio -> Resultado.SinCambio
                Marcar.Decision.NoEnBiblioteca -> Resultado.NoEnBiblioteca
                Marcar.Decision.SinDato -> Resultado.SinDato
                is Marcar.Decision.NoSalio -> Resultado.NoSalio(d.cuando)
            }
        }
        if (r is Resultado.Hecho) efectos()
        return r
    }

    // ───────────── Lo visto en cada sitio (el ✓ de cada capítulo en la ficha de AnimeAV1 y los demás) ─────────────
    // Antes vivía en las preferencias del reproductor («vistos»). La copia en memoria evita que las listas esperen a la base;
    // las escrituras van en orden por un solo hilo.

    private val vistosSitio = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    private val generacion = java.util.concurrent.atomic.AtomicInteger()
    private val escritor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "biblioteca-sitio") }

    /** Capítulos vistos de una serie de un sitio («12», «12.5»). [serie] es la clave del sitio. */
    fun vistosEnSitio(serie: String): Set<String> {
        vistosSitio[serie]?.let { return it }
        val antes = generacion.get()
        // Si la lectura falla no se guarda «vacío»: se vuelve a intentar la próxima vez.
        val leido = intentar { store.directo { it.vistosEnSitio(serie) } }.getOrNull() ?: return emptySet()
        // Si mientras tanto se importó, lo leído puede ser de antes: no se guarda.
        return if (generacion.get() == antes) vistosSitio.putIfAbsent(serie, leido) ?: leido else leido
    }

    /** Marca o desmarca un capítulo de un sitio. true si cambió algo. */
    @Synchronized fun marcarEnSitio(serie: String, numero: String, si: Boolean): Boolean {
        val antes = vistosEnSitio(serie)
        val nuevo = if (si) antes + numero else antes - numero
        if (nuevo == antes) return false
        vistosSitio[serie] = nuevo
        val ahora = System.currentTimeMillis()
        escritor.execute { intentar { store.directo { it.ponerVistoEnSitio(serie, numero, si, ahora) } } }
        return true
    }

    /**
     * Pasa una sola vez los vistos que guardaba Mochi Player 5.x. Bloquea: llamarlo fuera del hilo de pantalla.
     * Devuelve cuántos capítulos se agregaron, o -1 si ya se había hecho. El original no se borra (por si se vuelve a la 5.7).
     */
    fun importarVistosViejos(vistos: Map<String, Collection<String>>): Int {
        val n = store.directo { it.importarVistosSitio("vistos_mochi_player_5", vistos, System.currentTimeMillis()) }
        if (n > 0) { generacion.incrementAndGet(); vistosSitio.clear() }
        return n
    }

    /** Recuerda el número de MyAnimeList de una serie de un sitio, para unirla con tu biblioteca (nunca por nombre). */
    fun recordarMal(serie: String, mal: Long) {
        if (mal <= 0) return
        escritor.execute { intentar { store.directo { it.recordarMal(serie, mal, System.currentTimeMillis()) } } }
    }

    /** El número de MyAnimeList que se anotó para esa serie de un sitio; 0 si no se sabe. Bloquea. */
    fun malDeSitio(serie: String): Long = intentar { store.directo { it.malDeSerie(serie) } }.getOrNull() ?: 0L

    // ───────────── Marcar solo al terminar un capítulo (etapa 3) ─────────────

    /** Qué pasó con un capítulo que terminaste de ver en un sitio. */
    sealed interface AlTerminar {
        /** Se marcó solo; la pantalla ofrece «Deshacer» con [marca]. [nueva]: no la seguías y quedó en tu biblioteca. */
        data class Marcado(val marca: Marca, val titulo: String, val episodio: Int, val nueva: Boolean) : AlTerminar
        /** Te saltaste capítulos: se pregunta antes de marcar (ibas en [ibas]). */
        data class Preguntar(val productionId: Long, val titulo: String, val episodio: Int, val ibas: Int) : AlTerminar
        /** Ya estaba marcado (o más adelante): nada que hacer. */
        data object YaEstaba : AlTerminar
        /** No hay cómo ubicarlo con seguridad (no está, sin número de MAL, temporada partida sin datos, «12.5»). */
        data object NoSeSabe : AlTerminar
    }

    /**
     * Lleva a tu biblioteca el capítulo [numero] de la serie [mal] (MyAnimeList) que terminaste de ver. Si no la seguías,
     * queda en «Viendo» (pedido de Nacho, 24/12). Solo sube y nunca adivina por el nombre. [serie] es su clave en el sitio:
     * con lo visto ahí se sabe si te saltaste capítulos. Quien llama ya comprobó que se vio de verdad
     * ([com.mochi.guide.domain.Visto.terminado]). Si la serie no está en el catálogo, la trae [AlDia].
     */
    internal suspend fun alTerminar(mal: Int, numero: Double, serie: String?, cuando: Long? = null, soloSi: (Tracking?) -> Boolean = { true }): AlTerminar {
        val donde = store.read { db -> com.mochi.guide.domain.Visto.ubicar(store.productions, db.vinculosMal(mal), mal, numero, vinculosDe = db::vinculosDe) }
            ?: return AlTerminar.NoSeSabe
        val p = store.production(donde.productionId) ?: return AlTerminar.NoSeSabe
        if (!soloSi(p.tracking)) return AlTerminar.YaEstaba
        // Lo viste, pero después la quitaste de tu biblioteca (aquí o en otro aparato): no vuelve sola.
        if (cuando != null && p.tracking == null && (store.read { it.quitadaEn(p.id) } ?: 0L) > cuando) return AlTerminar.YaEstaba
        val titulo = nombre(p)
        val actual = p.tracking?.episode ?: 0
        val antes = donde.episodio - numero.toInt()   // capítulos de las partes anteriores de la temporada
        val vistos = if (serie == null) emptySet() else store.read { it.vistosEnSitio(serie) }.mapNotNullTo(HashSet()) { n -> n.toIntOrNull()?.plus(antes) }
        return when (com.mochi.guide.domain.Visto.paso(actual, donde.episodio, vistos)) {
            com.mochi.guide.domain.Visto.Paso.NADA -> AlTerminar.YaEstaba
            com.mochi.guide.domain.Visto.Paso.PREGUNTAR -> AlTerminar.Preguntar(p.id, titulo, donde.episodio, actual)
            com.mochi.guide.domain.Visto.Paso.MARCAR -> when (val r = marcar(p.id, donde.episodio, Marcar.Origen.AUTOMATICO, agregar = true, cuando = cuando)) {
                is Resultado.Hecho -> AlTerminar.Marcado(r.marca, titulo, donde.episodio, r.marca.antes == null)
                Resultado.SinCambio -> AlTerminar.YaEstaba
                else -> AlTerminar.NoSeSabe
            }
        }
    }

    // Notas para [AlDia]: qué capítulos quedaron por contar y qué series del historial ya se revisaron.
    internal suspend fun nota(clave: String): String? = store.read { it.nota(clave) }
    internal suspend fun notas(prefijo: String): Map<String, String> = store.read { it.notas(prefijo) }
    internal suspend fun ponerNota(clave: String, valor: String?) = store.read { it.ponerNota(clave, valor) }

    /**
     * Dónde ver el [episodio] de una producción en AnimeAV1 (que numera cada parte desde 1): número de MyAnimeList de la
     * parte y capítulo. null si falta un dato para estar seguro: entonces no se ofrece «Reproducir».
     */
    suspend fun dondeVer(productionId: Long, episodio: Int): com.mochi.guide.domain.Visto.EnSitio? {
        val p = store.production(productionId) ?: return null
        return store.read { db ->
            com.mochi.guide.domain.Visto.enSitio(p, db.vinculosDe(p.id), episodio, com.mochi.guide.domain.Visto.continua(p, store.productions, db::vinculosDe))
        }
    }

    private val alcance = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    /** Desde el reproductor (Java): marca hasta [episodio] porque lo pediste, aunque te hayas saltado capítulos. */
    fun marcarLuego(productionId: Long, episodio: Int, listo: java.util.function.Consumer<Marca?>) {
        alcance.launch { listo.accept((intentar { marcar(productionId, episodio) }.getOrNull() as? Resultado.Hecho)?.marca) }
    }

    /** Deshacer desde el reproductor (Java), en segundo plano. */
    fun deshacerLuego(m: Marca, listo: java.util.function.Consumer<Boolean>) {
        alcance.launch { listo.accept(intentar { deshacer(m) }.getOrNull() == true) }
    }

    /** «Frieren», o «Spy x Family · Temporada 2» si la serie tiene varias producciones. */
    private fun nombre(p: Production): String {
        val serie = store.franchises.firstOrNull { it.id == p.franchiseId }?.title ?: return p.title
        val varias = store.productions.count { it.franchiseId == p.franchiseId } > 1
        return if (varias && p.title != serie) "$serie · ${p.title}" else serie
    }

    // ───────────── Sincronizar con tus otros aparatos (lo usa enlace/Dispositivos) ─────────────

    /** Se llama cada vez que cambias algo que tus otros aparatos tienen que saber (nunca con lo que llegó de ellos). */
    internal fun alCambiar(avisar: () -> Unit) = store.directo { it.alCambiar = avisar }

    internal suspend fun fotoSync(): com.mochi.guide.domain.Sincronia.Foto = store.read { it.fotoSync() }

    /** Une lo que llegó de otro aparato. Devuelve si cambió algo y lo que falta traer al catálogo. */
    internal suspend fun aplicarSync(f: com.mochi.guide.domain.Sincronia.Foto): Pair<Boolean, List<com.mochi.guide.domain.Sincronia.Obra>> {
        val r = store.write { it.aplicarSync(f) }
        if (r.first) {
            // Después de lo que esté por escribirse: así la copia en memoria no se queda con lo de antes.
            escritor.execute { generacion.incrementAndGet(); vistosSitio.clear() }
            efectos()
        }
        return r
    }

    /** Sacaste esos videos de «Seguir viendo»: que tampoco vuelvan desde otro aparato. En segundo plano. */
    fun recientesQuitados(urls: List<String>) {
        val ahora = System.currentTimeMillis()
        escritor.execute { intentar { store.directo { it.recientesQuitados(urls, ahora) } } }
    }

    /** Lo que tiene que pasar después de cualquier cambio (tabla «Efectos» de ARQUITECTURA.md). */
    private fun efectos() {
        // La copia en Drive se pone al día en un minuto (si está activa). Avisos y «Seguir viendo» leen de Store.
        intentar { CopiaNube.pronto(context) }
    }
}
