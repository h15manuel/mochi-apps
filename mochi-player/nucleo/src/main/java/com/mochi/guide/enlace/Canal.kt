package com.mochi.guide.enlace

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Conversación cifrada entre dos aparatos tuyos, directa por el Wi-Fi: ningún servidor en medio. Cada mensaje va con
 * AES-GCM y un contador: si alguien lo cambia, lo repite o lo desordena, se corta. Las claves de cada conversación son
 * nuevas, así que guardar lo que pasó por la red no sirve para leerlo después.
 */
class Canal internal constructor(private val entra: DataInputStream, private val sale: DataOutputStream, private val kSale: ByteArray, private val kEntra: ByteArray) {
    private var nSale = 0L
    private var nEntra = 0L

    @Synchronized fun mandar(datos: ByteArray) {
        val c = cifrador(Cipher.ENCRYPT_MODE, kSale, nSale++).doFinal(datos)
        sale.writeInt(c.size); sale.write(c); sale.flush()
    }

    /** Lanza si no es de quien tiene que ser, viene dañado o pasa de [max]. */
    fun recibir(max: Int = MAX_CHICO): ByteArray {
        val n = entra.readInt()
        if (n < 16 || n > max + 16) throw IOException("mensaje de tamaño raro")
        val c = ByteArray(n).also { entra.readFully(it) }
        return try { cifrador(Cipher.DECRYPT_MODE, kEntra, nEntra++).doFinal(c) } catch (e: java.security.GeneralSecurityException) { throw NoEsQuienDice() }
    }

    private fun cifrador(modo: Int, clave: ByteArray, n: Long) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(modo, SecretKeySpec(clave, "AES"), GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(0).putLong(n).array()))
    }

    companion object { const val MAX_CHICO = 16 * 1024; const val MAX_FOTO = 8 * 1024 * 1024 }
}

class NoEsQuienDice : IOException("la clave no coincide")

/** El otro aparato contestó que no: [motivo] es uno de [Saludo]. */
class Rechazo(val motivo: Int) : IOException("rechazado: $motivo")

/**
 * Cómo empieza una conversación.
 *  - Ya vinculados: cada lado demuestra que tiene la clave que acordaron al vincularse.
 *  - Vincular: se acuerda una clave nueva y los dos muestran el mismo número. Quien llama se compromete antes de ver los
 *    datos del otro, así que nadie en medio puede buscar claves que den el mismo número: solo le queda adivinar.
 */
object Saludo {
    const val BIEN = 0; const val DESCONOCIDO = 1; const val NO_LISTO = 2; const val OCUPADO = 3
    private const val MARCA = 0x4D504C31   // «MPL1»
    private const val SINCRONIZAR = 1
    private const val VINCULAR = 2
    private const val CURVA = "secp256r1"
    private val azar = SecureRandom()

    sealed interface Entrada {
        class Conocido(val id: String, val canal: Canal) : Entrada
        class Nuevo(val id: String, val acuerdo: Acuerdo) : Entrada
    }

    /** [numero]: el que tienen que mostrar los dos. [clave]: la que se guarda si los dos dicen que sí. */
    class Acuerdo(val canal: Canal, val numero: String, val clave: ByteArray)

    /** Anota todo lo que se dijo en claro: si alguien cambió un byte, las claves no coinciden. */
    private class Hilo(entra: InputStream, sale: OutputStream) {
        val entra = DataInputStream(entra.buffered()); val sale = DataOutputStream(sale.buffered())
        private val dicho = MessageDigest.getInstance("SHA-256")
        fun decir(vararg partes: ByteArray) { partes.forEach { sale.writeShort(it.size); sale.write(it); anotar(it) }; sale.flush() }
        fun oir(max: Int): ByteArray {
            val n = entra.readUnsignedShort()
            if (n > max) throw IOException("saludo de tamaño raro")
            return ByteArray(n).also { entra.readFully(it); anotar(it) }
        }
        private fun anotar(b: ByteArray) { dicho.update(ByteBuffer.allocate(4).putInt(b.size).array()); dicho.update(b) }
        fun resumen(): ByteArray = (dicho.clone() as MessageDigest).digest()
    }

