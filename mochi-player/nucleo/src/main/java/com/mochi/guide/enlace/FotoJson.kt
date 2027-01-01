package com.mochi.guide.enlace

import com.mochi.guide.domain.Sincronia
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** La biblioteca como viaja de un aparato a otro: JSON comprimido, en filas cortas para que pese poco. Nunca lleva claves. */
internal object FotoJson {
    private const val MAX = 48 * 1024 * 1024

    fun escribir(f: Sincronia.Foto): ByteArray {
        fun fila(vararg x: Any?) = JSONArray().also { a -> x.forEach { a.put(it ?: JSONObject.NULL) } }
        val j = JSONObject()
            .put("obras", JSONArray(f.obras.values.map { o ->
                val p = o.progreso; val q = o.opinion
                fila(o.clave, o.franquicia, o.produccion, o.tipo, o.anilistId, o.total, p.estado, p.episodio, p.empezado, p.terminado, p.actualizado, p.at, q.nota, q.favorito, q.notas, q.at)
            }))
            .put("historial", JSONArray(f.historial.map { fila(it.clave, it.estado, it.episodio, it.en) }))
            .put("deshechas", JSONArray(f.deshechas.toList()))
            .put("en_sitio", JSONArray(f.vistos.values.map { fila(it.serie, it.numero, it.si, it.at) }))
            .put("mal", JSONArray(f.mal.values.map { fila(it.serie, it.mal, it.at) }))
            .put("recientes", JSONArray(f.recientes.values.map { fila(it.url, it.datos, it.at) }))
            .put("silencios", JSONArray(f.silencios.values.map { fila(it.clave, it.si, it.at) }))
        val b = ByteArrayOutputStream()
        GZIPOutputStream(b).use { it.write(j.toString().toByteArray()) }
        return b.toByteArray()
    }

    /** Una fila que no se entiende se salta; si el conjunto no es de la app, lanza. */
    fun leer(datos: ByteArray): Sincronia.Foto {
        val texto = GZIPInputStream(ByteArrayInputStream(datos)).use { z ->
            val b = ByteArrayOutputStream(); val parte = ByteArray(32 * 1024)
            while (true) { val n = z.read(parte); if (n < 0) break; if (b.size() + n > MAX) throw java.io.IOException("demasiado grande"); b.write(parte, 0, n) }
            b.toString("UTF-8")
        }
        val j = JSONObject(texto)
        fun <T> filas(k: String, f: (JSONArray) -> T): List<T> {
            val a = j.getJSONArray(k)
            return (0 until a.length()).mapNotNull { i -> try { f(a.getJSONArray(i)) } catch (e: org.json.JSONException) { null } }
        }
        fun JSONArray.l(i: Int): Long? = if (isNull(i)) null else getLong(i)
        fun JSONArray.n(i: Int): Int? = if (isNull(i)) null else getInt(i)
        fun JSONArray.s(i: Int): String? = if (isNull(i)) null else getString(i)
        return Sincronia.Foto(
            obras = filas("obras") { a ->
                Sincronia.Obra(
                    a.getString(0), a.getString(1), a.getString(2), a.getString(3), a.n(4), a.n(5),
                    Sincronia.Progreso(a.s(6), a.getInt(7), a.l(8), a.l(9), a.getLong(10), a.getLong(11)),
                    Sincronia.Opinion(a.n(12), a.getBoolean(13), a.getString(14), a.getLong(15)),
                )
            }.associateBy { it.clave },
            historial = filas("historial") { a -> Sincronia.Linea(a.getString(0), a.getString(1), a.getInt(2), a.getLong(3)) }.toSet(),
            deshechas = j.getJSONArray("deshechas").let { a -> (0 until a.length()).mapTo(HashSet()) { a.getString(it) } },
            vistos = filas("en_sitio") { a -> Sincronia.VistoSitio(a.getString(0), a.getString(1), a.getBoolean(2), a.getLong(3)) }.associateBy { it.id },
            mal = filas("mal") { a -> Sincronia.Mal(a.getString(0), a.getLong(1), a.getLong(2)) }.associateBy { it.serie },
            recientes = filas("recientes") { a -> Sincronia.Reciente(a.getString(0), a.getString(1), a.getLong(2)) }.associateBy { it.url },
            // No viene de una versión anterior a enero de 2027.
            silencios = if (!j.has("silencios")) emptyMap() else filas("silencios") { a -> Sincronia.Silencio(a.getString(0), a.getBoolean(1), a.getLong(2)) }.associateBy { it.clave },
        )
    }
}
