package com.mochi.twitch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/** Imágenes de las notificaciones con el Mochi Diseño: negro, Quicksand y blanco. Se dibujan en el teléfono. */
final class Cards {
    static final int W = 1200, H = 630;
    private static final int NEGRO = Color.parseColor("#0B0B0D"), CAJA = Color.parseColor("#1C1C20"), BLANCO = Color.WHITE,
            SUAVE = Color.parseColor("#C9C6CC"), DETALLE = Color.parseColor(Avisos.DETALLE);
    private static Typeface letra;

    static void init(Context ctx) {
        try { letra = ctx.getResources().getFont(R.font.quicksand); } catch (Exception e) { letra = Typeface.DEFAULT; }
    }

    private static Paint text(int color, float size, boolean isBold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(letra != null ? letra : Typeface.DEFAULT);
        p.setFontVariationSettings(isBold ? "'wght' 700" : "'wght' 500");
        return p;
    }

    private static String fit(String s, Paint p, float max) {
        if (p.measureText(s) <= max) return s;
        while (s.length() > 1 && p.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static void pill(Canvas c, float x, float y, String label, int bg, int fg, float size) {
        Paint t = text(fg, size, true);
        float w = t.measureText(label) + size * 1.2f, h = size * 1.7f;
        Paint b = new Paint(Paint.ANTI_ALIAS_FLAG);
        b.setColor(bg);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), h / 2, h / 2, b);
        c.drawText(label, x + size * 0.6f, y + h * 0.7f, t);
    }

    static Bitmap decode(byte[] data) { return data == null ? null : BitmapFactory.decodeByteArray(data, 0, data.length); }

    private static void drawCover(Canvas c, Bitmap img, RectF dst) {
        float k = Math.max(dst.width() / img.getWidth(), dst.height() / img.getHeight());
        Matrix m = new Matrix();
        m.setScale(k, k);
        m.postTranslate(dst.centerX() - img.getWidth() * k / 2, dst.centerY() - img.getHeight() * k / 2);
        c.save();
        c.clipRect(dst);
        c.drawBitmap(img, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        c.restore();
    }

    private static void avatar(Canvas c, Bitmap av, float cx, float cy, float r) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        BitmapShader sh = new BitmapShader(av, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        float k = 2 * r / Math.min(av.getWidth(), av.getHeight());
        m.setScale(k, k);
        m.postTranslate(cx - av.getWidth() * k / 2, cy - av.getHeight() * k / 2);
        sh.setLocalMatrix(m);
        p.setShader(sh);
        c.drawCircle(cx, cy, r, p);
    }

    private static Bitmap lienzo() {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        out.eraseColor(NEGRO);
        return out;
    }

    /** Empezó un directo: su imagen a todo el ancho, con nombre, juego, espectadores y racha encima. */
    static Bitmap live(Bitmap shot, Bitmap av, String name, String game, int viewers, int racha) {
        Bitmap out = lienzo();
        Canvas c = new Canvas(out);
        if (shot != null) drawCover(c, shot, new RectF(0, 0, W, H));
        Paint shade = new Paint();
        shade.setShader(new LinearGradient(0, H * 0.3f, 0, H * 0.8f, Color.TRANSPARENT, Color.argb(225, 0, 0, 0), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, shade);
        pill(c, 44, 44, "EN VIVO", Color.parseColor(Avisos.EN_VIVO), BLANCO, 32);
        if (racha > 0) {
            String r = "Racha " + racha;
            pill(c, W - 44 - text(NEGRO, 32, true).measureText(r) - 32 * 1.2f, 44, r, DETALLE, NEGRO, 32);
        }
        float x = 48;
        if (av != null) { avatar(c, av, 112, H - 106, 64); x = 204; }
        Paint n = text(BLANCO, 66, true);
        c.drawText(fit(name, n, W - x - 48), x, H - 108, n);
        Paint g = text(SUAVE, 34, false);
        String sub = (game == null ? "" : game) + (viewers > 0 ? (game == null || game.isEmpty() ? "" : " · ") + Avisos.viewers(viewers) + " espectadores" : "");
        c.drawText(fit(sub, g, W - x - 48), x, H - 56, g);
        return out;
    }

    /** Reinicio: cuándo se cortó, cuándo volvió y la temperatura antes y ahora. */
    static Bitmap reboot(String tele, String cutAt, String backAt, String tempBefore, String tempNow, String reason) {
        Bitmap out = lienzo();
        Canvas c = new Canvas(out);
        Paint h = text(BLANCO, 66, true);
        c.drawText(fit(tele + " se reinició", h, W - 96), 48, 150, h);
        Paint m = text(SUAVE, 32, false);
        if (!reason.isEmpty()) c.drawText(fit("Motivo según Android: " + reason, m, W - 96), 50, 210, m);
        String[][] stats = {{cutAt, "se cortó"}, {backAt, "volvió"}, {tempBefore, "antes"}, {tempNow, "ahora"}};
        float x = 48, w = (W - 96 - 3 * 24) / 4f;
        Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
        box.setColor(CAJA);
        for (String[] s : stats) {
            c.drawRoundRect(new RectF(x, 300, x + w, 540), 56, 56, box);
            Paint v = text(BLANCO, 60, true);
            c.drawText(fit(s[0], v, w - 48), x + 30, 420, v);
            c.drawText(s[1], x + 32, 482, text(SUAVE, 32, false));
            x += w + 24;
        }
        return out;
    }

    /** Despertador: la hora bien grande. */
    static Bitmap alarm(String time, String what) {
        Bitmap out = lienzo();
        Canvas c = new Canvas(out);
        c.drawText("Buen día", 52, 150, text(DETALLE, 56, true));
        c.drawText(time, 44, 400, text(BLANCO, 230, true));
        Paint d = text(SUAVE, 38, false);
        c.drawText(fit(what, d, W - 108), 54, 500, d);
        return out;
    }

    /** El número de la racha en un círculo, para la notificación. */
    static Bitmap numero(int n, int color) {
        Bitmap out = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setColor(color);
        c.drawCircle(96, 96, 96, f);
        String s = String.valueOf(n);
        Paint p = text(NEGRO, s.length() > 3 ? 62 : s.length() == 3 ? 82 : 108, true);
        c.drawText(s, 96 - p.measureText(s) / 2, 96 - (p.ascent() + p.descent()) / 2, p);
        return out;
    }
}