    private fun claves(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(CURVA), azar) }.generateKeyPair()
    private fun nonce() = ByteArray(32).also { azar.nextBytes(it) }
    fun idNuevo(): String = ByteArray(8).also { azar.nextBytes(it) }.joinToString("") { "%02x".format(it) }
    fun idValido(s: String) = s.matches(Regex("[0-9a-f]{16}"))

    private fun secreto(mias: KeyPair, suya: ByteArray): ByteArray {
        val otra = try { KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(suya)) as ECPublicKey } catch (e: java.security.GeneralSecurityException) { throw NoEsQuienDice() }
        val mia = (mias.public as ECPublicKey).params
        // El punto tiene que ser de la misma curva y estar en ella: uno inventado podría revelar la clave.
        val p = (mia.curve.field as java.security.spec.ECFieldFp).p; val x = otra.w.affineX; val y = otra.w.affineY
        val enCurva = otra.params.order == mia.order && x != null && y != null && x.signum() >= 0 && y.signum() >= 0 && x < p && y < p &&
            y.multiply(y).mod(p) == (x.multiply(x).add(mia.curve.a)).multiply(x).add(mia.curve.b).mod(p)
        if (!enCurva) throw NoEsQuienDice()
        return try { KeyAgreement.getInstance("ECDH").apply { init(mias.private); doPhase(otra, true) }.generateSecret() } catch (e: java.security.GeneralSecurityException) { throw NoEsQuienDice() }
    }

    private fun hmac(clave: ByteArray, datos: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(clave, "HmacSHA256")) }.doFinal(datos)
    /** HKDF-SHA256 de un bloque (32 bytes). */
    private fun derivar(prk: ByteArray, para: String) = hmac(prk, "mochi play $para".toByteArray() + 1)

    private fun canal(h: Hilo, prk: ByteArray, llamo: Boolean): Canal {
        val ida = derivar(prk, "ida"); val vuelta = derivar(prk, "vuelta")
        return if (llamo) Canal(h.entra, h.sale, ida, vuelta) else Canal(h.entra, h.sale, vuelta, ida)
    }

    private fun acuerdo(h: Hilo, prk: ByteArray, llamo: Boolean): Acuerdo {
        val n = (ByteBuffer.wrap(derivar(prk, "numero")).long ushr 1) % 1_000_000
        return Acuerdo(canal(h, prk, llamo), "%06d".format(java.util.Locale.ROOT, n), derivar(prk, "vinculo"))
    }

    private fun respuesta(h: Hilo) { h.entra.readUnsignedByte().let { if (it != BIEN) throw Rechazo(it) } }
    private fun empezar(h: Hilo, modo: Int) { h.sale.writeInt(MARCA); h.sale.writeByte(modo) }

    /** Llama a un aparato ya vinculado. */
    fun llamar(entra: InputStream, sale: OutputStream, yo: String, otro: String, clave: ByteArray): Canal {
        val h = Hilo(entra, sale); val k = claves()
        empezar(h, SINCRONIZAR); h.decir(yo.toByteArray(), nonce(), k.public.encoded)
        respuesta(h)
        // El Wi-Fi le dio esa dirección a otro aparato: el que buscamos no está ahí.
        if (String(h.oir(64)) != otro) throw java.net.ConnectException("es otro aparato")
        h.oir(32); val suya = h.oir(200)
        return canal(h, hmac(h.resumen(), clave + secreto(k, suya)), llamo = true)
    }

    /** Llama a un aparato que está esperando vincularse. */
    fun vincular(entra: InputStream, sale: OutputStream, yo: String): Pair<String, Acuerdo> {
        val h = Hilo(entra, sale); val k = claves(); val n = nonce(); val publica = k.public.encoded
        empezar(h, VINCULAR); h.decir(yo.toByteArray(), compromiso(n, publica))
        respuesta(h)
        val id = String(h.oir(64)); if (!idValido(id) || id == yo) throw NoEsQuienDice()
        h.oir(32); val suya = h.oir(200)
        h.decir(n, publica)
        return id to acuerdo(h, hmac(h.resumen(), secreto(k, suya)), llamo = true)
    }

    private fun compromiso(n: ByteArray, publica: ByteArray) = MessageDigest.getInstance("SHA-256").run { update(n); update(publica); digest() }

    /**
     * Contesta una llamada. [claveDe]: la clave guardada de ese aparato, o null si no lo conoces. [puedeVincular]: BIEN solo
     * si la persona tiene abierto «Añadir un dispositivo»; se pregunta una vez por intento, y quien llama lleva la cuenta.
     */
    fun contestar(entra: InputStream, sale: OutputStream, yo: String, claveDe: (String) -> ByteArray?, puedeVincular: () -> Int): Entrada {
        val h = Hilo(entra, sale)
        if (h.entra.readInt() != MARCA) throw IOException("no es Mochi Play")
        val modo = h.entra.readUnsignedByte()
        fun no(motivo: Int): Nothing { h.sale.writeByte(motivo); h.sale.flush(); throw Rechazo(motivo) }
        val id = String(h.oir(64)); if (!idValido(id) || id == yo) throw IOException("aparato raro")
        val k = claves()
        when (modo) {
            SINCRONIZAR -> {
                h.oir(32); val suya = h.oir(200)
                val clave = claveDe(id) ?: no(DESCONOCIDO)
                h.sale.writeByte(BIEN); h.decir(yo.toByteArray(), nonce(), k.public.encoded)
                return Entrada.Conocido(id, canal(h, hmac(h.resumen(), clave + secreto(k, suya)), llamo = false))
            }
            VINCULAR -> {
                val prometido = h.oir(32)
                puedeVincular().let { if (it != BIEN) no(it) }
                h.sale.writeByte(BIEN); h.decir(yo.toByteArray(), nonce(), k.public.encoded)
                val n = h.oir(32); val suya = h.oir(200)
                if (!MessageDigest.isEqual(prometido, compromiso(n, suya))) throw NoEsQuienDice()
                return Entrada.Nuevo(id, acuerdo(h, hmac(h.resumen(), secreto(k, suya)), llamo = false))
            }
            else -> throw IOException("modo desconocido")
        }
    }
}
