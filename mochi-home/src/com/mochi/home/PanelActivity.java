package com.mochi.home;

import android.animation.ArgbEvaluator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.Bundle;
import android.os.Handler;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Compact control panel (Material 3 Expressive spirit) with iPhone-Control-Center-like pages:
 * 0 Inicio · 1 Entradas · 2 Aplicaciones · 3 Notificaciones · 4 Clima · 5 Calendario (+ city search).
 * DOWN past the last row → next page, UP past the first row → previous page, BACK → Inicio / close.
 */
public class PanelActivity extends Activity {
    static PanelActivity current;

    static final int SURFACE_A = 0xEC27262B, SURFACE_B = 0xE81B1A1E;
    static final int OUTLINE = 0x1AFFFFFF;
    static final int CARD = 0x17FFFFFF;
    static final int FOCUS = 0xFFECE6F0;
    static final int ON = 0xFFE6E1E5;
    static final int ON_VAR = 0xFFC4BFCB;
    static final int ON_FOCUS = 0xFF1D1B20;
    static final int PRIMARY = 0xFFD0BCFF;
    static final int ON_PRIMARY = 0xFF381E72;

    static final int W = 332, H = 404;
    static final String[] PAGE_NAMES = {"Inicio", "Sistema", "Aplicaciones", "Tiempo", "Clima"};
    static final int P_HOME = 0, P_SYS = 1, P_APPS = 2, P_TIME = 3, P_WEATHER = 4, P_CITY = 6, P_SEARCH = 7, P_IPTV = 8, P_CAM = 9; // P_CAM: ya no es página (la cámara está en Sistema)
    static final int P_INPUTS = P_SYS, P_NOTIF = P_SYS; // unificadas en Sistema
    static final Locale ES = new Locale("es", "CL");

