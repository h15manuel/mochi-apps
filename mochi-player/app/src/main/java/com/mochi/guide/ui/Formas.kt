package com.mochi.guide.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath

/**
 * Formas de Material 3 Expressive (galleta, trébol, sol…) hechas con la misma librería que usa Material
 * (androidx.graphics.shapes), porque en la versión estable de material3 sus «MaterialShapes» todavía son internas.
 */
class FormaExpresiva(polygon: RoundedPolygon) : Shape {
    private val normal = polygon.normalized()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = normal.toPath()
        path.transform(android.graphics.Matrix().apply { setScale(size.width, size.height) })
        return Outline.Generic(path.asComposePath())
    }
}

object Formas {
    val Galleta = FormaExpresiva(RoundedPolygon.star(9, innerRadius = 0.8f, rounding = CornerRounding(0.5f)))
    val Trebol = FormaExpresiva(RoundedPolygon.star(4, innerRadius = 0.25f, rounding = CornerRounding(0.42f)))
    val Sol = FormaExpresiva(RoundedPolygon.star(8, innerRadius = 0.78f, rounding = CornerRounding(0.15f)))
    val Rafaga = FormaExpresiva(RoundedPolygon.star(12, innerRadius = 0.82f, rounding = CornerRounding(0.35f)))
    val Gema = FormaExpresiva(RoundedPolygon(6, rounding = CornerRounding(0.25f)))
}
