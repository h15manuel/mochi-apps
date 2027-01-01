package com.mochi.guide.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Nota con las otras series del mismo mundo de una franquicia; estar ya dice que se revisó. */
internal const val MUNDO = "mundo:"

/** Estado en memoria de lo que hay en la base. Las pantallas leen de acá; nunca de la base directamente. */
class Store(context: Context) {
    private val db = Db(context)

    var franchises by mutableStateOf(emptyList<Franchise>())
        private set
    var productions by mutableStateOf(emptyList<Production>())
        private set
    var loaded by mutableStateOf(false)
        private set
    /** Producciones de las que no quieres avisos ([Avisador]). */
    var silenciadas by mutableStateOf(emptySet<Long>())
        private set

    /** Franquicias ya revisadas: lo que sigue adentro es suyo, no una serie derivada por separar. */
    internal var revisadas by mutableStateOf(emptySet<Long>())
        private set

    suspend fun refresh() {
        val (f, p) = withContext(Dispatchers.IO) { db.loadAll() }
        silenciadas = withContext(Dispatchers.IO) { db.silenciadas() }
        revisadas = withContext(Dispatchers.IO) { db.notas(MUNDO).keys.mapNotNullTo(HashSet()) { it.removePrefix(MUNDO).toLongOrNull() } }
        franchises = f
        productions = p
        loaded = true
    }

    /** Escribe en segundo plano y vuelve a leer. */
    suspend fun <T> write(block: (Db) -> T): T {
        val result = withContext(Dispatchers.IO) { block(db) }
        refresh()
        return result
    }

    /** Escribe en una sola transacción (lo que se lee adentro no cambia a medias) y vuelve a leer. */
    internal suspend fun <T> transaccion(block: (Db) -> T): T = write { db -> db.enTransaccion { block(db) } }

    fun production(id: Long): Production? = productions.firstOrNull { it.id == id }

    /** Para datos que no se muestran en las listas de Store (lo visto en cada sitio): sin volver a cargar todo. Bloquea. */
    internal fun <T> directo(block: (Db) -> T): T = block(db)

    /** Lee en segundo plano sin volver a cargar todo. */
    suspend fun <T> read(block: (Db) -> T): T = withContext(Dispatchers.IO) { block(db) }

    fun franchise(id: Long): Franchise? = franchises.firstOrNull { it.id == id }

    fun productionsOf(franchiseId: Long): List<Production> = productions
        .filter { it.franchiseId == franchiseId }
        .sortedWith(compareBy({ it.kind.ordinal }, { it.sortOrder }, { it.id }))

    /** Colores de las portadas de lo que estás viendo (hasta 5, lo último primero): para el tono dinámico. */
    fun coloresViendo(): List<Int> = productions
        .filter { it.tracking?.status == Status.WATCHING || it.tracking?.status == Status.REWATCHING }
        .sortedByDescending { it.tracking!!.updatedAt }
        .mapNotNull { it.tint ?: franchise(it.franchiseId)?.tint }
        .distinct().take(5)

    /** Lo último que se movió entre lo que estás viendo. */
    fun continueWatching(): Production? = productions
        .filter { it.tracking?.status == Status.WATCHING || it.tracking?.status == Status.REWATCHING }
        .maxByOrNull { it.tracking!!.updatedAt }
}

