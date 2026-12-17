package com.mochi.twitch;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** «Compartir» desde YouTube, YouTube Music o Twitch → Mochi TV → se abre en la tele. Sin pantalla propia. */
public class ShareActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        String text = i == null ? null : i.getStringExtra(Intent.EXTRA_TEXT);
        // Sesión de Twitch exportada con Cookie-Editor: se guarda cifrada y se pasa a la tele (solo Wi‑Fi)
        if (TwitchSesion.INSTANCE.looksLike(text)) {
            final String s = text;
            // confirmación: cualquier app puede compartir texto; nadie debe poder cambiar la sesión de la tele sin que Nacho lo vea
            new android.app.AlertDialog.Builder(this)
                    .setTitle("¿Usar esta sesión de Twitch en la tele?")
                    .setMessage("Se guarda cifrada en el teléfono y se pasa a la tele por el Wi‑Fi de casa. Hacelo solo si la exportaste vos desde Keta.")
                    .setPositiveButton("Usar", (d, w) -> {
                        Toast.makeText(this, "Guardando la sesión de Twitch…", Toast.LENGTH_SHORT).show();
                        new Thread(() -> {
                            String msg = TwitchSesion.INSTANCE.importAndSend(getApplicationContext(), s);
                            runOnUiThread(() -> { Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_LONG).show(); finish(); });
                        }).start();
                    })
                    .setNegativeButton("Cancelar", (d, w) -> finish())
                    .setOnCancelListener(d -> finish())
                    .show();
            return;
        }
        Matcher m = Pattern.compile("https?://\\S+").matcher(text == null ? "" : text);
        if (!m.find()) {
            Toast.makeText(this, "No encontré un enlace para la tele", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        final String url = m.group();
        Toast.makeText(this, "Mandando a la tele… ✦", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String msg;
            try {
                JSONObject r = Transport.get(this).call("open_url", new JSONObject().put("url", url)).json;
                msg = r.optString("message", "Listo").replaceAll("^[^\\p{L}]+", "");
            } catch (Exception e) {
                msg = "No pude: " + e.getMessage();
            }
            final String text2 = msg;
            runOnUiThread(() -> { Toast.makeText(getApplicationContext(), text2, Toast.LENGTH_LONG).show(); finish(); });
        }).start();
    }
}
