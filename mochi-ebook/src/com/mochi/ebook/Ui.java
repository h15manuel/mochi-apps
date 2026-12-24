package com.mochi.ebook;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Ayudas de interfaz para tinta electrónica: blanco y negro, bordes de 2 dp, nada animado. */
final class Ui {
    static final int INK = 0xFF000000;
    static final int PAPER = 0xFFFFFFFF;
    static final int GRAY = 0xFF4A4A4A;
    static final int SOFT = 0xFF8A8A8A;
    static final int LINE = 0xFFCFCFCF;
    static final int PRESS = 0xFFDADADA;
    /** Único acento de color: rojo profundo, se ve aun en tinta Kaleido pálida. */
    static final int ACCENT = 0xFFB3261E;

    static final Typeface REG = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);

    static float density = 1.875f;

    private Ui() {}

    static void init(Context c) { density = c.getResources().getDisplayMetrics().density; }

    static int dp(float v) { return Math.round(v * density); }

    // ---------- Fondos ----------

    static GradientDrawable box(int fill, int stroke, float radiusDp, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        if (strokeDp > 0) g.setStroke(dp(strokeDp), stroke);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Fondo con estado pulsado instantáneo (sin desvanecido ni ripple). */
    static Drawable press(Drawable normal, Drawable pressed) {
        StateListDrawable s = new StateListDrawable();
        s.setEnterFadeDuration(0);
        s.setExitFadeDuration(0);
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{}, normal);
        return s;
    }

    static Drawable cardBg() {
        return press(box(PAPER, INK, 12, 2), box(PRESS, INK, 12, 2));
    }

    static Drawable plainPress() {
        return press(new ColorDrawable(Color.TRANSPARENT), new ColorDrawable(PRESS));
    }

    static Drawable roundPress(float radius) {
        return press(box(Color.TRANSPARENT, 0, radius, 0), box(PRESS, 0, radius, 0));
    }

    // ---------- Vistas ----------

    static TextView text(Context c, CharSequence s, float sp, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView line(Context c, CharSequence s, float sp, Typeface tf, int color) {
        TextView t = text(c, s, sp, tf, color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static TextView label(Context c, String s) {
        TextView t = line(c, s.toUpperCase(), 13, BOLD, GRAY);
        t.setLetterSpacing(0.12f);
        return t;
    }

    static LinearLayout card(Context c, boolean vertical) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        l.setBackground(box(PAPER, INK, 12, 2));
        l.setPadding(dp(18), dp(16), dp(18), dp(16));
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Botón de al menos 56 dp. primary = negro relleno, si no blanco con borde. */
    static TextView button(Context c, String s, boolean primary) {
        TextView t = text(c, s, 17, BOLD, primary ? PAPER : INK);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(56));
        t.setMinWidth(dp(56));
        t.setPadding(dp(18), 0, dp(18), 0);
        t.setSingleLine(true);
        setButtonState(t, primary);
        return t;
    }

    static void setButtonState(TextView t, boolean on) {
        t.setTextColor(on ? PAPER : INK);
        t.setBackground(on ? press(box(INK, INK, 28, 2), box(GRAY, INK, 28, 2))
                : press(box(PAPER, INK, 28, 2), box(PRESS, INK, 28, 2)));
    }

    static ImageView icon(Context c, String name, int sizeDp) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(new Icon(name));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    /** Botón cuadrado de 56 dp con un icono. */
    static ImageView iconButton(Context c, String name, View.OnClickListener l) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(new Icon(name));
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setPadding(dp(14), dp(14), dp(14), dp(14));
        v.setBackground(press(box(PAPER, INK, 28, 2), box(PRESS, INK, 28, 2)));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
        v.setOnClickListener(l);
        return v;
    }

    static View divider(Context c, int color, int hDp) {
        View v = new View(c);
        v.setBackgroundColor(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(hDp)));
        return v;
    }

    static View space(Context c, int w, int h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        return v;
    }

    static View flex(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 1));
        return v;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, int l, int t, int r, int b) {
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    static EditText field(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(SOFT);
        e.setTextColor(INK);
        e.setTextSize(18);
        e.setTypeface(REG);
        e.setSingleLine(true);
        // Sin cursor parpadeante: en tinta electrónica obliga a refrescar sin parar.
        e.setCursorVisible(false);
        e.setBackground(box(PAPER, INK, 28, 2));
        e.setPadding(dp(20), 0, dp(20), 0);
        e.setMinHeight(dp(56));
        e.setGravity(Gravity.CENTER_VERTICAL);
        return e;
    }

    static void hideKeyboard(View v) {
        InputMethodManager im = (InputMethodManager) v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
        v.clearFocus();
    }

    // ---------- Sin animaciones ----------

    static void noAnim(Activity a) { a.overridePendingTransition(0, 0); }

    /** Refresco completo de tinta: 120 ms negro a pantalla completa, luego blanco, y se quita. */
    static void flash(Activity a) {
        ViewGroup d = (ViewGroup) a.getWindow().getDecorView();
        View v = new View(a);
        v.setBackgroundColor(INK);
        v.setClickable(true);
        d.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
        v.postDelayed(() -> {
            v.setBackgroundColor(PAPER);
            v.postDelayed(() -> d.removeView(v), 120);
        }, 120);
    }

    // ---------- Diálogos sin animación ----------

    static Dialog dialog(Context c, View content, int widthDp) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(content);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setWindowAnimations(0);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setLayout(dp(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.setCanceledOnTouchOutside(true);
        return d;
    }

    static LinearLayout dialogBox(Context c, String title) {
        LinearLayout box = col(c);
        box.setBackground(box(PAPER, INK, 12, 3));
        box.setPadding(dp(8), dp(18), dp(8), dp(10));
        if (title != null) {
            TextView t = text(c, title, 21, BOLD, INK);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            t.setPadding(dp(16), 0, dp(16), dp(12));
            box.addView(t);
            box.addView(divider(c, INK, 2));
        }
        return box;
    }

    private static TextView dialogItem(Context c, String s) {
        TextView t = line(c, s, 19, REG, INK);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(60));
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setBackground(plainPress());
        return t;
    }

    static Dialog menu(Context c, String title, String[] items, IntConsumer pick) {
        LinearLayout box = dialogBox(c, title);
        Dialog d = dialog(c, box, 520);
        for (int i = 0; i < items.length; i++) {
            final int k = i;
            TextView t = dialogItem(c, items[i]);
            t.setOnClickListener(v -> { d.dismiss(); pick.accept(k); });
            box.addView(t, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < items.length - 1) box.addView(divider(c, LINE, 1));
        }
        d.show();
        return d;
    }

    private static LinearLayout actions(Context c) {
        LinearLayout r = row(c);
        r.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), dp(14), dp(12), dp(6));
        return r;
    }

    static void info(Context c, String title, CharSequence msg) {
        LinearLayout box = dialogBox(c, title);
        Dialog d = dialog(c, box, 560);
        TextView m = text(c, msg, 17, REG, INK);
        m.setLineSpacing(0, 1.25f);
        m.setPadding(dp(16), dp(14), dp(16), 0);
        box.addView(m);
        LinearLayout a = actions(c);
        TextView ok = button(c, "Listo", true);
        ok.setOnClickListener(v -> d.dismiss());
        a.addView(ok);
        box.addView(a);
        d.show();
    }

    static void confirm(Context c, String title, String msg, String yes, Runnable onYes) {
        LinearLayout box = dialogBox(c, title);
        Dialog d = dialog(c, box, 540);
        TextView m = text(c, msg, 17, REG, INK);
        m.setLineSpacing(0, 1.25f);
        m.setPadding(dp(16), dp(14), dp(16), 0);
        box.addView(m);
        LinearLayout a = actions(c);
        TextView no = button(c, "Cancelar", false);
        no.setOnClickListener(v -> d.dismiss());
        TextView si = button(c, yes, true);
        si.setOnClickListener(v -> { d.dismiss(); onYes.run(); });
        a.addView(no);
        a.addView(space(c, dp(12), 1));
        a.addView(si);
        box.addView(a);
        d.show();
    }

    static void prompt(Context c, String title, String initial, boolean number, Consumer<String> done) {
        LinearLayout box = dialogBox(c, title);
        Dialog d = dialog(c, box, 540);
        EditText e = field(c, "");
        e.setText(initial);
        e.setCursorVisible(true);
        e.setSelectAllOnFocus(true);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(dp(12), dp(16), dp(12), 0);
        box.addView(e, p);
        Runnable ok = () -> {
            String s = e.getText().toString().trim();
            Ui.hideKeyboard(e);
            d.dismiss();
            if (!s.isEmpty()) done.accept(s);
        };
        e.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_DONE || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                ok.run();
                return true;
            }
            return false;
        });
        LinearLayout a = actions(c);
        TextView no = button(c, "Cancelar", false);
        no.setOnClickListener(v -> { Ui.hideKeyboard(e); d.dismiss(); });
        TextView si = button(c, "Aceptar", true);
        si.setOnClickListener(v -> ok.run());
        a.addView(no);
        a.addView(space(c, dp(12), 1));
        a.addView(si);
        box.addView(a);
        Window w = d.getWindow();
        if (w != null) w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        e.requestFocus();
    }
}