/** Ajustes de apariencia (preferencias locales). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    var tintEnabled by mutableStateOf(sp.getBoolean("tint", true))
        private set
    /** Explorar: 1 = lista, 2 o 3 = cuadrícula de esas columnas (en la tele caben más). */
    var explorarVista by mutableStateOf(sp.getInt("explorar_vista", 3).coerceIn(1, 3))
        private set
    fun updateExplorarVista(v: Int) { explorarVista = v.coerceIn(1, 3); sp.edit().putInt("explorar_vista", explorarVista).apply() }

    /** Tono del fondo: 0 = el del anime (como siempre), 1 = dinámico (pasa por los colores de tus portadas), 2 = fijo. */
    var tonoModo by mutableStateOf(sp.getInt("tono_modo", 0))
        private set
    var tonoFijo by mutableStateOf(sp.getInt("tono_fijo", 0xFFF7CFE0.toInt()))
        private set
    /** Dinámico: cada cuántos minutos cambia de color. */
    var tonoCada by mutableStateOf(sp.getInt("tono_cada", 1))
        private set
    fun updateTonoModo(v: Int) { tonoModo = v; sp.edit().putInt("tono_modo", v).apply() }
    fun updateTonoFijo(v: Int) { tonoFijo = v; sp.edit().putInt("tono_fijo", v).apply() }
    fun updateTonoCada(v: Int) { tonoCada = v; sp.edit().putInt("tono_cada", v).apply() }
    var intensity by mutableFloatStateOf(sp.getFloat("intensity", 0.35f))
        private set
    var reduceMotion by mutableStateOf(sp.getBoolean("reduce_motion", false))
        private set

    /** Velocidad de las animaciones: 0.5 = más lentas, 2 = más rápidas. */
    var animSpeed by mutableFloatStateOf(sp.getFloat("anim_speed", 1f))
        private set

    /** Desenfoque del fondo de las fichas y del carrusel al deslizar. */
    var blurEnabled by mutableStateOf(sp.getBoolean("blur", true))
        private set
    /** Desenfoque progresivo: más fuerte hacia el borde, en vez de parejo. */
    var blurProgressive by mutableStateOf(sp.getBoolean("blur_progressive", true))
        private set
    /** Calidad alta = desenfoque en GPU a resolución completa; baja = más liviano. */
    var blurHigh by mutableStateOf(sp.getBoolean("blur_high", true))
        private set
    /** Series de AnimeAV1 que no están en tu catálogo: capítulos del último al primero. Parte con lo que elegiste en Mochi Player. */
    var capitulosAlReves by mutableStateOf(sp.getBoolean("caps_reves", context.getSharedPreferences("p", Context.MODE_PRIVATE).getBoolean("caps_reves", false)))
        private set
    fun updateCapitulosAlReves(v: Boolean) { capitulosAlReves = v; sp.edit().putBoolean("caps_reves", v).apply() }
    /** Intensidad del desenfoque en px (4–40). */
    var blurRadius by mutableFloatStateOf(sp.getFloat("blur_radius", 24f))
        private set
    /** Respaldo de episodios con MyAnimeList (Jikan, sin clave). */
    /** Cómo te llama la app en el saludo de Inicio. */
    var userName by mutableStateOf(sp.getString("user_name", "Nacho") ?: "Nacho")
        private set
    fun updateUserName(v: String) { userName = v.take(24); sp.edit().putString("user_name", userName).apply() }

    var jikanEnabled by mutableStateOf(sp.getBoolean("jikan", true))
        private set

    fun updateBlur(v: Boolean) { blurEnabled = v; sp.edit().putBoolean("blur", v).apply() }
    fun updateBlurProgressive(v: Boolean) { blurProgressive = v; sp.edit().putBoolean("blur_progressive", v).apply() }
    fun updateBlurHigh(v: Boolean) { blurHigh = v; sp.edit().putBoolean("blur_high", v).apply() }
    fun updateBlurRadius(v: Float) { blurRadius = v; sp.edit().putFloat("blur_radius", v).apply() }
    /** Botones de la ficha: TMPlayer y los servicios que escondiste (por id de [com.mochi.guide.domain.Servicios]). */
    var showTmPlayer by mutableStateOf(sp.getBoolean("boton_tmplayer", true))
        private set
    fun updateShowTmPlayer(v: Boolean) { showTmPlayer = v; sp.edit().putBoolean("boton_tmplayer", v).apply() }
    var hiddenServices by mutableStateOf(sp.getStringSet("servicios_ocultos", emptySet())!!.toSet())
        private set
    fun setServiceShown(id: String, shown: Boolean) {
        hiddenServices = if (shown) hiddenServices - id else hiddenServices + id
        sp.edit().putStringSet("servicios_ocultos", hiddenServices).apply()
    }
    /** Copia en Google Drive: el archivo elegido, la última copia y el último error (sin datos del archivo). */
    var cloudUri by mutableStateOf(sp.getString("nube_uri", null))
        private set
    var cloudAt by mutableStateOf(sp.getLong("nube_at", 0L))
        private set
    var cloudError by mutableStateOf(sp.getString("nube_error", null))
        private set
    val cloudHash: String? get() = sp.getString("nube_hash", null)
    fun setCloud(uri: String?) {
        cloudUri = uri; cloudAt = 0L; cloudError = null
        sp.edit().putString("nube_uri", uri).remove("nube_hash").putLong("nube_at", 0L).remove("nube_error").apply()
    }
    fun cloudDone(hash: String) {
        cloudAt = System.currentTimeMillis(); cloudError = null
        sp.edit().putString("nube_hash", hash).putLong("nube_at", cloudAt).remove("nube_error").apply()
    }
    fun cloudFailed(msg: String) { cloudError = msg; sp.edit().putString("nube_error", msg).apply() }
    fun updateJikan(v: Boolean) { jikanEnabled = v; sp.edit().putBoolean("jikan", v).apply() }

    /** Avisos: episodio nuevo de lo que estás viendo, y estrenos de la semana (una vez por semana). */
    var notifyEpisodes by mutableStateOf(sp.getBoolean("notify_episodes", true))
        private set
    var notifyPremieres by mutableStateOf(sp.getBoolean("notify_premieres", true))
        private set
    fun updateNotifyEpisodes(v: Boolean) { notifyEpisodes = v; sp.edit().putBoolean("notify_episodes", v).apply() }
    fun updateNotifyPremieres(v: Boolean) { notifyPremieres = v; sp.edit().putBoolean("notify_premieres", v).apply() }

    /** Episodios ya avisados («producción-episodio»), para no repetir. */
    // Lista con orden: al recortar a 300 salen los más viejos. Antes era un conjunto sin orden y el recorte quitaba
    // avisos al azar, que podían volver a llegar. El conjunto viejo («notified») se sigue leyendo, ya no se escribe.
    private fun avisados(): List<String> = sp.getString("notified_orden", "")!!.split('\n').filter { it.isNotEmpty() }
    fun notified(key: String) = key in avisados() || sp.getStringSet("notified", emptySet())!!.contains(key)
    fun markNotified(key: String) {
        val lista = (avisados() - key + key).takeLast(300)
        sp.edit().putString("notified_orden", lista.joinToString("\n")).apply()
    }
    /** Avisos que se muestran dentro de la app, en Inicio (ver domain/AvisoEnApp). Solo los escribe Avisos. */
    var avisosEnApp: String
        get() = sp.getString("avisos_en_app", "")!!
        set(v) { sp.edit().putString("avisos_en_app", v).apply() }
    /** Capítulos que salieron en Japón y esperan llegar a AnimeAV1 para avisar (ver domain/Espera). Solo lo usa Avisos. */
    var esperaAv1: String
        get() = sp.getString("espera_av1", "")!!
        set(v) { sp.edit().putString("espera_av1", v).apply() }
    /** Temporadas sin estrenar de las que querés aviso cuando salgan (ids de producción). */
    var premiereWatch by mutableStateOf(sp.getStringSet("premiere_watch", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet())
        private set
    fun setPremiereWatch(id: Long, on: Boolean) {
        premiereWatch = if (on) premiereWatch + id else premiereWatch - id
        sp.edit().putStringSet("premiere_watch", premiereWatch.map { it.toString() }.toSet()).apply()
    }


    var lastPremiereDigest: Long
        get() = sp.getLong("last_premiere_digest", 0L)
        set(v) { sp.edit().putLong("last_premiere_digest", v).apply() }

    /** Radio efectivo según los ajustes (0 = sin desenfoque). */
    val effectiveBlur: Float get() = if (!blurEnabled) 0f else if (blurHigh) blurRadius else blurRadius * 0.6f

    fun updateAnimSpeed(v: Float) { animSpeed = v; sp.edit().putFloat("anim_speed", v).apply() }
    fun updateTint(v: Boolean) { tintEnabled = v; sp.edit().putBoolean("tint", v).apply() }
    fun updateIntensity(v: Float) { intensity = v; sp.edit().putFloat("intensity", v).apply() }
    fun updateReduceMotion(v: Boolean) { reduceMotion = v; sp.edit().putBoolean("reduce_motion", v).apply() }
}

