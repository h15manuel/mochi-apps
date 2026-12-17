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
        // 5.1: solo enlaces http/https bien formados, y siempre con confirmación: cualquier app puede compartir texto
        // con Mochi TV, y nada debe abrirse en la tele sin que lo veas
        android.net.Uri u = android.net.Uri.parse(url);
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
        if (!(scheme.equals("http") || scheme.equals("https")) || u.getHost() == null || u.getHost().isEmpty()) {
            Toast.makeText(this, "Solo puedo abrir enlaces http o https en la tele", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        final Transport t = Transport.get(this);
        final String slot = t.activeSlot();   // la tele que se muestra en la pregunta es a la que va
        String shown = url.length() > 300 ? url.substring(0, 300) + "…" : url;
        new android.app.AlertDialog.Builder(this)
                .setTitle("¿Abrir esto en la tele?")
                .setMessage(shown + "\n\nEn: " + t.deviceName(slot))
                .setPositiveButton("Abrir", (d, w) -> send(t, slot, url))
                .setNegativeButton("Cancelar", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void send(Transport t, String slot, String url) {
        Toast.makeText(this, "Mandando a la tele… ✦", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String msg;
            try {
                JSONObject r = t.callOn(slot, "open_url", new JSONObject().put("url", url)).json;
                msg = r.optString("message", "Listo").replaceAll("^[^\\p{L}]+", "");
            } catch (Exception e) {
                msg = "No pude: " + e.getMessage();
            }
            final String text2 = msg;
            runOnUiThread(() -> { Toast.makeText(getApplicationContext(), text2, Toast.LENGTH_LONG).show(); finish(); });
        }).start();
    }
}
