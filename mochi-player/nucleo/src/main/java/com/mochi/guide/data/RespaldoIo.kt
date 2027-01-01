package com.mochi.guide.data

import com.mochi.guide.domain.Respaldo
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exportar e importar tu biblioteca (fase 6). Nunca incluye claves. Importar combina: agrega lo que falta, aplica
 * seguimiento donde no había, y lo que choca se informa sin pisarlo.
 */
/** El archivo no se pudo leer como respaldo (no es ZIP/JSON/CSV de Mochi Guide o está dañado). */
class RespaldoIlegible(cause: Throwable) : Exception(cause.message, cause)

class RespaldoIo(private val g: AppGraph) {
    data class Report(
        val applied: Int, val same: Int, val imported: Int, val created: Int,
        val conflicts: List<String>, val failed: List<String>, val imagenes: Int = 0,
    ) {
        val summary: String
            get() = buildString {
                append("✅ ${applied + imported + created} agregadas o actualizadas")
                if (imported > 0) append(" ($imported desde AniList)")
                append(" · $same ya estaban iguales")
                if (imagenes > 0) append(" · $imagenes ${if (imagenes == 1) "portada o logo" else "portadas y logos"}")
                if (conflicts.isNotEmpty()) append("\n⚠️ ${conflicts.size} con otro progreso en este teléfono (se dejó el tuyo): " + conflicts.take(6).joinToString(", ") + if (conflicts.size > 6) "…" else "")
                if (failed.isNotEmpty()) append("\n❌ No se pudieron agregar: " + failed.take(6).joinToString(", "))
            }
    }

    /** Tu biblioteca como filas (una por producción del catálogo). */
    fun entries(): List<Respaldo.Entry> = g.store.productions.map { p ->
        val f = g.store.franchise(p.franchiseId)
        val t = p.tracking
        Respaldo.Entry(
            franchise = f?.title ?: p.title, production = p.title, kind = p.kind.name, anilistId = p.anilistId,
            status = t?.status?.name, episode = t?.episode ?: 0, total = p.totalEpisodes, score = t?.score,
            favorite = t?.favorite == true, notes = t?.notes.orEmpty(), startedAt = t?.startedAt, finishedAt = t?.finishedAt,
            updatedAt = t?.updatedAt ?: 0,
        )
    }

    /** De qué serie o temporada es cada imagen del ZIP (los números internos cambian de un aparato a otro). */
    private fun imagenes(): Pair<JSONObject, List<File>> {
        val archivos = LinkedHashMap<String, File>()
        fun nombre(ruta: String?): String? = ruta?.let(::File)?.takeIf { it.isFile }?.let { archivos[it.name] = it; it.name }
        val filas = g.store.productions.zip(entries())
        val producciones = JSONArray(filas.mapNotNull { (p, e) ->
            nombre(p.coverPath)?.let { JSONObject().put("clave", e.key).put("portada", it).putOpt("tono", p.tint) }
        })
        val franquicias = JSONArray(g.store.franchises.mapNotNull { f ->
            val claves = filas.filter { it.first.franchiseId == f.id }.map { it.second.key }
            val portada = nombre(f.coverPath); val logo = nombre(f.logoPath)
            if (claves.isEmpty() || (portada == null && logo == null)) null
            else JSONObject().put("claves", JSONArray(claves)).putOpt("portada", portada).putOpt("logo", logo).putOpt("tono", f.tint).putOpt("titulo", f.titleColor)
        })
        return JSONObject().put("producciones", producciones).put("franquicias", franquicias) to archivos.values.toList()
    }

    /** [imagenes]: el mapa de imágenes, solo en el ZIP con portadas (la copia de Drive no las lleva). */
    suspend fun toJson(imagenes: JSONObject? = null): String {
        val list = entries()
        val keyById = g.store.productions.zip(list).associate { (p, e) -> p.id to e.key }
        val history = g.store.read { it.history() }
        return JSONObject()
            .put("app", "Mochi Play").put("formato", 1).put("exportado", System.currentTimeMillis())
            .put("apodo", g.prefs.userName).putOpt("imagenes", imagenes)
            .put("entradas", JSONArray(list.map { e ->
                JSONObject().put("franquicia", e.franchise).put("produccion", e.production).put("tipo", e.kind)
                    .putOpt("anilist_id", e.anilistId).putOpt("estado", e.status).put("episodio", e.episode)
                    .putOpt("total", e.total).putOpt("nota", e.score).put("favorito", e.favorite).put("notas", e.notes)
                    .putOpt("empezado", e.startedAt).putOpt("terminado", e.finishedAt).put("actualizado", e.updatedAt)
            }))
            .put("silenciadas", JSONArray(g.store.silenciadas.mapNotNull { keyById[it] }))
            .put("historial", JSONArray(history.mapNotNull { r ->
                keyById[r.productionId]?.let { k -> JSONObject().put("clave", k).put("estado", r.status).put("episodio", r.episode).put("en", r.at) }
            }))
            .toString(1)
    }

