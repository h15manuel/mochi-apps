package com.casita.player;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;
import android.util.Rational;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * Abre un embed público de BingeAPI en un WebView a pantalla completa, manejable con el control.
 *
 * Qué hace y qué NO hace:
 * - Carga solo el URL de embed que arma {@link BingeApi} (dominio fijo bingeapi.st). Si llega otro, no abre nada.
 * - No lee, intercepta, copia ni guarda las direcciones de video (m3u8, MP4, DASH, segmentos) ni claves: el sitio
 *   reproduce como en un navegador. No hay shouldInterceptRequest, ni puente JavaScript, ni proxy.
 * - Una navegación de la página completa a otro dominio (redirecciones de publicidad, intent://) se bloquea, y las
 *   ventanas emergentes no se abren. Los iframes del propio embed cargan normalmente.
 *
 * Control: la cruceta mueve un puntero y OK hace clic donde está. Play/Pausa manda Espacio al reproductor de la
 * página; ⏩/⏪ mandan → / ←. MENÚ alterna entre puntero y flechas directas. Atrás sale de pantalla completa y,
 * después, vuelve al catálogo. Al apretar INICIO con un video puesto, sigue en imagen en imagen (PiP).
 *
 * Corre en su propio proceso (:web) para que el WebView no le quite memoria al reproductor.
 */
public final class EmbedActivity extends Activity {
    static final String TAG = "MochiEmbed";
    /** Contenido mixto HTTP en una página HTTPS: apagado. Encenderlo solo si el sitio lo necesita de verdad. */
    static final boolean ALLOW_MIXED_CONTENT = false;

    static void start(Context c, String url, String title) {
        Intent i = new Intent(c, EmbedActivity.class).putExtra("url", url).putExtra("title", title);
        c.startActivity(i);
    }

    final Handler h = new Handler(Looper.getMainLooper());
    FrameLayout root, fullHolder;
    WebView web;
    View customView;
    WebChromeClient.CustomViewCallback customCb;
    Pointer pointer;
    LinearLayout loadingBox, errorBox;
    TextView loadingText, errorText, hint, titleChip;
    String url, title;
    float cx, cy;
    boolean pointerMode = true, pageLoaded;
    long lastMove;

    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        url = getIntent().getStringExtra("url");
        title = getIntent().getStringExtra("title");
        if (url == null || !BingeApi.isOwn(Uri.parse(url))) { Log.w(TAG, "URL no permitido"); finish(); return; }
        buildUi();
        immersive();
        web.loadUrl(url);
    }

    // ---------------------------------------------------------------- interfaz

    TextView label(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color);
        return t;
    }

    TextView button(String s, Runnable r) {
        final TextView t = label(s, 15, PlayerActivity.TEXT);
        t.setPadding(dp(22), dp(12), dp(22), dp(12));
        final GradientDrawable bg = new GradientDrawable();
        bg.setColor(PlayerActivity.CARD); bg.setCornerRadius(dp(22));
        t.setBackground(bg);
        t.setFocusable(true); t.setClickable(true);
        t.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? PlayerActivity.FOCUS : PlayerActivity.CARD);
            t.setTextColor(has ? PlayerActivity.CRUST : PlayerActivity.TEXT);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(200).start();
        });
        t.setOnClickListener(v -> r.run());
        return t;
    }

    void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);       // autoplay
        s.setMixedContentMode(ALLOW_MIXED_CONTENT ? WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE : WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(true);                  // con onCreateWindow = false, las emergentes no se abren
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(true);
        // El de Android de siempre, sin la marca «wv» de WebView (algunos reproductores no cargan con ella).
        s.setUserAgentString(WebSettings.getDefaultUserAgent(this).replace("; wv)", ")"));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        fullHolder = new FrameLayout(this);
        fullHolder.setBackgroundColor(Color.BLACK);
        fullHolder.setVisibility(View.GONE);
        root.addView(fullHolder, new FrameLayout.LayoutParams(-1, -1));

        // cargando
        loadingBox = new LinearLayout(this);
        loadingBox.setGravity(Gravity.CENTER_VERTICAL);
        loadingBox.setPadding(dp(18), dp(10), dp(22), dp(10));
        GradientDrawable lb = new GradientDrawable(); lb.setColor(0xE627262B); lb.setCornerRadius(dp(24));
        loadingBox.setBackground(lb);
        ProgressBar pb = new ProgressBar(this);
        loadingBox.addView(pb, new LinearLayout.LayoutParams(dp(26), dp(26)));
        loadingText = label("Cargando…", 14, PlayerActivity.TEXT);
        loadingText.setPadding(dp(12), 0, 0, 0);
        loadingBox.addView(loadingText);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        llp.setMargins(0, dp(22), dp(28), 0);
        root.addView(loadingBox, llp);

        titleChip = label(title == null ? "" : title, 14, PlayerActivity.TEXT);
        titleChip.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable tb = new GradientDrawable(); tb.setColor(0xCC1B1A1E); tb.setCornerRadius(dp(20));
        titleChip.setBackground(tb);
        titleChip.setSingleLine(true);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tlp.setMargins(dp(28), dp(22), 0, 0);
        root.addView(titleChip, tlp);

        // error
        errorBox = new LinearLayout(this);
        errorBox.setOrientation(LinearLayout.VERTICAL);
        errorBox.setGravity(Gravity.CENTER_HORIZONTAL);
        errorBox.setPadding(dp(28), dp(24), dp(28), dp(22));
        GradientDrawable eb = new GradientDrawable(); eb.setColor(0xF227262B); eb.setCornerRadius(dp(28)); eb.setStroke(dp(1), PlayerActivity.OUTLINE);
        errorBox.setBackground(eb);
        TextView et = label("No se pudo abrir", 20, PlayerActivity.TEXT);
        errorBox.addView(et);
        errorText = label("", 14, PlayerActivity.SUB);
        errorText.setGravity(Gravity.CENTER);
        errorText.setPadding(0, dp(8), 0, dp(16));
        errorText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        errorBox.addView(errorText);
        LinearLayout er = new LinearLayout(this);
        er.addView(button("Reintentar", () -> { errorBox.setVisibility(View.GONE); web.loadUrl(url); }));
        TextView back = button("Volver", this::finish);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2); bp.leftMargin = dp(12);
        er.addView(back, bp);
        errorBox.addView(er);
        errorBox.setVisibility(View.GONE);
        root.addView(errorBox, new FrameLayout.LayoutParams(dp(560), -2, Gravity.CENTER));

        // ayuda breve y puntero
        hint = label("Cruceta: mover · OK: clic · ▶❚❚: pausa · MENÚ: flechas directas · Atrás: volver", 12, PlayerActivity.SUB);
        hint.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable hb = new GradientDrawable(); hb.setColor(0xCC1B1A1E); hb.setCornerRadius(dp(18));
        hint.setBackground(hb);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hlp.bottomMargin = dp(20);
        root.addView(hint, hlp);
        h.postDelayed(() -> hint.animate().alpha(0f).setDuration(600).start(), 7000);

        pointer = new Pointer(this);
        root.addView(pointer, new FrameLayout.LayoutParams(dp(26), dp(26)));
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (cx == 0 && cy == 0) { cx = (r - l) / 2f; cy = (bt - t) / 2f; placePointer(); }
        });
        setContentView(root);
    }

    void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    void showError(String msg) {
        loadingBox.setVisibility(View.GONE);
        errorText.setText(msg);
        errorBox.setVisibility(View.VISIBLE);
        errorBox.bringToFront();
        ((ViewGroup) errorBox.getChildAt(2)).getChildAt(0).requestFocus();
    }

    // ---------------------------------------------------------------- navegador

    final class Client extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            return Build.VERSION.SDK_INT >= 24 && !r.isForMainFrame() ? false : block(r.getUrl());
        }
        @SuppressWarnings("deprecation")
        @Override public boolean shouldOverrideUrlLoading(WebView v, String u) { return block(Uri.parse(u)); }

        /** La página completa solo puede quedarse en BingeAPI: lo demás (publicidad, intent://, otras apps) no se abre. */
        boolean block(Uri u) {
            if (BingeApi.isOwn(u)) return false;
            Log.i(TAG, "Navegación bloqueada a " + u.getScheme() + "://" + u.getHost());
            if (!pageLoaded && customView == null) showError("El embed quiso llevarte a otro sitio (" + u.getHost() + ").\nNo lo abro: solo se carga " + BingeApi.HOST + ".");
            else flash("Bloqueé un enlace fuera de BingeAPI");
            return true;
        }

        @Override public void onPageStarted(WebView v, String u, Bitmap f) {
            pageLoaded = false;
            loadingText.setText("Cargando…");
            loadingBox.setVisibility(View.VISIBLE);
        }
        @Override public void onPageFinished(WebView v, String u) {
            pageLoaded = true;
            loadingBox.setVisibility(View.GONE);
            h.postDelayed(() -> titleChip.animate().alpha(0f).setDuration(600).start(), 4000);
        }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (Build.VERSION.SDK_INT >= 23 && r.isForMainFrame()) showError("Sin conexión o el sitio no respondió.\n(" + e.getDescription() + ")");
        }
        @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse res) {
            if (r.isForMainFrame()) showError(res.getStatusCode() == 404 ? "BingeAPI no tiene ese título o episodio." : "El sitio respondió con error " + res.getStatusCode() + ".");
        }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            // el motor de la página se cerró (memoria): se sale sin arrastrar al resto
            Log.w(TAG, "WebView cerrado por el sistema");
            root.removeView(web);
            web.destroy();
            web = null;
            finish();
            return true;
        }
    }

    final class Chrome extends WebChromeClient {
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean user, Message m) { flash("Bloqueé una ventana emergente"); return false; }
        @Override public void onProgressChanged(WebView v, int p) { if (!pageLoaded) loadingText.setText("Cargando… " + p + "%"); }
        @Override public void onShowCustomView(View v, CustomViewCallback cb) {
            if (customView != null) { cb.onCustomViewHidden(); return; }
            customView = v; customCb = cb;
            fullHolder.addView(v, new FrameLayout.LayoutParams(-1, -1));
            fullHolder.setVisibility(View.VISIBLE);
            fullHolder.bringToFront();
            pointer.bringToFront();
            immersive();
        }
        @Override public void onHideCustomView() { exitFullscreen(false); }
        /** Solo se permite el contenido protegido (DRM) que el reproductor del sitio pida; cámara y micrófono no. */
        @Override public void onPermissionRequest(PermissionRequest r) {
            for (String res : r.getResources()) if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res)) { r.grant(new String[] { res }); return; }
            r.deny();
        }
        /** Sin el ícono gris de «play» del WebView antes de que empiece el video. */
        @Override public Bitmap getDefaultVideoPoster() { return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); }
    }

    void exitFullscreen(boolean tellPage) {
        if (customView == null) return;
        fullHolder.removeView(customView);
        fullHolder.setVisibility(View.GONE);
        customView = null;
        if (tellPage && customCb != null) customCb.onCustomViewHidden();
        customCb = null;
        immersive();
    }

    Runnable hideFlash;
    void flash(String s) {
        hint.setText(s); hint.setAlpha(1f);
        if (hideFlash != null) h.removeCallbacks(hideFlash);
        hideFlash = () -> hint.animate().alpha(0f).setDuration(500).start();
        h.postDelayed(hideFlash, 2500);
    }

    // ---------------------------------------------------------------- control remoto

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (k == KeyEvent.KEYCODE_BACK) {
            if (!down) { if (customView != null) exitFullscreen(true); else finish(); }
            return true;
        }
        if (web == null || errorBox.getVisibility() == View.VISIBLE) return super.dispatchKeyEvent(e);
        View target = customView != null ? customView : web;
        switch (k) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE: case KeyEvent.KEYCODE_HEADSETHOOK:
                if (down && e.getRepeatCount() == 0) sendKey(target, KeyEvent.KEYCODE_SPACE);
                return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: case KeyEvent.KEYCODE_MEDIA_NEXT:
                if (down) sendKey(target, KeyEvent.KEYCODE_DPAD_RIGHT);
                return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND: case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                if (down) sendKey(target, KeyEvent.KEYCODE_DPAD_LEFT);
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (down && e.getRepeatCount() == 0) {
                    pointerMode = !pointerMode;
                    pointer.setVisibility(pointerMode ? View.VISIBLE : View.GONE);
                    flash(pointerMode ? "Puntero activado: la cruceta lo mueve" : "Flechas directas: la cruceta va al reproductor");
                }
                return true;
            default: break;
        }
        if (!pointerMode) return super.dispatchKeyEvent(e);
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (ok) { if (down && e.getRepeatCount() == 0) tap(target); return true; }
        int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (dx != 0 || dy != 0) { if (down) move(dx, dy, e.getRepeatCount()); return true; }
        return super.dispatchKeyEvent(e);
    }

    void move(int dx, int dy, int repeat) {
        float step = dp(repeat < 3 ? 14 : repeat < 10 ? 28 : 48);
        int w = root.getWidth(), hgt = root.getHeight(), edge = dp(8);
        float nx = cx + dx * step, ny = cy + dy * step;
        // en el borde de arriba o abajo, desplaza la página en vez del puntero
        if (customView == null && web != null) {
            if (ny < edge && web.canScrollVertically(-1)) { web.scrollBy(0, -Math.round(step * 2)); ny = edge; }
            else if (ny > hgt - edge && web.canScrollVertically(1)) { web.scrollBy(0, Math.round(step * 2)); ny = hgt - edge; }
        }
        cx = Math.max(0, Math.min(w - 1, nx));
        cy = Math.max(0, Math.min(hgt - 1, ny));
        placePointer();
    }

    void placePointer() {
        pointer.setTranslationX(cx - pointer.getWidth() / 2f);
        pointer.setTranslationY(cy - pointer.getHeight() / 2f);
        pointer.setAlpha(1f);
        lastMove = SystemClock.uptimeMillis();
        h.removeCallbacks(dimPointer);
        h.postDelayed(dimPointer, 3000);
    }

    final Runnable dimPointer = () -> pointer.animate().alpha(0.35f).setDuration(400).start();

    /** Un toque de pantalla donde está el puntero (como tocar con el dedo). */
    void tap(View target) {
        int[] o = new int[2], r = new int[2];
        target.getLocationOnScreen(o); root.getLocationOnScreen(r);
        float x = cx + r[0] - o[0], y = cy + r[1] - o[1];
        long t = SystemClock.uptimeMillis();
        MotionEvent d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent u = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        d.setSource(InputDevice.SOURCE_TOUCHSCREEN); u.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        target.dispatchTouchEvent(d); target.dispatchTouchEvent(u);
        d.recycle(); u.recycle();
        pointer.animate().scaleX(0.7f).scaleY(0.7f).setDuration(80).withEndAction(() -> pointer.animate().scaleX(1f).scaleY(1f).setDuration(120).start()).start();
        placePointer();
    }

    void sendKey(View target, int code) {
        long t = SystemClock.uptimeMillis();
        target.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        target.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
    }

    /** Puntero: círculo claro con borde, visible sobre cualquier fondo. */
    static final class Pointer extends View {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        Pointer(Context c) {
            super(c);
            fill.setColor(0xE6ECE6F0);
            ring.setColor(0xFF1D1B20); ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(c.getResources().getDisplayMetrics().density * 2.5f);
        }
        @Override protected void onDraw(Canvas c) {
            float r = Math.min(getWidth(), getHeight()) / 2f - ring.getStrokeWidth();
            c.drawCircle(getWidth() / 2f, getHeight() / 2f, r, fill);
            c.drawCircle(getWidth() / 2f, getHeight() / 2f, r, ring);
        }
    }

    // ---------------------------------------------------------------- imagen en imagen y ciclo de vida

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= 26 && pageLoaded && getPackageManager().hasSystemFeature("android.software.picture_in_picture")) {
            try { enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new Rational(16, 9)).build()); }
            catch (Exception e) { Log.w(TAG, "PiP no disponible: " + e.getClass().getSimpleName()); }
        }
    }

    @Override public void onPictureInPictureModeChanged(boolean pip, Configuration c) {
        super.onPictureInPictureModeChanged(pip, c);
        int v = pip ? View.GONE : View.VISIBLE;
        pointer.setVisibility(pip || !pointerMode ? View.GONE : View.VISIBLE);
        hint.setVisibility(v); titleChip.setVisibility(v);
        if (pip) loadingBox.setVisibility(View.GONE);
    }

    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); immersive(); }

    @Override protected void onPause() {
        super.onPause();
        boolean pip = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        if (web != null && !pip) web.onPause();
    }

    @Override protected void onStop() {
        super.onStop();
        // cerrado el PiP o la app en segundo plano: no queda sonando escondido
        if (!isFinishing()) finish();
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (web != null) {
            root.removeView(web);
            web.stopLoading();
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
