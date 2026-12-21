package com.mochi.guide.domain

/**
 * Respaldo de Mochi Guide (funciones puras, pruebas en RespaldoTest): una fila por producción con tu seguimiento,
 * CSV para editar a mano y el plan para combinar un respaldo con lo que ya hay sin pisar nada en silencio.
 */
object Respaldo {
    data class Entry(
        val franchise: String,
        val production: String,
        val kind: String,
        val anilistId: Int?,
        val status: String?,
        val episode: Int,
        val total: Int?,
        val score: Int?,
        val favorite: Boolean,
        val notes: String,
        val startedAt: Long? = null,
        val finishedAt: Long? = null,
        val updatedAt: Long = 0,
    ) {
        /** Cómo se reconoce la misma producción en otro teléfono: por AniList o, si es manual, por los nombres. */
        val key: String get() = clave(anilistId, franchise, production)
        val tracked: Boolean get() = status != null
        fun sameTracking(o: Entry) = status == o.status && episode == o.episode && score == o.score && favorite == o.favorite && notes == o.notes
    }

    /** La clave de una producción, igual en todos tus aparatos (los números internos cambian de uno a otro). */
    fun clave(anilistId: Int?, franquicia: String, produccion: String): String =
        anilistId?.let { "al:$it" } ?: "t:${franquicia.trim().lowercase()}|${produccion.trim().lowercase()}"

    enum class Action { APPLY, SAME, CONFLICT, IMPORT_REMOTE, CREATE_MANUAL, SKIP }

    data class Step(val action: Action, val backup: Entry, val local: Entry?)

    /**
     * Qué hacer con cada fila del respaldo:
     *  - si no la tenés: se agrega (de AniList si tiene ID, o a mano);
     *  - si la tenés sin seguimiento: se aplica el del respaldo;
     *  - si la tenés con el mismo seguimiento: nada;
     *  - si la tenés con OTRO seguimiento: conflicto (se deja lo tuyo y se informa). Nunca gana «el episodio más alto».
     */
    /**
     * Orden para importar: primero lo que estás viendo («Viendo», «Repetición»), después «En pausa» y «Pendiente», y el
     * resto; dentro de cada grupo, lo último que tocaste primero (es lo primero que vas a buscar).
     */
    fun ordenImportar(steps: List<Step>): List<Step> = steps.sortedWith(
        compareBy<Step> {
            when (it.backup.status) {
                "WATCHING", "REWATCHING" -> 0
                "PAUSED", "PENDING" -> 1
                else -> 2
            }
        }.thenByDescending { it.backup.updatedAt },
    )

    fun plan(local: List<Entry>, backup: List<Entry>): List<Step> {
        val byKey = local.associateBy { it.key }
        return backup.distinctBy { it.key }.map { b ->
            val l = byKey[b.key]
            when {
                l == null && !b.tracked -> Step(Action.SKIP, b, null)
                l == null -> Step(if (b.anilistId != null) Action.IMPORT_REMOTE else Action.CREATE_MANUAL, b, null)
                !b.tracked -> Step(Action.SKIP, b, l)
                !l.tracked -> Step(Action.APPLY, b, l)
                l.sameTracking(b) -> Step(Action.SAME, b, l)
                else -> Step(Action.CONFLICT, b, l)
            }
        }
    }

    // ───────── Portadas y logos ─────────
    /**
     * ¿Se pone la imagen del respaldo? Se reconoce de dónde salió cada una por su nombre: «m…» o «logo-m…» la elegiste a
     * mano; las demás las bajó la app. [local]: el archivo que hay ahora (null = ninguno). [nueva]: la serie llegó recién con este respaldo, así
     * que lo que tiene es lo automático. Una imagen que ya elegiste en este aparato nunca se pisa.
     */
    fun tocaImagen(local: String?, respaldo: String, nueva: Boolean): Boolean = when {
        local == null -> true
        nueva -> !aMano(local)
        else -> aMano(respaldo) && !aMano(local)
    }

    /** ¿Ese archivo lo eligió una persona? */
    fun aMano(archivo: String): Boolean = archivo.removePrefix("logo-").startsWith("m")

    // ───────── CSV ─────────
    val HEADER = listOf("franquicia", "produccion", "tipo", "anilist_id", "estado", "episodio", "total", "nota", "favorito", "notas")

    private fun cell(v: String): String = if (v.any { it == ',' || it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    fun toCsv(entries: List<Entry>): String = buildString {
        append(HEADER.joinToString(",")).append("\r\n")
        entries.forEach { e ->
            append(listOf(
                e.franchise, e.production, e.kind, e.anilistId?.toString().orEmpty(), e.status.orEmpty(),
                e.episode.toString(), e.total?.toString().orEmpty(), e.score?.toString().orEmpty(),
                if (e.favorite) "si" else "no", e.notes,
            ).joinToString(",") { cell(it) }).append("\r\n")
        }
    }

    /** Filas de un CSV (con comillas, comas y saltos de línea dentro de comillas). */
    fun parseCsvRows(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        val t = text.removePrefix("﻿")
        while (i < t.length) {
            val c = t[i]
            when {
                quoted && c == '"' && i + 1 < t.length && t[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && (c == ',' || c == ';') -> { row += sb.toString(); sb.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < t.length && t[i + 1] == '\n') i++
                    row += sb.toString(); sb.clear()
                    if (row.any { it.isNotBlank() }) rows += row
                    row = ArrayList()
                }
                else -> sb.append(c)
            }
            i++
        }
        row += sb.toString()
        if (row.any { it.isNotBlank() }) rows += row
        return rows
    }

    /** Estado desde el CSV: el nombre interno (WATCHING) o la palabra en español (Viendo). */
    fun parseStatus(s: String): String? {
        val v = s.trim().lowercase()
        if (v.isEmpty()) return null
        return when (v) {
            "watching", "viendo" -> "WATCHING"
            "pending", "pendiente" -> "PENDING"
            "paused", "en pausa", "pausa" -> "PAUSED"
            "completed", "completado", "terminado" -> "COMPLETED"
            "dropped", "abandonado" -> "DROPPED"
            "rewatching", "repetición", "repeticion" -> "REWATCHING"
            else -> null
        }
    }

    /** Entradas desde un CSV con encabezado (las columnas se buscan por nombre; faltar algunas está bien). */
    fun fromCsv(text: String): List<Entry> {
        val rows = parseCsvRows(text)
        if (rows.isEmpty()) return emptyList()
        val head = rows.first().map { it.trim().lowercase() }
        fun idx(n: String) = head.indexOf(n)
        val cols = HEADER.associateWith { idx(it) }
        return rows.drop(1).mapNotNull { r ->
            fun get(n: String) = cols[n]?.takeIf { it >= 0 }?.let { r.getOrNull(it) }?.trim().orEmpty()
            val fr = get("franquicia")
            val pr = get("produccion").ifBlank { fr }
            if (fr.isBlank() && get("anilist_id").isBlank()) return@mapNotNull null
            Entry(
                franchise = fr, production = pr, kind = get("tipo").ifBlank { "SEASON" },
                anilistId = get("anilist_id").toIntOrNull(), status = parseStatus(get("estado")),
                episode = get("episodio").toIntOrNull()?.coerceAtLeast(0) ?: 0, total = get("total").toIntOrNull(),
                score = get("nota").toIntOrNull()?.coerceIn(1, 10),
                favorite = get("favorito").lowercase() in setOf("si", "sí", "true", "1", "x", "⭐"),
                notes = get("notas"),
            )
        }
    }
}
