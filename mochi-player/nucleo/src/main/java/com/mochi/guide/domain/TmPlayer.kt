package com.mochi.guide.domain

import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream

/**
 * Lo que viste en TMPlayer (los videos de Telegram), leído del archivo «tmplayer-sync.json.gz» que él mismo guarda en
 * Telegram. Funciones puras (pruebas en TmPlayerTest).
 *
 * El archivo no dice qué serie es cada video: solo el nombre del archivo. Por eso nada se adivina: el nombre tiene que
 * ser uno de los títulos de la serie, y la temporada y el capítulo tienen que existir. Lo dudoso se lista y no se toca.
 */
object TmPlayer {
    const val FORMATO = "tmplayer-sync"
    /** Tope del archivo, comprimido y descomprimido: uno de un año pesa 13 KB. */
    const val MAX_ARCHIVO = 5 * 1024 * 1024
    private const val MAX_TEXTO = 30 * 1024 * 1024
    private const val MAX_FILAS = 20_000
    private const val DIA = 24 * 60 * 60 * 1000L

    /** Un capítulo visto: cuándo (ms) y cuánto dura el video (s; 0 si no se sabe). */
    data class Vista(val episodio: Int, val en: Long, val duracion: Int)

    /** Lo que dice el nombre de un archivo. [episodio] null: es una película. [temporada] null: no la dice. */
    data class Nombre(val titulos: List<String>, val temporada: Int?, val episodio: Int?, val anio: Int?)

    /** Todo lo visto de una temporada (o una película). */
    data class Grupo(val titulos: List<String>, val temporada: Int?, val anio: Int?, val pelicula: Boolean, val vistas: List<Vista>) {
        val etiqueta: String get() = titulos.first() + if (pelicula) "" else temporada?.let { " T$it" } ?: ""
        val ultima: Long get() = vistas.maxOf { it.en }
    }

    data class Archivo(val grupos: List<Grupo>, val sinNombre: Int) {
        val vistas: Int get() = grupos.sumOf { it.vistas.size }
        val ultima: Long get() = grupos.maxOfOrNull { it.ultima } ?: 0L
    }

    /** null si los bytes no son un archivo de sincronización de TMPlayer. */
    fun leer(bytes: ByteArray, ahora: Long): Archivo? {
        if (bytes.size > MAX_ARCHIVO) return null
        val j = try {
            val texto = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) descomprimir(bytes)
                else if (bytes.firstOrNull() == '{'.code.toByte()) String(bytes, Charsets.UTF_8) else return null
            JSONObject(texto).takeIf { it.optString("format") == FORMATO } ?: return null
        } catch (e: IOException) { return null } catch (e: JSONException) { return null }

