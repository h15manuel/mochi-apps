package com.mochi.guide

import com.mochi.guide.domain.Sincronia
import com.mochi.guide.domain.Sincronia.Foto
import com.mochi.guide.domain.Sincronia.Linea
import com.mochi.guide.domain.Sincronia.Mal
import com.mochi.guide.domain.Sincronia.Obra
import com.mochi.guide.domain.Sincronia.Opinion
import com.mochi.guide.domain.Sincronia.Progreso
import com.mochi.guide.domain.Sincronia.Reciente
import com.mochi.guide.domain.Sincronia.VistoSitio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Unir el celular y la tele: nada se pierde, da lo mismo el orden y los dos terminan iguales. */
class SincroniaTest {
    private val ahora = 1_800_000_000_000L

    private fun obra(id: Int, ep: Int, at: Long, estado: String? = "WATCHING", nota: Int? = null, opAt: Long = 0, notas: String = "", act: Long = 5) = Obra(
        "al:$id", "Serie $id", "Temporada 1", "SEASON", id, 25, Progreso(estado, ep, null, null, act, at), Opinion(nota, false, notas, opAt),
    )
    private fun foto(vararg o: Obra) = Foto(obras = o.associateBy { it.clave })

    @Test fun laPrimeraVezGanaElCapituloMasAvanzadoYNoSePierdeNada() {
        // The Detective: 9 en la tele y 5 en el celular; cada uno tiene además una serie que el otro no.
        val r = Sincronia.unir(foto(obra(1, 9, 0), obra(2, 3, 0)), foto(obra(1, 5, 0), obra(3, 7, 0)))
        assertEquals(mapOf("al:1" to 9, "al:2" to 3, "al:3" to 7), r.obras.mapValues { it.value.progreso.episodio })
    }

    @Test fun despuesGanaLoUltimoQueCambiasteAunqueSeaMenos() {
        // Corregiste de 9 a 5 en el celular: tiene que quedar en 5.
        assertEquals(5, Sincronia.unir(foto(obra(1, 9, 100)), foto(obra(1, 5, 200))).obras.getValue("al:1").progreso.episodio)
    }

    @Test fun laNotaDeUnoYElCapituloDelOtroQuedanJuntos() {
        val tele = obra(1, 4, 100, nota = 9, opAt = 300); val cel = obra(1, 6, 200, nota = 7, opAt = 50)
        val r = Sincronia.unir(tele, cel)
        assertEquals(6, r.progreso.episodio); assertEquals(9, r.opinion.nota)
    }

    @Test fun loQueQuitasteNoVuelve() {
        val r = Sincronia.unir(foto(obra(1, 0, 500, estado = null)), foto(obra(1, 8, 100)))
        assertEquals(null, r.obras.getValue("al:1").progreso.estado)
        // ...salvo que después lo hayas vuelto a poner.
        assertEquals("PENDING", Sincronia.unir(r, foto(obra(1, 0, 900, estado = "PENDING"))).obras.getValue("al:1").progreso.estado)
    }

    @Test fun unaLineaDeshechaNoVuelveDelOtroAparato() {
        val l = Linea("al:1", "WATCHING", 3, 77)
        val r = Sincronia.unir(Foto(historial = setOf(l)), Foto(deshechas = setOf(l.id)))
        assertTrue(r.historial.isEmpty()); assertEquals(setOf(l.id), r.deshechas)
    }

    @Test fun desmarcarUnCapituloEnElSitioTambienCuenta() {
        val si = VistoSitio("lain", "2", true, 10); val no = VistoSitio("lain", "2", false, 20)
        assertFalse(Sincronia.unir(Foto(vistos = mapOf(si.id to si)), Foto(vistos = mapOf(no.id to no))).vistos.getValue("lain|2").si)
    }

