package com.mochi.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pedido de Nacho: «no dos aplicaciones diferentes, no una aplicación dentro de otra». Esta prueba FALLA si vuelve una
 * pantalla vieja ya borrada, si una pantalla abre el reproductor para algo que no sea reproducir, o si aparece un salto
 * nuevo a lo que todavía falta mudar. Lo pendiente está contado: se puede bajar, nunca subir.
 */
class UnaSolaAppTest {
    private val raiz: File = generateSequence(File(System.getProperty("user.dir")).canonicalFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "motor").isDirectory } ?: File("..").canonicalFile

    private fun fuentes(modulo: String) = File(raiz, "$modulo/src/main").walkTopDown()
        .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
        .map { f -> f.name to f.readText().replace(Regex("""/\*[\s\S]*?\*/"""), "").lines().joinToString("\n") { it.replace(Regex("""(^|\s)//.*$"""), "") } }
        .toList()

    /** Pantallas viejas que ya se rehicieron en Mochi Play. Al borrar otra, se agrega aquí. */
    private val borradas = listOf("AnimeScreen", "CatalogScreen", "buildBrowser", "openBrowser", "ChanAdapter", "videoSheet", "listSheet", "CineScreen",
        "buildHome", "showHome", "fillHome", "AlignScroll", "abrirPortada", "heroItems", "railItem")

    @Test fun lasPantallasBorradasNoVuelven() {
        val motor = fuentes("motor")
        assertTrue("no encontré el código del motor en $raiz", motor.size > 30)
        val vuelven = borradas.filter { b -> motor.any { (n, s) -> n.startsWith("$b.") || Regex("""\b$b\b""").containsMatchIn(s) } }
        assertTrue("volvieron pantallas viejas: $vuelven", vuelven.isEmpty())
    }

    /** «En vivo y videos» es de Mochi Play: una lista ya no se abre en el navegador de canales del reproductor. */
    @Test fun lasListasNoSeAbrenEnElReproductor() {
        val todo = fuentes("app") + fuentes("motor")
        val vuelven = todo.filter { (_, s) -> "lista_id" in s || Regex("""\babrirLista\b""").containsMatchIn(s) }.map { it.first }
        assertTrue("abren una lista en el reproductor: $vuelven", vuelven.isEmpty())
    }

    @Test fun lasPantallasNoAbrenElReproductorDirecto() {
        val fuera = fuentes("app").filter { Regex("""\bPlayerActivity\b""").containsMatchIn(it.second) }.map { it.first }
        assertTrue("abren PlayerActivity sin pasar por Motor: $fuera", fuera.isEmpty())
    }

    /** Saltos a pantallas del reproductor viejo que faltan: cine (etapa 2), y portada (3). */
    @Test fun losSaltosPendientesNoCrecen() {
        val pendientes = mapOf("abrirPelicula" to 0, "abrirPortada" to 0)
        val app = fuentes("app")
        val hoy = pendientes.keys.associateWith { m -> app.sumOf { Regex("""Motor\.$m\s*\(""").findAll(it.second).count() } }
        val demas = hoy.filter { (m, n) -> n > pendientes.getValue(m) }
        assertTrue("saltos nuevos a pantallas viejas: $demas (máximo $pendientes)", demas.isEmpty())
        val otros = app.flatMap { (_, s) -> Regex("""Motor\.(abrir\w*)\s*\(""").findAll(s).map { it.groupValues[1] }.toList() }.toSet() -
            pendientes.keys - setOf("abrirReciente", "abrirCanal", "abrirEnlace", "abrirSerie" /* la ficha de Mochi Play, no el reproductor */)
        assertEquals("formas nuevas de abrir el reproductor: revisar que solo reproduzcan", emptySet<String>(), otros)
    }
}
