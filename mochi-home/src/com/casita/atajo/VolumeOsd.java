package com.casita.atajo;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;

/** Vertical volume indicator (same look as the panel's slider) shown instead of TCL's. */
class VolumeOsd {
    static final TimeInterpolator EMPH = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    final Context c;
    final WindowManager wm;
    final AudioManager audio;
    final Handler h = new Handler();
    FrameLayout root;
    View fill;
    TextView pct;
    ImageView icon;
    boolean shown;

    final Runnable hide = new Runnable() {
        @Override public void run() {
            if (root == null) return;
            root.animate().alpha(0f).setDuration(220).setInterpolator(new PathInterpolator(0.3f, 0f, 0.8f, 0.15f))
                    .withEndAction(new Runnable() {
                        @Override public void run() { shown = false; }
                    }).start();
        }
    };

    VolumeOsd(Context c) {
        this.c = c;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    }

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    void build() {
        root = new FrameLayout(c);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF27262B, 0xFF1B1A1E});
        bg.setCornerRadius(dp(30));
        bg.setStroke(dp(1), 0x1AFFFFFF);
        root.setBackground(bg);
        root.setPadding(dp(8), dp(10), dp(8), dp(8));

        FrameLayout track = new FrameLayout(c);
        GradientDrawable tb = new GradientDrawable();
        tb.setColor(0x17FFFFFF);
        tb.setCornerRadius(dp(20));
        track.setBackground(tb);
        track.setClipToOutline(true);
        track.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(20));
            }
        });
        fill = new View(c);
        fill.setBackgroundColor(0xFFECE6F0);
        track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
        icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_volume);
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        il.bottomMargin = dp(10);
        track.addView(icon, il);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(dp(40), dp(194), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(track, tl);

        pct = new TextView(c);
        pct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        pct.setTextColor(0xFFE6E1E5);
        pct.setGravity(Gravity.CENTER);
        try {
            File f = new File("/system/fonts/Google_Sans-500-100_0-0_0.ttf");
            if (f.canRead()) pct.setTypeface(Typeface.createFromFile(f));
        } catch (Exception ignored) { }
        root.addView(pct, new FrameLayout.LayoutParams(-1, dp(20), Gravity.TOP));
    }

    /** dir: +1 up, -1 down, 0 toggle mute. */
    void adjust(int dir) {
        int s = AudioManager.STREAM_MUSIC;
        if (dir == 0) audio.adjustStreamVolume(s, AudioManager.ADJUST_TOGGLE_MUTE, 0);
        else audio.adjustStreamVolume(s, dir > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        show();
    }

    WindowManager.LayoutParams params() {
        // centred on TCL's own bar (x≈1778–1810 px, y≈374–713 px at 1080p) and wider, so it is fully covered
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(dp(60), dp(240),
                2032 /* TYPE_ACCESSIBILITY_OVERLAY */,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        int w = c.getResources().getDisplayMetrics().widthPixels;
        int center = Math.round(w * (1794f / 1920f));          // TCL bar centre
        lp.x = Math.max(0, w - center - dp(60) / 2);            // distance from the right edge
        return lp;
    }

    /** Add the (invisible) window ahead of time so the first press shows it without delay. */
    void prepare() {
        if (root == null) build();
        if (attached) return;
        try {
            root.setAlpha(0f);
            wm.addView(root, params());
            attached = true;
        } catch (Exception ignored) { }
    }

    boolean attached;

    void show() {
        prepare();
        int s = AudioManager.STREAM_MUSIC;
        int max = Math.max(1, audio.getStreamMaxVolume(s));
        int cur = audio.getStreamVolume(s);
        boolean muted = false;
        try { muted = audio.isStreamMute(s); } catch (Exception ignored) { }
        int p = muted ? 0 : Math.round(cur * 100f / max);
        pct.setText(muted ? "—" : p + "%");
        icon.setImageResource(muted ? R.drawable.ic_mute : R.drawable.ic_volume);
        icon.setColorFilter(p >= 12 ? 0xFF1D1B20 : 0xFFE6E1E5);
        float target = Math.max(0.0001f, p / 100f);
        fill.setPivotY(fill.getHeight() > 0 ? fill.getHeight() : dp(194));
        if (!shown) {
            shown = true;
            root.animate().cancel();
            root.setTranslationX(0);
            root.setAlpha(1f);                  // opaque at once: TCL's bar underneath is never seen
            root.setScaleX(0.94f);
            root.setScaleY(0.94f);
            root.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(PanelActivity.SPRING).start();
            fill.setScaleY(target);
        } else {
            root.animate().cancel();
            root.setAlpha(1f);
            root.setScaleX(1f);
            root.setScaleY(1f);
            fill.animate().scaleY(target).setDuration(160).setInterpolator(EMPH).start();
        }
        h.removeCallbacks(hide);
        h.postDelayed(hide, 3400); // outlast TCL's bar after the last press
    }
}
