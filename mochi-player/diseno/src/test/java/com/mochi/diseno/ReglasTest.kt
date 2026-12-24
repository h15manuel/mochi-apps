package com.mochi.diseno

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Las reglas que se pueden comprobar solas. En una app nueva, copia esta prueba en su módulo: lee todas sus pantallas y
 * falla si alguna inventa un color, un tamaño, una esquina o una ventana. [PROPIOS] son los archivos del diseño.
 */
class ReglasTest {
    private val pantallas = File("src/main/java").walkTopDown().filter { it.extension == "kt" && it.name !in PROPIOS }.toList()

    private fun revisa(que: String, regla: Regex) {
        val faltas = pantallas.flatMap { f ->
            f.readLines().withIndex().filter { (_, t) -> !t.trim().let { it.startsWith("*") || it.startsWith("//") || it.startsWith("/*") } && regla.containsMatchIn(t) }
                .map { (i, t) -> "${f.name}:${i + 1} ${t.trim().take(110)}" }
        }
        assertTrue("$que:\n" + faltas.joinToString("\n"), faltas.isEmpty())
    }

    @Test fun hayPantallas() = assertTrue(pantallas.isNotEmpty())
    @Test fun colores() = revisa("Colores sueltos (usa Pal)", Regex("""Color\(0x"""))
    @Test fun letras() = revisa("Tamaños sueltos (usa Letra)", Regex("""fontSize = \d+\.sp"""))
    @Test fun esquinas() = revisa("Esquinas sueltas (usa Forma)", Regex("""RoundedCornerShape\(\d+(\.dp)?\)"""))
    @Test fun ventanas() = revisa("Usa Hoja, HojaMenu o HojaConfirmar", Regex("""(?<!\w)(AlertDialog|OutlinedTextField|DropdownMenu|DropdownMenuItem|ModalBottomSheet)\("""))

    @Test fun elColorNuncaQuedaCafe() = listOf(0xFF8B5A2B, 0xFFB5651D, 0xFFFFC107, 0xFFD2B48C).map { it.toInt() }.forEach { c ->
        val (h, s, _) = aHsl(tonoLimpio(c)); assertTrue("$h", s < 0.01f || h !in 18f..72f)
    }

    private companion object { val PROPIOS = setOf("Tema.kt", "TonoLimpio.kt", "Piezas.kt", "Hoja.kt", "Aviso.kt", "Movimiento.kt") }
}
