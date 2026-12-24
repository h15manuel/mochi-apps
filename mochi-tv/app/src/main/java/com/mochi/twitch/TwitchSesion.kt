package com.mochi.twitch

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Sesión de Twitch para el navegador de la tele (Hija 2.24+). Twitch no deja iniciar sesión dentro de la tele (su
 * control antibots no termina en un WebView), así que la sesión se trae de un navegador del teléfono:
 * Keta → Cookie-Editor → Exportar (JSON) → Compartir con Mochi TV (o copiar y «Iniciar sesión» en Ajustes).
 *
 * - Solo se guardan cookies de twitch.tv (se descarta todo lo demás).
 * - En el teléfono queda cifrada con el almacén de llaves de Android (Vault); nunca en texto ni en el registro.
 * - Se manda a la tele **solo por el Wi‑Fi de casa** (nunca por Telegram), cifrada con AES‑GCM: clave =
 *   SHA‑256("mochi-twitch-sesion-v1|" + clave del buzón), dato asociado "twsesion|" + id del pedido.
 */
object TwitchSesion {
    private const val PREF = "tw_session"
    private val rnd = SecureRandom()

    /** ¿El texto parece una sesión de Twitch? (exportación JSON de Cookie-Editor con auth-token, o el auth-token solo) */
    fun looksLike(text: String?): Boolean {
        val t = text?.trim() ?: return false
        if (t.matches(Regex("[a-z0-9]{20,64}"))) return true
        return t.startsWith("[") && t.contains("twitch.tv") && t.contains("auth-token")
    }

    /** Deja solo las cookies de twitch.tv (y comprueba que esté el auth-token). Devuelve null si no sirve. */
    fun clean(text: String): String? {
        val t = text.trim()
        if (t.matches(Regex("[a-z0-9]{20,64}"))) return t
        return try {
            val a = JSONArray(t)
            val out = JSONArray()
            var auth = false
            for (i in 0 until a.length()) {
                val c = a.optJSONObject(i) ?: continue
                val dom = c.optString("domain").removePrefix(".")
                if (!dom.matches(Regex("([a-z0-9-]+\\.)*twitch\\.tv"))) continue
                if (c.optString("name") == "auth-token" && c.optString("value").isNotEmpty()) auth = true
                out.put(c)
            }
            if (auth) out.toString() else null
        } catch (e: Exception) { null }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE)

    fun save(ctx: Context, clean: String) { prefs(ctx).edit().putString(PREF, Vault.seal(clean)).apply() }
    fun has(ctx: Context) = prefs(ctx).contains(PREF)
    fun forget(ctx: Context) { prefs(ctx).edit().remove(PREF).apply() }
    private fun load(ctx: Context): String? = prefs(ctx).getString(PREF, null)?.let { runCatching { Vault.open(it) }.getOrNull() }

    /** Manda la sesión guardada (o el pedido de cerrarla) a la tele elegida, cifrada y solo por Wi‑Fi. */
    fun send(ctx: Context, t: Transport, clear: Boolean = false): JSONObject {
        val inner = if (clear) JSONObject().put("clear", true)
        else JSONObject().put("cookies", load(ctx) ?: throw Exception("No hay sesión de Twitch guardada en el teléfono"))
        val key = t.pref("key")
        if (key.length < 32) throw Exception("Esta tele no está vinculada")
        val k = MessageDigest.getInstance("SHA-256").digest("mochi-twitch-sesion-v1|$key".toByteArray())
        val id = ByteArray(8).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD("twsesion|$id".toByteArray())
        val body = JSONObject().put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ct", Base64.encodeToString(c.doFinal(inner.toString().toByteArray()), Base64.NO_WRAP))
        return t.lanOnlyWithId("twitch_session", body, id)
    }

    /** ¿Ese estado de la tele dice que hay sesión? (puesta, o recibida y esperando a que se abra el navegador) */
    fun enTele(state: JSONObject?): Boolean {
        val tw = state?.optJSONObject("twitch_web") ?: return false
        return tw.optBoolean("logged") || tw.optBoolean("pending")
    }

    /** [guardada]: el texto ya quedó en el celular o en la tele (se puede vaciar el portapapeles). */
    class Resultado(val mensaje: String, val guardada: Boolean)

    const val YA_HAY = "Ya hay una sesión iniciada. Ciérrala primero en Ajustes › Esta tele"

    /**
     * Regla de la sesión única: qué hacer con una sesión nueva. [tele]: true = la tele ya tiene una, false = no tiene,
     * null = no contestó. Sin respuesta de la tele no se pisa la copia que ya había en el celular.
     */
    fun permite(tele: Boolean?, enCelular: Boolean): Boolean = if (tele == null) !enCelular else !tele

    /** Inicia sesión en la tele [slot] con [texto], o con la copia guardada en el celular si es null. */
    fun iniciar(ctx: Context, slot: String, texto: String?): Resultado {
        val t = Transport.get(ctx)
        val limpia = if (texto == null) null else clean(texto) ?: return Resultado("Eso no es una sesión de Twitch (falta el auth-token de twitch.tv)", false)
        val tele: Boolean? = runCatching { t.callOn(slot, "state", JSONObject()).json?.let { enTele(it) } }.getOrNull()
        if (limpia == null) { if (tele == true) return Resultado(YA_HAY, false) }
        else {
            if (!permite(tele, has(ctx))) return Resultado(if (tele == true) YA_HAY else "La tele no contesta y ya hay una sesión guardada en el celular: prueba con la tele encendida", false)
            save(ctx, limpia)
        }
        return try {
            t.on(slot) { send(ctx, t) }
            Resultado("Sesión iniciada en " + t.deviceName(slot), true)
        } catch (e: Exception) {
            Resultado("La sesión quedó en el celular, pero no llegó a la tele (${e.message}). Toca «Iniciar sesión» con la tele encendida", true)
        }
    }

    /** Cierra la sesión en la tele y recién entonces borra la copia del celular. */
    fun cerrar(ctx: Context, slot: String): String {
        val t = Transport.get(ctx)
        try { t.on(slot) { send(ctx, t, clear = true) } }
        catch (e: Exception) { return "No se cerró: la tele no contestó (${e.message}). Prueba con la tele encendida y en el Wi‑Fi de casa" }
        forget(ctx)
        Avisos.rachas(ctx, slot, JSONArray())
        // antes de la 3.13 la Hija la borra recién al abrir su navegador
        return if (runCatching { t.protoOf(slot) }.getOrDefault(0) >= 23) "Sesión cerrada en la tele y en el celular"
        else "Sesión cerrada. Esta tele la termina de borrar cuando abra Twitch"
    }
}
