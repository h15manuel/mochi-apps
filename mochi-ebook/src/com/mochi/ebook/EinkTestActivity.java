package com.mochi.ebook;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Prueba de modos de refresco de Bigme: lee el modo actual, deja probar 0xb0..0xb5 en Mochi
 * y lo registra en logcat (MochiEbook), con un patrón para comparar nitidez, grises y fantasmas.
 */
public class EinkTestActivity extends Activity {
    private TextView now, mihon, status;
    private final TextView[] btn = new TextView[6];

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.PAPER);
        root.setPadding(Ui.dp(22), Ui.dp(20), Ui.dp(22), Ui.dp(20));
        LinearLayout head = Ui.row(this);
        head.addView(Ui.iconButton(this, "back", v -> finish()));
        TextView t = Ui.line(this, "Prueba de modos", 28, Ui.BOLD, Ui.INK);
        t.setPadding(Ui.dp(14), 0, 0, 0);
        head.addView(t, Ui.lp(0, -2, 1));
        head.addView(Ui.iconButton(this, "sun", v -> Ui.flash(this)));
        root.addView(head);

        TextView help = Ui.text(this, "Toca un modo: se aplica a Mochi y queda en el registro. Mira el patrón de abajo "
                + "(letras chicas, grises y líneas finas) y pasa páginas en el visor para ver los fantasmas. "
                + "Si no cambia, sal de esta pantalla y vuelve a entrar.", 15, Ui.REG, Ui.GRAY);
        help.setLineSpacing(0, 1.2f);
        root.addView(help, Ui.margins(Ui.lp(-1, -2), 0, 14, 0, 10));
        now = Ui.line(this, "", 19, Ui.BOLD, Ui.INK);
        root.addView(now);
        mihon = Ui.line(this, "", 16, Ui.REG, Ui.GRAY);
        root.addView(mihon, Ui.margins(Ui.lp(-1, -2), 0, 4, 0, 12));
        for (int r = 0; r < 2; r++) {
            LinearLayout row = Ui.row(this);
            for (int k = 0; k < 3; k++) {
                final int code = 0xb0 + r * 3 + k;
                btn[r * 3 + k] = Ui.button(this, "0x" + Integer.toHexString(code), false);
                btn[r * 3 + k].setOnClickListener(v -> set(code));
                row.addView(btn[r * 3 + k], Ui.margins(Ui.lp(0, -2, 1), k == 0 ? 0 : 4, 0, k == 2 ? 0 : 4, 8));
            }
            root.addView(row);
        }
        status = Ui.text(this, "", 14, Ui.REG, Ui.ACCENT);
        root.addView(status);
        root.addView(new Pattern(this), Ui.margins(Ui.lp(-1, 0, 1), 0, 12, 0, 0));
        setContentView(root);
        read();
    }

    private void read() {
        Thumbs.EX.execute(() -> {
            Integer m = Bigme.refreshMode(getPackageName());
            String err = m == null ? Bigme.lastError : null;
            Integer mh = Bigme.refreshMode(InicioPage.MIHON);
            Integer c = Bigme.contrast(getPackageName());
            Log.i(Bigme.TAG, "prueba de modos: Mochi=" + Bigme.hex(m) + " Mihon=" + Bigme.hex(mh) + " contraste Mochi=" + c);
            runOnUiThread(() -> {
                now.setText("Modo actual de Mochi: " + Bigme.hex(m) + (c == null ? "" : " · contraste " + c));
                mihon.setText("Mihon: " + Bigme.hex(mh));
                status.setText(err == null ? "" : err);
                for (int i = 0; i < 6; i++) Ui.setButtonState(btn[i], m != null && m == 0xb0 + i);
            });
        });
    }

    private void set(int code) {
        Thumbs.EX.execute(() -> {
            Bigme.setRefreshMode(getPackageName(), code);
            Log.i(Bigme.TAG, "prueba de modos: probado 0x" + Integer.toHexString(code));
            runOnUiThread(() -> { Ui.flash(this); read(); });
        });
    }

    @Override
    public void finish() {
        super.finish();
        Ui.noAnim(this);
    }

    /** Patrón de prueba: texto de varios tamaños, escalones de gris y líneas finas. */
    static final class Pattern extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Pattern(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), y = Ui.dp(8);
            p.setColor(Ui.INK);
            float[] sizes = {11, 14, 18, 24};
            for (float s : sizes) {
                p.setTextSize(Ui.dp(s));
                y += Ui.dp(s) * 1.4f;
                c.drawText("Ceda el paso · Señal PARE · 0123456789 (" + (int) s + ")", 0, y, p);
            }
            y += Ui.dp(14);
            float bw = w / 16f, bh = Ui.dp(54);
            for (int i = 0; i < 16; i++) {
                int g = i * 17;
                p.setColor(0xFF000000 | (g << 16) | (g << 8) | g);
                c.drawRect(i * bw, y, (i + 1) * bw, y + bh, p);
            }
            y += bh + Ui.dp(14);
            p.setColor(Ui.INK);
            for (int i = 0; i < 40; i++) {
                p.setStrokeWidth(i % 2 == 0 ? 1 : 2);
                float x = i * w / 40f;
                c.drawLine(x, y, x + w / 6f, Math.min(getHeight(), y + Ui.dp(120)), p);
            }
        }
    }
}
