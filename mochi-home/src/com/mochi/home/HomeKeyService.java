package com.mochi.home;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.view.View;
import android.view.WindowManager;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/** Long-press HOME opens the side panel (toggle); short press goes Home as usual. */
public class HomeKeyService extends AccessibilityService {
    static HomeKeyService instance;
    private final Handler h = new Handler();
    private String lastPkg;
    private boolean down, fired;
    /** Cuándo se apretó Home (para medir cuánto tarda en aparecer el panel). */
    static long pressedAt;
    /** Cuánto hay que mantener Home para abrir el panel (antes 550 ms). */
    static final int HOLD_MS = 380;

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            fired = true;
            if (PanelActivity.current != null) { PanelActivity.current.close(); return; }
            try {
                Intent i = new Intent(HomeKeyService.this, PanelActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) { }
        }
    };

    private VolumeOsd osd;

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int kc = e.getKeyCode();
        if (kc == KeyEvent.KEYCODE_VOLUME_UP || kc == KeyEvent.KEYCODE_VOLUME_DOWN || kc == KeyEvent.KEYCODE_VOLUME_MUTE) {
            if (!getSharedPreferences("osd", MODE_PRIVATE).getBoolean("enabled", true)) return false;
            // On this TV the system already changed the volume before the key reaches us,
            // so only display it (adjusting here too made each press move 3 steps).
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (osd == null) osd = new VolumeOsd(this);
                osd.show();                                   // appear immediately (covers TCL's bar)
                h.postDelayed(new Runnable() {                // then refresh once the new level has settled
                    public void run() {
                        osd.show();
                        sendBroadcast(new Intent("com.mochi.home.VOLUME").setPackage(getPackageName()));
                    }
                }, 120);
            }
            return false;
        }
        if (kc != KeyEvent.KEYCODE_HOME) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0 && !down) {
                down = true;
                fired = false;
                pressedAt = android.os.SystemClock.uptimeMillis();
                h.postDelayed(longPress, HOLD_MS);
            }
        } else if (e.getAction() == KeyEvent.ACTION_UP) {
            h.removeCallbacks(longPress);
            if (down && !fired) {
                if (PanelActivity.current != null) PanelActivity.current.finishNow();
                performGlobalAction(GLOBAL_ACTION_HOME);
            }
            down = false;
        }
        return true;
    }

    // ---- screen time
    private String curPkg;
    private long curStart;
    private boolean screenOn = true;

    private final BroadcastReceiver screenRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                flush();
                screenOn = false;
            } else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                screenOn = true;
                curStart = System.currentTimeMillis();
            }
        }
    };

    private final Runnable periodic = new Runnable() {
        @Override public void run() {
            flush();
            checkLimit();
            h.postDelayed(this, 60_000);
        }
    };

    /** Credit the time spent in the current app up to now. */
    void flush() {
        long now = System.currentTimeMillis();
        if (screenOn && curPkg != null && curStart > 0) ScreenTime.add(this, curPkg, now - curStart);
        curStart = now;
    }

    void checkLimit() {
        int lim = ScreenTime.limitHours(this);
        if (lim <= 0 || !screenOn) return;
        if (ScreenTime.prefs(this).getBoolean("warned", false)) return;
        if (ScreenTime.total(this) >= lim * 3600_000L) {
            ScreenTime.prefs(this).edit().putBoolean("warned", true).apply();
            startActivity(new Intent(this, AlertActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("emoji", "📺").putExtra("title", "Llevas " + lim + " h frente a la tele hoy")
                    .putExtra("sound", false));
        }
    }

    /** Recuadro con el avance de Claude Code (lo maneja adb; ver ClaudeOsd). */
    private ClaudeOsd claude;

    // ---- night filter overlay
    private View night;
    static final int[] NIGHT_ALPHA = {0, 0x48, 0x70, 0x98};

    void applyNight() {
        int level = getSharedPreferences("night", MODE_PRIVATE).getInt("level", 0);
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (level <= 0) {
            if (night != null) {
                final View v = night;
                night = null;
                v.animate().alpha(0f).setDuration(400).withEndAction(new Runnable() {
                    public void run() { try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(v); } catch (Exception ignored) { } }
                }).start();
            }
            return;
        }
        int color = (NIGHT_ALPHA[Math.min(level, 3)] << 24) | 0x2A1400;
        if (night == null) {
            night = new View(this);
            night.setBackgroundColor(color);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    2032 /* TYPE_ACCESSIBILITY_OVERLAY */,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            try {
                night.setAlpha(0f);
                wm.addView(night, lp);
                night.animate().alpha(1f).setDuration(500).start();
            } catch (Exception e) {
                night = null;
            }
        } else {
            night.setBackgroundColor(color);
        }
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenRx, f);
        h.postDelayed(periodic, 60_000);
        applyNight();
        Weather.schedule(this);
        if (getSharedPreferences("osd", MODE_PRIVATE).getBoolean("enabled", true)) {
            osd = new VolumeOsd(this);
            osd.prepare();
        }
        AiriView.warmUp(this); // Airi lista de antemano: aparece apenas se abre el panel
        claude = new ClaudeOsd(this);
        claude.register();
    }

    @Override public void onDestroy() {
        if (osd != null && osd.attached) try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(osd.root); } catch (Exception ignored) { }
        flush();
        if (claude != null) claude.unregister();
        try { unregisterReceiver(screenRx); } catch (Exception ignored) { }
        h.removeCallbacks(periodic);
        if (instance == this) instance = null;
        super.onDestroy();
    }

    /** Put the TV to sleep (used by the "Apagar en…" timer). */
    boolean sleepNow() {
        return performGlobalAction(8 /* GLOBAL_ACTION_LOCK_SCREEN, API 28 */);
    }

    /** Remember the apps the user opens, for the "Recientes" row. */
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pc = event.getPackageName();
        if (pc == null) return;
        String pkg = pc.toString();
        if (pkg.equals(lastPkg) || pkg.equals(getPackageName())) return;
        lastPkg = pkg;
        boolean app = getPackageManager().getLeanbackLaunchIntentForPackage(pkg) != null
                && !pkg.equals("com.klevico.monet");
        boolean overlay = pkg.startsWith("com.tcl.settings") || pkg.equals("android") || pkg.equals("com.android.systemui");
        if (overlay) return; // panels/dialogs on top: keep counting the app below
        flush();
        curPkg = app ? pkg : null;
        if (app) Recents.push(this, pkg);
    }

    @Override public void onInterrupt() {
        h.removeCallbacks(longPress);
        down = false;
    }
}