/** Portadas: se copian a la app (no dependen de la galería) y de cada una se saca su color. */
class Covers(private val context: Context) {
    /**
     * Caché por tamaño para no quedarse sin memoria con muchas portadas: un sexto de la memoria que Android le da a la
     * app, como mucho 48 MB (en la TV-Box de 2 GB queda más chica que en el teléfono).
     */
    private val cache = object : LruCache<String, ImageBitmap>(minOf(48L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun cached(path: String): ImageBitmap? = cache.get(path)

    /** Ya buscadas en esta sesión (con o sin imagen horizontal), para no volver a preguntar. */
    private val fondosVistos = java.util.concurrent.ConcurrentHashMap<Int, String>()

    /** De dónde sale la horizontal oficial en 16:9 (la pone [AppGraph]). Sin ella queda el banner de AniList. */
    @Volatile var horizontal: (suspend (Int) -> String?)? = null

    private fun claveFondo(path: String, forma: Float, suave: Float) = "fundido:%.2f:%.2f:%s".format(java.util.Locale.ROOT, forma, suave, path)

    fun fondoEnCache(anilistId: Int, forma: Float, suave: Float = 0f): ImageBitmap? =
        fondosVistos[anilistId]?.takeIf { it.isNotEmpty() }?.let { cache.get(claveFondo(it, forma, suave)) }

    /**
     * Imagen horizontal oficial de una temporada, para el fondo de la tele: la de TMDB (16:9) y, si no hay una segura, el
     * banner de AniList, que es mucho más alargado y se ve con acercamiento. Queda en la caché del aparato (no en el
     * respaldo); si la obra no tiene, se anota y se vuelve a probar a la semana. [forma]: ancho dividido por alto del lugar
     * donde va. null = no hay.
     */
    suspend fun fondo(anilistId: Int, forma: Float, suave: Float = 0f): ImageBitmap? = withContext(Dispatchers.IO) {
        fondosVistos[anilistId]?.let { k -> return@withContext if (k.isEmpty()) null else cargarFundido(k, forma, suave) }
        val dir = File(context.cacheDir, "fondos").apply { mkdirs() }
        var fallo = false
        suspend fun guardada(nombre: String, buscar: suspend () -> String?): File? {
            val file = File(dir, "$nombre.jpg")
            val none = File(dir, "$nombre.none")
            val semana = 7L * 24 * 3600 * 1000
            if (file.exists()) return file
            if (none.exists() && System.currentTimeMillis() - none.lastModified() < semana) return null
            return try {
                val url = buscar()
                val bmp = url?.let { com.mochi.guide.net.Http.download(it) }?.let { bytes ->
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    var sample = 1
                    while (opts.outWidth / (sample * 2) >= 1280) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                if (bmp == null) { none.writeText(""); null } else {
                    // Primero a un nombre provisorio: si se corta a la mitad no queda una imagen dañada.
                    val parcial = File(dir, "$nombre.parcial")
                    FileOutputStream(parcial).use { bmp.compress(webp(), 85, it) }
                    file.takeIf { parcial.renameTo(it) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { fallo = true; null }
        }
        val file = horizontal?.let { h -> guardada("$anilistId-h") { h(anilistId) } }
            ?: guardada("$anilistId") { com.mochi.guide.net.AniList.banner(anilistId) }
        // Si algo falló (sin internet), no se da por buscada: se prueba de nuevo la próxima vez.
        if (!fallo) fondosVistos[anilistId] = file?.absolutePath.orEmpty()
        file?.let { cargarFundido(it.absolutePath, forma, suave) }
    }

    /**
     * La horizontal recortada a la forma de su lugar, con la sombra de la izquierda (donde va el texto) y el fundido de
     * abajo ya pintados. Se hace una sola vez al cargarla: la pantalla la dibuja tal cual, sin capas extra en la GPU.
     * Con [suave] mayor que 0 no lleva sombra: en esa parte de su ancho se funde con lo que hay detrás.
     * Es opaca: antes la sombra se hacía dejándola transparente y se veía otra imagen detrás.
     */
    private fun cargarFundido(path: String, forma: Float, suave: Float): ImageBitmap? {
        val clave = claveFondo(path, forma, suave)
        cache.get(clave)?.let { return it }
        val src = BitmapFactory.decodeFile(path) ?: return null
        val w = minOf(src.width, Math.round(src.height * forma)).coerceAtLeast(1)
        val h = minOf(src.height, Math.round(src.width / forma)).coerceAtLeast(1)
        val x = (src.width - w) / 2
        // Lo que sobra de alto se corta más de abajo: las caras suelen estar arriba.
        val y = ((src.height - h) * 0.3f).toInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawBitmap(src, -x.toFloat(), -y.toFloat(), null)
        src.recycle()
        fun negro(a: Float) = android.graphics.Color.argb((a * 255).toInt(), 0, 0, 0)
        if (suave > 0f) c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), android.graphics.Paint().apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            shader = android.graphics.LinearGradient(0f, 0f, w * suave, 0f, negro(0f), negro(1f), android.graphics.Shader.TileMode.CLAMP)
        }) else c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, w.toFloat(), 0f, intArrayOf(negro(0.5f), negro(0.25f), negro(0f), negro(0f)),
                floatArrayOf(0f, 0.4f, 0.65f, 1f), android.graphics.Shader.TileMode.CLAMP,
            )
        })
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), android.graphics.Paint().apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, h.toFloat(), intArrayOf(negro(1f), negro(1f), negro(0.4f), negro(0f)),
                floatArrayOf(0f, 0.6f, 0.84f, 1f), android.graphics.Shader.TileMode.CLAMP,
            )
        })
        return out.asImageBitmap().also { cache.put(clave, it) }
    }

    suspend fun load(path: String): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(path) ?: runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }
            .getOrNull()?.also { cache.put(path, it) }
    }

    /** Portada de un resultado de búsqueda (sin guardar en disco): baja una vez y queda en la caché. [lado]: tamaño máximo; el normal es de miniatura, un fondo pide más. */
    suspend fun loadRemote(url: String, lado: Int = 360): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(url) ?: runCatching {
            // Caché chica en disco (fotos de episodios, resultados de búsqueda): no se vuelven a bajar cada vez que abrís
            // algo (gasta datos). Va en cacheDir, que Android puede vaciar, y nunca pasa de [MAX_MINIATURAS].
            val dir = File(context.cacheDir, "miniaturas").apply { mkdirs() }
            val f = File(dir, Integer.toHexString(url.hashCode()) + "-" + url.length + (if (lado == 360) "" else "-$lado") + ".webp")
            if (f.isFile) {
                f.setLastModified(System.currentTimeMillis())
                BitmapFactory.decodeFile(f.path)?.asImageBitmap()
            } else {
                val bmp = decodeBytes(com.mochi.guide.net.Http.download(url), lado * 2 / 3)?.let { reducir(it, lado) }
                bmp?.let { b -> FileOutputStream(f).use { b.compress(webp(), 75, it) }; recortarMiniaturas(dir) }
                bmp?.asImageBitmap()
            }
        }.getOrNull()?.also { cache.put(url, it) }
    }

    private fun recortarMiniaturas(dir: File) {
        val files = dir.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_MINIATURAS) return
        files.sortedBy { it.lastModified() }.forEach { if (total > MAX_MINIATURAS * 3 / 4) { total -= it.length(); it.delete() } }
    }

    /** Resultado de importar una portada: dónde quedó y los colores sacados de ella. */
    data class Imported(val path: String, val tint: Int, val titleColor: Int)

    /** Copia la portada elegida (reducida, JPEG) y saca sus colores. null si no se pudo leer. */
    suspend fun importCover(uri: Uri, name: String): Imported? = withContext(Dispatchers.IO) {
        runCatching { decode(uri, 900)?.let { save(it, name, null) } }.getOrNull()
    }

    /** Guarda una portada bajada de una fuente. [sourceColor] = color que informa la fuente (si hay). */
    suspend fun saveRemoteCover(bytes: ByteArray, name: String, sourceColor: Int?): Imported? = withContext(Dispatchers.IO) {
        runCatching { decodeBytes(bytes, 900)?.let { save(it, name, sourceColor) } }.getOrNull()
    }

    /** Guarda una imagen de un respaldo tal cual (ya venía achicada). null si no es una imagen o no hay espacio. */
    suspend fun restaurar(bytes: ByteArray, name: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            if (o.outWidth !in 1..4096 || o.outHeight !in 1..4096) return@runCatching null
            File(dir(), "$name-${System.currentTimeMillis()}.webp").apply { writeBytes(bytes) }.absolutePath
        }.getOrNull()
    }

    suspend fun saveRemoteLogo(bytes: ByteArray, name: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = reducir(decodeBytes(bytes, 700) ?: return@runCatching null, 700)
            val file = File(dir(), "logo-$name-${System.currentTimeMillis()}.webp")
            FileOutputStream(file).use { bmp.compress(webp(), 88, it) }
            file.absolutePath
        }.getOrNull()
    }

    /**
     * Almacenamiento (la vara es la TV-Box: 1,6 GB libres): WebP en vez de JPEG/PNG (≈ 3 veces menos, con transparencia
     * para los logos) y nunca más de [MAX_PORTADA] px de alto (lo que se ve en una tele 1080p).
     */
    @Suppress("DEPRECATION")
    private fun webp(): Bitmap.CompressFormat =
        if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

    private fun reducir(bmp: Bitmap, maxAlto: Int): Bitmap {
        val lado = maxOf(bmp.width, bmp.height)
        if (lado <= maxAlto) return bmp
        val k = maxAlto.toFloat() / lado
        return Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true)
    }

    private fun save(original: Bitmap, name: String, sourceColor: Int?): Imported {
        val bmp = reducir(original, MAX_PORTADA)
        val file = File(dir(), "$name-${System.currentTimeMillis()}.webp")
        FileOutputStream(file).use { bmp.compress(webp(), 82, it) }
        val p = Palette.from(bmp).maximumColorCount(16).generate()
        val tint = sourceColor ?: (p.vibrantSwatch ?: p.darkVibrantSwatch ?: p.mutedSwatch ?: p.dominantSwatch)?.rgb ?: DEFAULT
        val light = (p.lightVibrantSwatch ?: p.vibrantSwatch ?: p.lightMutedSwatch ?: p.dominantSwatch)?.rgb ?: tint
        return Imported(file.absolutePath, tint, readable(light))
    }

    private fun decodeBytes(bytes: ByteArray, minSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= minSide && bounds.outHeight / (sample * 2) >= minSide) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Copia el logo del título como PNG para conservar la transparencia. */
    suspend fun importLogo(uri: Uri, name: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = reducir(decode(uri, 700) ?: return@runCatching null, 700)
            val file = File(dir(), "logo-$name-${System.currentTimeMillis()}.webp")
            FileOutputStream(file).use { bmp.compress(webp(), 88, it) }
            file.absolutePath
        }.getOrNull()
    }

    /** Un archivo privado de la app, fuera de las imágenes. */
    internal fun archivo(nombre: String) = File(context.filesDir, nombre)

    private fun dir() = File(context.filesDir, "portadas").apply { mkdirs() }

    private fun peso(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf { peso(it) } ?: 0L

    /** Bytes de imágenes guardadas (portadas y logos) y de cachés (miniaturas, panorámicas). */
    suspend fun espacio(): Pair<Long, Long> = withContext(Dispatchers.IO) { peso(dir()) to peso(context.cacheDir) }

    /** Borra las cachés (se vuelven a bajar si hacen falta). */
    suspend fun liberar() = withContext(Dispatchers.IO) {
        listOf("miniaturas", "fondos").forEach { File(context.cacheDir, it).deleteRecursively() }
        cache.evictAll()
    }

    private fun decode(uri: Uri, minSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= minSide && bounds.outHeight / (sample * 2) >= minSide) sample *= 2
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    companion object {
        private val DEFAULT = 0xFFF7CFE0.toInt() // sakura (antes, lila)
        /** Alto máximo de una portada guardada: la portada grande de la ficha en una tele 1080p mide ~744 px. */
        const val MAX_PORTADA = 760
        /** Tope de la caché de miniaturas en disco (fotos de episodios y resultados de búsqueda). */
        const val MAX_MINIATURAS = 40L * 1024 * 1024
        private val BG = 0xFF000000.toInt()

        /**
         * Lleva un color hacia el blanco hasta que se lea bien sobre el fondo oscuro (contraste ≥ 7:1),
         * conservando su tono: así el texto es «casi blanco» pero con el color de la portada.
         */
        fun readable(color: Int): Int {
            var c = ColorUtils.setAlphaComponent(color, 255)
            var mix = 0f
            while (ColorUtils.calculateContrast(c, BG) < 7.0 && mix < 1f) {
                mix += 0.08f
                c = ColorUtils.blendARGB(ColorUtils.setAlphaComponent(color, 255), 0xFFFFFFFF.toInt(), mix.coerceAtMost(1f))
            }
            return c
        }
    }
}

