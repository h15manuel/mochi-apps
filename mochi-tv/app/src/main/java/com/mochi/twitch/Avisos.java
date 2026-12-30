package com.mochi.twitch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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
 * 5.14: una notificación por tele y tema, que se actualiza: «terminó» reemplaza a «está en vivo», «volvió» a «sin señal».
 */
final class Avisos implements Transport.EventListener {
    static final String CH_LIVE = "directos", CH_TV = "tele", CH_ALARM = "despertador", CH_SERVICE = "conexion", CH_TW = "twitch_racha";
    private final Context ctx;
    private final PhoneTwitch twitch;
    private final Transport t;
    /** Tele del aviso que se está armando (para el nombre en el título y los botones). */
    private String slot = Transport.MAIN;
    /** Colores del Mochi Diseño: detalle, peligro y en vivo. */
    static final String DETALLE = "#F7CFE0", PELIGRO = "#FF8A80", EN_VIVO = "#D9364A";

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
        live.setLightColor(Color.parseColor("#F7CFE0"));
        NotificationChannel tv = new NotificationChannel(CH_TV, "La tele", NotificationManager.IMPORTANCE_DEFAULT);
        tv.setDescription("Reinicios, cortes y problemas al abrir canales");
        NotificationChannel alarm = new NotificationChannel(CH_ALARM, "Despertador", NotificationManager.IMPORTANCE_DEFAULT);
        NotificationChannel svc = new NotificationChannel(CH_SERVICE, "Conexión con la tele", NotificationManager.IMPORTANCE_MIN);
        svc.setDescription("Aviso fijo mientras Mochi TV escucha a la tele. Puedes ocultarlo.");
        svc.setShowBadge(false);
        nm.createNotificationChannel(live);
        nm.createNotificationChannel(tv);
        nm.createNotificationChannel(alarm);
        nm.createNotificationChannel(svc);
        NotificationChannel tw = new NotificationChannel(CH_TW, "Racha, cofre y Drops", NotificationManager.IMPORTANCE_DEFAULT);
        tw.setDescription("Lo que Twitch le avisa a la tele: racha ganada o en peligro, cofre disponible y premios de Drops");
        nm.createNotificationChannel(tw);
    }

    /** 5.17: Google dejó de despertar a la app y Android no deja partir la conexión fija con la app cerrada. */
    static void abrela(Context ctx, boolean mostrar) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (!mostrar) { nm.cancel("abrela", 2); return; }
        channels(ctx);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        nm.notify("abrela", 2, new Notification.Builder(ctx, CH_TV).setSmallIcon(R.drawable.ic_n_alerta).setColor(Color.parseColor(DETALLE))
                .setContentTitle("Abre Mochi TV un momento").setContentText("Los avisos de la tele están llegando con atraso")
                .setContentIntent(pi).setAutoCancel(true).setOnlyAlertOnce(true).build());
    }

    private static String clock(long sec) {
        return sec <= 0 ? "—" : new SimpleDateFormat("HH:mm", Locale.US).format(new Date(sec * 1000));
    }

    // ── 5.6: tele que deja de dar señales (desenchufada o sin internet) ──────────────────
    // Cada tele manda un pulso cada 10 min. Si una pasa 25 min sin mandar nada mientras otra sí habla, se avisa una vez;
    // cuando vuelve a hablar, se avisa que volvió. 5.17: vale la hora en que la tele lo mandó (puede haber esperado en el conector),
    // y se compara recién con todo recibido: con la app dormida, el pulso de una tele puede llegar después del aviso de la otra.
    private static final long SILENCIO_MS = 25 * 60_000L;

    private void señales(String from, long ts) {
        android.content.SharedPreferences sp = ctx.getSharedPreferences("señales", Context.MODE_PRIVATE);
        long ahora = System.currentTimeMillis();
        String prev = slot;
        try {
            long antes = sp.getLong("visto@" + from, 0), dicho = Math.min(ts * 1000, ahora);
            if (dicho > antes && sp.getBoolean("muda@" + from, false)) {
                sp.edit().putBoolean("muda@" + from, false).apply();
                slot = from;
                tele("senal", R.drawable.ic_n_tele, false, t.deviceName(from) + " volvió", "La tele vuelve a dar señales");
            }
            if (dicho > antes) sp.edit().putLong("visto@" + from, dicho).apply();
        } finally { slot = prev; }
        if (t.casa.alDia()) alDia();
    }

    /** Revisa si alguna tele se quedó callada mientras otra sí habla. */
    @Override
    public synchronized void alDia() {
        android.content.SharedPreferences sp = ctx.getSharedPreferences("señales", Context.MODE_PRIVATE);
        long ahora = System.currentTimeMillis();
        String prev = slot;
        try {
            boolean alguna = false;
            for (Transport.Dev dv : t.devices()) alguna |= ahora - sp.getLong("visto@" + dv.slot, 0) < SILENCIO_MS;
            if (!alguna) return;   // todas calladas: es la red de la casa o están apagadas, no una tele
            for (Transport.Dev dv : t.devices()) {
                long visto = sp.getLong("visto@" + dv.slot, 0);
                if (visto == 0 || ahora - visto < SILENCIO_MS || sp.getBoolean("muda@" + dv.slot, false)) continue;
                sp.edit().putBoolean("muda@" + dv.slot, true).apply();
                slot = dv.slot;
                tele("senal", R.drawable.ic_n_alerta, true, dv.name + " no da señales", "Desde las " + clock(visto / 1000)
                        + ". ¿Está desenchufada o sin internet?");
            }
        } finally { slot = prev; }
    }

    @Override
    public synchronized void onEvent(String type, JSONObject d, long ts, String from) {
        slot = from == null ? Transport.MAIN : from;
        try { señales(slot, ts); } catch (Exception ignored) { }
        boolean kick = "kick".equals(d.optString("pf"));
        try {
            switch (type) {
                case "live": {
                    String ch = d.optString("ch"), name = d.optString("name", ch);
                    JSONObject info = !kick && twitch.configured() ? twitch.channel(ch) : new JSONObject();
                    Bitmap av = Cards.decode(PhoneTwitch.image(info.optString("avatar")));
                    // 5.15: la foto de lo que muestra la tele; si no viene, la vista previa de Twitch
                    Bitmap prev = foto(d.optString("foto"));
                    if (prev == null) prev = Cards.decode(PhoneTwitch.image(info.optString("preview")));
                    String game = info.optString("game", d.optString("game"));
                    int viewers = info.optInt("viewers", d.optInt("viewers"));
                    int racha = kick ? 0 : racha(ctx, slot, ch, name);
                    enPantalla(ch);
                    StringBuilder text = new StringBuilder(kick ? "En Kick" : "Ya está en la tele");
                    if (!game.isEmpty()) text.append(" · ").append(game);
                    if (viewers > 0) text.append(" · ").append(viewers(viewers)).append(" espectadores");
                    if (racha > 0) text.append(" · racha de ").append(racha);
                    Notification.Builder b = base(CH_LIVE, R.drawable.ic_n_directo, false, name + " está en vivo", text.toString());
                    imagen(b, Cards.live(prev, av, name, game, viewers, racha), av, text.toString());
                    b.addAction(verLaTele()).addAction(apagar("auto_off", "Apagar automático"));
                    notify("directo", b);
                    break;
                }
                case "ended": {
                    String ch = d.optString("ch"), next = d.optString("next", "");
                    JSONObject info = twitch.configured() && !kick ? twitch.channel(ch) : new JSONObject();
                    String name = info.optString("name", ch);
                    String detail = next.isEmpty() || next.equals("null") ? "Espero al próximo canal en vivo" : "Sigue " + next;
                    Notification.Builder b = base(CH_LIVE, R.drawable.ic_n_tele, false, name + " terminó", detail);
                    // si ya se avisó que empezó otro, ese aviso manda: «terminó» queda solo en el historial
                    String actual = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).getString("directo@" + slot, "");
                    if (!actual.isEmpty() && !actual.equalsIgnoreCase(ch)) break;
                    enPantalla("");
                    Bitmap av = Cards.decode(PhoneTwitch.image(info.optString("avatar")));
                    if (av != null) b.setLargeIcon(av);
                    notify("directo", b.addAction(verLaTele()));
                    break;
                }
                case "open_failed": {
                    String ch = d.optString("ch");
                    // Hija 2.12+: el automático avisa una sola vez, al rendirse tras 3 intentos
                    tele("abrir", R.drawable.ic_n_alerta, true, "No pude abrir " + ch + (kick ? " en Kick" : ""),
                            "kick_nav".equals(d.optString("why")) ? "Kick se abrió, pero no entró al canal"
                                    : d.optBoolean("auto") ? "Lo intenté 3 veces. El automático sigue con el resto de tu lista" : "Lo pedí dos veces, pero la tele no lo reproduce");
                    break;
                }
                case "reboot": {
                    String cut = clock(d.optLong("cut")), back = clock(d.optLong("back"));
                    String text = "Se cortó " + cut + " · volvió " + back;
                    Notification.Builder b = base(CH_TV, R.drawable.ic_n_tele, false, t.deviceName(slot) + " se reinició", text);
                    imagen(b, Cards.reboot(t.deviceName(slot), cut, back, d.optString("before"), d.optString("now"), d.optString("reason")), null, text);
                    notify("reinicio", b.addAction(verLaTele()));
                    break;
                }
                case "alarm": {
                    String result = d.optString("result");
                    Notification.Builder b = base(CH_ALARM, R.drawable.ic_n_reloj, false, "Buen día", result);
                    imagen(b, Cards.alarm(d.optString("time"), result), null, result);
                    notify("despertador", b.addAction(verLaTele()).addAction(apagar("alarm_off", "Apagar despertador")));
                    break;
                }
                case "shizuku": {   // el motor de la tele, sea cual sea (el nombre del aviso es el de siempre)
                    boolean ok = d.optBoolean("ok");
                    tele("motor", ok ? R.drawable.ic_n_tele : R.drawable.ic_n_alerta, !ok,
                            ok ? "La tele responde de nuevo" : "red".equals(d.optString("kind")) ? "La tele espera tu respuesta" : "La tele no puede ejecutar órdenes",
                            ok ? "Ya se puede controlar" : "red".equals(d.optString("kind")) ? "Pregunta por la red Wi‑Fi: marca «Permitir siempre» y acepta"
                                    : "sin_permiso".equals(d.optString("kind")) ? "En la tele marca «Permitir siempre» y toca Permitir" + (d.optBoolean("normal") ? ". Mientras tanto funciona normal" : "")
                                    : d.optBoolean("normal") ? "Mientras tanto funciona normal: el control y Google Home la prenden como siempre" : "Mochi Hija lo reintenta sola; si se reinició, puede tardar un minuto");
                    break;
                }
                case "installed": {
                    boolean ok = d.optBoolean("ok");
                    tele("instalar", ok ? R.drawable.ic_n_bajar : R.drawable.ic_n_alerta, !ok,
                            ok ? d.optString("name") + " " + d.optString("version") + " instalada" : "No se instaló " + d.optString("name"), d.optString("result"));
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
                    tele("uso", R.drawable.ic_n_tele, false, busy ? "Tele en uso" : "Tele libre", text);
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
        String de = ch.isEmpty() ? "" : " en " + ch;
        switch (k) {
            case "racha":
                sumaRacha(ch, d.optInt("v"));
                postUrl("racha:" + ch, R.drawable.ic_n_racha, false, "Racha de " + d.optInt("v") + de, (d.optInt("pts") > 0 ? "+" + d.optInt("pts") + " puntos · " : "") + "La sumó la tele mirando el directo",
                        url, d.optInt("v"));
                break;
            case "racha_peligro":
                postUrl("racha:" + ch, R.drawable.ic_n_alerta, true, "Racha en peligro" + de,
                        (text.isEmpty() ? "Se detuvo tu racha." : text) + " Mira un clip o un video del canal.",
                        ch.isEmpty() ? url : "https://www.twitch.tv/" + ch + "/videos", racha(ctx, slot, ch, ch));
                break;
            case "racha_aviso":
                postUrl("racha:" + ch, R.drawable.ic_n_racha, false, "Racha" + de, text, url, racha(ctx, slot, ch, ch));
                break;
            case "cofre":
                postUrl("cofre", R.drawable.ic_n_regalo, false, "Cofre disponible" + de, "Reclámalo tú en Twitch: la tele no lo toca", url, 0);
                break;
            case "premio":
                postUrl("premio", R.drawable.ic_n_regalo, false, text.isEmpty() ? "Ganaste un premio de Twitch" : text, "Lo ganó la tele mirando", url, 0);
                break;
            default:
                Log.i(Transport.TAG, "aviso twitch desconocido: " + k);
        }
    }

    /** Aviso que al tocarlo abre Twitch en el teléfono. [numero]: la racha, en grande (0 = sin número). */
    private void postUrl(String tema, int icono, boolean peligro, String title, String text, String url, int numero) {
        Intent open = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(ctx, url.hashCode(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = base(CH_TW, icono, peligro, title, text).setContentIntent(pi)
                .addAction(new Notification.Action.Builder(null, "Abrir en Twitch", pi).build());
        if (numero > 0) b.setLargeIcon(Cards.numero(numero, Color.parseColor(peligro ? PELIGRO : DETALLE)));
        if (tema.equals("cofre")) b.setTimeoutAfter(15 * 60_000L);   // el cofre dura poco: la notificación también
        notify(tema, b);
    }

    // ── rachas de cada tele: solo canal y número, para ponerlas en los avisos ────────────────
    static void rachas(Context ctx, String slot, JSONArray a) {
        SharedPreferences p = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE);
        String s = a.toString();
        if (!s.equals(p.getString("rachas@" + slot, "[]"))) p.edit().putString("rachas@" + slot, s).apply();
    }

    private static JSONArray leeRachas(Context ctx, String slot) {
        try { return new JSONArray(ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).getString("rachas@" + slot, "[]")); }
        catch (org.json.JSONException e) { return new JSONArray(); }
    }

    static int racha(Context ctx, String slot, String login, String name) {
        JSONArray a = leeRachas(ctx, slot);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String ch = o.optString("ch");
            if (ch.equalsIgnoreCase(login) || ch.equalsIgnoreCase(name)) return o.optInt("v");
        }
        return 0;
    }

    private void sumaRacha(String ch, int v) {
        if (ch.isEmpty() || v <= 0) return;
        try {
            JSONArray a = leeRachas(ctx, slot), out = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!ch.equalsIgnoreCase(a.getJSONObject(i).optString("ch"))) out.put(a.get(i));
            rachas(ctx, slot, out.put(new JSONObject().put("ch", ch).put("v", v).put("st", "ACTIVE")));
        } catch (org.json.JSONException ignored) { }
    }

    private void enPantalla(String ch) { ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).edit().putString("directo@" + slot, ch).apply(); }

    /** Datos de la notificación fija: quién está en vivo de tu lista, espectadores y temperatura. */
    private void pulse(JSONObject d) {
        org.json.JSONArray live = d.optJSONArray("live");
        String title, text, temp = d.optInt("temp") > 0 ? d.optInt("temp") + " °C" : "";   // hay teles que no la informan
        if (live != null && live.length() > 0) {
            JSONObject first = live.optJSONObject(0);
            title = first.optString("name") + " · " + viewers(first.optInt("viewers")) + " espectadores";
            StringBuilder more = new StringBuilder();
            for (int i = 1; i < live.length(); i++) more.append(i == 1 ? "También: " : ", ").append(live.optJSONObject(i).optString("name"));
            text = more + (more.length() > 0 && !temp.isEmpty() ? " · " : "") + temp;
        } else {
            title = "Ningún canal de tu lista en vivo";
            text = (temp.isEmpty() ? "" : temp + " · ") + "RAM " + d.optLong("ram_used_mb") + "/" + d.optLong("ram_total_mb") + " MB"
                    + (d.optBoolean("auto") ? " · automático activado" : "");
        }
        if (t.devices().size() > 1) title = t.deviceName(slot) + " · " + title;
        ctx.getSharedPreferences("tele", Context.MODE_PRIVATE).edit().putString("pulse_title", title).putString("pulse_text", text).apply();
        if (EscuchaService.vivo) EscuchaService.update(ctx, title, text);   // sin la conexión fija no hay notificación fija
    }

    /** «Salí del directo y cerré 2 apps», «Cerré 1 app», «La pantalla ya estaba libre». */
    static String freedText(boolean live, int closed) {
        String apps = closed == 1 ? "cerré 1 app" : "cerré " + closed + " apps";
        String s = live ? (closed > 0 ? "salí del directo y " + apps : "salí del directo") : closed > 0 ? apps : "la pantalla ya estaba libre";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String viewers(int n) { return n >= 1000 ? String.format(Locale.US, "%.1f mil", n / 1000.0).replace(".", ",") : String.valueOf(n); }

    // ── una familia de notificaciones ──────────────────────────────────────────────────────

    /** Base de todas: ícono del tema, título, una frase y la app al tocarla. También queda en el historial. */
    private Notification.Builder base(String channel, int icono, boolean peligro, String title, String text) {
        if (t.devices().size() > 1) text = t.deviceName(slot) + " · " + text;   // con varias teles, de cuál es
        remember(title, text);
        return new Notification.Builder(ctx, channel).setSmallIcon(icono).setColor(Color.parseColor(peligro ? PELIGRO : DETALLE))
                .setContentTitle(title).setContentText(text).setContentIntent(abrirApp(ctx, false)).setAutoCancel(true)
                .setStyle(new Notification.BigTextStyle().bigText(text));
    }

    /** La foto que mandó la tele (JPEG chico, dentro del aviso cifrado). null si no hay o no se puede leer. */
    private static Bitmap foto(String b64) {
        if (b64.isEmpty() || b64.length() > 300_000) return null;
        try {
            byte[] b = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(b, 0, b.length, o);
            if (o.outWidth < 1 || o.outWidth > 1280 || o.outHeight > 1280) return null;
            return android.graphics.BitmapFactory.decodeByteArray(b, 0, b.length);
        } catch (Exception e) { return null; }
    }

    /** Aviso corto de la tele, sin imagen. */
    private void tele(String tema, int icono, boolean peligro, String title, String text) {
        notify(tema, base(CH_TV, icono, peligro, title, text).addAction(verLaTele()));
    }

    /** Imagen grande a todo el ancho; cerrada, muestra la foto del canal. */
    private static void imagen(Notification.Builder b, Bitmap card, Bitmap av, String text) {
        if (av != null) b.setLargeIcon(av);
        b.setStyle(new Notification.BigPictureStyle().bigPicture(card).bigLargeIcon((Bitmap) null).setSummaryText(text));
    }

    /** Un aviso por tele y tema: el nuevo reemplaza al anterior. */
    private void notify(String tema, Notification.Builder b) {
        ctx.getSystemService(NotificationManager.class).notify(tema + "@" + slot, 1, b.build());
    }

    private static PendingIntent abrirApp(Context ctx, boolean novedades) {
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (novedades) open.putExtra("novedades", true);
        return PendingIntent.getActivity(ctx, novedades ? 1 : 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification.Action verLaTele() { return new Notification.Action.Builder(null, "Ver la tele", abrirApp(ctx, false)).build(); }

    private Notification.Action apagar(String accion, String texto) {
        Intent a = new Intent(ctx, AccionReceiver.class).setAction("com.mochi.twitch." + accion).putExtra("slot", slot);
        return new Notification.Action.Builder(null, texto, PendingIntent.getBroadcast(ctx, (accion + slot).hashCode(), a,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build();
    }

    // ── actualización ──────────────────────────────────────────────────────────────────────
    private static int ultimoPct = -1;

    /** Avance de la descarga, en silencio. Android descarta avisos muy seguidos: va de 5 en 5. */
    static synchronized void descarga(Context ctx, String version, int pct) {
        if (pct / 5 == ultimoPct) return;
        ultimoPct = pct / 5;
        channels(ctx);
        ctx.getSystemService(NotificationManager.class).notify("descarga", 1, new Notification.Builder(ctx, CH_SERVICE)
                .setSmallIcon(R.drawable.ic_n_bajar).setColor(Color.parseColor(DETALLE)).setContentTitle("Descargando la " + version)
                .setContentText(pct + " %").setProgress(100, Math.max(0, pct), false).setOnlyAlertOnce(true)
                .setContentIntent(abrirApp(ctx, false)).build());
    }

    static synchronized void descargaFin(Context ctx) {
        ultimoPct = -1;
        ctx.getSystemService(NotificationManager.class).cancel("descarga", 1);
    }

    /** «Mochi TV se actualizó a la 5.x»: al tocarla se abren las novedades. */
    static void actualizada(Context ctx) {
        channels(ctx);
        descargaFin(ctx);
        StringBuilder sb = new StringBuilder();
        for (String x : Updater.INSTANCE.propias(ctx)) sb.append(sb.length() > 0 ? "\n" : "").append("• ").append(x);
        String corto = sb.length() == 0 ? "Ya está lista" : "Toca para ver qué trae";
        PendingIntent pi = abrirApp(ctx, true);
        ctx.getSystemService(NotificationManager.class).notify("actualizada", 1, new Notification.Builder(ctx, CH_TV)
                .setSmallIcon(R.drawable.ic_n_bajar).setColor(Color.parseColor(DETALLE))
                .setContentTitle("Mochi TV se actualizó a la " + SettingsScreenKt.versionName(ctx)).setContentText(corto)
                .setStyle(new Notification.BigTextStyle().bigText(sb.length() == 0 ? corto : sb)).setContentIntent(pi).setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, "Ver novedades", pi).build()).build());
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
