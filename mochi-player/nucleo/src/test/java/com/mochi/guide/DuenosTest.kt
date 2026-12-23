package com.mochi.guide

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regla de Nacho: cada dato tiene un solo dueño. Esta prueba lee el código de los tres módulos y FALLA si algo
 * escribe fuera de su dueño. Lo que todavía no tiene dueño (preferencias del motor) queda congelado: se puede bajar
 * el número, nunca subirlo. Al crear cada dueño, su fila pasa a «solo en».
 */
class DuenosTest {
    private val raiz = File("..").canonicalFile
    private val fuentes: List<Pair<String, String>> by lazy {
        listOf("nucleo/src/main", "motor/src/main", "app/src/main").flatMap { d ->
            File(raiz, d).walkTopDown().filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
                .map { it.relativeTo(raiz).path.replace('\\', '/') to sinComentarios(it.readText()) }.toList()
        }
    }

    private fun sinComentarios(s: String) = s.replace(Regex("""/\*[\s\S]*?\*/"""), "").lines()
        .joinToString("\n") { l -> l.replace(Regex("""(^|\s)//.*$"""), "") }

    private fun donde(re: Regex) = fuentes.filter { re.containsMatchIn(it.second) }.map { it.first.substringAfterLast('/') }.toSet()

    @Test fun seLeyoElCodigo() = assertTrue("no encontré el código (${fuentes.size} archivos)", fuentes.size > 100)

    @Test fun elSeguimientoSoloLoEscribeBiblioteca() {
        val fuera = donde(Regex("""\b(saveTracking|ponerSeguimiento|insertHistoryUnica|borrarHistorial)\s*\(""")) - setOf("Db.kt", "Biblioteca.kt")
        assertTrue("escriben el seguimiento sin pasar por Biblioteca: $fuera", fuera.isEmpty())
    }

    @Test fun laBaseSoloLaTocaDb() {
        val fuera = donde(Regex("""\b(writableDatabase|execSQL)\b""")) - setOf("Db.kt")
        assertTrue("tocan la base directo: $fuera", fuera.isEmpty())
    }

    /** Escrituras de preferencias por archivo, contadas el 23/12. Bajan a medida que cada dueño las absorbe. */
    private val congeladas = mapOf(
        "Store.kt" to 24, "Net.kt" to 2, "MainActivity.kt" to 3,
        "PlayerActivity.java" to 21, "CatalogScreen.java" to 8, "AiriGuia.java" to 4, "Iptv.java" to 3,
        "Avisos.java" to 2, "Secrets.java" to 2, "AnimeScreen.java" to 1, "EmbedActivity.java" to 1,
        "ProveedorIA.java" to 1, "WebVideoActivity.java" to 1,
    )

    @Test fun noAparecenEscriturasNuevasDePreferencias() {
        val re = Regex("""\.edit\(\)""")
        val mal = fuentes.mapNotNull { (ruta, s) ->
            val n = re.findAll(s).count(); val nombre = ruta.substringAfterLast('/')
            val max = congeladas[nombre] ?: 0
            if (n > max) "$nombre: $n (máximo $max)" else null
        }
        assertTrue("preferencias escritas fuera de su dueño: $mal", mal.isEmpty())
    }
}
