package com.mochi.guide.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.mochi.guide.domain.RemoteFranchise
import com.mochi.guide.domain.RemoteProduction
import com.mochi.guide.domain.Respaldo
import com.mochi.guide.domain.Sincronia

/**
 * Base local (fuente principal de datos, «local-first»).
 * Fase 1: SQLite directo, sin generación de código.
 */
class Db(context: Context) : SQLiteOpenHelper(context, "anime.db", null, 11) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE franchise (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                alt_titles TEXT NOT NULL DEFAULT '',
                synopsis TEXT NOT NULL DEFAULT '',
                cover_path TEXT,
                tint INTEGER,
                title_color INTEGER,
                logo_path TEXT,
                anilist_id INTEGER,
                synced_at INTEGER,
                genres TEXT NOT NULL DEFAULT '',
                tmdb_id INTEGER,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE production (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                franchise_id INTEGER NOT NULL REFERENCES franchise(id) ON DELETE CASCADE,
                kind TEXT NOT NULL,
                title TEXT NOT NULL,
                sort_order INTEGER NOT NULL,
                total_episodes INTEGER,
                relation TEXT NOT NULL,
                related_to INTEGER,
                cover_path TEXT,
                tint INTEGER,
                anilist_id INTEGER,
                start_date TEXT,
                season TEXT,
                airing_status TEXT,
                next_airing_at INTEGER,
                next_episode INTEGER,
                synopsis TEXT NOT NULL DEFAULT '',
                parts TEXT,
                studios TEXT NOT NULL DEFAULT '',
                age_rating TEXT)"""
        )
        db.execSQL("CREATE INDEX production_franchise ON production(franchise_id)")
        db.execSQL("CREATE INDEX production_anilist ON production(anilist_id)")
        createEpisodes(db)
        createExternalIds(db)
        createScores(db)
        createVistosSitio(db)
        createSincronia(db)
        db.execSQL(
            """CREATE TABLE tracking (
                production_id INTEGER PRIMARY KEY REFERENCES production(id) ON DELETE CASCADE,
                status TEXT NOT NULL,
                episode INTEGER NOT NULL,
                score INTEGER,
                notes TEXT NOT NULL DEFAULT '',
                favorite INTEGER NOT NULL DEFAULT 0,
                started_at INTEGER,
                finished_at INTEGER,
                updated_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                production_id INTEGER NOT NULL REFERENCES production(id) ON DELETE CASCADE,
                status TEXT NOT NULL,
                episode INTEGER NOT NULL,
                at INTEGER NOT NULL)"""
        )
    }

    /** Migraciones: cada versión agrega lo suyo sin borrar datos. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE franchise ADD COLUMN title_color INTEGER")
            db.execSQL("ALTER TABLE franchise ADD COLUMN logo_path TEXT")
            db.execSQL("ALTER TABLE production ADD COLUMN related_to INTEGER")
            db.execSQL("ALTER TABLE production ADD COLUMN cover_path TEXT")
            db.execSQL("ALTER TABLE production ADD COLUMN tint INTEGER")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE franchise ADD COLUMN anilist_id INTEGER")
            db.execSQL("ALTER TABLE franchise ADD COLUMN synced_at INTEGER")
            db.execSQL("ALTER TABLE franchise ADD COLUMN genres TEXT NOT NULL DEFAULT ''")
            for (col in listOf("anilist_id INTEGER", "start_date TEXT", "season TEXT", "airing_status TEXT",
                "next_airing_at INTEGER", "next_episode INTEGER")) {
                db.execSQL("ALTER TABLE production ADD COLUMN $col")
            }
            db.execSQL("CREATE INDEX IF NOT EXISTS production_anilist ON production(anilist_id)")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE franchise ADD COLUMN tmdb_id INTEGER")
            db.execSQL("ALTER TABLE production ADD COLUMN synopsis TEXT NOT NULL DEFAULT ''")
            createEpisodes(db)
            // Lo importado antes se vuelve a pedir al abrirlo, para separar temporadas de extras.
            db.execSQL("UPDATE franchise SET synced_at = 0 WHERE anilist_id IS NOT NULL")
        }
        if (oldVersion in 4..5) {
            // Los episodios guardados antes se alineaban por temporada de TMDB y algunos quedaron cruzados.
            db.execSQL("DELETE FROM episode")
        }
        if (oldVersion < 8) {
            if (oldVersion >= 5) {
                runCatching { db.execSQL("ALTER TABLE production ADD COLUMN studios TEXT NOT NULL DEFAULT ''") }
                runCatching { db.execSQL("ALTER TABLE production ADD COLUMN age_rating TEXT") }
            }
            createScores(db)
        }
        if (oldVersion < 7) {
            if (oldVersion >= 4) {
                runCatching { db.execSQL("ALTER TABLE episode ADD COLUMN source TEXT NOT NULL DEFAULT ''") }
                db.execSQL("DELETE FROM episode") // se vuelven a componer con Kitsu
            }
            createExternalIds(db)
            db.execSQL("UPDATE franchise SET synced_at = 0 WHERE anilist_id IS NOT NULL") // para guardar los IDs de MAL
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE production ADD COLUMN parts TEXT")
            runCatching { db.execSQL("ALTER TABLE production ADD COLUMN studios TEXT NOT NULL DEFAULT ''") }
            runCatching { db.execSQL("ALTER TABLE production ADD COLUMN age_rating TEXT") }
            // Se vuelve a pedir lo importado para unir las temporadas divididas en partes.
            db.execSQL("UPDATE franchise SET synced_at = 0 WHERE anilist_id IS NOT NULL")
        }
        if (oldVersion < 9) createVistosSitio(db)
        // 6.0: duración de cada capítulo. Lo guardado queda; se completa la próxima vez que se pidan los capítulos.
        if (oldVersion < 10) runCatching { db.execSQL("ALTER TABLE episode ADD COLUMN minutes INTEGER") }
        if (oldVersion < 11) createSincronia(db)
    }

    /**
     * Sincronizar entre tus aparatos: cuándo cambiaste cada cosa (sin fila = antes de que existiera la sincronización) y
     * qué quitaste, para que no vuelva desde el otro aparato. [Sincronia] decide con esto quién gana.
     */
    private fun createSincronia(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS sync_seg (
                clave TEXT PRIMARY KEY,
                progreso_at INTEGER NOT NULL,
                opinion_at INTEGER NOT NULL,
                quitado INTEGER NOT NULL DEFAULT 0)"""
        )
        // tipo: «h» línea del historial deshecha, «v» capítulo de un sitio desmarcado, «r» video sacado de «Seguir viendo».
        db.execSQL("CREATE TABLE IF NOT EXISTS borrado (tipo TEXT NOT NULL, clave TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (tipo, clave))")
    }

    /**
     * Mochi Play: lo visto en cada sitio (antes en las preferencias del reproductor, «vistos»), el número de MyAnimeList
     * de cada serie de un sitio (para unirla con tu biblioteca, nunca por nombre) y marcas de migraciones hechas.
     * «serie» es la clave del sitio (`FuenteWeb.clave`), «numero» el capítulo como texto («12», «12.5»).
     */
    private fun createVistosSitio(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS visto_sitio (
                serie TEXT NOT NULL,
                numero TEXT NOT NULL,
                at INTEGER NOT NULL,
                PRIMARY KEY (serie, numero))"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS sitio_mal (
                serie TEXT PRIMARY KEY,
                mal INTEGER NOT NULL,
                at INTEGER NOT NULL)"""
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS meta (clave TEXT PRIMARY KEY, valor TEXT NOT NULL)")
    }

    /**
     * Identificadores en otras fuentes. El ID interno sigue siendo el de la tabla (nunca uno externo). Cada vínculo
     * guarda cómo se hizo y con qué confianza: «oficial» (lo informa la propia fuente), «mapping» (ID cruzado
     * publicado por otra fuente) o «búsqueda» (coincidencia por nombre y año, menos segura).
     */
    private fun createExternalIds(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS external_id (
                production_id INTEGER NOT NULL REFERENCES production(id) ON DELETE CASCADE,
                source TEXT NOT NULL,
                part_anilist_id INTEGER NOT NULL DEFAULT 0,
                value TEXT NOT NULL,
                method TEXT NOT NULL,
                confidence REAL NOT NULL,
                linked_at INTEGER NOT NULL,
                PRIMARY KEY (production_id, source, part_anilist_id))"""
        )
    }

    fun externalId(productionId: Long, source: String, partAnilistId: Int = 0): String? =
        readableDatabase.rawQuery(
            "SELECT value FROM external_id WHERE production_id = ? AND source = ? AND part_anilist_id = ?",
            arrayOf(productionId.toString(), source, partAnilistId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    fun setExternalId(productionId: Long, source: String, value: String, method: String, confidence: Double, partAnilistId: Int = 0) {
        writableDatabase.insertWithOnConflict("external_id", null, ContentValues().apply {
            put("production_id", productionId)
            put("source", source)
            put("part_anilist_id", partAnilistId)
            put("value", value)
            put("method", method)
            put("confidence", confidence)
            put("linked_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun createScores(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS score (
                production_id INTEGER NOT NULL REFERENCES production(id) ON DELETE CASCADE,
                source TEXT NOT NULL,
                value REAL NOT NULL,
                scale INTEGER NOT NULL,
                votes INTEGER,
                rank INTEGER,
                fetched_at INTEGER NOT NULL,
                PRIMARY KEY (production_id, source))"""
        )
    }

    /** Datos de MyAnimeList: su puntuación (escala 10) y, si faltaban, estudio y clasificación por edad. */
    fun setMalData(productionId: Long, mean: Double?, votes: Int?, rank: Int?, studios: String, rating: String?) {
        val w = writableDatabase
        if (mean != null) {
            w.insertWithOnConflict("score", null, ContentValues().apply {
                put("production_id", productionId); put("source", "MyAnimeList"); put("value", mean); put("scale", 10)
                if (votes == null) putNull("votes") else put("votes", votes)
                if (rank == null) putNull("rank") else put("rank", rank)
                put("fetched_at", System.currentTimeMillis())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
        w.execSQL("UPDATE production SET studios = ? WHERE id = ? AND studios = ''", arrayOf<Any>(studios, productionId))
        if (rating != null) w.execSQL("UPDATE production SET age_rating = ? WHERE id = ?", arrayOf<Any>(rating, productionId))
    }

    private fun createEpisodes(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS episode (
                production_id INTEGER NOT NULL REFERENCES production(id) ON DELETE CASCADE,
                number INTEGER NOT NULL,
                title TEXT NOT NULL,
                synopsis TEXT NOT NULL DEFAULT '',
                image_url TEXT,
                air_date TEXT,
                source TEXT NOT NULL DEFAULT '',
                minutes INTEGER,
                PRIMARY KEY (production_id, number))"""
        )
    }

    fun loadAll(): Pair<List<Franchise>, List<Production>> {
        val r = readableDatabase
        val franchises = mutableListOf<Franchise>()
        r.rawQuery(
            "SELECT id, title, alt_titles, synopsis, cover_path, tint, updated_at, title_color, logo_path, anilist_id, synced_at, genres, tmdb_id FROM franchise ORDER BY updated_at DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                franchises += Franchise(
                    id = c.getLong(0),
                    title = c.getString(1),
                    altTitles = c.getString(2),
                    synopsis = c.getString(3),
                    coverPath = c.str(4),
                    tint = c.int(5),
                    titleColor = c.int(7),
                    logoPath = c.str(8),
                    updatedAt = c.getLong(6),
                    anilistId = c.int(9),
                    syncedAt = c.long(10),
                    genres = c.str(11) ?: "",
                    tmdbId = c.int(12),
                )
            }
        }
        val scores = HashMap<Long, MutableList<Score>>()
        r.rawQuery("SELECT production_id, source, value, scale, votes, rank, fetched_at FROM score", null).use { c ->
            while (c.moveToNext()) {
                scores.getOrPut(c.getLong(0)) { mutableListOf() } +=
                    Score(c.getString(1), c.getDouble(2), c.getInt(3), c.int(4), c.int(5), c.getLong(6))
            }
        }
        val productions = mutableListOf<Production>()
        r.rawQuery(
            """SELECT p.id, p.franchise_id, p.kind, p.title, p.sort_order, p.total_episodes, p.relation,
                      t.status, t.episode, t.score, t.notes, t.favorite, t.started_at, t.finished_at, t.updated_at,
                      p.related_to, p.cover_path, p.tint,
                      p.anilist_id, p.start_date, p.season, p.airing_status, p.next_airing_at, p.next_episode, p.synopsis, p.parts, p.studios, p.age_rating
               FROM production p LEFT JOIN tracking t ON t.production_id = p.id""",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val tracking = if (c.isNull(7)) null else Tracking(
                    status = Status.parse(c.getString(7)),
                    episode = c.getInt(8),
                    score = c.int(9),
                    notes = c.str(10) ?: "",
                    favorite = c.getInt(11) != 0,
                    startedAt = c.long(12),
                    finishedAt = c.long(13),
                    updatedAt = c.getLong(14),
                )
                productions += Production(
                    id = c.getLong(0),
                    franchiseId = c.getLong(1),
                    kind = Kind.parse(c.getString(2)),
                    title = c.getString(3),
                    sortOrder = c.getInt(4),
                    totalEpisodes = c.int(5),
                    relation = Relation.parse(c.getString(6)),
                    relatedTo = c.long(15),
                    coverPath = c.str(16),
                    tint = c.int(17),
                    tracking = tracking,
                    anilistId = c.int(18),
                    startDate = c.str(19),
                    season = c.str(20),
                    airingStatus = c.str(21),
                    nextAiringAt = c.long(22),
                    nextEpisode = c.int(23),
                    synopsis = c.str(24) ?: "",
                    parts = decodeParts(c.str(25)),
                    studios = c.str(26) ?: "",
                    ageRating = c.str(27),
                    scores = scores[c.getLong(0)].orEmpty(),
                )
            }
        }
        return franchises to productions
    }

    fun addFranchise(title: String, altTitles: String, synopsis: String): Long {
        val now = System.currentTimeMillis()
        return writableDatabase.insertOrThrow("franchise", null, ContentValues().apply {
            put("title", title)
            put("alt_titles", altTitles)
            put("synopsis", synopsis)
            put("created_at", now)
            put("updated_at", now)
        })
    }

    /** Solo cambia cómo se escriben los títulos (unificar «x»/«×»); no toca nada más. */
    fun renameTitles(franchiseId: Long, title: String?, productions: Map<Long, String>): Unit = renombrando<Unit>(franchiseId) {
        val w = writableDatabase
        w.beginTransaction()
        try {
            if (title != null) w.update("franchise", ContentValues().apply { put("title", title) }, "id = ?", arrayOf(franchiseId.toString()))
            productions.forEach { (id, t) -> w.update("production", ContentValues().apply { put("title", t) }, "id = ?", arrayOf(id.toString())) }
            w.setTransactionSuccessful()
        } finally { w.endTransaction() }
    }

    fun updateFranchise(id: Long, title: String, altTitles: String, synopsis: String): Unit = renombrando<Unit>(id) {
        writableDatabase.update("franchise", ContentValues().apply {
            put("title", title)
            put("alt_titles", altTitles)
            put("synopsis", synopsis)
            put("updated_at", System.currentTimeMillis())
        }, "id = ?", arrayOf(id.toString()))
    }

    fun setCover(id: Long, path: String?, tint: Int?, titleColor: Int?) {
        writableDatabase.update("franchise", ContentValues().apply {
            if (path == null) putNull("cover_path") else put("cover_path", path)
            if (tint == null) putNull("tint") else put("tint", tint)
            if (titleColor == null) putNull("title_color") else put("title_color", titleColor)
            put("updated_at", System.currentTimeMillis())
        }, "id = ?", arrayOf(id.toString()))
    }

    fun setLogo(id: Long, path: String?) {
        writableDatabase.update("franchise", ContentValues().apply {
            if (path == null) putNull("logo_path") else put("logo_path", path)
            put("updated_at", System.currentTimeMillis())
        }, "id = ?", arrayOf(id.toString()))
    }

    fun setProductionCover(id: Long, path: String?, tint: Int?) {
        writableDatabase.update("production", ContentValues().apply {
            if (path == null) putNull("cover_path") else put("cover_path", path)
            if (tint == null) putNull("tint") else put("tint", tint)
        }, "id = ?", arrayOf(id.toString()))
    }

    /** Cambia de lugar con la producción vecina del mismo tipo (-1 = antes, +1 = después). */
    fun moveProduction(id: Long, direction: Int) {
        val w = writableDatabase
        val me = w.rawQuery("SELECT franchise_id, kind, sort_order FROM production WHERE id = ?", arrayOf(id.toString()))
            .use { c -> if (c.moveToFirst()) Triple(c.getLong(0), c.getString(1), c.getInt(2)) else null } ?: return
        val (fid, kind, order) = me
        val sql = if (direction < 0)
            "SELECT id, sort_order FROM production WHERE franchise_id = ? AND kind = ? AND (sort_order < ? OR (sort_order = ? AND id < ?)) ORDER BY sort_order DESC, id DESC LIMIT 1"
        else
            "SELECT id, sort_order FROM production WHERE franchise_id = ? AND kind = ? AND (sort_order > ? OR (sort_order = ? AND id > ?)) ORDER BY sort_order ASC, id ASC LIMIT 1"
        val other = w.rawQuery(sql, arrayOf(fid.toString(), kind, order.toString(), order.toString(), id.toString()))
            .use { c -> if (c.moveToFirst()) c.getLong(0) to c.getInt(1) else null } ?: return
        w.beginTransaction()
        try {
            // Si tenían el mismo orden, se separan para que el cambio se note.
            val mine = if (other.second == order) order + direction else other.second
            w.execSQL("UPDATE production SET sort_order = ? WHERE id = ?", arrayOf<Any>(mine, id))
            w.execSQL("UPDATE production SET sort_order = ? WHERE id = ?", arrayOf<Any>(order, other.first))
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
    }

    fun deleteFranchise(id: Long): Unit = enTransaccion<Unit> {
        val w = writableDatabase
        w.rawQuery("SELECT p.id FROM production p JOIN tracking t ON t.production_id = p.id WHERE p.franchise_id = ?", arrayOf(id.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }.forEach { escribirSeguimiento(w, it, null) }
        w.delete("franchise", "id = ?", arrayOf(id.toString()))
    }

    fun addProduction(franchiseId: Long, kind: Kind, title: String, total: Int?, relation: Relation, relatedTo: Long?): Long {
        val w = writableDatabase
        val next = w.rawQuery(
            "SELECT COALESCE(MAX(sort_order), 0) + 1 FROM production WHERE franchise_id = ? AND kind = ?",
            arrayOf(franchiseId.toString(), kind.name),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 1 }
        return w.insertOrThrow("production", null, ContentValues().apply {
            put("franchise_id", franchiseId)
            put("kind", kind.name)
            put("title", title)
            put("sort_order", next)
            if (total == null) putNull("total_episodes") else put("total_episodes", total)
            put("relation", relation.name)
            if (relatedTo == null) putNull("related_to") else put("related_to", relatedTo)
        })
    }

    fun updateProduction(id: Long, kind: Kind, title: String, total: Int?, relation: Relation, relatedTo: Long?): Unit = renombrando<Unit>(franquiciaDe(id)) {
        writableDatabase.update("production", ContentValues().apply {
            put("kind", kind.name)
            put("title", title)
            if (total == null) putNull("total_episodes") else put("total_episodes", total)
            put("relation", relation.name)
            if (relatedTo == null || relatedTo == id) putNull("related_to") else put("related_to", relatedTo)
        }, "id = ?", arrayOf(id.toString()))
    }

    fun deleteProduction(id: Long): Unit = enTransaccion<Unit> {
        val w = writableDatabase
        escribirSeguimiento(w, id, null)
        w.execSQL("UPDATE production SET related_to = NULL WHERE related_to = ?", arrayOf<Any>(id))
        w.delete("production", "id = ?", arrayOf(id.toString()))
    }

    // ───────────── Seguimiento: solo lo usa Biblioteca (es `internal`; DuenosTest lo vigila) ─────────────

    /** Corre [block] en una sola transacción: lo que lee adentro no cambia hasta que termina. */
    internal fun <T> enTransaccion(block: () -> T): T {
        val w = writableDatabase
        w.beginTransaction()
        try {
            val r = block()
            w.setTransactionSuccessful()
            return r
        } finally {
            w.endTransaction()
        }
    }

    /** El seguimiento guardado de una producción, completo, o null si no está en tu biblioteca. */
    internal fun tracking(productionId: Long): Tracking? = readTracking(writableDatabase, productionId)

    /**
     * Guarda (o quita, con null) el seguimiento de una producción y deja una línea en el historial si cambió el episodio
     * o el estado. Devuelve el id de esa línea (para deshacer), o null si no hubo línea.
     */
    internal fun saveTracking(productionId: Long, t: Tracking?, deRespaldo: Boolean = false): Long? = enTransaccion {
        val w = writableDatabase
        val before = readTracking(w, productionId)
        escribirSeguimiento(w, productionId, t, if (deRespaldo) Sello.RESPALDO else Sello.AHORA)
        if (t != null && (before == null || before.status != t.status || before.episode != t.episode)) {
            w.insertOrThrow("history", null, ContentValues().apply {
                put("production_id", productionId)
                put("status", t.status.name)
                put("episode", t.episode)
                put("at", t.updatedAt)
            })
        } else null
    }

    /** Pone el seguimiento tal cual, sin historial (para deshacer). */
    internal fun ponerSeguimiento(productionId: Long, t: Tracking?) = escribirSeguimiento(writableDatabase, productionId, t)

    internal fun borrarHistorial(id: Long): Unit = enTransaccion<Unit> {
        val w = writableDatabase
        w.rawQuery("SELECT production_id, status, episode, at FROM history WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) claveDe(w, c.getLong(0))?.let { k ->
                anotarBorrado(w, "h", Sincronia.Linea(k, c.getString(1), c.getInt(2), c.getLong(3)).id, System.currentTimeMillis())
            }
        }
        w.delete("history", "id = ?", arrayOf(id.toString()))
        alCambiar?.invoke()
    }

    /** Agrega una línea al historial (al restaurar un respaldo), salvo que ya esté igual. */
    internal fun insertHistoryUnica(productionId: Long, status: String, episode: Int, at: Long): Boolean {
        val w = writableDatabase
        val ya = w.rawQuery(
            "SELECT 1 FROM history WHERE production_id = ? AND status = ? AND episode = ? AND at = ? LIMIT 1",
            arrayOf(productionId.toString(), status, episode.toString(), at.toString()),
        ).use { it.moveToFirst() }
        if (ya) return false
        w.insertOrThrow("history", null, ContentValues().apply {
            put("production_id", productionId); put("status", status); put("episode", episode); put("at", at)
        })
        return true
    }

    // ───────────── Lo visto en cada sitio: solo lo usa Biblioteca ─────────────

    internal fun vistosEnSitio(serie: String): Set<String> =
        readableDatabase.rawQuery("SELECT numero FROM visto_sitio WHERE serie = ?", arrayOf(serie)).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }

    /** Marca o desmarca un capítulo de un sitio. true si cambió algo. */
    internal fun ponerVistoEnSitio(serie: String, numero: String, si: Boolean, at: Long): Boolean = enTransaccion {
        val w = writableDatabase
        val clave = "$serie|$numero"
        val cambio = if (si) w.insertWithOnConflict("visto_sitio", null, ContentValues().apply {
            put("serie", serie); put("numero", numero); put("at", Sincronia.sello(at, borradoAt(w, "v", clave)))
        }, SQLiteDatabase.CONFLICT_IGNORE) != -1L
        else {
            val antes = w.rawQuery("SELECT at FROM visto_sitio WHERE serie = ? AND numero = ?", arrayOf(serie, numero)).use { if (it.moveToFirst()) it.getLong(0) else null }
            if (antes != null) {
                w.delete("visto_sitio", "serie = ? AND numero = ?", arrayOf(serie, numero))
                anotarBorrado(w, "v", clave, Sincronia.sello(at, antes))
            }
            antes != null
        }
        if (cambio && si) w.delete("borrado", "tipo = 'v' AND clave = ?", arrayOf(clave))
        if (cambio) alCambiar?.invoke()
        cambio
    }

    /**
     * Copia una sola vez lo visto que venía de otro lado. [marca] identifica la migración: si ya se hizo, no hace nada
     * y devuelve -1. Lo que ya estaba no se toca. Devuelve cuántos capítulos se agregaron.
     */
    internal fun importarVistosSitio(marca: String, vistos: Map<String, Collection<String>>, at: Long): Int = enTransaccion {
        val w = writableDatabase
        val hecha = w.rawQuery("SELECT 1 FROM meta WHERE clave = ?", arrayOf(marca)).use { it.moveToFirst() }
        if (hecha) return@enTransaccion -1
        var n = 0
        for ((serie, numeros) in vistos) for (num in numeros) if (ponerVistoEnSitio(serie, num, true, at)) n++
        w.insertOrThrow("meta", null, ContentValues().apply { put("clave", marca); put("valor", "$n|$at") })
        n
    }

    /** Notas internas de la app (tabla `meta`): migraciones hechas y capítulos por contar. Solo las usa Biblioteca. */
    internal fun nota(clave: String): String? =
        readableDatabase.rawQuery("SELECT valor FROM meta WHERE clave = ?", arrayOf(clave)).use { if (it.moveToFirst()) it.getString(0) else null }

    internal fun notas(prefijo: String): Map<String, String> =
        readableDatabase.rawQuery("SELECT clave, valor FROM meta WHERE substr(clave, 1, ?) = ?", arrayOf(prefijo.length.toString(), prefijo))
            .use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }

    /** Series de las que no quieres avisos, por su clave. */
    private fun silencios(): Map<String, Sincronia.Silencio> = notas(SILENCIO).mapNotNull { (n, v) ->
        val k = n.removePrefix(SILENCIO); v.substringAfter('|').toLongOrNull()?.let { k to Sincronia.Silencio(k, v.startsWith("1|"), it) }
    }.toMap()

    /** Las producciones silenciadas de tu catálogo. */
    internal fun silenciadas(): Set<Long> {
        val claves = silencios().filterValues { it.si }.keys
        if (claves.isEmpty()) return emptySet()
        return readableDatabase.rawQuery("SELECT p.id, p.anilist_id, f.title, p.title FROM production p JOIN franchise f ON f.id = p.franchise_id", null)
            .use { c -> buildSet { while (c.moveToNext()) if (Respaldo.clave(c.int(1), c.getString(2), c.getString(3)) in claves) add(c.getLong(0)) } }
    }

    internal fun ponerSilencio(productionId: Long, si: Boolean): Unit = enTransaccion<Unit> {
        val k = claveDe(writableDatabase, productionId) ?: return@enTransaccion
        val antes = silencios()[k]
        if ((antes?.si ?: false) == si) return@enTransaccion
        ponerNota(SILENCIO + k, "${if (si) 1 else 0}|${Sincronia.sello(System.currentTimeMillis(), antes?.at ?: 0)}")
        alCambiar?.invoke()
    }

    /** null la borra. */
    internal fun ponerNota(clave: String, valor: String?) {
        if (valor == null) writableDatabase.delete("meta", "clave = ?", arrayOf(clave))
        else writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("clave", clave); put("valor", valor) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    internal fun recordarMal(serie: String, mal: Long, at: Long) {
        writableDatabase.insertWithOnConflict("sitio_mal", null, ContentValues().apply {
            put("serie", serie); put("mal", mal); put("at", at)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Las producciones (y partes) vinculadas de forma oficial con ese número de MyAnimeList. */
    internal fun vinculosMal(mal: Int): List<com.mochi.guide.domain.Visto.Vinculo> =
        readableDatabase.rawQuery(
            "SELECT production_id, part_anilist_id FROM external_id WHERE source = 'mal' AND value = ?",
            arrayOf(mal.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(com.mochi.guide.domain.Visto.Vinculo(c.getLong(0), c.getInt(1), mal)) } }

    /** Los números de MyAnimeList de una producción (uno por parte si viene partida). */
    internal fun vinculosDe(productionId: Long): List<com.mochi.guide.domain.Visto.Vinculo> =
        readableDatabase.rawQuery(
            "SELECT part_anilist_id, value FROM external_id WHERE source = 'mal' AND production_id = ?",
            arrayOf(productionId.toString()),
        ).use { c ->
            buildList { while (c.moveToNext()) c.getString(1).toIntOrNull()?.let { add(com.mochi.guide.domain.Visto.Vinculo(productionId, c.getInt(0), it)) } }
        }

    internal fun malDeSerie(serie: String): Long? =
        readableDatabase.rawQuery("SELECT mal FROM sitio_mal WHERE serie = ?", arrayOf(serie)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

    // ───────────── Sincronizar entre tus aparatos: sellos y lo que quitaste (reglas en domain/Sincronia.kt) ─────────────

    /** Avisa que cambiaste algo que tus otros aparatos tienen que saber. No se llama con lo que llega de ellos. */
    @Volatile internal var alCambiar: (() -> Unit)? = null

    /** De dónde viene un cambio: tuyo (se sella con la hora), de un respaldo (no le gana a lo que tengas en otro aparato) o de otro aparato. */
    private enum class Sello { AHORA, RESPALDO, DE_OTRO }

    private class Sellos(val progreso: Long, val opinion: Long, val quitado: Boolean)

    private fun sellosDe(w: SQLiteDatabase, clave: String): Sellos? =
        w.rawQuery("SELECT progreso_at, opinion_at, quitado FROM sync_seg WHERE clave = ?", arrayOf(clave)).use { c ->
            if (c.moveToFirst()) Sellos(c.getLong(0), c.getLong(1), c.getInt(2) != 0) else null
        }

    private fun ponerSellos(w: SQLiteDatabase, clave: String, progreso: Long, opinion: Long, quitado: Boolean) {
        w.insertWithOnConflict("sync_seg", null, ContentValues().apply {
            put("clave", clave); put("progreso_at", progreso); put("opinion_at", opinion); put("quitado", if (quitado) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun claveDe(w: SQLiteDatabase, productionId: Long): String? =
        w.rawQuery("SELECT p.anilist_id, f.title, p.title FROM production p JOIN franchise f ON f.id = p.franchise_id WHERE p.id = ?", arrayOf(productionId.toString()))
            .use { c -> if (c.moveToFirst()) Respaldo.clave(c.int(0), c.getString(1), c.getString(2)) else null }

    private fun franquiciaDe(productionId: Long): Long =
        writableDatabase.rawQuery("SELECT franchise_id FROM production WHERE id = ?", arrayOf(productionId.toString())).use { if (it.moveToFirst()) it.getLong(0) else -1L }

    private fun borradoAt(w: SQLiteDatabase, tipo: String, clave: String): Long =
        w.rawQuery("SELECT at FROM borrado WHERE tipo = ? AND clave = ?", arrayOf(tipo, clave)).use { if (it.moveToFirst()) it.getLong(0) else -1L }

    private fun anotarBorrado(w: SQLiteDatabase, tipo: String, clave: String, at: Long) {
        w.insertWithOnConflict("borrado", null, ContentValues().apply { put("tipo", tipo); put("clave", clave); put("at", at) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Lo creado a mano se reconoce por su nombre: si lo cambias, el nombre viejo queda como quitado y el nuevo hereda sus sellos. */
    private fun <T> renombrando(franchiseId: Long, block: () -> T): T = enTransaccion {
        val w = writableDatabase
        fun claves(): Map<Long, String> = w.rawQuery(
            "SELECT p.id, f.title, p.title FROM production p JOIN franchise f ON f.id = p.franchise_id JOIN tracking t ON t.production_id = p.id WHERE p.franchise_id = ? AND p.anilist_id IS NULL",
            arrayOf(franchiseId.toString()),
        ).use { c -> buildMap { while (c.moveToNext()) put(c.getLong(0), Respaldo.clave(null, c.getString(1), c.getString(2))) } }
        val antes = claves()
        val r = block()
        val ahora = System.currentTimeMillis()
        val despues = claves()
        for ((id, vieja) in antes) {
            val nueva = despues[id] ?: continue
            if (nueva == vieja) continue
            val s = sellosDe(w, vieja); val ya = sellosDe(w, nueva)
            ponerSellos(w, nueva, Sincronia.sello(s?.progreso ?: 0, ya?.progreso ?: -1), Sincronia.sello(s?.opinion ?: 0, ya?.opinion ?: -1), false)
            if (vieja !in despues.values) ponerSellos(w, vieja, Sincronia.sello(ahora, s?.progreso ?: 0), Sincronia.sello(ahora, s?.opinion ?: 0), true)
            alCambiar?.invoke()
        }
        r
    }

    private fun sellar(w: SQLiteDatabase, productionId: Long, t: Tracking?, origen: Sello) {
        if (origen == Sello.DE_OTRO) return
        val antes = readTracking(w, productionId)
        if (antes == t) return
        val clave = claveDe(w, productionId) ?: return
        val s = sellosDe(w, clave)
        if (origen == Sello.RESPALDO) {
            // Si lo habías quitado, restaurarlo es volver a ponerlo; si no, sin sello: gana lo que tenga más avance.
            if (s?.quitado == true) ponerSellos(w, clave, s.progreso + 1, s.opinion + 1, false)
        } else {
            val ahora = System.currentTimeMillis()
            val progreso = antes == null || t == null || antes.status != t.status || antes.episode != t.episode ||
                antes.startedAt != t.startedAt || antes.finishedAt != t.finishedAt || antes.updatedAt != t.updatedAt
            val opinion = t == null || (if (antes == null) t.score != null || t.favorite || t.notes.isNotEmpty()
                else antes.score != t.score || antes.favorite != t.favorite || antes.notes != t.notes)
            ponerSellos(
                w, clave, if (progreso) Sincronia.sello(ahora, s?.progreso ?: 0) else s?.progreso ?: 0,
                if (opinion) Sincronia.sello(ahora, s?.opinion ?: 0) else s?.opinion ?: 0, t == null,
            )
        }
        alCambiar?.invoke()
    }

    /** Cuándo quitaste esa producción de tu biblioteca, si la quitaste. */
    internal fun quitadaEn(productionId: Long): Long? {
        val w = writableDatabase
        return claveDe(w, productionId)?.let { sellosDe(w, it) }?.takeIf { it.quitado }?.progreso
    }

    internal fun recientesQuitados(urls: Collection<String>, at: Long): Unit = enTransaccion<Unit> {
        urls.forEach { anotarBorrado(writableDatabase, "r", it, at) }
        alCambiar?.invoke()
    }

    /** Todo lo que se comparte con tus otros aparatos, salvo «Seguir viendo», que es del reproductor. */
    internal fun fotoSync(): Sincronia.Foto = enTransaccion {
        val w = writableDatabase
        val sellos = HashMap<String, Sellos>()
        w.rawQuery("SELECT clave, progreso_at, opinion_at, quitado FROM sync_seg", null).use { c ->
            while (c.moveToNext()) sellos[c.getString(0)] = Sellos(c.getLong(1), c.getLong(2), c.getInt(3) != 0)
        }
        val obras = LinkedHashMap<String, Sincronia.Obra>()
        val claves = HashMap<Long, String>()
        w.rawQuery(
            """SELECT p.id, p.anilist_id, f.title, p.title, p.kind, p.total_episodes, t.status, t.episode, t.score, t.notes, t.favorite, t.started_at, t.finished_at, t.updated_at
               FROM tracking t JOIN production p ON p.id = t.production_id JOIN franchise f ON f.id = p.franchise_id""", null,
        ).use { c ->
            while (c.moveToNext()) {
                val k = Respaldo.clave(c.int(1), c.getString(2), c.getString(3))
                val s = sellos[k]
                claves[c.getLong(0)] = k
                val o = Sincronia.Obra(
                    k, c.getString(2), c.getString(3), c.getString(4), c.int(1), c.int(5),
                    Sincronia.Progreso(Status.parse(c.getString(6)).name, c.getInt(7), c.long(11), c.long(12), c.getLong(13), s?.progreso ?: 0),
                    Sincronia.Opinion(c.int(8), c.getInt(10) != 0, c.str(9) ?: "", s?.opinion ?: 0),
                )
                obras[k] = obras[k]?.let { Sincronia.unir(it, o) } ?: o
            }
        }
        sellos.forEach { (k, s) ->
            if (s.quitado && k !in obras) obras[k] = Sincronia.Obra(
                k, "", "", Kind.SEASON.name, k.removePrefix("al:").takeIf { k.startsWith("al:") }?.toIntOrNull(), null,
                Sincronia.Progreso(null, 0, null, null, 0, s.progreso), Sincronia.Opinion(null, false, "", s.opinion),
            )
        }
        val deshechas = HashSet<String>()
        val vistos = HashMap<String, Sincronia.VistoSitio>()
        val recientes = HashMap<String, Sincronia.Reciente>()
        w.rawQuery("SELECT tipo, clave, at FROM borrado", null).use { c ->
            while (c.moveToNext()) {
                val k = c.getString(1)
                when (c.getString(0)) {
                    "h" -> deshechas += k
                    "v" -> vistos[k] = Sincronia.VistoSitio(k.substringBeforeLast('|'), k.substringAfterLast('|'), false, c.getLong(2))
                    "r" -> recientes[k] = Sincronia.Reciente(k, "", c.getLong(2))
                }
            }
        }
        val historial = LinkedHashSet<Sincronia.Linea>()
        w.rawQuery("SELECT production_id, status, episode, at FROM history", null).use { c ->
            while (c.moveToNext()) claves[c.getLong(0)]?.let { k -> Sincronia.Linea(k, c.getString(1), c.getInt(2), c.getLong(3)).takeIf { it.id !in deshechas }?.let { historial += it } }
        }
        w.rawQuery("SELECT serie, numero, at FROM visto_sitio", null).use { c ->
            while (c.moveToNext()) Sincronia.VistoSitio(c.getString(0), c.getString(1), true, c.getLong(2)).let { vistos[it.id] = it }
        }
        val mal = HashMap<String, Sincronia.Mal>()
        w.rawQuery("SELECT serie, mal, at FROM sitio_mal", null).use { c ->
            while (c.moveToNext()) mal[c.getString(0)] = Sincronia.Mal(c.getString(0), c.getLong(1), c.getLong(2))
        }
        Sincronia.Foto(obras, historial, deshechas, vistos, mal, recientes, silencios())
    }

    /**
     * Une lo que llegó de otro aparato con lo de aquí, todo o nada. Devuelve si cambió algo y las producciones que faltan
     * en este catálogo: se traen aparte y se vuelve a llamar.
     */
    internal fun aplicarSync(deOtro: Sincronia.Foto): Pair<Boolean, List<Sincronia.Obra>> = enTransaccion {
        val w = writableDatabase
        val local = fotoSync()
        val unida = Sincronia.unir(local, deOtro)
        val porClave = HashMap<String, Pair<Long, Int?>>()   // clave → producción y su total
        val partes = HashSet<Int>()
        w.rawQuery("SELECT p.id, p.anilist_id, f.title, p.title, p.total_episodes, p.parts FROM production p JOIN franchise f ON f.id = p.franchise_id ORDER BY p.id DESC", null).use { c ->
            while (c.moveToNext()) {
                porClave[Respaldo.clave(c.int(1), c.getString(2), c.getString(3))] = c.getLong(0) to c.int(4)
                decodeParts(c.str(5)).forEach { partes += it.anilistId }
            }
        }
        var cambio = false
        val faltan = ArrayList<Sincronia.Obra>()
        for ((k, o) in unida.obras) {
            if (o == local.obras[k]) continue
            val p = o.progreso; val q = o.opinion
            val donde = porClave[k]
            if (donde == null) {
                if (p.estado == null) ponerSellos(w, k, p.at, q.at, true)
                // Una parte suelta de una temporada que aquí ya está unida: no se trae de nuevo.
                else if (o.anilistId == null || o.anilistId !in partes) faltan += o
                continue
            }
            val (id, total) = donde
            val nuevo = p.estado?.let {
                Tracking(Status.parse(it), if (total != null) p.episodio.coerceAtMost(total) else p.episodio, q.nota, q.notas, q.favorito, p.empezado, p.terminado, p.actualizado)
            }
            // Puede diferir solo en el total que conoce cada aparato: entonces ya está como tiene que quedar.
            if (nuevo == readTracking(w, id) && local.obras[k]?.let { it.progreso.at == p.at && it.opinion.at == q.at } == true) continue
            escribirSeguimiento(w, id, nuevo, Sello.DE_OTRO)
            ponerSellos(w, k, p.at, q.at, p.estado == null)
            cambio = true
        }
        val ahora = System.currentTimeMillis()
        for (id in unida.deshechas - local.deshechas) {
            anotarBorrado(w, "h", id, ahora)
            val x = id.split('|')
            val pid = if (x.size < 4) null else porClave[x.dropLast(3).joinToString("|")]?.first
            if (pid != null) cambio = w.delete("history", "production_id = ? AND status = ? AND episode = ? AND at = ?", arrayOf(pid.toString(), x[x.size - 3], x[x.size - 2], x.last())) > 0 || cambio
        }
        for (l in unida.historial - local.historial) {
            if (unida.obras[l.clave]?.progreso?.estado == null) continue
            porClave[l.clave]?.let { cambio = insertHistoryUnica(it.first, l.estado, l.episodio, l.en) || cambio }
        }
        for ((k, v) in unida.vistos) {
            if (v == local.vistos[k]) continue
            if (v.si) {
                w.insertWithOnConflict("visto_sitio", null, ContentValues().apply { put("serie", v.serie); put("numero", v.numero); put("at", v.at) }, SQLiteDatabase.CONFLICT_REPLACE)
                w.delete("borrado", "tipo = 'v' AND clave = ?", arrayOf(k))
            } else {
                w.delete("visto_sitio", "serie = ? AND numero = ?", arrayOf(v.serie, v.numero))
                anotarBorrado(w, "v", k, v.at)
            }
            cambio = true
        }
        for ((k, m) in unida.mal) if (m != local.mal[k]) recordarMal(m.serie, m.mal, m.at)
        for ((k, s) in unida.silencios) if (s != local.silencios[k]) { ponerNota(SILENCIO + k, "${if (s.si) 1 else 0}|${s.at}"); cambio = true }
        for ((k, x) in unida.recientes) if (x.quitado && x != local.recientes[k]) anotarBorrado(w, "r", k, x.at)
        cambio to faltan
    }

    private fun escribirSeguimiento(w: SQLiteDatabase, productionId: Long, t: Tracking?, origen: Sello = Sello.AHORA) {
        sellar(w, productionId, t, origen)
        if (t == null) {
            w.delete("tracking", "production_id = ?", arrayOf(productionId.toString()))
            return
        }
        w.insertWithOnConflict("tracking", null, ContentValues().apply {
            put("production_id", productionId)
            put("status", t.status.name)
            put("episode", t.episode)
            if (t.score == null) putNull("score") else put("score", t.score)
            put("notes", t.notes)
            put("favorite", if (t.favorite) 1 else 0)
            if (t.startedAt == null) putNull("started_at") else put("started_at", t.startedAt)
            if (t.finishedAt == null) putNull("finished_at") else put("finished_at", t.finishedAt)
            put("updated_at", t.updatedAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Todo el historial (para el Recap), en orden. */
    fun history(): List<com.mochi.guide.domain.Recap.Row> =
        readableDatabase.rawQuery("SELECT production_id, status, episode, at FROM history ORDER BY at", null).use { c ->
            val out = ArrayList<com.mochi.guide.domain.Recap.Row>()
            while (c.moveToNext()) out += com.mochi.guide.domain.Recap.Row(c.getLong(0), c.getString(1), c.getInt(2), c.getLong(3))
            out
        }

    // ───────────── Datos de fuentes externas ─────────────

    /** IDs de AniList ya guardados → id local de su franquicia. */
    fun anilistIndex(): Map<Int, Long> {
        val m = HashMap<Int, Long>()
        readableDatabase.rawQuery("SELECT anilist_id, franchise_id, parts FROM production WHERE anilist_id IS NOT NULL", null).use { c ->
            while (c.moveToNext()) {
                m[c.getInt(0)] = c.getLong(1)
                decodeParts(c.str(2)).forEach { m[it.anilistId] = c.getLong(1) }
            }
        }
        return m
    }

    /**
     * Guarda una franquicia traída de una fuente. Si ya existe (por ID), actualiza los datos de catálogo y agrega
     * lo nuevo, sin tocar nunca el seguimiento personal ni las producciones creadas a mano.
     */
    fun upsertRemote(existingId: Long?, r: RemoteFranchise, mudarDe: Set<Long> = emptySet()): Long {
        val w = writableDatabase
        val now = System.currentTimeMillis()
        w.beginTransaction()
        try {
            val fid = if (existingId == null) {
                w.insertOrThrow("franchise", null, ContentValues().apply {
                    put("title", r.title)
                    put("alt_titles", r.altTitles)
                    put("synopsis", r.synopsis)
                    put("genres", r.genres)
                    put("anilist_id", r.anilistId)
                    put("synced_at", now)
                    put("created_at", now)
                    put("updated_at", now)
                })
            } else {
                // El nombre que editaste a mano se respeta; solo se unifica la forma («SPY x FAMILY» → «SPY×FAMILY»).
                val actual = w.rawQuery("SELECT title FROM franchise WHERE id = ?", arrayOf(existingId.toString())).use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
                w.update("franchise", ContentValues().apply {
                    if (actual != null && actual != r.title && com.mochi.guide.domain.Nombres.mismoNombre(actual, r.title)) put("title", r.title)
                    put("alt_titles", r.altTitles)
                    put("genres", r.genres)
                    put("anilist_id", r.anilistId)
                    put("synced_at", now)
                    // La sinopsis solo se completa si estaba vacía: si la escribiste o la trajo TMDB, se respeta.
                }, "id = ?", arrayOf(existingId.toString()))
                w.execSQL("UPDATE franchise SET synopsis = ? WHERE id = ? AND synopsis = ''", arrayOf<Any>(r.synopsis, existingId))
                existingId
            }
            r.productions.flatMap { p -> listOf(p.anilistId) + p.parts.map { it.anilistId } }.distinct().forEach { aid -> mudar(w, aid, mudarDe, fid) }
            val local = HashMap<Int, Long>()
            w.rawQuery("SELECT anilist_id, id FROM production WHERE franchise_id = ? AND anilist_id IS NOT NULL", arrayOf(fid.toString())).use { c ->
                while (c.moveToNext()) local[c.getInt(0)] = c.getLong(1)
            }
            r.productions.forEachIndexed { index, p ->
                val cv = ContentValues().apply {
                    put("kind", p.kind.name)
                    put("total_episodes", p.totalEpisodes)
                    put("relation", p.relation.name)
                    put("start_date", p.startDate)
                    put("season", p.season)
                    put("airing_status", p.airingStatus)
                    if (p.nextAiringAt == null) putNull("next_airing_at") else put("next_airing_at", p.nextAiringAt)
                    if (p.nextEpisode == null) putNull("next_episode") else put("next_episode", p.nextEpisode)
                    put("parts", encodeParts(p.parts))
                }
                mergeParts(w, p, local)
                val id = local[p.anilistId]
                if (id == null) {
                    cv.put("synopsis", p.synopsis)
                    cv.put("franchise_id", fid)
                    cv.put("title", p.title)
                    cv.put("anilist_id", p.anilistId)
                    cv.put("sort_order", index + 1)
                    local[p.anilistId] = w.insertOrThrow("production", null, cv)
                } else {
                    w.update("production", cv, "id = ?", arrayOf(id.toString()))
                    w.execSQL("UPDATE production SET synopsis = ? WHERE id = ? AND synopsis = ''", arrayOf<Any>(p.synopsis, id))
                }
            }
            // Relaciones («Secuela de …») con los IDs locales.
            r.productions.forEach { p ->
                val me = local[p.anilistId] ?: return@forEach
                val parent = p.relatedAnilistId?.let { local[it] }
                w.execSQL("UPDATE production SET related_to = ? WHERE id = ?", arrayOf<Any?>(parent, me))
            }
            // IDs cruzados oficiales: AniList informa el de MyAnimeList de cada producción y parte.
            r.productions.forEach { p ->
                val me = local[p.anilistId] ?: return@forEach
                p.malIds.forEach { (aid, mal) ->
                    val part = if (p.parts.size > 1) aid else 0
                    w.insertWithOnConflict("external_id", null, ContentValues().apply {
                        put("production_id", me)
                        put("source", "mal")
                        put("part_anilist_id", part)
                        put("value", mal.toString())
                        put("method", "oficial")
                        put("confidence", 1.0)
                        put("linked_at", now)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            // Puntuación de AniList (0–100), aparte de las de otras fuentes.
            r.productions.forEach { p ->
                val me = local[p.anilistId] ?: return@forEach
                val sc = p.anilistScore ?: return@forEach
                w.insertWithOnConflict("score", null, ContentValues().apply {
                    put("production_id", me); put("source", "AniList"); put("value", sc.toDouble()); put("scale", 100)
                    put("fetched_at", now)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            // El progreso nunca queda por encima del total (si la fuente corrigió el total).
            w.execSQL(
                """UPDATE tracking SET episode = (SELECT total_episodes FROM production p WHERE p.id = tracking.production_id)
                   WHERE production_id IN (SELECT id FROM production WHERE franchise_id = ? AND total_episodes IS NOT NULL)
                   AND episode > (SELECT total_episodes FROM production p WHERE p.id = tracking.production_id)""",
                arrayOf<Any>(fid),
            )
            w.setTransactionSuccessful()
            return fid
        } finally {
            w.endTransaction()
        }
    }

    /**
     * Una serie derivada que estaba guardada como extra de otra ([mudarDe]) pasa a su propia franquicia. Es la misma fila: su
     * avance, historial, capítulos y números siguen intactos, y la sincronización no se entera (usa el ID de AniList).
     */
    private fun mudar(w: SQLiteDatabase, anilistId: Int, mudarDe: Set<Long>, fid: Long) {
        val (id, de) = w.rawQuery("SELECT id, franchise_id FROM production WHERE anilist_id = ?", arrayOf(anilistId.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(c.getLong(0) to c.getLong(1)) } }
            .let { l -> if (l.any { it.second == fid }) return else l.firstOrNull { it.second in mudarDe } ?: return }
        w.execSQL("UPDATE production SET related_to = NULL WHERE related_to = ? AND franchise_id = ?", arrayOf<Any>(id, de))
        w.execSQL("UPDATE production SET franchise_id = ?, related_to = NULL WHERE id = ?", arrayOf<Any>(fid, id))
    }

    /**
     * Saca de [franchiseId] las obras [anilistIds] que ahora son de otra serie, solo si no tienen nada tuyo. Devuelve las que sí
     * tienen (seguimiento, historial o una portada elegida a mano): esas se mudan, nunca se borran. No deja
     * sello de «quitada»: en el otro aparato puede estar en tu biblioteca.
     */
    internal fun soltarAjenas(franchiseId: Long, anilistIds: Set<Int>): List<Int> = enTransaccion {
        val w = writableDatabase
        val filas = w.rawQuery(
            """SELECT p.id, p.anilist_id, p.cover_path,
                 EXISTS(SELECT 1 FROM tracking t WHERE t.production_id = p.id) OR EXISTS(SELECT 1 FROM history h WHERE h.production_id = p.id)
               FROM production p WHERE p.franchise_id = ? AND p.anilist_id IS NOT NULL""", arrayOf(franchiseId.toString()),
        ).use { c -> buildList { while (c.moveToNext()) if (c.getInt(1) in anilistIds) add(Fila(c.getLong(0), c.getInt(1), c.str(2), c.getInt(3) != 0)) } }
        val (conAlgo, vacias) = filas.partition { f -> f.tuya || f.portada?.let { !java.io.File(it).name.startsWith("p${f.anilistId}-") } == true }
        vacias.forEach { f ->
            w.execSQL("UPDATE production SET related_to = NULL WHERE related_to = ?", arrayOf<Any>(f.id))
            w.delete("production", "id = ?", arrayOf(f.id.toString()))
            f.portada?.let { java.io.File(it).delete() }
        }
        conAlgo.map { it.anilistId }
    }
    private class Fila(val id: Long, val anilistId: Int, val portada: String?, val tuya: Boolean)

    /** Una copia de la base tal como está, una sola vez, antes de separar la primera serie derivada. */
    internal fun copiaAntesDeSeparar(a: java.io.File) {
        if (a.exists()) return
        writableDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        val tmp = java.io.File(a.path + ".tmp")
        enTransaccion { java.io.File(writableDatabase.path).copyTo(tmp, overwrite = true) }   // en la transacción nadie más escribe
        tmp.renameTo(a)
    }

    /** Portada y color de una producción por su ID de AniList (solo si no tiene una elegida a mano). */
    fun setRemoteProductionCover(anilistId: Int, path: String, tint: Int) {
        writableDatabase.execSQL(
            "UPDATE production SET cover_path = ?, tint = ? WHERE anilist_id = ? AND cover_path IS NULL",
            arrayOf<Any>(path, tint, anilistId),
        )
    }

    /** Actualiza solo la próxima emisión (para el calendario). */
    fun updateAiring(productionId: Long, status: String?, nextAt: Long?, nextEp: Int?, total: Int?) {
        writableDatabase.execSQL(
            "UPDATE production SET airing_status = ?, next_airing_at = ?, next_episode = ?, total_episodes = COALESCE(?, total_episodes) WHERE id = ?",
            arrayOf<Any?>(status, nextAt, nextEp, total, productionId),
        )
    }

    /**
     * Si una temporada ahora viene unida (Cour 1 + Cour 2) y antes estaban guardadas por separado, junta su progreso
     * en una sola fila y borra las otras. Ejemplo: 12/12 y 13/13 pasan a 25/25.
     */
    private fun mergeParts(w: SQLiteDatabase, p: RemoteProduction, local: HashMap<Int, Long>) {
        if (p.parts.size < 2) return
        val rows = p.parts.map { it to local[it.anilistId] }
        val existing = rows.mapNotNull { it.second }.distinct()
        if (existing.size < 2 && local[p.anilistId] != null) return
        if (existing.isEmpty()) return
        val headRow = local[p.anilistId] ?: existing.first().also {
            w.execSQL("UPDATE production SET anilist_id = ? WHERE id = ?", arrayOf<Any>(p.anilistId, it))
            local[p.anilistId] = it
        }
        // Tu opinión de cualquiera de las partes se conserva (antes se perdía nota, favorito y notas al unir).
        val opiniones = rows.mapNotNull { it.second }.distinct().mapNotNull { readTracking(w, it) }
        val nota = readTracking(w, headRow)?.score ?: opiniones.firstNotNullOfOrNull { it.score }
        val favorito = opiniones.any { it.favorite }
        val notas = opiniones.map { it.notes.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
        // El historial (Recap) de cada parte pasa a la fila unida, con los episodios contados desde el inicio de la
        // temporada. Antes se borraba en cascada junto con la parte. Si falta el total de una parte anterior, se mueve
        // sin correr los números. La fila principal va primero, para no correr dos veces lo que llega a ella.
        val desfase = LinkedHashMap<Long, Int?>()
        var desde: Int? = 0
        for ((part, row) in rows) {
            if (row != null && row !in desfase) desfase[row] = desde
            desde = part.episodes?.let { e -> desde?.plus(e) }
        }
        (listOf(headRow) + desfase.keys.filter { it != headRow }).forEach { row ->
            if (row !in desfase) return@forEach
            val off = desfase[row] ?: 0
            if (row == headRow && off == 0) return@forEach
            w.execSQL(
                "UPDATE history SET production_id = ?, episode = episode + CASE WHEN episode > 0 THEN ? ELSE 0 END WHERE production_id = ?",
                arrayOf<Any>(headRow, off, row),
            )
        }
        // Progreso combinado: cada fila aporta lo que sabe y gana lo más avanzado (domain/Unir.kt, con pruebas). Se lee
        // antes de borrar las partes. «yaUnida»: la fila principal ya cubría varias partes (unida en una sincronización anterior).
        val yaUnida = w.rawQuery("SELECT parts FROM production WHERE id = ?", arrayOf(headRow.toString()))
            .use { c -> c.moveToFirst() && decodeParts(c.getString(0)).size > 1 }
        val filas = rows.mapIndexedNotNull { i, (_, row) ->
            if (row == null || rows.indexOfFirst { it.second == row } != i) return@mapIndexedNotNull null
            readTracking(w, row)?.let { com.mochi.guide.domain.Unir.Fila(i, it, row == headRow && yaUnida) }
        }
        val combinado = com.mochi.guide.domain.Unir.progreso(p.parts.map { it.episodes }, filas)
        rows.mapNotNull { it.second }.filter { it != headRow }.distinct().forEach { id ->
            w.delete("production", "id = ?", arrayOf(id.toString()))
        }
        rows.forEach { (part, _) -> if (part.anilistId != p.anilistId) local.remove(part.anilistId) }
        w.delete("episode", "production_id = ?", arrayOf(headRow.toString())) // se vuelven a pedir unidos
        if (combinado != null) {
            w.insertWithOnConflict("tracking", null, ContentValues().apply {
                put("production_id", headRow)
                put("status", combinado.status.name)
                put("episode", combinado.episode)
                if (nota == null) putNull("score") else put("score", nota)
                put("notes", notas)
                put("favorite", if (favorito) 1 else 0)
                combinado.startedAt.let { if (it == null) putNull("started_at") else put("started_at", it) }
                combinado.finishedAt.let { if (it == null) putNull("finished_at") else put("finished_at", it) }
                put("updated_at", if (combinado.updatedAt > 0) combinado.updatedAt else System.currentTimeMillis())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
        // La fila unida se queda con el sello más nuevo de sus partes; las claves de las partes ya no existen.
        val claves = p.parts.map { "al:${it.anilistId}" }
        val sellos = claves.mapNotNull { sellosDe(w, it) }
        if (sellos.isNotEmpty()) ponerSellos(w, "al:${p.anilistId}", sellos.maxOf { it.progreso }, sellos.maxOf { it.opinion }, combinado == null && sellos.all { it.quitado })
        claves.filter { it != "al:${p.anilistId}" }.forEach { w.delete("sync_seg", "clave = ?", arrayOf(it)) }
    }

    private fun readTracking(w: SQLiteDatabase, productionId: Long): Tracking? =
        w.rawQuery(
            "SELECT status, episode, score, notes, favorite, started_at, finished_at, updated_at FROM tracking WHERE production_id = ?",
            arrayOf(productionId.toString()),
        ).use { c ->
            if (!c.moveToFirst()) null else Tracking(
                Status.parse(c.getString(0)), c.getInt(1), c.int(2), c.str(3) ?: "", c.getInt(4) != 0, c.long(5), c.long(6), c.getLong(7),
            )
        }

    private fun encodeParts(parts: List<Part>): String? {
        if (parts.isEmpty()) return null
        val arr = org.json.JSONArray()
        parts.forEach { p ->
            arr.put(org.json.JSONObject().apply {
                put("id", p.anilistId)
                put("title", p.title)
                p.season?.let { put("season", it) }
                p.episodes?.let { put("episodes", it) }
                p.startDate?.let { put("start", it) }
            })
        }
        return arr.toString()
    }

    private fun decodeParts(s: String?): List<Part> {
        if (s.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(s)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Part(
                    o.getInt("id"), o.optString("title"),
                    o.optString("season").takeIf { it.isNotEmpty() },
                    if (o.has("episodes")) o.getInt("episodes") else null,
                    o.optString("start").takeIf { it.isNotEmpty() },
                )
            }
        }.getOrDefault(emptyList())
    }

    fun setTmdbId(franchiseId: Long, tmdbId: Int) {
        writableDatabase.execSQL("UPDATE franchise SET tmdb_id = ? WHERE id = ?", arrayOf<Any>(tmdbId, franchiseId))
    }

    fun setFranchiseSynopsis(franchiseId: Long, text: String) {
        writableDatabase.update("franchise", ContentValues().apply { put("synopsis", text) }, "id = ?", arrayOf(franchiseId.toString()))
    }

    fun setProductionSynopsis(productionId: Long, text: String) {
        writableDatabase.execSQL("UPDATE production SET synopsis = ? WHERE id = ?", arrayOf<Any>(text, productionId))
    }

    fun episodes(productionId: Long): List<Episode> {
        val out = ArrayList<Episode>()
        readableDatabase.rawQuery(
            "SELECT number, title, synopsis, image_url, air_date, source, minutes FROM episode WHERE production_id = ? ORDER BY number",
            arrayOf(productionId.toString()),
        ).use { c -> while (c.moveToNext()) out += Episode(c.getInt(0), c.getString(1), c.getString(2), c.str(3), c.str(4), c.str(5) ?: "", c.int(6)) }
        return out
    }

    fun saveEpisodes(productionId: Long, list: List<Episode>) {
        val w = writableDatabase
        w.beginTransaction()
        try {
            w.delete("episode", "production_id = ?", arrayOf(productionId.toString()))
            list.forEach { e ->
                w.insertOrThrow("episode", null, ContentValues().apply {
                    put("production_id", productionId)
                    put("number", e.number)
                    put("title", e.title)
                    put("synopsis", e.synopsis)
                    put("image_url", e.imageUrl)
                    put("air_date", e.airDate)
                    put("source", e.source)
                    put("minutes", e.minutes)
                })
            }
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
    }

    private fun Cursor.str(i: Int): String? = if (isNull(i)) null else getString(i)
    private fun Cursor.int(i: Int): Int? = if (isNull(i)) null else getInt(i)
    private fun Cursor.long(i: Int): Long? = if (isNull(i)) null else getLong(i)
}

private const val SILENCIO = "silencio:"
