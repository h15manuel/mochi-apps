package com.mochi.guide.ui

import android.view.View
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult

private const val IMAGEN = "airi:img"
private const val PANEL = "airi:panel"
private const val SUYO = "airi:yo"

/** Aquí hay una imagen: Airi no se para encima. Las portadas de [Cover] ya la llevan. */
internal fun Modifier.esImagen(): Modifier = testTag(IMAGEN)
/** Una tarjeta: puede pararse en su borde o en su parte vacía. */
internal fun Modifier.esPanel(): Modifier = testTag(PANEL)
/** Ella y su globo: no se esquiva a sí misma. */
internal fun Modifier.esAiri(): Modifier = testTag(SUYO)

/**
 * Lee qué hay ahora en la pantalla (textos, imágenes, tarjetas y lo elegido) del mismo árbol que usan los lectores de pantalla.
 * Solo en el hilo principal y con la pantalla quieta. null = no se pudo: Airi se esconde antes que tapar algo.
 */
internal fun leerEscena(vista: View, densidad: Float): Escena? = runCatching {
    val raiz = (vista as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode ?: return@runCatching null
    val total = raiz.size.width.toFloat() to raiz.size.height.toFloat()
    if (total.first <= 0f || total.second <= 0f) return@runCatching null
    val duros = ArrayList<Zona>(); val paneles = ArrayList<Zona>()
    var foco: SemanticsNode? = null; var tarjetaDelFoco: SemanticsNode? = null
    fun Rect.zona() = Zona(left / densidad, top / densidad, right / densidad, bottom / densidad)

    fun ve(n: SemanticsNode, tarjeta: SemanticsNode?) {
        val c = n.config
        val marca = c.getOrNull(SemanticsProperties.TestTag)
        if (marca == SUYO) return
        val z = n.boundsInRoot
        val vacio = z.width < 1f || z.height < 1f
        val grande = z.width > total.first * 0.4f
        val clic = c.getOrNull(SemanticsActions.OnClick) != null
        if (c.getOrNull(SemanticsProperties.Focused) == true) { foco = n; tarjetaDelFoco = tarjeta }
        if (!vacio) {
            val texto = c.getOrNull(SemanticsProperties.Text)
            when {
                // Un texto ocupa lo que miden sus letras, no todo el ancho que le dieron.
                texto != null -> duros += lineas(n, z).map { it.zona() }
                c.getOrNull(SemanticsProperties.EditableText) != null -> duros += z.zona()
                // Los fondos enormes no cuentan: sobre ellos va todo lo demás.
                marca == IMAGEN -> if (z.width * z.height < total.first * total.second * 0.4f) duros += z.zona()
                marca == PANEL || clic -> if (grande) paneles += z.zona() else duros += z.zona()
                n.children.isEmpty() && c.getOrNull(SemanticsProperties.ContentDescription) != null && !grande -> duros += z.zona()
            }
        }
        val suya = if (marca == PANEL) n else tarjeta
        n.children.forEach { ve(it, suya) }
    }
    ve(raiz, null)
    val textos = LinkedHashSet<String>()
    fun junta(n: SemanticsNode) {
        n.config.getOrNull(SemanticsProperties.Text)?.forEach { textos += it.text }
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.let(textos::addAll)
        n.children.forEach(::junta)
    }
    foco?.let(::junta); tarjetaDelFoco?.let(::junta)
    Escena(duros, paneles, foco?.boundsInRoot?.zona(), textos.toList())
}.getOrNull()

private fun lineas(n: SemanticsNode, dentro: Rect): List<Rect> {
    val medidas = ArrayList<TextLayoutResult>(1)
    n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(medidas)
    val t = medidas.firstOrNull() ?: return listOf(dentro)
    val o = n.positionInRoot
    return (0 until t.lineCount).map {
        Rect(o.x + t.getLineLeft(it), o.y + t.getLineTop(it), o.x + t.getLineRight(it), o.y + t.getLineBottom(it)).intersect(dentro)
    }.filter { it.width > 0f && it.height > 0f }
}
