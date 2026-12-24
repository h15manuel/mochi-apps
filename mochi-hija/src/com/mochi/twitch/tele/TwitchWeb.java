package com.mochi.twitch.tele;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Twitch en un navegador propio (ajuste por aparato `twitch_web`, Hija 2.24). Carga Twitch con la sesión de Nacho para
 * que cuente la racha, los puntos y los Drops (la app de Twitch para TV no los cuenta: probado el 08/12/2026).
 *
 * - Modo (`mode`): «mobile» (m.twitch.tv como Chrome de Android, por defecto) o «desktop» (www.twitch.tv como Chrome
 *   de escritorio). Chat (`chat`): apagado por defecto (video a pantalla completa) o al costado. Llegan como extras
 *   desde `Device.openWeb`, según los ajustes `twitch_web_mode` y `twitch_web_chat`.
 * - Corre en su propio proceso (`:web`): al salir (Inicio, otra app, Atrás) se cierra entera y devuelve la memoria.
 * - Solo mira: NUNCA hace clic en nada de Twitch (ni el cofre, ni seguir, ni el chat). Lo único que hace sobre la
 *   página: CSS (video grande, sin chat), preferencias del reproductor, `play()` si el video quedó en pausa al cargar,
 *   y escuchar (sin tocar) los avisos que Twitch le manda a la página: racha, puntos, cofre disponible, Drops y la lista
 *   de rachas. Esos datos van a `HijaService` → `Core.twitchEvent` → aviso «twitch» a Mochi TV.
 * - Solo el shell (permiso DUMP) la puede abrir.
 * - Deja en files/twitch_web.json si hay sesión iniciada y con qué usuario (lo lee `Core.state`), nunca la cookie.
 */
public final class TwitchWeb extends Activity {
    static final String FILE = "twitch_web.json";
    static final String ACTION_EVENT = "com.mochi.twitch.tele.TW_EVENT";
    /** Sesión que mandó Mochi TV, cifrada con Vault; se importa y se borra al cargar la página. */
    static final String PENDING = "tw_session.pending";
    private static final Pattern CHROME = Pattern.compile("Chrome/([0-9.]+)");
    private WebView web;
    private boolean login, mobile = true, chat;

    /** Escucha (sin tocar) los avisos de Twitch y la lista de rachas; arranca el video si quedó en pausa al cargar. */
    private static final String HOOK_JS = "(function(){"
            + "if(window.__mochiB)return;window.__mochiB=1;"
            + "var send=function(o){try{o.page=(location.pathname.split('/')[1]||'');MochiTw.ev(JSON.stringify(o))}catch(e){}};"
            + "var OW=window.WebSocket;"
            + "var hook=function(ws){ws.addEventListener('message',function(m){try{var d=typeof m.data==='string'?m.data:'';"
            + "if(!/points-earned|watch-streak|drop-progress|create-notification|claim-available/.test(d))return;"
            + "var o=JSON.parse(d);var x=(o.notification&&o.notification.pubsub)||(o.data&&o.data.message);"
            + "if(typeof x==='string')x=JSON.parse(x);if(x&&x.type)send({k:'ps',t:x.type,d:x.data});}catch(e){}});};"
            + "var W=function(u,p){var ws=p===undefined?new OW(u):new OW(u,p);try{if(/hermes|pubsub/.test(u))hook(ws)}catch(e){}return ws;};"
            + "W.prototype=OW.prototype;W.CONNECTING=0;W.OPEN=1;W.CLOSING=2;W.CLOSED=3;window.WebSocket=W;"
            + "var OF=window.fetch;window.fetch=function(i,init){var p=OF.apply(this,arguments);"
            + "try{var u=(typeof i==='string')?i:(i&&i.url)||'';var b=init&&init.body;"
            + "if(/gql\\.twitch\\.tv/.test(u)&&typeof b==='string'&&/WatchStreak|ChannelPointsContext/.test(b)){p.then(function(r){r.clone().json().then(function(j){"
            + "[].concat(j).forEach(function(x){var s=x&&x.data&&x.data.batchGetWatchStreaks;if(s)send({k:'rachas',l:s.map(function(e){"
            + "return{ch:(e.channel&&(e.channel.login||e.channel.displayName))||(e.owner&&e.owner.login)||'',v:e.value,st:e.state,exp:e.expiresAt,at:e.achievedAt}})});"
            + "var cp=x&&x.data&&x.data.community&&x.data.community.channel&&x.data.community.channel.self&&x.data.community.channel.self.communityPoints;"
            + "if(cp)send({k:'puntos',bal:cp.balance,claim:cp.availableClaim?cp.availableClaim.id:''})})"
            + "}).catch(function(){})}).catch(function(){})}}catch(e){}return p;};"
            + "var t0=Date.now();var iv=setInterval(function(){var v=document.querySelector('video');"
            + "if(v&&v.paused&&v.readyState>=2)v.play().catch(function(){});if(Date.now()-t0>90000)clearInterval(iv)},3000);"
            // 2.25: «el video avanza» (cada 10 s como mucho). La Hija lo usa además del audio para confirmar que el
            // directo se ve: con algunos canales el audio no aparecía en dumpsys y daba «no arrancó» aunque sonaba.
            + "var lt=-1,ls=0;setInterval(function(){var v=document.querySelector('video');if(!v)return;"
            + "if(!v.paused&&v.readyState>=3&&lt>=0&&v.currentTime>lt+1&&Date.now()-ls>=10000){ls=Date.now();send({k:'vid',mu:!!v.muted})}"
            + "lt=v.currentTime},4000);"
            + "})();";

