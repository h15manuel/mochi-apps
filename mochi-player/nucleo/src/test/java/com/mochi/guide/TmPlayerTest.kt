package com.mochi.guide

import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation
import com.mochi.guide.data.Status
import com.mochi.guide.data.Tracking
import com.mochi.guide.domain.SourceMedia
import com.mochi.guide.domain.TmPlayer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/** Datos inventados: el archivo real es privado. */
class TmPlayerTest {
    private val hoy = 1_798_000_000_000L
    private val dia = 86_400_000L

    private fun visto(t: String, en: Long, msg: Long = 1) =
        JSONObject().put("chat", -1).put("message", msg).put("title", t).put("durationSec", 1420).put("watchedAt", en).put("manual", false)
    private fun archivo(vararg v: JSONObject, corr: JSONArray = JSONArray()) =
        JSONObject().put("format", "tmplayer-sync").put("version", 3).put("watched", JSONArray(v.toList())).put("corrections", corr).toString().toByteArray()
    private fun gz(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()

    private fun f(id: Long, t: String, alt: String = "") = Franchise(id, t, alt, "", null, null, null, null, 0)
    private fun p(id: Long, fr: Long, orden: Int, total: Int? = 12, t: Tracking? = null, kind: Kind = Kind.SEASON, estreno: String? = null, titulo: String = "T$id") = Production(
        id = id, franchiseId = fr, kind = kind, title = titulo, sortOrder = orden, totalEpisodes = total,
        relation = Relation.ORIGINAL, relatedTo = null, coverPath = null, tint = null, tracking = t, startDate = estreno,
    )
    private fun t(s: Status, ep: Int, upd: Long = 1) = Tracking(s, ep, null, "", false, null, null, upd)
    private fun vistas(vararg ep: Int) = ep.mapIndexed { i, e -> TmPlayer.Vista(e, hoy - (100 - i) * dia, 1420) }
    private fun grupo(titulo: String, temporada: Int?, vararg ep: Int) = TmPlayer.Grupo(listOf(titulo), temporada, null, false, vistas(*ep))

    @Test fun losNombresDeSiempre() {
        fun x(s: String) = TmPlayer.nombre(s)!!.let { listOf(it.titulos.first(), it.temporada, it.episodio) }
        assertEquals(listOf("El Gato Azul", 2, 9), x("El-Gato-Azul--S02E09--[Canal.com].mkv"))
        assertEquals(listOf("El Gato Azul", 1, 28), x("El-Gato-Azul--S01E28--CAS--[@Canal].mp4"))
        assertEquals(listOf("El Gato Azul Del Tejado", 4, 19), x("ElGatoAzulDelTejado_S04E19_Canal_com.mkv"))
        assertEquals(listOf("Gato Azul", null, 11), x("Gato Azul 11.mp4"))
        assertEquals(listOf("Gato Azul", 2, 10), x("10 Gato Azul T2 Lat-Jap-Cast-Eng+Subs [@Canal].mp4"))
        assertEquals(listOf("Gato Azul", 2, 12), x("12 Gato Azul FT2 Lat-Jap [@Canal].mp4"))
        assertEquals(listOf("Gato Azul", 1, 891), x("Gato-Azul--S01E0891"))
    }

    @Test fun peliculasConAnioYNombresEntreParentesis() {
        assertEquals(TmPlayer.Nombre(listOf("Gato Azul"), null, null, 2009), TmPlayer.nombre("Gato-Azul-(2009)--[Canal.com].mkv"))
        assertEquals(TmPlayer.Nombre(listOf("Gato Azul IMAX"), null, null, 2026), TmPlayer.nombre("Gato-Azul-[2026]-IMAX--[Canal.com].mkv"))
        assertEquals(listOf("Saga Del Gato", "neko Senki"), TmPlayer.nombre("Saga-Del-Gato-(neko-Senki)--S02E12--[Canal.com].mkv")!!.titulos)
    }

    @Test fun sinTituloOEspecialNoSeAdivina() {
        assertNull(TmPlayer.nombre("33.mp4"))
        assertNull(TmPlayer.nombre("[Canal.com].mkv"))
        assertNull(TmPlayer.nombre("Gato-Azul--S00E03--[Canal.com].mkv"))
    }

    @Test fun leeComprimidoYSinComprimir() {
        val b = archivo(visto("Gato--S01E01.mkv", hoy - dia), visto("Gato--S01E02.mkv", hoy))
        for (x in listOf(b, gz(b))) {
            val a = TmPlayer.leer(x, hoy)!!
            assertEquals(1, a.grupos.size); assertEquals(2, a.vistas); assertEquals(hoy, a.ultima)
        }
    }

    @Test fun otroArchivoNoSirve() {
        assertNull(TmPlayer.leer("hola".toByteArray(), hoy))
        assertNull(TmPlayer.leer(ByteArray(0), hoy))
        assertNull(TmPlayer.leer("{\"format\":\"otro\"}".toByteArray(), hoy))
        assertNull(TmPlayer.leer(byteArrayOf(0x1f, 0x8b.toByte(), 1, 2, 3), hoy))
        assertNull(TmPlayer.leer(gz(archivo(visto("Gato--S01E01.mkv", hoy))).copyOf(40), hoy))
    }

    @Test fun elMismoCapituloEnDosArchivosEsUno() {
        val a = TmPlayer.leer(archivo(visto("Gato--S01E01.mkv", hoy), visto("Gato--S01E01.mp4", hoy - dia)), hoy)!!
        assertEquals(listOf(TmPlayer.Vista(1, hoy - dia, 1420)), a.grupos.single().vistas)
    }

    @Test fun fechasImposiblesNoEntran() {
        assertEquals(0, TmPlayer.leer(archivo(visto("Gato--S01E01.mkv", 0), visto("Gato--S01E02.mkv", hoy + 5 * dia)), hoy)!!.vistas)
    }

    @Test fun laCorreccionCambiaElTituloYNoElCapitulo() {
        val corr = JSONArray().put(JSONObject().put("chat", -1).put("msg", 7).put("fix", "title=Gato Azul")).put(JSONObject().put("chat", -1).put("msg", 8).put("fix", "tmdb=film:1"))
        val g = TmPlayer.leer(archivo(visto("Otro--S01E05.mkv", hoy, 7), visto("Perro--S01E02.mkv", hoy, 8), corr = corr), hoy)!!.grupos
        assertEquals(setOf("Gato Azul T1" to 5, "Perro T1" to 2), g.map { it.etiqueta to it.vistas.single().episodio }.toSet())
    }

    @Test fun ubicaPorTituloYTemporada() {
        val fs = listOf(f(1, "Neko", "El gato azul, Blue Cat"), f(2, "Inu"))
        val ps = listOf(p(10, 1, 0), p(11, 1, 1), p(12, 1, 2, kind = Kind.MOVIE), p(20, 2, 0))
        assertEquals(TmPlayer.Lugar.En(ps[1], vistas(1, 2)), TmPlayer.ubicar(grupo("El Gato Azúl", 2, 1, 2), fs, ps))
        assertEquals(TmPlayer.Lugar.En(ps[3], vistas(3)), TmPlayer.ubicar(grupo("Inu", null, 3), fs, ps))
        assertEquals(TmPlayer.Lugar.NoEsta, TmPlayer.ubicar(grupo("El Gato", 1, 1), fs, ps))
        // Sin temporada y con dos posibles, temporada que no existe, y capítulo que no existe.
        assertEquals(TmPlayer.Lugar.Dudoso, TmPlayer.ubicar(grupo("Neko", null, 3), fs, ps))
        assertEquals(TmPlayer.Lugar.Dudoso, TmPlayer.ubicar(grupo("Neko", 4, 3), fs, ps))
        assertEquals(TmPlayer.Lugar.Dudoso, TmPlayer.ubicar(grupo("Neko", 1, 3, 28), fs, ps))
    }

    @Test fun unEspecialEntremedioNoCorreLasTemporadas() {
        val fs = listOf(f(1, "Neko"))
        val ps = listOf(p(10, 1, 0, titulo = "Neko"), p(11, 1, 1, total = 1, titulo = "Neko: Especial"), p(12, 1, 2, titulo = "Neko Season 2"))
        assertEquals(TmPlayer.Lugar.En(ps[2], vistas(1, 9)), TmPlayer.ubicar(grupo("Neko", 2, 1, 9), fs, ps))
        assertEquals(TmPlayer.Lugar.Dudoso, TmPlayer.ubicar(grupo("Neko", 3, 1), fs, ps))
        assertEquals(TmPlayer.Lugar.En(ps[0], vistas(4)), TmPlayer.ubicar(grupo("Neko", 1, 4), fs, ps))
    }

    @Test fun numeracionDeCorrido() {
        val ps = listOf(p(10, 1, 0, total = 24), p(11, 1, 1, total = 24))
        val r = TmPlayer.ubicar(grupo("Neko", 2, 15, 40, 17), listOf(f(1, "Neko")), ps) as TmPlayer.Lugar.En
        assertEquals(listOf(15, 16, 17), r.vistas.map { it.episodio })
        assertEquals(TmPlayer.Lugar.Dudoso, TmPlayer.ubicar(grupo("Neko", 2, 60), listOf(f(1, "Neko")), ps))
    }

    @Test fun vistoAntesDelEstrenoEsOtraTemporada() {
        val ps = listOf(p(10, 1, 0, estreno = "2030-01-10"))
        assertEquals(TmPlayer.Lugar.Dudoso, TmPlayer.ubicar(grupo("Neko", 1, 1), listOf(f(1, "Neko")), ps))
    }

    @Test fun aniListSoloConElTituloExactoYDuracionParecida() {
        fun m(id: Int, t: String, min: Int, formato: String = "TV", anio: Int = 2026) = SourceMedia(id, t, null, null, format = formato, duration = min, startYear = anio)
        assertEquals(1, TmPlayer.elegir(grupo("Gato Azul", 1, 1), listOf(listOf(m(1, "Gato: Azul!", 24)), listOf(m(2, "Gato Azulado", 24))))?.id)
        assertNull(TmPlayer.elegir(grupo("Gato", 1, 1), listOf(listOf(m(1, "Gato Azul", 24)))))
        assertNull(TmPlayer.elegir(grupo("Gato Azul", 1, 1), listOf(listOf(m(1, "Gato Azul", 3)))))
        assertNull(TmPlayer.elegir(grupo("Gato Azul", 1, 1), listOf(listOf(m(1, "Gato Azul", 24)), listOf(m(2, "Gato azul", 24)))))
        val peli = TmPlayer.Grupo(listOf("Gato Azul"), null, 2009, true, listOf(TmPlayer.Vista(1, hoy, 6600)))
        assertNull(TmPlayer.elegir(peli, listOf(listOf(m(1, "Gato Azul", 110, "MOVIE", 2020)))))
        assertEquals(3, TmPlayer.elegir(peli, listOf(listOf(m(3, "Gato Azul", 110, "MOVIE", 2009))))?.id)
    }

    @Test fun cadaCapituloConSuFecha() {
        val v = vistas(1, 2, 3)
        val s = TmPlayer.sumar(p(10, 1, 0), v)
        assertEquals(3, s.seguimiento!!.episode); assertEquals(Status.WATCHING, s.seguimiento!!.status)
        assertEquals(v[0].en, s.seguimiento!!.startedAt); assertEquals(v[2].en, s.seguimiento!!.updatedAt)
        assertEquals(v.map { it.episodio to it.en }, s.lineas.map { it.episode to it.at })
    }

    @Test fun repetirElArchivoNoCambiaNada() {
        val v = vistas(1, 2, 3)
        val a = TmPlayer.sumar(p(10, 1, 0), v)
        val b = TmPlayer.sumar(p(10, 1, 0, t = a.seguimiento), v)
        assertNull(b.seguimiento); assertEquals(a.lineas, b.lineas)
    }

    @Test fun soloSube() {
        assertNull(TmPlayer.sumar(p(10, 1, 0, t = t(Status.WATCHING, 8)), vistas(1, 2, 3)).seguimiento)
        assertEquals(9, TmPlayer.sumar(p(10, 1, 0, t = t(Status.WATCHING, 5)), vistas(5, 6, 7, 8, 9)).seguimiento!!.episode)
    }

    @Test fun loDejadoPausadoOCompletadoNoSeToca() {
        for (s in listOf(Status.DROPPED, Status.PAUSED, Status.COMPLETED)) assertNull(TmPlayer.sumar(p(10, 1, 0, t = t(s, 3)), vistas(4, 5)).seguimiento)
    }

    @Test fun unSaltoNoSeMarca() {
        val s = TmPlayer.sumar(p(10, 1, 0, t = t(Status.WATCHING, 3)), vistas(8))
        assertTrue(s.saltos); assertNull(s.seguimiento); assertTrue(s.lineas.isEmpty())
    }

    @Test fun unCapituloQueFaltaNoTeDejaPegado() {
        assertEquals(6, TmPlayer.sumar(p(10, 1, 0), vistas(1, 2, 3, 5, 6)).seguimiento!!.episode)
    }

    @Test fun enUnaRepeticionLoDeAntesNoCuenta() {
        assertNull(TmPlayer.sumar(p(10, 1, 0, t = t(Status.REWATCHING, 0, hoy)), vistas(1, 2, 3)).seguimiento)
    }

    @Test fun elUltimoCapituloCompleta() {
        val s = TmPlayer.sumar(p(10, 1, 0, total = 3), vistas(1, 2, 3))
        assertEquals(Status.COMPLETED, s.seguimiento!!.status); assertEquals("COMPLETED", s.lineas.last().status)
        // Y repetirlo deja la misma línea, no otra.
        assertEquals(s.lineas, TmPlayer.sumar(p(10, 1, 0, total = 3, t = s.seguimiento), vistas(1, 2, 3)).lineas)
    }
}
