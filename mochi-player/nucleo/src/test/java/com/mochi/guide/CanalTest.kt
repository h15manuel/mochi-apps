package com.mochi.guide

import com.mochi.guide.domain.Sincronia
import com.mochi.guide.enlace.Canal
import com.mochi.guide.enlace.FotoJson
import com.mochi.guide.enlace.NoEsQuienDice
import com.mochi.guide.enlace.Rechazo
import com.mochi.guide.enlace.Saludo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** La conversación entre aparatos, por sockets de verdad dentro del computador que compila. */
class CanalTest {
    private val a = "00000000000000aa"; private val b = "00000000000000bb"
    private val clave = ByteArray(32) { it.toByte() }

    private fun <X, Y> entre(cliente: (Socket) -> X, servidor: (Socket) -> Y): Pair<Result<X>, Result<Y>> {
        val hilos = Executors.newFixedThreadPool(2)
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { ss ->
            val y = hilos.submit(Callable { ss.accept().use { it.soTimeout = 5000; servidor(it) } })
            val x = hilos.submit(Callable { Socket(ss.inetAddress, ss.localPort).use { it.soTimeout = 5000; cliente(it) } })
            fun <T> java.util.concurrent.Future<T>.fin(): Result<T> = try { Result.success(get(15, TimeUnit.SECONDS)) } catch (e: ExecutionException) { Result.failure(e.cause!!) }
            return (x.fin() to y.fin()).also { hilos.shutdownNow() }
        }
    }
    private fun llamar(s: Socket, k: ByteArray = clave) = Saludo.llamar(s.getInputStream(), s.getOutputStream(), a, b, k)
    private fun contestar(s: Socket, k: ByteArray? = clave, vincular: Int = Saludo.NO_LISTO) = Saludo.contestar(s.getInputStream(), s.getOutputStream(), b, { if (it == a) k else null }, { vincular })

    @Test fun dosVinculadosConversan() {
        val largo = ByteArray(300_000) { (it % 251).toByte() }
        val (x, y) = entre({ s -> llamar(s).run { mandar("hola".toByteArray()); mandar(largo); String(recibir()) } }, { s ->
            val c = (contestar(s) as Saludo.Entrada.Conocido).also { assertEquals(a, it.id) }.canal
            assertEquals("hola", String(c.recibir())); assertArrayEquals(largo, c.recibir(Canal.MAX_FOTO)); c.mandar("chao".toByteArray())
        })
        y.getOrThrow(); assertEquals("chao", x.getOrThrow())
    }

    @Test fun conOtraClaveNoSeLeeNada() {
        val (_, y) = entre({ s -> llamar(s, ByteArray(32)).run { mandar("hola".toByteArray()); recibir() } }, { s -> (contestar(s) as Saludo.Entrada.Conocido).canal.recibir() })
        assertTrue("${y.exceptionOrNull()}", y.exceptionOrNull() is NoEsQuienDice)
    }

    @Test fun aUnDesconocidoSeLeDiceQueNo() {
        val (x, _) = entre({ llamar(it) }, { contestar(it, k = null) })
        assertEquals(Saludo.DESCONOCIDO, (x.exceptionOrNull() as Rechazo).motivo)
    }

    @Test fun vincularMuestraElMismoNumeroYLaMismaClave() {
        val (x, y) = entre({ s -> Saludo.vincular(s.getInputStream(), s.getOutputStream(), a).also { it.second.canal.mandar(byteArrayOf(7)) } },
            { s -> (contestar(s, vincular = Saludo.BIEN) as Saludo.Entrada.Nuevo).also { assertEquals(7, it.acuerdo.canal.recibir()[0].toInt()) } })
        val cliente = x.getOrThrow(); val servidor = y.getOrThrow()
        assertEquals(b, cliente.first); assertEquals(a, servidor.id)
        assertTrue(cliente.second.numero.matches(Regex("\\d{6}")))
        assertEquals(cliente.second.numero, servidor.acuerdo.numero); assertArrayEquals(cliente.second.clave, servidor.acuerdo.clave)
    }

    @Test fun sinLaPantallaAbiertaNoSePuedeVincular() {
        val (x, _) = entre({ s -> Saludo.vincular(s.getInputStream(), s.getOutputStream(), a) }, { contestar(it) })
        assertEquals(Saludo.NO_LISTO, (x.exceptionOrNull() as Rechazo).motivo)
    }

    /** Alguien en medio que cambia lo que se dijo en claro: las claves dejan de coincidir. */
    @Test fun siAlguienCambiaElSaludoSeCorta() {
        val (_, y) = entre({ s ->
            val sale = object : java.io.FilterOutputStream(s.getOutputStream()) {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    // El número de una vez: 4 de marca, 1 de modo, 2+16 del nombre y 2 de largo.
                    val c = b.copyOfRange(off, off + len); if (len > 60) c[30] = (c[30] + 1).toByte(); out.write(c)
                }
            }
            Saludo.llamar(s.getInputStream(), sale, a, b, clave).run { mandar("hola".toByteArray()); recibir() }
        }, { s -> (contestar(s) as Saludo.Entrada.Conocido).canal.recibir() })
        assertTrue("${y.exceptionOrNull()}", y.isFailure)
    }

    @Test fun unMensajeGiganteSeRechazaSinLeerlo() {
        val (_, y) = entre({ s -> llamar(s).mandar(ByteArray(Canal.MAX_CHICO + 1)) }, { s -> (contestar(s) as Saludo.Entrada.Conocido).canal.recibir() })
        assertTrue(y.isFailure)
    }

    @Test fun laBibliotecaLlegaIgual() {
        val o = Sincronia.Obra("al:9", "Ñandú «x»", "T1", "SEASON", 9, null, Sincronia.Progreso("WATCHING", 3, null, 8, 5, 6), Sincronia.Opinion(null, true, "a\nb|c", 2))
        val v = Sincronia.VistoSitio("lain", "12.5", true, 4)
        val f = Sincronia.Foto(
            mapOf(o.clave to o), setOf(Sincronia.Linea("al:9", "WATCHING", 3, 1_800_000_000_000)), setOf("al:9|WATCHING|2|5"), mapOf(v.id to v),
            mapOf("lain" to Sincronia.Mal("lain", 339, 7)), mapOf("https://a/1" to Sincronia.Reciente("https://a/1", """{"p":1}""", 3)),
            mapOf("al:9" to Sincronia.Silencio("al:9", true, 6)),
        )
        assertEquals(f, FotoJson.leer(FotoJson.escribir(f)))
    }

    /** El otro aparato puede tener una versión que todavía no conoce los silencios: se lee igual. */
    @Test fun unaVersionAnteriorSeLeeIgual() {
        val b = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(b).use { it.write("""{"obras":[],"historial":[],"deshechas":[],"en_sitio":[],"mal":[],"recientes":[]}""".toByteArray()) }
        assertEquals(Sincronia.Foto(), FotoJson.leer(b.toByteArray()))
    }

    @Test fun basuraNoEsUnaBiblioteca() {
        try { FotoJson.leer(ByteArray(40)); fail() } catch (e: java.io.IOException) { }
    }
}
