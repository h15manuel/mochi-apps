package com.casita.ebook;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Launcher: una sola actividad con cuatro páginas (Inicio · Archivos · Apps · Ajustes) que se cambian
 * sin transición. El visor es otra actividad. Nada pesado en onCreate.
 */
public class HomeActivity extends Activity {
    static final int TAB_HOME = 0, TAB_FILES = 1, TAB_APPS = 2, TAB_SETTINGS = 3;
    private static final String[] TAB_NAMES = {"Inicio", "Archivos", "Apps", "Ajustes"};
    private static final String[] TAB_ICONS = {"home", "folder", "apps", "tune"};

    Store store;
    final Handler ui = new Handler(Looper.getMainLooper());
    private FrameLayout content;
    private final View[] pages = new View[4];
    private final LinearLayout[] tabViews = new LinearLayout[4];
    private int tab = -1;
    private boolean resumed;

    // Barra superior
    private TextView clock, ampm, date, pageTitle, smallClock, batteryText;
    private LinearLayout bigHead, smallHead;
    private Icon batteryIcon;
    private ImageView wifi;
    private int lastBattery = -2;
    private boolean lastCharging;

    InicioPage inicio;
    FilesPage files;
    AppsPage apps;
    SettingsPage settings;

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateClock(); }
    };
    private final BroadcastReceiver battery = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateBattery(i); }
    };
    private ConnectivityManager.NetworkCallback net;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        store = Store.get(this);
        setContentView(build());
        inicio = new InicioPage(this);
        pages[TAB_HOME] = inicio;
        showTab(TAB_HOME);
        Thumbs.trim(this);
    }

    private View build() {
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.PAPER);
        root.setPadding(Ui.dp(22), Ui.dp(12), Ui.dp(22), 0);

        // ----- Barra superior -----
        LinearLayout head = Ui.row(this);
        head.setGravity(Gravity.TOP);
        FrameLayout left = new FrameLayout(this);

        bigHead = Ui.col(this);
        LinearLayout clockRow = Ui.row(this);
        clockRow.setGravity(Gravity.BOTTOM);
        clock = Ui.text(this, "", 58, Ui.REG, Ui.INK);
        ampm = Ui.text(this, "", 20, Ui.MED, Ui.INK);
        ampm.setPadding(Ui.dp(8), 0, 0, Ui.dp(8));
        clockRow.addView(clock);
        clockRow.addView(ampm);
        bigHead.addView(clockRow);
        date = Ui.line(this, "", 19, Ui.MED, Ui.GRAY);
        date.setPadding(Ui.dp(2), Ui.dp(6), 0, 0);
        bigHead.addView(date);
        left.addView(bigHead);

        smallHead = Ui.col(this);
        pageTitle = Ui.line(this, "", 36, Ui.BOLD, Ui.INK);
        smallHead.addView(pageTitle);
        smallClock = Ui.line(this, "", 16, Ui.REG, Ui.GRAY);
        smallClock.setPadding(Ui.dp(2), Ui.dp(6), 0, 0);
        smallHead.addView(smallClock);
        left.addView(smallHead);
        head.addView(left, Ui.lp(0, -2, 1));

        LinearLayout status = Ui.row(this);
        status.setPadding(0, Ui.dp(8), 0, 0);
        wifi = Ui.icon(this, "wifi", 26);
        status.addView(wifi);
        status.addView(Ui.space(this, Ui.dp(16), 1));
        batteryIcon = new Icon("battery");
        ImageView bi = new ImageView(this);
        bi.setImageDrawable(batteryIcon);
        status.addView(bi, Ui.lp(Ui.dp(32), Ui.dp(32)));
        batteryText = Ui.line(this, "", 18, Ui.MED, Ui.INK);
        batteryText.setPadding(Ui.dp(6), 0, 0, 0);
        status.addView(batteryText);
        head.addView(status);
        root.addView(head, Ui.lp(-1, -2));
        root.addView(Ui.space(this, 1, Ui.dp(14)));

        // ----- Contenido -----
        content = new FrameLayout(this);
        root.addView(content, Ui.lp(-1, 0, 1));

        // ----- Barra inferior fija -----
        root.addView(Ui.space(this, 1, Ui.dp(10)));
        LinearLayout bar = Ui.row(this);
        bar.setPadding(0, Ui.dp(6), 0, Ui.dp(8));
        for (int i = 0; i < 4; i++) {
            final int t = i;
            LinearLayout tv = Ui.col(this);
            tv.setGravity(Gravity.CENTER);
            tv.setMinimumHeight(Ui.dp(64));
            tv.setBackground(Ui.roundPress(14));
            ImageView ic = new ImageView(this);
            ic.setImageDrawable(new Icon(TAB_ICONS[i]));
            ic.setPadding(Ui.dp(14), Ui.dp(4), Ui.dp(14), Ui.dp(4));
            tv.addView(ic, Ui.lp(Ui.dp(60), Ui.dp(34)));
            TextView l = Ui.line(this, TAB_NAMES[i], 15, Ui.MED, Ui.INK);
            l.setPadding(0, Ui.dp(4), 0, 0);
            tv.addView(l);
            tv.setOnClickListener(v -> showTab(t));
            tabViews[i] = tv;
            bar.addView(tv, Ui.lp(0, -2, 1));
        }
        root.addView(Ui.divider(this, Ui.INK, 2));
        root.addView(bar, Ui.lp(-1, -2));
        return root;
    }

    void showTab(int t) {
        if (pages[t] == null) {
            if (t == TAB_FILES) pages[t] = files = new FilesPage(this);
            else if (t == TAB_APPS) pages[t] = apps = new AppsPage(this);
            else if (t == TAB_SETTINGS) pages[t] = settings = new SettingsPage(this);
        }
        if (t != tab) {
            content.removeAllViews();
            content.addView(pages[t], new FrameLayout.LayoutParams(-1, -1));
            tab = t;
        }
        for (int i = 0; i < 4; i++) {
            LinearLayout tv = tabViews[i];
            boolean on = i == t;
            ImageView ic = (ImageView) tv.getChildAt(0);
            ic.setBackground(on ? Ui.box(Ui.INK, Ui.INK, 17, 0) : null);
            ((Icon) ic.getDrawable()).setColor(on ? Ui.PAPER : Ui.INK);
            ((TextView) tv.getChildAt(1)).setTypeface(on ? Ui.BOLD : Ui.MED);
        }
        bigHead.setVisibility(t == TAB_HOME ? View.VISIBLE : View.GONE);
        smallHead.setVisibility(t == TAB_HOME ? View.GONE : View.VISIBLE);
        pageTitle.setText(TAB_NAMES[t]);
        updateClock();
        if (!resumed) return; // onResume refresca
        if (t == TAB_HOME) inicio.refresh();
        else if (t == TAB_FILES) files.onShow();
        else if (t == TAB_APPS) apps.onShow();
        else settings.onShow();
    }

    int tab() { return tab; }

    // ---------- Ciclo de vida ----------

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(tick, f);
        Intent bat = registerReceiver(battery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bat != null) updateBattery(bat);
        updateClock();
        watchNetwork(true);
        if (tab == TAB_HOME) inicio.refresh();
        else if (tab == TAB_FILES) files.onShow();
        else if (tab == TAB_APPS) apps.onShow();
        else if (tab == TAB_SETTINGS) settings.onShow();
        inicio.startMusic();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        try { unregisterReceiver(tick); } catch (Exception ignored) { }
        try { unregisterReceiver(battery); } catch (Exception ignored) { }
        watchNetwork(false);
        inicio.stopMusic();
    }

    boolean isResumedNow() { return resumed; }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        // Tocar Inicio estando en el launcher vuelve a la página de inicio.
        if (Intent.ACTION_MAIN.equals(i.getAction())) {
            if (files != null) files.cancelSearch();
            showTab(TAB_HOME);
        }
    }

    @Override
    public void onBackPressed() {
        if (tab == TAB_FILES && files.back()) return;
        if (tab != TAB_HOME) showTab(TAB_HOME);
        // En Inicio, atrás no hace nada.
    }

    // ---------- Barra superior ----------

    void updateClock() {
        Date now = new Date();
        boolean h24 = store.h24();
        String hm = new SimpleDateFormat(h24 ? "H:mm" : "h:mm", Fs.ES).format(now);
        String ap = h24 ? "" : new SimpleDateFormat("a", Fs.ES).format(now).replace(".", "").replace(" ", "").toLowerCase(Fs.ES);
        String d = Fs.cap(new SimpleDateFormat("EEEE d 'de' MMMM", Fs.ES).format(now));
        clock.setText(hm);
        ampm.setText(ap.isEmpty() ? "" : (ap.startsWith("a") ? "a. m." : "p. m."));
        date.setText(d);
        smallClock.setText(hm + (ap.isEmpty() ? "" : (ap.startsWith("a") ? " a. m." : " p. m.")) + " · " + d);
    }

    private void updateBattery(Intent i) {
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        int pct = level < 0 ? -1 : Math.round(level * 100f / Math.max(1, scale));
        if (pct == lastBattery && charging == lastCharging) return;
        lastBattery = pct;
        lastCharging = charging;
        batteryIcon.level = pct;
        batteryIcon.charging = charging;
        batteryIcon.invalidateSelf();
        batteryText.setText(pct < 0 ? "" : pct + " %");
    }

    private void watchNetwork(boolean on) {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return;
        if (!on) {
            if (net != null) try { cm.unregisterNetworkCallback(net); } catch (Exception ignored) { }
            net = null;
            return;
        }
        updateWifi(cm);
        net = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) { ui.post(() -> updateWifi(cm)); }
            @Override public void onLost(Network n) { ui.post(() -> updateWifi(cm)); }
        };
        try { cm.registerDefaultNetworkCallback(net); } catch (Exception e) { net = null; }
    }

    private Boolean lastWifi;

    private void updateWifi(ConnectivityManager cm) {
        boolean ok = false;
        try {
            Network n = cm.getActiveNetwork();
            NetworkCapabilities c = n == null ? null : cm.getNetworkCapabilities(n);
            ok = c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception ignored) { }
        if (lastWifi != null && lastWifi == ok) return;
        lastWifi = ok;
        wifi.setImageDrawable(new Icon(ok ? "wifi" : "wifioff").color(ok ? Ui.INK : Ui.SOFT));
    }

    // ---------- Acciones compartidas ----------

    void launch(Intent i) {
        try {
            startActivity(i, ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle());
            Ui.noAnim(this);
        } catch (Exception e) {
            Ui.info(this, "No se pudo abrir", "Android no encontró una app para esto.");
        }
    }

    void launchApp(ComponentName cn) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        launch(i);
    }

    void openFile(File f) {
        if (f.isDirectory()) {
            showTab(TAB_FILES);
            files.go(f);
            return;
        }
        if (!f.isFile()) {
            Ui.info(this, "No está el archivo", f.getAbsolutePath());
            return;
        }
        if (Fs.readable(f)) {
            Intent i = new Intent(this, ReaderActivity.class).putExtra(ReaderActivity.EXTRA_PATH, f.getAbsolutePath());
            startActivity(i);
            Ui.noAnim(this);
        } else {
            openWith(f);
        }
    }

    void openWith(File f) {
        Intent v = new Intent(Intent.ACTION_VIEW);
        v.setDataAndType(FilesProvider.uri(f), Fs.mime(f));
        v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        Intent c = Intent.createChooser(v, "Abrir con…");
        c.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        launch(c);
    }

    void openSettings(String action, boolean withPackage) {
        Intent i = new Intent(action);
        if (withPackage) i.setData(Uri.parse("package:" + getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        launch(i);
    }

    void appInfo(String pkg) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        launch(i);
    }

    boolean hasStorage() { return Environment.isExternalStorageManager(); }

    boolean hasMusicAccess() {
        android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        return nm != null && nm.isNotificationListenerAccessGranted(new ComponentName(this, MusicListener.class));
    }

    void askStorage() {
        openSettings(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, true);
    }

    /** «Añadir a inicio» para una app o un archivo. */
    void addFav(String key) {
        if (!store.addFav(key)) {
            Ui.info(this, "Inicio está lleno", "Ya hay " + Store.MAX_FAVS + " accesos en Inicio. Quitá uno (mantenelo pulsado) para sumar otro.");
        }
    }

    static ViewGroup.LayoutParams match() { return new ViewGroup.LayoutParams(-1, -1); }
}
