package com.mochi.twitch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Traduce los datos cortos que manda la tele en notificaciones de Mochi TV,
 * con su tarjeta dibujada en el teléfono. También guarda un historial corto.
 */
final class Avisos implements Transport.EventListener {
    static final String CH_LIVE = "directos", CH_TV = "tele", CH_ALARM = "despertador", CH_SERVICE = "conexion", CH_TW = "twitch_racha";
    private final Context ctx;
    private final PhoneTwitch twitch;
    private final Transport t;
    /** Tele del aviso que se está armando (para el nombre en el título y los botones). */
    private String slot = Transport.MAIN;
    private static int nextId = 100;

    Avisos(Context ctx, Transport t) {
        this.ctx = ctx.getApplicationContext();
        this.twitch = new PhoneTwitch(t);
        this.t = t;
        Cards.init(this.ctx);
        channels(this.ctx);
    }

    static void channels(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        NotificationChannel live = new NotificationChannel(CH_LIVE, "Directos", NotificationManager.IMPORTANCE_HIGH);
        live.setDescription("Cuando un canal empieza o termina");
        live.enableLights(true);
        live.setLightColor(Color.parseColor("#ff9cc2"));
        NotificationChannel tv = new NotificationChannel(CH_TV, "La tele", NotificationManager.IMPORTANCE_DEFAULT);
        tv.setDescription("Reinicios, Shizuku y problemas al abrir canales");
        NotificationChannel alarm = new NotificationChannel(CH_ALARM, "Despertador", NotificationManager.IMPORTANCE_DEFAULT);
        NotificationChannel svc = new NotificationChannel(CH_SERVICE, "Conexión con la tele", NotificationManager.IMPORTANCE_MIN);
        svc.setDescription("Aviso fijo mientras Mochi TV escucha a la tele. Podés ocultarlo.");
        svc.setShowBadge(false);
        nm.createNotificationChannel(live);
        nm.createNotificationChannel(tv);
        nm.createNotificationChannel(alarm);
        nm.createNotificationChannel(svc);
        NotificationChannel tw = new NotificationChannel(CH_TW, "Racha, cofre y Drops", NotificationManager.IMPORTANCE_DEFAULT);
        tw.setDescription("Lo que Twitch le avisa a la tele: racha ganada o en peligro, cofre disponible y premios de Drops");
        nm.createNotificationChannel(tw);
    }