    private fun azar(r: Random): Foto {
        val est = listOf(null, "WATCHING", "PENDING", "COMPLETED")
        return Foto(
            obras = List(r.nextInt(6)) { obra(r.nextInt(4), r.nextInt(4), r.nextLong(3), est[r.nextInt(4)], if (r.nextBoolean()) r.nextInt(1, 4) else null, r.nextLong(3), "n${r.nextInt(2)}", r.nextLong(3)) }.associateBy { it.clave },
            historial = List(r.nextInt(5)) { Linea("al:${r.nextInt(3)}", "WATCHING", r.nextInt(3), r.nextLong(3)) }.toSet(),
            deshechas = List(r.nextInt(3)) { Linea("al:${r.nextInt(3)}", "WATCHING", r.nextInt(3), r.nextLong(3)).id }.toSet(),
            vistos = List(r.nextInt(5)) { VistoSitio("s${r.nextInt(2)}", "${r.nextInt(3)}", r.nextBoolean(), r.nextLong(3)) }.associateBy { it.id },
            mal = List(r.nextInt(3)) { Mal("s${r.nextInt(2)}", r.nextLong(1, 4), r.nextLong(3)) }.associateBy { it.serie },
            recientes = List(r.nextInt(4)) { Reciente("https://x/${r.nextInt(3)}", if (r.nextInt(4) == 0) "" else "{${r.nextInt(3)}}", r.nextLong(3)) }.associateBy { it.url },
        )
    }

    /** Quién empieza, en qué orden y cuántas veces no puede cambiar el resultado: con tres aparatos y mil casos. */
    @Test fun siempreTerminanIguales() {
        val r = Random(24)
        repeat(1000) {
            val a = azar(r); val b = azar(r); val c = azar(r)
            val h = Sincronia.huella(Sincronia.unir(a, b))
            assertEquals("orden", h, Sincronia.huella(Sincronia.unir(b, a)))
            assertEquals("repetir", h, Sincronia.huella(Sincronia.unir(Sincronia.unir(a, b), b)))
            assertEquals("tres", Sincronia.huella(Sincronia.unir(Sincronia.unir(a, b), c)), Sincronia.huella(Sincronia.unir(a, Sincronia.unir(b, c))))
        }
    }

    @Test fun laHuellaCambiaConCualquierDato() {
        val base = foto(obra(1, 3, 10))
        assertNotEquals(Sincronia.huella(base), Sincronia.huella(foto(obra(1, 4, 10))))
        assertNotEquals(Sincronia.huella(base), Sincronia.huella(foto(obra(1, 3, 10, notas = "x"))))
        // Los nombres pueden ser distintos en cada aparato y no cuentan.
        assertEquals(Sincronia.huella(base), Sincronia.huella(foto(obra(1, 3, 10).copy(franquicia = "Otro nombre"))))
    }

    @Test fun elSelloSiempreAvanza() {
        assertEquals(100, Sincronia.sello(100, 50)); assertEquals(501, Sincronia.sello(100, 500))
    }

    @Test fun loQueNoTieneSentidoNoEntra() {
        val buena = obra(1, 3, ahora)
        val malas = listOf(obra(2, 3, ahora + 10 * 86_400_000L), obra(3, 3, 1, estado = "INVENTADO"), obra(4, -2, 1), obra(5, 1, 1, nota = 99), obra(6, 1, 1).copy(clave = "al:7"))
        val f = Foto(
            obras = (malas + buena).associateBy { it.clave },
            vistos = mapOf("s|1" to VistoSitio("s", "1", true, 5), "s|../x" to VistoSitio("s", "../x", true, 5)),
        )
        val r = Sincronia.limpiar(f, ahora)
        assertEquals(setOf("al:1"), r.obras.keys); assertEquals(setOf("s|1"), r.vistos.keys)
    }

    // ── Silenciar una serie (1/1/2027) ──
    @Test fun silenciarLlegaAlOtroAparatoYGanaLoUltimo() {
        val si = Sincronia.Silencio("al:210", true, 10); val no = si.copy(si = false, at = 20)
        val a = Foto(silencios = mapOf(si.clave to si)); val b = Foto(silencios = mapOf(no.clave to no))
        assertEquals(si, Sincronia.unir(Foto(), a).silencios["al:210"])
        assertEquals(no, Sincronia.unir(a, b).silencios["al:210"]); assertEquals(Sincronia.unir(a, b), Sincronia.unir(b, a))
        assertFalse(Sincronia.huella(a) == Sincronia.huella(Foto()))
        assertTrue(Sincronia.limpiar(Foto(silencios = mapOf("al:1" to Sincronia.Silencio("al:2", true, 5))), 1_000).silencios.isEmpty())
    }
}