/** Estado de pantalla compartido (no se guarda). */
class UiState {
    /** Color de la serie que se ve en el carrusel de Inicio; tiñe el fondo mientras estás ahí. */
    var homeTint by mutableStateOf<Int?>(null)
    /** Pestaña del Calendario (0 Semana, 1 Temporadas, 2 Próximamente); un aviso puede pedir abrir una. */
    var calendarTab by mutableStateOf(0)
    /** Lo que pidió abrir un aviso: «ficha:<id>» o «proximamente». Se consume al abrirlo. */
    var pendingOpen by mutableStateOf<String?>(null)
    /** Grupo abierto en Ajustes (null = portada). Acá y no en la pantalla, para que Atrás vuelva primero a la portada. */
    var settingsPage by mutableStateOf<String?>(null)
    /** Búsqueda pedida desde afuera (capturas automáticas): Explorar la escribe y la consume. */
    var pendingSearch by mutableStateOf<String?>(null)
    /** Inicio bajado (tele): la barra de arriba se vuelve sólida para que el contenido no se lea por detrás. */
    var homeScrolled by mutableStateOf(false)

    /** Tele: sube cada vez que se entra a la barra de arriba estando en Inicio (Inicio vuelve al principio). */
    var subirInicio by mutableStateOf(0)
    /** Al abrir una ficha desde una temporada, queda elegida su pestaña. La ficha abre siempre en la portada. */
    var produccionPedida by mutableStateOf<Long?>(null)
    /** Tele: ↓ u OK desde la barra en Inicio piden el foco en «Ficha» del carrusel. */
    var bajarInicio by mutableStateOf(0)
}

