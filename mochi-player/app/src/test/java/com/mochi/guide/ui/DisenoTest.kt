package com.mochi.guide.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** El diseño sale de un solo lugar (Theme.kt). Si una pantalla inventa un color, un tamaño o un control, no compila. */
class DisenoTest {
    private val raiz = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/java/com/mochi/guide/ui").isDirectory }
    private val ui = File(raiz, "app/src/main/java/com/mochi/guide/ui").listFiles()!!.filter { it.extension == "kt" }
    private val sistema = setOf("Theme.kt", "TonoLimpio.kt")

    private fun faltas(archivos: List<File>, permitidas: Map<String, Int> = emptyMap(), regla: Regex): List<String> = archivos.flatMap { f ->
        val l = f.readLines().withIndex().filter { (_, t) -> !t.trim().let { it.startsWith("*") || it.startsWith("//") || it.startsWith("/*") } && regla.containsMatchIn(t) }
        if (l.size <= (permitidas[f.name] ?: 0)) emptyList() else l.map { (i, t) -> "${f.name}:${i + 1} ${t.trim().take(110)}" }
    }

    @Test fun losColoresSalenDelTema() {
        // Lo permitido son dibujos: marcas de los servicios, la vista previa de Ajustes, sombras de texto y Tu Recap.
        val p = mapOf("SettingsCards.kt" to 5, "VideoPage.kt" to 2, "RecapScreen.kt" to 4, "Components.kt" to 3)
        val f = faltas(ui.filter { it.name !in sistema }, p, Regex("""Color\(0x"""))
        assertTrue("Colores sueltos (usa Pal):\n" + f.joinToString("\n"), f.isEmpty())
    }

    @Test fun losTamanosDeLetraSalenDelTema() {
        val f = faltas(ui.filter { it.name !in sistema }, mapOf("RecapScreen.kt" to 6), Regex("""fontSize = \d+\.sp"""))
        assertTrue("Tamaños sueltos (usa Letra):\n" + f.joinToString("\n"), f.isEmpty())
    }

    @Test fun lasEsquinasSalenDelTema() {
        // Quedan las barritas de avance y la hoja, que solo redondea arriba.
        val f = faltas(ui.filter { it.name !in sistema }, mapOf("HomeScreen.kt" to 1, "RecapScreen.kt" to 1), Regex("""RoundedCornerShape\(\d+(\.dp)?\)"""))
        assertTrue("Esquinas sueltas (usa Forma):\n" + f.joinToString("\n"), f.isEmpty())
    }

    @Test fun nadaDeVentanasNiMenusDeMaterial() {
        val f = faltas(ui, emptyMap(), Regex("""(?<!\w)(AlertDialog|OutlinedTextField|DropdownMenu|DropdownMenuItem|ModalBottomSheet)\("""))
        assertTrue("Usa Hoja, HojaMenu u HojaConfirmar:\n" + f.joinToString("\n"), f.isEmpty())
    }

    @Test fun losEmojisSoloEnFrasesConCarino() {
        val f = ui.filter { it.name != "RecapScreen.kt" }.flatMap { a ->
            a.readLines().withIndex().filter { (_, t) -> !t.trim().let { it.startsWith("*") || it.startsWith("//") || it.startsWith("/*") } && t.codePoints().anyMatch { it in 0x1F000..0x1FAFF || it == 0x2728 || it == 0x2B50 || it in 0x23E9..0x23FF } }
                .map { (i, t) -> "${a.name}:${i + 1} ${t.trim().take(110)}" }
        }
        assertTrue("Usa un ícono de AppIcons:\n" + f.joinToString("\n"), f.isEmpty())
    }

    @Test fun losEstilosSePuedenMezclar() {
        // Material anima la etiqueta de un campo entre dos estilos: con altos en unidades distintas se cerraba la app.
        val t = tipos(androidx.compose.ui.text.font.FontFamily.Default)
        listOf(t.displayLarge, t.headlineMedium, t.headlineSmall, t.titleLarge, t.titleMedium, t.bodyLarge, t.bodyMedium, t.bodySmall, t.labelLarge, t.labelMedium, t.labelSmall).forEach {
            assertTrue(it.fontSize.isSp); assertTrue(it.lineHeight.isSp); assertTrue(it.letterSpacing.isEm)
        }
        androidx.compose.ui.text.lerp(t.bodyLarge, t.bodySmall, 0.5f)
    }

    @Test fun ningunTextoEmpiezaConUnEspacioSobrante() {
        // Al quitar un emoji del comienzo queda « Favorito»: se nota corrido.
        val f = faltas(ui, emptyMap(), Regex("""Text\((if \([^"]*\) )?" \S"""))
        assertTrue(f.joinToString("\n"), f.isEmpty())
    }

    @Test fun elReproductorUsaLosMismosColores() {
        val tema = File(raiz, "app/src/main/java/com/mochi/guide/ui/Theme.kt").readText()
        val motor = File(raiz, "motor/src/main/java/com/mochi/player/Ui.java").readText()
        fun pal(n: String) = Regex("val $n = Color\\(0x([0-9A-F]{8})\\)").find(tema)!!.groupValues[1]
        fun java(n: String) = Regex("\\b$n = 0x([0-9A-F]{8})").find(motor)!!.groupValues[1]
        mapOf("Bg" to "BG", "Text" to "ON_SURFACE", "Muted" to "ON_SURFACE_VARIANT", "Sakura" to "ACCENT", "Card" to "SURFACE", "CardStrong" to "SURFACE_HIGH", "Alta" to "SURFACE_HIGHEST", "Elegido" to "ELEGIDO")
            .forEach { (k, j) -> assertEquals("$k y $j", pal(k), java(j)) }
    }