        // Nombres que corregiste a mano en TMPlayer: mandan sobre el del archivo.
        val corregidos = HashMap<String, String>()
        j.optJSONArray("corrections")?.let { a ->
            for (i in 0 until minOf(a.length(), MAX_FILAS)) {
                val c = a.optJSONObject(i) ?: continue
                val fix = c.optString("fix")
                if (fix.startsWith("title=")) corregidos["${c.optLong("chat")}/${c.optLong("msg")}"] = fix.removePrefix("title=")
            }
        }
        var sinNombre = 0
        val filas = ArrayList<Pair<Nombre, Vista>>()
        val a = j.optJSONArray("watched") ?: return Archivo(emptyList(), 0)
        for (i in 0 until minOf(a.length(), MAX_FILAS)) {
            val w = a.optJSONObject(i) ?: continue
            val en = w.optLong("watchedAt")
            if (en < 1_000_000_000_000L || en > ahora + DIA) continue   // sin fecha creíble no sirve
            val original = nombre(w.optString("title"))
            val n = corregidos["${w.optLong("chat")}/${w.optLong("message")}"]?.let(::nombre)?.let { c ->
                // «Cowboy Bebop» a secas corrige el título; la temporada y el capítulo siguen siendo los del archivo.
                if (c.episodio == null && original?.episodio != null) c.copy(temporada = original.temporada, episodio = original.episodio) else c
            } ?: original
            if (n == null) sinNombre++ else filas += n to Vista(n.episodio ?: 1, en, w.optInt("durationSec"))
        }
        val grupos = filas.groupBy { (n, _) -> listOf(clave(n.titulos.first()), n.temporada, n.episodio == null, n.anio.takeIf { n.episodio == null }) }.values.map { g ->
            val n = g.first().first
            Grupo(
                g.flatMap { it.first.titulos }.distinctBy(::clave), n.temporada, n.anio, n.episodio == null,
                // El mismo capítulo desde dos archivos (mkv y mp4) es uno solo: cuenta la primera vez.
                g.map { it.second }.sortedBy { it.en }.distinctBy { it.episodio },
            )
        }.sortedByDescending { it.ultima }
        return Archivo(grupos, sinNombre)
    }

    private fun descomprimir(datos: ByteArray): String = GZIPInputStream(ByteArrayInputStream(datos)).use { z ->
        val b = ByteArrayOutputStream(); val parte = ByteArray(32 * 1024)
        while (true) {
            val n = z.read(parte); if (n < 0) break
            if (b.size() + n > MAX_TEXTO) throw IOException("demasiado grande")
            b.write(parte, 0, n)
        }
        b.toString("UTF-8")
    }

    private val EXTENSION = Regex("""\.(mkv|mp4|avi|mov|webm|m4v|ts)$""", RegexOption.IGNORE_CASE)
    private val ANIO = Regex("""[(\[]((?:19|20)\d{2})[)\]]""")
    private val TEMPORADA_CAPITULO = Regex("""^(.+?)[\s._-]*(?<![A-Za-z])S(\d{1,2})[\s._-]?E(\d{1,4})(?!\d|\.5)""", RegexOption.IGNORE_CASE)
    /** «10 Itou Junji T2 …» (y «FT2», el final de la temporada 2). */
    private val CAPITULO_ADELANTE = Regex("""^(\d{1,3})\s+(\D.*?)\s+F?T(\d{1,2})\b""")
    private val CAPITULO_ATRAS = Regex("""^(.*\p{L}.*?)\s+(\d{1,3})$""")

    /** Qué dice el nombre de un archivo, o null si no trae un título. */
    fun nombre(archivo: String): Nombre? {
        val s = archivo.take(300).trim().replace(EXTENSION, "")
        val anio = ANIO.find(s)?.groupValues?.get(1)?.toInt()
        val limpio = s.replace(ANIO, " ").replace(Regex("""\[[^\]]*]"""), " ")
        TEMPORADA_CAPITULO.find(limpio)?.let { m ->
            val t = m.groupValues[2].toInt(); val e = m.groupValues[3].toInt()
            // La temporada 0 son especiales: cada sitio los numera a su manera.
            if (t == 0 || e == 0) return null
            return titulos(m.groupValues[1])?.let { Nombre(it, t, e, anio) }
        }
        val x = espacios(limpio)
        CAPITULO_ADELANTE.find(x)?.let { m ->
            val e = m.groupValues[1].toInt(); val t = m.groupValues[3].toInt()
            if (e > 0 && t > 0) return titulos(m.groupValues[2])?.let { Nombre(it, t, e, anio) }
        }
        if (anio == null) CAPITULO_ATRAS.find(x)?.let { m ->
            val e = m.groupValues[2].toInt()
            if (e > 0) return titulos(m.groupValues[1])?.let { Nombre(it, null, e, null) }
        }
        return titulos(limpio)?.let { Nombre(it, null, null, anio) }
    }

    private fun espacios(s: String) = s.replace(Regex("""[\s._-]+"""), " ").trim()

    /** El título y lo que venga entre paréntesis, que suele ser el nombre original: «Tanya (Youjo Senki)». */
    private fun titulos(s: String): List<String>? =
        (listOf(s.replace(Regex("""\([^)]*\)"""), " ")) + Regex("""\(([^)]*)\)""").findAll(s).map { it.groupValues[1] })
            .map { separar(espacios(it)) }.filter { t -> clave(t).length >= 2 && t.any(Char::isLetter) }.distinctBy(::clave).ifEmpty { null }

    /** «SmokingBehindTheSupermarket» → «Smoking Behind The Supermarket», para poder buscarlo. */
    private fun separar(s: String) =
        if (' ' in s || s.length < 12) s else s.replace(Regex("""(?<=[\p{Ll}’'])(?=\p{Lu})"""), " ")

    /** Un título sin tildes, signos, espacios ni mayúsculas. */
    fun clave(s: String): String = PedidoIA.normalizar(s.replace('×', 'x')).replace(" ", "")

    private fun claves(titulos: List<String>) = titulos.map(::clave).filter { it.length >= 2 }.toSet()

    sealed interface Lugar {
        data class En(val produccion: Production, val vistas: List<Vista>) : Lugar
        /** Ninguna serie de tu catálogo se llama así. */
        data object NoEsta : Lugar
        /** La serie está, pero no se sabe con seguridad en qué temporada o capítulo cae. */
        data object Dudoso : Lugar
    }

    /** Dónde va ese grupo en tu catálogo. */
    fun ubicar(g: Grupo, franquicias: List<Franchise>, producciones: List<Production>): Lugar {
        val nombres = claves(g.titulos)
        if (g.pelicula) {
            val pelis = producciones.filter { it.kind == Kind.MOVIE }
            val porTitulo = pelis.filter { clave(it.title) in nombres }
            val deSerie = calzan(nombres, franquicias).flatMap { f -> producciones.filter { it.franchiseId == f.id } }
            // El nombre de la serie solo sirve si la serie es esa única película.
            val todas = (porTitulo + deSerie.takeIf { it.size == 1 && it[0].kind == Kind.MOVIE }.orEmpty()).distinctBy { it.id }
                .filter { p -> g.anio == null || p.startDate?.take(4)?.toIntOrNull()?.let { it in g.anio - 1..g.anio + 1 } != false }
            return when (todas.size) { 0 -> Lugar.NoEsta; 1 -> revisar(g, todas[0]); else -> Lugar.Dudoso }
        }
        val series = calzan(nombres, franquicias)
        if (series.isEmpty()) return Lugar.NoEsta
        val f = series.singleOrNull() ?: return Lugar.Dudoso
        return enSerie(g, producciones.filter { it.franchiseId == f.id })
    }

    /** La temporada de ese grupo entre las [producciones] de su serie. */
    fun enSerie(g: Grupo, producciones: List<Production>): Lugar {
        val temporadas = producciones.filter { it.kind == Kind.SEASON }.sortedBy { it.sortOrder }
        if (g.temporada == null) return temporadas.singleOrNull()?.let { revisar(g, it) } ?: Lugar.Dudoso
        // Un especial de un capítulo entre dos temporadas corre la cuenta: si el título dice «Season 2», eso manda.
        val dicen = temporadas.filter { numeroEnTitulo(it.title) == g.temporada }
        val p = when (dicen.size) {
            0 -> temporadas.getOrNull(g.temporada - 1)?.takeIf { numeroEnTitulo(it.title) == null }
            1 -> dicen[0]
            else -> null
        } ?: return Lugar.Dudoso
        return revisar(sinCorrer(g, p, temporadas), p)
    }

    private val NUMERO_EN_TITULO = Regex("""\b(?:(?:Season|Temporada) (\d{1,2})|(\d{1,2})(?:st|nd|rd|th) Season)$""", RegexOption.IGNORE_CASE)
    private fun numeroEnTitulo(t: String): Int? = NUMERO_EN_TITULO.find(t.trim())?.let { m -> m.groupValues.drop(1).first { it.isNotEmpty() }.toInt() }

    /** El 40 de una temporada 2 de 24 capítulos, con 24 en la primera, es el 16: hay sitios que siguen contando de corrido. */
    private fun sinCorrer(g: Grupo, p: Production, temporadas: List<Production>): Grupo {
        val total = p.totalEpisodes?.takeIf { it > 0 } ?: return g
        val antes = temporadas.takeWhile { it.id != p.id }.sumOf { it.totalEpisodes?.takeIf { n -> n > 0 } ?: return g }
        if (antes == 0 || g.vistas.none { it.episodio > total }) return g
        return g.copy(vistas = g.vistas.map { v -> if (v.episodio > total && v.episodio - antes in 1..total) v.copy(episodio = v.episodio - antes) else v }.distinctBy { it.episodio })
    }

    private fun calzan(nombres: Set<String>, franquicias: List<Franchise>) =
        franquicias.filter { f -> (listOf(f.title) + f.altTitles.split(",")).any { clave(it) in nombres } }

    /** Un capítulo que no existe, o visto antes del estreno, dice que el sitio numera distinto: entonces no se toca nada. */
    private fun revisar(g: Grupo, p: Production): Lugar {
        val total = p.totalEpisodes?.takeIf { it > 0 }
        if (total != null && g.vistas.any { it.episodio > total }) return Lugar.Dudoso
        val estreno = p.startDate?.let { d -> intentar { LocalDate.parse(d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull() }
        if (estreno != null && g.vistas.any { it.en < estreno - 2 * DIA }) return Lugar.Dudoso
        return Lugar.En(p, g.vistas)
    }

    /** Lo que AniList encontró, si es sin duda la misma obra: el título exacto y un capítulo que dura parecido. */
    fun elegir(g: Grupo, encontrados: List<List<SourceMedia>>): SourceMedia? {
        val nombres = claves(g.titulos)
        val calzan = encontrados.mapNotNull { grupo ->
            grupo.firstOrNull { m ->
                m.isAnime && (m.format == "MOVIE") == g.pelicula &&
                    (listOfNotNull(m.romaji, m.english, m.native) + m.synonyms).any { clave(it) in nombres } &&
                    (!g.pelicula || (g.anio != null && m.startYear == g.anio)) && duraParecido(g, m.duration)
            }
        }
        return calzan.singleOrNull()
    }

    private fun duraParecido(g: Grupo, minutos: Int?): Boolean {
        val d = g.vistas.map { it.duracion }.filter { it > 0 }.sorted().let { it.getOrNull(it.size / 2) } ?: return true
        if (minutos == null || minutos <= 0) return true
        return d / 60.0 in minutos * 0.6..minutos * 1.5
    }

    /** Cómo queda una temporada con lo visto: el [seguimiento] nuevo (null si no cambia) y las [lineas] del historial. */
    data class Suma(val seguimiento: Tracking?, val lineas: List<Recap.Row>, val saltos: Boolean)

    /**
     * Suma [vistas] con la fecha en que se vio cada una. Solo sube. Lo que dejaste, pausaste o completaste no cambia, y
     * en una repetición cuentan solo los capítulos vistos después de empezarla. Un capítulo suelto más adelante no se marca.
     */
    fun sumar(p: Production, vistas: List<Vista>): Suma {
        val antes = p.tracking
        val quieto = antes?.status in setOf(Status.DROPPED, Status.PAUSED, Status.COMPLETED)
        val total = p.totalEpisodes?.takeIf { it > 0 }
        val enOrden = vistas.filter { it.episodio >= 1 && (total == null || it.episodio <= total) }.sortedBy { it.en }
        val numeros = enOrden.mapTo(HashSet()) { it.episodio }
        var t = antes; var saltos = false
        val lineas = ArrayList<Recap.Row>()
        for (v in enOrden) {
            if (antes?.status == Status.REWATCHING && v.en <= antes.updatedAt) continue
            var paso = Visto.paso(t?.episode ?: 0, v.episodio, numeros)
            // Falta uno del medio, pero de ahí en adelante la seguiste: ese lo viste en otra parte. Uno suelto no alcanza.
            if (paso == Visto.Paso.PREGUNTAR && (v.episodio - 1 in numeros || v.episodio + 1 in numeros)) paso = Visto.Paso.MARCAR
            if (!quieto) when (paso) {
                Visto.Paso.PREGUNTAR -> { saltos = true; continue }
                Visto.Paso.NADA -> {}
                Visto.Paso.MARCAR -> {
                    val d = Marcar.subir(p.copy(tracking = t), v.episodio, Marcar.Origen.AUTOMATICO, true, maxOf(v.en, t?.updatedAt ?: 0L))
                    if (d is Marcar.Decision.Guardar) t = d.nuevo
                }
            }
            val llego = v.episodio <= (t?.episode ?: 0)
            if (llego) lineas += Recap.Row(p.id, if (v.episodio == total && t?.status == Status.COMPLETED) Status.COMPLETED.name else Status.WATCHING.name, v.episodio, v.en)
        }
        return Suma(t.takeIf { it != antes }, lineas, saltos)
    }
}