    /** Escritorio: preferencias del reproductor (sin silencio, volumen, 720p60 si no hay una elegida). */
    private static final String DESKTOP_PREFS_JS = "(function(){"
            + "try{var r=false;"
            + "if(localStorage.getItem('video-muted')!=='{\"default\":false}'){localStorage.setItem('video-muted','{\"default\":false}');r=true;}"
            + "if(!localStorage.getItem('video-quality')){localStorage.setItem('video-quality','{\"default\":\"720p60\"}');r=true;}"
            + "var v=parseFloat(localStorage.getItem('volume'));if(!(v>0.05))localStorage.setItem('volume','1');"
            + "if(r&&!sessionStorage.getItem('mochiR')){sessionStorage.setItem('mochiR','1');location.reload();}}catch(e){}"
            + "})();";

    /**
     * CSS por modo (medido en la TV-Box, 60 cuadros por segundo): escritorio sin chat ~10 % de cuadros perdidos,
     * celular con chat ~17-23 %, escritorio con chat ~29 % (además el chat de escritorio se reconectaba seguido).
     * Escritorio: «persistent-player» tiene transform y z-index bajo; el chat desplazado (-340 px) se acomoda a la derecha.
     */
    private static final String CSS_DESKTOP = "html,body{overflow:hidden!important;background:#000!important}"
            + ".top-nav,#sideNav,.side-nav{display:none!important}"
            + ".persistent-player{transform:none!important}"
            + ".persistent-player,.root-scrollable__content,.twilight-main{z-index:2147483000!important}"
            + ".video-player__container{top:0!important;left:0!important;bottom:0!important;width:100%!important;height:100%!important;max-height:none!important}"
            + "[data-a-target=video-player] video{width:100%!important;height:100%!important;max-height:none!important;object-fit:contain!important}";
    private static final String CSS_DESKTOP_FULL = "[data-a-target=video-player]{position:fixed!important;top:0!important;left:0!important;width:100vw!important;"
            + "height:100vh!important;max-height:none!important;z-index:2147483000!important;background:#000!important}"
            + ".right-column{display:none!important}";
    private static final String CSS_DESKTOP_CHAT = "[data-a-target=video-player]{position:fixed!important;top:0!important;left:0!important;width:calc(100vw - 340px)!important;"
            + "height:100vh!important;max-height:none!important;z-index:2147483000!important;background:#000!important}"
            + ".right-column{display:block!important;visibility:visible!important;position:fixed!important;top:0!important;right:0!important;width:340px!important;height:100vh!important;z-index:2147483001!important}"
            + ".channel-root__right-column--expanded{transform:none!important;left:0!important;right:auto!important;width:340px!important;height:100vh!important}"
            + ".toggle-visibility__right-column--expanded{display:none!important}";
    /** Celular: con chat se deja como viene (video y chat al costado); sin chat el reproductor ocupa toda la pantalla. */
    private static final String CSS_MOBILE_FULL = "html,body{overflow:hidden!important;background:#000!important}"
            + "[data-a-target=video-player]{position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;"
            + "max-width:none!important;max-height:none!important;padding:0!important;z-index:2147483000!important;background:#000!important}"
            + "[data-a-target=video-player] video{width:100%!important;height:100%!important;object-fit:contain!important}"
            + "[class*=playerContainerMWeb]{width:100%!important;height:100%!important}";

