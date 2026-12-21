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
 * Keta → Cookie-Editor → Exportar (JSON) → Compartir con Mochi TV (o copiar y «Pegar sesión» en Ajustes).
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

    /** Guarda una sesión nueva y la manda a la tele elegida. Devuelve el mensaje para mostrar. */
    fun importAndSend(ctx: Context, text: String): String {
        val clean = clean(text) ?: return "Eso no es una sesión de Twitch (falta el auth-token de twitch.tv)"
        save(ctx, clean)
        return try {
            send(ctx, Transport.get(ctx)).optString("message", "Sesión de Twitch guardada en la tele")
        } catch (e: Exception) {
            "Guardé la sesión en el teléfono, pero no pude pasarla a la tele: ${e.message}. Prueba «Volver a mandar» con Wi‑Fi."
        }
    }
}
