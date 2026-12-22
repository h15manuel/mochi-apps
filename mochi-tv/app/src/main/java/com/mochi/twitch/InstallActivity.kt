package com.mochi.twitch

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast

/** «Compartir → Instalar en la tele» (o abrir una .apk con Mochi TV): prepara la APK y la muestra en la app. */
class InstallActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val i = intent
        val uri: Uri? = when {
            i == null -> null
            Intent.ACTION_SEND == i.action -> if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> i.data
        }
        if (uri == null) {
            Toast.makeText(this, "No llegó ningún archivo", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        Toast.makeText(this, "Preparando la APK… ✦", Toast.LENGTH_SHORT).show()
        Thread {
            val info = ApkTools.receive(this, uri).toString()
            runOnUiThread {
                startActivity(Intent(this, MainActivity::class.java).putExtra("apk_info", info).putExtra("apk_token", ApkTools.TOKEN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
            }
        }.start()
    }
}
