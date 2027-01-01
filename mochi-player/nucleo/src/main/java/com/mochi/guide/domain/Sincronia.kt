package com.mochi.guide.domain

import java.security.MessageDigest

/**
 * Cómo se unen dos bibliotecas (celular y tele) sin que una borre a la otra. Funciones puras, pruebas en SincroniaTest.
 *
 * Cada dato lleva su sello: cuándo lo cambiaste. Gana el sello más nuevo; con el mismo sello, un orden fijo (el capítulo
 * más alto primero). Por eso da lo mismo quién empiece, cuántas veces se repita o si un aparato estuvo días apagado:
 * los dos terminan iguales. Lo anterior a la sincronización no tiene sello (0): ahí gana el capítulo más avanzado.
 * Progreso y opinión van por separado: poner una nota en la tele no pisa el capítulo que marcaste en el celular.
 */
object Sincronia {
    /** [estado] null = lo quitaste de tu biblioteca. */
    data class Progreso(val estado: String?, val episodio: Int, val empezado: Long?, val terminado: Long?, val actualizado: Long, val at: Long)
    data class Opinion(val nota: Int?, val favorito: Boolean, val notas: String, val at: Long)

    /** Una producción con tu seguimiento. Los nombres solo sirven para crearla a mano si no es de AniList. */
    data class Obra(
        val clave: String, val franquicia: String, val produccion: String, val tipo: String, val anilistId: Int?, val total: Int?,
        val progreso: Progreso, val opinion: Opinion,
    )

    /** Una línea de tu historial (Tu Recap). */
    data class Linea(val clave: String, val estado: String, val episodio: Int, val en: Long) {
        val id: String get() = "$clave|$estado|$episodio|$en"
    }

    /** El ✓ de un capítulo en un sitio. [si] false = lo desmarcaste. */
    data class VistoSitio(val serie: String, val numero: String, val si: Boolean, val at: Long) {
        val id: String get() = "$serie|$numero"
    }

    data class Mal(val serie: String, val mal: Long, val at: Long)

    /** Una serie de la que no quieres avisos. [si] false = los volviste a poner. */
    data class Silencio(val clave: String, val si: Boolean, val at: Long)

    /** Algo de «Seguir viendo». [datos]: sus campos tal como se guardan (JSON). Vacío = lo quitaste. */
    data class Reciente(val url: String, val datos: String, val at: Long) { val quitado: Boolean get() = datos.isEmpty() }

    data class Foto(
        val obras: Map<String, Obra> = emptyMap(),
        val historial: Set<Linea> = emptySet(),
        /** Líneas del historial que deshiciste (su [Linea.id]). */
        val deshechas: Set<String> = emptySet(),
        val vistos: Map<String, VistoSitio> = emptyMap(),
        val mal: Map<String, Mal> = emptyMap(),
        val recientes: Map<String, Reciente> = emptyMap(),
        /** Desde enero de 2027. Un aparato con una versión anterior no los manda ni los mira. */
        val silencios: Map<String, Silencio> = emptyMap(),
    )

    private val ordenProgreso = compareBy<Progreso>({ it.at }, { it.estado != null }, { it.episodio }, { it.actualizado }, { it.estado.orEmpty() },
        { it.terminado ?: 0L }, { it.empezado ?: 0L })
    private val ordenOpinion = compareBy<Opinion>({ it.at }, { it.nota ?: 0 }, { it.favorito }, { it.notas })
    private val ordenVisto = compareBy<VistoSitio>({ it.at }, { it.si })
    private val ordenMal = compareBy<Mal>({ it.at }, { it.mal })
    private val ordenSilencio = compareBy<Silencio>({ it.at }, { it.si })
    private val ordenReciente = compareBy<Reciente>({ it.at }, { it.datos })

    fun gana(a: Progreso, b: Progreso): Progreso = maxOf(a, b, ordenProgreso)
    fun gana(a: Opinion, b: Opinion): Opinion = maxOf(a, b, ordenOpinion)

    fun unir(a: Obra, b: Obra): Obra = a.copy(progreso = gana(a.progreso, b.progreso), opinion = gana(a.opinion, b.opinion))

    private fun <K, V> juntar(a: Map<K, V>, b: Map<K, V>, f: (V, V) -> V): Map<K, V> =
        LinkedHashMap(a).also { r -> b.forEach { (k, v) -> r[k] = r[k]?.let { f(it, v) } ?: v } }