    private boolean dark() {
        return (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static String clock(long sec) {
        return sec <= 0 ? "—" : new SimpleDateFormat("HH:mm", Locale.US).format(new Date(sec * 1000));
    }

    // ── 5.6: tele que deja de dar señales (desenchufada o sin internet) ──────────────────
    // Cada tele manda un pulso cada 10 min. Si una pasa 25 min sin mandar nada mientras otra sí habla, se avisa una vez;
    // cuando vuelve a hablar, se avisa que volvió.
    private static final long SILENCIO_MS = 25 * 60_000L;

    private void señales(String from) {
        android.content.SharedPreferences sp = ctx.getSharedPreferences("señales", Context.MODE_PRIVATE);
        long ahora = System.currentTimeMillis();
        String prev = slot;
        try {
            if (sp.getBoolean("muda@" + from, false)) {
                sp.edit().putBoolean("muda@" + from, false).apply();
                slot = from;
                post(CH_TV, "✅ " + t.deviceName(from) + " volvió", "La tele vuelve a dar señales", null, null, null);
            }
            sp.edit().putLong("visto@" + from, ahora).apply();
            for (Transport.Dev dv : t.devices()) {
                if (dv.slot.equals(from)) continue;
                long visto = sp.getLong("visto@" + dv.slot, 0);
                if (visto == 0 || ahora - visto < SILENCIO_MS || sp.getBoolean("muda@" + dv.slot, false)) continue;
                sp.edit().putBoolean("muda@" + dv.slot, true).apply();
                slot = dv.slot;
                post(CH_TV, "📴 " + dv.name + " no da señales", "Desde las " + clock(visto / 1000)
                        + " no llega nada de esa tele. ¿Está desenchufada o sin internet?", null, null, null);
            }
        } finally { slot = prev; }
    }

    @Override
    public synchronized void onEvent(String type, JSONObject d, long ts, String from) {
        slot = from == null ? Transport.MAIN : from;
        try { señales(slot); } catch (Exception ignored) { }
        boolean kick = "kick".equals(d.optString("pf"));
        try {
            switch (type) {
                case "live": {
                    String ch = d.optString("ch"), name = d.optString("name", ch);
                    if (kick) {
                        String game = d.optString("game");
                        int viewers = d.optInt("viewers");
                        post(CH_LIVE, "🟢 " + name + " está en vivo en Kick", "Ya está en la tele" + (game.isEmpty() ? "" : " · " + game)
                                + (viewers > 0 ? " · " + viewers(viewers) + " espectadores" : ""), null, null, new String[]{"auto_off", "Apagar automático"});
                        break;
                    }
                    JSONObject info = twitch.configured() ? twitch.channel(ch) : new JSONObject();
                    byte[] av = PhoneTwitch.image(info.optString("avatar"));
                    byte[] prev = PhoneTwitch.image(info.optString("preview"));
                    String game = info.optString("game", d.optString("game"));
                    int viewers = info.optInt("viewers", d.optInt("viewers"));
                    byte[] card = Cards.live(prev, av, name, game, viewers);
                    post(CH_LIVE, "🔴 " + name + " está en vivo", "Ya está en la tele" + (game.isEmpty() ? "" : " · " + game), card, av,
                            new String[]{"auto_off", "Apagar automático"});
                    break;
                }
                case "ended": {
                    String ch = d.optString("ch"), next = d.optString("next", "");
                    JSONObject info = twitch.configured() && !kick ? twitch.channel(ch) : new JSONObject();
                    byte[] av = PhoneTwitch.image(info.optString("avatar"));
                    String name = info.optString("name", ch);
                    String detail = next.isEmpty() || next.equals("null") ? "Espero al próximo canal en vivo" : "Sigue " + next;
                    post(CH_LIVE, "📴 " + name + " terminó", detail, Cards.simple("📴", name + " terminó", detail, av, dark()), av, null);
                    break;
                }
                case "open_failed": {
                    String ch = d.optString("ch");
                    // Hija 2.12+: el automático avisa una sola vez, al rendirse tras 3 intentos
                    post(CH_TV, "⚠️ No pude abrir " + ch + (kick ? " en Kick" : ""),
                            "kick_nav".equals(d.optString("why")) ? "Kick se abrió pero no entró al canal. Si está en vivo, puede que Kick haya cambiado y haya que ajustar Mochi Hija"
                                    : d.optBoolean("auto") ? "Lo intenté 3 veces. El automático sigue con el resto de tu lista" : "Lo pedí dos veces pero la tele no lo reproduce",
                            null, null, null);
                    break;
                }
                case "reboot": {
                    String cut = clock(d.optLong("cut")), back = clock(d.optLong("back"));
                    byte[] card = Cards.reboot(cut, back, d.optString("before"), d.optString("now"), d.optString("reason"));
                    post(CH_TV, "⚡ " + t.deviceName(slot) + " se reinició", "Se cortó " + cut + " · volvió " + back + " · " + d.optString("before") + " → " + d.optString("now"),
                            card, null, null);
                    break;
                }
                case "alarm": {
                    String result = d.optString("result");
                    post(CH_ALARM, "⏰ Buen día", result, Cards.alarm(d.optString("time"), result), null, new String[]{"alarm_off", "Apagar despertador"});
                    break;
                }
                case "shizuku": {
                    boolean ok = d.optBoolean("ok");
                    boolean adb = "adb".equals(d.optString("mode"));   // Hija 3.2: llave por ADB de puerto fijo
                    if ("nucleo".equals(d.optString("mode")))   // Hija 3.3: núcleo propio
                        post(CH_TV, ok ? "✅ Volvió el núcleo de la tele" : "⚠️ Se cayó el núcleo de la tele",
                                ok ? "La tele se puede controlar de nuevo" : "La Hija intenta encenderlo otra vez sola; si la tele se reinició, puede tardar un minuto", null, null, null);
                    else if (adb) post(CH_TV, ok ? "✅ Volvió el ADB de la tele" : "⚠️ Se cortó el ADB de la tele",
                            ok ? "La tele se puede controlar de nuevo" : "Si la tele se reinició, activa otra vez la depuración por red (ADB) en sus opciones de desarrollador", null, null, null);
                    else post(CH_TV, ok ? "✅ Shizuku volvió" : "⚠️ Shizuku no responde",
                            ok ? "La tele se puede controlar de nuevo" : "En la tele abre Shizuku y toca «Iniciar»", null, null, null);
                    break;
                }
                case "installed": {
                    boolean ok = d.optBoolean("ok");
                    post(CH_TV, ok ? "📦 " + d.optString("name") + " " + d.optString("version") + " instalada" : "❌ No se instaló " + d.optString("name"),
                            d.optString("result"), null, null, null);
                    break;
                }
                case "pulse":
                    pulse(d);
                    break;
                case "pieza": {   // Tele compartida
                    boolean busy = d.optBoolean("busy");
                    String why = d.optString("why");
                    String text;
                    if (busy) {
                        // Hija 2.11+ dice si había un directo y cuántas apps cerró; la vieja, no
                        String freed = !d.has("closed") ? "Dejé la pantalla libre" : freedText(d.optBoolean("live"), d.optInt("closed"));
                        text = freed + ". El automático queda en pausa" + (why.isEmpty() ? "" : " · " + why);
                    } else {
                        text = (d.optBoolean("wait") ? "El automático queda en pausa hasta que lo reanudes" : "El automático se reanuda en un minuto")
                                + (why.isEmpty() ? "" : " · " + why);
                    }
                    post(CH_TV, busy ? "📺 Tele en uso" : "🌙 Tele libre", text, null, null, null);
                    break;
                }
                case "watching":   // reparto entre teles: es para las otras Hijas, no se muestra
                    break;
                case "twitch":     // Hija 2.24+: lo que Twitch le avisó al navegador de la tele (nunca reclama nada)
                    twitchEvent(d);
                    break;
                default:
                    Log.i(Transport.TAG, "aviso desconocido: " + type);
            }
        } catch (Exception e) {
            Log.w(Transport.TAG, "notificación " + type + ": " + e);
        }
    }

    /**
     * Racha ganada, racha en peligro, cofre disponible o premio. Al tocarla se abre Twitch en el teléfono en el canal
     * (o en el enlace que mandó Twitch), para que Nacho mire un clip o reclame el cofre él mismo.
     */
    private void twitchEvent(JSONObject d) {
        String k = d.optString("k"), ch = d.optString("ch"), text = d.optString("text");
        String url = d.optString("url");
        if (url.isEmpty() || !url.startsWith("https://")) url = ch.isEmpty() ? "https://www.twitch.tv/" : "https://www.twitch.tv/" + ch;
        switch (k) {
            case "racha":
                postUrl("🔥 Racha de " + d.optInt("v") + " en " + ch, (d.optInt("pts") > 0 ? "+" + d.optInt("pts") + " puntos · " : "") + "La tele la sumó mirando el directo",
                        url, null);
                break;
            case "racha_peligro":
                postUrl("⚠️ Racha en peligro" + (ch.isEmpty() ? "" : " en " + ch),
                        (text.isEmpty() ? "Se detuvo tu racha" : text) + " Toca para abrir el canal y mirar un clip o un video.",
                        ch.isEmpty() ? url : "https://www.twitch.tv/" + ch + "/videos", null);
                break;
            case "racha_aviso":
                postUrl("🔥 Racha" + (ch.isEmpty() ? "" : " en " + ch), text, url, null);
                break;
            case "cofre":
                postUrl("🎁 Cofre disponible en " + ch, "Reclamalo desde Twitch en el teléfono (la tele no lo toca)", url, "cofre");
                break;
            case "premio":
                postUrl("🏅 " + (text.isEmpty() ? "Ganaste un premio de Twitch" : text), "Lo ganó la tele mirando", url, null);
                break;
            default:
                Log.i(Transport.TAG, "aviso twitch desconocido: " + k);
        }
    }

    /** Notificación que al tocarla abre un enlace (Twitch en el teléfono). Con tag, reemplaza a la anterior igual. */
    private void postUrl(String title, String text, String url, String tag) {
        if (t.devices().size() > 1) text = t.deviceName(slot) + " · " + text;
        remember(title, text);
        Intent open = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(ctx, url.hashCode(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(ctx, CH_TW)
                .setSmallIcon(R.drawable.ic_stat).setColor(Color.parseColor("#9146ff"))
                .setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true)
                .setStyle(new Notification.BigTextStyle().bigText(text));
        if ("cofre".equals(tag)) b.setTimeoutAfter(15 * 60_000L);   // el cofre dura poco: la notificación también
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (tag != null) nm.notify(tag + slot, 1, b.build()); else nm.notify(nextId++, b.build());
    }

    /** Datos de la notificación fija: quién está en vivo de tu lista, espectadores y temperatura. */
    private void pulse(JSONObject d) {
        org.json.JSONArray live = d.optJSONArray("live");
        String title, text;
        if (live != null && live.length() > 0) {
            JSONObject first = live.optJSONObject(0);
            title = "🔴 " + first.optString("name") + " · " + viewers(first.optInt("viewers")) + " espectadores";
            StringBuilder more = new StringBuilder();
            for (int i = 1; i < live.length(); i++) more.append(i == 1 ? "También: " : ", ").append(live.optJSONObject(i).optString("name"));
            text = (more.length() > 0 ? more + " · " : "") + "🌡 " + d.optInt("temp") + " °C";
        } else {
            title = "Ningún canal de tu lista en vivo";
            text = "🌡 " + d.optInt("temp") + " °C · RAM " + d.optLong("ram_used_mb") + "/" + d.optLong("ram_total_mb") + " MB"
                    + (d.optBoolean("auto") ? " · automático activado" : "");
        }
        if (t.devices().size() > 1) title = t.deviceName(slot) + " · " + title;
        ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).edit().putString("pulse_title", title).putString("pulse_text", text).apply();
        EscuchaService.update(ctx, title, text);
    }

    /** «Salí del directo y cerré 2 apps», «Cerré 1 app», «La pantalla ya estaba libre». */
    static String freedText(boolean live, int closed) {
        String apps = closed == 1 ? "cerré 1 app" : "cerré " + closed + " apps";
        String s = live ? (closed > 0 ? "salí del directo y " + apps : "salí del directo") : closed > 0 ? apps : "la pantalla ya estaba libre";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String viewers(int n) { return n >= 1000 ? String.format(Locale.US, "%.1f mil", n / 1000.0).replace(".", ",") : String.valueOf(n); }

    private void post(String channel, String title, String text, byte[] card, byte[] avatar, String[] action) {
        if (t.devices().size() > 1) text = t.deviceName(slot) + " · " + text;   // con varias teles, de cuál es
        remember(title, text);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_stat).setColor(Color.parseColor("#d6457f"))
                .setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true);
        Bitmap av = avatar == null ? null : BitmapFactory.decodeByteArray(avatar, 0, avatar.length);
        if (av != null) b.setLargeIcon(av);
        if (card != null) {
            Bitmap big = BitmapFactory.decodeByteArray(card, 0, card.length);
            if (big != null) {
                Notification.BigPictureStyle style = new Notification.BigPictureStyle().bigPicture(big).setSummaryText(text);
                if (av != null) style.bigLargeIcon((Bitmap) null);
                b.setStyle(style);
            }
        } else {
            b.setStyle(new Notification.BigTextStyle().bigText(text));
        }
        if (action != null) {
            Intent a = new Intent(ctx, AccionReceiver.class).setAction("com.mochi.twitch." + action[0]).putExtra("slot", slot);
            PendingIntent ap = PendingIntent.getBroadcast(ctx, (action[0] + slot).hashCode(), a, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(null, action[1], ap).build());
        }
        b.addAction(new Notification.Action.Builder(null, "Ver la tele", pi).build());
        ctx.getSystemService(NotificationManager.class).notify(nextId++, b.build());
    }

    /** Historial corto para la pestaña de avisos de la app. */
    private void remember(String title, String text) {
        try {
            SharedPreferences p = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE);
            JSONArray a = new JSONArray(p.getString("history", "[]"));
            JSONArray out = new JSONArray();
            out.put(new JSONObject().put("t", System.currentTimeMillis() / 1000).put("title", title).put("text", text));
            for (int i = 0; i < a.length() && i < 29; i++) out.put(a.get(i));
            p.edit().putString("history", out.toString()).apply();
        } catch (Exception ignored) { }
    }

    static String history(Context ctx) {
        return ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).getString("history", "[]");
    }
}
