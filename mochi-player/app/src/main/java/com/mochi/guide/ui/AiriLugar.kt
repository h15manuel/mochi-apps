package com.mochi.guide.ui

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Un rectángulo de la pantalla, en dp. */
internal data class Zona(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    val ancho get() = x2 - x1
    val alto get() = y2 - y1
    fun toca(o: Zona, lado: Float = 0f) = x1 - lado < o.x2 && x2 + lado > o.x1 && y1 < o.y2 && y2 > o.y1
    fun dentroDe(o: Zona) = x1 >= o.x1 && x2 <= o.x2 && y1 >= o.y1 && y2 <= o.y2
}

/**
 * Lo que hay en la pantalla de la tele. [duros]: textos, imágenes y botones, que Airi nunca tapa. [paneles]: tarjetas anchas; puede
 * pararse encima o en su parte vacía, nunca a medias. [foco]: lo elegido.
 */
internal data class Escena(
    val duros: List<Zona>, val paneles: List<Zona> = emptyList(), val foco: Zona? = null,
    /** Lo escrito en lo elegido y, si es un botón dentro de una tarjeta, en esa tarjeta. */
    val textos: List<String> = emptyList(),
) {
    /** Lo que de verdad estorba: sin lo que está fuera de la pantalla, y con lo elegido incluido. */
    fun limpia(ancho: Float, alto: Float): Escena {
        fun vale(z: Zona) = z.ancho > 1f && z.alto > 1f && z.x2 > 0f && z.x1 < ancho && z.y2 > 0f && z.y1 < alto
        val f = foco?.takeIf(::vale)
        return copy(duros = duros.filter(::vale) + listOfNotNull(f), paneles = paneles.filter { vale(it) && it != f }, foco = f)
    }
    fun choca(yo: Zona, lado: Float = 0f) = duros.any { yo.toca(it, lado) } || paneles.any { yo.toca(it) && !yo.dentroDe(it) }
}

/** Dónde se para. [asomada]: solo se le ve medio cuerpo, detrás de un borde. [globo]: esquina de su globo; null = ahí no cabe y no habla. */
internal data class Sitio(val x: Float, val y: Float, val asomada: Boolean, val globo: Pair<Float, Float>? = null) {
    val alto get() = if (asomada) ASOMADA else ALTO
    val zona get() = Zona(x, y, x + ANCHO, y + alto)
    companion object { const val ANCHO = 56f; const val ALTO = 90f; const val ASOMADA = 41f }
}

/** Busca un lugar vacío para Airi y su globo en la tele. Puro: sin Compose ni Android, para poder probarlo. Todo en dp. */
internal object AiriLugar {
    private const val MARGEN = 28f
    private const val BORDE = 14f
    /** El lugar de ahora se conserva salvo que otro sea bastante mejor: así no anda saltando. */
    private const val APEGO = 60f
    /** Donde no cabe su globo tendría que quedarse callada: prefiere otro lugar, aunque quede menos a la derecha. */
    private const val MUDA = 200f

    /**
     * Lo más a la derecha y cerca de lo elegido que se pueda, de preferencia parada sobre algo (el borde de una tarjeta o de la
     * pantalla). Si no cabe entera, asomada; si tampoco, null: se esconde. [techo]: desde dónde se puede (bajo la barra).
     */
    fun elegir(escena: Escena, ancho: Float, alto: Float, techo: Float, actual: Sitio? = null, globo: Pair<Float, Float>? = null): Sitio? {
        val e = escena.limpia(ancho, alto)
        return enModo(e, false, ancho, alto, techo, actual, globo) ?: enModo(e, true, ancho, alto, techo, actual, globo)
    }