    fun toCsv(): String = Respaldo.toCsv(entries().filter { it.tracked })

    /** ZIP completo: datos (JSON), planilla (CSV), un manifiesto y, si quieres, las portadas y los logos. */
    suspend fun writeZip(out: OutputStream, withCovers: Boolean) {
        val (mapa, archivos) = if (withCovers) imagenes() else null to emptyList<File>()
        val json = toJson(mapa)
        ZipOutputStream(out).use { z ->
            fun put(name: String, bytes: ByteArray) { z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() }
            put("manifest.json", JSONObject().put("app", "Mochi Play").put("formato", 1).put("contenido", JSONArray(listOf("datos.json", "biblioteca.csv") + if (withCovers) listOf("portadas/") else emptyList()))
                .toString(1).toByteArray())
            put("datos.json", json.toByteArray())
            put("biblioteca.csv", ("﻿" + toCsv()).toByteArray())
            archivos.forEach { f -> if (f.isFile) put("portadas/${f.name}", f.readBytes()) }
        }
    }

    private data class Parsed(val entries: List<Respaldo.Entry>, val history: List<Triple<String, Pair<String, Int>, Long>>, val imagenes: JSONObject? = null, val silenciadas: List<String> = emptyList())

    private fun parseJson(text: String): Parsed {
        val o = JSONObject(text)
        val arr = o.optJSONArray("entradas") ?: JSONArray()
        val entries = (0 until arr.length()).mapNotNull { i ->
            val e = arr.optJSONObject(i) ?: return@mapNotNull null
            Respaldo.Entry(
                franchise = e.optString("franquicia"), production = e.optString("produccion"), kind = e.optString("tipo", "SEASON"),
                anilistId = if (e.has("anilist_id")) e.optInt("anilist_id") else null,
                status = e.optString("estado").takeIf { e.has("estado") && it.isNotBlank() }, episode = e.optInt("episodio"),
                total = if (e.has("total")) e.optInt("total") else null, score = if (e.has("nota")) e.optInt("nota") else null,
                favorite = e.optBoolean("favorito"), notes = e.optString("notas"),
                startedAt = if (e.has("empezado")) e.optLong("empezado") else null,
                finishedAt = if (e.has("terminado")) e.optLong("terminado") else null,
                updatedAt = e.optLong("actualizado"),
            )
        }
        val h = o.optJSONArray("historial") ?: JSONArray()
        val history = (0 until h.length()).mapNotNull { i ->
            val r = h.optJSONObject(i) ?: return@mapNotNull null
            Triple(r.optString("clave"), r.optString("estado") to r.optInt("episodio"), r.optLong("en"))
        }
        val s = o.optJSONArray("silenciadas") ?: JSONArray()
        return Parsed(entries, history, o.optJSONObject("imagenes"), (0 until s.length()).map { s.optString(it) })
    }