/** Dependencias de la app (una sola instancia). */
class AppGraph private constructor(context: Context) {
    val store = Store(context)
    val prefs = Prefs(context)
    val covers = Covers(context)
    val secrets = com.mochi.guide.net.Secrets.de(context)
    /** Único dueño de tu seguimiento: todo cambio de progreso, estado u opinión pasa por aquí. */
    val biblioteca = Biblioteca(context, store)
    val sync = Sync(store, covers, secrets, prefs, biblioteca).also { covers.horizontal = it::horizontal }
    /** De qué series te avisa. */
    val avisador = Avisador(store, sync, biblioteca)
    /** Lo que ves en el reproductor llega a tu biblioteca. */
    val alDia = AlDia(store, biblioteca, sync)
    /** Temporadas y capítulos, iguales para la ficha y para el reproductor. */
    val capitulos = Capitulos(store, sync, prefs)
    /** Tus otros aparatos, sincronizados por el Wi-Fi. */
    val dispositivos = com.mochi.guide.enlace.Dispositivos(context, store, biblioteca, sync, secrets)
    val actualizador = com.mochi.guide.net.Actualizador(context, biblioteca)
    val ui = UiState()

    companion object {
        @Volatile private var instance: AppGraph? = null
        fun get(context: Context): AppGraph = instance ?: synchronized(this) {
            instance ?: AppGraph(context.applicationContext).also { instance = it }
        }
    }
}