    private String css() {
        if (mobile) return chat ? "" : CSS_MOBILE_FULL;
        return CSS_DESKTOP + (chat ? CSS_DESKTOP_CHAT : CSS_DESKTOP_FULL);
    }

    private String pageJs() {
        String c = css().replace("\\", "\\\\").replace("'", "\\'");
        return HOOK_JS + (mobile ? "" : DESKTOP_PREFS_JS)
                + "(function(){var s=document.getElementById('mochiCss');if(!s){s=document.createElement('style');s.id='mochiCss';"
                + "document.documentElement.appendChild(s);}s.textContent='" + c + "';})();";
    }

    /** Puente de la página a la Hija: solo recibe avisos cortos; los valida y los pasa al servicio principal. */
    private final class Bridge {
        @JavascriptInterface
        public void ev(String json) {
            if (json == null || json.length() > 30000) return;
            try {
                new JSONObject(json);
                startService(new Intent(TwitchWeb.this, HijaService.class).setAction(ACTION_EVENT).putExtra("ev", json));
            } catch (Exception e) { Log.w("TWITCH WEB", "aviso de la página no válido: " + e.getClass().getSimpleName()); }
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Log.init(getFilesDir());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        // depuración del navegador (Chrome DevTools por adb): solo con «--ez devtools true», y esta actividad solo la abre el shell
        if (getIntent() != null && getIntent().getBooleanExtra("devtools", false)) WebView.setWebContentsDebuggingEnabled(true);
        web = new WebView(this);
        web.setBackgroundColor(0xFF000000);
        web.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "MochiTw");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageCommitVisible(WebView v, String url) {
                if (!login && isTwitch(url)) v.evaluateJavascript(pageJs(), null);   // lo antes posible: escuchar avisos
            }
            /** No sale de Twitch: cualquier enlace a otro sitio (anuncios, etc.) no se abre. */
            @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest r) {
                String host = r.getUrl() == null ? "" : String.valueOf(r.getUrl().getHost());
                boolean ok = r.getUrl() != null && "https".equals(r.getUrl().getScheme()) && host.matches("([a-z0-9-]+\\.)*twitch\\.tv");
                if (!ok) Log.i("TWITCH WEB", "No abro un enlace fuera de Twitch (" + host + ")");
                return !ok;
            }
            @Override public void onPageFinished(WebView v, String url) {
                CookieManager.getInstance().flush();
                saveLogin();
                if (!login && isTwitch(url)) v.evaluateJavascript(pageJs(), null);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            /** Sin el ícono gris de «play» mientras carga el video. */
            @Override public Bitmap getDefaultVideoPoster() { return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); }
        });
        setContentView(web);
        load(getIntent());
    }

    private static boolean isTwitch(String url) { return url != null && url.matches("https://(www|m)\\.twitch\\.tv/.*"); }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        load(i);
    }

    private void load(Intent i) {
        importPending();
        importSession(i);
        if (i != null) { mobile = !"desktop".equals(i.getStringExtra("mode")); chat = i.getBooleanExtra("chat", false); }
        String def = WebSettings.getDefaultUserAgent(this);
        web.getSettings().setUserAgentString(mobile ? mobileUa(def) : desktopUa(def));
        Uri u = i == null ? null : i.getData();
        String url = u == null ? "" : u.toString();
        Matcher m = Pattern.compile("https://(?:www\\.|m\\.)?twitch\\.tv/([A-Za-z0-9_/?=&.-]*)").matcher(url);
        String path = m.matches() ? m.group(1) : "";
        login = path.startsWith("login");
        url = (mobile && !login ? "https://m.twitch.tv/" : "https://www.twitch.tv/") + path;
        Log.i("TWITCH WEB", login ? "Abro el inicio de sesión" : "Abro " + (path.isEmpty() ? "la portada" : path)
                + " (" + (mobile ? "celular" : "escritorio") + (chat ? ", con chat" : "") + ")");
        web.loadUrl(url);
    }

    /**
     * Sesión de Twitch traída de otro navegador (Twitch no deja iniciar sesión en un WebView: su control antibots
     * nunca termina). Solo llega por adb (esta actividad exige el permiso DUMP), en base64 para que no la toque el shell:
     *   --es session_b64 <base64 de: exportación JSON de Cookie-Editor | encabezado «a=b; c=d» | solo el auth-token>
     *   --ez clear_session true   → borra cookies y datos guardados (cerrar sesión)
     * Solo se aceptan cookies de twitch.tv. Nunca se registran los valores. El extra se borra del intent apenas se usa.
     */
    private void importSession(Intent i) {
        if (i == null) return;
        CookieManager cm = CookieManager.getInstance();
        if (i.getBooleanExtra("clear_session", false)) {
            i.removeExtra("clear_session");
            cm.removeAllCookies(null);
            android.webkit.WebStorage.getInstance().deleteAllData();
            cm.flush();
            Log.i("TWITCH WEB", "Sesión borrada");
        }
        String b64 = i.getStringExtra("session_b64");
        if (b64 == null) return;
        i.removeExtra("session_b64");
        try { importText(new String(android.util.Base64.decode(b64.trim(), android.util.Base64.DEFAULT), "UTF-8").trim()); }
        catch (Exception e) { Log.w("TWITCH WEB", "no pude leer la sesión (" + e.getClass().getSimpleName() + ")"); }
    }

    /** La sesión que dejó la Hija (de Mochi TV, cifrada): se descifra, se importa (o se borra la sesión) y se borra el archivo. */
    private void importPending() {
        java.io.File f = new java.io.File(getFilesDir(), PENDING);
        if (!f.isFile()) return;
        try {
            String plain = Vault.open(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            JSONObject o = new JSONObject(plain);
            if (o.optBoolean("clear")) {
                android.webkit.WebStorage.getInstance().deleteAllData();
                // el borrado termina después: recién ahí se anota que no hay sesión
                CookieManager.getInstance().removeAllCookies(ok -> {
                    CookieManager.getInstance().flush();
                    saveLogin();
                    Log.i("TWITCH WEB", "Sesión borrada (pedido de Mochi TV)");
                });
            } else {
                importText(o.optString("cookies").trim());
            }
        } catch (Exception e) {
            Log.w("TWITCH WEB", "no pude usar la sesión de Mochi TV (" + e.getClass().getSimpleName() + ")");
        } finally {
            if (!f.delete()) Log.w("TWITCH WEB", "no pude borrar la sesión pendiente");
        }
    }

    /** Importa cookies de twitch.tv: exportación JSON de Cookie-Editor, encabezado «a=b; c=d» o solo el auth-token. */
    private void importText(String t) {
        CookieManager cm = CookieManager.getInstance();
        int n = 0;
        try {
            if (t.startsWith("[")) {
                org.json.JSONArray a = new org.json.JSONArray(t);
                for (int k = 0; k < a.length(); k++) {
                    JSONObject c = a.getJSONObject(k);
                    String dom = c.optString("domain", ".twitch.tv");
                    if (!dom.replaceFirst("^\\.", "").matches("([a-z0-9-]+\\.)*twitch\\.tv")) continue;
                    StringBuilder sb = new StringBuilder(c.getString("name")).append('=').append(c.optString("value"))
                            .append("; Domain=").append(dom).append("; Path=").append(c.optString("path", "/"));
                    if (c.optBoolean("secure", true)) sb.append("; Secure");
                    if (c.optBoolean("httpOnly")) sb.append("; HttpOnly");
                    double exp = c.optDouble("expirationDate", 0);
                    long maxAge = exp > 0 ? (long) exp - System.currentTimeMillis() / 1000 : 365L * 86400;
                    if (maxAge <= 0) continue;
                    sb.append("; Max-Age=").append(maxAge);
                    String ss = c.optString("sameSite", "");
                    if (ss.equalsIgnoreCase("no_restriction") || ss.equalsIgnoreCase("none")) sb.append("; SameSite=None");
                    else if (ss.equalsIgnoreCase("lax")) sb.append("; SameSite=Lax");
                    else if (ss.equalsIgnoreCase("strict")) sb.append("; SameSite=Strict");
                    cm.setCookie("https://" + dom.replaceFirst("^\\.", "") + "/", sb.toString());
                    n++;
                }
            } else if (t.matches("[a-z0-9]{20,64}")) {
                cm.setCookie("https://www.twitch.tv/", "auth-token=" + t + "; Domain=.twitch.tv; Path=/; Secure; Max-Age=31536000; SameSite=Lax");
                n = 1;
            } else if (t.contains("=")) {
                for (String kv : t.split(";")) {
                    kv = kv.trim();
                    if (!kv.matches("[A-Za-z0-9_.-]+=.*")) continue;
                    cm.setCookie("https://www.twitch.tv/", kv + "; Domain=.twitch.tv; Path=/; Secure; Max-Age=31536000; SameSite=Lax");
                    n++;
                }
            }
            cm.flush();
        } catch (Exception e) { Log.w("TWITCH WEB", "no pude leer la sesión (" + e.getClass().getSimpleName() + ")"); return; }
        Log.i("TWITCH WEB", "Sesión importada: " + n + " cookies de twitch.tv" + (loggedIn() ? ", con auth-token" : ", SIN auth-token"));
    }

    /** El mismo Chrome que trae el WebView, pero como computadora (sin «wv» ni «Android»). */
    static String desktopUa(String def) {
        Matcher m = CHROME.matcher(def == null ? "" : def);
        String v = m.find() ? m.group(1).replaceAll("^(\\d+)\\..*", "$1.0.0.0") : "130.0.0.0";
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + v + " Safari/537.36";
    }

    /** Chrome de Android (sin «wv»): Twitch sirve m.twitch.tv. */
    static String mobileUa(String def) {
        Matcher m = CHROME.matcher(def == null ? "" : def);
        String v = m.find() ? m.group(1).replaceAll("^(\\d+)\\..*", "$1.0.0.0") : "130.0.0.0";
        return "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + v + " Mobile Safari/537.36";
    }

    private static boolean loggedIn() {
        String c = CookieManager.getInstance().getCookie("https://www.twitch.tv");
        return c != null && c.matches("(?s).*(^|; )auth-token=[^;]+.*");
    }

    /** Guarda solo si hay sesión y el nombre de usuario (cookie «login»); nunca el token. */
    private void saveLogin() {
        try {
            String c = CookieManager.getInstance().getCookie("https://www.twitch.tv");
            String user = "";
            if (c != null) { Matcher m = Pattern.compile("(?:^|; )login=([A-Za-z0-9_]{1,25})").matcher(c); if (m.find()) user = m.group(1); }
            JSONObject o = new JSONObject().put("logged", loggedIn()).put("login", user).put("at", System.currentTimeMillis() / 1000);
            File tmp = new File(getFilesDir(), FILE + ".tmp");
            try (FileOutputStream f = new FileOutputStream(tmp)) { f.write(o.toString().getBytes("UTF-8")); }
            tmp.renameTo(new File(getFilesDir(), FILE));
        } catch (Exception e) { Log.w("TWITCH WEB", "no pude guardar la sesión: " + e.getMessage()); }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK && login && web.canGoBack()) { web.goBack(); return true; }
        return super.onKeyDown(code, e);
    }

    /** Fuera de pantalla no sigue sonando ni ocupando memoria: se cierra. */
    @Override
    protected void onStop() {
        super.onStop();
        if (!isFinishing()) finish();
    }

    @Override
    protected void onDestroy() {
        try { CookieManager.getInstance().flush(); } catch (Exception ignored) { }
        if (web != null) { web.stopLoading(); web.loadUrl("about:blank"); web.destroy(); web = null; }
        super.onDestroy();
        // proceso propio: se termina para devolver toda la memoria del navegador
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