    static final TimeInterpolator SPRING = new TimeInterpolator() {
        @Override public float getInterpolation(float x) {
            return (float) (1 - Math.exp(-7.5 * x) * Math.cos(7.0 * x));
        }
    };
    static final TimeInterpolator EMPHASIZED = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    static final TimeInterpolator EXIT = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);

    final Handler handler = new Handler();
    Typeface regular, medium;
    FrameLayout root, pagesBox;
    LinearLayout panel, dots;
    final ViewGroup[] pages = new ViewGroup[11];
    int page = -1;
    View returnFocus;
    boolean closing;
    TextView lastTileLabel, sleepLabel, nightLabel;
    AiriView airi;
    final android.os.Handler lookDebounce = new android.os.Handler(android.os.Looper.getMainLooper());
    LinearLayout favRow;

    TextView timeView, dateView, chipTemp, chipCity, chipEmoji;
    TextView notifBadge;
    LinearLayout mediaCard;
    TextView mediaTitle, mediaSub;
    ImageView mediaIcon, playIcon;
    View[] mediaButtons;
    MediaController controller;
    MediaSessionManager msm;
    Weather.Data weather;

    final Runnable tick = new Runnable() {
        @Override public void run() {
            Date now = new Date();
            timeView.setText(new SimpleDateFormat("HH:mm", ES).format(now));
            dateView.setText(cap(new SimpleDateFormat("EEEE d 'de' MMMM", ES).format(now)));
            updateSleepLabel();
            updateKitchen();
            handler.postDelayed(this, 1000);
        }
    };

    // ================================================================== helpers

    static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    static final java.util.HashMap<String, Typeface> fonts = new java.util.HashMap<>();

    /** Las fuentes del sistema se leen una vez y quedan en memoria (abrir el panel es más rápido). */
    Typeface font(String file, int style) {
        Typeface c = fonts.get(file);
        if (c != null) return c;
        c = loadFont(file, style);
        fonts.put(file, c);
        return c;
    }

    Typeface loadFont(String file, int style) {
        try {
            File f = new File("/system/fonts/" + file);
            if (f.canRead()) return Typeface.createFromFile(f);
        } catch (Exception ignored) { }
        return Typeface.create("sans-serif", style);
    }

    TextView text(CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(bold ? medium : regular);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    GradientDrawable shape(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    LinearLayout.LayoutParams lp(int w, int h, float weight, int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h, weight);
        l.topMargin = dp(top);
        return l;
    }

    ImageView icon(int res, int sizeDp, int color) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(color);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    void roundClip(View v, final float r) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(r));
            }
        });
        v.setClipToOutline(true);
    }

    /**
     * Expressive focus: spring scale, colour inversion and a shape morph (radius r1 -> r2).
     * Only property animations: no relayout, interruptible at any time.
     */
    void focusable(final View v, final GradientDrawable bg, final int normal, final float r1, final float r2,
                   final float scale, final TextView[] texts, final int[] textNormal, final ImageView[] icons,
                   final Runnable onClick) {
        v.setFocusable(true);
        v.setClickable(true);
        final int[] cur = {normal};
        final float[] curR = {dp(r1)};
        final ValueAnimator[] anim = {null};
        final ArgbEvaluator ev = new ArgbEvaluator();
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View view, final boolean has) {
                view.animate().scaleX(has ? scale : 1f).scaleY(has ? scale : 1f)
                        .setDuration(has ? 420 : 260).setInterpolator(has ? SPRING : EMPHASIZED).start();
                if (anim[0] != null) anim[0].cancel();
                final int from = cur[0], to = has ? FOCUS : normal;
                final float fr = curR[0], tr = has ? dp(r2) : dp(r1);
                anim[0] = ValueAnimator.ofFloat(0, 1);
                anim[0].setDuration(240);
                anim[0].setInterpolator(EMPHASIZED);
                anim[0].addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(ValueAnimator a) {
                        float f = (float) a.getAnimatedValue();
                        int c = (int) ev.evaluate(f, from, to);
                        cur[0] = c;
                        curR[0] = fr + (tr - fr) * f;
                        bg.setColor(c);
                        bg.setCornerRadius(curR[0]);
                        if (texts != null) for (int i = 0; i < texts.length; i++) {
                            texts[i].setTextColor((int) ev.evaluate(f, has ? textNormal[i] : ON_FOCUS, has ? ON_FOCUS : textNormal[i]));
                        }
                        if (icons != null) for (ImageView iv : icons) {
                            iv.setColorFilter((int) ev.evaluate(f, has ? ON : ON_FOCUS, has ? ON_FOCUS : ON));
                        }
                    }
                });
                anim[0].start();
            }
        });
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(final View view) {
                view.animate().scaleX(scale * 0.93f).scaleY(scale * 0.93f).setDuration(80).setInterpolator(EMPHASIZED)
                        .withEndAction(new Runnable() {
                            @Override public void run() {
                                view.animate().scaleX(view.isFocused() ? scale : 1f).scaleY(view.isFocused() ? scale : 1f)
                                        .setDuration(380).setInterpolator(SPRING).start();
                                onClick.run();
                            }
                        }).start();
            }
        });
    }

    /** Full-width list row: icon (app drawable or vector res) + title + optional subtitle. */
    View row(Drawable dr, int res, String title, String sub, Runnable onClick) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = shape(CARD, 18);
        r.setBackground(bg);
        ImageView iv = new ImageView(this);
        if (dr != null) {
            iv.setImageDrawable(dr);
            roundClip(iv, 8);
        } else {
            iv.setImageResource(res);
            iv.setColorFilter(ON);
        }
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int is = dr != null ? 28 : 20;
        r.addView(iv, new LinearLayout.LayoutParams(dp(is), dp(is)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), 0, 0, 0);
        TextView t = text(title, 13, ON, true);
        col.addView(t);
        TextView s = null;
        if (sub != null && !sub.isEmpty()) {
            s = text(sub, 11, ON_VAR, false);
            s.setPadding(0, dp(3), 0, 0);
            col.addView(s);
        }
        r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView[] ts = s != null ? new TextView[]{t, s} : new TextView[]{t};
        int[] tc = s != null ? new int[]{ON, ON_VAR} : new int[]{ON};
        focusable(r, bg, CARD, 18, 12, 1.03f, ts, tc, dr == null ? new ImageView[]{iv} : null, onClick);
        return r;
    }

    // ================================================================== build

    @Override
    protected void onCreate(Bundle b) {
        final long t0 = android.os.SystemClock.uptimeMillis();
        super.onCreate(b);
        current = this;
        regular = font("Google_Sans-400-100_0-0_0.ttf", Typeface.NORMAL);
        medium = font("Google_Sans-500-100_0-0_0.ttf", Typeface.BOLD);

        root = new FrameLayout(this);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.HORIZONTAL);
        panel.setPadding(dp(16), dp(16), dp(8), dp(16));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{SURFACE_A, SURFACE_B});
        bg.setCornerRadius(dp(32));
        bg.setStroke(dp(1), OUTLINE);
        panel.setBackground(bg);
        panel.setClickable(true);
        panel.setClipChildren(false);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(W), dp(H), Gravity.END | Gravity.CENTER_VERTICAL);
        plp.rightMargin = dp(24);
        root.addView(panel, plp);
        airi = AiriView.panelOpened(this, medium, new AiriView.Bounds() {
            @Override public int rightLimit() {
                int[] loc = new int[2];
                panel.getLocationOnScreen(loc);
                return loc[0]; // already includes the slide-in translation
            }
        }, root);
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(new android.view.ViewTreeObserver.OnGlobalFocusChangeListener() {
            @Override public void onGlobalFocusChanged(View oldF, View newF) {
                if (airi == null || newF == null) return;
                int[] loc = new int[2];
                newF.getLocationOnScreen(loc);
                airi.lookAt(loc[0] + newF.getWidth() / 2f, loc[1] + newF.getHeight() / 2f, 3500);
                if (mediaCard != null && isInside(newF, mediaCard)) { airi.onFocus("media:" + mediaTitle.getText()); return; }
                if (newF == camRow) { airi.onFocus("camera"); return; }
                if (newF.getTag() instanceof String && ((String) newF.getTag()).startsWith("pkg:")) { airi.onFocus((String) newF.getTag()); return; }
                String l = labelOf(newF);
                if (l.isEmpty() && newF.getParent() instanceof ViewGroup) l = labelOf((View) newF.getParent());
                airi.onFocus(l);
            }
        });

        pagesBox = new FrameLayout(this);
        pagesBox.setClipChildren(false);
        panel.addView(pagesBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.VERTICAL);
        dots.setGravity(Gravity.CENTER);
        for (int i = 0; i < PAGE_NAMES.length; i++) {
            View d = new View(this);
            d.setBackground(shape(0x55FFFFFF, 3));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(5), dp(5));
            l.topMargin = l.bottomMargin = dp(3);
            dots.addView(d, l);
        }
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(14), ViewGroup.LayoutParams.MATCH_PARENT);
        dl.leftMargin = dp(4);
        panel.addView(dots, dl);

        setContentView(root);
        showPage(P_HOME, 0, null);

        // size the panel to its home page so nothing is ever cut off
        int innerW = dp(W) - panel.getPaddingLeft() - panel.getPaddingRight() - dp(14) - dp(4);
        pages[P_HOME].measure(View.MeasureSpec.makeMeasureSpec(innerW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int need = pages[P_HOME].getMeasuredHeight() + panel.getPaddingTop() + panel.getPaddingBottom() + dp(6);
        plp.height = Math.min(getResources().getDisplayMetrics().heightPixels - dp(40), Math.max(dp(340), need));
        panel.setLayoutParams(plp);

        for (String hm : Timers.reminders(this)) Timers.removeReminder(this, hm); // reminders were removed

        panel.setTranslationX(dp(48));
        panel.setAlpha(0f);
        panel.setScaleX(0.96f);
        panel.setScaleY(0.96f);
        panel.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(480).setInterpolator(SPRING).start();

        loadWeatherAsync();
        setupMedia();
        try {
            registerReceiver(volRx, new android.content.IntentFilter("com.mochi.home.VOLUME"));
            volRxOn = true;
        } catch (Exception ignored) { }
        MediaListener.onChange = new Runnable() {
            @Override public void run() {
                handler.post(new Runnable() {
                    @Override public void run() { onNotificationsChanged(); }
                });
            }
        };
        android.util.Log.i("atajo.time", "onCreate " + (android.os.SystemClock.uptimeMillis() - t0) + " ms (desde Home: " + (android.os.SystemClock.uptimeMillis() - HomeKeyService.pressedAt) + " ms)");
        root.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                root.getViewTreeObserver().removeOnPreDrawListener(this);
                android.util.Log.i("atajo.time", "primer dibujo " + (android.os.SystemClock.uptimeMillis() - t0) + " ms (desde que soltaste/mantuviste Home: " + (android.os.SystemClock.uptimeMillis() - HomeKeyService.pressedAt) + " ms)");
                return true;
            }
        });
    }

    /** Texts inside a view (used to tell Airi what is focused). */
    static String labelOf(View v) {
        if (v.getContentDescription() != null) return v.getContentDescription().toString();
        StringBuilder sb = new StringBuilder();
        collectText(v, sb);
        return sb.toString();
    }

    static void collectText(View v, StringBuilder sb) {
        if (v instanceof TextView && !(v instanceof EditText)) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && t.length() > 0) { if (sb.length() > 0) sb.append(" | "); sb.append(t); }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount() && sb.length() < 200; i++) collectText(g.getChildAt(i), sb);
        }
    }

    ViewGroup getPage(int p) {
        if (pages[p] != null) return pages[p];
        ViewGroup v;
        switch (p) {
            case P_HOME: v = buildHome(); break;
            case P_APPS: v = buildApps(); break;
            case P_WEATHER: v = buildWeather(); break;
            case P_SYS: v = buildSystem(); break;
            case P_TIME: v = buildTime(); break;
            case P_SEARCH: v = buildSearch(); break;
            case P_IPTV: v = buildIptv(); break;
            default: v = buildCity(); break;
        }
        v.setVisibility(View.GONE);
        pagesBox.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pages[p] = v;
        return v;
    }

    /** dir: +1 = going down (next), -1 = going up (previous), 0 = no animation. */
    void showPage(int p, int dir, View focusTarget) {
        if (p == page) return;
        final ViewGroup in = getPage(p);
        final ViewGroup out = page >= 0 ? pages[page] : null;
        page = p;
        // any page that is neither incoming nor outgoing must be gone (fast page flips)
        for (ViewGroup g : pages) {
            if (g != null && g != in && g != out) {
                g.animate().cancel();
                g.setVisibility(View.GONE);
                g.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            }
        }
        if (out != null) {
            out.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            out.animate().cancel();
            out.animate().translationY(-dir * dp(36)).alpha(0f).setStartDelay(0).setDuration(170).setInterpolator(EXIT)
                    .withEndAction(new Runnable() {
                        @Override public void run() { if (pages[page] != out) out.setVisibility(View.GONE); }
                    }).start();
        }
        in.animate().cancel();
        in.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        in.setVisibility(View.VISIBLE);
        in.bringToFront();
        if (dir != 0) {
            in.setTranslationY(dir * dp(48));
            in.setAlpha(0f);
            in.animate().translationY(0).alpha(1f).setStartDelay(70).setDuration(460).setInterpolator(SPRING)
                    .withEndAction(new Runnable() {
                        @Override public void run() { in.setAlpha(1f); in.setTranslationY(0); }
                    }).start();
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (pages[page] == in && in.getAlpha() < 1f && !in.hasTransientState()) {
                        in.animate().alpha(1f).translationY(0).setStartDelay(0).setDuration(120).start();
                    }
                }
            }, 700);
        } else {
            in.setTranslationY(0);
            in.setAlpha(1f);
        }
        updateDots();
        View t0 = focusTarget != null && isInside(focusTarget, in) ? focusTarget : firstFocusable(in);
        if (t0 == null) {
            // page without focusable content: let the page itself hold focus so UP/DOWN keep paging
            in.setFocusable(true);
            in.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
            t0 = in;
        }
        final View target = t0;
        if (target != null) {
            in.post(new Runnable() {
                @Override public void run() { target.requestFocus(); }
            });
        }
        if (p == P_NOTIF) refreshNotifications();
        updatePanelWidth(dir != 0);
        if (airi != null && dir != 0) {
            airi.onPage(p);
            if (p == P_WEATHER && chipTemp != null && chipTemp.getText().length() > 0 && !"--°".contentEquals(chipTemp.getText())) {
                airi.speak(airi.rnd.nextBoolean() ? "Afuera hay " + chipTemp.getText() + " ☁" : airi.weatherChat(), 3500);
            }
        }
    }

    void updateDots() {
        int active = page == P_CITY ? P_WEATHER : page == P_SEARCH ? P_APPS : page == P_IPTV ? (iptvFrom == P_HOME ? P_HOME : P_APPS) : page;
        for (int i = 0; i < dots.getChildCount(); i++) {
            View d = dots.getChildAt(i);
            boolean on = i == active;
            LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) d.getLayoutParams();
            l.height = dp(on ? 16 : 5);
            d.setLayoutParams(l);
            ((GradientDrawable) d.getBackground()).setColor(on ? ON : 0x55FFFFFF);
        }
    }

    View firstFocusable(View v) {
        if (v.getVisibility() != View.VISIBLE && v != pages[page]) return null;
        if (v.isFocusable() && v != pages[page]) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = firstFocusable(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    LinearLayout pageShell(String title, int iconRes) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setClipChildren(false);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(icon(iconRes, 18, ON_VAR));
        TextView t = text(title, 16, ON, true);
        t.setPadding(dp(8), 0, 0, 0);
        head.addView(t);
        p.addView(head, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(26), 0, 2));
        return p;
    }

    ScrollView scroller(LinearLayout content) {
        ScrollView sv = new ScrollView(this) {
            // keep the focused item fully visible, label included, with some breathing room
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) {
                android.graphics.Rect x = new android.graphics.Rect(r);
                x.top -= dp(12);
                x.bottom += dp(28);
                return super.computeScrollDeltaToGetChildRectOnScreen(x);
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        // content must stay inside the scroll area (otherwise it is drawn over the page title)
        sv.setClipChildren(true);
        sv.setClipToPadding(true);
        sv.setPadding(dp(6), dp(6), dp(6), dp(6));
        sv.setSmoothScrollingEnabled(true);
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(dp(18));
        content.setClipChildren(false);
        content.setPadding(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(), dp(24));
        sv.addView(content);
        return sv;
    }

    // ------------------------------------------------------------------ page 0: home

    ViewGroup buildHome() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setClipChildren(false);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setClipChildren(false);
        LinearLayout clock = new LinearLayout(this);
        clock.setOrientation(LinearLayout.VERTICAL);
        timeView = text("", 34, ON, false);
        dateView = text("", 12, ON_VAR, false);
        dateView.setPadding(dp(1), dp(3), 0, 0);
        clock.addView(timeView);
        clock.addView(dateView);
        head.addView(clock, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(10), dp(6), dp(12), dp(6));
        GradientDrawable cbg = shape(CARD, 20);
        chip.setBackground(cbg);
        chipEmoji = text("·", 20, ON, false);
        LinearLayout cc = new LinearLayout(this);
        cc.setOrientation(LinearLayout.VERTICAL);
        cc.setPadding(dp(6), 0, 0, 0);
        chipTemp = text("--°", 16, ON, true);
        chipCity = text("", 10, ON_VAR, false);
        chipCity.setMaxWidth(dp(74));
        cc.addView(chipTemp);
        cc.addView(chipCity);
        chip.addView(chipEmoji);
        chip.addView(cc);
        focusable(chip, cbg, CARD, 20, 14, 1.05f, new TextView[]{chipTemp, chipCity}, new int[]{ON, ON_VAR}, null, jump(P_WEATHER));
        head.addView(chip);
        p.addView(head);

        Object[][] tiles = {
                {R.drawable.ic_tune, "Ajustes", new Runnable() { public void run() { launch(new Intent("com.tcl.settings.action.QUICKSETTINGS")); } }},
                {R.drawable.ic_tv, "Canales", new Runnable() { public void run() {
                    returnFocus = pages[P_HOME] != null ? pages[P_HOME].findFocus() : null;
                    iptvFrom = P_HOME;
                    showPage(P_IPTV, 1, null);
                    iptvLists();
                } }},
                {R.drawable.ic_apps, "Apps", jump(P_APPS)},
                {R.drawable.ic_bell, "Avisos", new Runnable() { public void run() {
                    returnFocus = pages[P_HOME] != null ? pages[P_HOME].findFocus() : null;
                    getPage(P_SYS);
                    showPage(P_SYS, 1, notifList != null ? firstFocusable(notifList) : null);
                } }},
                {R.drawable.ic_power, "Apagar", new Runnable() { public void run() { cycleSleep(); } }},
                {R.drawable.ic_moon, "Noche", new Runnable() { public void run() { cycleNight(); } }},
                {R.drawable.ic_memory, "Sistema", jump(P_SYS)},
                {R.drawable.ic_settings, "Config.", new Runnable() { public void run() { launch(new Intent("android.settings.SETTINGS")); } }},
        };
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        LinearLayout r = null;
        for (int i = 0; i < tiles.length; i++) {
            if (i % 4 == 0) {
                r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setClipChildren(false);
                grid.addView(r, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, i == 0 ? 0 : 6));
            }
            r.addView(tile((Integer) tiles[i][0], (String) tiles[i][1], (Runnable) tiles[i][2]),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            View tileBox = ((ViewGroup) r.getChildAt(r.getChildCount() - 1)).getChildAt(0);
            if ("Apagar".equals(tiles[i][1])) {
                sleepLabel = lastTileLabel;
                tileBox.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        boolean was = Timers.left(PanelActivity.this, Timers.SLEEP) > 0;
                        Timers.set(PanelActivity.this, Timers.SLEEP, 0);
                        updateSleepLabel();
                        toast(was ? "Apagado automático cancelado" : "No hay apagado programado");
                        return true;
                    }
                });
            }
            if ("Noche".equals(tiles[i][1])) {
                nightLabel = lastTileLabel;
                tileBox.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        getSharedPreferences("night", MODE_PRIVATE).edit().putInt("level", 0).apply();
                        if (HomeKeyService.instance != null) HomeKeyService.instance.applyNight();
                        updateNightLabel();
                        toast("Modo noche apagado");
                        return true;
                    }
                });
            }
        }
        favRow = new LinearLayout(this);
        favRow.setOrientation(LinearLayout.HORIZONTAL);
        favRow.setClipChildren(false);
        p.addView(favRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8));
        refreshFavs();
        p.addView(grid, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8));
        p.addView(buildVolume(), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8));
        p.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        p.addView(buildMedia());
        updateSleepLabel();
        updateNightLabel();
        onNotificationsChanged();
        handler.removeCallbacks(tick);
        handler.post(tick);
        return p;
    }

    Runnable jump(final int target) {
        return new Runnable() {
            @Override public void run() {
                returnFocus = pages[P_HOME] != null ? pages[P_HOME].findFocus() : null;
                showPage(target, 1, null);
            }
        };
    }

    /** Control-centre tile: rounded square that morphs to a circle on focus. */
    View tile(int iconRes, String label, Runnable action) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);
        FrameLayout sq = new FrameLayout(this);
        GradientDrawable bg = shape(CARD, 16);
        sq.setBackground(bg);
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(ON);
        sq.addView(iv, new FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER));
        if ("Avisos".equals(label)) {
            notifBadge = text("", 9, ON_PRIMARY, true);
            notifBadge.setGravity(Gravity.CENTER);
            GradientDrawable bb = new GradientDrawable();
            bb.setShape(GradientDrawable.OVAL);
            bb.setColor(PRIMARY);
            notifBadge.setBackground(bb);
            notifBadge.setVisibility(View.GONE);
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.TOP | Gravity.END);
            bl.topMargin = dp(5);
            bl.rightMargin = dp(5);
            sq.addView(notifBadge, bl);
        }
        col.addView(sq, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView t = text(label, 10, ON_VAR, false);
        t.setPadding(0, dp(4), 0, 0);
        col.addView(t);
        lastTileLabel = t;
        focusable(sq, bg, CARD, 16, 24, 1.1f, null, null, new ImageView[]{iv}, action);
        return col;
    }

    // ------------------------------------------------------------------ now playing (home)

    View buildMedia() {
        mediaCard = new LinearLayout(this);
        mediaCard.setOrientation(LinearLayout.HORIZONTAL);
        mediaCard.setGravity(Gravity.CENTER_VERTICAL);
        mediaCard.setPadding(dp(10), dp(8), dp(6), dp(8));
        mediaCard.setBackground(shape(CARD, 22));
        mediaCard.setClipChildren(false);
        mediaIcon = new ImageView(this);
        mediaIcon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        roundClip(mediaIcon, 9);
        mediaCard.addView(mediaIcon, new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, dp(4), 0);
        mediaTitle = text("Nada en reproducción", 12, ON, true);
        mediaSub = text("", 10, ON_VAR, false);
        mediaSub.setPadding(0, dp(3), 0, 0);
        tx.addView(mediaTitle);
        tx.addView(mediaSub);
        mediaCard.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        playIcon = new ImageView(this);
        View prev = mediaButton(R.drawable.ic_prev, null, new Runnable() {
            public void run() { if (controller != null) controller.getTransportControls().skipToPrevious(); }
        });
        View play = mediaButton(R.drawable.ic_pause, playIcon, new Runnable() {
            public void run() {
                if (controller == null) return;
                PlaybackState s = controller.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) controller.getTransportControls().pause();
                else controller.getTransportControls().play();
            }
        });
        View next = mediaButton(R.drawable.ic_next, null, new Runnable() {
            public void run() { if (controller != null) controller.getTransportControls().skipToNext(); }
        });
        mediaButtons = new View[]{prev, play, next};
        for (View v : mediaButtons) mediaCard.addView(v, new LinearLayout.LayoutParams(dp(34), dp(34)));
        return mediaCard;
    }

    View mediaButton(int res, ImageView reuse, Runnable action) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = shape(0x00FFFFFF, 17);
        f.setBackground(g);
        ImageView iv = reuse != null ? reuse : new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(ON);
        f.addView(iv, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        focusable(f, g, 0x00FFFFFF, 17, 11, 1.12f, null, null, new ImageView[]{iv}, action);
        return f;
    }

    final MediaController.Callback mediaCb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { updateMedia(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { updateMedia(); }
        @Override public void onSessionDestroyed() { pickController(); }
    };
    final MediaSessionManager.OnActiveSessionsChangedListener sessionsCb = new MediaSessionManager.OnActiveSessionsChangedListener() {
        @Override public void onActiveSessionsChanged(List<MediaController> list) { pickController(); }
    };

    void setupMedia() {
        try {
            msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            msm.addOnActiveSessionsChangedListener(sessionsCb, new ComponentName(this, MediaListener.class), handler);
        } catch (Exception e) {
            msm = null;
        }
        pickController();
    }

    void pickController() {
        if (controller != null) controller.unregisterCallback(mediaCb);
        controller = null;
        if (msm != null) {
            try {
                List<MediaController> list = msm.getActiveSessions(new ComponentName(this, MediaListener.class));
                for (MediaController mc : list) {
                    PlaybackState s = mc.getPlaybackState();
                    if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { controller = mc; break; }
                }
                if (controller == null && !list.isEmpty()) controller = list.get(0);
            } catch (SecurityException ignored) { }
        }
        if (controller != null) controller.registerCallback(mediaCb, handler);
        updateMedia();
    }

    void updateMedia() {
        if (mediaCard == null) return;
        boolean has = controller != null;
        for (View v : mediaButtons) v.setVisibility(has ? View.VISIBLE : View.GONE);
        if (!has) {
            mediaIcon.setVisibility(View.GONE);
            mediaTitle.setText("Nada en reproducción");
            mediaSub.setText("Lo que veas aparecerá aquí");
            return;
        }
        String pkg = controller.getPackageName();
        PackageManager pm = getPackageManager();
        String app = pkg;
        try {
            app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
            mediaIcon.setImageDrawable(pm.getApplicationIcon(pkg));
            mediaIcon.setVisibility(View.VISIBLE);
        } catch (Exception e) {
            mediaIcon.setVisibility(View.GONE);
        }
        MediaMetadata md = controller.getMetadata();
        String title = null, sub = null;
        if (md != null) {
            title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            if (title == null) title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            sub = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (sub == null) sub = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        }
        mediaTitle.setText(title != null && !title.isEmpty() ? title : app);
        mediaSub.setText(sub != null && !sub.isEmpty() ? sub + " · " + app : app);
        PlaybackState s = controller.getPlaybackState();
        playIcon.setImageResource(s != null && s.getState() == PlaybackState.STATE_PLAYING ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    // ------------------------------------------------------------------ page 1: inputs

    LinearLayout inputList;
    TvInputManager.TvInputCallback inputCb;

    void initInputs(LinearLayout into) {
        inputList = new LinearLayout(this);
        inputList.setOrientation(LinearLayout.VERTICAL);
        inputList.setClipChildren(false);
        into.addView(inputList, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4));
        fillInputs();
        // live updates: plugging/unplugging a device refreshes the list while the panel is open
        final TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        if (tim != null) {
            inputCb = new TvInputManager.TvInputCallback() {
                @Override public void onInputStateChanged(String id, int state) { fillInputs(); }
                @Override public void onInputAdded(String id) { fillInputs(); }
                @Override public void onInputRemoved(String id) { fillInputs(); }
            };
            tim.registerCallback(inputCb, handler);
        }
    }

    static CharSequence customLabel(TvInputInfo info, Context c) {
        try {
            return (CharSequence) TvInputInfo.class.getMethod("loadCustomLabel", Context.class).invoke(info, c);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Only HDMI ports with something plugged in; the device name comes from HDMI-CEC when it announces itself. */
    void fillInputs() {
        if (inputList == null) return;
        boolean hadFocus = inputList.findFocus() != null;
        inputList.removeAllViews();
        TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        int n = 0;
        if (tim != null) {
            List<TvInputInfo> all = tim.getTvInputList();
            for (final TvInputInfo info : all) {
                if (!info.getServiceInfo().packageName.startsWith("com.tcl")) continue;
                if (!info.isPassthroughInput() || info.getParentId() != null) continue;
                if (info.getType() != TvInputInfo.TYPE_HDMI) continue; // AV can't report a connection
                int state;
                try { state = tim.getInputState(info.getId()); } catch (Exception e) { continue; }
                if (state != TvInputManager.INPUT_STATE_CONNECTED) continue;

                String port = String.valueOf(info.loadLabel(this));          // "HDMI 1"
                CharSequence custom = customLabel(info, this);               // user rename in TCL settings
                String device = null;
                TvInputInfo cecChild = null;
                for (TvInputInfo child : all) {                               // HDMI-CEC device behind this port
                    if (info.getId().equals(child.getParentId())) {
                        cecChild = child;
                        CharSequence cl = child.loadLabel(this);
                        if (cl != null && cl.length() > 0) device = cl.toString();
                    }
                }
                if (device == null && custom != null && custom.length() > 0 && !custom.toString().equals(port)) device = custom.toString();
                String title = device != null ? device : "Dispositivo en " + port;
                String sub = port + " · conectado";
                final TvInputInfo target = cecChild != null ? cecChild : info;
                View row = row(null, R.drawable.ic_input, title, sub, new Runnable() {
                    @Override public void run() { openInput(target, true); }
                });
                final String favKey = "in:" + target.getId() + "|" + (device != null ? device : port);
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { toggleFav(favKey); return true; }
                });
                inputList.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, n++ == 0 ? 0 : 6));
            }
        }
        if (n == 0) {
            TextView e = text("Nada conectado por HDMI", 12, ON_VAR, false);
            e.setPadding(dp(4), dp(2), 0, 0);
            inputList.addView(e);
        } else {
            TextView hint = text("Mantén OK para fijar en Inicio", 10, ON_VAR, false);
            hint.setPadding(dp(4), dp(4), 0, 0);
            inputList.addView(hint);
        }
        if (hadFocus) {
            View f = firstFocusable(inputList);
            if (f == null && pages[P_SYS] != null) f = firstFocusable(pages[P_SYS]);
            if (f != null) f.requestFocus();
        }
    }

    void openInput(TvInputInfo info, boolean pass) {
        try {
            Intent i;
            if (pass) {
                i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(TvContract.buildChannelUriForPassthroughInput(info.getId()), "vnd.android.cursor.item/channel");
            } else {
                i = new Intent(Intent.ACTION_MAIN);
            }
            i.setClassName("com.tcl.tv", "com.tcl.tv.TVActivity");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            finishNow();
        } catch (Exception e) {
            sendBroadcast(new Intent("com.tcl.showsource"));
            finishNow();
        }
    }

    // ------------------------------------------------------------------ page 2: apps

    ViewGroup buildApps() {
        LinearLayout p = pageShell("Aplicaciones", R.drawable.ic_apps);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        final PackageManager pm = getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<ResolveInfo> apps = new ArrayList<>(pm.queryIntentActivities(q, 0));
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo b) {
                return String.valueOf(a.loadLabel(pm)).compareToIgnoreCase(String.valueOf(b.loadLabel(pm)));
            }
        });
        grid.addView(row(null, R.drawable.ic_search, "Buscar", "YouTube, Play Store, Google… o pega un enlace de video", new Runnable() {
            @Override public void run() { showPage(P_SEARCH, 1, null); }
        }));
        try {
            Drawable mochi = pm.getApplicationIcon(MOCHI);
            grid.addView(row(mochi, R.drawable.ic_tv, "Canales", "Tus listas IPTV de Mochi Player", new Runnable() {
                @Override public void run() { iptvFrom = P_APPS; showPage(P_IPTV, 1, null); iptvLists(); }
            }), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
        } catch (Exception ignored) { }
        TextView hint = text("Mantén OK sobre una app para ver sus opciones", 10, ON_VAR, false);
        hint.setPadding(dp(2), dp(6), 0, dp(4));
        grid.addView(hint);
        List<ResolveInfo> recent = new ArrayList<>();
        for (String rp : Recents.get(this)) {
            for (ResolveInfo ri : apps) {
                if (ri.activityInfo.packageName.equals(rp)) { recent.add(ri); break; }
            }
            if (recent.size() == 4) break;
        }
        if (!recent.isEmpty()) {
            grid.addView(sectionLabel("Recientes"), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
            LinearLayout rr = new LinearLayout(this);
            rr.setOrientation(LinearLayout.HORIZONTAL);
            rr.setClipChildren(false);
            for (ResolveInfo ri : recent) rr.addView(appCell(ri), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            for (int k = recent.size(); k < 4; k++) rr.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            grid.addView(rr, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
            grid.addView(sectionLabel("Todas"), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12));
        }
        LinearLayout r = null;
        int i = 0;
        boolean firstAll = true;
        for (final ResolveInfo ri : apps) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || pkg.equals("com.klevico.monet") || pkg.equals("com.tcl.suspension")) continue;
            if (i % 4 == 0) {
                r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setClipChildren(false);
                grid.addView(r, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, firstAll ? 6 : 10));
                firstAll = false;
            }
            r.addView(appCell(ri), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            i++;
        }
        while (r != null && i % 4 != 0) {
            r.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            i++;
        }
        p.addView(scroller(grid), lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1, 6));
        return p;
    }

    View appCell(final ResolveInfo ri) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);
        FrameLayout box = new FrameLayout(this);
        GradientDrawable bg = shape(0x00FFFFFF, 14);
        box.setBackground(bg);
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(ri.loadIcon(getPackageManager()));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        roundClip(iv, 10);
        box.addView(iv, new FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER));
        col.addView(box, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView t = text(String.valueOf(ri.loadLabel(getPackageManager())), 10, ON_VAR, false);
        t.setPadding(dp(2), dp(4), dp(2), 0);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        focusable(box, bg, 0x00FFFFFF, 14, 18, 1.12f, null, null, null, new Runnable() {
            @Override public void run() {
                Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
                i.setClassName(ri.activityInfo.packageName, ri.activityInfo.name);
                launch(i);
            }
        });
        box.setTag("pkg:" + ri.activityInfo.packageName);
        final String favKey = "app:" + ri.activityInfo.packageName + "/" + ri.activityInfo.name;
        box.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { appSheet(ri.activityInfo.packageName, ri.activityInfo.name); return true; }
        });
        return col;
    }

    // ------------------------------------------------------------------ mantener OK: hoja de opciones y detalles

    View sheet, sheetReturn;

    void toast(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show(); }

    /** Hoja de opciones sobre la página actual. actions: {icono, título, subtítulo, Runnable}. */
    void showSheet(Drawable icon, String title, String sub, Object[][] actions) {
        closeSheet();
        sheetReturn = getCurrentFocus();
        if (pages[page] != null) pages[page].setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        LinearLayout s = new LinearLayout(this);
        s.setOrientation(LinearLayout.VERTICAL);
        s.setBackground(shape(0xFF232227, 22));
        s.setPadding(dp(10), dp(12), dp(10), dp(6));
        s.setClickable(true);
        s.setClipChildren(false);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(6), 0, dp(6), dp(8));
        if (icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            roundClip(iv, 9);
            head.addView(iv, new LinearLayout.LayoutParams(dp(36), dp(36)));
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(icon != null ? dp(10) : 0, 0, 0, 0);
        col.addView(text(title, 15, ON, true));
        if (sub != null) {
            TextView st = text(sub, 10, ON_VAR, false);
            st.setSingleLine(false); st.setMaxLines(3);
            st.setPadding(0, dp(3), 0, 0);
            col.addView(st);
        }
        head.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        s.addView(head);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int n = 0;
        for (final Object[] a : actions) {
            if (a == null) continue;
            list.addView(row(null, (Integer) a[0], (String) a[1], (String) a[2], new Runnable() {
                @Override public void run() { closeSheet(); ((Runnable) a[3]).run(); }
            }), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, n++ == 0 ? 0 : 6));
        }
        s.addView(scroller(list), lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1, 0));
        pagesBox.addView(s, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        s.setAlpha(0f);
        s.setTranslationY(dp(28));
        s.animate().alpha(1f).translationY(0).setDuration(420).setInterpolator(SPRING).start();
        sheet = s;
        list.post(new Runnable() {
            @Override public void run() { if (list.getChildCount() > 0) list.getChildAt(0).requestFocus(); }
        });
        if (airi != null) airi.speak(airi.pick("¿Qué hacemos con esto?", "Aquí están sus opciones 👇", "¿La abrimos, la fijamos o la botamos? 🤔", "Tú dime y yo lo hago ✨"), 2500);
    }

    void closeSheet() {
        if (sheet == null) return;
        View s = sheet;
        sheet = null;
        pagesBox.removeView(s);
        if (pages[page] != null) pages[page].setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (sheetReturn != null && sheetReturn.isShown()) sheetReturn.requestFocus();
        else if (pages[page] != null) { View f = firstFocusable(pages[page]); if (f != null) f.requestFocus(); }
        sheetReturn = null;
    }

    /** Lo típico al mantener presionada una app: abrir, fijar, información, cerrar, desinstalar. */
    void appSheet(final String pkg, final String cls) {
        final PackageManager pm = getPackageManager();
        String label = pkg, ver = "";
        Drawable icon = null;
        boolean system = false;
        try {
            android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            label = String.valueOf(pm.getApplicationLabel(ai));
            icon = pm.getApplicationIcon(ai);
            system = (ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
            android.content.pm.PackageInfo pi = pm.getPackageInfo(pkg, 0);
            if (pi.versionName != null) ver = "Versión " + pi.versionName + "\n";
            ver += "Instalada el " + new SimpleDateFormat("d 'de' MMM yyyy", ES).format(new Date(pi.firstInstallTime));
            if (pi.lastUpdateTime > pi.firstInstallTime + 60000) ver += " · actualizada el " + new SimpleDateFormat("d 'de' MMM", ES).format(new Date(pi.lastUpdateTime));
        } catch (Exception ignored) { }
        final String favKey = "app:" + pkg + "/" + cls;
        final boolean pinned = favs().contains(favKey);
        final String name = label;
        Object[][] acts = {
                {R.drawable.ic_play, "Abrir", null, new Runnable() { public void run() {
                    Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
                    i.setClassName(pkg, cls);
                    launch(i);
                } }},
                {R.drawable.ic_pin, pinned ? "Quitar de Inicio" : "Fijar en Inicio", null, new Runnable() { public void run() { toggleFav(favKey); } }},
                {R.drawable.ic_settings, "Información de la app", "Permisos, almacenamiento, forzar detención", new Runnable() { public void run() {
                    launch(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + pkg)));
                } }},
                {R.drawable.ic_memory, "Cerrar en segundo plano", "Libera la memoria que esté usando", new Runnable() { public void run() {
                    try { ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).killBackgroundProcesses(pkg); } catch (Exception ignored) { }
                    toast(name + " cerrada");
                } }},
                system ? null : new Object[]{R.drawable.ic_clear, "Desinstalar", "La tele te va a pedir confirmación", new Runnable() { public void run() {
                    launch(new Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:" + pkg)));
                } }},
        };
        showSheet(icon, label, ver, acts);
    }

    /** Detalle que se despliega justo debajo de una fila (y se recoge al volver a mantener OK). */
    void toggleDetails(View row, String details) {
        ViewGroup parent = (ViewGroup) row.getParent();
        int at = parent.indexOfChild(row);
        View next = at + 1 < parent.getChildCount() ? parent.getChildAt(at + 1) : null;
        if (next != null && "details".equals(next.getTag())) { parent.removeView(next); return; }
        TextView t = text(details, 11, ON_VAR, false);
        t.setSingleLine(false);
        t.setMaxLines(12);
        t.setEllipsize(null);
        t.setLineSpacing(dp(4), 1f);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setBackground(shape(0x0DFFFFFF, 14));
        t.setTag("details");
        parent.addView(t, at + 1, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4));
        t.setAlpha(0f);
        t.setTranslationY(-dp(10));
        t.animate().alpha(1f).translationY(0).setDuration(380).setInterpolator(SPRING).start();
        if (airi != null) airi.speak(airi.pick("Ahí están todos los detalles 🤓", "Cuántos numeritos 👓", "Mantén OK otra vez y lo guardo", "Eso es todo lo que sé de eso 🔎"), 2800);
    }

    static String ip4(int a) { return (a & 255) + "." + ((a >> 8) & 255) + "." + ((a >> 16) & 255) + "." + ((a >> 24) & 255); }

    String networkDetails() {
        StringBuilder b = new StringBuilder();
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) return "Sin conexión a internet";
            if (ni.getType() == android.net.ConnectivityManager.TYPE_WIFI) {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                android.net.wifi.WifiInfo wi = wm.getConnectionInfo();
                android.net.DhcpInfo d = wm.getDhcpInfo();
                String ssid = wi.getSSID();
                if (ssid != null && !ssid.contains("unknown")) b.append("Red: ").append(ssid.replace("\"", "")).append('\n');
                b.append("Banda: ").append(wi.getFrequency() >= 4900 ? "5 GHz" : "2,4 GHz").append(" (").append(wi.getFrequency()).append(" MHz)\n");
                b.append("Dirección IP: ").append(ip4(wi.getIpAddress())).append('\n');
                if (d != null) {
                    b.append("Router: ").append(ip4(d.gateway)).append('\n');
                    b.append("DNS: ").append(ip4(d.dns1)).append(d.dns2 != 0 ? " · " + ip4(d.dns2) : "").append('\n');
                }
                b.append("Velocidad del enlace: ").append(wi.getLinkSpeed()).append(" Mbps\n");
                b.append("Señal: ").append(wi.getRssi()).append(" dBm");
            } else {
                b.append("Conexión por cable\n");
                for (java.net.NetworkInterface nif : Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                    if (!nif.isUp() || nif.isLoopback()) continue;
                    for (java.net.InetAddress a : Collections.list(nif.getInetAddresses()))
                        if (a instanceof java.net.Inet4Address) b.append("Dirección IP: ").append(a.getHostAddress()).append(" (").append(nif.getName()).append(")\n");
                }
            }
        } catch (Exception e) { b.append("No pude leer los datos de la red"); }
        return b.toString().trim();
    }

    String memoryDetails() {
        StringBuilder b = new StringBuilder();
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            long mb = 1024 * 1024;
            b.append("Memoria en uso: ").append((mi.totalMem - mi.availMem) / mb).append(" de ").append(mi.totalMem / mb).append(" MB\n");
            b.append(mi.lowMemory ? "La tele está corta de memoria\n" : "Memoria suficiente por ahora\n");
            android.os.StatFs st = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
            double gb = 1024.0 * 1024 * 1024;
            b.append(String.format(Locale.US, "Almacenamiento libre: %.1f de %.1f GB\n", st.getAvailableBytes() / gb, st.getTotalBytes() / gb));
            int apps = 0;
            for (android.content.pm.ApplicationInfo ai : getPackageManager().getInstalledApplications(0))
                if ((ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0) apps++;
            b.append("Apps instaladas por ti: ").append(apps);
        } catch (Exception e) { b.append("No pude leer la memoria"); }
        return b.toString().trim();
    }

    // ------------------------------------------------------------------ page 3: notifications

    LinearLayout notifList;

    List<StatusBarNotification> visibleNotifications() {
        List<StatusBarNotification> out = new ArrayList<>();
        for (StatusBarNotification sbn : MediaListener.list()) {
            Notification n = sbn.getNotification();
            if (n == null) continue;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            if ((n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) != 0) continue;
            CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
            if (title == null || title.length() == 0) continue;
            if (Notification.CATEGORY_TRANSPORT.equals(n.category)) continue;
            out.add(sbn);
        }
        Collections.sort(out, new Comparator<StatusBarNotification>() {
            @Override public int compare(StatusBarNotification a, StatusBarNotification b) {
                return Long.compare(b.getPostTime(), a.getPostTime());
            }
        });
        return out;
    }

    void onNotificationsChanged() {
        if (notifBadge != null) {
            int n = visibleNotifications().size();
            notifBadge.setText(n > 9 ? "9+" : String.valueOf(n));
            notifBadge.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        }
        if (page == P_NOTIF) refreshNotifications();
    }

    void refreshNotifications() {
        if (notifList == null) return;
        notifList.removeAllViews();
        List<StatusBarNotification> list = visibleNotifications();
        if (list.isEmpty()) {
            TextView e = text("Sin avisos nuevos", 12, ON_VAR, false);
            e.setPadding(dp(4), dp(2), 0, 0);
            notifList.addView(e);
            return;
        }
        boolean anyClearable = false;
        int i = 0;
        PackageManager pm = getPackageManager();
        for (final StatusBarNotification sbn : list) {
            Notification n = sbn.getNotification();
            String title = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE));
            CharSequence txt = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            String app = sbn.getPackageName();
            Drawable ic = null;
            try {
                app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(sbn.getPackageName(), 0)));
                ic = pm.getApplicationIcon(sbn.getPackageName());
            } catch (Exception ignored) { }
            String when = DateUtils.getRelativeTimeSpanString(sbn.getPostTime(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString();
            String sub = (txt != null && txt.length() > 0 ? txt + " · " : "") + app + " · " + when;
            View r = row(ic, R.drawable.ic_bell, title, sub, new Runnable() {
                @Override public void run() {
                    try {
                        if (sbn.getNotification().contentIntent != null) {
                            sbn.getNotification().contentIntent.send();
                            finishNow();
                        }
                    } catch (Exception ignored) { }
                }
            });
            // mantener OK: descartar solo este aviso
            r.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    if (!sbn.isClearable()) { toast("Este aviso no se puede descartar"); return true; }
                    try { if (MediaListener.inst != null) MediaListener.inst.cancelNotification(sbn.getKey()); } catch (Exception ignored) { }
                    handler.postDelayed(new Runnable() { public void run() {
                        onNotificationsChanged(); refreshNotifications();
                        View f = firstFocusable(pages[P_SYS]); if (f != null && page == P_SYS) f.requestFocus();
                    } }, 300);
                    return true;
                }
            });
            notifList.addView(r, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, i++ == 0 ? 0 : 6));
            if (sbn.isClearable()) anyClearable = true;
        }
        if (anyClearable) {
            notifList.addView(row(null, R.drawable.ic_clear, "Borrar todas", null, new Runnable() {
                @Override public void run() {
                    try { if (MediaListener.inst != null) MediaListener.inst.cancelAllNotifications(); } catch (Exception ignored) { }
                    handler.postDelayed(new Runnable() { public void run() { onNotificationsChanged(); refreshNotifications(); } }, 300);
                }
            }), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10));
        }
    }

    // ------------------------------------------------------------------ page 4: weather

    LinearLayout weatherBody;

    ViewGroup buildWeather() {
        LinearLayout p = pageShell("Clima", R.drawable.ic_cloud);
        weatherBody = new LinearLayout(this);
        weatherBody.setOrientation(LinearLayout.VERTICAL);
        weatherBody.setClipChildren(false);
        p.addView(weatherBody, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1, 6));
        fillWeather();
        return p;
    }

    void fillWeather() {
        if (weatherBody == null) return;
        boolean hadFocus = weatherBody.findFocus() != null;
        int focusIdx = -1;
        if (hadFocus) {
            ArrayList<View> fs = weatherBody.getFocusables(View.FOCUS_DOWN);
            focusIdx = fs.indexOf(weatherBody.findFocus());
            if (focusIdx < 0) {
                View ff = weatherBody.findFocus();
                for (int k = 0; k < fs.size(); k++) if (isInside(ff, fs.get(k))) focusIdx = k;
            }
        }
        weatherBody.removeAllViews();
        Weather.Data d = weather;
        if (d == null) {
            weatherBody.addView(text("Cargando…", 13, ON_VAR, false));
        } else {
            LinearLayout now = new LinearLayout(this);
            now.setOrientation(LinearLayout.HORIZONTAL);
            now.setGravity(Gravity.CENTER_VERTICAL);
            now.addView(text(Weather.emoji(d.code, d.day), 28, ON, false));
            TextView t = text(Math.round(d.temp) + "°", 36, ON, false);
            t.setPadding(dp(10), 0, 0, 0);
            now.addView(t);
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(dp(14), 0, 0, 0);
            c.addView(text(Weather.text(d.code), 13, ON, true));
            TextView mm = text("Máx " + Math.round(d.max) + "° · Mín " + Math.round(d.min) + "°", 11, ON_VAR, false);
            mm.setPadding(0, dp(3), 0, 0);
            c.addView(mm);
            now.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            weatherBody.addView(now);
            weatherBody.addView(strip(d.hours, d.hourCodes, d.hourDay, d.hourTemps, null),
                    lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10));
            if (d.days.length > 0) {
                boolean[] dd = new boolean[d.days.length];
                java.util.Arrays.fill(dd, true);
                weatherBody.addView(strip(d.days, d.dayCodes, dd, d.dayMax, d.dayMin),
                        lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8));
            }
        }
        weatherBody.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));

        // update: when it was refreshed + automatic interval (1 h / 5 h / manual)
        LinearLayout upd = new LinearLayout(this);
        upd.setOrientation(LinearLayout.HORIZONTAL);
        upd.setClipChildren(false);
        long t = Weather.updatedAt(this);
        long dt = System.currentTimeMillis() - t;
        String ago = t <= 0 ? "Sin datos" : dt < 60_000 ? "Actualizado recién"
                : "Actualizado " + DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().toLowerCase(ES);
        View now = chip(weatherRefreshing ? "Actualizando…" : "⟳ Ahora", new Runnable() {
            public void run() { refreshWeatherNow(); }
        });
        upd.addView(now, new LinearLayout.LayoutParams(0, dp(30), 1.3f));
        final int[] opts = {1, 5, 0};
        final String[] names = {"Cada 1 h", "Cada 5 h", "Manual"};
        int cur = Weather.intervalHours(this);
        for (int k = 0; k < opts.length; k++) {
            final int h = opts[k];
            upd.addView(chip((h == cur ? "✓ " : "") + names[k], new Runnable() {
                public void run() { Weather.setInterval(PanelActivity.this, h); fillWeather(); }
            }), new LinearLayout.LayoutParams(0, dp(30), 1.2f));
        }
        TextView agoText = text(ago + " · modelo europeo ECMWF", 10, ON_VAR, false);
        agoText.setPadding(dp(2), 0, 0, dp(4));
        weatherBody.addView(agoText);
        weatherBody.addView(upd, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0));

        String city = getSharedPreferences("weather", MODE_PRIVATE).getString("city", "");
        View cityRow = row(null, R.drawable.ic_pin, city.isEmpty() ? "Elegir ciudad" : city, "Cambiar ciudad", new Runnable() {
            @Override public void run() { showPage(P_CITY, 1, null); }
        });
        weatherBody.addView(cityRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
        ArrayList<View> nf = weatherBody.getFocusables(View.FOCUS_DOWN);
        if (focusIdx >= 0 && focusIdx < nf.size()) nf.get(focusIdx).requestFocus();
        else if (hadFocus || page == P_WEATHER) cityRow.requestFocus();
    }

    View strip(String[] labels, int[] codes, boolean[] day, double[] a, double[] b) {
        LinearLayout s = new LinearLayout(this);
        s.setOrientation(LinearLayout.HORIZONTAL);
        s.setPadding(dp(6), dp(8), dp(6), dp(8));
        s.setBackground(shape(CARD, 18));
        for (int i = 0; i < labels.length; i++) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.addView(text(labels[i], 10, ON_VAR, false));
            TextView e = text(Weather.emoji(codes[i], day[i]), 13, ON, false);
            e.setPadding(0, dp(3), 0, dp(3));
            col.addView(e);
            String v = Math.round(a[i]) + "°" + (b != null ? " " + Math.round(b[i]) + "°" : "");
            col.addView(text(v, 11, ON, true));
            s.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        return s;
    }

    boolean weatherRefreshing;

    void refreshWeatherNow() {
        if (weatherRefreshing) return;
        weatherRefreshing = true;
        fillWeather();
        new Thread(new Runnable() {
            @Override public void run() {
                final Weather.Data d = Weather.refreshNow(PanelActivity.this);
                handler.post(new Runnable() {
                    @Override public void run() {
                        weatherRefreshing = false;
                        if (isFinishing()) return;
                        if (d != null) applyWeather(d); else fillWeather();
                    }
                });
            }
        }).start();
    }

    void loadWeatherAsync() {
        final Weather.Data cached = Weather.load(this, false);
        if (cached != null) applyWeather(cached);
        new Thread(new Runnable() {
            @Override public void run() {
                final Weather.Data d = Weather.load(PanelActivity.this, true);
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (!isFinishing() && d != null) applyWeather(d);
                    }
                });
            }
        }).start();
    }

    void applyWeather(Weather.Data d) {
        weather = d;
        if (chipTemp != null) {
            chipEmoji.setText(Weather.emoji(d.code, d.day));
            chipTemp.setText(Math.round(d.temp) + "°");
            chipCity.setText(d.city == null ? "" : d.city);
        }
        fillWeather();
        if (airi != null) airi.onWeather(d);
    }

    // ------------------------------------------------------------------ page 6: city search

    ViewGroup buildCity() {
        LinearLayout p = pageShell("Elegir ciudad", R.drawable.ic_search);
        final EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setHint("Escribe una ciudad y pulsa buscar");
        in.setHintTextColor(ON_VAR);
        in.setTextColor(ON);
        in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        in.setTypeface(regular);
        in.setPadding(dp(14), dp(10), dp(14), dp(10));
        in.setBackground(shape(CARD, 18));
        in.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                final String q = v.getText().toString().trim();
                if (q.isEmpty()) return true;
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
                results.removeAllViews();
                results.addView(text("Buscando…", 12, ON_VAR, false));
                new Thread(new Runnable() {
                    @Override public void run() {
                        List<Weather.Place> found = null;
                        try { found = Weather.search(q); } catch (Exception ignored) { }
                        final List<Weather.Place> f = found;
                        handler.post(new Runnable() {
                            @Override public void run() { showCityResults(results, f); }
                        });
                    }
                }).start();
                return true;
            }
        });
        p.addView(in, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8));
        p.addView(scroller(results), lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1, 6));
        return p;
    }

    void showCityResults(LinearLayout results, List<Weather.Place> found) {
        results.removeAllViews();
        if (found == null || found.isEmpty()) {
            results.addView(text(found == null ? "Sin conexión" : "No encontré esa ciudad", 12, ON_VAR, false));
            return;
        }
        int i = 0;
        for (final Weather.Place pl : found) {
            View r = row(null, R.drawable.ic_pin, pl.name, pl.detail, new Runnable() {
                @Override public void run() {
                    Weather.setPlace(PanelActivity.this, pl);
                    weather = null;
                    showPage(P_WEATHER, -1, null);
                    fillWeather();
                    loadWeatherAsync();
                }
            });
            results.addView(r, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, i++ == 0 ? 0 : 6));
        }
        results.getChildAt(0).requestFocus();
    }

    // ------------------------------------------------------------------ volume, sleep timer, system page

    TextView sectionLabel(String s) {
        TextView t = text(s, 11, ON_VAR, true);
        t.setPadding(dp(2), dp(2), 0, dp(2));
        return t;
    }

    // ---- volume (home)

    android.media.AudioManager audio;
    View volFill;
    TextView volText;
    ImageView volIcon;

    View buildVolume() {
        audio = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setClipChildren(false);

        volIcon = new ImageView(this);
        View mute = mediaButton(R.drawable.ic_volume, volIcon, new Runnable() {
            public void run() {
                audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_TOGGLE_MUTE, 0);
                updateVolume();
            }
        });
        r.addView(mute, new LinearLayout.LayoutParams(dp(34), dp(34)));

        final FrameLayout track = new FrameLayout(this);
        GradientDrawable tbg = shape(CARD, 14);
        track.setBackground(tbg);
        track.setClipToOutline(true);
        roundClip(track, 14);
        volFill = new View(this);
        volFill.setBackground(shape(0x66FFFFFF, 0));
        volFill.setPivotX(0);
        track.addView(volFill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        volText = text("", 11, ON, true);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.END);
        tl.rightMargin = dp(10);
        track.addView(volText, tl);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(28), 1);
        tlp.leftMargin = dp(6);
        r.addView(track, tlp);

        track.setFocusable(true);
        track.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean has) {
                v.animate().scaleY(has ? 1.22f : 1f).scaleX(has ? 1.03f : 1f).setDuration(has ? 380 : 220)
                        .setInterpolator(has ? SPRING : EMPHASIZED).start();
                ((GradientDrawable) volFill.getBackground()).setColor(has ? FOCUS : 0x66FFFFFF);
                volText.setTextColor(has ? ON_FOCUS : ON);
            }
        });
        track.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent e) {
                if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
                int dir = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? android.media.AudioManager.ADJUST_RAISE
                        : keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? android.media.AudioManager.ADJUST_LOWER : 0;
                if (dir == 0) return false;
                audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, dir, 0);
                updateVolume();
                return true;
            }
        });
        updateVolume();
        return r;
    }

    boolean volRxOn;
    final android.content.BroadcastReceiver volRx = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateVolume(); }
    };

    void updateVolume() {
        if (audio == null) return;
        int max = Math.max(1, audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
        int cur = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
        boolean muted = false;
        try { muted = audio.isStreamMute(android.media.AudioManager.STREAM_MUSIC); } catch (Exception ignored) { }
        float f = muted ? 0f : cur / (float) max;
        volFill.animate().scaleX(Math.max(0.0001f, f)).setDuration(220).setInterpolator(EMPHASIZED).start();
        volText.setText(muted ? "Silencio" : Math.round(cur * 100f / max) + "%");
        volIcon.setImageResource(muted ? R.drawable.ic_mute : R.drawable.ic_volume);
    }

    // ---- "Apagar en…" (home tile cycles 15 → 30 → 60 → 90 → off)

    static final int[] SLEEP_STEPS = {15, 30, 60, 90};

    void cycleSleep() {
        int cur = Timers.minutes(this, Timers.SLEEP);
        int next = 0;
        if (cur == 0) next = SLEEP_STEPS[0];
        else for (int k = 0; k < SLEEP_STEPS.length - 1; k++) if (SLEEP_STEPS[k] == cur) next = SLEEP_STEPS[k + 1];
        Timers.set(this, Timers.SLEEP, next);
        updateSleepLabel();
    }

    void updateSleepLabel() {
        if (sleepLabel == null) return;
        long left = Timers.left(this, Timers.SLEEP);
        if (left <= 0) {
            sleepLabel.setText("Apagar");
            sleepLabel.setTextColor(ON_VAR);
        } else {
            long m = (left + 59_999) / 60_000;
            sleepLabel.setText("En " + m + " min");
            sleepLabel.setTextColor(PRIMARY);
        }
    }

    // ---- page 5: system (internet, memory, bluetooth, kitchen timer)

    TextView netTitle, netSub, speedText, memTitle, memSub, kitchenText;

    ViewGroup buildSystem() {
        LinearLayout p = pageShell("Sistema", R.drawable.ic_memory);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        // la cámara (antes era una página aparte) va arriba de todo
        list.addView(sectionLabel("Cámara"));
        camBody = new LinearLayout(this);
        camBody.setOrientation(LinearLayout.VERTICAL);
        camBody.setClipChildren(false);
        list.addView(camBody, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0));
        fillCamera();

        // entradas HDMI y avisos: antes eran páginas aparte
        list.addView(sectionLabel("Entradas"), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12));
        initInputs(list);
        list.addView(sectionLabel("Avisos"), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12));
        notifList = new LinearLayout(this);
        notifList.setOrientation(LinearLayout.VERTICAL);
        notifList.setClipChildren(false);
        list.addView(notifList, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4));
        refreshNotifications();
        list.addView(sectionLabel("Tele"), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12));

        // internet + speed test
        View net = row(null, R.drawable.ic_wifi, "Internet", " ", new Runnable() {
            public void run() { runSpeedTest(); }
        });
        netTitle = (TextView) ((ViewGroup) ((ViewGroup) net).getChildAt(1)).getChildAt(0);
        netSub = (TextView) ((ViewGroup) ((ViewGroup) net).getChildAt(1)).getChildAt(1);
        speedText = text("Probar velocidad", 11, PRIMARY, true);
        ((ViewGroup) net).addView(speedText);
        list.addView(net, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4));
        updateNetwork();
        final View netRow = net;
        net.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { toggleDetails(netRow, networkDetails()); return true; }
        });

        // memory
        View mem = row(null, R.drawable.ic_memory, "Memoria", " ", new Runnable() {
            public void run() { freeMemory(); }
        });
        memTitle = (TextView) ((ViewGroup) ((ViewGroup) mem).getChildAt(1)).getChildAt(0);
        memSub = (TextView) ((ViewGroup) ((ViewGroup) mem).getChildAt(1)).getChildAt(1);
        TextView free = text("Liberar", 11, PRIMARY, true);
        ((ViewGroup) mem).addView(free);
        list.addView(mem, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
        updateMemory(null);
        final View memRow = mem;
        mem.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { toggleDetails(memRow, memoryDetails()); return true; }
        });

        View dream = row(null, R.drawable.ic_moon, "Protector de pantalla", "Iniciar ahora", new Runnable() {
            public void run() { startDream(); }
        });
        dream.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                try { launch(new Intent("android.settings.DREAM_SETTINGS")); } catch (Exception e) { toast("No pude abrir sus ajustes"); }
                return true;
            }
        });
        list.addView(dream, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
        // Airi: look (colores) y bailes
        list.addView(sectionLabel("Airi"), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12));
        int lk = AiriLook.chosen(this);
        final TextView[] lookT = new TextView[2];
        final View look = row(null, R.drawable.ic_palette, "Look: " + AiriLook.label(lk), AiriLook.sub(this, lk), new Runnable() {
            public void run() {
                final TextView lookTitle = lookT[0], lookSub = lookT[1];
                int v = AiriLook.next(AiriLook.chosen(PanelActivity.this));
                AiriLook.choose(PanelActivity.this, v);
                if (v == AiriLook.RANDOM) AiriLook.reroll(PanelActivity.this, AiriView.cachedLook);
                lookTitle.setText("Look: " + AiriLook.label(v));
                lookSub.setText(AiriLook.sub(PanelActivity.this, v));
                lookDebounce.removeCallbacksAndMessages(null);
                // si pasas varios seguidos, se viste solo con el último
                lookDebounce.postDelayed(new Runnable() { public void run() { AiriView.lookChanged(getApplicationContext()); } }, 700);
            }
        });
        final TextView lookTitle = (TextView) ((ViewGroup) ((ViewGroup) look).getChildAt(1)).getChildAt(0);
        final TextView lookSub = (TextView) ((ViewGroup) ((ViewGroup) look).getChildAt(1)).getChildAt(1);
        lookT[0] = lookTitle;
        lookT[1] = lookSub;
        look.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                AiriLook.choose(PanelActivity.this, 0);
                lookTitle.setText("Look: " + AiriLook.label(0));
                lookSub.setText(AiriLook.sub(PanelActivity.this, 0));
                AiriView.lookChanged(getApplicationContext());
                toast("Airi vuelve a su look original");
                return true;
            }
        });
        TextView lookNext = text("Cambiar", 11, PRIMARY, true);
        ((ViewGroup) look).addView(lookNext);
        list.addView(look, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4));
        View dancer = row(null, R.drawable.ic_music, "Bailar", "Pasito, vueltita, robot, cueca…", new Runnable() {
            public void run() { if (airi != null) airi.danceNow(); }
        });
        list.addView(dancer, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));

        TextView sysHint = text("Mantén OK sobre un botón para ver más", 10, ON_VAR, false);
        sysHint.setPadding(dp(4), dp(8), 0, 0);
        list.addView(sysHint);

        p.addView(scroller(list), lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1, 6));
        return p;
    }

    View chip(String label, Runnable action) {
        FrameLayout c = new FrameLayout(this);
        GradientDrawable g = shape(CARD, 16);
        c.setBackground(g);
        TextView t = text(label, 11, ON, true);
        t.setGravity(Gravity.CENTER);
        c.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(32), 1);
        focusable(c, g, CARD, 16, 10, 1.08f, new TextView[]{t}, new int[]{ON}, null, action);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setClipChildren(false);
        wrap.setPadding(dp(2), 0, dp(2), 0);
        wrap.addView(c, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return wrap;
    }

    void updateKitchen() {
        if (kitchenText == null) return;
        long left = Timers.left(this, Timers.KITCHEN);
        if (left <= 0) {
            kitchenText.setText("Te avisa en pantalla con un sonido");
            kitchenText.setTextColor(ON_VAR);
        } else {
            long sec = left / 1000;
            kitchenText.setText(String.format(Locale.US, "Queda %d:%02d", sec / 60, sec % 60));
            kitchenText.setTextColor(PRIMARY);
        }
    }

    void updateNetwork() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) {
                netTitle.setText("Sin conexión");
                netSub.setText("Revisa el Wi‑Fi o el cable");
                return;
            }
            String ip = "";
            if (ni.getType() == android.net.ConnectivityManager.TYPE_WIFI) {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                android.net.wifi.WifiInfo wi = wm.getConnectionInfo();
                int lvl = android.net.wifi.WifiManager.calculateSignalLevel(wi.getRssi(), 5);
                String[] q = {"muy débil", "débil", "regular", "buena", "excelente"};
                String ssid = wi.getSSID();
                boolean known = ssid != null && !ssid.contains("unknown");
                int a = wi.getIpAddress();
                ip = (a & 255) + "." + ((a >> 8) & 255) + "." + ((a >> 16) & 255) + "." + ((a >> 24) & 255);
                netTitle.setText(known ? "Wi‑Fi · " + ssid.replace("\"", "") : "Wi‑Fi conectado");
                netSub.setText("Señal " + q[Math.max(0, Math.min(4, lvl))] + " · " + wi.getLinkSpeed() + " Mbps · " + ip);
            } else {
                netTitle.setText("Cable de red");
                netSub.setText("Conectado");
            }
        } catch (Exception e) {
            netTitle.setText("Internet");
            netSub.setText("");
        }
    }

    boolean speedRunning;

    void runSpeedTest() {
        if (speedRunning) return;
        speedRunning = true;
        speedText.setText("Midiendo…");
        new Thread(new Runnable() {
            public void run() {
                String res;
                try {
                    long t0 = System.nanoTime();
                    java.net.HttpURLConnection c0 = (java.net.HttpURLConnection) new java.net.URL("https://speed.cloudflare.com/__down?bytes=1").openConnection();
                    c0.getInputStream().read();
                    c0.disconnect();
                    long ping = (System.nanoTime() - t0) / 1_000_000;
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://speed.cloudflare.com/__down?bytes=25000000").openConnection();
                    c.setReadTimeout(10000);
                    java.io.InputStream in = c.getInputStream();
                    byte[] buf = new byte[64 * 1024];
                    long bytes = 0, start = System.nanoTime(), limit = start + 8_000_000_000L;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        bytes += n;
                        if (System.nanoTime() > limit) break;
                    }
                    double secs = (System.nanoTime() - start) / 1e9;
                    c.disconnect();
                    double mbps = bytes * 8 / secs / 1e6;
                    res = String.format(Locale.US, "%.0f Mbps · %d ms", mbps, ping);
                } catch (Exception e) {
                    res = "Falló la prueba";
                }
                final String r = res;
                handler.post(new Runnable() {
                    public void run() { speedRunning = false; if (speedText != null) speedText.setText(r); }
                });
            }
        }).start();
    }

    void updateMemory(String extra) {
        android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long total = mi.totalMem / (1024 * 1024), avail = mi.availMem / (1024 * 1024);
        memTitle.setText("Memoria · " + avail + " MB libres");
        memSub.setText(extra != null ? extra : "De " + total + " MB · cierra apps en segundo plano");
    }

    void freeMemory() {
        final android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo before = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(before);
        final long b = before.availMem;
        List<String> rec = Recents.get(this);
        final String fg = rec.isEmpty() ? "" : rec.get(0);
        memSub.setText("Liberando…");
        new Thread(new Runnable() {
            public void run() {
                PackageManager pm = getPackageManager();
                for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
                    String pkg = ai.packageName;
                    if (pkg.equals(getPackageName()) || pkg.equals(fg) || pkg.equals("com.klevico.monet")) continue;
                    if ((ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                            && pm.getLeanbackLaunchIntentForPackage(pkg) == null) continue; // keep system services
                    try { am.killBackgroundProcesses(pkg); } catch (Exception ignored) { }
                }
                handler.postDelayed(new Runnable() {
                    public void run() {
                        android.app.ActivityManager.MemoryInfo after = new android.app.ActivityManager.MemoryInfo();
                        am.getMemoryInfo(after);
                        long freed = Math.max(0, (after.availMem - b) / (1024 * 1024));
                        updateMemory("Liberados " + freed + " MB");
                    }
                }, 800);
            }
        }).start();
    }

    // ---- favourites (pinned apps / inputs on Inicio)

    List<String> favs() {
        List<String> l = new ArrayList<>();
        for (String x : getSharedPreferences("favs", MODE_PRIVATE).getString("list", "").split(";;")) if (!x.isEmpty()) l.add(x);
        return l;
    }

    void saveFavs(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String x : l) { if (sb.length() > 0) sb.append(";;"); sb.append(x); }
        getSharedPreferences("favs", MODE_PRIVATE).edit().putString("list", sb.toString()).apply();
    }

    void toggleFav(String key) {
        List<String> l = favs();
        String msg;
        if (l.contains(key)) {
            l.remove(key);
            msg = "Quitado de Inicio";
        } else if (l.size() >= 4) {
            msg = "Ya hay 4 fijados: mantén OK sobre uno en Inicio para quitarlo";
        } else {
            l.add(key);
            msg = "Fijado en Inicio";
        }
        saveFavs(l);
        refreshFavs();
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show();
    }

    void refreshFavs() {
        if (favRow == null) return;
        favRow.removeAllViews();
        final PackageManager pm = getPackageManager();
        List<String> l = favs();
        for (int k = 0; k < 4; k++) {
            View cell = null;
            if (k < l.size()) {
                final String key = l.get(k);
                Runnable longAct = new Runnable() { public void run() { toggleFav(key); } };
                if (key.startsWith("app:")) {
                    String[] pc = key.substring(4).split("/", 2);
                    try {
                        final ComponentName cn = new ComponentName(pc[0], pc[1]);
                        android.content.pm.ActivityInfo ai = pm.getActivityInfo(cn, 0);
                        final String favPkg = pc[0];
                        cell = favCell(ai.loadIcon(pm), 0, String.valueOf(ai.loadLabel(pm)), new Runnable() {
                            public void run() {
                                Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
                                i.setComponent(cn);
                                launch(i);
                            }
                        }, new Runnable() { public void run() { appSheet(cn.getPackageName(), cn.getClassName()); } });
                        ((ViewGroup) cell).getChildAt(0).setTag("pkg:" + favPkg);
                    } catch (Exception e) {
                        cell = null; // app was uninstalled
                    }
                } else if (key.startsWith("in:")) {
                    String rest = key.substring(3);
                    int bar = rest.lastIndexOf('|');
                    final String id = bar > 0 ? rest.substring(0, bar) : rest;
                    String label = bar > 0 ? rest.substring(bar + 1) : "Entrada";
                    cell = favCell(null, R.drawable.ic_input, label, new Runnable() {
                        public void run() { openInputId(id); }
                    }, longAct);
                }
            }
            if (cell == null) {
                cell = favCell(null, R.drawable.ic_add, "Fijar", new Runnable() {
                    public void run() { jump(P_APPS).run(); }
                }, null);
                cell.setAlpha(0.55f);
            }
            favRow.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
    }

    View favCell(Drawable icon, int res, String label, Runnable action, final Runnable longAction) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);
        FrameLayout box = new FrameLayout(this);
        GradientDrawable bg = shape(icon != null ? 0x00FFFFFF : CARD, 14);
        box.setBackground(bg);
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (icon != null) {
            iv.setImageDrawable(icon);
            roundClip(iv, 10);
            box.addView(iv, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
        } else {
            iv.setImageResource(res);
            iv.setColorFilter(ON);
            box.addView(iv, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        }
        col.addView(box, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView t = text(label, 9, ON_VAR, false);
        t.setPadding(dp(2), dp(3), dp(2), 0);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        focusable(box, bg, icon != null ? 0x00FFFFFF : CARD, 14, 18, 1.12f, null, null,
                icon != null ? null : new ImageView[]{iv}, action);
        if (longAction != null) {
            box.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { longAction.run(); return true; }
            });
        }
        return col;
    }

    void openInputId(String id) {
        TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        if (tim != null) {
            for (TvInputInfo info : tim.getTvInputList()) {
                if (info.getId().equals(id)) { openInput(info, info.isPassthroughInput()); return; }
            }
        }
        sendBroadcast(new Intent("com.tcl.showsource"));
        finishNow();
    }

    // ---- night filter (home tile cycles off → suave → medio → fuerte)

    static final String[] NIGHT_NAMES = {"Noche", "Suave", "Medio", "Fuerte"};

    void cycleNight() {
        android.content.SharedPreferences sp = getSharedPreferences("night", MODE_PRIVATE);
        int lvl = (sp.getInt("level", 0) + 1) % 4;
        sp.edit().putInt("level", lvl).apply();
        if (HomeKeyService.instance != null) HomeKeyService.instance.applyNight();
        updateNightLabel();
    }

    void updateNightLabel() {
        if (nightLabel == null) return;
        int lvl = getSharedPreferences("night", MODE_PRIVATE).getInt("level", 0);
        nightLabel.setText(NIGHT_NAMES[lvl]);
        nightLabel.setTextColor(lvl > 0 ? PRIMARY : ON_VAR);
    }

    // ---- page: Tiempo (kitchen timer, reminders, screen time)

    int remHour = -1, remMin = 0;
    TextView remHourText, remMinText;
    LinearLayout remList, stBox;

    ViewGroup buildTime() {
        LinearLayout p = pageShell("Tiempo", R.drawable.ic_timer);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        list.addView(sectionLabel("Temporizador"));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setClipChildren(false);
        int[] mins = {5, 10, 15, 30};
        for (final int m : mins) {
            chips.addView(chip(m + " min", new Runnable() {
                public void run() { Timers.set(PanelActivity.this, Timers.KITCHEN, m); updateKitchen(); }
            }), new LinearLayout.LayoutParams(0, dp(32), 1));
        }
        chips.addView(chip("✕", new Runnable() {
            public void run() { Timers.set(PanelActivity.this, Timers.KITCHEN, 0); updateKitchen(); }
        }), new LinearLayout.LayoutParams(dp(36), dp(32)));
        list.addView(chips, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4));
        kitchenText = text("", 11, ON_VAR, false);
        kitchenText.setPadding(dp(2), dp(6), 0, 0);
        list.addView(kitchenText);
        updateKitchen();

        list.addView(sectionLabel("Tiempo de pantalla hoy"), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14));
        stBox = new LinearLayout(this);
        stBox.setOrientation(LinearLayout.VERTICAL);
        list.addView(stBox);
        refreshScreenTime();
        TextView lt = text("Avisarme después de", 10, ON_VAR, false);
        lt.setPadding(dp(2), dp(10), 0, dp(4));
        list.addView(lt);
        LinearLayout lim = new LinearLayout(this);
        lim.setOrientation(LinearLayout.HORIZONTAL);
        lim.setClipChildren(false);
        final int[] hours = {0, 2, 3, 4};
        final TextView[] limLabels = new TextView[hours.length];
        for (int k = 0; k < hours.length; k++) {
            final int h = hours[k];
            View c = chip(h == 0 ? "No" : h + " h", new Runnable() {
                public void run() { ScreenTime.setLimit(PanelActivity.this, h); markLimit(limLabels, hours); }
            });
            limLabels[k] = (TextView) ((ViewGroup) ((ViewGroup) c).getChildAt(0)).getChildAt(0);
            lim.addView(c, new LinearLayout.LayoutParams(0, dp(32), 1));
        }
        markLimit(limLabels, hours);
        list.addView(lim);

        p.addView(scroller(list), lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1, 6));
        return p;
    }

    void markLimit(TextView[] labels, int[] hours) {
        int cur = ScreenTime.limitHours(this);
        for (int k = 0; k < labels.length; k++) {
            String base = hours[k] == 0 ? "No" : hours[k] + " h";
            labels[k].setText(hours[k] == cur ? "✓ " + base : base);
        }
    }

    /** Focusable number box: UP/DOWN change the value (hour ±1, minutes ±5). */
    View spinner(final TextView value, final boolean hour) {
        final FrameLayout f = new FrameLayout(this);
        GradientDrawable g = shape(CARD, 14);
        f.setBackground(g);
        value.setGravity(Gravity.CENTER);
        f.addView(value, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        focusable(f, g, CARD, 14, 10, 1.08f, new TextView[]{value}, new int[]{ON}, null, new Runnable() { public void run() { } });
        f.setTag("spin");
        f.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent e) {
                if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
                int d = keyCode == KeyEvent.KEYCODE_DPAD_UP ? 1 : keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? -1 : 0;
                if (d == 0) return false;
                if (hour) remHour = (remHour + d + 24) % 24;
                else remMin = (remMin + d * 5 + 60) % 60;
                updateSpinners();
                value.animate().cancel();
                value.setTranslationY(-d * dp(6));
                value.animate().translationY(0).setDuration(260).setInterpolator(SPRING).start();
                return true;
            }
        });
        return f;
    }

    void updateSpinners() {
        if (remHourText == null) return;
        remHourText.setText(String.format(Locale.US, "%02d", remHour));
        remMinText.setText(String.format(Locale.US, "%02d", remMin));
    }

    void refreshReminders() {
        if (remList == null) return;
        remList.removeAllViews();
        for (final String hm : Timers.reminders(this)) {
            remList.addView(row(null, R.drawable.ic_bell, "A las " + hm, "OK para borrar", new Runnable() {
                public void run() { Timers.removeReminder(PanelActivity.this, hm); refreshReminders(); }
            }), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
        }
    }

    void refreshScreenTime() {
        if (stBox == null) return;
        if (HomeKeyService.instance != null) HomeKeyService.instance.flush();
        stBox.removeAllViews();
        long total = ScreenTime.total(this);
        TextView t = text(ScreenTime.fmt(total), 22, ON, false);
        t.setPadding(dp(2), dp(2), 0, dp(6));
        stBox.addView(t);
        List<Object[]> top = ScreenTime.top(this);
        PackageManager pm = getPackageManager();
        long max = top.isEmpty() ? 1 : Math.max(1, (Long) top.get(0)[1]);
        for (int k = 0; k < Math.min(3, top.size()); k++) {
            String pkg = (String) top.get(k)[0];
            long ms = (Long) top.get(k)[1];
            String name = pkg;
            try { name = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); } catch (Exception ignored) { }
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.addView(text(name, 11, ON, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            line.addView(text(ScreenTime.fmt(ms), 11, ON_VAR, false));
            r.addView(line);
            FrameLayout bar = new FrameLayout(this);
            bar.setBackground(shape(CARD, 3));
            View fill = new View(this);
            fill.setBackground(shape(PRIMARY, 3));
            fill.setPivotX(0);
            fill.setScaleX(Math.max(0.02f, ms / (float) max));
            bar.addView(fill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            r.addView(bar, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(5), 0, 4));
            stBox.addView(r, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, k == 0 ? 0 : 8));
        }
        if (top.isEmpty()) stBox.addView(text("Se empieza a contar desde ahora", 11, ON_VAR, false));
    }

    // ---- page: canales IPTV (los entrega Mochi Player por su ContentProvider)

    static final String MOCHI = "com.mochi.player";
    LinearLayout iptvList;
    TextView iptvHead;
    int iptvLevel;
    boolean iptvOneList, iptvOneGroup;
    int iptvFrom = P_APPS;
    String iptvUrl, iptvName;

    interface IptvRows { void done(List<String[]> rows); }

    ViewGroup buildIptv() {
        LinearLayout p = pageShell("Canales", R.drawable.ic_tv);
        iptvHead = (TextView) ((LinearLayout) p.getChildAt(0)).getChildAt(1);
        iptvList = new LinearLayout(this);
        iptvList.setOrientation(LinearLayout.VERTICAL);
        p.addView(scroller(iptvList), lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1, 6));
        return p;
    }

    void iptvQuery(final String path, final String u, final String g, final IptvRows cb) {
        final int level = iptvLevel;
        new Thread(new Runnable() {
            @Override public void run() {
                final List<String[]> rows = new ArrayList<>();
                try {
                    android.net.Uri.Builder b = android.net.Uri.parse("content://" + MOCHI + ".lists/" + path).buildUpon();
                    if (u != null) b.appendQueryParameter("u", u);
                    if (g != null) b.appendQueryParameter("g", g);
                    android.database.Cursor c = getContentResolver().query(b.build(), null, null, null, null);
                    if (c != null) {
                        int n = c.getColumnCount();
                        while (c.moveToNext()) { String[] r = new String[n]; for (int i = 0; i < n; i++) r[i] = c.getString(i); rows.add(r); }
                        c.close();
                    }
                } catch (Exception ignored) { }
                handler.post(new Runnable() {
                    @Override public void run() { if (page == P_IPTV && level == iptvLevel && !isFinishing()) cb.done(rows); }
                });
            }
        }, "iptv").start();
    }

    void iptvShow(String title) {
        iptvHead.setText(title);
        iptvList.removeAllViews();
    }

    void iptvAdd(View v) {
        iptvList.addView(v, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, iptvList.getChildCount() == 0 ? 0 : 6));
    }

    void iptvFocusFirst() {
        if (iptvList.getChildCount() > 0) iptvList.post(new Runnable() {
            @Override public void run() { if (iptvList.getChildCount() > 0) iptvList.getChildAt(0).requestFocus(); }
        });
    }

    void iptvLists() {
        iptvLevel = 0;
        iptvShow("Canales");
        iptvQuery("lists", null, null, new IptvRows() {
            @Override public void done(List<String[]> rows) {
                iptvOneList = rows.size() == 1;
                if (iptvOneList) { iptvGroups(rows.get(0)[1], rows.get(0)[0]); return; }
                if (rows.isEmpty()) {
                    TextView t = text("Todavía no hay listas guardadas.", 13, ON, true);
                    iptvList.addView(t);
                    TextView t2 = text("Pega el enlace de una lista M3U en Buscar\ny quedará guardada aquí.", 11, ON_VAR, false);
                    t2.setSingleLine(false);
                    t2.setPadding(0, dp(6), 0, 0);
                    iptvList.addView(t2);
                    if (airi != null) airi.speak("Pásame una lista y te muestro los canales 📺", 3500);
                    return;
                }
                for (final String[] r : rows) iptvAdd(row(null, R.drawable.ic_tv, r[0], r[2] + " canales", new Runnable() {
                    @Override public void run() { iptvGroups(r[1], r[0]); }
                }));
                iptvFocusFirst();
            }
        });
    }

    void iptvGroups(final String url, final String name) {
        iptvLevel = 1;
        iptvUrl = url; iptvName = name;
        iptvShow(name);
        iptvQuery("groups", url, null, new IptvRows() {
            @Override public void done(List<String[]> rows) {
                iptvOneGroup = rows.size() <= 1;
                if (iptvOneGroup) { iptvChannels(null); return; }
                int total = 0;
                for (String[] r : rows) { try { total += Integer.parseInt(r[1]); } catch (Exception ignored) { } }
                iptvAdd(row(null, R.drawable.ic_apps, "Todos", total + " canales", new Runnable() {
                    @Override public void run() { iptvChannels(null); }
                }));
                for (final String[] r : rows) iptvAdd(row(null, R.drawable.ic_tv, r[0], r[1] + " canales", new Runnable() {
                    @Override public void run() { iptvChannels(r[0]); }
                }));
                iptvFocusFirst();
            }
        });
    }

    void iptvChannels(final String group) {
        iptvLevel = 2;
        iptvShow(group == null ? iptvName : group);
        iptvQuery("channels", iptvUrl, group, new IptvRows() {
            @Override public void done(List<String[]> rows) {
                iptvMore(rows, 0, group);
                iptvFocusFirst();
            }
        });
    }

    /** Las listas pueden traer miles de canales: se muestran de a 150. */
    void iptvMore(final List<String[]> rows, final int from, final String group) {
        final int to = Math.min(rows.size(), from + 150);
        for (int k = from; k < to; k++) {
            final String[] r = rows.get(k);
            iptvAdd(row(null, R.drawable.ic_play, r[0], group == null ? r[1] : null, new Runnable() {
                @Override public void run() {
                    Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(r[2]));
                    i.setClassName(MOCHI, MOCHI + ".PlayerActivity");
                    i.putExtra("title", r[0]);
                    i.putExtra("iptv_list", iptvUrl);
                    i.putExtra("iptv_group", group == null ? "" : group);
                    launch(i);
                }
            }));
        }
        if (to < rows.size()) {
            final View[] more = new View[1];
            more[0] = row(null, R.drawable.ic_add, "Mostrar más", "Quedan " + (rows.size() - to), new Runnable() {
                @Override public void run() {
                    int at = iptvList.indexOfChild(more[0]);
                    iptvList.removeView(more[0]);
                    iptvMore(rows, to, group);
                    if (at >= 0 && at < iptvList.getChildCount()) iptvList.getChildAt(at).requestFocus();
                }
            });
            iptvAdd(more[0]);
        }
    }

    void iptvBack() {
        if (iptvLevel == 2 && !iptvOneGroup) iptvGroups(iptvUrl, iptvName);
        else if (iptvLevel >= 1 && !iptvOneList) iptvLists();
        else if (iptvFrom == P_HOME) showPage(P_HOME, -1, returnFocus);
        else showPage(P_APPS, -1, null);
    }

    // ---- page: search

    ViewGroup buildSearch() {
        LinearLayout p = pageShell("Buscar", R.drawable.ic_search);
        final EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setHint("¿Qué quieres buscar?");
        in.setHintTextColor(ON_VAR);
        in.setTextColor(ON);
        in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        in.setTypeface(regular);
        in.setPadding(dp(14), dp(10), dp(14), dp(10));
        in.setBackground(shape(CARD, 18));
        in.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        final LinearLayout targets = new LinearLayout(this);
        targets.setOrientation(LinearLayout.VERTICAL);
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                final String q = v.getText().toString().trim();
                if (q.isEmpty()) return true;
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
                showSearchTargets(targets, q);
                return true;
            }
        });
        p.addView(in, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8));
        p.addView(scroller(targets), lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1, 6));
        return p;
    }

    void showSearchTargets(LinearLayout targets, final String q) {
        targets.removeAllViews();
        // un enlace de video (no YouTube/Telegram/Google) + Enter: directo a Mochi Player
        if (q.matches("(?i)^(https?|rtsp|ftp|smb)://\\S+$")
                && !q.matches("(?i)^https?://([a-z0-9.-]*\\.)?(t\\.me|telegram\\.me|youtube\\.com|youtu\\.be|google\\.com)(/.*)?$")) {
            Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(q));
            i.setClassName(MOCHI, MOCHI + ".PlayerActivity");
            launch(i);
            return;
        }
        final String enc;
        try { enc = java.net.URLEncoder.encode(q, "UTF-8"); } catch (Exception e) { return; }
        PackageManager pm = getPackageManager();
        Object[][] t = {
                {"com.google.android.youtube.tv", "YouTube", "https://www.youtube.com/results?search_query=" + enc},
                {"com.android.vending", "Play Store", "market://search?q=" + enc + "&c=apps"},
                {"com.tcl.browser", "Google", "https://www.google.com/search?q=" + enc},
        };
        int n = 0;
        // TMPlayer can't search by text from outside, but it opens a Telegram channel by name or t.me link
        String handle = q.replaceFirst("^(https?://)?(t\\.me|telegram\\.me)/", "").replaceFirst("^@", "");
        if (handle.matches("[A-Za-z][A-Za-z0-9_]{3,31}(/\\d+)?")) {
            try {
                Drawable ic = pm.getApplicationIcon("com.tmplayer");
                final String url = "https://t.me/" + handle;
                final String shown = handle;
                targets.addView(row(ic, R.drawable.ic_search, "Abrir en TMPlayer", "Canal @" + shown, new Runnable() {
                    public void run() {
                        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                        i.setPackage("com.tmplayer");
                        launch(i);
                    }
                }));
                n++;
            } catch (Exception ignored) { }
        }
        for (final Object[] x : t) {
            Drawable ic;
            try { ic = pm.getApplicationIcon((String) x[0]); } catch (Exception e) { continue; }
            targets.addView(row(ic, R.drawable.ic_search, "Buscar en " + x[1], "“" + q + "”", new Runnable() {
                public void run() {
                    Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse((String) x[2]));
                    i.setPackage((String) x[0]);
                    launch(i);
                }
            }), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, n++ == 0 ? 0 : 6));
        }
        if (targets.getChildCount() > 0) targets.getChildAt(0).requestFocus();
    }

    // ================================================================== actions / lifecycle

    // ------------------------------------------------------------------ page: camera (RTSP)

    LinearLayout camBody;
    View camRow;
    /** Página Cámara sin vista previa: un recuadro con el ícono que abre la cámara en Mochi Player. */
    void fillCamera() {
        camBody.removeAllViews();
        camRow = null;
        if (!Cam.configured(this)) {
            buildCamForm();
            return;
        }
        final Runnable open = new Runnable() {
            @Override public void run() {
                // la cámara en grande: Mochi Player (RTSP por TCP directo, sin dejarla en el historial)
                Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Cam.url(PanelActivity.this, true)));
                i.setClassName(MOCHI, MOCHI + ".PlayerActivity");
                i.putExtra("title", "Cámara");
                i.putExtra("mode", "live");
                i.putExtra("rtsp_tcp", true);
                i.putExtra("no_history", true);
                launch(i);
            }
        };
        // misma fila que «Internet» en Sistema: ícono + título + subtítulo; a la derecha la cuenta y ▶
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setClipChildren(false);
        View r = row(null, R.drawable.ic_cam, "Cámara", "Ver en vivo", open);
        camRow = r;
        line.addView(r, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        View accBtn = roundButton(R.drawable.ic_settings, new Runnable() {
            @Override public void run() {
                camBody.removeAllViews();
                camRow = null;
                buildCamForm();
            }
        });
        accBtn.setContentDescription("Cuenta");
        ((LinearLayout.LayoutParams) accBtn.getLayoutParams()).leftMargin = dp(8);
        line.addView(accBtn);
        View play = roundButton(R.drawable.ic_play, open);
        ((LinearLayout.LayoutParams) play.getLayoutParams()).leftMargin = dp(8);
        play.setContentDescription("Mochi Player");
        line.addView(play);
        LinearLayout.LayoutParams ll = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4);
        ll.leftMargin = dp(6);
        camBody.addView(line, ll);
    }

    static final int CAM_BAR = 40;

    /** Small circular icon button (Cuenta / VLC under the camera). */
    View roundButton(int res, Runnable action) {
        FrameLayout b = new FrameLayout(this);
        GradientDrawable bg = shape(CARD, 20);
        b.setBackground(bg);
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(ON);
        b.addView(iv, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        focusable(b, bg, CARD, 20, 14, 1.12f, null, null, new ImageView[]{iv}, action);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(CAM_BAR), dp(CAM_BAR)));
        return b;
    }

    ValueAnimator widthAnim;

    /** Ancho del panel (ya ninguna página lo ensancha; la cámara no tiene vista previa). */
    void updatePanelWidth(boolean animate) {
        if (panel == null) return;
        final FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) panel.getLayoutParams();
        int target = dp(W);
        if (widthAnim != null) widthAnim.cancel();
        if (l.width == target) return;
        if (!animate) {
            l.width = target;
            panel.setLayoutParams(l);
            return;
        }
        widthAnim = ValueAnimator.ofInt(l.width, target);
        widthAnim.setDuration(420);
        widthAnim.setInterpolator(EMPHASIZED);
        widthAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                l.width = (int) a.getAnimatedValue();
                panel.setLayoutParams(l);
            }
        });
        widthAnim.start();
    }

    EditText camField(String hint, String value, int type) {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setHintTextColor(ON_VAR);
        e.setTextColor(ON);
        e.setText(value);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        e.setInputType(type);
        e.setTypeface(regular);
        e.setPadding(dp(14), dp(10), dp(14), dp(10));
        final GradientDrawable bg = shape(CARD, 18);
        e.setBackground(bg);
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean has) { bg.setStroke(dp(2), has ? PRIMARY : 0); }
        });
        return e;
    }

    void buildCamForm() {
        android.content.SharedPreferences sp = Cam.prefs(this);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        TextView info = text("Cuenta de la cámara (app Tapo → ⚙ → Configuración avanzada → Cuenta de la cámara). Se guarda solo en esta TV.", 11, ON_VAR, false);
        info.setSingleLine(false);
        info.setMaxLines(4);
        c.addView(info);
        final EditText ip = camField("IP de la cámara", sp.getString("ip", ""),
                android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        final EditText user = camField("Usuario", sp.getString("user", ""),
                android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final boolean hadPass = !sp.getString("pass", "").isEmpty();
        final EditText pass = camField(hadPass ? "Clave (vacío = no cambiar)" : "Clave", "",
                android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        ip.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        user.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        pass.setImeOptions(EditorInfo.IME_ACTION_DONE);
        final Runnable save = new Runnable() {
            @Override public void run() {
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(pass.getWindowToken(), 0);
                String p = pass.getText().toString();
                Cam.save(PanelActivity.this, ip.getText().toString().trim(), user.getText().toString().trim(),
                        p.isEmpty() && hadPass ? null : p);
                fillCamera();
                if (camRow != null) camRow.post(new Runnable() { public void run() { if (camRow != null) camRow.requestFocus(); } });
            }
        };
        pass.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) { save.run(); return true; }
        });
        c.addView(ip, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8));
        c.addView(user, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
        c.addView(pass, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6));
        c.addView(row(null, R.drawable.ic_cam, "Guardar y conectar", null, save),
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8));
        camBody.addView(scroller(c), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if (page == P_SYS) {
            final View first = user.getText().length() == 0 ? user : pass;
            first.post(new Runnable() { public void run() { first.requestFocus(); } });
        }
    }

    void startDream() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setClassName("com.android.systemui", "com.android.systemui.Somnambulator");
        launch(i);
    }

    void launch(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (airi != null) {
            String pkg = i.getComponent() != null ? i.getComponent().getPackageName() : i.getPackage();
            if (i.getComponent() != null && i.getComponent().getPackageName().equals(getPackageName())) pkg = "camera";
            airi.onLaunch(pkg);
        }
        try {
            startActivity(i);
        } catch (Exception ignored) { }
        finishNow();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (sheet != null) {
            if (k == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_DOWN) closeSheet(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            View f = getCurrentFocus();
            if ((k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_UP) && f != null && page != P_CITY
                    && page != P_SEARCH && page != P_IPTV && !"spin".equals(f.getTag())) {
                int dir = k == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : View.FOCUS_UP;
                View nx = f.focusSearch(dir);
                if (nx == null || !isInside(nx, pages[page])) {
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - lastFlip < 260) return true; // held key: flip pages at a steady pace
                    lastFlip = now;
                    int target = page + (dir == View.FOCUS_DOWN ? 1 : -1);
                    if (target >= 0 && target < PAGE_NAMES.length) {
                        showPage(target, dir == View.FOCUS_DOWN ? 1 : -1, target == P_HOME ? returnFocus : null);
                    } else {
                        nudge(dir == View.FOCUS_DOWN ? 1 : -1);
                    }
                    return true;
                }
            }
            if (k == KeyEvent.KEYCODE_BACK) {
                if (page == P_CITY) showPage(P_WEATHER, -1, null);
                else if (page == P_SEARCH) showPage(P_APPS, -1, null);
                else if (page == P_IPTV) iptvBack();
                else if (page != P_HOME) showPage(P_HOME, -1, returnFocus);
                else close();
                return true;
            }
        }
        if (k == KeyEvent.KEYCODE_BACK) return true;
        return super.dispatchKeyEvent(e);
    }

    /** Rubber-band feedback at the first/last page. */
    void nudge(int dir) {
        // move the whole page box (not the page) so an in-flight page entrance is never cancelled
        pagesBox.animate().cancel();
        pagesBox.animate().translationY(dir * dp(8)).setStartDelay(0).setDuration(90).setInterpolator(EMPHASIZED).withEndAction(new Runnable() {
            @Override public void run() { pagesBox.animate().translationY(0).setDuration(380).setInterpolator(SPRING).start(); }
        }).start();
    }

    long lastFlip;

    static boolean isInside(View v, View parent) {
        while (v != null) {
            if (v == parent) return true;
            if (!(v.getParent() instanceof View)) return false;
            v = (View) v.getParent();
        }
        return false;
    }

    void close() {
        if (closing) return;
        closing = true;
        if (airi != null) { airi.panelClosed(this); airi = null; }
        if (current == this) current = null;
        panel.animate().translationX(dp(40)).alpha(0f).scaleX(0.97f).scaleY(0.97f).setDuration(190).setInterpolator(EXIT)
                .withEndAction(new Runnable() {
                    @Override public void run() { finishNow(); }
                }).start();
    }

    void finishNow() {
        closing = true;
        if (airi != null) { airi.panelClosed(this); airi = null; }
        if (current == this) current = null;
        finish();
        overridePendingTransition(0, 0);
    }

    @Override protected void onResume() {
        super.onResume();
        if (timeView != null) {
            handler.removeCallbacks(tick);
            tick.run();
        }
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        if (!closing) finishNow();
    }

    @Override protected void onDestroy() {
        if (airi != null) { airi.panelClosed(this); airi = null; }
        if (current == this) current = null;
        if (MediaListener.onChange != null) MediaListener.onChange = null;
        if (volRxOn) try { unregisterReceiver(volRx); } catch (Exception ignored) { }
        if (inputCb != null) {
            try { ((TvInputManager) getSystemService(Context.TV_INPUT_SERVICE)).unregisterCallback(inputCb); } catch (Exception ignored) { }
        }
        if (controller != null) controller.unregisterCallback(mediaCb);
        if (msm != null) {
            try { msm.removeOnActiveSessionsChangedListener(sessionsCb); } catch (Exception ignored) { }
        }
        handler.removeCallbacksAndMessages(null);
        Trim.soon();
        super.onDestroy();
    }
}