    private fun enModo(e: Escena, asomada: Boolean, ancho: Float, alto: Float, techo: Float, actual: Sitio?, globo: Pair<Float, Float>?): Sitio? {
        val mio = if (asomada) Sitio.ASOMADA else Sitio.ALTO
        // Pisos: (altura, desde, hasta).
        val pisos = (e.duros + e.paneles).map { Triple(it.y1, it.x1, it.x2) } + e.paneles.map { Triple(it.y2 - 4f, it.x1, it.x2) } + Triple(alto - 4f, 0f, ancho)
        val ys = HashSet<Float>().apply {
            pisos.forEach { add(it.first - mio) }
            if (!asomada) { var y = techo; while (y + mio <= alto - 4f) { add(y); y += 8f } }
        }.filter { it >= techo && it + mio <= alto }.sorted()
        val tope = ancho - MARGEN - Sitio.ANCHO
        val xs = HashSet<Float>().apply {
            var x = MARGEN; while (x <= tope) { add(x); x += 8f }
            add(tope)
            (e.duros + e.paneles).forEach { z -> for (m in floatArrayOf(6f, 16f)) { add(z.x1 - Sitio.ANCHO - m); add(z.x2 + m) } }
        }.filter { it in MARGEN..tope }.sorted()

        fun puesto(x: Float, y: Float, supera: Float): Pair<Float, Pair<Float, Float>?>? {
            val yo = Zona(x, y, x + Sitio.ANCHO, y + mio)
            val cx = x + Sitio.ANCHO / 2; val cy = y + mio / 2
            var c = 240f * (1f - cx / ancho)
            e.foco?.let { c += 0.2f * hypot((it.x1 + it.x2) / 2 - cx, (it.y1 + it.y2) / 2 - cy) }
            actual?.let { c += 0.25f * hypot(it.x - x, it.y - y) }
            if (c > supera) return null   // ya es peor que el mejor: no hace falta mirar qué toca
            if (e.choca(yo, 6f)) return null
            val piso = pisos.any { abs(it.first - y - mio) < 0.5f && it.second <= x && it.third >= x + Sitio.ANCHO }
            if (asomada && !piso) return null
            var aire = 16f
            e.duros.forEach { if (it.y1 < y + mio && it.y2 > y) aire = min(aire, max(max(it.x1 - x - Sitio.ANCHO, x - it.x2), 0f)) }
            c += 2f * (16f - aire)
            if (!piso) c += 40f
            if (e.paneles.any { yo.dentroDe(it) }) c += 50f
            val g = globo?.let { donde(it, yo, e, ancho, alto) }
            if (globo != null && g == null) c += MUDA
            return c to g
        }
        var mejor: Sitio? = null; var costo = Float.MAX_VALUE
        // De derecha a izquierda y de abajo arriba: en un empate gana lo de más a la derecha.
        for (x in xs.asReversed()) for (y in ys.asReversed()) {
            val p = puesto(x, y, costo) ?: continue
            if (p.first < costo) { costo = p.first; mejor = Sitio(x, y, asomada, p.second) }
        }
        val m = mejor ?: return null
        if (actual != null && actual.asomada == asomada && actual.y >= techo) {
            val p = puesto(actual.x, actual.y, Float.MAX_VALUE)
            if (p != null && p.first - costo < APEGO) return actual.copy(globo = p.second)
        }
        return m
    }

    /** Dónde cabe un globo de ese tamaño junto a ella: a su izquierda, a su derecha o arriba. null = en ninguna parte. */
    fun donde(globo: Pair<Float, Float>, yo: Zona, e: Escena, ancho: Float, alto: Float): Pair<Float, Float>? {
        val (w, h) = globo
        return listOf(
            yo.x1 - 4f - w to yo.y1 + 14f, yo.x1 - 4f - w to yo.y2 - h, yo.x1 - 4f - w to yo.y2 - h - 6f, yo.x1 - 4f - w to yo.y1,
            yo.x2 + 4f to yo.y1 + 14f, yo.x2 + 4f to yo.y2 - h,
            min(yo.x2 - w, ancho - BORDE - w) to yo.y1 - 4f - h, max(yo.x1, BORDE) to yo.y1 - 4f - h,
        ).firstOrNull { (x, y) ->
            val g = Zona(x, y, x + w, y + h)
            x >= BORDE && g.x2 <= ancho - BORDE && y >= 8f && g.y2 <= alto - 8f && !e.choca(g, 4f)
        }
    }

    /** ¿Puede ir caminando? Mismo piso y nada en medio. */
    fun caminando(de: Sitio, a: Sitio, e: Escena): Boolean =
        abs(de.y - a.y) < 1f && de.asomada == a.asomada && !e.choca(Zona(min(de.x, a.x), a.y, max(de.x, a.x) + Sitio.ANCHO, a.y + a.alto))
}
