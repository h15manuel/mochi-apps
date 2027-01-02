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
    /** La carpeta mochi-player: se busca hacia arriba la que tiene settings.gradle.kts (Gradle no siempre corre en el módulo). */
    private val raiz: File = generateSequence(File(System.getProperty("user.dir")).canonicalFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "motor").isDirectory } ?: File("..").canonicalFile
    private val fuentes: List<Pair<String, String>> by lazy {
        listOf("nucleo/src/main", "motor/src/main", "app/src/main").flatMap { d ->
            File(raiz, d).walkTopDown().filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
                .map { it.relativeTo(raiz).path.replace('\\', '/') to sinComentarios(it.readText()) }.toList()
        }
    }

    private fun sinComentarios(s: String) = s.replace(Regex("""/\*[\s\S]*?\*/"""), "").lines()
        .joinToString("\n") { l -> l.replace(Regex("""(^|\s)//.*$"""), "") }

    private fun donde(re: Regex) = fuentes.filter { re.containsMatchIn(it.second) }.map { it.first.substringAfterLast('/') }.toSet()

    @Test fun seLeyoElCodigo() {
        // Cada módulo tiene que aportar archivos: si una carpeta no se encuentra, las demás reglas pasarían sin revisar nada.
        for ((modulo, minimo) in listOf("nucleo/" to 15, "motor/" to 40, "app/" to 10)) {
            val n = fuentes.count { it.first.startsWith(modulo) }
            assertTrue("encontré $n archivos en $modulo (en $raiz); esperaba al menos $minimo", n >= minimo)
        }
    }

    @Test fun elSeguimientoSoloLoEscribeBiblioteca() {
        val fuera = donde(Regex("""\b(saveTracking|ponerSeguimiento|insertHistoryUnica|borrarHistorial|ponerVistoEnSitio|importarVistosSitio)\s*\(""")) - setOf("Db.kt", "Biblioteca.kt")
        assertTrue("escriben el seguimiento sin pasar por Biblioteca: $fuera", fuera.isEmpty())
    }

    /** Los vistos de cada sitio viven en la Biblioteca: las preferencias viejas («vistos») solo se leen para pasarlas. */
    @Test fun losVistosViejosNoSeEscriben() {
        val fuera = donde(Regex("""put\w*\(\s*"vistos"""")).toSet()
        assertTrue("escriben los vistos viejos: $fuera", fuera.isEmpty())
    }

    @Test fun laBaseSoloLaTocaDb() {
        val fuera = donde(Regex("""\b(writableDatabase|execSQL)\b""")) - setOf("Db.kt")
        assertTrue("tocan la base directo: $fuera", fuera.isEmpty())
    }

    /** Escrituras de preferencias por archivo, contadas el 23/12. Bajan a medida que cada dueño las absorbe. */
    private val congeladas = mapOf(
        // 28: cómo se ve Explorar (lista o cuadrícula)
        "Store.kt" to 28, "Net.kt" to 2, "MainActivity.kt" to 3,
        "PlayerActivity.java" to 10, "AiriGuia.java" to 1, "AiriCasa.java" to 4, "Iptv.java" to 3,
        "Avisos.java" to 2, "ClaveVieja.java" to 1, "EmbedActivity.java" to 1,
        // 3: «videos de páginas web», que escribía la búsqueda vieja
        "Preferencias.java" to 3,
        // 6.0: el permiso de la IA lo escribe solo su dueño (antes lo escribía PlayerActivity, que baja a 16)
        "ProveedorIA.java" to 1,
        // 6.0: fuente, servidor, subtítulos y último capítulo de películas y series (antes en CatalogScreen, ya borrada)
        "Reproducir.java" to 4,
        // 6.0: favoritos, grupos y vistos; historial y nombres de los videos (los escribía PlayerActivity, que baja de 16 a 10)
        "Canales.java" to 2, "Historial.java" to 2,
        // 1/1/2027: cuándo se salió del último video, para borrar lo guardado
        "LimpiezaVideos.java" to 1,
        // 2/1/2027: volumen estable y aspecto de los subtítulos, con un solo dueño para Ajustes y el reproductor
        "GustosVideo.java" to 2,
        // 2/1/2027: ajustes de las descargas, en su propio archivo
        "Descargas.java" to 1,
    )

    /** Audio preferido y monitor: los cambian dos procesos, así que solo los escribe Preferencias (por su puerta interna). */
    @Test fun audioYMonitorSoloPorPreferencias() {
        val monitor = donde(Regex("""putBoolean\(\s*"monitor"""")) - setOf("Preferencias.java")
        assertTrue("guardan el monitor sin pasar por Preferencias: $monitor", monitor.isEmpty())
        // «web» guarda el audio de cada sitio. EmbedActivity solo lee ahí el aviso viejo de maratón (ahora en «web_embed»).
        val web = donde(Regex("""getSharedPreferences\(\s*"web"\s*,""")) - setOf("Preferencias.java", "EmbedActivity.java")
        assertTrue("abren el archivo del audio sin pasar por Preferencias: $web", web.isEmpty())
        val embed = fuentes.first { it.first.endsWith("/EmbedActivity.java") }.second
        assertTrue("EmbedActivity no debe escribir en «web»", !Regex("""getSharedPreferences\(\s*"web"\s*,\s*0\s*\)\.edit""").containsMatchIn(embed))
    }

    /** Tus canales y tu historial: un solo dueño cada uno, use quien use el reproductor, las pantallas o la IA. */
    @Test fun canalesEHistorialSoloPorSusDuenos() {
        for ((clave, dueno) in listOf("cols" to "Canales.java", "seen" to "Canales.java", "recents" to "Historial.java", "chrecents" to "Historial.java", "meta" to "Historial.java")) {
            val fuera = donde(Regex("""putString\(\s*"$clave"""")) - setOf(dueno)
            assertTrue("guardan «$clave» sin pasar por $dueno: $fuera", fuera.isEmpty())
        }
        val listas = donde(Regex("""putString\(\s*"lists"""")) - setOf("Iptv.java")
        assertTrue("guardan las listas sin pasar por Iptv: $listas", listas.isEmpty())
    }

    /** Cuánto habla Airi, su look y lo que ya dijo: solo AiriCasa (Inicio, Ajustes y el reproductor la comparten). */
    @Test fun airiTieneUnSoloDueno() {
        val fuera = donde(Regex("""put(Int|String)\(\s*"(modo|look|dicho)"""")) - setOf("AiriCasa.java")
        assertTrue("guardan ajustes de Airi sin pasar por AiriCasa: $fuera", fuera.isEmpty())
    }

    /** Con qué se ven las películas y series y por dónde vas: solo Reproducir. */
    @Test fun laFuenteSoloPorReproducir() {
        val fuera = donde(Regex(""""(emb_src|emb_subs|emb_server|emb_srv_user|series_ult)"""")) - setOf("Reproducir.java")
        assertTrue("leen o guardan la fuente sin pasar por Reproducir: $fuera", fuera.isEmpty())
    }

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