    fun unir(a: Foto, b: Foto): Foto {
        val deshechas = a.deshechas + b.deshechas
        return Foto(
            obras = juntar(a.obras, b.obras, ::unir),
            historial = (a.historial + b.historial).filterTo(LinkedHashSet()) { it.id !in deshechas },
            deshechas = deshechas,
            vistos = juntar(a.vistos, b.vistos) { x, y -> maxOf(x, y, ordenVisto) },
            mal = juntar(a.mal, b.mal) { x, y -> maxOf(x, y, ordenMal) },
            recientes = juntar(a.recientes, b.recientes) { x, y -> maxOf(x, y, ordenReciente) },
            silencios = juntar(a.silencios, b.silencios) { x, y -> maxOf(x, y, ordenSilencio) },
        )
    }

    /** El sello de un cambio de ahora: siempre más nuevo que el anterior, aunque el reloj se haya atrasado. */
    fun sello(ahora: Long, anterior: Long): Long = maxOf(ahora, anterior + 1)

    /** Resumen corto: si los dos aparatos tienen el mismo, no hay nada que mandar. Los nombres no cuentan (cambian de un aparato a otro). */
    fun huella(f: Foto): String {
        val lineas = ArrayList<String>()
        fun linea(vararg x: Any?) { lineas += x.joinToString("\u0001") { it?.toString() ?: "" } }
        f.obras.values.forEach { o ->
            val p = o.progreso; val q = o.opinion
            linea("o", o.clave, p.estado, p.episodio, p.empezado, p.terminado, p.actualizado, p.at, q.nota, q.favorito, q.notas, q.at)
        }
        f.historial.forEach { linea("h", it.id) }
        f.deshechas.forEach { linea("d", it) }
        f.vistos.values.forEach { linea("v", it.id, it.si, it.at) }
        f.mal.values.forEach { linea("m", it.serie, it.mal, it.at) }
        f.recientes.values.forEach { linea("r", it.url, it.at, it.datos) }
        f.silencios.values.forEach { linea("s", it.clave, it.si, it.at) }
        val md = MessageDigest.getInstance("SHA-256")
        lineas.sorted().forEach { md.update(it.toByteArray()); md.update(0) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ───────── Lo que llega de otro aparato se revisa entero antes de usarlo ─────────

    private const val DIA = 86_400_000L
    private val ESTADOS = setOf("WATCHING", "PENDING", "PAUSED", "COMPLETED", "DROPPED", "REWATCHING")

    /** Saca lo que no tiene sentido (estados inventados, fechas del futuro, textos enormes). [ahora]: la hora de este aparato. */
    fun limpiar(f: Foto, ahora: Long): Foto {
        fun fecha(x: Long) = x in 0..(ahora + DIA)
        fun fechaONada(x: Long?) = x == null || fecha(x)
        fun clave(s: String) = s.length in 1..600
        return Foto(
            obras = f.obras.filter { (k, o) ->
                val p = o.progreso; val q = o.opinion
                k == o.clave && clave(k) && (if (o.anilistId != null) o.anilistId > 0 && k == "al:${o.anilistId}" else k.startsWith("t:")) &&
                    (p.estado == null || p.estado in ESTADOS) && p.episodio in 0..100_000 &&
                    fecha(p.at) && fecha(p.actualizado) && fechaONada(p.empezado) && fechaONada(p.terminado) &&
                    (q.nota == null || q.nota in 1..10) && q.notas.length <= 20_000 && fecha(q.at) &&
                    o.franquicia.length <= 300 && o.produccion.length <= 300 && (o.total == null || o.total in 1..100_000)
            },
            historial = f.historial.filterTo(LinkedHashSet()) { clave(it.clave) && it.estado in ESTADOS && it.episodio in 0..100_000 && fecha(it.en) },
            deshechas = f.deshechas.filterTo(LinkedHashSet()) { it.length <= 700 },
            vistos = f.vistos.filter { (k, v) -> k == v.id && v.serie.length in 1..300 && v.numero.matches(Regex("""\d{1,5}(\.\d{1,2})?""")) && fecha(v.at) },
            mal = f.mal.filter { (k, m) -> k == m.serie && k.length in 1..300 && m.mal in 1..10_000_000 && fecha(m.at) },
            recientes = f.recientes.filter { (k, r) -> k == r.url && k.length <= 2_000 && r.datos.length <= 8_000 && fecha(r.at) },
            silencios = f.silencios.filter { (k, s) -> k == s.clave && clave(k) && fecha(s.at) },
        )
    }
}