    @Test fun elReproductorNoInventaTamanosNiEsquinas() {
        val motor = File(raiz, "motor/src/main/java/com/mochi/player").listFiles()!!.filter { it.name in setOf("PlayerActivity.java", "Tactil.java", "PanelCapitulos.java", "EmbedActivity.java", "WebVideoActivity.java", "VideoRed.java") }
        // Lo permitido: el «10» dentro del ícono de saltar.
        val letra = faltas(motor, mapOf("Tactil.java" to 1), Regex("""\b(label|title)\((this|a), [^;]*?, \d+, |[= (]label\([^;]*?, \d+, [A-Z]"""))
        assertTrue("Tamaños sueltos (usa Ui):\n" + letra.joinToString("\n"), letra.isEmpty())
        val esquina = faltas(motor, emptyMap(), Regex("""Ui\.focus\([^;]*, 1[0-9], 1[0-9],|expressive\([^;]*, 1[0-9], 1[0-9],"""))
        assertTrue("Esquinas sueltas (usa Ui.R_):\n" + esquina.joinToString("\n"), esquina.isEmpty())
    }

    /** Lo que un video no trae no se ofrece: ni calidad única, ni «este video no trae» subtítulos. */
    @Test fun elReproductorNoMuestraOpcionesVacias() {
        val t = File(raiz, "motor/src/main/java/com/mochi/player/PlayerActivity.java").readText()
        listOf("una sola calidad", "una sola pista", "este video no trae", "Datos del video", "\"Idioma\"").forEach { assertTrue(it, it !in t) }
        assertTrue("if (calidades().size() > 1)" in t)
    }

    @Test fun elColorDeLaPortadaNuncaQuedaCafe() {
        val portadas = listOf(0xFF8B5A2B, 0xFFB5651D, 0xFF6B6B23, 0xFFFFC107, 0xFFD2B48C, 0xFF7A5230, 0xFFFFE89A).map { it.toInt() }
        portadas.forEach { c ->
            val (h, s, l) = aHsl(tonoLimpio(c))
            assertTrue("${Integer.toHexString(c)} quedó en matiz $h", s < 0.01f || h !in 18f..72f)
            assertTrue(l in 0.1f..0.34f)
        }
    }

    @Test fun elColorQuedaOscuroYSinSaturarDeMas() {
        listOf(0xFFFF0090, 0xFF00FF00, 0xFF1E90FF, 0xFFFF9EDB, 0xFF220044, 0xFF9ED8FF).map { it.toInt() }.forEach { c ->
            val (h, s, l) = aHsl(tonoLimpio(c))
            assertTrue("sat $s", s <= 0.61f); assertTrue("luz $l", l in 0.21f..0.33f)
            assertEquals("se conserva el matiz", aHsl(c).first, h, 2.5f)
        }
    }

    @Test fun unRojoQuedaRojoRosadoYNoCafe() {
        listOf(0xFFFF0000, 0xFFC0392B, 0xFFFF6347).map { it.toInt() }.forEach { c -> val h = aHsl(tonoLimpio(c)).first; assertTrue("$h", h in 343f..352f) }
    }

    @Test fun unaPortadaGrisBlancaONegraDejaUnGrisTenue() {
        listOf(0xFF808080, 0xFFFFFFFF, 0xFF000000, 0xFF8A8784).map { it.toInt() }.forEach { c -> assertEquals(0f, aHsl(tonoLimpio(c)).second, 0.01f) }
    }

    /** Cinco portadas cálidas quedaban todas del mismo rosado y «Dinámico» parecía no cambiar. */
    @Test fun losTonosDinamicosSeDistinguenEntreSi() {
        val calidas = listOf(0xFFB5651D, 0xFFFFC107, 0xFFC0392B, 0xFFFF6347, 0xFFD2B48C).map { it.toInt() }
        val mezcla = listOf(0xFF1E90FF, 0xFF808080, 0xFF2070E0, 0xFFFF0090, 0xFFB5651D).map { it.toInt() }
        listOf(calidas to 4, mezcla to 4).forEach { (portadas, minimo) ->
            val h = tonosDinamicos(portadas).map { c -> aHsl(c).also { (m, s, l) -> assertTrue("café: $m", m !in 18f..72f); assertTrue(s in 0.43f..0.62f); assertTrue(l in 0.25f..0.34f) }.first }
            assertTrue("$h", h.size >= minimo)
            h.forEachIndexed { i, a -> h.drop(i + 1).forEach { b -> val d = kotlin.math.abs(a - b).let { minOf(it, 360f - it) }; assertTrue("$h", d >= 32f) } }
            // El fondo vuelve a limpiar el color: no debe moverlo.
            tonosDinamicos(portadas).forEach { c -> assertEquals(aHsl(c).first, aHsl(tonoLimpio(c)).first, 2.5f) }
        }
        assertEquals(1, tonosDinamicos(listOf(0xFF808080.toInt())).size)
    }

    @Test fun unTonoElegidoAManoConservaSuColor() {
        val limon = 0xFFFFE89A.toInt()
        assertEquals(aHsl(limon).first, aHsl(tonoLimpio(limon, elegido = true)).first, 2.5f)
    }
}