    private fun parse(bytes: ByteArray): Parsed {
        if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            var json: String? = null
            var csv: String? = null
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    when (e.name) {
                        "datos.json" -> json = texto(z)
                        "biblioteca.csv" -> csv = texto(z)
                    }
                }
            }
            json?.let { return parseJson(it) }
            csv?.let { return Parsed(Respaldo.fromCsv(it), emptyList()) }
            throw IllegalArgumentException("El ZIP no tiene datos de Mochi Play ni de Mochi Guide")
        }
        val text = bytes.toString(Charsets.UTF_8).trimStart('﻿', ' ', '\n', '\r')
        return if (text.startsWith("{")) parseJson(text) else Parsed(Respaldo.fromCsv(text), emptyList())
    }

    private fun localProduction(e: Respaldo.Entry): Production? = g.store.productions.firstOrNull { p ->
        if (e.anilistId != null) p.anilistId == e.anilistId || p.parts.any { it.anilistId == e.anilistId }
        else g.store.franchise(p.franchiseId)?.title.equals(e.franchise, true) && p.title.equals(e.production, true)
    }

    private fun trackingOf(e: Respaldo.Entry, total: Int?): Tracking {
        val now = System.currentTimeMillis()
        return Tracking(
            status = Status.parse(e.status), episode = if (total != null) e.episode.coerceAtMost(total) else e.episode,
            score = e.score, notes = e.notes, favorite = e.favorite, startedAt = e.startedAt, finishedAt = e.finishedAt,
            updatedAt = e.updatedAt.takeIf { it > 0 } ?: now,
        )
    }

    /** Importa un respaldo (ZIP, JSON o CSV) combinándolo con lo que ya tienes. [yaEstaban]: recuerda las series que había al primer intento, por si se corta. */
    suspend fun import(bytes: ByteArray, yaEstaban: ((Set<Long>) -> Set<Long>)? = null, onProgress: (texto: String, hecho: Int, total: Int) -> Unit = { _, _, _ -> }): Report {
        // Si no se puede leer, el archivo no sirve (no es un respaldo): se distingue de un error a mitad de camino.
        val parsed = try { parse(bytes) } catch (e: Exception) { throw RespaldoIlegible(e) }
        g.store.refresh()
        val deAntes = g.store.franchises.map { it.id }.toSet().let { yaEstaban?.invoke(it) ?: it }
        // Primero lo que estás viendo y lo último que tocaste (es lo primero que vas a buscar); después el resto.
        val plan = Respaldo.ordenImportar(Respaldo.plan(entries(), parsed.entries))
        var applied = 0; var same = 0; var imported = 0; var created = 0
        val conflicts = ArrayList<String>(); val failed = ArrayList<String>()
        val restoredKeys = HashMap<String, Long>()
        plan.forEachIndexed { i, step ->
            val b = step.backup
            onProgress("${i + 1} de ${plan.size} · ${b.franchise}", i, plan.size)
            try {
                when (step.action) {
                    Respaldo.Action.SKIP -> {}
                    Respaldo.Action.SAME -> same++
                    Respaldo.Action.CONFLICT -> conflicts += "${b.franchise} · ${b.production}"
                    Respaldo.Action.APPLY -> {
                        val p = localProduction(b) ?: error("no encontrada")
                        g.biblioteca.restaurar(p.id, trackingOf(b, p.totalEpisodes), soloSiVacio = false)
                        restoredKeys[b.key] = p.id; applied++
                    }
                    Respaldo.Action.IMPORT_REMOTE -> {
                        // Si otra temporada de la misma serie ya la trajo, no se vuelve a armar la franquicia entera
                        // (antes se pedía a AniList una vez por temporada: era lo que más tardaba).
                        val ya = localProduction(b)
                        if (ya == null) { g.sync.importById(b.anilistId!!); g.store.refresh() }
                        val p = ya ?: localProduction(b) ?: error("AniList no la devolvió")
                        g.biblioteca.restaurar(p.id, trackingOf(b, p.totalEpisodes), soloSiVacio = true)
                        restoredKeys[b.key] = p.id; imported++
                    }
                    Respaldo.Action.CREATE_MANUAL -> {
                        val fid = g.store.franchises.firstOrNull { it.title.equals(b.franchise, true) }?.id
                            ?: g.store.write { it.addFranchise(b.franchise, "", "") }
                        val kind = runCatching { Kind.valueOf(b.kind) }.getOrDefault(Kind.SEASON)
                        val pid = g.store.write { it.addProduction(fid, kind, b.production, b.total, Relation.ORIGINAL, null) }
                        g.biblioteca.restaurar(pid, trackingOf(b, b.total), soloSiVacio = false)
                        restoredKeys[b.key] = pid; created++
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                failed += "${b.franchise} · ${b.production}"
            }
        }
        // Historial (para el Recap) de lo que se restauró recién.
        // Sin repetir: la línea que deja restaurar el seguimiento suele venir también en el respaldo.
        g.biblioteca.restaurarHistorial(parsed.history.mapNotNull { (key, se, at) ->
            restoredKeys[key]?.let { pid -> com.mochi.guide.domain.Recap.Row(pid, se.first, se.second, at) }
        })
        parsed.silenciadas.forEach { k -> restoredKeys[k]?.let { g.biblioteca.silenciar(it, true) } }
        g.store.refresh()
        val porClave = parsed.entries.associateBy { it.key }
        val puestas = parsed.imagenes?.let { mapa ->
            onProgress("Portadas y logos", plan.size, plan.size)
            restaurarImagenes(bytes, mapa, deAntes) { clave -> restoredKeys[clave]?.let(g.store::production) ?: porClave[clave]?.let(::localProduction) }
        } ?: 0
        return Report(applied, same, imported, created, conflicts, failed, puestas)
    }

    /** Lo que hay que hacer con una imagen del ZIP: guardarla con ese nombre y anotarla donde va. */
    private class Destino(val nombre: String, val vieja: String?, val anotar: (Db, String) -> Unit)

    /**
     * Pone las portadas y logos del ZIP. El nombre de cada archivo solo sirve para buscarlo en el mapa: nunca se usa como
     * ruta. Una imagen dañada o enorme se salta y lo demás sigue. Devuelve cuántas puso.
     */
    private suspend fun restaurarImagenes(zip: ByteArray, mapa: JSONObject, deAntes: Set<Long>, local: (String) -> Production?): Int {
        val destinos = HashMap<String, MutableList<Destino>>()
        fun JSONArray.objetos() = (0 until length()).mapNotNull { optJSONObject(it) }
        fun JSONObject.color(k: String) = if (has(k)) optInt(k) else null
        fun pedir(archivo: String, d: Destino) { destinos.getOrPut(archivo) { ArrayList() } += d }
        mapa.optJSONArray("producciones")?.objetos()?.forEach { o ->
            val p = local(o.optString("clave")) ?: return@forEach
            val archivo = o.optString("portada")
            if (Respaldo.tocaImagen(p.coverPath?.let { File(it).name }, archivo, nueva = false)) {
                // El prefijo dice si la elegiste a mano: se conserva para que nada la cambie sola después.
                val nombre = if (!Respaldo.aMano(archivo) && p.anilistId != null) "p${p.anilistId}" else "m${p.id}"
                pedir(archivo, Destino(nombre, p.coverPath) { db, ruta -> db.setProductionCover(p.id, ruta, o.color("tono")) })
            }
        }
        mapa.optJSONArray("franquicias")?.objetos()?.forEach { o ->
            val claves = o.optJSONArray("claves") ?: return@forEach
            val fid = (0 until claves.length()).firstNotNullOfOrNull { local(claves.optString(it)) }?.franchiseId ?: return@forEach
            val f = g.store.franchise(fid) ?: return@forEach
            val nueva = fid !in deAntes
            fun prefijo(archivo: String) = if (Respaldo.aMano(archivo)) "mf$fid" else "f$fid"
            o.optString("portada").takeIf { it.isNotEmpty() && Respaldo.tocaImagen(f.coverPath?.let { r -> File(r).name }, it, nueva) }
                ?.let { pedir(it, Destino(prefijo(it), f.coverPath) { db, ruta -> db.setCover(fid, ruta, o.color("tono"), o.color("titulo")) }) }
            o.optString("logo").takeIf { it.isNotEmpty() && Respaldo.tocaImagen(f.logoPath?.let { r -> File(r).name }, it, nueva) }
                ?.let { pedir(it, Destino("logo-" + prefijo(it), f.logoPath) { db, ruta -> db.setLogo(fid, ruta) }) }
        }
        if (destinos.isEmpty()) return 0
        val puestas = ArrayList<Pair<Destino, String>>()
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val van = destinos.remove(e.name.removePrefix("portadas/")) ?: continue
                val datos = leerHasta(z, MAX_IMAGEN) ?: continue
                van.forEach { d -> g.covers.restaurar(datos, d.nombre)?.let { puestas += d to it } }
            }
        }
        if (puestas.isEmpty()) return 0
        g.store.write { db -> puestas.forEach { (d, ruta) -> d.anotar(db, ruta) } }
        g.store.refresh()
        // La automática que se reemplazó se borra, si de verdad ya no la usa nadie.
        val enUso = g.store.franchises.flatMap { listOf(it.coverPath, it.logoPath) } + g.store.productions.map { it.coverPath }
        puestas.mapNotNull { it.first.vieja }.filter { it !in enUso }.forEach { File(it).delete() }
        return puestas.size
    }

    private fun texto(z: java.io.InputStream): String =
        (leerHasta(z, MAX_DATOS) ?: throw IllegalArgumentException("El respaldo es demasiado grande")).toString(Charsets.UTF_8)

    /** null si pasa de [max]: una imagen nuestra nunca pesa tanto. */
    private fun leerHasta(z: java.io.InputStream, max: Int): ByteArray? {
        val b = java.io.ByteArrayOutputStream(); val parte = ByteArray(16 * 1024)
        while (true) {
            val r = z.read(parte)
            if (r < 0) return b.toByteArray()
            if (b.size() + r > max) return null
            b.write(parte, 0, r)
        }
    }

    private companion object { const val MAX_IMAGEN = 6 * 1024 * 1024; const val MAX_DATOS = 40 * 1024 * 1024 }
}
